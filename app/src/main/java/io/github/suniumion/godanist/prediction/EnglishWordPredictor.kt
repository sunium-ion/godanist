package io.github.suniumion.godanist.prediction

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.InputStream
import java.util.concurrent.Executors
import kotlin.math.abs

data class EnglishPrediction(
    val word: String,
    val fromHistory: Boolean = false,
)

class EnglishWordPredictor(
    wordsByFrequency: List<String>,
    private val prefs: SharedPreferences? = null,
    private val maxHistoryEntries: Int = DEFAULT_MAX_HISTORY,
) {

    private data class DictEntry(
        val canonical: String,
        val lower: String,
        val stripped: String,
        val baseRankScore: Int,
    )

    private val entries: List<DictEntry>
    private val byFirstChar: Map<Char, List<DictEntry>>
    private val byLengthAndFirstChar: Map<Int, Map<Char, List<DictEntry>>>
    private val byLengthAndSecondChar: Map<Int, Map<Char, List<DictEntry>>>
    private val historyCounts = LinkedHashMap<String, Int>()

    init {
        val seen = HashSet<String>()
        val list = ArrayList<DictEntry>(wordsByFrequency.size)
        wordsByFrequency.forEachIndexed { index, raw ->
            val word = raw.trim()
            if (word.isEmpty()) return@forEachIndexed
            val lower = word.lowercase()
            if (!seen.add(lower)) return@forEachIndexed
            val stripped = stripApostrophe(lower)
            val rankScore = (wordsByFrequency.size - index).coerceAtLeast(1)
            list += DictEntry(
                canonical = word,
                lower = lower,
                stripped = stripped,
                baseRankScore = rankScore,
            )
        }
        entries = list
        byFirstChar = list.groupBy { it.stripped.firstOrNull() ?: '\u0000' }
        byLengthAndFirstChar = list
            .filter { it.stripped.isNotEmpty() }
            .groupBy { it.stripped.length }
            .mapValues { (_, group) -> group.groupBy { it.stripped[0] } }
        byLengthAndSecondChar = list
            .filter { it.stripped.length >= 2 }
            .groupBy { it.stripped.length }
            .mapValues { (_, group) -> group.groupBy { it.stripped[1] } }
        loadHistory()
    }

    fun predict(
        prefix: String,
        maxResults: Int = 12,
        useHistory: Boolean = true,
    ): List<EnglishPrediction> {
        if (maxResults <= 0) return emptyList()
        val clean = prefix.trim()
        if (clean.isEmpty()) return emptyList()
        val lowerPrefix = clean.lowercase()
        val strippedPrefix = stripApostrophe(lowerPrefix)
        if (strippedPrefix.isEmpty()) return emptyList()

        val casingMode = detectCasingMode(clean)
        val scored = ArrayList<Pair<EnglishPrediction, Long>>(maxResults * 2)
        val emitted = HashSet<String>()

        // 1. User history prefix matches
        if (useHistory && historyCounts.isNotEmpty()) {
            for ((word, count) in historyCounts) {
                val wordLower = word.lowercase()
                val wordStripped = stripApostrophe(wordLower)
                if (wordLower.startsWith(lowerPrefix) || wordStripped.startsWith(strippedPrefix)) {
                    val formatted = applyCasing(word, casingMode)
                    if (emitted.add(formatted.lowercase())) {
                        val exactBoost = if (wordLower == lowerPrefix) 50_000L else 0L
                        val score = 100_000L + count * 1_000L + exactBoost
                        scored += EnglishPrediction(formatted, fromHistory = true) to score
                    }
                }
            }
        }

        // 2. Dictionary prefix matches
        val bucket = byFirstChar[strippedPrefix[0]].orEmpty()
        for (entry in bucket) {
            if (entry.lower.startsWith(lowerPrefix) || entry.stripped.startsWith(strippedPrefix)) {
                val formatted = applyCasing(entry.canonical, casingMode)
                if (emitted.add(formatted.lowercase())) {
                    val exactBoost = if (entry.lower == lowerPrefix) 10_000L else 0L
                    val historyBoost = if (useHistory) (historyCounts[entry.canonical] ?: 0) * 500L else 0L
                    val score = entry.baseRankScore.toLong() + exactBoost + historyBoost
                    scored += EnglishPrediction(formatted, fromHistory = false) to score
                }
            }
        }

        // 3. Lightweight 1-edit typo fallback when prefix matches are sparse
        if (scored.size < 3 && strippedPrefix.length >= 3) {
            val c0 = strippedPrefix[0]
            val c1 = strippedPrefix[1]
            val checkedStripped = HashSet<String>()
            val minLen = (strippedPrefix.length - 1).coerceAtLeast(1)
            val maxLen = strippedPrefix.length + 1
            for (len in minLen..maxLen) {
                val firstBuckets = byLengthAndFirstChar[len]
                val secondBuckets = byLengthAndSecondChar[len]
                val candidateLists = arrayOf(
                    firstBuckets?.get(c0),
                    firstBuckets?.get(c1),
                    secondBuckets?.get(c0),
                    secondBuckets?.get(c1),
                )
                for (bucketList in candidateLists) {
                    if (bucketList == null) continue
                    for (entry in bucketList) {
                        if (entry.stripped == strippedPrefix || !checkedStripped.add(entry.stripped)) continue
                        if (isEditDistanceOne(strippedPrefix, entry.stripped)) {
                            val formatted = applyCasing(entry.canonical, casingMode)
                            if (emitted.add(formatted.lowercase())) {
                                val score = (entry.baseRankScore / 4).toLong().coerceAtLeast(1L)
                                scored += EnglishPrediction(formatted, fromHistory = false) to score
                            }
                        }
                    }
                }
            }
        }

        return scored
            .sortedByDescending { it.second }
            .take(maxResults)
            .map { it.first }
    }

    fun recordUsage(word: String) {
        val clean = word.trim()
        if (clean.length < 2 || !clean.any { it.isLetter() }) return
        val existingKey = historyCounts.keys.firstOrNull { it.equals(clean, ignoreCase = true) }
        val key = existingKey ?: clean
        val nextCount = (historyCounts[key] ?: 0) + 1
        historyCounts.remove(key)
        historyCounts[key] = nextCount
        while (historyCounts.size > maxHistoryEntries) {
            val oldestKey = historyCounts.keys.firstOrNull() ?: break
            historyCounts.remove(oldestKey)
        }
        saveHistory()
    }

    fun removeUsage(word: String) {
        val clean = word.trim()
        val key = historyCounts.keys.firstOrNull { it.equals(clean, ignoreCase = true) } ?: return
        historyCounts.remove(key)
        saveHistory()
    }

    fun clearHistory() {
        historyCounts.clear()
        prefs?.edit()?.remove(KEY_HISTORY)?.apply()
    }

    fun reloadHistory() {
        historyCounts.clear()
        loadHistory()
    }

    private fun loadHistory() {
        val raw = prefs?.getString(KEY_HISTORY, null).orEmpty()
        if (raw.isEmpty()) return
        raw.split('\n').forEach { line ->
            val parts = line.split('\t')
            if (parts.size >= 2) {
                val word = parts[0].trim()
                val count = parts[1].toIntOrNull() ?: 1
                if (word.isNotEmpty() && count > 0) {
                    historyCounts[word] = count
                }
            }
        }
    }

    private fun saveHistory() {
        val editor = prefs?.edit() ?: return
        val encoded = historyCounts.entries.joinToString("\n") { (w, c) ->
            val safe = w.replace("\t", " ").replace("\n", " ").replace("\r", " ")
            "$safe\t$c"
        }
        editor.putString(KEY_HISTORY, encoded).apply()
    }

    private enum class CasingMode {
        LOWER,
        CAPITALIZED,
        ALL_CAPS,
    }

    private fun detectCasingMode(prefix: String): CasingMode {
        val letters = prefix.filter { it.isLetter() }
        if (letters.isEmpty()) return CasingMode.LOWER
        if (letters.length >= 2 && letters.all { it.isUpperCase() }) return CasingMode.ALL_CAPS
        if (letters[0].isUpperCase()) return CasingMode.CAPITALIZED
        return CasingMode.LOWER
    }

    private fun applyCasing(canonical: String, mode: CasingMode): String = when (mode) {
        CasingMode.ALL_CAPS -> canonical.uppercase()
        CasingMode.CAPITALIZED -> {
            if (canonical.any { it.isUpperCase() }) {
                canonical
            } else {
                canonical.replaceFirstChar { it.titlecase() }
            }
        }
        CasingMode.LOWER -> canonical
    }

    private fun stripApostrophe(text: String): String =
        text.replace("'", "").replace("’", "")

    private fun isEditDistanceOne(a: String, b: String): Boolean {
        val lenA = a.length
        val lenB = b.length
        if (abs(lenA - lenB) > 1) return false

        if (lenA == lenB) {
            var diffs = 0
            var i = 0
            while (i < lenA) {
                if (a[i] != b[i]) {
                    // Check adjacent transposition
                    if (diffs == 0 && i + 1 < lenA && a[i] == b[i + 1] && a[i + 1] == b[i]) {
                        diffs++
                        i += 2
                        continue
                    }
                    diffs++
                    if (diffs > 1) return false
                }
                i++
            }
            return diffs == 1
        }

        val shorter = if (lenA < lenB) a else b
        val longer = if (lenA < lenB) b else a
        var i = 0
        var j = 0
        var skipped = false
        while (i < shorter.length && j < longer.length) {
            if (shorter[i] != longer[j]) {
                if (skipped) return false
                skipped = true
                j++
            } else {
                i++
                j++
            }
        }
        return true
    }

    companion object {
        private const val TAG = "EnglishWordPredictor"
        const val PREFS_NAME = "godanist_english_history"
        private const val KEY_HISTORY = "en_word_history_v1"
        private const val DEFAULT_MAX_HISTORY = 500
        private const val ASSET_FILE = "en_words.txt"

        private val loadExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "english-dict-load").apply { isDaemon = true }
        }

        fun loadAsync(
            context: Context,
            onLoaded: (EnglishWordPredictor) -> Unit,
        ) {
            val appContext = context.applicationContext
            val mainHandler = Handler(Looper.getMainLooper())
            loadExecutor.execute {
                val predictor = fromAssets(appContext)
                mainHandler.post { onLoaded(predictor) }
            }
        }

        fun fromAssets(context: Context): EnglishWordPredictor {
            val words = runCatching {
                context.assets.open(ASSET_FILE).use(::readWordList)
            }.onFailure {
                Log.w(TAG, "Failed to load English word list from asset $ASSET_FILE", it)
            }.getOrDefault(emptyList())
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return EnglishWordPredictor(words, prefs)
        }

        fun readWordList(stream: InputStream): List<String> =
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .toList()
            }

        fun extractTrailingWord(textBeforeCursor: String): String {
            if (textBeforeCursor.isEmpty()) return ""
            var start = textBeforeCursor.length
            while (start > 0) {
                val ch = textBeforeCursor[start - 1]
                if (ch in 'a'..'z' || ch in 'A'..'Z' || ch == '\'' || ch == '’') {
                    start--
                } else {
                    break
                }
            }
            val token = textBeforeCursor.substring(start)
            return if (token.any { it.isLetter() }) token else ""
        }
    }
}
