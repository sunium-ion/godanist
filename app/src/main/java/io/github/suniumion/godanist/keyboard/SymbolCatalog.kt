package io.github.suniumion.godanist.keyboard

import android.content.SharedPreferences

enum class SymbolMajorCategory(val label: String) {
    HISTORY("履歴"),
    SYMBOLS("記号"),
    KAOMOJI("顔文字"),
    EMOJI("絵文字"),
}

data class SymbolSubCategory(
    val id: String,
    val label: String,
    val items: List<String>,
    val directCommit: Boolean = false,
)

object SymbolCatalog {

    val symbolSubCategories: List<SymbolSubCategory> = listOf(
        SymbolSubCategory(
            id = "general",
            label = "一般",
            items = listOf(
                "!", "?", "@", "#", "&", "*",
                "%", "$", "+", "-", "=", "/",
                "\\", "|", "_", ":", ";", "\"",
                "'", "`", "^", "~", ".", ",",
                "(", ")", "[", "]", "{", "}",
                "<", ">", "§", "¶", "†", "‡",
                "°", "′", "″", "〃",
            ),
        ),
        SymbolSubCategory(
            id = "fullwidth",
            label = "全角",
            items = listOf(
                "、", "。", "！", "？", "・", "…",
                "ー", "〜", "「", "」", "『", "』",
                "（", "）", "【", "】", "［", "］",
                "｛", "｝", "〈", "〉", "《", "》",
                "〔", "〕", "＠", "＃", "＆", "＊",
                "％", "＄", "￥", "＋", "−", "＝",
                "／", "＼", "｜", "＿", "：", "；",
                "＂", "＇", "｀", "＾", "〒", "々",
                "〆", "※",
            ),
        ),
        SymbolSubCategory(
            id = "brackets",
            label = "括弧",
            items = listOf(
                "(", ")", "[", "]", "{", "}",
                "<", ">", "\"", "'",
                "「", "」", "『", "』", "【", "】",
                "〈", "〉", "《", "》", "〔", "〕",
                "≪", "≫",
            ),
        ),
        SymbolSubCategory(
            id = "arrows",
            label = "矢印",
            items = listOf(
                "→", "←", "↑", "↓", "↔", "↕",
                "⇒", "⇐", "⇑", "⇓", "⇔", "⇕",
                "↗", "↘", "↙", "↖", "➔", "➜",
                "➡", "⬅", "⬆", "⬇", "↩", "↪",
                "↻", "↺", "⇄", "⇅", "⇆", "➔",
            ).distinct(),
        ),
        SymbolSubCategory(
            id = "math",
            label = "数学",
            items = listOf(
                "+", "-", "×", "÷", "=", "≠",
                "≒", "<", ">", "≦", "≧", "±",
                "∞", "√", "∴", "∵", "∠", "⊥",
                "⌒", "∂", "∇", "≡", "∈", "∋",
                "⊆", "⊇", "⊂", "⊃", "∪", "∩",
                "∧", "∨", "¬", "∀", "∃", "∑",
                "∏", "∫", "‰", "℃", "℉", "π",
            ),
        ),
        SymbolSubCategory(
            id = "shapes",
            label = "図形",
            items = listOf(
                "○", "●", "◎", "△", "▲", "▽",
                "▼", "□", "■", "◇", "◆", "☆",
                "★", "♪", "♫", "♭", "♯", "✓",
                "✔", "✕", "✖", "♠", "♥", "♦",
                "♣", "♤", "♡", "♢", "♧", "☀",
                "☁", "☂", "☃", "◌", "◈", "✦",
            ),
        ),
        SymbolSubCategory(
            id = "numbers",
            label = "数字",
            items = listOf(
                "①", "②", "③", "④", "⑤", "⑥",
                "⑦", "⑧", "⑨", "⑩", "⑪", "⑫",
                "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ", "Ⅴ", "Ⅵ",
                "Ⅶ", "Ⅷ", "Ⅸ", "Ⅹ", "ⅰ", "ⅱ",
                "ⅲ", "ⅳ", "ⅴ", "ⅵ", "ⅶ", "ⅷ",
                "ⅸ", "ⅹ", "½", "⅓", "⅔", "¼",
                "¾", "₀", "₁", "₂", "²", "³",
            ),
        ),
        SymbolSubCategory(
            id = "greek",
            label = "ギリシャ",
            items = listOf(
                "α", "β", "γ", "δ", "ε", "ζ",
                "η", "θ", "ι", "κ", "λ", "μ",
                "ν", "ξ", "ο", "π", "ρ", "σ",
                "τ", "υ", "φ", "χ", "ψ", "ω",
                "Α", "Β", "Γ", "Δ", "Ε", "Ζ",
                "Η", "Θ", "Ι", "Κ", "Λ", "Μ",
                "Ν", "Ξ", "Ο", "Π", "Ρ", "Σ",
                "Τ", "Υ", "Φ", "Χ", "Ψ", "Ω",
            ),
        ),
    )

    val kaomojiSubCategories: List<SymbolSubCategory> = listOf(
        SymbolSubCategory(
            id = "kaomoji_happy",
            label = "喜",
            directCommit = true,
            items = listOf(
                "(^^)", "(^_^)", "(*^_^*)",
                "(^o^)", "(≧▽≦)", "(´▽｀)",
                "ヽ(=´▽`=)ﾉ", "(●´ω｀●)", "(*´∀｀*)",
                "(๑˃̵ᴗ˂̵)و", "(*ﾟ▽ﾟ*)", "ヽ(´▽｀)/",
                "(^ω^)", "(*^^)v", "(・∀・)",
            ),
        ),
        SymbolSubCategory(
            id = "kaomoji_surprise",
            label = "驚・困",
            directCommit = true,
            items = listOf(
                "(ﾟДﾟ)", "(・_・;)", "(^^;)",
                "(´・ω・`)", "(；´Д｀)", "(°_°)",
                "(ﾟдﾟ)！", "(´；ω；`)", "(T_T)",
                "(ノД`)・゜・。", "(´-ω-`)", "(-_-;)",
                "(;´д｀)", "(?_?)", "(ﾟ∀ﾟ)",
            ),
        ),
        SymbolSubCategory(
            id = "kaomoji_greeting",
            label = "挨拶・他",
            directCommit = true,
            items = listOf(
                "m(_ _)m", "(｀・ω・´)ゞ", "(*´∀｀)ノ",
                "( ^_^)/~~~", "(*ﾟ▽ﾟ)ﾉ", "(´∀｀*)ﾉ",
                "(_ _)", "(-.-)Zzz", "(˘ω˘)",
                "(ง •̀_•́)ง", "φ(..)メモメモ", "( ^^) _旦~~",
                "＼(^o^)／", "(・ω・)ノ", "( ˘ω˘ )ｽﾔｧ",
            ),
        ),
    )

    val emojiSubCategories: List<SymbolSubCategory> = listOf(
        SymbolSubCategory(
            id = "emoji_face",
            label = "顔・反応",
            directCommit = true,
            items = listOf(
                "😀", "😁", "😂", "🤣", "😊", "😇",
                "🙂", "😉", "😍", "🥰", "😘", "😋",
                "😎", "🤔", "😮", "😢", "😭", "😡",
                "😱", "😴", "👍", "👎", "👏", "🙏",
                "🤝", "✌️", "🤞", "💪", "❤️", "💔",
                "✨", "🔥", "🎉", "💯", "💢", "💦",
            ),
        ),
        SymbolSubCategory(
            id = "emoji_life",
            label = "生活・自然",
            directCommit = true,
            items = listOf(
                "☀️", "🌤️", "☁️", "🌧️", "⛈️", "❄️",
                "🌈", "🌸", "🌻", "🍀", "🐶", "🐱",
                "🐰", "🐻", "🍎", "🍊", "🍓", "🍰",
                "☕", "🍵", "🍺", "🍙", "🍜", "🍣",
                "🏠", "🚃", "🚗", "✈️", "📱", "💻",
                "⌚", "📷", "🎵", "📚", "✏️", "🎁",
            ),
        ),
    )

    private val directCommitSet: Set<String> by lazy {
        buildSet {
            kaomojiSubCategories.forEach { addAll(it.items) }
            emojiSubCategories.forEach { addAll(it.items) }
        }
    }

    fun subCategoriesFor(major: SymbolMajorCategory): List<SymbolSubCategory> = when (major) {
        SymbolMajorCategory.HISTORY -> emptyList()
        SymbolMajorCategory.SYMBOLS -> symbolSubCategories
        SymbolMajorCategory.KAOMOJI -> kaomojiSubCategories
        SymbolMajorCategory.EMOJI -> emojiSubCategories
    }

    fun isDirectCommitSymbol(symbol: String): Boolean {
        if (symbol in directCommitSet) return true
        if (symbol.contains('\uFE0F')) return true
        var i = 0
        while (i < symbol.length) {
            val cp = symbol.codePointAt(i)
            if (cp >= 0x1F000) return true
            i += Character.charCount(cp)
        }
        return false
    }
}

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
        private const val KEY_HISTORY = "symbol_history_v1"
        const val DEFAULT_MAX_SIZE = 48
    }
}
