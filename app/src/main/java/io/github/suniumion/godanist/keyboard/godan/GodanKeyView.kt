package io.github.suniumion.godanist.keyboard.godan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

internal class GodanKeyView(
    context: Context,
    spec: GodanKeySpec,
) : View(context) {

    var spec: GodanKeySpec = spec
        set(value) {
            if (field != value) {
                field = value
                contentDescription = resolveContentDescription()
                invalidate()
            }
        }

    var hasComposingText: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                val cmd = (spec.center.action as? GodanSlotAction.Command)?.command
                if (spec.isDynamicGlobeMod || cmd == GodanCommand.SPACE) invalidate()
            }
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            if (field != value) {
                field = value
                if ((spec.center.action as? GodanSlotAction.Command)?.command == GodanCommand.ENTER) {
                    invalidate()
                }
            }
        }

    var punctuationCommaText: String = "、"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var punctuationPeriodText: String = "。"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var symbolSlashText: String = "・"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private fun mapSlotLabel(label: String): String = when (label) {
        "、" -> punctuationCommaText
        "。" -> punctuationPeriodText
        "・" -> symbolSlashText
        else -> label
    }

    var isKeyPressed: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                contentDescription = resolveContentDescription()
                invalidate()
            }
        }

    var activeDirection: GodanDirection = GodanDirection.CENTER
        set(value) {
            if (field != value) {
                field = value
                contentDescription = resolveContentDescription()
                invalidate()
            }
        }

    var showDirectionalHints: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var hasReconvertSelection: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var showKeyBorders: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var useHalfWidthSpace: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var keySurfaceColor: Int = Color.WHITE
    var keyPressedColor: Int = 0xFFE0E6F0.toInt()
    var vowelSurfaceColor: Int = 0xFFE3ECFA.toInt()
    var functionSurfaceColor: Int = 0xFFD6DEE9.toInt()
    var functionPressedColor: Int = 0xFFC2CDDC.toInt()
    var enterSurfaceColor: Int = 0xFF1A73E8.toInt()
    var enterPressedColor: Int = 0xFF1557B0.toInt()
    var keyShadowColor: Int = 0x1E000000
    var keyInkColor: Int = 0xFF1F1F1F.toInt()
    var functionInkColor: Int = 0xFF1F1F1F.toInt()
    var enterInkColor: Int = Color.WHITE
    var accentColor: Int = 0xFF1A73E8.toInt()
    var customTypeface: Typeface? = null
        set(value) {
            if (field != value) {
                field = value
                centerPaint.typeface = value ?: Typeface.SANS_SERIF
                hintPaint.typeface = value ?: Typeface.SANS_SERIF
                invalidate()
            }
        }

    private val rect = RectF()
    private val shadowRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPath = Path()

    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.SANS_SERIF
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.SANS_SERIF
    }
    private val hintBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    init {
        isClickable = false
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = resolveContentDescription()
    }

    fun isModifierActive(): Boolean = !spec.isDynamicGlobeMod || hasComposingText

    private fun resolveContentDescription(): String {
        val currentSpec = spec
        if (currentSpec.role == GodanKeyRole.MODIFIER) {
            return context.getString(R.string.godan_globe_mod)
        }
        val resId = when (val action = currentSpec.center.action) {
            is GodanSlotAction.Command -> when (action.command) {
                GodanCommand.UNDO -> R.string.godan_undo
                GodanCommand.BACKSPACE -> R.string.godan_backspace
                GodanCommand.CURSOR_LEFT -> R.string.godan_cursor_left
                GodanCommand.CURSOR_RIGHT -> R.string.godan_cursor_right
                GodanCommand.SYMBOL_LAYER -> R.string.godan_symbol_layer
                GodanCommand.MODE_SWITCH -> R.string.godan_mode_switch
                GodanCommand.SPACE -> R.string.godan_space
                GodanCommand.ENTER -> R.string.godan_enter
                else -> 0
            }
            GodanSlotAction.DynamicGlobeOrModifier -> R.string.godan_globe_mod
            else -> 0
        }
        return if (resId != 0) context.getString(resId) else spec.center.label
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val isEnter = (spec.center.action as? GodanSlotAction.Command)?.command == GodanCommand.ENTER
        val isGlobeIdle = spec.isDynamicGlobeMod && !hasComposingText

        if (isEnter) {
            KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, rect)
        } else {
            val padX = dp(3f)
            val padY = dp(3.5f)
            rect.set(padX, padY, w - padX, h - padY)
        }
        val radius = when {
            isEnter -> min(rect.width(), rect.height()) * 0.5f
            else -> dp(8f)
        }

        val effectiveFill = if (isKeyPressed) {
            when {
                isEnter -> enterPressedColor
                isGlobeIdle || spec.role == GodanKeyRole.FUNCTION || spec.role == GodanKeyRole.MODIFIER -> functionPressedColor
                spec.role == GodanKeyRole.VOWEL -> ColorUtils.blendARGB(vowelSurfaceColor, accentColor, 0.16f)
                else -> keyPressedColor
            }
        } else {
            when {
                isEnter -> enterSurfaceColor
                isGlobeIdle || spec.role == GodanKeyRole.FUNCTION || spec.role == GodanKeyRole.MODIFIER -> functionSurfaceColor
                spec.role == GodanKeyRole.VOWEL -> vowelSurfaceColor
                else -> keySurfaceColor
            }
        }

        if (showKeyBorders) {
            shadowRect.set(rect.left, rect.top + dp(1.0f), rect.right, rect.bottom + dp(1.0f))
            shadowPaint.color = keyShadowColor
            canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

            bgPaint.color = effectiveFill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        } else if (isEnter || isKeyPressed) {
            bgPaint.color = effectiveFill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        }

        val ink = when {
            isEnter -> enterInkColor
            isGlobeIdle || spec.role == GodanKeyRole.FUNCTION || spec.role == GodanKeyRole.MODIFIER -> functionInkColor
            else -> keyInkColor
        }

        val showHints = showDirectionalHints && isModifierActive() && listOfNotNull(
            spec.left, spec.up, spec.right, spec.down,
        ).any { it.label.isNotEmpty() }

        drawCenterContent(canvas, ink, hasHints = showHints)

        if (showHints) {
            drawDirectionalHints(canvas, ink)
        }
    }

    private fun drawCenterContent(canvas: Canvas, ink: Int, hasHints: Boolean) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val minDim = min(width - dp(6f), height - dp(7f))
        val cmd = (spec.center.action as? GodanSlotAction.Command)?.command
        val stroke = dp(1.85f)

        when {
            spec.isDynamicGlobeMod && !hasComposingText -> {
                KeyboardKeyIcons.drawGlobe(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint)
                return
            }
            cmd == GodanCommand.UNDO -> {
                KeyboardKeyIcons.drawUndo(canvas, cx, cy, min(dp(11.0f), minDim * 0.23f), ink, dp(2.0f), iconPaint, iconPath)
                return
            }
            cmd == GodanCommand.BACKSPACE -> {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, min(dp(11.5f), minDim * 0.23f), ink, stroke, iconPaint, iconPath)
                return
            }
            cmd == GodanCommand.CURSOR_LEFT -> {
                KeyboardKeyIcons.drawTriangleHorizontal(
                    canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, resources.displayMetrics.density),
                    pointRight = false, ink = ink, paint = iconPaint, path = iconPath,
                )
                return
            }
            cmd == GodanCommand.CURSOR_RIGHT -> {
                KeyboardKeyIcons.drawTriangleHorizontal(
                    canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, resources.displayMetrics.density),
                    pointRight = true, ink = ink, paint = iconPaint, path = iconPath,
                )
                return
            }
            cmd == GodanCommand.SPACE && !hasComposingText && !hasReconvertSelection -> {
                KeyboardKeyIcons.drawSpaceBar(
                    canvas, cx, cy, KeyboardKeyIcons.spaceBarRadius(rect, resources.displayMetrics.density),
                    ink, dp(2.0f), iconPaint, iconPath, isHalfWidth = useHalfWidthSpace,
                )
                return
            }
            cmd == GodanCommand.ENTER -> {
                val enterIconR = KeyboardKeyIcons.enterPillIconRadius(rect)
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, enterIconR, enterAction, ink, dp(2.0f), iconPaint, iconPath)
                return
            }
            cmd == GodanCommand.MODE_SWITCH -> {
                KeyboardKeyIcons.drawModeSwitchLabel(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    isJapaneseActive = true,
                    largeSizePx = sp(20f),
                    smallSizePx = sp(13f),
                    ink = ink,
                    paint = centerPaint,
                )
                return
            }
        }

        val text = when {
            spec.isDynamicGlobeMod -> "゛゜"
            cmd == GodanCommand.SPACE && hasComposingText -> "変換"
            cmd == GodanCommand.SPACE && hasReconvertSelection -> "再変換"
            cmd == GodanCommand.SPACE -> "変換"
            else -> spec.center.label
        }
        val scale = if (text.length >= 2) 0.38f else 0.48f
        val maxSp = if (text.length >= 2) sp(19.5f) else sp(25f)
        centerPaint.textSize = when {
            cmd == GodanCommand.SPACE -> if (text.length >= 3) sp(13.5f) else sp(15f)
            cmd == GodanCommand.SYMBOL_LAYER -> sp(15.5f)
            spec.role == GodanKeyRole.MODIFIER -> sp(14f)
            else -> (minDim * scale).coerceIn(sp(14f), maxSp)
        }
        centerPaint.color = if (isKeyPressed && activeDirection == GodanDirection.CENTER &&
            spec.role != GodanKeyRole.FUNCTION &&
            spec.role != GodanKeyRole.MODIFIER
        ) {
            accentColor
        } else {
            ink
        }
        val fm = centerPaint.fontMetrics
        val textBaseline = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(text, cx, textBaseline, centerPaint)
    }

    private fun drawDirectionalHints(canvas: Canvas, ink: Int) {
        val hintSize = (min(rect.width(), rect.height()) * 0.22f).coerceIn(sp(10.5f), sp(13f))
        hintPaint.textSize = hintSize
        val fm = hintPaint.fontMetrics
        val verticalCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        val dimInk = ColorUtils.setAlphaComponent(ink, 185)

        fun drawHint(slot: GodanSlot?, dir: GodanDirection, x: Float, baselineY: Float) {
            if (slot == null || slot.label.isEmpty()) return
            val label = mapSlotLabel(slot.label)
            val labelSize = if (label.length >= 2) hintSize * 0.80f else hintSize
            hintPaint.textSize = labelSize
            val selected = isKeyPressed && activeDirection == dir
            val pillCy = baselineY - verticalCenterOffset
            if (selected) {
                hintPaint.color = accentColor
                hintPaint.typeface = Typeface.create(customTypeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
                val pillRadius = labelSize * 0.88f
                highlightPillPaint.color = ColorUtils.setAlphaComponent(accentColor, 40)
                canvas.drawCircle(x, pillCy, pillRadius, highlightPillPaint)
            } else {
                hintPaint.color = dimInk
                hintPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
            }
            if (label == "、" || label == "。" || label == "，" || label == "．") {
                KeyboardKeyIcons.drawJapanesePunctuationFrame(
                    canvas = canvas,
                    cx = x,
                    cy = pillCy,
                    boxHalf = labelSize * 0.43f,
                    ink = if (selected) accentColor else dimInk,
                    strokeWidth = dp(0.85f),
                    paint = hintBoxPaint,
                    path = iconPath,
                )
            }
            canvas.drawText(label, x, baselineY, hintPaint)
        }

        val cx = rect.centerX()
        val hintOffsetX = min(rect.width() * 0.22f, dp(15.5f))
        val leftX = cx - hintOffsetX
        val rightX = cx + hintOffsetX
        val midY = rect.centerY() + verticalCenterOffset
        val upY = rect.top + dp(1.2f) - fm.ascent
        val downY = rect.bottom - dp(1.2f) - fm.descent

        drawHint(spec.left, GodanDirection.LEFT, leftX, midY)
        drawHint(spec.right, GodanDirection.RIGHT, rightX, midY)
        drawHint(spec.up, GodanDirection.UP, cx, upY)
        drawHint(spec.down, GodanDirection.DOWN, cx, downY)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
