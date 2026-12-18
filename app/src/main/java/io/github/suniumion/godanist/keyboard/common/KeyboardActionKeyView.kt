package io.github.suniumion.godanist.keyboard.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

/**
 * Shared Backspace / Pill-Enter action key view used across Clipboard, Symbol, Number, and
 * TextEditing panels.
 */
internal class KeyboardActionKeyView(
    context: Context,
    private val isEnter: Boolean,
    private val drawBackspaceBackground: Boolean = false,
) : View(context) {

    var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
        set(value) {
            field = value
            invalidate()
        }

    var showKeyBorders: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            if (isEnter) invalidate()
        }

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val shadowRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isEnter || drawBackspaceBackground) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (isEnter) {
            KeyboardKeyIcons.computeEnterPillRect(w, h, density, rect)
            val radius = min(rect.width(), rect.height()) * 0.5f
            if (showKeyBorders) {
                shadowRect.set(rect.left, rect.top + density, rect.right, rect.bottom + density)
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
            }
            bgPaint.color = if (isPressed) palette.enterKeyPressed else palette.enterKey
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            val r = KeyboardKeyIcons.enterPillIconRadius(rect)
            KeyboardKeyIcons.drawEnterAction(
                canvas,
                rect.centerX(),
                rect.centerY(),
                r,
                enterAction,
                palette.enterText,
                density * 2.0f,
                iconPaint,
                iconPath,
            )
            return
        }

        if (drawBackspaceBackground) {
            rect.set(0f, 0f, w, h)
            val radius = 8f * density
            val fill = if (isPressed) palette.specialKeyPressed else palette.specialKey
            if (showKeyBorders) {
                shadowRect.set(0f, density, w, h + density)
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            } else if (isPressed) {
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            }
        }

        val minDim = min(w, h)
        val r = if (drawBackspaceBackground) {
            min(11.5f * density, minDim * 0.24f)
        } else {
            minDim * 0.24f
        }
        val stroke = if (drawBackspaceBackground) {
            1.85f * density
        } else {
            (density * 1.9f).coerceAtLeast(2f)
        }
        KeyboardKeyIcons.drawBackspace(
            canvas,
            w * 0.5f,
            h * 0.5f,
            r,
            palette.text,
            stroke,
            iconPaint,
            iconPath,
        )
    }
}
