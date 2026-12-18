package io.github.suniumion.godanist.clipboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.view.Gravity
import android.view.TouchDelegate
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.GboardDefaultPalette

/**
 * Custom ViewGroup for a single clipboard card that measures up to [MAX_LINES] lines, avoids
 * overlapping the bottom-right edit button, and renders a 1.5-line vertical downward fade-out
 * when content overflows.
 */
internal class ClipboardCardView(context: Context) : ViewGroup(context) {

    private val density = resources.displayMetrics.density

    val textView = TextView(context).apply {
        maxLines = MAX_LINES
        ellipsize = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        gravity = Gravity.TOP or Gravity.START
    }

    val editButton = ImageView(context).apply {
        setImageResource(R.drawable.ic_edit_24)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = context.getString(R.string.clipboard_edit_button_desc)
        val pad = dp(5)
        setPadding(pad, pad, pad, pad)
        isClickable = true
        isFocusable = true
    }

    private var normalBgColor: Int = GboardDefaultPalette.light.key
    private var pressedBgColor: Int = GboardDefaultPalette.light.keyPressed
    private var cardStrokeColor: Int = 0
    private var cardStrokeWidthPx: Int = 0
    private var lastIconTint: Int = Int.MIN_VALUE
    private var lastIconPressedBg: Int = Int.MIN_VALUE
    private var hasBgApplied = false

    private var visibleLineCount = 0
    private var extraBottomForEdit = false
    private var showBottomFade = false
    private var lastLineTopPx = 0f
    private var lastLineBottomPx = 0f

    private val fadePaint = Paint()
    private val solidMaskPaint = Paint()
    private val clipRect = RectF()
    private val clipPath = Path()
    private val editHitRect = Rect()
    private var cachedFadeTopY = Float.NaN
    private var cachedFadeBottomY = Float.NaN
    private var cachedFadeBgColor = 0

    init {
        addView(textView)
        addView(editButton)
    }

    fun updateAppearance(
        normalBg: Int,
        pressedBg: Int,
        strokeColor: Int,
        strokeWidthPx: Int,
        iconTint: Int,
        iconPressedBg: Int,
    ) {
        if (!hasBgApplied ||
            normalBgColor != normalBg ||
            pressedBgColor != pressedBg ||
            cardStrokeColor != strokeColor ||
            cardStrokeWidthPx != strokeWidthPx
        ) {
            hasBgApplied = true
            normalBgColor = normalBg
            pressedBgColor = pressedBg
            cardStrokeColor = strokeColor
            cardStrokeWidthPx = strokeWidthPx
            background = KeyboardViewUtils.roundedStateDrawable(
                normalColor = normalBg,
                pressedColor = pressedBg,
                radiusPx = dp(8).toFloat(),
                strokeColor = strokeColor,
                strokeWidth = strokeWidthPx,
            )
        }
        if (lastIconTint != iconTint) {
            lastIconTint = iconTint
            editButton.imageTintList = ColorStateList.valueOf(iconTint)
        }
        if (lastIconPressedBg != iconPressedBg) {
            lastIconPressedBg = iconPressedBg
            editButton.background = KeyboardViewUtils.roundedStateDrawable(
                normalColor = 0x00000000,
                pressedColor = iconPressedBg,
                radiusPx = dp(8).toFloat(),
            )
        }
        invalidate()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val totalWidth = if (widthMode == MeasureSpec.UNSPECIFIED) {
            dp(180)
        } else {
            MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
        }
        val padH = dp(10)
        val padTop = dp(8)
        val padBottom = dp(8)
        val editSize = dp(26)
        val editInsetEnd = dp(3)
        val editGapPx = dp(4)
        val minCardHeight = dp(44)

        val textAvailWidth = (totalWidth - padH * 2).coerceAtLeast(1)
        textView.measure(
            MeasureSpec.makeMeasureSpec(textAvailWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val editSpec = MeasureSpec.makeMeasureSpec(editSize, MeasureSpec.EXACTLY)
        editButton.measure(editSpec, editSpec)

        val layout = textView.layout
        val totalLineCount = layout?.lineCount ?: 0
        visibleLineCount = totalLineCount.coerceAtMost(MAX_LINES)
        val lastVisibleLineIndex = (visibleLineCount - 1).coerceAtLeast(0)
        val textLen = textView.text?.length ?: 0
        val isOverflowed = layout != null && (
            totalLineCount > MAX_LINES ||
                (visibleLineCount >= MAX_LINES && layout.getLineEnd(lastVisibleLineIndex) < textLen)
            )
        val lastLineRight = if (layout != null && visibleLineCount > 0) {
            layout.getLineRight(lastVisibleLineIndex)
        } else {
            0f
        }
        val editLeftInText = (totalWidth - editInsetEnd - editSize - padH).toFloat()
        val collidesWithEdit = lastLineRight > (editLeftInText - editGapPx)

        extraBottomForEdit = visibleLineCount > 0 && collidesWithEdit
        showBottomFade = isOverflowed

        val extraBottomPx = if (extraBottomForEdit) dp(20) else 0
        val desiredHeight = maxOf(
            padTop + textView.measuredHeight + extraBottomPx + padBottom,
            minCardHeight,
        )
        setMeasuredDimension(totalWidth, resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        val padH = dp(10)
        val padTop = dp(8)
        val editSize = dp(26)
        val editInsetEnd = dp(3)
        val editInsetBottom = dp(2)

        val textLeft = padH
        val textTop = if (visibleLineCount == 1 && !extraBottomForEdit) {
            ((h - textView.measuredHeight) / 2).coerceAtLeast(padTop)
        } else {
            padTop
        }
        textView.layout(
            textLeft,
            textTop,
            textLeft + textView.measuredWidth,
            textTop + textView.measuredHeight,
        )

        val editLeft = (w - editInsetEnd - editSize).coerceAtLeast(0)
        val editTop = if (visibleLineCount == 1 && !extraBottomForEdit) {
            ((h - editSize) / 2).coerceAtLeast(0)
        } else {
            (h - editInsetBottom - editSize).coerceAtLeast(0)
        }
        editButton.layout(editLeft, editTop, editLeft + editSize, editTop + editSize)

        val layout = textView.layout
        if (layout != null && visibleLineCount > 0) {
            val lastIdx = visibleLineCount - 1
            lastLineTopPx = textTop + layout.getLineTop(lastIdx).toFloat()
            lastLineBottomPx = minOf(
                textTop + layout.getLineBottom(lastIdx).toFloat(),
                (textTop + textView.measuredHeight).toFloat(),
            )
        } else {
            lastLineTopPx = textTop.toFloat()
            lastLineBottomPx = textTop.toFloat()
        }

        val delegateMargin = dp(6)
        editButton.getHitRect(editHitRect)
        editHitRect.inset(-delegateMargin, -delegateMargin)
        touchDelegate = TouchDelegate(editHitRect, editButton)
    }

    override fun dispatchDraw(canvas: Canvas) {
        drawChild(canvas, textView, drawingTime)

        if (showBottomFade) {
            val inset = cardStrokeWidthPx.toFloat()
            val innerLeft = inset
            val innerTop = inset
            val innerRight = (width - inset).coerceAtLeast(innerLeft + 2f)
            val innerBottom = (height - inset).coerceAtLeast(innerTop + 2f)
            val innerRadius = (dp(8).toFloat() - inset).coerceAtLeast(0f)

            val lineHeight = (lastLineBottomPx - lastLineTopPx).coerceAtLeast(1f)
            val fadeBottomY = lastLineBottomPx.coerceIn(innerTop + 1f, innerBottom)
            val fadeTopY = (fadeBottomY - lineHeight * 1.5f).coerceIn(innerTop, fadeBottomY - 1f)
            val liveBgColor = if (isPressed) pressedBgColor else normalBgColor

            if (fadeTopY != cachedFadeTopY ||
                fadeBottomY != cachedFadeBottomY ||
                liveBgColor != cachedFadeBgColor ||
                fadePaint.shader == null
            ) {
                cachedFadeTopY = fadeTopY
                cachedFadeBottomY = fadeBottomY
                cachedFadeBgColor = liveBgColor
                fadePaint.shader = LinearGradient(
                    0f,
                    fadeTopY,
                    0f,
                    fadeBottomY,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(liveBgColor, 0),
                        ColorUtils.setAlphaComponent(liveBgColor, 45),
                        ColorUtils.setAlphaComponent(liveBgColor, 185),
                        liveBgColor,
                    ),
                    floatArrayOf(0f, 0.35f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            solidMaskPaint.color = liveBgColor

            val saveCount = canvas.save()
            clipRect.set(innerLeft, innerTop, innerRight, innerBottom)
            clipPath.reset()
            clipPath.addRoundRect(clipRect, innerRadius, innerRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)

            canvas.drawRect(innerLeft, fadeTopY, innerRight, fadeBottomY, fadePaint)
            val textBottomF = minOf(textView.bottom.toFloat(), innerBottom)
            if (textBottomF > fadeBottomY) {
                canvas.drawRect(innerLeft, fadeBottomY, innerRight, textBottomF, solidMaskPaint)
            }
            canvas.restoreToCount(saveCount)
        }

        drawChild(canvas, editButton, drawingTime)
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        const val MAX_LINES = 5
    }
}
