package io.github.suniumion.godanist.ui

import io.github.suniumion.godanist.mozc.MozcCandidateItem
import kotlin.math.ceil
import kotlin.math.roundToInt

internal object CandidateRowPacker {
    private const val MIN_CHOTAI_SCALE = 0.66f
    private const val TARGET_SLOT_DP = 45

    private class CandMetrics(
        val index: Int,
        val item: MozcCandidateItem,
        val textW: Float,
        val descW: Int,
        val isFixedSingleChar: Boolean,
        val natPx: Float,
        val natSpan: Int,
        val minSpan: Int,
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
        val reservedHalfUnits = if (firstRowRightReservePx > 0) {
            (firstRowRightReservePx.toFloat() / halfSlotW).roundToInt().coerceIn(1, (totalHalfUnits - 2).coerceAtLeast(1))
        } else {
            0
        }
        val row0Cap = (totalHalfUnits - reservedHalfUnits).coerceAtLeast(2)
        val rowRestCap = totalHalfUnits

        val divW = dp(1).coerceAtLeast(1)
        val natPad = dp(18)
        val minPad = dp(12)
        val maxDescW = dp(72)

        val metrics = Array(n) { idx ->
            val item = candidates[idx]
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

        val spansBuf = IntArray((totalHalfUnits / 2 + 2).coerceAtLeast(2))

        fun evaluateRowPenalty(
            start: Int,
            end: Int,
            capHalfUnits: Int,
            sumNat: Int,
            sumMin: Int,
            hasStretchable: Boolean,
            isLastRow: Boolean,
            maxAllowedPenalty: Double,
        ): Double {
            val k = end - start
            if (k == 1 && sumNat > capHalfUnits) {
                return 18.0
            }
            if (sumNat <= capHalfUnits) {
                if (isLastRow) return 12.0
                val slack = capHalfUnits - sumNat
                val slackRatio = slack.toDouble() / capHalfUnits.toDouble()
                val s = slackRatio * 10.0
                val unfilledPenalty = if (slack > 0 && !hasStretchable) 25.0 else 0.0
                return s * s + 12.0 + unfilledPenalty
            }

            // Squeezed row: lower-bound prune before running squeeze distribution
            val totalFlex = (sumNat - sumMin).coerceAtLeast(1)
            val squeezeRatio = (sumNat - capHalfUnits).toDouble() / totalFlex.toDouble()
            val sq = squeezeRatio * 10.0
            val basePenalty = sq * sq + 12.0
            if (basePenalty >= maxAllowedPenalty) {
                return Double.POSITIVE_INFINITY
            }

            computeSqueezedSpans(metrics, start, k, sumNat - capHalfUnits, spansBuf)
            var chotaiPenalty = 0.0
            var g = 0
            for (j in 0 until k) {
                val m = metrics[start + j]
                val nextG = g + spansBuf[j]
                val spanPx = gridX(fullWidthPx, totalHalfUnits, nextG) - gridX(fullWidthPx, totalHalfUnits, g)
                val cellW = if (j < k - 1) (spanPx - divW).coerceAtLeast(1) else spanPx.coerceAtLeast(1)
                val scale = computeTextScaleX(m, cellW, k, minPad)
                val comp = (1.0 - scale).coerceAtLeast(0.0)
                if (comp > 0.0) {
                    val c = comp * 26.0
                    chotaiPenalty += 14.0 + c * c
                    if (basePenalty + chotaiPenalty >= maxAllowedPenalty) {
                        return Double.POSITIVE_INFINITY
                    }
                }
                g = nextG
            }
            return basePenalty + chotaiPenalty
        }

        // Bottom-up DP for rows 1..end (row 0 uses row0Cap separately, so i = 0 is skipped)
        val dpCost = DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
        val dpNext = IntArray(n + 1) { n }
        dpCost[n] = 0.0

        for (i in n - 1 downTo 1) {
            var bestCost = Double.POSITIVE_INFINITY
            var bestJ = n
            var sumNat = 0
            var sumMin = 0
            var hasStretchable = false
            for (j in i + 1..n) {
                val m = metrics[j - 1]
                sumNat += m.natSpan
                sumMin += m.minSpan
                if (!m.isFixedSingleChar) hasStretchable = true
                if (j - i > 1 && sumMin > rowRestCap) break

                val tailCost = dpCost[j]
                val rowPenalty = evaluateRowPenalty(
                    start = i,
                    end = j,
                    capHalfUnits = rowRestCap,
                    sumNat = sumNat,
                    sumMin = sumMin,
                    hasStretchable = hasStretchable,
                    isLastRow = j == n,
                    maxAllowedPenalty = bestCost - tailCost,
                )
                val total = rowPenalty + tailCost
                if (total < bestCost) {
                    bestCost = total
                    bestJ = j
                }
            }
            dpCost[i] = bestCost
            dpNext[i] = bestJ
        }

        // Row 0 with arrow-reserved capacity
        var bestEnd0 = 1
        var bestTotalCost = Double.POSITIVE_INFINITY
        var sumNat0 = 0
        var sumMin0 = 0
        var hasStretchable0 = false
        for (j in 1..n) {
            val m = metrics[j - 1]
            sumNat0 += m.natSpan
            sumMin0 += m.minSpan
            if (!m.isFixedSingleChar) hasStretchable0 = true
            if (j > 1 && sumMin0 > row0Cap) break

            val tailCost = dpCost[j]
            val rowPenalty = evaluateRowPenalty(
                start = 0,
                end = j,
                capHalfUnits = row0Cap,
                sumNat = sumNat0,
                sumMin = sumMin0,
                hasStretchable = hasStretchable0,
                isLastRow = j == n,
                maxAllowedPenalty = bestTotalCost - tailCost,
            )
            val total = rowPenalty + tailCost
            if (total < bestTotalCost) {
                bestTotalCost = total
                bestEnd0 = j
            }
        }

        // Reconstruct PackedCells only for the winning rows
        val rows = ArrayList<List<CandidateBarView.PackedCell>>()
        rows.add(
            buildRowCells(
                metrics = metrics,
                start = 0,
                end = bestEnd0,
                capHalfUnits = row0Cap,
                isLastRow = bestEnd0 == n,
                fullWidthPx = fullWidthPx,
                totalHalfUnits = totalHalfUnits,
                halfSlotW = halfSlotW,
                divW = divW,
                minPad = minPad,
                spansBuf = spansBuf,
            ),
        )
        var cur = bestEnd0
        while (cur < n) {
            val next = dpNext[cur]
            rows.add(
                buildRowCells(
                    metrics = metrics,
                    start = cur,
                    end = next,
                    capHalfUnits = rowRestCap,
                    isLastRow = next == n,
                    fullWidthPx = fullWidthPx,
                    totalHalfUnits = totalHalfUnits,
                    halfSlotW = halfSlotW,
                    divW = divW,
                    minPad = minPad,
                    spansBuf = spansBuf,
                ),
            )
            cur = next
        }
        return rows
    }

    private fun computeSqueezedSpans(
        metrics: Array<CandMetrics>,
        start: Int,
        k: Int,
        initialDeficit: Int,
        spansBuf: IntArray,
    ) {
        for (j in 0 until k) {
            spansBuf[j] = metrics[start + j].natSpan
        }
        var deficit = initialDeficit
        while (deficit > 0) {
            var bestJ = -1
            var bestFlex = 0
            for (j in 0 until k) {
                val flex = spansBuf[j] - metrics[start + j].minSpan
                if (flex > bestFlex) {
                    bestFlex = flex
                    bestJ = j
                }
            }
            if (bestJ < 0) break
            spansBuf[bestJ] -= 1
            deficit--
        }
    }

    private fun buildRowCells(
        metrics: Array<CandMetrics>,
        start: Int,
        end: Int,
        capHalfUnits: Int,
        isLastRow: Boolean,
        fullWidthPx: Int,
        totalHalfUnits: Int,
        halfSlotW: Float,
        divW: Int,
        minPad: Int,
        spansBuf: IntArray,
    ): List<CandidateBarView.PackedCell> {
        val k = end - start
        var sumNat = 0
        for (j in 0 until k) {
            val nat = metrics[start + j].natSpan
            spansBuf[j] = nat
            sumNat += nat
        }

        if (k == 1 && sumNat > capHalfUnits) {
            spansBuf[0] = capHalfUnits
        } else if (sumNat <= capHalfUnits) {
            if (!isLastRow) {
                var slack = capHalfUnits - sumNat
                while (slack > 0) {
                    var bestJ = -1
                    var bestScore = Float.NEGATIVE_INFINITY
                    for (j in 0 until k) {
                        val m = metrics[start + j]
                        if (m.isFixedSingleChar) continue
                        val score = m.natPx - spansBuf[j] * halfSlotW
                        if (score > bestScore) {
                            bestScore = score
                            bestJ = j
                        }
                    }
                    if (bestJ < 0) break
                    spansBuf[bestJ] += 1
                    slack--
                }
            }
        } else {
            computeSqueezedSpans(metrics, start, k, sumNat - capHalfUnits, spansBuf)
        }

        val cells = ArrayList<CandidateBarView.PackedCell>(k)
        var g = 0
        for (j in 0 until k) {
            val m = metrics[start + j]
            val nextG = g + spansBuf[j]
            val spanPx = gridX(fullWidthPx, totalHalfUnits, nextG) - gridX(fullWidthPx, totalHalfUnits, g)
            val cellW = if (j < k - 1) (spanPx - divW).coerceAtLeast(1) else spanPx.coerceAtLeast(1)
            val scale = computeTextScaleX(m, cellW, k, minPad)
            cells.add(CandidateBarView.PackedCell(m.index, m.item, cellW, scale))
            g = nextG
        }
        return cells
    }

    private fun computeTextScaleX(
        m: CandMetrics,
        cellW: Int,
        rowItemCount: Int,
        minPad: Int,
    ): Float {
        if (m.isFixedSingleChar || m.textW <= 0f || cellW >= m.natPx) {
            return 1.0f
        }
        val minScale = if (rowItemCount == 1) 0.45f else MIN_CHOTAI_SCALE
        return ((cellW - m.descW - minPad).toFloat() / m.textW).coerceIn(minScale, 1.0f)
    }
}
