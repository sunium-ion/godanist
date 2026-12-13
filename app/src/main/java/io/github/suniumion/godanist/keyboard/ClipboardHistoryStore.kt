package io.github.suniumion.godanist.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build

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
    @Volatile
    var retentionDurationMs: Long? = null
    @Volatile
    var minTimestampMs: Long? = null
    @Volatile
    var recordingEnabled: Boolean = true

    fun attachSystemClipboard(context: Context) {
        appContext = context.applicationContext
        clipboardManager = appContext?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    fun startObserving() {
        val cm = clipboardManager ?: return
        if (!observing) {
            cm.addPrimaryClipChangedListener(clipListener)
            observing = true
        }
        syncFromSystemClipboard()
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val isSensitive = clip.description?.extras
                ?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
            if (isSensitive) return false
        }

        if (clip.itemCount <= 0) return false
        val rawText = runCatching {
            clip.getItemAt(0)?.coerceToText(ctx)?.toString()
        }.getOrNull() ?: return false
        if (rawText.isBlank()) return false
        val text = if (rawText.length > MAX_ENTRY_CHARS) rawText.take(MAX_ENTRY_CHARS) else rawText

        val currentTop = getEntries().firstOrNull { !it.pinned }
        if (currentTop?.text == text) return false
        val alreadyPinned = getEntries().any { it.pinned && it.text == text }
        if (alreadyPinned && getEntries().firstOrNull()?.text == text) return false

        return record(text)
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

    fun record(text: String): Boolean {
        if (text.isBlank()) return false
        val existingList = getEntries()
        val existingMatch = existingList.firstOrNull { it.text == text }
        val now = nowProvider()
        val entry = ClipboardEntry(
            id = existingMatch?.id ?: "$now-${text.hashCode()}",
            text = text,
            timestampMs = now,
            pinned = existingMatch?.pinned ?: false,
        )

        val remaining = existingList.filterNot { it.text == text }
        val pinned = buildList {
            if (entry.pinned) add(entry)
            addAll(remaining.filter { it.pinned })
        }
        val unpinned = buildList {
            if (!entry.pinned) add(entry)
            addAll(remaining.filter { !it.pinned })
        }

        val allowedUnpinned = (maxSize - pinned.size).coerceAtLeast(0)
        val combined = pinned + unpinned.take(allowedUnpinned)
        saveEntries(combined)
        onChanged()
        return true
    }

    fun togglePin(id: String) {
        val updated = getEntries().map { entry ->
            if (entry.id == id) entry.copy(pinned = !entry.pinned) else entry
        }
        saveEntries(sortPinnedFirst(updated))
        onChanged()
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

    private fun sortPinnedFirst(entries: List<ClipboardEntry>): List<ClipboardEntry> =
        entries.filter { it.pinned } + entries.filter { !it.pinned }

    private fun saveEntries(entries: List<ClipboardEntry>) {
        val encoded = entries.joinToString("\n", transform = ::encodeEntry)
        prefs.edit().putString(KEY_ENTRIES, encoded).apply()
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
        const val PREFS_NAME = "godanist_clipboard_history"
        private const val KEY_ENTRIES = "clipboard_entries_v1"
        const val DEFAULT_MAX_SIZE = 30
        private const val MAX_ENTRY_CHARS = 8192
    }
}
