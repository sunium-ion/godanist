package io.github.suniumion.godanist.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.abs
import kotlin.math.min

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

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            if (field != value) {
                field = value
                invalidateKeys()
            }
        }

    var showKeyBorders: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidateKeys()
            }
        }

    var longPressTimeoutMs: Long = 340L
    var onChar: (Char) -> Unit = {}
    var onCommand: (QwertyCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}

    private enum class ShiftState { OFF, ONCE, CAPS }

    private sealed interface KeyAction {
        data class CharKey(
            val lower: Char,
            val upper: Char = lower.uppercaseChar(),
            val altDigit: Char? = null,
        ) : KeyAction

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
    private var longPressDigitFired: Boolean = false

    private val popupLabel = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        includeFontPadding = false
    }
    private val popupBg = GradientDrawable().apply {
        cornerRadius = dp(18f)
    }
    private val popupWindow = PopupWindow(
        popupLabel,
        dp(48f).toInt(),
        dp(48f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8f)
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
                onStepFeedback()
                mainHandler.postDelayed(this, 65L)
            }
        }
    }

    private val longPressDigitRunnable = Runnable {
        val kv = activeKeyView ?: return@Runnable
        val charKey = kv.spec.action as? KeyAction.CharKey ?: return@Runnable
        val digit = charKey.altDigit ?: return@Runnable
        if (!showNumberRow && !inSpaceDrag && !inDeleteSlide) {
            longPressDigitFired = true
            popupLabel.text = digit.toString()
            onStepFeedback()
        }
    }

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
        popupBg.setColor(palette.popupSurface)
        popupBg.setStroke(dp(1f).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(palette.accent, 64))
        popupLabel.setTextColor(palette.text)
        rowKeyViews.flatten().forEach { it.invalidate() }
    }

    private fun rebuildKeys() {
        clearActiveState()
        removeAllViews()
        rowKeyViews.clear()

        val newRows = mutableListOf<List<KeySpec>>()
        if (showNumberRow) {
            newRows.add(
                "1234567890".map { ch ->
                    KeySpec(KeyAction.CharKey(ch, ch), ch.toString())
                },
            )
        }
        val topRow = "qwertyuiop"
        val topDigits = "1234567890"
        newRows.add(
            topRow.mapIndexed { idx, ch ->
                KeySpec(
                    KeyAction.CharKey(ch, ch.uppercaseChar(), altDigit = topDigits[idx]),
                    ch.toString(),
                )
            },
        )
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
        newRows.add(
            buildList {
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SHIFT), "", weight = 1.48f, isSpecial = true))
                for (ch in "zxcvbnm") {
                    add(KeySpec(KeyAction.CharKey(ch), ch.toString()))
                }
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.BACKSPACE), "", weight = 1.48f, isSpecial = true))
            },
        )
        newRows.add(
            buildList {
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SYMBOL_LAYER), "?123", weight = 1.38f, isSpecial = true))
                add(
                    KeySpec(
                        KeyAction.CmdKey(QwertyCommand.MODE_SWITCH),
                        if (mode == QwertyMode.ENGLISH) "aあ" else "あa",
                        weight = 1.05f,
                        isSpecial = true,
                    ),
                )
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
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SHOW_IME_PICKER), "", weight = 1.0f, isSpecial = true))
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.ENTER), "", weight = 1.55f, isSpecial = true, isEnter = true))
            },
        )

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
        longPressDigitFired = false

        hit.isKeyPressed = true
        hit.invalidate()
        onKeyTouchFeedback()

        val cmd = (hit.spec.action as? KeyAction.CmdKey)?.command
        if (cmd == QwertyCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (hit.spec.action is KeyAction.CharKey) {
            showKeyPopup(hit)
            if (!showNumberRow && hit.spec.action.altDigit != null) {
                mainHandler.postDelayed(longPressDigitRunnable, longPressTimeoutMs)
            }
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
                    onStepFeedback()
                    lastSpaceDragX += step
                }
                while (lastSpaceDragX - x >= step) {
                    onCommand(QwertyCommand.CURSOR_LEFT)
                    onStepFeedback()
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
                onStepFeedback()
            }
            if (inDeleteSlide) {
                val step = dp(18f)
                while (lastDeleteSlideX - x >= step) {
                    onCommand(QwertyCommand.BACKSPACE)
                    onStepFeedback()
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
        val wasDigitLongPress = longPressDigitFired
        clearActiveState()
        when (val action = kv.spec.action) {
            is KeyAction.CharKey -> {
                val ch = when {
                    wasDigitLongPress && action.altDigit != null -> action.altDigit
                    shiftState != ShiftState.OFF -> action.upper
                    else -> action.lower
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
        mainHandler.removeCallbacks(longPressDigitRunnable)
        activeKeyView?.let {
            it.isKeyPressed = false
            it.invalidate()
        }
        activePointerId = null
        activeKeyView = null
        inSpaceDrag = false
        inDeleteSlide = false
        deleteRepeatStarted = false
        longPressDigitFired = false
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
        val pw = maxOf(kv.width, dp(44f).toInt())
        val ph = dp(48f).toInt()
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

            val padX = dp(2.4f)
            val padY = dp(3.5f)
            val radius = when {
                spec.isEnter -> dp(10f)
                spec.isSpace -> min(w - padX * 2f, h - padY * 2f) * 0.36f
                else -> dp(7f)
            }
            rect.set(padX, padY, w - padX, h - padY)

            val cmd = (spec.action as? KeyAction.CmdKey)?.command
            val isShiftActive = cmd == QwertyCommand.SHIFT && shiftState != ShiftState.OFF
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

            if (showKeyBorders) {
                shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            } else {
                val flatFill = when {
                    spec.isEnter || isShiftActive || isKeyPressed -> fill
                    spec.isSpace -> ColorUtils.setAlphaComponent(palette.specialKey, 110)
                    else -> 0
                }
                if (flatFill != 0) {
                    bgPaint.color = flatFill
                    canvas.drawRoundRect(rect, radius, radius, bgPaint)
                }
            }

            val ink = when {
                spec.isEnter -> palette.enterText
                isShiftActive -> palette.enterText
                spec.isSpace -> palette.subText
                else -> palette.text
            }

            val cx = rect.centerX()
            val cy = rect.centerY()
            val minDim = min(rect.width(), rect.height())
            val stroke = dp(1.85f)

            when (cmd) {
                QwertyCommand.SHIFT -> {
                    KeyboardKeyIcons.drawShift(
                        canvas, cx, cy, minDim * 0.27f,
                        filled = shiftState != ShiftState.OFF,
                        capsLock = shiftState == ShiftState.CAPS,
                        ink = ink,
                        strokeWidth = stroke,
                        paint = iconPaint,
                        path = iconPath,
                    )
                    return
                }
                QwertyCommand.BACKSPACE -> {
                    KeyboardKeyIcons.drawBackspace(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint, iconPath)
                    return
                }
                QwertyCommand.SHOW_IME_PICKER -> {
                    KeyboardKeyIcons.drawGlobe(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint)
                    return
                }
                QwertyCommand.ENTER -> {
                    KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, minDim * 0.25f, enterAction, ink, dp(2.0f), iconPaint, iconPath)
                    return
                }
                else -> Unit
            }

            val displayText = when {
                spec.isSpace -> when {
                    mode == QwertyMode.ROMAJI_JAPANESE && hasComposingText -> "変換"
                    mode == QwertyMode.ROMAJI_JAPANESE -> "日本語"
                    else -> "English"
                }
                spec.action is KeyAction.CharKey && shiftState != ShiftState.OFF -> {
                    spec.action.upper.toString()
                }
                else -> spec.label
            }

            textPaint.typeface = Typeface.SANS_SERIF
            textPaint.color = ink
            textPaint.textSize = when {
                spec.isSpace -> sp(13f)
                displayText.length >= 2 -> sp(13.5f)
                else -> sp(19.5f)
            }
            val fm = textPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(displayText, cx, baseline, textPaint)

            if (!showNumberRow && spec.action is KeyAction.CharKey && spec.action.altDigit != null) {
                subHintPaint.color = ColorUtils.setAlphaComponent(palette.subText, 175)
                subHintPaint.textSize = sp(9.5f)
                val sfm = subHintPaint.fontMetrics
                canvas.drawText(
                    spec.action.altDigit.toString(),
                    rect.right - dp(3.5f),
                    rect.top + dp(2f) - sfm.ascent,
                    subHintPaint,
                )
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
