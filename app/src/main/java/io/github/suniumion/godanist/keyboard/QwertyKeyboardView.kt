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
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.godan.GodanCommand
import io.github.suniumion.godanist.godan.GodanFlickPopup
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
    CURSOR_UP,
    CURSOR_DOWN,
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
    var flickSensitivityValue: Int = 72
    var inputAllowed: () -> Boolean = { true }
    var onChar: (Char) -> Unit = {}
    var onCommand: (QwertyCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressLeftHanded: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private enum class ShiftState { OFF, ONCE, CAPS }

    private sealed interface KeyAction {
        data class CharKey(
            val lower: Char,
            val upper: Char = lower.uppercaseChar(),
            val altUp: Char? = null,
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
    private var downY: Float = 0f
    private var inSpaceDrag: Boolean = false
    private var lastSpaceDragX: Float = 0f
    private var inDeleteSlide: Boolean = false
    private var lastDeleteSlideX: Float = 0f
    private var deleteRepeatStarted: Boolean = false
    private var cursorRepeatStarted: Boolean = false
    private var oneHandedLongPressTriggered: Boolean = false
    private var activeArrowCommand: QwertyCommand? = null
    private val arrowPopup by lazy(LazyThreadSafetyMode.NONE) { GodanFlickPopup(this) }
    private var upFlickDigitFired: Boolean = false
    private var downFlickUpperFired: Boolean = false
    private var inAccentPicker: Boolean = false
    private var accentVariants: List<Char> = emptyList()
    private var accentSelectedIndex: Int = 0
    private var accentPopupLeftInView: Float = 0f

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
    private var customTypeface: Typeface? = null

    private val accentContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val accentPopupBg = GradientDrawable().apply {
        cornerRadius = dp(14f)
    }
    private val accentPopupWindow = PopupWindow(
        accentContainer,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        dp(46f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8f)
        accentContainer.background = accentPopupBg
    }
    private val accentCellViews = mutableListOf<TextView>()

    fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        popupLabel.typeface = Typeface.create(typeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
        refreshAccentCellStyles()
        rowKeyViews.flatten().forEach { it.invalidate() }
    }

    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            if (!inputAllowed()) {
                clearActiveState()
                return
            }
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

    private val longPressAccentRunnable = Runnable {
        if (!inputAllowed()) {
            clearActiveState()
            return@Runnable
        }
        val kv = activeKeyView ?: return@Runnable
        val charKey = kv.spec.action as? KeyAction.CharKey ?: return@Runnable
        if (mode != QwertyMode.ENGLISH || upFlickDigitFired || downFlickUpperFired || inSpaceDrag || inDeleteSlide) return@Runnable
        val variants = QwertyAccentCatalog.variantsFor(charKey.lower, shiftState != ShiftState.OFF)
        if (variants.isEmpty()) return@Runnable
        showAccentPopup(kv, variants)
        onStepFeedback()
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
        accentPopupBg.setColor(palette.popupSurface)
        accentPopupBg.setStroke(dp(1f).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(palette.accent, 64))
        refreshAccentCellStyles()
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
                    KeyAction.CharKey(
                        ch,
                        ch.uppercaseChar(),
                        altUp = if (!showNumberRow) topDigits[idx] else null,
                    ),
                    ch.toString(),
                )
            },
        )
        val midRow = "asdfghjkl"
        val midSymbols = "@*+-=/#()"
        newRows.add(
            buildList {
                midRow.forEachIndexed { idx, ch ->
                    add(
                        KeySpec(
                            KeyAction.CharKey(ch, altUp = midSymbols[idx]),
                            ch.toString(),
                        ),
                    )
                }
                if (mode == QwertyMode.ROMAJI_JAPANESE) {
                    add(KeySpec(KeyAction.CharKey('-', '-'), "ー"))
                }
            },
        )
        val botRow = "zxcvbnm"
        val botSymbols = "':\"?!~…"
        newRows.add(
            buildList {
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SHIFT), "", weight = 1.48f, isSpecial = true))
                botRow.forEachIndexed { idx, ch ->
                    add(
                        KeySpec(
                            KeyAction.CharKey(ch, altUp = botSymbols[idx]),
                            ch.toString(),
                        ),
                    )
                }
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.BACKSPACE), "", weight = 1.48f, isSpecial = true))
            },
        )
        newRows.add(
            buildList {
                add(
                    KeySpec(
                        KeyAction.CmdKey(QwertyCommand.MODE_SWITCH),
                        "あa",
                        weight = 1.35f,
                        isSpecial = true,
                    ),
                )
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SYMBOL_LAYER), "!?#", weight = 1.15f, isSpecial = true))
                add(
                    if (mode == QwertyMode.ROMAJI_JAPANESE) {
                        KeySpec(KeyAction.CharKey(',', ','), "、", weight = 0.85f)
                    } else {
                        KeySpec(KeyAction.CharKey(',', ','), ",", weight = 0.85f)
                    },
                )
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.SPACE), "", weight = 2.15f, isSpace = true))
                add(
                    if (mode == QwertyMode.ROMAJI_JAPANESE) {
                        KeySpec(KeyAction.CharKey('.', '.'), "。", weight = 0.85f)
                    } else {
                        KeySpec(KeyAction.CharKey('.', '.'), ".", weight = 0.85f)
                    },
                )
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.CURSOR_LEFT), "", weight = 0.95f, isSpecial = true))
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.CURSOR_RIGHT), "", weight = 0.95f, isSpecial = true))
                add(KeySpec(KeyAction.CmdKey(QwertyCommand.ENTER), "", weight = 1.75f, isSpecial = true, isEnter = true))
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
        if (!inputAllowed()) {
            if (activeKeyView != null) cancelInput()
            return false
        }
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
                    if (activeKeyView != null && !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted && !cursorRepeatStarted && !oneHandedLongPressTriggered) {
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
                    handleMove(event.getX(idx), event.getY(idx))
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
        downY = y
        inSpaceDrag = false
        lastSpaceDragX = x
        inDeleteSlide = false
        lastDeleteSlideX = x
        deleteRepeatStarted = false
        cursorRepeatStarted = false
        oneHandedLongPressTriggered = false
        activeArrowCommand = null
        upFlickDigitFired = false
        downFlickUpperFired = false
        inAccentPicker = false
        accentVariants = emptyList()
        accentSelectedIndex = 0

        hit.isKeyPressed = true
        hit.invalidate()
        onKeyTouchFeedback()

        val cmd = (hit.spec.action as? KeyAction.CmdKey)?.command
        if (cmd == QwertyCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == QwertyCommand.CURSOR_LEFT || cmd == QwertyCommand.CURSOR_RIGHT) {
            activeArrowCommand = cmd
            showArrowPopup(hit, cmd)
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == QwertyCommand.MODE_SWITCH || cmd == QwertyCommand.ENTER) {
            mainHandler.postDelayed(oneHandedLongPressRunnable, (longPressTimeoutMs + 100L).coerceAtLeast(380L))
        } else if (hit.spec.action is KeyAction.CharKey) {
            showKeyPopup(hit)
            if (mode == QwertyMode.ENGLISH &&
                QwertyAccentCatalog.variantsFor(hit.spec.action.lower, shiftState != ShiftState.OFF).isNotEmpty()
            ) {
                mainHandler.postDelayed(longPressAccentRunnable, longPressTimeoutMs)
            }
        }
    }

    private fun handleMove(x: Float, y: Float) {
        val kv = activeKeyView ?: return
        if (inAccentPicker && accentVariants.isNotEmpty()) {
            val pad = dp(4f)
            val cellW = dp(38f)
            val newIdx = ((x - accentPopupLeftInView - pad) / cellW).toInt().coerceIn(0, accentVariants.lastIndex)
            if (newIdx != accentSelectedIndex) {
                accentSelectedIndex = newIdx
                refreshAccentCellStyles()
                onStepFeedback()
            }
            return
        }

        val cmd = (kv.spec.action as? KeyAction.CmdKey)?.command
        val dx = x - downX
        val dy = y - downY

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
            return
        }

        if (cmd == QwertyCommand.CURSOR_LEFT || cmd == QwertyCommand.CURSOR_RIGHT) {
            val scale = (100f / flickSensitivityValue.coerceIn(50, 200)).coerceIn(0.6f, 1.6f)
            val threshold = dp(24f) * scale
            val resolved = if (kotlin.math.hypot(dx, dy) < threshold) {
                cmd
            } else if (abs(dx) >= abs(dy)) {
                if (dx < 0f) QwertyCommand.CURSOR_LEFT else QwertyCommand.CURSOR_RIGHT
            } else {
                if (dy < 0f) QwertyCommand.CURSOR_UP else QwertyCommand.CURSOR_DOWN
            }
            if (resolved != activeArrowCommand) {
                activeArrowCommand = resolved
                if (!cursorRepeatStarted) {
                    showArrowPopup(kv, resolved)
                }
                onStepFeedback()
            }
            return
        }

        if (cmd == QwertyCommand.MODE_SWITCH || cmd == QwertyCommand.ENTER) {
            if (abs(dx) >= dp(14f) || abs(dy) >= dp(14f)) {
                mainHandler.removeCallbacks(oneHandedLongPressRunnable)
            }
            return
        }

        val charKey = kv.spec.action as? KeyAction.CharKey ?: return
        if (abs(dx) >= dp(14f) || abs(dy) >= dp(14f)) {
            mainHandler.removeCallbacks(longPressAccentRunnable)
        }
        val altUp = charKey.altUp
        if (altUp != null) {
            if (dy <= -dp(18f) && abs(dy) >= abs(dx) * 0.8f) {
                if (!upFlickDigitFired) {
                    upFlickDigitFired = true
                    downFlickUpperFired = false
                    mainHandler.removeCallbacks(longPressAccentRunnable)
                    popupLabel.text = altUp.toString()
                    onStepFeedback()
                }
            } else if (upFlickDigitFired && dy > -dp(10f)) {
                upFlickDigitFired = false
                popupLabel.text = if (shiftState != ShiftState.OFF) {
                    charKey.upper.toString()
                } else {
                    kv.spec.label
                }
            }
        }
        if (mode == QwertyMode.ENGLISH && charKey.lower != charKey.upper) {
            if (dy >= dp(18f) && abs(dy) >= abs(dx) * 0.8f) {
                if (!downFlickUpperFired) {
                    downFlickUpperFired = true
                    upFlickDigitFired = false
                    mainHandler.removeCallbacks(longPressAccentRunnable)
                    popupLabel.text = charKey.upper.toString()
                    onStepFeedback()
                }
            } else if (downFlickUpperFired && dy < dp(10f)) {
                downFlickUpperFired = false
                popupLabel.text = if (shiftState != ShiftState.OFF) {
                    charKey.upper.toString()
                } else {
                    kv.spec.label
                }
            }
        }
    }

    private fun finishTracking() {
        val shouldCommit = !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted && !cursorRepeatStarted && !oneHandedLongPressTriggered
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
        val pickedAccent = if (inAccentPicker) accentVariants.getOrNull(accentSelectedIndex) else null
        val wasUpFlickDigit = upFlickDigitFired
        val wasDownFlickUpper = downFlickUpperFired
        val resolvedArrow = activeArrowCommand
        clearActiveState()
        when (val action = kv.spec.action) {
            is KeyAction.CharKey -> {
                val ch = when {
                    pickedAccent != null -> pickedAccent
                    wasUpFlickDigit && action.altUp != null -> action.altUp
                    wasDownFlickUpper -> action.upper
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
                } else if (action.command == QwertyCommand.CURSOR_LEFT || action.command == QwertyCommand.CURSOR_RIGHT) {
                    onCommand(resolvedArrow ?: action.command)
                } else {
                    onCommand(action.command)
                }
            }
        }
    }

    fun cancelInput() {
        clearActiveState()
    }

    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            if (!inputAllowed()) {
                clearActiveState()
                return
            }
            val kv = activeKeyView ?: return
            val cmd = activeArrowCommand ?: (kv.spec.action as? KeyAction.CmdKey)?.command ?: return
            if (cmd != QwertyCommand.CURSOR_LEFT &&
                cmd != QwertyCommand.CURSOR_RIGHT &&
                cmd != QwertyCommand.CURSOR_UP &&
                cmd != QwertyCommand.CURSOR_DOWN
            ) return
            cursorRepeatStarted = true
            arrowPopup.dismiss()
            onCommand(cmd)
            onStepFeedback()
            mainHandler.postDelayed(this, 80L)
        }
    }

    private val oneHandedLongPressRunnable = Runnable {
        if (!inputAllowed()) {
            clearActiveState()
            return@Runnable
        }
        val kv = activeKeyView ?: return@Runnable
        val cmd = (kv.spec.action as? KeyAction.CmdKey)?.command ?: return@Runnable
        when (cmd) {
            QwertyCommand.MODE_SWITCH -> {
                oneHandedLongPressTriggered = true
                onStepFeedback()
                onLongPressLeftHanded()
            }
            QwertyCommand.ENTER -> {
                oneHandedLongPressTriggered = true
                onStepFeedback()
                onLongPressRightHanded()
            }
            else -> Unit
        }
    }

    private fun showArrowPopup(anchor: View, cmd: QwertyCommand) {
        if (!showPopup || !anchor.isAttachedToWindow || !isAttachedToWindow) return
        val godanCmd = when (cmd) {
            QwertyCommand.CURSOR_LEFT -> GodanCommand.CURSOR_LEFT
            QwertyCommand.CURSOR_RIGHT -> GodanCommand.CURSOR_RIGHT
            QwertyCommand.CURSOR_UP -> GodanCommand.CURSOR_UP
            QwertyCommand.CURSOR_DOWN -> GodanCommand.CURSOR_DOWN
            else -> return
        }
        arrowPopup.updateStyle(
            surfaceColor = palette.popupSurface,
            textColor = palette.text,
            accentColor = palette.accent,
            typeface = customTypeface,
        )
        arrowPopup.showArrow(anchor, godanCmd)
    }

    private fun clearActiveState() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(longPressAccentRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        mainHandler.removeCallbacks(oneHandedLongPressRunnable)
        arrowPopup.dismiss()
        activeKeyView?.let {
            it.isKeyPressed = false
            it.invalidate()
        }
        activePointerId = null
        activeKeyView = null
        inSpaceDrag = false
        inDeleteSlide = false
        deleteRepeatStarted = false
        cursorRepeatStarted = false
        oneHandedLongPressTriggered = false
        activeArrowCommand = null
        upFlickDigitFired = false
        downFlickUpperFired = false
        inAccentPicker = false
        accentVariants = emptyList()
        accentSelectedIndex = 0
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

    private fun showAccentPopup(kv: QwertyKeyView, variants: List<Char>) {
        if (!kv.isAttachedToWindow || !isAttachedToWindow) return
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
        inAccentPicker = true
        accentVariants = variants
        accentSelectedIndex = 0

        val pad = dp(4f).toInt()
        val cellW = dp(38f).toInt()
        val cellH = dp(38f).toInt()
        accentContainer.setPadding(pad, pad, pad, pad)
        accentContainer.removeAllViews()
        accentCellViews.clear()
        for (ch in variants) {
            val tv = TextView(context).apply {
                text = ch.toString()
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                includeFontPadding = false
            }
            accentCellViews += tv
            accentContainer.addView(tv, LinearLayout.LayoutParams(cellW, cellH))
        }
        refreshAccentCellStyles()

        val totalW = pad * 2 + cellW * variants.size
        val totalH = dp(46f).toInt()
        kv.getLocationInWindow(anchorLocation)
        getLocationInWindow(rootLocation)
        val minX = rootLocation[0] + dp(4f).toInt()
        val maxX = rootLocation[0] + width - totalW - dp(4f).toInt()
        val x = (anchorLocation[0] + (kv.width - totalW) / 2).coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - totalH - dp(6f).toInt()
        accentPopupLeftInView = (x - rootLocation[0]).toFloat()

        if (accentPopupWindow.isShowing) {
            accentPopupWindow.update(x, y, totalW, totalH)
        } else {
            accentPopupWindow.width = totalW
            accentPopupWindow.height = totalH
            runCatching { accentPopupWindow.showAtLocation(this, Gravity.NO_GRAVITY, x, y) }
        }
    }

    private fun refreshAccentCellStyles() {
        val baseTf = customTypeface ?: Typeface.SANS_SERIF
        val boldTf = Typeface.create(baseTf, Typeface.BOLD)
        accentCellViews.forEachIndexed { index, tv ->
            val selected = index == accentSelectedIndex
            tv.setTextColor(palette.text)
            tv.typeface = if (selected) boldTf else baseTf
            tv.background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = dp(10f)
                    setColor(palette.candidateHighlight)
                }
            } else {
                null
            }
        }
    }

    private fun dismissPopup() {
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
        if (accentPopupWindow.isShowing) {
            runCatching { accentPopupWindow.dismiss() }
        }
        arrowPopup.dismiss()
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

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            cancelInput()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            cancelInput()
        }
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

            if (spec.isEnter) {
                KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, rect)
            } else if (spec.isSpace && !showKeyBorders) {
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
                    spec.isSpace -> ColorUtils.setAlphaComponent(palette.specialKey, 165)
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
                spec.isSpace -> palette.text
                else -> palette.text
            }

            val cx = rect.centerX()
            val cy = rect.centerY()
            val minDim = min(rect.width(), rect.height())
            val stroke = dp(1.85f)

            when (cmd) {
                QwertyCommand.SHIFT -> {
                    KeyboardKeyIcons.drawShift(
                        canvas, cx, cy, minDim * 0.21f,
                        filled = shiftState != ShiftState.OFF,
                        capsLock = shiftState == ShiftState.CAPS,
                        ink = ink,
                        strokeWidth = dp(1.75f),
                        paint = iconPaint,
                        path = iconPath,
                    )
                    return
                }
                QwertyCommand.BACKSPACE -> {
                    KeyboardKeyIcons.drawBackspace(canvas, cx, cy, minDim * 0.21f, ink, dp(1.75f), iconPaint, iconPath)
                    return
                }
                QwertyCommand.SHOW_IME_PICKER -> {
                    KeyboardKeyIcons.drawGlobe(canvas, cx, cy, minDim * 0.27f, ink, stroke, iconPaint)
                    return
                }
                QwertyCommand.CURSOR_LEFT -> {
                    KeyboardKeyIcons.drawTriangleHorizontal(
                        canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, resources.displayMetrics.density),
                        pointRight = false,
                        ink = ink,
                        paint = iconPaint,
                        path = iconPath,
                    )
                    return
                }
                QwertyCommand.CURSOR_RIGHT -> {
                    KeyboardKeyIcons.drawTriangleHorizontal(
                        canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, resources.displayMetrics.density),
                        pointRight = true,
                        ink = ink,
                        paint = iconPaint,
                        path = iconPath,
                    )
                    return
                }
                QwertyCommand.MODE_SWITCH -> {
                    textPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
                    val smallSize = sp(13.5f)
                    val largeSize = sp(22f)
                    val isEn = mode == QwertyMode.ENGLISH
                    textPaint.textSize = if (isEn) smallSize else largeSize
                    val wJp = textPaint.measureText("あ")
                    textPaint.textSize = if (isEn) largeSize else smallSize
                    val wEn = textPaint.measureText("a")
                    val startX = cx - (wJp + wEn) * 0.5f
                    textPaint.textAlign = Paint.Align.LEFT

                    textPaint.textSize = if (isEn) smallSize else largeSize
                    val fmJp = textPaint.fontMetrics
                    val baseJp = cy - (fmJp.ascent + fmJp.descent) * 0.5f
                    textPaint.color = if (isEn) ColorUtils.setAlphaComponent(ink, 110) else ink
                    canvas.drawText("あ", startX, baseJp, textPaint)

                    textPaint.textSize = if (isEn) largeSize else smallSize
                    val fmEn = textPaint.fontMetrics
                    val baseEn = cy - (fmEn.ascent + fmEn.descent) * 0.5f
                    textPaint.color = if (isEn) ink else ColorUtils.setAlphaComponent(ink, 110)
                    canvas.drawText("a", startX + wJp, baseEn, textPaint)

                    textPaint.textAlign = Paint.Align.CENTER
                    return
                }
                QwertyCommand.ENTER -> {
                    val enterIconR = KeyboardKeyIcons.enterPillIconRadius(rect)
                    KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, enterIconR, enterAction, ink, dp(2.0f), iconPaint, iconPath)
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

            textPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
            textPaint.color = ink
            textPaint.textSize = when {
                spec.isSpace -> sp(13f)
                cmd == QwertyCommand.SYMBOL_LAYER -> sp(16f)
                displayText == "、" || displayText == "。" -> sp(20f)
                displayText.length >= 2 -> sp(14.5f)
                else -> sp(25f)
            }
            if (displayText == "、" || displayText == "。") {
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

            if (spec.action is KeyAction.CharKey && spec.action.altUp != null) {
                subHintPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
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
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
