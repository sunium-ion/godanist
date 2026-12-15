package io.github.suniumion.godanist.theme

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Crisp Canvas-drawn Gboard-style vector icons shared across Godan, QWERTY, and Symbol keyboards.
 */
object KeyboardKeyIcons {

    fun drawBackspace(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        val left = cx - r * 1.12f
        val right = cx + r * 1.05f
        val top = cy - r * 0.72f
        val bottom = cy + r * 0.72f
        val neck = left + r * 0.56f

        path.reset()
        path.moveTo(left, cy)
        path.lineTo(neck, top)
        path.lineTo(right, top)
        path.lineTo(right, bottom)
        path.lineTo(neck, bottom)
        path.close()
        canvas.drawPath(path, paint)

        val xCx = (neck + right) * 0.5f
        val xr = r * 0.30f
        canvas.drawLine(xCx - xr, cy - xr, xCx + xr, cy + xr, paint)
        canvas.drawLine(xCx - xr, cy + xr, xCx + xr, cy - xr, paint)
    }

    fun drawGlobe(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        canvas.drawCircle(cx, cy, r, paint)
        canvas.drawOval(cx - r * 0.46f, cy - r, cx + r * 0.46f, cy + r, paint)
        canvas.drawLine(cx - r, cy, cx + r, cy, paint)
        val latY = r * 0.48f
        val latHalfW = kotlin.math.sqrt((r * r - latY * latY).coerceAtLeast(0f))
        canvas.drawLine(cx - latHalfW, cy - latY, cx + latHalfW, cy - latY, paint)
        canvas.drawLine(cx - latHalfW, cy + latY, cx + latHalfW, cy + latY, paint)
    }

    fun drawUndo(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        val topY = cy - r * 0.42f
        val bottomY = cy + r * 0.44f
        val tipX = cx - r * 0.78f
        val arcRight = cx + r * 0.82f
        val arcLeft = cx + r * 0.02f

        path.reset()
        path.moveTo(tipX, topY)
        path.lineTo(cx + r * 0.42f, topY)
        path.arcTo(arcLeft, topY, arcRight, bottomY, -90f, 180f, false)
        path.lineTo(cx - r * 0.42f, bottomY)
        canvas.drawPath(path, paint)

        val head = r * 0.38f
        path.reset()
        path.moveTo(tipX + head, topY - head)
        path.lineTo(tipX, topY)
        path.lineTo(tipX + head, topY + head)
        canvas.drawPath(path, paint)
    }

    fun drawSpaceBar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
        isHalfWidth: Boolean = false,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        val halfW = if (isHalfWidth) r * 0.62f else r * 1.15f
        val topY = cy - r * 0.14f
        val bottomY = cy + r * 0.28f
        path.reset()
        path.moveTo(cx - halfW, topY)
        path.lineTo(cx - halfW, bottomY)
        path.lineTo(cx + halfW, bottomY)
        path.lineTo(cx + halfW, topY)
        canvas.drawPath(path, paint)
    }

    fun drawArrowHorizontal(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pointRight: Boolean,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        val dir = if (pointRight) 1f else -1f
        val tipX = cx + dir * r * 0.85f
        val tailX = cx - dir * r * 0.85f
        val head = r * 0.48f
        canvas.drawLine(tailX, cy, tipX, cy, paint)
        path.reset()
        path.moveTo(tipX - dir * head, cy - head)
        path.lineTo(tipX, cy)
        path.lineTo(tipX - dir * head, cy + head)
        canvas.drawPath(path, paint)
    }

    fun drawArrowVertical(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pointDown: Boolean,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        val dir = if (pointDown) 1f else -1f
        val tipY = cy + dir * r * 0.85f
        val tailY = cy - dir * r * 0.85f
        val head = r * 0.48f
        canvas.drawLine(cx, tailY, cx, tipY, paint)
        path.reset()
        path.moveTo(cx - head, tipY - dir * head)
        path.lineTo(cx, tipY)
        path.lineTo(cx + head, tipY - dir * head)
        canvas.drawPath(path, paint)
    }

    fun drawTriangleHorizontal(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pointRight: Boolean,
        ink: Int,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.FILL
        paint.color = ink

        val dir = if (pointRight) 1f else -1f
        val tipX = cx + dir * r * 0.78f
        val baseX = cx - dir * r * 0.62f
        val halfH = r * 0.76f
        path.reset()
        path.moveTo(tipX, cy)
        path.lineTo(baseX, cy - halfH)
        path.lineTo(baseX, cy + halfH)
        path.close()
        canvas.drawPath(path, paint)
    }

    fun drawTriangleVertical(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pointDown: Boolean,
        ink: Int,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.FILL
        paint.color = ink

        val dir = if (pointDown) 1f else -1f
        val tipY = cy + dir * r * 0.78f
        val baseY = cy - dir * r * 0.62f
        val halfW = r * 0.76f
        path.reset()
        path.moveTo(cx, tipY)
        path.lineTo(cx - halfW, baseY)
        path.lineTo(cx + halfW, baseY)
        path.close()
        canvas.drawPath(path, paint)
    }

    fun drawBoundaryArrow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        toEnd: Boolean,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        val dir = if (toEnd) 1f else -1f
        val barX = cx + dir * r * 0.68f
        val halfH = r * 0.74f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth
        canvas.drawLine(barX, cy - halfH, barX, cy + halfH, paint)

        paint.style = Paint.Style.FILL
        val tipX = cx + dir * r * 0.42f
        val baseX = cx - dir * r * 0.66f
        val triHalfH = r * 0.64f
        path.reset()
        path.moveTo(tipX, cy)
        path.lineTo(baseX, cy - triHalfH)
        path.lineTo(baseX, cy + triHalfH)
        path.close()
        canvas.drawPath(path, paint)
    }

    fun drawShift(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        filled: Boolean,
        capsLock: Boolean,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.color = ink
        paint.strokeWidth = strokeWidth
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE

        val topY = cy - r * 0.92f
        val wingY = cy + r * 0.08f
        val baseY = cy + (if (capsLock) r * 0.56f else r * 0.78f)
        val wingHalf = r * 0.92f
        val stemHalf = r * 0.42f

        path.reset()
        path.moveTo(cx, topY)
        path.lineTo(cx + wingHalf, wingY)
        path.lineTo(cx + stemHalf, wingY)
        path.lineTo(cx + stemHalf, baseY)
        path.lineTo(cx - stemHalf, baseY)
        path.lineTo(cx - stemHalf, wingY)
        path.lineTo(cx - wingHalf, wingY)
        path.close()
        canvas.drawPath(path, paint)

        if (capsLock) {
            paint.style = Paint.Style.STROKE
            val barY = cy + r * 0.96f
            canvas.drawLine(cx - stemHalf * 1.1f, barY, cx + stemHalf * 1.1f, barY, paint)
        }
    }

    fun drawEnterAction(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        action: EnterAction,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        when (action) {
            EnterAction.SEARCH -> {
                val cr = r * 0.58f
                val ccx = cx - r * 0.16f
                val ccy = cy - r * 0.16f
                canvas.drawCircle(ccx, ccy, cr, paint)
                val offset = cr * 0.72f
                canvas.drawLine(ccx + offset, ccy + offset, cx + r * 0.85f, cy + r * 0.85f, paint)
            }
            EnterAction.SEND -> {
                paint.style = Paint.Style.FILL
                path.reset()
                path.moveTo(cx - r * 0.88f, cy - r * 0.78f)
                path.lineTo(cx + r * 0.95f, cy)
                path.lineTo(cx - r * 0.88f, cy + r * 0.78f)
                path.lineTo(cx - r * 0.46f, cy + r * 0.10f)
                path.lineTo(cx + r * 0.25f, cy)
                path.lineTo(cx - r * 0.46f, cy - r * 0.10f)
                path.close()
                canvas.drawPath(path, paint)
            }
            EnterAction.NEXT, EnterAction.GO -> {
                drawArrowHorizontal(canvas, cx, cy, r, pointRight = true, ink = ink, strokeWidth = strokeWidth, paint = paint, path = path)
            }
            EnterAction.DONE -> {
                path.reset()
                path.moveTo(cx - r * 0.82f, cy + r * 0.05f)
                path.lineTo(cx - r * 0.22f, cy + r * 0.65f)
                path.lineTo(cx + r * 0.88f, cy - r * 0.62f)
                canvas.drawPath(path, paint)
            }
            EnterAction.NEWLINE -> {
                val right = cx + r * 0.88f
                val left = cx - r * 0.82f
                val top = cy - r * 0.58f
                val bottom = cy + r * 0.34f
                path.reset()
                path.moveTo(right, top)
                path.lineTo(right, bottom)
                path.lineTo(left, bottom)
                canvas.drawPath(path, paint)

                val arrow = r * 0.40f
                path.reset()
                path.moveTo(left + arrow, bottom - arrow)
                path.lineTo(left, bottom)
                path.lineTo(left + arrow, bottom + arrow)
                canvas.drawPath(path, paint)
            }
        }
    }

    /**
     * Computes an Enter pill rectangle with a uniform height across all keyboards
     * while adapting width to each key's cell width.
     */
    fun computeEnterPillRect(
        cellWidth: Float,
        cellHeight: Float,
        density: Float,
        outRect: RectF,
    ) {
        val targetH = 34f * density
        val minW = 36f * density
        val maxW = 48f * density
        val cellMaxW = (cellWidth - 8f * density).coerceAtLeast(minW)
        val enterW = (cellWidth * 0.68f).coerceIn(minW, minOf(maxW, cellMaxW))
        val enterH = targetH.coerceAtMost((cellHeight - 4f * density).coerceAtLeast(cellHeight * 0.85f))
        val cx = cellWidth * 0.5f
        val cy = cellHeight * 0.5f
        outRect.set(cx - enterW * 0.5f, cy - enterH * 0.5f, cx + enterW * 0.5f, cy + enterH * 0.5f)
    }

    fun enterPillIconRadius(pillRect: RectF): Float =
        pillRect.height() * 0.27f

    fun cursorTriangleRadius(keyRect: RectF, density: Float): Float =
        minOf(7.2f * density, keyRect.width() * 0.21f, keyRect.height() * 0.21f)

    fun spaceBarRadius(keyRect: RectF, density: Float): Float =
        minOf(9.5f * density, keyRect.width() * 0.22f, keyRect.height() * 0.22f)

    /**
     * Draws a square frame with a cut-out bottom-left corner around Japanese punctuation (`、` / `。`).
     */
    fun drawJapanesePunctuationFrame(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        boxHalf: Float,
        ink: Int,
        strokeWidth: Float,
        paint: Paint,
        path: Path,
    ) {
        val l = cx - boxHalf
        val t = cy - boxHalf
        val r = cx + boxHalf
        val b = cy + boxHalf
        val cr = (boxHalf * 0.18f).coerceAtLeast(1f)
        val cutX = cx - boxHalf * 0.05f
        val cutY = cy + boxHalf * 0.05f

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = ink
        paint.strokeWidth = strokeWidth

        path.reset()
        path.moveTo(l, cutY)
        path.lineTo(l, t + cr)
        path.quadTo(l, t, l + cr, t)
        path.lineTo(r - cr, t)
        path.quadTo(r, t, r, t + cr)
        path.lineTo(r, b - cr)
        path.quadTo(r, b, r - cr, b)
        path.lineTo(cutX, b)
        canvas.drawPath(path, paint)
    }

    /**
     * Draws the bilingual `"あa"` mode-switch key label, highlighting the active script.
     */
    fun drawModeSwitchLabel(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        isJapaneseActive: Boolean,
        largeSizePx: Float,
        smallSizePx: Float,
        ink: Int,
        paint: Paint,
    ) {
        val jpSize = if (isJapaneseActive) largeSizePx else smallSizePx
        val enSize = if (isJapaneseActive) smallSizePx else largeSizePx
        paint.textSize = jpSize
        val wJp = paint.measureText("あ")
        paint.textSize = enSize
        val wEn = paint.measureText("a")
        val startX = cx - (wJp + wEn) * 0.5f
        val dimInk = (ink and 0x00FFFFFF) or (110 shl 24)
        paint.textAlign = Paint.Align.LEFT

        paint.textSize = jpSize
        val fmJp = paint.fontMetrics
        paint.color = if (isJapaneseActive) ink else dimInk
        canvas.drawText("あ", startX, cy - (fmJp.ascent + fmJp.descent) * 0.5f, paint)

        paint.textSize = enSize
        val fmEn = paint.fontMetrics
        paint.color = if (isJapaneseActive) dimInk else ink
        canvas.drawText("a", startX + wJp, cy - (fmEn.ascent + fmEn.descent) * 0.5f, paint)

        paint.textAlign = Paint.Align.CENTER
    }
}
