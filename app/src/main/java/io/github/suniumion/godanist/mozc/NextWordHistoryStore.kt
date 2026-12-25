package io.github.suniumion.godanist.mozc

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * Persistent local next-word transition store (`nwp_history.tsv`).
 *
 * Complements Mozc's internal `UserHistoryPredictor` by also learning
 * transitions across mixed Mozc + synthetic NWP commits (e.g. `確認 -> しました`,
 * `推しの -> ライブ`) and recalling them even when tapping at the end of existing text.
 */
class NextWordHistoryStore internal constructor(
    private val file: File,
) {
    data class LearnedPrediction(
        val key: String,
        val value: String,
    )

    private data class Entry(
        var count: Int,
        var lastUsedMs: Long,
    )

    private val writeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "nwp-history-io").apply { isDaemon = true }
    }

    private val table = object : LinkedHashMap<String, LinkedHashMap<String, Entry>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkedHashMap<String, Entry>>?): Boolean =
            size > MAX_KEYS
    }

    @Volatile
    private var mutationVersion: Long = 0L

    @Volatile
    private var persistedVersion: Long = 0L

    internal fun hasUnsavedChanges(): Boolean = mutationVersion > persistedVersion

    init {
        loadFromDisk()
    }

    @Synchronized
    fun recordTransition(
        prevToken: String,
        lastToken: String,
        nextToken: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (lastToken.isBlank() || nextToken.isBlank()) return
        if (isBoundaryToken(lastToken) || isBoundaryToken(nextToken)) return

        var changed = false
        if (prevToken.isNotBlank() && !isBoundaryToken(prevToken)) {
            val combinedKey = prevToken + lastToken
            if (combinedKey.length in 2..16) {
                putEntryLocked(combinedKey, nextToken, nowMs)
                changed = true
            }
        }

        if (lastToken.length in 1..12 && lastToken !in BARE_PARTICLES) {
            putEntryLocked(lastToken, nextToken, nowMs)
            changed = true
        }

        if (changed) {
            mutationVersion++
            scheduleSave()
        }
    }

    @Synchronized
    fun predict(
        precedingText: String,
        prevToken: String = "",
        lastToken: String = "",
        maxResults: Int = 8,
        nowMs: Long = System.currentTimeMillis(),
    ): List<LearnedPrediction> {
        if (precedingText.isEmpty() || maxResults <= 0) return emptyList()
        if (isBoundaryChar(precedingText.last())) return emptyList()

        val results = ArrayList<LearnedPrediction>(maxResults)
        val seenValues = HashSet<String>(maxResults * 2)

        fun addForKey(key: String) {
            if (results.size >= maxResults) return
            val entries = table[key] ?: return
            val ranked = entries.entries.sortedByDescending { (_, entry) ->
                val ageDays = ((nowMs - entry.lastUsedMs).coerceAtLeast(0L)) / MS_PER_DAY
                entry.count.toDouble() / (1.0 + ageDays / 14.0)
            }
            for ((value, _) in ranked) {
                if (seenValues.add(value)) {
                    results.add(LearnedPrediction(key = key, value = value))
                    if (results.size >= maxResults) break
                }
            }
        }

        val combinedKey = if (prevToken.isNotEmpty() && lastToken.isNotEmpty()) prevToken + lastToken else ""
        if (combinedKey.isNotEmpty() && precedingText.endsWith(combinedKey)) {
            addForKey(combinedKey)
        }
        if (lastToken.isNotEmpty() && lastToken !in BARE_PARTICLES && precedingText.endsWith(lastToken)) {
            addForKey(lastToken)
        }

        val maxScanLen = minOf(16, precedingText.length)
        for (len in maxScanLen downTo 1) {
            if (results.size >= maxResults) break
            val suffix = precedingText.substring(precedingText.length - len)
            if (suffix == combinedKey || suffix == lastToken) continue
            if (suffix in BARE_PARTICLES) continue
            if (suffix.any { isBoundaryChar(it) }) continue
            addForKey(suffix)
        }

        return results
    }

    @Synchronized
    fun deleteTransition(key: String, value: String) {
        val entries = table[key] ?: return
        if (entries.remove(value) != null) {
            if (entries.isEmpty()) {
                table.remove(key)
            }
            mutationVersion++
            scheduleSave()
        }
    }

    @Synchronized
    fun deleteValueForPreceding(precedingText: String, value: String) {
        if (precedingText.isEmpty() || value.isEmpty()) return
        var removed = false
        val maxScanLen = minOf(16, precedingText.length)
        for (len in maxScanLen downTo 1) {
            val suffix = precedingText.substring(precedingText.length - len)
            val entries = table[suffix] ?: continue
            if (entries.remove(value) != null) {
                if (entries.isEmpty()) {
                    table.remove(suffix)
                }
                removed = true
            }
        }
        if (removed) {
            mutationVersion++
            scheduleSave()
        }
    }

    @Synchronized
    fun clear() {
        table.clear()
        mutationVersion++
        synchronized(diskLock) {
            if (file.exists()) {
                file.delete()
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            if (tmp.exists()) {
                tmp.delete()
            }
        }
        persistedVersion = mutationVersion
    }

    fun flushSync() {
        if (!hasUnsavedChanges()) return
        runCatching {
            writeExecutor.submit { saveSnapshotToDisk() }.get(500L, java.util.concurrent.TimeUnit.MILLISECONDS)
        }.onFailure {
            Log.w(TAG, "Failed to flush next-word history synchronously", it)
        }
    }

    private fun putEntryLocked(key: String, value: String, nowMs: Long) {
        val entries = table.getOrPut(key) {
            object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
                    size > MAX_ENTRIES_PER_KEY
            }
        }
        val existing = entries[value]
        if (existing != null) {
            existing.count += 1
            existing.lastUsedMs = nowMs
        } else {
            entries[value] = Entry(count = 1, lastUsedMs = nowMs)
        }
    }

    private fun scheduleSave() {
        writeExecutor.execute { saveSnapshotToDisk() }
    }

    private val diskLock = Any()

    private fun saveSnapshotToDisk() {
        val (snapshotVersion, snapshot) = synchronized(this) {
            if (mutationVersion <= persistedVersion) return
            val lines = ArrayList<String>()
            for ((key, entries) in table) {
                val safeKey = sanitize(key)
                if (safeKey.isEmpty()) continue
                for ((value, entry) in entries) {
                    val safeVal = sanitize(value)
                    if (safeVal.isEmpty()) continue
                    lines.add("$safeKey\t$safeVal\t${entry.count}\t${entry.lastUsedMs}")
                }
            }
            mutationVersion to lines
        }

        val succeeded = synchronized(diskLock) {
            runCatching {
                AtomicFileWriter.write(file) { out ->
                    val writer = out.bufferedWriter(Charsets.UTF_8)
                    for (line in snapshot) {
                        writer.write(line)
                        writer.newLine()
                    }
                    writer.flush()
                }
            }.onFailure {
                Log.w(TAG, "Failed to save next-word history to ${file.name}", it)
            }.isSuccess
        }
        if (succeeded) {
            synchronized(this) {
                if (snapshotVersion > persistedVersion) {
                    persistedVersion = snapshotVersion
                }
            }
        }
    }

    @Synchronized
    private fun loadFromDisk() {
        if (!file.exists()) return
        runCatching {
            file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val parts = line.split('\t')
                    if (parts.size < 4) return@forEach
                    val key = parts[0]
                    val value = parts[1]
                    val count = parts[2].toIntOrNull() ?: return@forEach
                    val lastUsed = parts[3].toLongOrNull() ?: return@forEach
                    if (key.isEmpty() || value.isEmpty() || count <= 0) return@forEach
                    val entries = table.getOrPut(key) {
                        object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
                            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
                                size > MAX_ENTRIES_PER_KEY
                        }
                    }
                    entries[value] = Entry(count = count, lastUsedMs = lastUsed)
                }
            }
        }.onFailure {
            Log.w(TAG, "Failed to load next-word history from ${file.name}", it)
        }
    }

    private fun isBoundaryToken(token: String): Boolean =
        token.any { isBoundaryChar(it) }

    private fun isBoundaryChar(c: Char): Boolean = c in BOUNDARY_CHARS

    private fun sanitize(s: String): String =
        s.replace("\t", "").replace("\n", "").replace("\r", "")

    companion object {
        private const val TAG = "NextWordHistoryStore"
        private const val MAX_KEYS = 2000
        private const val MAX_ENTRIES_PER_KEY = 12
        private const val MS_PER_DAY = 86_400_000.0

        private val BARE_PARTICLES = setOf("は", "が", "を", "に", "で", "の", "と", "も", "へ", "や")

        private val BOUNDARY_CHARS = setOf(
            '。', '、', '！', '？', '!', '?', '.', ',', '．', '，', '…',
            ' ', '　', '\n', '\r', '\t',
        )

        @Volatile
        private var instance: NextWordHistoryStore? = null

        fun getInstance(context: Context): NextWordHistoryStore =
            instance ?: synchronized(this) {
                instance ?: NextWordHistoryStore(
                    File(MozcDataInitializer.userProfileDir(context), "nwp_history.tsv"),
                ).also { instance = it }
            }
    }
}
