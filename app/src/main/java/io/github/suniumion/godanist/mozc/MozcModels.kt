package io.github.suniumion.godanist.mozc

data class MozcCandidateItem(
    val id: Int,
    val value: String,
    val description: String = "",
    val isSyntheticNwp: Boolean = false,
    val isEnglishPrediction: Boolean = false,
    val isOtpCandidate: Boolean = false,
    val learnedHistoryKey: String? = null,
)

data class MozcUiSnapshot(
    val consumed: Boolean,
    val preeditText: CharSequence?,
    val rawPreedit: String,
    val hasPreedit: Boolean,
    val pendingTailAscii: String,
    val committedText: String?,
    val deletePrecedingLength: Int,
    val candidates: List<MozcCandidateItem>,
    val focusedCandidateIndex: Int,
    val isZeroQuery: Boolean,
    val isNwpContext: Boolean = false,
    val replaceSelection: Boolean = false,
    val unconsumedFallbackAction: FallbackAction? = null,
    val unconsumedLiteralText: String? = null,
) {
    enum class FallbackAction {
        BACKSPACE,
        ENTER,
        SPACE,
        CURSOR_LEFT,
        CURSOR_RIGHT,
    }
}
