package io.github.suniumion.godanist.ui

import io.github.suniumion.godanist.mozc.MozcCandidateItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateBarRowPackingTest {

    @Test
    fun snapsBoundariesToHalfSlotGridAndKeepsOneCharCandidatesFixed() {
        val items = listOf(
            MozcCandidateItem(0, "アルゴリズム", "[全]"),
            MozcCandidateItem(1, "あれば"),
            MozcCandidateItem(2, "あるものだなあ"),
            MozcCandidateItem(3, "あ", "小書き"),
            MozcCandidateItem(4, "ア"),
            MozcCandidateItem(5, "亜"),
            MozcCandidateItem(6, "😀"),
            MozcCandidateItem(7, "テスト候補"),
        )
        val fullWidth = 360
        val arrowReserve = CandidateRowPacker.row0ArrowReservePx(fullWidth) { it }
        val nSlots = CandidateRowPacker.standardSlotCount(fullWidth) { it }
        val totalHalf = nSlots * 2
        val divW = 1

        val validGridPositions = (0..totalHalf).map { g ->
            CandidateRowPacker.gridX(fullWidth, totalHalf, g)
        }.toSet()

        val rows = CandidateBarView.packIntoJustifiedRows(
            candidates = items,
            fullWidthPx = fullWidth,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )

        assertTrue("Expected at least 2 rows, got ${rows.size}", rows.size >= 2)
        // Row 0 stops cleanly at gridX(totalHalf - 2) leaving 1 standard slot for the expand arrow
        val row0ExpectedEnd = CandidateRowPacker.gridX(fullWidth, totalHalf, totalHalf - 2)
        assertEquals(fullWidth - arrowReserve, row0ExpectedEnd)

        // Every divider and row end across all rows lands strictly on a half-slot grid coordinate
        rows.forEachIndexed { rowIdx, row ->
            var cursor = 0
            row.forEachIndexed { cellIdx, cell ->
                val endX = cursor + cell.widthPx
                if (cellIdx < row.lastIndex) {
                    val boundary = endX + divW
                    assertTrue(
                        "Row $rowIdx cell $cellIdx divider at $boundary not on grid $validGridPositions",
                        boundary in validGridPositions,
                    )
                    cursor = boundary
                } else {
                    assertTrue(
                        "Row $rowIdx end at $endX not on grid $validGridPositions",
                        endX in validGridPositions,
                    )
                    if (rowIdx == 0 && rows.size > 1) {
                        assertEquals(row0ExpectedEnd, endX)
                    } else if (rowIdx < rows.lastIndex) {
                        assertEquals(fullWidth, endX)
                    }
                }
            }
        }

        // Unannotated 1-char candidates ("ア", "亜", "😀") must NEVER stretch beyond 1 standard slot (2 half-units)
        val oneCharMaxPx = CandidateRowPacker.gridX(fullWidth, totalHalf, 2)
        val flattened = rows.flatten()
        for (cell in flattened) {
            if (cell.item.description.isEmpty() && cell.item.value.codePointCount(0, cell.item.value.length) == 1) {
                assertTrue(
                    "1-char candidate '${cell.item.value}' stretched to ${cell.widthPx}px (> $oneCharMaxPx)",
                    cell.widthPx <= oneCharMaxPx,
                )
            }
        }

        // Annotated 1-char candidate ("あ" with "小書き") is allowed to exceed 1 standard slot
        val annotatedOneChar = flattened.first { it.item.value == "あ" && it.item.description == "小書き" }
        assertTrue(annotatedOneChar.widthPx >= oneCharMaxPx)

        // Single row of short candidates stays left-aligned at natural grid spans
        val singleShortRow = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(MozcCandidateItem(0, "あ"), MozcCandidateItem(1, "い")),
            fullWidthPx = fullWidth,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )
        assertEquals(1, singleShortRow.size)
        val singleRowSum = singleShortRow[0].sumOf { it.widthPx } + divW
        assertEquals(CandidateRowPacker.gridX(fullWidth, totalHalf, 4), singleRowSum)

        // Very long single candidate gets 長体 (textScaleX < 1f) and fits within Row 0's arrow-reserved width
        val longOnly = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(MozcCandidateItem(0, "とてもとても長い変換候補の文字列テストです")),
            fullWidthPx = 360,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )
        assertEquals(1, longOnly.size)
        assertTrue("Expected 長体 textScaleX < 1f", longOnly[0][0].textScaleX < 1.0f)
        assertEquals(row0ExpectedEnd, longOnly[0][0].widthPx)
    }

    @Test
    fun mixedRowWithSlackStretchesMultiCharButNotOneCharCandidate() {
        val fullWidth = 360
        val arrowReserve = CandidateRowPacker.row0ArrowReservePx(fullWidth) { it }
        val nSlots = CandidateRowPacker.standardSlotCount(fullWidth) { it }
        val totalHalf = nSlots * 2
        val oneCharMaxPx = CandidateRowPacker.gridX(fullWidth, totalHalf, 2)

        val rows = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(
                MozcCandidateItem(0, "あ"),
                MozcCandidateItem(1, "かいう"),
                MozcCandidateItem(2, "とてもとても長い二行目用の変換候補テスト"),
            ),
            fullWidthPx = fullWidth,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )

        assertEquals(2, rows.size)
        // Row 0 has "あ" (fixed at 1 slot) and "かいう" (stretched to fill the rest of Row 0)
        assertEquals(2, rows[0].size)
        assertTrue("Expected 'あ' fixed <= $oneCharMaxPx, got ${rows[0][0].widthPx}", rows[0][0].widthPx <= oneCharMaxPx)
        assertEquals(fullWidth - arrowReserve, rows[0][0].widthPx + 1 + rows[0][1].widthPx)
    }

    @Test
    fun heavyChotaiPenaltyPrefersWrappingInsteadOfSqueezingMultiCharCandidates() {
        val fullWidth = 360
        val arrowReserve = CandidateRowPacker.row0ArrowReservePx(fullWidth) { it }
        val rows = CandidateBarView.packIntoJustifiedRows(
            candidates = listOf(
                MozcCandidateItem(0, "あいうえおかきくけこさ"),
                MozcCandidateItem(1, "たちつてとなにぬ"),
            ),
            fullWidthPx = fullWidth,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { it.length * 16f },
            dp = { it },
        )

        assertEquals(2, rows.size)
        assertEquals(1.0f, rows[0][0].textScaleX, 0.0001f)
        assertEquals(1.0f, rows[1][0].textScaleX, 0.0001f)
    }
}
