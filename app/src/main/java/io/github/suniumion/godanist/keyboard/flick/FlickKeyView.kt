package io.github.suniumion.godanist.keyboard.flick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.keyboard.godan.GodanDirection
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

internal class FlickKeyView(
    context: Context,
    val spec: FlickKeySpec,
    private val state: FlickRenderState,
    private val activeDirectionProvider: () -> GodanDirection,
) : View(context) {

    var isKeyPressed: Boolean = false

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val shadowRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = state.palette
        if (spec.isEnter) {
            KeyboardKeyIcons.computeEnterPillRect(w, h, density, rect)
        } else {
            val padX = dp(3f)
            val padY = dp(3.5f)
            rect.set(padX, padY, w - padX, h - padY)
        }
        val radius = if (spec.isEnter) min(rect.width(), rect.height()) * 0.5f else dp(8f)

        val baseFill = when {
            spec.isEnter -> palette.enterKey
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
            baseFill
        }

        if (state.showKeyBorders) {
            shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
            shadowPaint.color = palette.keyShadow
            canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
            bgPaint.color = fill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        } else if (spec.isEnter || isKeyPressed) {
            bgPaint.color = fill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        }

        val ink = if (spec.isEnter) palette.enterText else palette.text
        val cx = rect.centerX()
        val cy = rect.centerY()
        val minDim = min(rect.width(), rect.height())
        val cmd = (spec.center.action as? FlickSlotAction.Cmd)?.command

        if (drawCommandIcon(canvas, cmd, cx, cy, minDim, ink)) return

        val customTf = state.customTypeface
        centerPaint.typeface = customTf ?: Typeface.SANS_SERIF
        val upperActive = spec.isLetterGroup && state.shiftState != FlickKeyboardView.ShiftState.OFF
        val mainText = when {
            upperActive -> spec.center.label.uppercase()
            spec.center.label == "、" -> state.punctuationCommaText
            spec.center.label == "。" -> state.punctuationPeriodText
            else -> spec.center.label
        }
        val subText = if (upperActive) spec.subHint.uppercase() else spec.subHint

        if (spec.isLetterGroup) {
            drawLetterGroupKey(canvas, cx, cy, ink, mainText, subText, customTf)
        } else {
            drawStandardOrFlickKey(canvas, cx, cy, ink, cmd, mainText, customTf)
        }
    }

    private fun drawCommandIcon(
        canvas: Canvas,
        cmd: FlickCommand?,
        cx: Float,
        cy: Float,
        minDim: Float,
        ink: Int,
    ): Boolean {
        when (cmd) {
            FlickCommand.ENTER -> {
                val r = KeyboardKeyIcons.enterPillIconRadius(rect)
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, state.enterAction, ink, dp(2.0f), iconPaint, iconPath)
            }
            FlickCommand.BACKSPACE -> {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, min(dp(11.5f), minDim * 0.23f), ink, dp(1.85f), iconPaint, iconPath)
            }
            FlickCommand.UNDO -> {
                KeyboardKeyIcons.drawUndo(canvas, cx, cy, min(dp(11.0f), minDim * 0.23f), ink, dp(2.0f), iconPaint, iconPath)
            }
            FlickCommand.CURSOR_LEFT, FlickCommand.CURSOR_RIGHT -> {
                KeyboardKeyIcons.drawTriangleHorizontal(
                    canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, density),
                    pointRight = (cmd == FlickCommand.CURSOR_RIGHT),
                    ink = ink,
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            FlickCommand.SPACE -> {
                val spaceLabel = when {
                    state.mode == FlickKeyboardMode.JAPANESE && state.hasComposingText -> "変換"
                    state.hasReconvertSelection -> "再変換"
                    else -> null
                }
                if (spaceLabel != null) {
                    centerPaint.typeface = state.customTypeface ?: Typeface.SANS_SERIF
                    centerPaint.textSize = if (spaceLabel.length >= 3) sp(13.5f) else sp(15f)
                    centerPaint.color = ink
                    val fm = centerPaint.fontMetrics
                    canvas.drawText(spaceLabel, cx, cy - (fm.ascent + fm.descent) * 0.5f, centerPaint)
                } else {
                    KeyboardKeyIcons.drawSpaceBar(
                        canvas, cx, cy, KeyboardKeyIcons.spaceBarRadius(rect, density),
                        ink, dp(2.0f), iconPaint, iconPath,
                        isHalfWidth = (state.mode == FlickKeyboardMode.ENGLISH) || state.useHalfWidthSpace,
                    )
                }
            }
            FlickCommand.MODE_SWITCH -> {
                centerPaint.typeface = state.customTypeface ?: Typeface.SANS_SERIF
                KeyboardKeyIcons.drawModeSwitchLabel(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    isJapaneseActive = state.mode == FlickKeyboardMode.JAPANESE,
                    largeSizePx = sp(20f),
                    smallSizePx = sp(13f),
                    ink = ink,
                    paint = centerPaint,
                )
            }
            else -> return false
        }
        return true
    }

    private fun drawLetterGroupKey(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        ink: Int,
        mainText: String,
        subText: String,
        customTf: Typeface?,
    ) {
        centerPaint.textSize = sp(20f)
        centerPaint.color = ink
        val fm = centerPaint.fontMetrics
        val mainY = if (state.showFlickGuide && subText.isNotEmpty()) {
            cy - dp(3f) - (fm.ascent + fm.descent) * 0.5f
        } else {
            cy - (fm.ascent + fm.descent) * 0.5f
        }
        canvas.drawText(mainText, cx, mainY, centerPaint)

        if (state.showFlickGuide && subText.isNotEmpty()) {
            subPaint.typeface = customTf ?: Typeface.SANS_SERIF
            subPaint.textSize = sp(10f)
            subPaint.color = ColorUtils.setAlphaComponent(state.palette.subText, 175)
            val sfm = subPaint.fontMetrics
            canvas.drawText(subText, cx, rect.bottom - dp(5f) - sfm.descent, subPaint)
        }
    }

    private fun drawStandardOrFlickKey(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        ink: Int,
        cmd: FlickCommand?,
        mainText: String,
        customTf: Typeface?,
    ) {
        val activeDirection = activeDirectionProvider()
        val hasDirectionalHints = state.showFlickGuide && !spec.isSpecial && listOfNotNull(
            spec.left, spec.up, spec.right, spec.down,
        ).any { it.label.isNotEmpty() }

        centerPaint.textSize = when {
            cmd == FlickCommand.SYMBOL_LAYER -> sp(15.5f)
            mainText.length >= 3 -> sp(14f)
            mainText.length == 2 -> sp(15.5f)
            hasDirectionalHints -> sp(18.5f)
            else -> sp(21f)
        }
        centerPaint.color = if (isKeyPressed && activeDirection == GodanDirection.CENTER && !spec.isSpecial) {
            state.palette.accent
        } else {
            ink
        }
        if (mainText == "、" || mainText == "。" || mainText == "，" || mainText == "．") {
            KeyboardKeyIcons.drawJapanesePunctuationFrame(
                canvas = canvas,
                cx = cx,
                cy = cy,
                boxHalf = centerPaint.textSize * 0.43f,
                ink = ColorUtils.setAlphaComponent(centerPaint.color, 175),
                strokeWidth = dp(1.1f),
                paint = iconPaint,
                path = iconPath,
            )
        }
        val fm = centerPaint.fontMetrics
        canvas.drawText(mainText, cx, cy - (fm.ascent + fm.descent) * 0.5f, centerPaint)

        if (hasDirectionalHints) {
            drawDirectionalHints(canvas, activeDirection, customTf)
        }
    }

    private fun drawDirectionalHints(
        canvas: Canvas,
        activeDirection: GodanDirection,
        customTf: Typeface?,
    ) {
        val hintSize = (min(rect.width(), rect.height()) * 0.19f).coerceIn(sp(9f), sp(11.5f))
        subPaint.typeface = customTf ?: Typeface.SANS_SERIF
        subPaint.textSize = hintSize
        val sfm = subPaint.fontMetrics
        val verticalCenterOffset = -(sfm.ascent + sfm.descent) * 0.5f
        val dimInk = ColorUtils.setAlphaComponent(state.palette.subText, 185)

        fun drawHint(slot: FlickSlot?, dir: GodanDirection, x: Float, baselineY: Float) {
            if (slot == null || slot.label.isEmpty()) return
            val selected = isKeyPressed && activeDirection == dir
            subPaint.color = if (selected) state.palette.accent else dimInk
            subPaint.typeface = if (selected) {
                Typeface.create(customTf ?: Typeface.SANS_SERIF, Typeface.BOLD)
            } else {
                customTf ?: Typeface.SANS_SERIF
            }
            val label = when (slot.label) {
                "、" -> state.punctuationCommaText
                "。" -> state.punctuationPeriodText
                else -> slot.label
            }
            if (label == "、" || label == "。" || label == "，" || label == "．") {
                val pillCy = baselineY - verticalCenterOffset
                KeyboardKeyIcons.drawJapanesePunctuationFrame(
                    canvas = canvas,
                    cx = x,
                    cy = pillCy,
                    boxHalf = hintSize * 0.43f,
                    ink = if (selected) state.palette.accent else dimInk,
                    strokeWidth = dp(0.85f),
                    paint = iconPaint,
                    path = iconPath,
                )
            }
            canvas.drawText(label, x, baselineY, subPaint)
        }

        val cx = rect.centerX()
        val hintOffsetX = min(rect.width() * 0.25f, dp(19f))
        val midY = rect.centerY() + verticalCenterOffset
        val upY = rect.top + dp(1.5f) - sfm.ascent
        val downY = rect.bottom - dp(1.5f) - sfm.descent

        drawHint(spec.left, GodanDirection.LEFT, cx - hintOffsetX, midY)
        drawHint(spec.right, GodanDirection.RIGHT, cx + hintOffsetX, midY)
        drawHint(spec.up, GodanDirection.UP, cx, upY)
        drawHint(spec.down, GodanDirection.DOWN, cx, downY)
    }

    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
