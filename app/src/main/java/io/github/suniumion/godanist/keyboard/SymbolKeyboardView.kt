package io.github.suniumion.godanist.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

enum class SymbolCommand {
    BACK_TO_PREVIOUS,
    BACKSPACE,
    SPACE,
    ENTER,
    TOGGLE_PAGE,
}

class SymbolKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            if (field != value) {
                field = value
                rowKeyViews.flatten().forEach { it.invalidate() }
            }
        }

    var showKeyBorders: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                rowKeyViews.flatten().forEach { it.invalidate() }
            }
        }

    var onLiteral: (String) -> Unit = {}
    var onCommand: (SymbolCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}

    private sealed interface Action {
        data class Text(val text: String) : Action
        data class Cmd(val command: SymbolCommand) : Action
    }

    private data class KeySpec(
        val action: Action,
        val label: String,
        val weight: Float = 1f,
        val isSpecial: Boolean = false,
        val isEnter: Boolean = false,
        val isSpace: Boolean = false,
    )

    private var pageIndex: Int = 0
    private var rowKeyViews = mutableListOf<List<SymKeyView>>()
    private var activePointerId: Int? = null
    private var activeKeyView: SymKeyView? = null

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )

    init {
        setPadding(dp(3), dp(5), dp(3), dp(5))
        rebuildKeys()
        applyPalette()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        rowKeyViews.flatten().forEach { it.invalidate() }
    }

    private fun rebuildKeys() {
        clearActive()
        removeAllViews()
        rowKeyViews.clear()

        val page0 = listOf(
            "1234567890".map { KeySpec(Action.Text(it.toString()), it.toString()) },
            listOf("@", "#", "¥", "_", "&", "-", "+", "(", ")", "/").map {
                KeySpec(Action.Text(it), it)
            },
            buildList {
                add(KeySpec(Action.Cmd(SymbolCommand.TOGGLE_PAGE), "=\\<", weight = 1.48f, isSpecial = true))
                for (s in listOf("*", "\"", "'", ":", ";", "!", "?")) {
                    add(KeySpec(Action.Text(s), s))
                }
                add(KeySpec(Action.Cmd(SymbolCommand.BACKSPACE), "", weight = 1.48f, isSpecial = true))
            },
            listOf(
                KeySpec(Action.Cmd(SymbolCommand.BACK_TO_PREVIOUS), "戻る", weight = 1.5f, isSpecial = true),
                KeySpec(Action.Text("、"), "、", weight = 1f),
                KeySpec(Action.Cmd(SymbolCommand.SPACE), "", weight = 3.8f, isSpace = true),
                KeySpec(Action.Text("。"), "。", weight = 1f),
                KeySpec(Action.Cmd(SymbolCommand.ENTER), "", weight = 1.5f, isSpecial = true, isEnter = true),
            ),
        )

        val page1 = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "△").map {
                KeySpec(Action.Text(it), it)
            },
            listOf("£", "¢", "€", "°", "^", "=", "{", "}", "\\", "%").map {
                KeySpec(Action.Text(it), it)
            },
            buildList {
                add(KeySpec(Action.Cmd(SymbolCommand.TOGGLE_PAGE), "?123", weight = 1.48f, isSpecial = true))
                for (s in listOf("「", "」", "『", "』", "【", "】", "〜")) {
                    add(KeySpec(Action.Text(s), s))
                }
                add(KeySpec(Action.Cmd(SymbolCommand.BACKSPACE), "", weight = 1.48f, isSpecial = true))
            },
            listOf(
                KeySpec(Action.Cmd(SymbolCommand.BACK_TO_PREVIOUS), "戻る", weight = 1.5f, isSpecial = true),
                KeySpec(Action.Text("（"), "（", weight = 1f),
                KeySpec(Action.Cmd(SymbolCommand.SPACE), "", weight = 3.8f, isSpace = true),
                KeySpec(Action.Text("）"), "）", weight = 1f),
                KeySpec(Action.Cmd(SymbolCommand.ENTER), "", weight = 1.5f, isSpecial = true, isEnter = true),
            ),
        )

        val rows = if (pageIndex == 0) page0 else page1
        for (row in rows) {
            val views = row.map { spec -> SymKeyView(spec).also { addView(it) } }
            rowKeyViews += views
        }
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = (innerH / rowKeyViews.size.coerceAtLeast(1)).toInt()

        for (row in rowKeyViews) {
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            for (kv in row) {
                val kw = (innerW * (kv.spec.weight / totalWeight)).toInt()
                kv.measure(
                    MeasureSpec.makeMeasureSpec(kw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(rowH, MeasureSpec.EXACTLY),
                )
            }
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = innerH / rowKeyViews.size.coerceAtLeast(1)

        rowKeyViews.forEachIndexed { rowIdx, row ->
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            var x = paddingLeft.toFloat()
            val top = (paddingTop + rowIdx * rowH).toInt()
            val bottom = (paddingTop + (rowIdx + 1) * rowH).toInt()
            for (kv in row) {
                val kw = innerW * (kv.spec.weight / totalWeight)
                kv.layout(x.toInt(), top, (x + kw).toInt(), bottom)
                x += kw
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = event.actionIndex
                val hit = findKeyAt(event.getX(idx), event.getY(idx)) ?: return true
                onInteraction()
                activePointerId = event.getPointerId(idx)
                activeKeyView = hit
                hit.isKeyPressed = true
                hit.invalidate()
                onKeyTouchFeedback()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pid = event.getPointerId(event.actionIndex)
                val kv = activeKeyView
                clearActive()
                if (pid == activePointerId || kv != null) {
                    when (val action = kv?.spec?.action) {
                        is Action.Text -> onLiteral(action.text)
                        is Action.Cmd -> {
                            if (action.command == SymbolCommand.TOGGLE_PAGE) {
                                pageIndex = 1 - pageIndex
                                rebuildKeys()
                            } else {
                                onCommand(action.command)
                            }
                        }
                        null -> Unit
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                clearActive()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun clearActive() {
        activeKeyView?.let {
            it.isKeyPressed = false
            it.invalidate()
        }
        activePointerId = null
        activeKeyView = null
    }

    private fun findKeyAt(x: Float, y: Float): SymKeyView? {
        for (row in rowKeyViews) {
            for (kv in row) {
                if (x >= kv.left && x < kv.right && y >= kv.top && y < kv.bottom) return kv
            }
        }
        return null
    }

    private inner class SymKeyView(val spec: KeySpec) : View(context) {
        var isKeyPressed = false
        private val rect = RectF()
        private val shadowRect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val padX = dp(2.4f)
            val padY = dp(3.5f)
            val radius = when {
                spec.isEnter -> dp(10f)
                spec.isSpace -> min(w - padX * 2f, h - padY * 2f) * 0.36f
                else -> dp(7f)
            }
            rect.set(padX, padY, w - padX, h - padY)

            val fill = when {
                isKeyPressed && spec.isEnter -> palette.enterKeyPressed
                isKeyPressed && spec.isSpecial -> palette.specialKeyPressed
                isKeyPressed -> palette.keyPressed
                spec.isEnter -> palette.enterKey
                spec.isSpecial -> palette.specialKey
                else -> palette.key
            }
            if (showKeyBorders) {
                shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            } else {
                val flatFill = when {
                    spec.isEnter || isKeyPressed -> fill
                    spec.isSpace -> ColorUtils.setAlphaComponent(palette.specialKey, 110)
                    else -> 0
                }
                if (flatFill != 0) {
                    bgPaint.color = flatFill
                    canvas.drawRoundRect(rect, radius, radius, bgPaint)
                }
            }

            val ink = if (spec.isEnter) palette.enterText else palette.text
            val cx = rect.centerX()
            val cy = rect.centerY()
            val minDim = min(rect.width(), rect.height())
            val stroke = dp(1.85f)

            when ((spec.action as? Action.Cmd)?.command) {
                SymbolCommand.BACKSPACE -> {
                    KeyboardKeyIcons.drawBackspace(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint, iconPath)
                    return
                }
                SymbolCommand.ENTER -> {
                    KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, minDim * 0.25f, enterAction, ink, dp(2.0f), iconPaint, iconPath)
                    return
                }
                SymbolCommand.SPACE -> {
                    KeyboardKeyIcons.drawSpaceBar(canvas, cx, cy, minDim * 0.22f, palette.subText, dp(2.0f), iconPaint, iconPath)
                    return
                }
                else -> Unit
            }

            textPaint.typeface = Typeface.SANS_SERIF
            val label = spec.label
            textPaint.color = if (spec.isSpace) palette.subText else ink
            textPaint.textSize = if (label.length >= 2) sp(13.5f) else sp(18.5f)
            val fm = textPaint.fontMetrics
            canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
