package io.github.suniumion.godanist.ui

import io.github.suniumion.godanist.mozc.MozcCandidateItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateBarRowPackingTest {

    @Test
    fun justifiesRowsWithFirstRowReserveAndAppliesChotaiForLongCandidates() {
        val items = listOf(
            MozcCandidateItem(0, "アルゴリズム", "[全]"),
            MozcCandidateItem(1, "あれば"),
            MozcCandidateItem(2, "あるものだなあ"),
            MozcCandidateItem(3, "あ", "小書き"),
            MozcCandidateItem(4, "ア"),
            MozcCandidateItem(5, "亜"),
        )
        val fullWidth = 360
        val reserve = 40
        val divW = 1

        val rows = CandidateBarView.packIntoJustifiedRows(
            candidates = items,
            fullWidthPx = fullWidth,
            firstRowRightReservePx = reserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )

        assertTrue("Expected at least 2 rows, got ${rows.size}", rows.size >= 2)
        // Row 0 sum of cells + dividers equals fullWidth - reserve
        val row0Sum = rows[0].sumOf { it.widthPx } + (rows[0].size - 1) * divW
        assertEquals(fullWidth - reserve, row0Sum)

        // Row 1 (when not 1-item tail) sum equals fullWidth
        if (rows[1].size >= 2) {
            val row1Sum = rows[1].sumOf { it.widthPx } + (rows[1].size - 1) * divW
            assertEquals(fullWidth, row1Sum)
        }

        // Very long single candidate gets 長体 (textScaleX < 1f) to fit within row width
        val longOnly = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(MozcCandidateItem(0, "とても長い変換候補の文字列テスト")),
            fullWidthPx = 220,
            firstRowRightReservePx = 40,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )
        assertEquals(1, longOnly.size)
        assertTrue("Expected 長体 textScaleX < 1f", longOnly[0][0].textScaleX < 1.0f)
        assertEquals(180, longOnly[0][0].widthPx)
    }
}
