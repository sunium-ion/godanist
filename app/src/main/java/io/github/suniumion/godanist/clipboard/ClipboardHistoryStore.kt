package io.github.suniumion.godanist.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import io.github.suniumion.godanist.extract.ClipboardEntityExtractor

data class ClipboardEntry(
    val id: String,
    val text: String,
    val timestampMs: Long,
    val pinned: Boolean = false,
)

class ClipboardHistoryStore(
    private val prefs: SharedPreferences,
    private val maxSize: Int = DEFAULT_MAX_SIZE,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private var clipboardManager: ClipboardManager? = null
    private var appContext: Context? = null
    private var observing = false

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        syncFromSystemClipboard()
    }

    var onChanged: () -> Unit = {}
    var onRecorded: (List<String>) -> Unit = {}
    @Volatile
    var retentionDurationMs: Long? = null
    @Volatile
    var minTimestampMs: Long? = null
    @Volatile
    var recordingEnabled: Boolean = false

    fun attachSystemClipboard(context: Context) {
        appContext = context.applicationContext
        clipboardManager = appContext?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    fun startObserving() {
        val cm = clipboardManager ?: return
        if (!observing) {
            cm.addPrimaryClipChangedListener(clipListener)
            observing = true
            syncFromSystemClipboard()
        }
    }

    fun stopObserving() {
        val cm = clipboardManager
        if (observing && cm != null) {
            cm.removePrimaryClipChangedListener(clipListener)
        }
        observing = false
    }

    fun syncFromSystemClipboard(): Boolean {
        if (!recordingEnabled) return false
        val cm = clipboardManager ?: return false
        val ctx = appContext ?: return false
        val clip = try {
            cm.primaryClip
        } catch (_: SecurityException) {
            return false
        } ?: return false

        val extras = clip.description?.extras
        val isSensitive = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) ||
            extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        if (isSensitive) return false

        if (clip.itemCount <= 0) return false
        val rawText = runCatching {
            clip.getItemAt(0)?.coerceToText(ctx)?.toString()
        }.onFailure {
            Log.w(TAG, "Failed to coerce clipboard item to text (${it.javaClass.simpleName})")
        }.getOrNull() ?: return false
        if (rawText.isBlank()) return false
        val text = if (rawText.length > MAX_ENTRY_CHARS) rawText.take(MAX_ENTRY_CHARS) else rawText

        val entries = getEntries()
        val currentTop = entries.firstOrNull { !it.pinned }
        if (currentTop?.text == text) return false
        val firstEntry = entries.firstOrNull()
        if (firstEntry != null && firstEntry.pinned && firstEntry.text == text) return false

        return recordWithEntries(text, extractEntities = true, existingList = entries)
    }

    fun getEntries(): List<ClipboardEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isEmpty()) return emptyList()
        val parsed = raw.split('\n')
            .asSequence()
            .filter { it.isNotEmpty() }
            .mapNotNull(::decodeEntry)
            .toList()
        val cutoff = effectiveCutoffMs()
        val valid = if (cutoff != null) {
            parsed.filter { it.pinned || it.timestampMs >= cutoff }
        } else {
            parsed
        }
        val sorted = sortPinnedFirst(valid).take(maxSize)
        if (valid.size != parsed.size) {
            saveEntries(sorted)
        }
        return sorted
    }

    fun pruneExpired(): Boolean {
        val cutoff = effectiveCutoffMs() ?: return false
        val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isEmpty()) return false
        val parsed = raw.split('\n')
            .asSequence()
            .filter { it.isNotEmpty() }
            .mapNotNull(::decodeEntry)
            .toList()
        val valid = parsed.filter { it.pinned || it.timestampMs >= cutoff }
        if (valid.size == parsed.size) return false
        saveEntries(sortPinnedFirst(valid).take(maxSize))
        onChanged()
        return true
    }

    private fun effectiveCutoffMs(): Long? {
        val durationCutoff = retentionDurationMs?.takeIf { it > 0L }?.let { nowProvider() - it }
        val minTs = minTimestampMs
        return when {
            durationCutoff != null && minTs != null -> maxOf(durationCutoff, minTs)
            durationCutoff != null -> durationCutoff
            else -> minTs
        }
    }

    fun record(text: String, extractEntities: Boolean = true): Boolean {
        if (!recordingEnabled || text.isBlank()) return false
        return recordWithEntries(text, extractEntities, getEntries())
    }

    private fun recordWithEntries(
        text: String,
        extractEntities: Boolean,
        existingList: List<ClipboardEntry>,
    ): Boolean {
        val existingByText = existingList.associateBy { it.text }
        val textsToRecord = buildList {
            add(text)
            if (extractEntities) {
                addAll(ClipboardEntityExtractor.extract(text))
            }
        }.distinct()
        val now = nowProvider()

        val recordedEntries = textsToRecord.mapIndexed { idx, itemText ->
            val existingMatch = existingByText[itemText]
            ClipboardEntry(
                id = existingMatch?.id ?: if (idx == 0) "$now-${itemText.hashCode()}" else "$now-${itemText.hashCode()}-$idx",
                text = itemText,
                timestampMs = now,
                pinned = existingMatch?.pinned ?: false,
            )
        }

        val recordedTextSet = textsToRecord.toHashSet()
        val remaining = existingList.filterNot { it.text in recordedTextSet }
        val pinned = buildList {
            addAll(recordedEntries.filter { it.pinned })
            addAll(remaining.filter { it.pinned })
        }
        val unpinned = buildList {
            addAll(recordedEntries.filter { !it.pinned })
            addAll(remaining.filter { !it.pinned })
        }

        val allowedUnpinned = (maxSize - pinned.size).coerceAtLeast(0)
        val combined = pinned + unpinned.take(allowedUnpinned)
        saveEntries(combined)
        onChanged()
        onRecorded(textsToRecord)
        return true
    }

    fun togglePin(id: String) {
        val current = getEntries()
        val target = current.firstOrNull { it.id == id } ?: return
        val toggled = target.copy(pinned = !target.pinned)
        val others = current.filterNot { it.id == id }
        val reordered = if (toggled.pinned) {
            listOf(toggled) + others.filter { it.pinned } + others.filter { !it.pinned }
        } else {
            others.filter { it.pinned } + listOf(toggled) + others.filter { !it.pinned }
        }
        saveEntries(reordered)
        onChanged()
    }

    fun updateText(id: String, newText: String): Boolean {
        if (newText.isBlank()) return false
        val normalized = if (newText.length > MAX_ENTRY_CHARS) newText.take(MAX_ENTRY_CHARS) else newText
        val current = getEntries()
        val targetIndex = current.indexOfFirst { it.id == id }
        if (targetIndex < 0) return false
        val target = current[targetIndex]
        if (target.text == normalized) return true

        val duplicate = current.firstOrNull { it.id != id && it.text == normalized }
        val updated = if (duplicate != null) {
            val merged = target.copy(text = normalized, pinned = target.pinned || duplicate.pinned)
            val replaced = current.mapNotNull { entry ->
                when (entry.id) {
                    id -> merged
                    duplicate.id -> null
                    else -> entry
                }
            }
            sortPinnedFirst(replaced)
        } else {
            current.map { entry ->
                if (entry.id == id) entry.copy(text = normalized) else entry
            }
        }
        saveEntries(updated.take(maxSize))
        onChanged()
        return true
    }

    fun delete(id: String) {
        val updated = getEntries().filterNot { it.id == id }
        saveEntries(updated)
        onChanged()
    }

    fun clearUnpinned() {
        val current = getEntries()
        if (current.none { !it.pinned }) return
        saveEntries(current.filter { it.pinned })
        onChanged()
    }

    fun restorePinnedEntries(pinnedEntries: List<ClipboardEntry>) {
        if (pinnedEntries.isEmpty()) return
        val existing = getEntries()
        val existingByText = existing.associateBy { it.text }
        val normalizedIncoming = pinnedEntries
            .filter { it.text.isNotBlank() }
            .map { entry ->
                val clipped = if (entry.text.length > MAX_ENTRY_CHARS) entry.text.take(MAX_ENTRY_CHARS) else entry.text
                val match = existingByText[clipped]
                ClipboardEntry(
                    id = match?.id ?: entry.id,
                    text = clipped,
                    timestampMs = entry.timestampMs,
                    pinned = true,
                )
            }
            .distinctBy { it.text }
        val incomingTextSet = normalizedIncoming.map { it.text }.toHashSet()
        val remaining = existing.filterNot { it.text in incomingTextSet }
        val combined = sortPinnedFirst(normalizedIncoming + remaining).take(maxSize)
        check(saveEntriesSync(combined)) { "Failed to commit restored pinned clipboard entries" }
        onChanged()
    }

    internal fun captureSnapshot(): String? = prefs.getString(KEY_ENTRIES, null)

    internal fun restoreSnapshot(rawEntries: String?) {
        val editor = prefs.edit()
        if (rawEntries == null) {
            editor.remove(KEY_ENTRIES)
        } else {
            editor.putString(KEY_ENTRIES, rawEntries)
        }
        check(editor.commit()) { "Failed to restore clipboard history snapshot" }
        onChanged()
    }

    private fun sortPinnedFirst(entries: List<ClipboardEntry>): List<ClipboardEntry> =
        entries.filter { it.pinned } + entries.filter { !it.pinned }

    private fun saveEntries(entries: List<ClipboardEntry>) {
        val encoded = entries.joinToString("\n", transform = ::encodeEntry)
        prefs.edit().putString(KEY_ENTRIES, encoded).apply()
    }

    private fun saveEntriesSync(entries: List<ClipboardEntry>): Boolean {
        val encoded = entries.joinToString("\n", transform = ::encodeEntry)
        return prefs.edit().putString(KEY_ENTRIES, encoded).commit()
    }

    private fun encodeEntry(entry: ClipboardEntry): String =
        "${escape(entry.id)}\t${entry.timestampMs}\t${if (entry.pinned) 1 else 0}\t${escape(entry.text)}"

    private fun decodeEntry(raw: String): ClipboardEntry? {
        val parts = raw.split('\t', limit = 4)
        if (parts.size < 4) return null
        val id = unescape(parts[0])
        val timestampMs = parts[1].toLongOrNull() ?: 0L
        val pinned = parts[2] == "1"
        val text = unescape(parts[3])
        if (id.isEmpty() || text.isBlank()) return null
        return ClipboardEntry(id = id, text = text, timestampMs = timestampMs, pinned = pinned)
    }

    private fun escape(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")

    private fun unescape(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '\\' -> sb.append('\\')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i += 1
            }
        }
        return sb.toString()
    }

    companion object {
        private const val TAG = "ClipboardHistoryStore"
        const val PREFS_NAME = "godanist_clipboard_history"
        private const val KEY_ENTRIES = "clipboard_entries_v1"
        const val DEFAULT_MAX_SIZE = 30
        private const val MAX_ENTRY_CHARS = 8192
    }
}
