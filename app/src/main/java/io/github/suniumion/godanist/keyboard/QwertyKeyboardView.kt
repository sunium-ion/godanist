package io.github.suniumion.godanist.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs

enum class QwertyMode {
    ENGLISH,
    ROMAJI_JAPANESE,
}

enum class QwertyCommand {
    BACKSPACE,
    ENTER,
    SPACE,
    SHIFT,
    SYMBOL_LAYER,
    MODE_SWITCH,
    SHOW_IME_PICKER,
    CURSOR_LEFT,
    CURSOR_RIGHT,
}

class QwertyKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {

    var mode: QwertyMode = QwertyMode.ENGLISH
        set(value) {
            if (field != value) {
                field = value
                shiftState = ShiftState.OFF
                rebuildKeys()
            }
        }

    var showNumberRow: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildKeys()
            }
        }

    var showPopup: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (!value) dismissPopup()
            }
        }

    var hasComposingText: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidateKeys()
            }
        }

    var longPressTimeoutMs: Long = 320L
    var onChar: (Char) -> Unit = {}
    var onCommand: (QwertyCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}

    private enum class ShiftState { OFF, ONCE, CAPS }

    private sealed interface KeyAction {
        data class CharKey(val lower: Char, val upper: Char = lower.uppercaseChar()) : KeyAction
        data class CmdKey(val command: QwertyCommand) : KeyAction
    }

    private data class KeySpec(
        val action: KeyAction,
        val label: String,
        val weight: Float = 1f,
        val isSpecial: Boolean = false,
        val isEnter: Boolean = false,
        val isSpace: Boolean = false,
    )

    private var shiftState: ShiftState = ShiftState.OFF
    private var lastShiftTapTime: Long = 0L
    private var rows: List<List<KeySpec>> = emptyList()
    private val rowKeyViews = mutableListOf<List<QwertyKeyView>>()

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePointerId: Int? = null
    private var activeKeyView: QwertyKeyView? = null
    private var downX: Float = 0f
    private var inSpaceDrag: Boolean = false
    private var lastSpaceDragX: Float = 0f
    private var inDeleteSlide: Boolean = false
    private var lastDeleteSlideX: Float = 0f
    private var deleteRepeatStarted: Boolean = false

    private val popupLabel = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
        includeFontPadding = false
    }
    private val popupBg = GradientDrawable().apply {
        cornerRadius = dp(10f)
    }
    private val popupWindow = PopupWindow(
        popupLabel,
        dp(46f).toInt(),
        dp(46f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(6f)
        popupLabel.background = popupBg
    }
    private val anchorLocation = IntArray(2)
    private val rootLocation = IntArray(2)

    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            val kv = activeKeyView ?: return
            if ((kv.spec.action as? KeyAction.CmdKey)?.command == QwertyCommand.BACKSPACE && !inDeleteSlide) {
                deleteRepeatStarted = true
                dismissPopup()
                onCommand(QwertyCommand.BACKSPACE)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                mainHandler.postDelayed(this, 65L)
            }
        }
    }

    init {
        setPadding(dp(3), dp(4), dp(3), dp(4))
        rebuildKeys()
        applyPalette()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        val popupSurface = ColorUtils.blendARGB(palette.key, palette.text, 0.05f)
        popupBg.setColor(popupSurface)
        popupBg.setStroke(dp(1f).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(palette.accent, 90))
        popupLabel.setTextColor(palette.text)
        rowKeyViews.flatten().forEach { it.invalidate() }
    }

    private fun rebuildKeys() {
        clearActiveState()
        removeAllViews()
        rowKeyViews.clear()

        val newRows = mutableListOf<List<KeySpec>>()
        if (showNumberRow) {
            newRows.add("1234567890".map { ch ->
                KeySpec(KeyAction.CharKey(ch, ch), ch.toString())
            })
        }
        newRows.add("qwertyuiop".map { ch -> KeySpec(KeyAction.CharKey(ch), ch.toString()) })
        newRows.add(
            buildList {
                for (ch in "asdfghjkl") {
                    add(KeySpec(KeyAction.CharKey(ch), ch.toString()))
                }
                if (mode == QwertyMode.ROMAJI_JAPANESE) {
                    add(KeySpec(KeyAction.CharKey('-', '-'), "ー"))
                }
            },
        )
        newRows.add(buildList {
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.SHIFT), "⇧", weight = 1.45f, isSpecial = true))
            for (ch in "zxcvbnm") {
                add(KeySpec(KeyAction.CharKey(ch), ch.toString()))
            }
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.BACKSPACE), "⌫", weight = 1.45f, isSpecial = true))
        })
        newRows.add(buildList {
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.SYMBOL_LAYER), "?123", weight = 1.35f, isSpecial = true))
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.MODE_SWITCH), if (mode == QwertyMode.ENGLISH) "aあ" else "あa", weight = 1.05f, isSpecial = true))
            add(
                if (mode == QwertyMode.ROMAJI_JAPANESE) {
                    KeySpec(KeyAction.CharKey(',', ','), "、", weight = 0.95f)
                } else {
                    KeySpec(KeyAction.CharKey(',', ','), ",", weight = 0.95f)
                },
            )
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.SPACE), "", weight = 3.8f, isSpace = true))
            add(
                if (mode == QwertyMode.ROMAJI_JAPANESE) {
                    KeySpec(KeyAction.CharKey('.', '.'), "。", weight = 0.95f)
                } else {
                    KeySpec(KeyAction.CharKey('.', '.'), ".", weight = 0.95f)
                },
            )
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.SHOW_IME_PICKER), "🌐", weight = 1.0f, isSpecial = true))
            add(KeySpec(KeyAction.CmdKey(QwertyCommand.ENTER), "⏎", weight = 1.55f, isSpecial = true, isEnter = true))
        })

        rows = newRows
        for (row in rows) {
            val views = row.map { spec ->
                QwertyKeyView(spec).also { addView(it) }
            }
            rowKeyViews += views
        }
        requestLayout()
    }

    private fun invalidateKeys() {
        rowKeyViews.flatten().forEach { it.invalidate() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowCount = rowKeyViews.size.coerceAtLeast(1)
        val rowH = (innerH / rowCount).toInt()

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
        val rowCount = rowKeyViews.size.coerceAtLeast(1)
        val rowH = innerH / rowCount

        rowKeyViews.forEachIndexed { rowIdx, row ->
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            val isRow2 = (rowIdx == (if (showNumberRow) 2 else 1))
            val sideInset = if (isRow2 && row.size == 9) innerW * 0.045f else 0f
            val usableW = (innerW - sideInset * 2f).coerceAtLeast(0f)
            var x = paddingLeft + sideInset
            val top = (paddingTop + rowIdx * rowH).toInt()
            val bottom = (paddingTop + (rowIdx + 1) * rowH).toInt()

            for (kv in row) {
                val kw = usableW * (kv.spec.weight / totalWeight)
                kv.layout(x.toInt(), top, (x + kw).toInt(), bottom)
                x += kw
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = event.actionIndex
                startTracking(event.getPointerId(idx), event.getX(idx), event.getY(idx))
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val hit = findKeyAt(event.getX(idx), event.getY(idx))
                if (hit != null) {
                    if (activeKeyView != null && !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted) {
                        commitActiveKey()
                    } else {
                        clearActiveState()
                    }
                    startTracking(event.getPointerId(idx), event.getX(idx), event.getY(idx))
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val pid = activePointerId ?: return true
                val idx = event.findPointerIndex(pid)
                if (idx >= 0) {
                    handleMove(event.getX(idx))
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pid = event.getPointerId(event.actionIndex)
                if (pid == activePointerId) finishTracking()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pid = event.getPointerId(event.actionIndex)
                if (pid == activePointerId) finishTracking() else clearActiveState()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                clearActiveState()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startTracking(pointerId: Int, x: Float, y: Float) {
        val hit = findKeyAt(x, y) ?: return
        onInteraction()
        activePointerId = pointerId
        activeKeyView = hit
        downX = x
        inSpaceDrag = false
        lastSpaceDragX = x
        inDeleteSlide = false
        lastDeleteSlideX = x
        deleteRepeatStarted = false

        hit.isKeyPressed = true
        hit.invalidate()

        val cmd = (hit.spec.action as? KeyAction.CmdKey)?.command
        if (cmd == QwertyCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (hit.spec.action is KeyAction.CharKey) {
            showKeyPopup(hit)
        }
    }

    private fun handleMove(x: Float) {
        val kv = activeKeyView ?: return
        val cmd = (kv.spec.action as? KeyAction.CmdKey)?.command
        val dx = x - downX

        if (cmd == QwertyCommand.SPACE) {
            if (!inSpaceDrag && abs(dx) >= dp(14f)) {
                inSpaceDrag = true
                lastSpaceDragX = x
            }
            if (inSpaceDrag) {
                val step = dp(14f)
                while (x - lastSpaceDragX >= step) {
                    onCommand(QwertyCommand.CURSOR_RIGHT)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    lastSpaceDragX += step
                }
                while (lastSpaceDragX - x >= step) {
                    onCommand(QwertyCommand.CURSOR_LEFT)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    lastSpaceDragX -= step
                }
            }
            return
        }

        if (cmd == QwertyCommand.BACKSPACE) {
            if (!inDeleteSlide && dx <= -dp(20f)) {
                mainHandler.removeCallbacks(deleteRepeatRunnable)
                deleteRepeatStarted = false
                inDeleteSlide = true
                lastDeleteSlideX = x
                onCommand(QwertyCommand.BACKSPACE)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            if (inDeleteSlide) {
                val step = dp(18f)
                while (lastDeleteSlideX - x >= step) {
                    onCommand(QwertyCommand.BACKSPACE)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    lastDeleteSlideX -= step
                }
            }
        }
    }

    private fun finishTracking() {
        val shouldCommit = !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted
        if (shouldCommit) {
            commitActiveKey()
        } else {
            clearActiveState()
        }
    }

    private fun commitActiveKey() {
        val kv = activeKeyView ?: run {
            clearActiveState()
            return
        }
        clearActiveState()
        when (val action = kv.spec.action) {
            is KeyAction.CharKey -> {
                val ch = if (shiftState != ShiftState.OFF) {
                    action.upper
                } else {
                    action.lower
                }
                onChar(ch)
                if (shiftState == ShiftState.ONCE) {
                    shiftState = ShiftState.OFF
                    invalidateKeys()
                }
            }
            is KeyAction.CmdKey -> {
                if (action.command == QwertyCommand.SHIFT) {
                    val now = System.currentTimeMillis()
                    shiftState = when (shiftState) {
                        ShiftState.OFF -> ShiftState.ONCE
                        ShiftState.ONCE -> if (now - lastShiftTapTime < 350L) ShiftState.CAPS else ShiftState.OFF
                        ShiftState.CAPS -> ShiftState.OFF
                    }
                    lastShiftTapTime = now
                    invalidateKeys()
                } else {
                    onCommand(action.command)
                }
            }
        }
    }

    fun cancelInput() {
        clearActiveState()
    }

    private fun clearActiveState() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        activeKeyView?.let {
            it.isKeyPressed = false
            it.invalidate()
        }
        activePointerId = null
        activeKeyView = null
        inSpaceDrag = false
        inDeleteSlide = false
        deleteRepeatStarted = false
        dismissPopup()
    }

    private fun showKeyPopup(kv: QwertyKeyView) {
        if (!showPopup || !kv.isAttachedToWindow || !isAttachedToWindow) return
        val action = kv.spec.action as? KeyAction.CharKey ?: return
        val label = if (shiftState != ShiftState.OFF) {
            action.upper.toString()
        } else {
            kv.spec.label
        }
        popupLabel.text = label
        val pw = maxOf(kv.width, dp(42f).toInt())
        val ph = dp(46f).toInt()
        kv.getLocationInWindow(anchorLocation)
        getLocationInWindow(rootLocation)
        val minX = rootLocation[0] + dp(2f).toInt()
        val maxX = rootLocation[0] + width - pw - dp(2f).toInt()
        val x = (anchorLocation[0] + (kv.width - pw) / 2).coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - ph - dp(6f).toInt()

        if (popupWindow.isShowing) {
            popupWindow.update(x, y, pw, ph)
        } else {
            popupWindow.width = pw
            popupWindow.height = ph
            runCatching { popupWindow.showAtLocation(this, Gravity.NO_GRAVITY, x, y) }
        }
    }

    private fun dismissPopup() {
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
    }

    private fun findKeyAt(x: Float, y: Float): QwertyKeyView? {
        for (row in rowKeyViews) {
            for (kv in row) {
                if (x >= kv.left && x < kv.right && y >= kv.top && y < kv.bottom) {
                    return kv
                }
            }
        }
        return null
    }

    override fun onDetachedFromWindow() {
        cancelInput()
        super.onDetachedFromWindow()
    }

    private inner class QwertyKeyView(val spec: KeySpec) : View(context) {
        var isKeyPressed: Boolean = false
        private val rect = RectF()
        private val shadowRect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val padX = dp(2.2f)
            val padY = dp(3.5f)
            val radius = if (spec.isEnter) dp(14f) else dp(6f)
            rect.set(padX, padY, w - padX, h - padY)

            val isShiftActive = (spec.action as? KeyAction.CmdKey)?.command == QwertyCommand.SHIFT &&
                shiftState != ShiftState.OFF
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

            shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
            shadowPaint.color = ColorUtils.setAlphaComponent(Color.BLACK, 26)
            canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

            bgPaint.color = fill
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            val ink = when {
                spec.isEnter -> palette.enterText
                isShiftActive -> palette.enterText
                spec.isSpace -> palette.subText
                else -> palette.text
            }
            val displayText = when {
                spec.isSpace -> when {
                    mode == QwertyMode.ROMAJI_JAPANESE && hasComposingText -> "変換"
                    mode == QwertyMode.ROMAJI_JAPANESE -> "日本語"
                    else -> "English"
                }
                (spec.action as? KeyAction.CmdKey)?.command == QwertyCommand.SHIFT -> {
                    if (shiftState == ShiftState.CAPS) "⇪" else "⇧"
                }
                spec.action is KeyAction.CharKey && shiftState != ShiftState.OFF -> {
                    spec.action.upper.toString()
                }
                else -> spec.label
            }

            textPaint.color = ink
            textPaint.textSize = when {
                spec.isSpace -> sp(13f)
                displayText.length >= 2 -> sp(14f)
                else -> sp(19f)
            }
            val fm = textPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(displayText, rect.centerX(), baseline, textPaint)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
