package io.github.suniumion.godanist.keyboard.qwerty

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

internal class QwertyKeyView(
    context: Context,
    val spec: QwertyKeySpec,
    private val state: QwertyRenderState,
) : View(context) {

    var isKeyPressed: Boolean = false

    private val rect = RectF()
    private val shadowRect = RectF()
    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val subHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = state.palette
        if (spec.isEnter) {
            KeyboardKeyIcons.computeEnterPillRect(w, h, density, rect)
        } else if (spec.isSpace && !state.showKeyBorders) {
            val spaceW = (w - dp(10f)).coerceAtLeast(dp(44f))
            val spaceH = dp(28f).coerceAtMost((h - dp(8f)).coerceAtLeast(dp(22f)))
            val cx = w * 0.5f
            val cy = h * 0.5f
            rect.set(cx - spaceW * 0.5f, cy - spaceH * 0.5f, cx + spaceW * 0.5f, cy + spaceH * 0.5f)
        } else {
            val padX = dp(2.4f)
            val padY = dp(3.5f)
            rect.set(padX, padY, w - padX, h - padY)
        }
        val radius = when {
            spec.isEnter -> min(rect.width(), rect.height()) * 0.5f
            spec.isSpace -> dp(6f)
            else -> dp(7f)
        }

        val cmd = (spec.action as? QwertyKeyAction.CmdKey)?.command
        val isShiftActive = cmd == QwertyCommand.SHIFT && state.shiftState != QwertyShiftState.OFF
        val baseColor = when {
            spec.isEnter -> palette.enterKey
            isShiftActive -> palette.accent
            spec.isSpecial -> palette.specialKey
            else -> palette.key
        }
        val fill = if (isKeyPressed) {
            when {
                spec.isEnter -> palette.enterKeyPressed
                spec.isSpecial -> palette.specialKeyPressed
                else -> palette.keyPressed
            }
        } else {
            baseColor
        }

        if (state.showKeyBorders) {
            shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
            shadowPaint.color = palette.keyShadow
            canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

            bgPaint.color = fill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        } else {
            val flatFill = when {
                spec.isEnter || isShiftActive || isKeyPressed -> fill
                spec.isSpace -> ColorUtils.setAlphaComponent(palette.specialKey, 165)
                else -> 0
            }
            if (flatFill != 0) {
                bgPaint.color = flatFill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            }
        }

        val ink = if (spec.isEnter || isShiftActive) palette.enterText else palette.text
        val cx = rect.centerX()
        val cy = rect.centerY()
        val minDim = min(rect.width(), rect.height())
        val stroke = dp(1.85f)

        if (drawCommandIcon(canvas, cmd, cx, cy, minDim, ink, stroke)) return

        val displayText = when {
            spec.isSpace -> when {
                state.mode == QwertyMode.ROMAJI_JAPANESE && state.hasComposingText -> "変換"
                state.hasReconvertSelection -> "再変換"
                state.mode == QwertyMode.ROMAJI_JAPANESE -> "日本語"
                else -> "English"
            }
            else -> QwertyLayoutCatalog.displayLabel(
                spec,
                state.mode,
                state.shiftState,
                state.punctuationCommaText,
                state.punctuationPeriodText,
            )
        }

        val customTf = state.customTypeface
        textPaint.typeface = customTf ?: Typeface.SANS_SERIF
        textPaint.color = ink
        textPaint.textSize = when {
            spec.isSpace -> sp(13f)
            cmd == QwertyCommand.SYMBOL_LAYER -> sp(16f)
            displayText == "、" || displayText == "。" || displayText == "，" || displayText == "．" -> sp(20f)
            displayText.length >= 2 -> sp(14.5f)
            else -> sp(25f)
        }
        if (displayText == "、" || displayText == "。" || displayText == "，" || displayText == "．") {
            KeyboardKeyIcons.drawJapanesePunctuationFrame(
                canvas = canvas,
                cx = cx,
                cy = cy,
                boxHalf = textPaint.textSize * 0.43f,
                ink = ColorUtils.setAlphaComponent(ink, 175),
                strokeWidth = dp(1.1f),
                paint = iconPaint,
                path = iconPath,
            )
        }
        val fm = textPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(displayText, cx, baseline, textPaint)

        if (spec.action is QwertyKeyAction.CharKey && spec.action.altUp != null) {
            subHintPaint.typeface = customTf ?: Typeface.SANS_SERIF
            subHintPaint.color = ColorUtils.setAlphaComponent(palette.subText, 175)
            subHintPaint.textSize = sp(10.5f)
            val sfm = subHintPaint.fontMetrics
            canvas.drawText(
                spec.action.altUp.toString(),
                rect.right - dp(3.5f),
                rect.top + dp(2f) - sfm.ascent,
                subHintPaint,
            )
        }
    }

    private fun drawCommandIcon(
        canvas: Canvas,
        cmd: QwertyCommand?,
        cx: Float,
        cy: Float,
        minDim: Float,
        ink: Int,
        stroke: Float,
    ): Boolean {
        when (cmd) {
            QwertyCommand.SHIFT -> {
                KeyboardKeyIcons.drawShift(
                    canvas, cx, cy, minDim * 0.21f,
                    filled = state.shiftState != QwertyShiftState.OFF,
                    capsLock = state.shiftState == QwertyShiftState.CAPS,
                    ink = ink,
                    strokeWidth = dp(1.75f),
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            QwertyCommand.BACKSPACE -> {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, minDim * 0.21f, ink, dp(1.75f), iconPaint, iconPath)
            }
            QwertyCommand.SHOW_IME_PICKER -> {
                KeyboardKeyIcons.drawGlobe(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint)
            }
            QwertyCommand.CURSOR_LEFT, QwertyCommand.CURSOR_RIGHT -> {
                KeyboardKeyIcons.drawTriangleHorizontal(
                    canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, density),
                    pointRight = (cmd == QwertyCommand.CURSOR_RIGHT),
                    ink = ink,
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            QwertyCommand.MODE_SWITCH -> {
                textPaint.typeface = state.customTypeface ?: Typeface.SANS_SERIF
                KeyboardKeyIcons.drawModeSwitchLabel(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    isJapaneseActive = state.mode == QwertyMode.ROMAJI_JAPANESE,
                    largeSizePx = sp(22f),
                    smallSizePx = sp(13.5f),
                    ink = ink,
                    paint = textPaint,
                )
            }
            QwertyCommand.ENTER -> {
                val enterIconR = KeyboardKeyIcons.enterPillIconRadius(rect)
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, enterIconR, state.enterAction, ink, dp(2.0f), iconPaint, iconPath)
            }
            else -> return false
        }
        return true
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
