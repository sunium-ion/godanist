package io.github.suniumion.godanist.mozc

/**
 * Translates `GodanSlotAction.Code(code)` tokens into the ASCII key sequence expected by
 * Mozc's `GODAN_TO_HIRAGANA` composer (`godan-hiragana.tsv`).
 */
object GodanMozcKeyTranslator {

    private val palatalClusterConsonants = setOf("sh", "ch", "j")

    /**
     * @param code `GodanSlotAction.Code.code`
     * @param pendingTailAscii lowercase ASCII pending consonant tail currently in Mozc's preedit
     *                         (e.g. `""`, `"k"`, `"sh"`, `"ky"`).
     */
    fun toMozcKeySequence(code: String, pendingTailAscii: String = ""): String {
        if (code.isEmpty()) return ""
        return when (code) {
            "A" -> "ai"
            "U" -> "uu"
            "E" -> "ei"
            "O" -> "ou"
            "Q" -> "xtu"
            "Y" -> {
                if (pendingTailAscii.isEmpty()) {
                    "iu"
                } else if (pendingTailAscii.endsWith('y') || pendingTailAscii in palatalClusterConsonants) {
                    "uu"
                } else {
                    "^u"
                }
            }
            "Z" -> {
                if (pendingTailAscii.isEmpty()) {
                    "you"
                } else if (pendingTailAscii.endsWith('y') || pendingTailAscii in palatalClusterConsonants) {
                    "ou"
                } else {
                    "|u"
                }
            }
            else -> code
        }
    }
}
