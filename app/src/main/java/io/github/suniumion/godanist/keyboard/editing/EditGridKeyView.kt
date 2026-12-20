package io.github.suniumion.godanist.keyboard.editing

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

enum class TextEditingCommand {
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
    LINE_START,
    LINE_END,
    TOGGLE_SELECT,
    SELECT_ALL,
    CUT,
    COPY,
    PASTE,
    UNDO,
    RECONVERT,
}

internal data class EditCellSpec(
    val command: TextEditingCommand,
    val label: String,
    val isAccentCapable: Boolean,
    val isRepeatable: Boolean,
    val isSpecial: Boolean,
)

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class EditGridKeyView(
    context: Context,
    val spec: EditCellSpec,
    private val paletteProvider: () -> GboardDefaultPalette.Palette,
    private val typefaceProvider: () -> Typeface?,
    private val showKeyBordersProvider: () -> Boolean,
    private val isSelectionActiveProvider: () -> Boolean,
    private val onTouchActionDown: (EditCellSpec) -> Unit,
    private val onTouchActionEnd: (EditCellSpec) -> Unit,
) : View(context) {

    private var isKeyPressed: Boolean = false

    fun clearPressed() {
        if (isKeyPressed) {
            isKeyPressed = false
            invalidate()
        }
    }
    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val borderRect = RectF()
    private val shadowRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()

    init {
        isClickable = true
        isFocusable = true
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isKeyPressed = true
                    invalidate()
                    onTouchActionDown(spec)
                    true
                }
                MotionEvent.ACTION_MOVE -> true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isKeyPressed = false
                    invalidate()
                    onTouchActionEnd(spec)
                    true
                }
                else -> false
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = paletteProvider()
        val showKeyBorders = showKeyBordersProvider()
        val customTypeface = typefaceProvider()
        val selectionActive = isSelectionActiveProvider()

        rect.set(0f, 0f, w, h)
        val radius = dp(8f)
        val isAccentActive = spec.isAccentCapable && selectionActive

        val baseFill = when {
            isAccentActive -> palette.accent
            spec.isSpecial -> palette.specialKey
            else -> palette.key
        }
        val fill = if (isKeyPressed) {
            when {
                isAccentActive -> palette.enterKeyPressed
                spec.isSpecial -> palette.specialKeyPressed
                else -> palette.keyPressed
            }
        } else {
            baseFill
        }

        if (showKeyBorders) {
            val oneDp = dp(1f)
            borderRect.set(rect.left, rect.top, rect.right, rect.bottom - oneDp)
            shadowRect.set(borderRect.left, borderRect.top + oneDp, borderRect.right, borderRect.bottom + oneDp)
            shadowPaint.color = palette.keyShadow
            canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
            bgPaint.color = fill
            canvas.drawRoundRect(borderRect, radius, radius, bgPaint)
        } else if (isAccentActive || isKeyPressed) {
            bgPaint.color = fill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        }

        val ink = if (isAccentActive) palette.enterText else palette.text
        val cx = rect.centerX()
        val cy = rect.centerY()
        val minDim = min(rect.width(), rect.height())

        when (spec.command) {
            TextEditingCommand.CURSOR_LEFT, TextEditingCommand.CURSOR_RIGHT -> {
                val triR = minOf(dp(8f), minDim * 0.23f)
                KeyboardKeyIcons.drawTriangleHorizontal(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    r = triR,
                    pointRight = spec.command == TextEditingCommand.CURSOR_RIGHT,
                    ink = ink,
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            TextEditingCommand.CURSOR_UP, TextEditingCommand.CURSOR_DOWN -> {
                val triR = minOf(dp(8f), minDim * 0.23f)
                KeyboardKeyIcons.drawTriangleVertical(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    r = triR,
                    pointDown = spec.command == TextEditingCommand.CURSOR_DOWN,
                    ink = ink,
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            TextEditingCommand.LINE_START, TextEditingCommand.LINE_END -> {
                val arrowR = minOf(dp(7f), minDim * 0.20f)
                val iconCy = cy - dp(7f)
                KeyboardKeyIcons.drawBoundaryArrow(
                    canvas = canvas,
                    cx = cx,
                    cy = iconCy,
                    r = arrowR,
                    toEnd = spec.command == TextEditingCommand.LINE_END,
                    ink = ink,
                    strokeWidth = dp(1.7f),
                    paint = iconPaint,
                    path = iconPath,
                )
                textPaint.typeface = customTypeface ?: Typeface.DEFAULT
                textPaint.color = ink
                textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, resources.displayMetrics)
                val fm = textPaint.fontMetrics
                val labelCy = cy + dp(9f)
                canvas.drawText(spec.label, cx, labelCy - (fm.ascent + fm.descent) * 0.5f, textPaint)
            }
            else -> {
                val baseTf = customTypeface ?: Typeface.DEFAULT
                textPaint.typeface = if (isAccentActive) Typeface.create(baseTf, Typeface.BOLD) else baseTf
                textPaint.color = ink
                textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13.5f, resources.displayMetrics)
                val fm = textPaint.fontMetrics
                canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
            }
        }
    }

    private fun dp(value: Float): Float = value * density
}
