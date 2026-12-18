package io.github.suniumion.godanist.extract

/**
 * Length-preserving 1-to-1 character normalizers so span indices computed on normalized text
 * map directly back to UTF-16 offsets in the original string.
 */
internal object TextWidthNormalizer {

    fun toUrlEmailScanText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    '\u3000',
                    '「', '」', '『', '』', '【', '】',
                    '（', '）', '〈', '〉', '《', '》',
                    '［', '］', '、', '。', '！', '？', '・',
                    -> ' '
                    else -> ch
                },
            )
        }
        return sb.toString()
    }

    fun toPhoneAndDigitScanText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    in '０'..'９' -> ('0'.code + (ch.code - '０'.code)).toChar()
                    '＋' -> '+'
                    '－', 'ー', '−', '‐', '―' -> '-'
                    '（' -> '('
                    '）' -> ')'
                    '\u3000', '\u00A0' -> ' '
                    else -> ch
                },
            )
        }
        return sb.toString()
    }
}
