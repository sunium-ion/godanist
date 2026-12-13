package io.github.suniumion.godanist.ui

import io.github.suniumion.godanist.mozc.MozcCandidateItem
import kotlin.math.pow
import kotlin.math.roundToInt

internal object CandidateRowPacker {
    private const val MIN_CHOTAI_SCALE = 0.66f

    private data class CandMetrics(
        val index: Int,
        val item: MozcCandidateItem,
        val textW: Float,
        val descW: Int,
        val natW: Int,
        val minW: Int,
    )

    private data class FitResult(
        val feasible: Boolean,
        val penalty: Double,
        val cells: List<CandidateBarView.PackedCell>,
    )

    fun packIntoJustifiedRows(
        candidates: List<MozcCandidateItem>,
        fullWidthPx: Int,
        firstRowRightReservePx: Int,
        measureTextWidth: (String) -> Float,
        dp: (Int) -> Int,
    ): List<List<CandidateBarView.PackedCell>> {
        val n = candidates.size
        if (n == 0) return emptyList()

        val w0 = (fullWidthPx - firstRowRightReservePx).coerceAtLeast(dp(120))
        val wRest = fullWidthPx.coerceAtLeast(dp(120))
        val divW = dp(1).coerceAtLeast(1)
        val minChipW = dp(44)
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
            val natW = (textW + descW + natPad).roundToInt().coerceAtLeast(minChipW)
            val minW = (textW * MIN_CHOTAI_SCALE + descW + minPad).roundToInt().coerceAtLeast(dp(38))
            CandMetrics(idx, item, textW, descW, natW, minW)
        }

        fun evaluateRow(start: Int, end: Int, targetW: Int, isLastRow: Boolean): FitResult {
            val k = end - start
            val divTotal = (k - 1) * divW
            val avail = (targetW - divTotal).coerceAtLeast(dp(40))
            var sumNat = 0
            var sumMin = 0
            for (i in start until end) {
                sumNat += metrics[i].natW
                sumMin += metrics[i].minW
            }

            if (k > 1 && sumMin > avail) {
                return FitResult(false, Double.POSITIVE_INFINITY, emptyList())
            }

            if (k == 1 && sumNat > avail) {
                val m = metrics[start]
                val scale = if (m.textW > 0f) {
                    ((avail - m.descW - minPad) / m.textW).coerceIn(0.45f, 1.0f)
                } else {
                    1.0f
                }
                return FitResult(
                    feasible = true,
                    penalty = 18.0,
                    cells = listOf(CandidateBarView.PackedCell(m.index, m.item, avail, scale)),
                )
            }

            if (sumNat <= avail) {
                return buildSlackRow(metrics, start, k, avail, sumNat, isLastRow, dp)
            }

            return buildSqueezedRow(metrics, start, k, avail, sumNat, sumMin, minPad)
        }

        val dpCost = DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
        val dpNext = IntArray(n + 1) { n }
        val dpCells = arrayOfNulls<List<CandidateBarView.PackedCell>>(n + 1)
        dpCost[n] = 0.0

        for (i in n - 1 downTo 0) {
            for (j in i + 1..n) {
                val fit = evaluateRow(i, j, wRest, isLastRow = j == n)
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
            val fit0 = evaluateRow(0, j, w0, isLastRow = j == n)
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
        avail: Int,
        sumNat: Int,
        isLastRow: Boolean,
        dp: (Int) -> Int,
    ): FitResult {
        val slack = avail - sumNat
        val widths = IntArray(k)
        if (isLastRow && k == 1 && slack > avail * 0.5) {
            widths[0] = (metrics[start].natW + dp(20)).coerceAtMost(avail)
        } else {
            val perCell = slack / k
            var rem = slack % k
            for (j in 0 until k) {
                val extra = perCell + if (rem > 0) {
                    rem--
                    1
                } else {
                    0
                }
                widths[j] = metrics[start + j].natW + extra
            }
        }
        val slackRatio = slack.toDouble() / avail.toDouble()
        val slackWeight = if (isLastRow) 4.0 else 10.0
        val penalty = (slackRatio * slackWeight).pow(2) + 12.0
        val cells = (0 until k).map { j ->
            val m = metrics[start + j]
            CandidateBarView.PackedCell(m.index, m.item, widths[j], 1.0f)
        }
        return FitResult(true, penalty, cells)
    }

    private fun buildSqueezedRow(
        metrics: List<CandMetrics>,
        start: Int,
        k: Int,
        avail: Int,
        sumNat: Int,
        sumMin: Int,
        minPad: Int,
    ): FitResult {
        val deficit = sumNat - avail
        val totalFlex = (sumNat - sumMin).coerceAtLeast(1)
        val widths = IntArray(k)
        var assigned = 0
        for (j in 0 until k) {
            val m = metrics[start + j]
            val flex = (m.natW - m.minW).coerceAtLeast(0)
            val cut = (deficit.toDouble() * flex / totalFlex).roundToInt().coerceAtMost(flex)
            val w = m.natW - cut
            widths[j] = w
            assigned += w
        }
        var diff = avail - assigned
        var jFix = 0
        while (diff != 0 && jFix < k * 2) {
            val idx = jFix % k
            if (diff > 0) {
                widths[idx] += 1
                diff--
            } else if (widths[idx] > metrics[start + idx].minW) {
                widths[idx] -= 1
                diff++
            }
            jFix++
        }

        val squeezeRatio = deficit.toDouble() / totalFlex.toDouble()
        val penalty = (squeezeRatio * 8.0).pow(2) + 12.0
        val cells = (0 until k).map { j ->
            val m = metrics[start + j]
            val w = widths[j]
            val scale = if (w < m.natW && m.textW > 0f) {
                ((w - m.descW - minPad).toFloat() / m.textW).coerceIn(MIN_CHOTAI_SCALE, 1.0f)
            } else {
                1.0f
            }
            CandidateBarView.PackedCell(m.index, m.item, w, scale)
        }
        return FitResult(true, penalty, cells)
    }
}
