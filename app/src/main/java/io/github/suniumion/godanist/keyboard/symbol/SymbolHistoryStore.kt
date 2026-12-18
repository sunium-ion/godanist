package io.github.suniumion.godanist.keyboard.symbol

import android.content.SharedPreferences

class SymbolHistoryStore(
    private val prefs: SharedPreferences,
    private val maxSize: Int = DEFAULT_MAX_SIZE,
) {
    fun getHistory(): List<String> {
        val raw = prefs.getString(KEY_HISTORY, null).orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split('\n')
            .asSequence()
            .filter { it.isNotEmpty() }
            .map(::unescapeItem)
            .filter { it.isNotBlank() }
            .distinct()
            .take(maxSize)
            .toList()
    }

    fun record(symbol: String) {
        if (symbol.isBlank()) return
        val updated = buildList {
            add(symbol)
            for (existing in getHistory()) {
                if (existing != symbol && size < maxSize) {
                    add(existing)
                }
            }
        }
        val encoded = updated.joinToString("\n", transform = ::escapeItem)
        prefs.edit().putString(KEY_HISTORY, encoded).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun escapeItem(item: String): String =
        item.replace("\\", "\\\\").replace("\n", "\\n")

    private fun unescapeItem(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> sb.append('\n')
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
        const val PREFS_NAME = "godanist_symbol_history"
        private const val KEY_HISTORY = "symbol_history_v1"
        const val DEFAULT_MAX_SIZE = 36
    }
}
