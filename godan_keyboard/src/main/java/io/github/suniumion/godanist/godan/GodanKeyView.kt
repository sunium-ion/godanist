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
    var vowelSurfaceColor: Int = 0xFFDFE8F7.toInt()
    var functionSurfaceColor: Int = 0xFFD3DBE8.toInt()
    var enterSurfaceColor: Int = 0xFF1A73E8.toInt()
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
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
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
        val radius = if (isEnter) dp(16f) else dp(7f)

        rect.set(padX, padY, w - padX, h - padY)

        val baseColor = when {
            isEnter -> enterSurfaceColor
            isGlobeIdle -> functionSurfaceColor
            spec.role == GodanKeyRole.VOWEL -> vowelSurfaceColor
            spec.role == GodanKeyRole.FUNCTION -> functionSurfaceColor
            else -> keySurfaceColor
        }

        val effectiveFill = if (isKeyPressed) {
            val pressTarget = if (isEnter) Color.BLACK else accentColor
            val pressRatio = if (isEnter) 0.16f else 0.18f
            ColorUtils.blendARGB(baseColor, pressTarget, pressRatio)
        } else {
            baseColor
        }

        shadowRect.set(rect.left, rect.top + dp(1.0f), rect.right, rect.bottom + dp(1.0f))
        shadowPaint.color = ColorUtils.setAlphaComponent(Color.BLACK, 26)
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
        val cmd = (spec.center.action as? GodanSlotAction.Command)?.command

        when {
            spec.isDynamicGlobeMod && !hasComposingText -> {
                drawGlobeIcon(canvas, cx, cy, min(rect.width(), rect.height()) * 0.27f, ink)
                return
            }
            cmd == GodanCommand.UNDO -> {
                drawUndoIcon(canvas, cx, cy, min(rect.width(), rect.height()) * 0.25f, ink)
                return
            }
            cmd == GodanCommand.BACKSPACE -> {
                drawBackspaceIcon(canvas, cx, cy, min(rect.width(), rect.height()) * 0.26f, ink)
                return
            }
            cmd == GodanCommand.ENTER -> {
                drawEnterIcon(canvas, cx, cy, min(rect.width(), rect.height()) * 0.22f, ink)
                return
            }
        }

        val text = when {
            spec.isDynamicGlobeMod -> "゛゜"
            cmd == GodanCommand.SPACE && hasComposingText -> "変換"
            else -> spec.center.label
        }
        val maxDim = min(rect.width(), rect.height())
        val scale = when {
            text.length >= 2 && hasHints -> 0.28f
            text.length >= 2 -> 0.31f
            hasHints -> 0.42f
            else -> 0.46f
        }
        val maxSp = if (text.length >= 2) sp(18f) else sp(24.5f)
        centerPaint.textSize = (maxDim * scale).coerceIn(sp(14f), maxSp)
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
        val hintSize = (min(rect.width(), rect.height()) * 0.20f).coerceIn(sp(9.5f), sp(12.5f))
        hintPaint.textSize = hintSize
        val fm = hintPaint.fontMetrics
        val verticalCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        val padEdgeX = dp(5f)
        val padEdgeY = dp(3f)
        val dimInk = ColorUtils.setAlphaComponent(ink, 145)

        fun drawHint(slot: GodanSlot?, dir: GodanDirection, x: Float, baselineY: Float) {
            if (slot == null || slot.label.isEmpty()) return
            val selected = isKeyPressed && activeDirection == dir
            if (selected) {
                hintPaint.color = accentColor
                hintPaint.typeface = Typeface.create(customTypeface ?: Typeface.DEFAULT, Typeface.BOLD)
                val pillRadius = hintSize * 0.85f
                val pillCy = baselineY - verticalCenterOffset
                highlightPillPaint.color = ColorUtils.setAlphaComponent(accentColor, 38)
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

    private fun drawGlobeIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        iconStrokePaint.color = ink
        iconStrokePaint.strokeWidth = dp(1.5f)
        canvas.drawCircle(cx, cy, r, iconStrokePaint)
        canvas.drawOval(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r, iconStrokePaint)
        canvas.drawLine(cx - r, cy, cx + r, cy, iconStrokePaint)
        val latY = r * 0.48f
        val latHalfW = kotlin.math.sqrt((r * r - latY * latY).coerceAtLeast(0f))
        canvas.drawLine(cx - latHalfW, cy - latY, cx + latHalfW, cy - latY, iconStrokePaint)
        canvas.drawLine(cx - latHalfW, cy + latY, cx + latHalfW, cy + latY, iconStrokePaint)
    }

    private fun drawUndoIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        iconStrokePaint.color = ink
        iconStrokePaint.strokeWidth = dp(1.8f)
        iconPath.reset()
        iconPath.addArc(cx - r * 0.85f, cy - r * 0.65f, cx + r * 0.95f, cy + r * 0.95f, 195f, 225f)
        canvas.drawPath(iconPath, iconStrokePaint)
        val ax = cx - r * 0.82f
        val ay = cy - r * 0.25f
        iconPath.reset()
        iconPath.moveTo(ax - r * 0.35f, ay - r * 0.1f)
        iconPath.lineTo(ax, ay + r * 0.28f)
        iconPath.lineTo(ax + r * 0.38f, ay - r * 0.05f)
        canvas.drawPath(iconPath, iconStrokePaint)
    }

    private fun drawBackspaceIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        iconStrokePaint.color = ink
        iconStrokePaint.strokeWidth = dp(1.7f)
        val left = cx - r * 1.15f
        val right = cx + r * 1.05f
        val top = cy - r * 0.72f
        val bottom = cy + r * 0.72f
        val neck = left + r * 0.58f
        iconPath.reset()
        iconPath.moveTo(left, cy)
        iconPath.lineTo(neck, top)
        iconPath.lineTo(right, top)
        iconPath.lineTo(right, bottom)
        iconPath.lineTo(neck, bottom)
        iconPath.close()
        canvas.drawPath(iconPath, iconStrokePaint)

        val xCx = (neck + right) * 0.5f
        val xr = r * 0.32f
        canvas.drawLine(xCx - xr, cy - xr, xCx + xr, cy + xr, iconStrokePaint)
        canvas.drawLine(xCx - xr, cy + xr, xCx + xr, cy - xr, iconStrokePaint)
    }

    private fun drawEnterIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        iconStrokePaint.color = ink
        iconStrokePaint.strokeWidth = dp(2.0f)
        val right = cx + r * 0.95f
        val left = cx - r * 0.85f
        val top = cy - r * 0.65f
        val bottom = cy + r * 0.35f
        iconPath.reset()
        iconPath.moveTo(right, top)
        iconPath.lineTo(right, bottom)
        iconPath.lineTo(left, bottom)
        canvas.drawPath(iconPath, iconStrokePaint)

        val arrow = r * 0.42f
        iconPath.reset()
        iconPath.moveTo(left + arrow, bottom - arrow)
        iconPath.lineTo(left, bottom)
        iconPath.lineTo(left + arrow, bottom + arrow)
        canvas.drawPath(iconPath, iconStrokePaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
