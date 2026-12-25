package io.github.suniumion.godanist.mozc

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Output
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Preedit

internal object MozcSnapshotConverter {

    data class ConversionResult(
        val snapshot: MozcUiSnapshot,
        val segmentCount: Int,
        val highlightedSegmentIndex: Int,
        val pendingTailAscii: String,
        val focusedCandidateId: Int,
    )

    fun toSnapshot(
        output: Output,
        highlightColor: Int,
        committedOverride: String? = null,
        deletePrecedingOverride: Int? = null,
        replaceSelection: Boolean = false,
        unconsumedFallbackAction: MozcUiSnapshot.FallbackAction? = null,
        isNwpRequest: Boolean = false,
        unconsumedLiteralText: String? = null,
    ): ConversionResult {
        val rawPreeditBuilder = StringBuilder()
        var spannablePreedit: SpannableStringBuilder? = null
        var segmentCount = 0
        var highlightedIndex = -1
        if (output.hasPreedit() && output.preedit.segmentCount > 0) {
            segmentCount = output.preedit.segmentCount
            val sb = SpannableStringBuilder()
            output.preedit.segmentList.forEachIndexed { idx, seg ->
                val start = sb.length
                val text = seg.value
                sb.append(text)
                rawPreeditBuilder.append(text)
                val end = sb.length
                when (seg.annotation) {
                    Preedit.Segment.Annotation.HIGHLIGHT -> {
                        highlightedIndex = idx
                        sb.setSpan(BackgroundColorSpan(highlightColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    Preedit.Segment.Annotation.UNDERLINE -> {
                        sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    else -> Unit
                }
            }
            spannablePreedit = sb
        }

        val rawPreedit = rawPreeditBuilder.toString()
        val pendingTail = extractPendingTailAscii(rawPreedit)

        val committed = committedOverride ?: if (output.hasResult() && output.result.value.isNotEmpty()) {
            output.result.value
        } else {
            null
        }

        val deletePreceding = deletePrecedingOverride ?: if (output.hasDeletionRange() && output.deletionRange.length > 0) {
            output.deletionRange.length
        } else {
            0
        }

        val candidateList = if (output.hasAllCandidateWords()) output.allCandidateWords else null
        val candidates = candidateList?.candidatesList?.map { cw ->
            val rawDesc = if (cw.hasAnnotation()) cw.annotation.description else ""
            MozcCandidateItem(
                id = cw.id,
                value = cw.value,
                description = CandidateAnnotationFormatter.format(cw.value, rawDesc),
            )
        }.orEmpty()
        val focusedIdx = if (candidateList != null && candidateList.hasFocusedIndex()) {
            candidateList.focusedIndex
        } else {
            -1
        }
        val focusedCandidateId = when {
            focusedIdx in candidates.indices -> candidates[focusedIdx].id
            candidates.isNotEmpty() -> candidates.first().id
            else -> -1
        }

        val snapshot = MozcUiSnapshot(
            consumed = output.consumed,
            preeditText = spannablePreedit,
            rawPreedit = rawPreedit,
            hasPreedit = rawPreedit.isNotEmpty(),
            pendingTailAscii = pendingTail,
            committedText = committed,
            deletePrecedingLength = deletePreceding,
            candidates = candidates,
            focusedCandidateIndex = focusedIdx,
            isZeroQuery = rawPreedit.isEmpty() && candidates.isNotEmpty(),
            isNwpContext = rawPreedit.isEmpty() && (isNwpRequest || committed != null),
            replaceSelection = replaceSelection,
            unconsumedFallbackAction = unconsumedFallbackAction,
            unconsumedLiteralText = unconsumedLiteralText,
        )
        return ConversionResult(
            snapshot = snapshot,
            segmentCount = segmentCount,
            highlightedSegmentIndex = highlightedIndex,
            pendingTailAscii = pendingTail,
            focusedCandidateId = focusedCandidateId,
        )
    }

    fun extractRawPreedit(output: Output): String {
        if (!output.hasPreedit() || output.preedit.segmentCount == 0) return ""
        return buildString {
            for (seg in output.preedit.segmentList) {
                append(seg.value)
            }
        }
    }

    fun extractPendingTailAscii(rawPreedit: String): String {
        if (rawPreedit.isEmpty()) return ""
        var i = rawPreedit.length
        while (i > 0) {
            val c = rawPreedit[i - 1]
            if (c in 'a'..'z' || c in 'ａ'..'ｚ') {
                i--
            } else {
                break
            }
        }
        if (i == rawPreedit.length) return ""
        return rawPreedit.substring(i).map { c ->
            if (c in 'ａ'..'ｚ') (c.code - 0xFEE0).toChar() else c
        }.joinToString("")
    }
}
