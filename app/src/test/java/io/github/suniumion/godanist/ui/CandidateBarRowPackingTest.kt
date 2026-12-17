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
        // Non-last Row 0 justifies to fullWidth - reserve
        val row0Sum = rows[0].sumOf { it.widthPx } + (rows[0].size - 1) * divW
        assertEquals(fullWidth - reserve, row0Sum)

        // Intermediate non-last rows (if any) justify to fullWidth
        for (i in 1 until rows.lastIndex) {
            val rowSum = rows[i].sumOf { it.widthPx } + (rows[i].size - 1) * divW
            assertEquals(fullWidth, rowSum)
        }

        // Last row is left-aligned at natural widths (not stretched to fullWidth)
        val lastRow = rows.last()
        val lastRowSum = lastRow.sumOf { it.widthPx } + (lastRow.size - 1) * divW
        assertTrue("Expected last row left-aligned (< $fullWidth), got $lastRowSum", lastRowSum < fullWidth)
        assertTrue(lastRow.all { it.textScaleX == 1.0f })

        // Single row of short candidates also stays left-aligned at natural widths
        val singleShortRow = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(MozcCandidateItem(0, "あ"), MozcCandidateItem(1, "い")),
            fullWidthPx = fullWidth,
            firstRowRightReservePx = reserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )
        assertEquals(1, singleShortRow.size)
        val singleRowSum = singleShortRow[0].sumOf { it.widthPx } + divW
        assertTrue("Expected single short row not stretched (< ${fullWidth - reserve}), got $singleRowSum", singleRowSum < fullWidth - reserve)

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
