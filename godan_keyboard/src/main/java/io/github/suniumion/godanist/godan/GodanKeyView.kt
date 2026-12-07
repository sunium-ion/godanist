package io.github.suniumion.godanist.godan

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
                centerPaint.typeface = value ?: Typeface.DEFAULT
                hintPaint.typeface = value ?: Typeface.DEFAULT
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
        typeface = Typeface.DEFAULT
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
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

        val padX = dp(3f)
        val padY = dp(3.5f)
        val isEnter = (spec.center.action as? GodanSlotAction.Command)?.command == GodanCommand.ENTER
        val isGlobeIdle = spec.isDynamicGlobeMod && !hasComposingText
        val radius = if (isEnter) min(w - padX * 2f, h - padY * 2f) * 0.48f else dp(8f)

        rect.set(padX, padY, w - padX, h - padY)

        val effectiveFill = if (isKeyPressed) {
            when {
                isEnter -> enterPressedColor
                isGlobeIdle || spec.role == GodanKeyRole.FUNCTION -> functionPressedColor
                spec.role == GodanKeyRole.VOWEL -> ColorUtils.blendARGB(vowelSurfaceColor, accentColor, 0.16f)
                else -> keyPressedColor
            }
        } else {
            when {
                isEnter -> enterSurfaceColor
                isGlobeIdle || spec.role == GodanKeyRole.FUNCTION -> functionSurfaceColor
                spec.role == GodanKeyRole.VOWEL -> vowelSurfaceColor
                else -> keySurfaceColor
            }
        }

        shadowRect.set(rect.left, rect.top + dp(1.0f), rect.right, rect.bottom + dp(1.0f))
        shadowPaint.color = keyShadowColor
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

        bgPaint.color = effectiveFill
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val ink = when {
            isEnter -> enterInkColor
            isGlobeIdle || spec.role == GodanKeyRole.FUNCTION -> functionInkColor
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
        val minDim = min(rect.width(), rect.height())
        val cmd = (spec.center.action as? GodanSlotAction.Command)?.command
        val stroke = dp(1.85f)

        when {
            spec.isDynamicGlobeMod && !hasComposingText -> {
                KeyboardKeyIcons.drawGlobe(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint)
                return
            }
            cmd == GodanCommand.UNDO -> {
                KeyboardKeyIcons.drawUndo(canvas, cx, cy, minDim * 0.25f, ink, stroke, iconPaint, iconPath)
                return
            }
            cmd == GodanCommand.BACKSPACE -> {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, minDim * 0.26f, ink, stroke, iconPaint, iconPath)
                return
            }
            cmd == GodanCommand.CURSOR_LEFT -> {
                KeyboardKeyIcons.drawArrowHorizontal(canvas, cx, cy, minDim * 0.23f, pointRight = false, ink = ink, strokeWidth = stroke, paint = iconPaint, path = iconPath)
                return
            }
            cmd == GodanCommand.CURSOR_RIGHT -> {
                KeyboardKeyIcons.drawArrowHorizontal(canvas, cx, cy, minDim * 0.23f, pointRight = true, ink = ink, strokeWidth = stroke, paint = iconPaint, path = iconPath)
                return
            }
            cmd == GodanCommand.ENTER -> {
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, minDim * 0.23f, enterAction, ink, dp(2.0f), iconPaint, iconPath)
                return
            }
        }

        val text = when {
            spec.isDynamicGlobeMod -> "゛゜"
            cmd == GodanCommand.SPACE && hasComposingText -> "変換"
            cmd == GodanCommand.SPACE -> "空白"
            else -> spec.center.label
        }
        val scale = when {
            text.length >= 2 && hasHints -> 0.27f
            text.length >= 2 -> 0.30f
            hasHints -> 0.42f
            else -> 0.46f
        }
        val maxSp = if (text.length >= 2) sp(16f) else sp(23.5f)
        centerPaint.textSize = (minDim * scale).coerceIn(sp(13f), maxSp)
        centerPaint.color = if (isKeyPressed && activeDirection == GodanDirection.CENTER &&
            spec.role != GodanKeyRole.FUNCTION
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
        val hintSize = (min(rect.width(), rect.height()) * 0.19f).coerceIn(sp(9.5f), sp(12f))
        hintPaint.textSize = hintSize
        val fm = hintPaint.fontMetrics
        val verticalCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        val padEdgeX = dp(5f)
        val padEdgeY = dp(3f)
        val dimInk = ColorUtils.setAlphaComponent(ink, 148)

        fun drawHint(slot: GodanSlot?, dir: GodanDirection, x: Float, baselineY: Float) {
            if (slot == null || slot.label.isEmpty()) return
            val selected = isKeyPressed && activeDirection == dir
            if (selected) {
                hintPaint.color = accentColor
                hintPaint.typeface = Typeface.create(customTypeface ?: Typeface.DEFAULT, Typeface.BOLD)
                val pillRadius = hintSize * 0.85f
                val pillCy = baselineY - verticalCenterOffset
                highlightPillPaint.color = ColorUtils.setAlphaComponent(accentColor, 40)
                canvas.drawCircle(x, pillCy, pillRadius, highlightPillPaint)
            } else {
                hintPaint.color = dimInk
                hintPaint.typeface = customTypeface ?: Typeface.DEFAULT
            }
            canvas.drawText(slot.label, x, baselineY, hintPaint)
        }

        val leftX = rect.left + padEdgeX + hintSize * 0.55f
        val rightX = rect.right - padEdgeX - hintSize * 0.55f
        val midY = rect.centerY() + verticalCenterOffset
        val upY = rect.top + padEdgeY - fm.ascent
        val downY = rect.bottom - padEdgeY - fm.descent

        drawHint(spec.left, GodanDirection.LEFT, leftX, midY)
        drawHint(spec.right, GodanDirection.RIGHT, rightX, midY)
        drawHint(spec.up, GodanDirection.UP, rect.centerX(), upY)
        drawHint(spec.down, GodanDirection.DOWN, rect.centerX(), downY)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
