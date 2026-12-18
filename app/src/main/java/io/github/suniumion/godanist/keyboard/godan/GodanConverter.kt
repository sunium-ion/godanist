package io.github.suniumion.godanist.keyboard.godan

/**
 * Stateless preedit engine for the Godan layout (used for unit verification and preview rendering).
 */
object GodanConverter {
    private val vowelSuffixTable: Map<String, String> = mapOf(
        "$" to "aっ",
        "%" to "iっ",
        "&" to "uっ",
        "=" to "eっ",
        "@" to "oっ",
        "<" to "aん",
        ">" to "iん",
        "{" to "uん",
        "}" to "eん",
        "~" to "oん",
        "A" to "aい",
        "U" to "uう",
        "E" to "eい",
        "O" to "oう",
    )

    private val baseTable: Map<String, String> = buildMap {
        put("a", "あ"); put("i", "い"); put("u", "う"); put("e", "え"); put("o", "お")

        put("ka", "か"); put("ki", "き"); put("ku", "く"); put("ke", "け"); put("ko", "こ")
        put("ga", "が"); put("gi", "ぎ"); put("gu", "ぐ"); put("ge", "げ"); put("go", "ご")

        put("sa", "さ"); put("si", "し"); put("shi", "し"); put("su", "す"); put("se", "せ"); put("so", "そ")
        put("za", "ざ"); put("zi", "じ"); put("ji", "じ"); put("zu", "ず"); put("ze", "ぜ"); put("zo", "ぞ")

        put("ta", "た"); put("ti", "ち"); put("chi", "ち"); put("tu", "つ"); put("tsu", "つ"); put("te", "て"); put("to", "と")
        put("da", "だ"); put("di", "ぢ"); put("du", "づ"); put("dzu", "づ"); put("de", "で"); put("do", "ど")

        put("na", "な"); put("ni", "に"); put("nu", "ぬ"); put("ne", "ね"); put("no", "の")
        put("ha", "は"); put("hi", "ひ"); put("hu", "ふ"); put("fu", "ふ"); put("he", "へ"); put("ho", "ほ")
        put("ba", "ば"); put("bi", "び"); put("bu", "ぶ"); put("be", "べ"); put("bo", "ぼ")
        put("pa", "ぱ"); put("pi", "ぴ"); put("pu", "ぷ"); put("pe", "ぺ"); put("po", "ぽ")
        put("ma", "ま"); put("mi", "み"); put("mu", "む"); put("me", "め"); put("mo", "も")
        put("ya", "や"); put("yi", "い"); put("yu", "ゆ"); put("ye", "いぇ"); put("yo", "よ")
        put("ra", "ら"); put("ri", "り"); put("ru", "る"); put("re", "れ"); put("ro", "ろ")
        put("wa", "わ"); put("wi", "うぃ"); put("wu", "う"); put("we", "うぇ"); put("wo", "を")

        put("ca", "か"); put("ci", "し"); put("cu", "く"); put("ce", "せ"); put("co", "こ")
        put("qa", "くぁ"); put("qi", "くぃ"); put("qu", "く"); put("qe", "くぇ"); put("qo", "くぉ")

        put("kya", "きゃ"); put("kyi", "きぃ"); put("kyu", "きゅ"); put("kye", "きぇ"); put("kyo", "きょ")
        put("gya", "ぎゃ"); put("gyi", "ぎぃ"); put("gyu", "ぎゅ"); put("gye", "ぎぇ"); put("gyo", "ぎょ")
        put("sha", "しゃ"); put("shi", "し"); put("shu", "しゅ"); put("she", "しぇ"); put("sho", "しょ")
        put("sya", "しゃ"); put("syi", "しぃ"); put("syu", "しゅ"); put("sye", "しぇ"); put("syo", "しょ")
        put("ja", "じゃ"); put("ji", "じ"); put("ju", "じゅ"); put("je", "じぇ"); put("jo", "じょ")
        put("jya", "じゃ"); put("jyi", "じぃ"); put("jyu", "じゅ"); put("jye", "じぇ"); put("jyo", "じょ")
        put("zya", "じゃ"); put("zyi", "じぃ"); put("zyu", "じゅ"); put("zye", "じぇ"); put("zyo", "じょ")
        put("cha", "ちゃ"); put("chi", "ち"); put("chu", "ちゅ"); put("che", "ちぇ"); put("cho", "ちょ")
        put("tya", "ちゃ"); put("tyi", "ちぃ"); put("tyu", "ちゅ"); put("tye", "ちぇ"); put("tyo", "ちょ")
        put("cya", "ちゃ"); put("cyi", "ちぃ"); put("cyu", "ちゅ"); put("cye", "ちぇ"); put("cyo", "ちょ")
        put("dya", "ぢゃ"); put("dyi", "ぢぃ"); put("dyu", "ぢゅ"); put("dye", "ぢぇ"); put("dyo", "ぢょ")
        put("nya", "にゃ"); put("nyi", "にぃ"); put("nyu", "にゅ"); put("nye", "にぇ"); put("nyo", "にょ")
        put("hya", "ひゃ"); put("hyi", "ひぃ"); put("hyu", "ひゅ"); put("hye", "ひぇ"); put("hyo", "ひょ")
        put("bya", "びゃ"); put("byi", "びぃ"); put("byu", "びゅ"); put("bye", "びぇ"); put("byo", "びょ")
        put("pya", "ぴゃ"); put("pyi", "ぴぃ"); put("pyu", "ぴゅ"); put("pye", "ぴぇ"); put("pyo", "ぴょ")
        put("mya", "みゃ"); put("myi", "みぃ"); put("myu", "みゅ"); put("mye", "みぇ"); put("myo", "みょ")
        put("rya", "りゃ"); put("ryi", "りぃ"); put("ryu", "りゅ"); put("rye", "りぇ"); put("ryo", "りょ")

        put("fa", "ふぁ"); put("fi", "ふぃ"); put("fu", "ふ"); put("fe", "ふぇ"); put("fo", "ふぉ")
        put("fya", "ふゃ"); put("fyi", "ふぃ"); put("fyu", "ふゅ"); put("fye", "ふぇ"); put("fyo", "ふょ")
        put("va", "ゔぁ"); put("vi", "ゔぃ"); put("vu", "ゔ"); put("ve", "ゔぇ"); put("vo", "ゔぉ")
        put("vya", "ゔゃ"); put("vyi", "ゔぃ"); put("vyu", "ゔゅ"); put("vye", "ゔぇ"); put("vyo", "ゔょ")
        put("tsa", "つぁ"); put("tsi", "つぃ"); put("tsu", "つ"); put("tse", "つぇ"); put("tso", "つぉ")
        put("dza", "づぁ"); put("dzi", "づぃ"); put("dzu", "づ"); put("dze", "づぇ"); put("dzo", "づぉ")
        put("tha", "てゃ"); put("thi", "てぃ"); put("thu", "てゅ"); put("the", "てぇ"); put("tho", "てょ")
        put("dha", "でゃ"); put("dhi", "でぃ"); put("dhu", "でゅ"); put("dhe", "でぇ"); put("dho", "でょ")
        put("twa", "とぁ"); put("twi", "とぃ"); put("twu", "とぅ"); put("twe", "とぇ"); put("two", "とぉ")
        put("dwa", "どぁ"); put("dwi", "どぃ"); put("dwu", "どぅ"); put("dwe", "どぇ"); put("dwo", "どぉ")
        put("kwa", "くぁ"); put("kwi", "くぃ"); put("kwu", "くぅ"); put("kwe", "くぇ"); put("kwo", "くぉ")
        put("gwa", "ぐぁ"); put("gwi", "ぐぃ"); put("gwu", "ぐぅ"); put("gwe", "ぐぇ"); put("gwo", "ぐぉ")
        put("wha", "うぁ"); put("whi", "うぃ"); put("whu", "う"); put("whe", "うぇ"); put("who", "うぉ")
        put("swa", "すぁ"); put("swi", "すぃ"); put("swu", "すぅ"); put("swe", "すぇ"); put("swo", "すぉ")
        put("zwa", "ずぁ"); put("zwi", "ずぃ"); put("zwu", "ずぅ"); put("zwe", "ずぇ"); put("zwo", "ずぉ")

        put("la", "ぁ"); put("li", "ぃ"); put("lu", "ぅ"); put("le", "ぇ"); put("lo", "ぉ")
        put("xa", "ぁ"); put("xi", "ぃ"); put("xu", "ぅ"); put("xe", "ぇ"); put("xo", "ぉ")
        put("lya", "ゃ"); put("lyi", "ぃ"); put("lyu", "ゅ"); put("lye", "ぇ"); put("lyo", "ょ")
        put("xya", "ゃ"); put("xyi", "ぃ"); put("xyu", "ゅ"); put("xye", "ぇ"); put("xyo", "ょ")
        put("ltu", "っ"); put("ltsu", "っ"); put("xtu", "っ"); put("xtsu", "っ")
        put("lka", "ヵ"); put("lke", "ヶ")
        put("xka", "ヵ"); put("xke", "ヶ")
        put("lwa", "ゎ"); put("xwa", "ゎ")
    }

    private val consonantPrefixes: Set<String> = buildSet {
        for (romaji in baseTable.keys) {
            val consonantPart = romaji.takeWhile { it !in "aiueo" }
            for (len in 1..consonantPart.length) {
                add(consonantPart.substring(0, len))
            }
        }
    }

    private val toggleCycleMap: Map<Char, Char> = buildMap {
        fun cycle(vararg chars: Char) {
            for (i in chars.indices) {
                put(chars[i], chars[(i + 1) % chars.size])
            }
        }
        cycle('あ', 'ぁ'); cycle('い', 'ぃ'); cycle('う', 'ぅ', 'ゔ'); cycle('え', 'ぇ'); cycle('お', 'ぉ')
        cycle('か', 'が'); cycle('き', 'ぎ'); cycle('く', 'ぐ'); cycle('け', 'げ'); cycle('こ', 'ご')
        cycle('さ', 'ざ'); cycle('し', 'じ'); cycle('す', 'ず'); cycle('せ', 'ぜ'); cycle('そ', 'ぞ')
        cycle('た', 'だ'); cycle('ち', 'ぢ'); cycle('つ', 'っ', 'づ'); cycle('て', 'で'); cycle('と', 'ど')
        cycle('は', 'ば', 'ぱ'); cycle('ひ', 'び', 'ぴ'); cycle('ふ', 'ぶ', 'ぷ'); cycle('へ', 'べ', 'ぺ'); cycle('ほ', 'ぼ', 'ぽ')
        cycle('や', 'ゃ'); cycle('ゆ', 'ゅ'); cycle('よ', 'ょ')
        cycle('わ', 'ゎ')
        cycle('ゝ', 'ゞ')
    }

    private val dakutenMap: Map<Char, Char> = mapOf(
        'か' to 'が', 'が' to 'か',
        'き' to 'ぎ', 'ぎ' to 'き',
        'く' to 'ぐ', 'ぐ' to 'く',
        'け' to 'げ', 'げ' to 'け',
        'こ' to 'ご', 'ご' to 'こ',
        'さ' to 'ざ', 'ざ' to 'さ',
        'し' to 'じ', 'じ' to 'し',
        'す' to 'ず', 'ず' to 'す',
        'せ' to 'ぜ', 'ぜ' to 'せ',
        'そ' to 'ぞ', 'ぞ' to 'そ',
        'た' to 'だ', 'だ' to 'た',
        'ち' to 'ぢ', 'ぢ' to 'ち',
        'つ' to 'づ', 'づ' to 'つ',
        'て' to 'で', 'で' to 'て',
        'と' to 'ど', 'ど' to 'と',
        'は' to 'ば', 'ば' to 'は', 'ぱ' to 'ば',
        'ひ' to 'び', 'び' to 'ひ', 'ぴ' to 'び',
        'ふ' to 'ぶ', 'ぶ' to 'ふ', 'ぷ' to 'ぶ',
        'へ' to 'べ', 'べ' to 'へ', 'ぺ' to 'べ',
        'ほ' to 'ぼ', 'ぼ' to 'ほ', 'ぽ' to 'ぼ',
        'う' to 'ゔ', 'ゔ' to 'う',
        'ゝ' to 'ゞ', 'ゞ' to 'ゝ',
    )

    private val handakutenMap: Map<Char, Char> = mapOf(
        'は' to 'ぱ', 'ば' to 'ぱ', 'ぱ' to 'は',
        'ひ' to 'ぴ', 'び' to 'ぴ', 'ぴ' to 'ひ',
        'ふ' to 'ぷ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
        'へ' to 'ぺ', 'べ' to 'ぺ', 'ぺ' to 'へ',
        'ほ' to 'ぽ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
    )

    private val smallMap: Map<Char, Char> = mapOf(
        'あ' to 'ぁ', 'ぁ' to 'あ',
        'い' to 'ぃ', 'ぃ' to 'い',
        'う' to 'ぅ', 'ぅ' to 'う',
        'え' to 'ぇ', 'ぇ' to 'え',
        'お' to 'ぉ', 'ぉ' to 'お',
        'つ' to 'っ', 'っ' to 'つ',
        'や' to 'ゃ', 'ゃ' to 'や',
        'ゆ' to 'ゅ', 'ゅ' to 'ゆ',
        'よ' to 'ょ', 'ょ' to 'よ',
        'わ' to 'ゎ', 'ゎ' to 'わ',
        'か' to 'ヵ', 'ヵ' to 'か',
        'け' to 'ヶ', 'ヶ' to 'け',
    )

    private val palatalClusterConsonants = setOf("sh", "ch", "j")

    fun applyCode(composing: String, code: String): String {
        if (code.isEmpty()) return composing

        if (code in setOf("*", "\"", "'", "`")) {
            val (head, pending) = splitPendingTail(composing)
            if (pending.isNotEmpty()) {
                return composing
            }
            val lastChar = head.lastOrNull() ?: return composing
            val replacement = when (code) {
                "*" -> toggleCycleMap[lastChar]
                "\"" -> dakutenMap[lastChar]
                "'" -> handakutenMap[lastChar]
                "`" -> smallMap[lastChar]
                else -> null
            } ?: return composing
            return head.dropLast(1) + replacement
        }

        if (code == "Q") {
            return flush(composing) + "っ"
        }
        if (code == "\\") {
            val (head, pending) = splitPendingTail(composing)
            return if (pending == "n") {
                head + "ん"
            } else {
                composing + "ん"
            }
        }

        val vowelPattern = when (code) {
            "a", "i", "u", "e", "o" -> code
            else -> vowelSuffixTable[code]
        }
        if (vowelPattern != null) {
            return resolveVowelPattern(composing, vowelPattern)
        }

        when (code) {
            "#" -> return resolvePalatal(composing, vowel = "a", appendU = false, standalone = "ゃ")
            "+" -> return resolvePalatal(composing, vowel = "i", appendU = false, standalone = "ぃ")
            "^" -> return resolvePalatal(composing, vowel = "u", appendU = false, standalone = "ゅ")
            "_" -> return resolvePalatal(composing, vowel = "e", appendU = false, standalone = "ぇ")
            "|" -> return resolvePalatal(composing, vowel = "o", appendU = false, standalone = "ょ")
            "Y" -> return resolvePalatal(composing, vowel = "u", appendU = true, standalone = "いう")
            "Z" -> return resolvePalatal(composing, vowel = "o", appendU = true, standalone = "よう")
        }

        val (head, pending) = splitPendingTail(composing)
        if (pending == "n" && code == "n") {
            return head + "ん"
        }
        if (pending.isNotEmpty()) {
            val combined = pending + code
            if (combined in consonantPrefixes) {
                return head + toFullwidthLowercase(combined)
            }
            if (pending == "n") {
                return head + "ん" + toFullwidthLowercase(code)
            }
            if ((pending.last() == code.first() || (pending == "t" && code == "ch")) && pending.last() != 'n') {
                return head + "っ" + toFullwidthLowercase(code)
            }
        }
        return composing + toFullwidthLowercase(code)
    }

    fun applyLiteral(composing: String, literal: String): String {
        return flush(composing) + literal
    }

    fun flush(composing: String): String {
        val (head, pending) = splitPendingTail(composing)
        return if (pending == "n") head + "ん" else composing
    }

    private fun resolveVowelPattern(composing: String, pattern: String): String {
        val (head, pending) = splitPendingTail(composing)
        val mainVowel = pattern.first().toString()
        val trailing = pattern.substring(1)
        val kana = if (pending.isEmpty()) {
            baseTable.getValue(mainVowel)
        } else {
            resolveConsonantPlusVowel(pending, mainVowel)
        }
        return head + kana + trailing
    }

    private fun resolvePalatal(
        composing: String,
        vowel: String,
        appendU: Boolean,
        standalone: String,
    ): String {
        val (head, pending) = splitPendingTail(composing)
        if (pending.isEmpty()) {
            return head + standalone
        }
        val nucleus = when {
            pending.endsWith('y') || pending in palatalClusterConsonants -> {
                resolveConsonantPlusVowel(pending, vowel)
            }
            baseTable.containsKey(pending + "y" + vowel) -> {
                baseTable.getValue(pending + "y" + vowel)
            }
            else -> {
                val fallbackVowel = when (vowel) {
                    "o", "e" -> "e"
                    else -> "i"
                }
                resolveConsonantPlusVowel(pending, fallbackVowel)
            }
        }
        return if (appendU) head + nucleus + "う" else head + nucleus
    }

    private fun resolveConsonantPlusVowel(pending: String, vowel: String): String {
        baseTable[pending + vowel]?.let { return it }
        for (split in 1 until pending.length) {
            val tail = pending.substring(split)
            baseTable[tail + vowel]?.let { tailKana ->
                return toFullwidthLowercase(pending.substring(0, split)) + tailKana
            }
        }
        return toFullwidthLowercase(pending) + baseTable.getValue(vowel)
    }

    private fun splitPendingTail(composing: String): Pair<String, String> {
        var index = composing.length
        while (index > 0 && composing[index - 1] in 'ａ'..'ｚ') {
            index--
        }
        if (index == composing.length) {
            return composing to ""
        }
        val head = composing.substring(0, index)
        val pendingHalfwidth = composing.substring(index).map { ch ->
            (ch.code - FULLWIDTH_OFFSET).toChar()
        }.joinToString("")
        return head to pendingHalfwidth
    }

    private fun toFullwidthLowercase(text: String): String =
        text.map { ch ->
            if (ch in 'a'..'z') (ch.code + FULLWIDTH_OFFSET).toChar() else ch
        }.joinToString("")

    private const val FULLWIDTH_OFFSET = 0xFEE0
}
