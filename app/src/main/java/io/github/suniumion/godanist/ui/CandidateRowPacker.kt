package io.github.suniumion.godanist.ui

import io.github.suniumion.godanist.mozc.MozcCandidateItem
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

internal object CandidateRowPacker {
    private const val MIN_CHOTAI_SCALE = 0.66f
    private const val TARGET_SLOT_DP = 45

    private data class CandMetrics(
        val index: Int,
        val item: MozcCandidateItem,
        val textW: Float,
        val descW: Int,
        val isFixedSingleChar: Boolean,
        val natPx: Float,
        val natSpan: Int,
        val minSpan: Int,
    )

    private data class FitResult(
        val feasible: Boolean,
        val penalty: Double,
        val cells: List<CandidateBarView.PackedCell>,
    )

    fun standardSlotCount(fullWidthPx: Int, dp: (Int) -> Int): Int {
        val targetSlotW = dp(TARGET_SLOT_DP).coerceAtLeast(1)
        return (fullWidthPx.toFloat() / targetSlotW.toFloat()).roundToInt().coerceAtLeast(4)
    }

    fun gridX(fullWidthPx: Int, totalHalfUnits: Int, gridPos: Int): Int =
        (fullWidthPx * gridPos) / totalHalfUnits

    fun row0ArrowReservePx(fullWidthPx: Int, dp: (Int) -> Int): Int {
        val nSlots = standardSlotCount(fullWidthPx, dp)
        val totalHalf = nSlots * 2
        return fullWidthPx - gridX(fullWidthPx, totalHalf, totalHalf - 2)
    }

    fun packIntoJustifiedRows(
        candidates: List<MozcCandidateItem>,
        fullWidthPx: Int,
        firstRowRightReservePx: Int,
        measureTextWidth: (String) -> Float,
        dp: (Int) -> Int,
    ): List<List<CandidateBarView.PackedCell>> {
        val n = candidates.size
        if (n == 0) return emptyList()

        val nSlots = standardSlotCount(fullWidthPx, dp)
        val totalHalfUnits = nSlots * 2
        val halfSlotW = fullWidthPx.toFloat() / totalHalfUnits.toFloat()
        val row0Cap = if (firstRowRightReservePx > 0) (totalHalfUnits - 2).coerceAtLeast(2) else totalHalfUnits
        val rowRestCap = totalHalfUnits

        val divW = dp(1).coerceAtLeast(1)
        val natPad = dp(18)
        val minPad = dp(12)
        val maxDescW = dp(72)

        val metrics = candidates.mapIndexed { idx, item ->
            val textW = measureTextWidth(item.value)
            val descW = if (item.description.isNotEmpty()) {
                (measureTextWidth(item.description) * 0.65f + dp(4)).roundToInt().coerceAtMost(maxDescW)
            } else {
                0
            }
            val isFixedSingle = item.description.isEmpty() &&
                item.value.codePointCount(0, item.value.length) == 1
            val natPx = textW + descW + natPad
            val minPx = textW * MIN_CHOTAI_SCALE + descW + minPad
            val natSpan = if (isFixedSingle) {
                2
            } else {
                ceil(natPx / halfSlotW).toInt().coerceAtLeast(2)
            }
            val minSpan = if (isFixedSingle) {
                2
            } else {
                ceil(minPx / halfSlotW).toInt().coerceIn(2, natSpan)
            }
            CandMetrics(idx, item, textW, descW, isFixedSingle, natPx, natSpan, minSpan)
        }

        fun evaluateRow(start: Int, end: Int, capHalfUnits: Int, isLastRow: Boolean): FitResult {
            val k = end - start
            var sumNat = 0
            var sumMin = 0
            for (i in start until end) {
                sumNat += metrics[i].natSpan
                sumMin += metrics[i].minSpan
            }

            if (k > 1 && sumMin > capHalfUnits) {
                return FitResult(false, Double.POSITIVE_INFINITY, emptyList())
            }

            if (k == 1 && sumNat > capHalfUnits) {
                val spans = intArrayOf(capHalfUnits)
                return FitResult(
                    feasible = true,
                    penalty = 18.0,
                    cells = buildCellsFromSpans(metrics, start, spans, fullWidthPx, totalHalfUnits, divW, minPad),
                )
            }

            if (sumNat <= capHalfUnits) {
                return buildSlackRow(
                    metrics = metrics,
                    start = start,
                    k = k,
                    capHalfUnits = capHalfUnits,
                    sumNat = sumNat,
                    isLastRow = isLastRow,
                    fullWidthPx = fullWidthPx,
                    totalHalfUnits = totalHalfUnits,
                    halfSlotW = halfSlotW,
                    divW = divW,
                    minPad = minPad,
                )
            }

            return buildSqueezedRow(
                metrics = metrics,
                start = start,
                k = k,
                capHalfUnits = capHalfUnits,
                sumNat = sumNat,
                sumMin = sumMin,
                fullWidthPx = fullWidthPx,
                totalHalfUnits = totalHalfUnits,
                divW = divW,
                minPad = minPad,
            )
        }

        val dpCost = DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
        val dpNext = IntArray(n + 1) { n }
        val dpCells = arrayOfNulls<List<CandidateBarView.PackedCell>>(n + 1)
        dpCost[n] = 0.0

        for (i in n - 1 downTo 0) {
            for (j in i + 1..n) {
                val fit = evaluateRow(i, j, rowRestCap, isLastRow = j == n)
                if (!fit.feasible) break
                val total = fit.penalty + dpCost[j]
                if (total < dpCost[i]) {
                    dpCost[i] = total
                    dpNext[i] = j
                    dpCells[i] = fit.cells
                }
            }
        }

        var bestEnd0 = 1
        var bestTotalCost = Double.POSITIVE_INFINITY
        var bestRow0Cells: List<CandidateBarView.PackedCell> = emptyList()
        for (j in 1..n) {
            val fit0 = evaluateRow(0, j, row0Cap, isLastRow = j == n)
            if (!fit0.feasible) break
            val total = fit0.penalty + dpCost[j]
            if (total < bestTotalCost) {
                bestTotalCost = total
                bestEnd0 = j
                bestRow0Cells = fit0.cells
            }
        }

        val rows = ArrayList<List<CandidateBarView.PackedCell>>()
        rows.add(bestRow0Cells)
        var cur = bestEnd0
        while (cur < n) {
            val next = dpNext[cur]
            val cells = dpCells[cur] ?: break
            rows.add(cells)
            cur = next
        }
        return rows
    }

    private fun buildSlackRow(
        metrics: List<CandMetrics>,
        start: Int,
        k: Int,
        capHalfUnits: Int,
        sumNat: Int,
        isLastRow: Boolean,
        fullWidthPx: Int,
        totalHalfUnits: Int,
        halfSlotW: Float,
        divW: Int,
        minPad: Int,
    ): FitResult {
        val spans = IntArray(k) { j -> metrics[start + j].natSpan }
        val penalty = if (isLastRow) {
            12.0
        } else {
            var slack = capHalfUnits - sumNat
            val stretchable = (0 until k).filter { j -> !metrics[start + j].isFixedSingleChar }
            if (slack > 0 && stretchable.isNotEmpty()) {
                while (slack > 0) {
                    val bestJ = stretchable.maxByOrNull { j ->
                        metrics[start + j].natPx - spans[j] * halfSlotW
                    } ?: break
                    spans[bestJ] += 1
                    slack--
                }
            }
            val slackRatio = (capHalfUnits - sumNat).toDouble() / capHalfUnits.toDouble()
            val unfilledPenalty = if (slack > 0 && stretchable.isEmpty()) 25.0 else 0.0
            (slackRatio * 10.0).pow(2) + 12.0 + unfilledPenalty
        }
        val cells = buildCellsFromSpans(metrics, start, spans, fullWidthPx, totalHalfUnits, divW, minPad)
        return FitResult(true, penalty, cells)
    }

    private fun buildSqueezedRow(
        metrics: List<CandMetrics>,
        start: Int,
        k: Int,
        capHalfUnits: Int,
        sumNat: Int,
        sumMin: Int,
        fullWidthPx: Int,
        totalHalfUnits: Int,
        divW: Int,
        minPad: Int,
    ): FitResult {
        val spans = IntArray(k) { j -> metrics[start + j].natSpan }
        var deficit = sumNat - capHalfUnits
        while (deficit > 0) {
            val bestJ = (0 until k)
                .filter { j -> spans[j] > metrics[start + j].minSpan }
                .maxByOrNull { j -> spans[j] - metrics[start + j].minSpan }
                ?: break
            spans[bestJ] -= 1
            deficit--
        }

        val totalFlex = (sumNat - sumMin).coerceAtLeast(1)
        val squeezeRatio = (sumNat - capHalfUnits).toDouble() / totalFlex.toDouble()
        val penalty = (squeezeRatio * 8.0).pow(2) + 12.0
        val cells = buildCellsFromSpans(metrics, start, spans, fullWidthPx, totalHalfUnits, divW, minPad)
        return FitResult(true, penalty, cells)
    }

    private fun buildCellsFromSpans(
        metrics: List<CandMetrics>,
        start: Int,
        spans: IntArray,
        fullWidthPx: Int,
        totalHalfUnits: Int,
        divW: Int,
        minPad: Int,
    ): List<CandidateBarView.PackedCell> {
        val k = spans.size
        val cells = ArrayList<CandidateBarView.PackedCell>(k)
        var g = 0
        for (j in 0 until k) {
            val m = metrics[start + j]
            val nextG = g + spans[j]
            val spanPx = gridX(fullWidthPx, totalHalfUnits, nextG) - gridX(fullWidthPx, totalHalfUnits, g)
            val cellW = if (j < k - 1) (spanPx - divW).coerceAtLeast(1) else spanPx.coerceAtLeast(1)
            val scale = if (m.isFixedSingleChar || m.textW <= 0f || cellW >= m.natPx) {
                1.0f
            } else {
                val minScale = if (k == 1) 0.45f else MIN_CHOTAI_SCALE
                ((cellW - m.descW - minPad).toFloat() / m.textW).coerceIn(minScale, 1.0f)
            }
            cells.add(CandidateBarView.PackedCell(m.index, m.item, cellW, scale))
            g = nextG
        }
        return cells
    }
}
