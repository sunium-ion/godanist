package io.github.suniumion.godanist.keyboard.qwerty

import android.content.Context
import android.content.res.Configuration
import io.github.suniumion.godanist.ui.dp
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs

class QwertyKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs), KeyboardAppearanceTarget {

    private val renderState = QwertyRenderState(
        palette = GboardDefaultPalette.forNightMode(
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
        ),
    )

    var mode: QwertyMode
        get() = renderState.mode
        set(value) {
            if (renderState.mode != value) {
                renderState.mode = value
                renderState.shiftState = QwertyShiftState.OFF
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
                if (!value) popups.dismissAll()
            }
        }

    var hasComposingText: Boolean
        get() = renderState.hasComposingText
        set(value) {
            if (renderState.hasComposingText != value) {
                renderState.hasComposingText = value
                invalidateKeys()
            }
        }

    var hasReconvertSelection: Boolean
        get() = renderState.hasReconvertSelection
        set(value) {
            if (renderState.hasReconvertSelection != value) {
                renderState.hasReconvertSelection = value
                invalidateKeys()
            }
        }

    var enterAction: EnterAction
        get() = renderState.enterAction
        set(value) {
            if (renderState.enterAction != value) {
                renderState.enterAction = value
                invalidateKeys()
            }
        }

    override var showKeyBorders: Boolean
        get() = renderState.showKeyBorders
        set(value) {
            if (renderState.showKeyBorders != value) {
                renderState.showKeyBorders = value
                invalidateKeys()
            }
        }

    var punctuationCommaText: String
        get() = renderState.punctuationCommaText
        set(value) {
            if (renderState.punctuationCommaText != value) {
                renderState.punctuationCommaText = value
                invalidateKeys()
            }
        }

    var punctuationPeriodText: String
        get() = renderState.punctuationPeriodText
        set(value) {
            if (renderState.punctuationPeriodText != value) {
                renderState.punctuationPeriodText = value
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

    private var lastShiftTapTime: Long = 0L
    private var rows: List<List<QwertyKeySpec>> = emptyList()
    private val rowKeyViews = mutableListOf<List<QwertyKeyView>>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val popups = QwertyPopupController(this, renderState)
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
    private var upFlickDigitFired: Boolean = false
    private var downFlickUpperFired: Boolean = false

    override fun setKeyboardFont(typeface: Typeface?) {
        renderState.customTypeface = typeface
        popups.setTypeface(typeface)
        invalidateKeys()
    }

    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            if (!inputAllowed()) {
                clearActiveState()
                return
            }
            val kv = activeKeyView ?: return
            if ((kv.spec.action as? QwertyKeyAction.CmdKey)?.command == QwertyCommand.BACKSPACE && !inDeleteSlide) {
                deleteRepeatStarted = true
                popups.dismissAll()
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
        val charKey = kv.spec.action as? QwertyKeyAction.CharKey ?: return@Runnable
        if (mode != QwertyMode.ENGLISH || upFlickDigitFired || downFlickUpperFired || inSpaceDrag || inDeleteSlide) return@Runnable
        val variants = QwertyAccentCatalog.variantsFor(charKey.lower, renderState.shiftState != QwertyShiftState.OFF)
        if (variants.isEmpty()) return@Runnable
        popups.showAccentPopup(kv, variants)
        onStepFeedback()
    }

    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            if (!inputAllowed()) {
                clearActiveState()
                return
            }
            val kv = activeKeyView ?: return
            val cmd = activeArrowCommand ?: (kv.spec.action as? QwertyKeyAction.CmdKey)?.command ?: return
            if (cmd != QwertyCommand.CURSOR_LEFT &&
                cmd != QwertyCommand.CURSOR_RIGHT &&
                cmd != QwertyCommand.CURSOR_UP &&
                cmd != QwertyCommand.CURSOR_DOWN
            ) return
            cursorRepeatStarted = true
            popups.dismissArrowPopup()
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
        val cmd = (kv.spec.action as? QwertyKeyAction.CmdKey)?.command ?: return@Runnable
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

    init {
        setPadding(dp(3), dp(5), dp(3), dp(5))
        rebuildKeys()
        applyPalette()
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        renderState.palette = palette
        applyPalette()
    }

    private fun applyPalette() {
        setBackgroundColor(renderState.palette.background)
        popups.applyPalette(renderState.palette)
        invalidateKeys()
    }

    private fun rebuildKeys() {
        clearActiveState()
        removeAllViews()
        rowKeyViews.clear()
        rows = QwertyLayoutCatalog.buildRows(mode, showNumberRow)
        for (row in rows) {
            val views = row.map { spec ->
                QwertyKeyView(context, spec, renderState).also { addView(it) }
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

        hit.isKeyPressed = true
        hit.invalidate()
        onKeyTouchFeedback()

        val cmd = (hit.spec.action as? QwertyKeyAction.CmdKey)?.command
        if (cmd == QwertyCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == QwertyCommand.CURSOR_LEFT || cmd == QwertyCommand.CURSOR_RIGHT) {
            activeArrowCommand = cmd
            popups.showArrowPopup(hit, cmd, showPopup)
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == QwertyCommand.MODE_SWITCH || cmd == QwertyCommand.ENTER) {
            mainHandler.postDelayed(oneHandedLongPressRunnable, (longPressTimeoutMs + 100L).coerceAtLeast(380L))
        } else if (hit.spec.action is QwertyKeyAction.CharKey) {
            popups.showKeyPopup(hit, keyDisplayLabel(hit.spec), showPopup)
            if (mode == QwertyMode.ENGLISH &&
                QwertyAccentCatalog.variantsFor(hit.spec.action.lower, renderState.shiftState != QwertyShiftState.OFF).isNotEmpty()
            ) {
                mainHandler.postDelayed(longPressAccentRunnable, longPressTimeoutMs)
            }
        }
    }

    private fun handleMove(x: Float, y: Float) {
        val kv = activeKeyView ?: return
        if (popups.isInAccentPicker) {
            if (popups.updateAccentSelectionForX(x)) {
                onStepFeedback()
            }
            return
        }

        val cmd = (kv.spec.action as? QwertyKeyAction.CmdKey)?.command
        val dx = x - downX
        val dy = y - downY

        if (cmd == QwertyCommand.SPACE) {
            handleSpaceDrag(x, dx)
            return
        }
        if (cmd == QwertyCommand.BACKSPACE) {
            handleDeleteSlide(x, dx)
            return
        }
        if (cmd == QwertyCommand.CURSOR_LEFT || cmd == QwertyCommand.CURSOR_RIGHT) {
            handleArrowMove(kv, cmd, dx, dy)
            return
        }
        if (cmd == QwertyCommand.MODE_SWITCH || cmd == QwertyCommand.ENTER) {
            if (abs(dx) >= dp(14f) || abs(dy) >= dp(14f)) {
                mainHandler.removeCallbacks(oneHandedLongPressRunnable)
            }
            return
        }

        val charKey = kv.spec.action as? QwertyKeyAction.CharKey ?: return
        handleCharKeyMove(kv, charKey, dx, dy)
    }

    private fun handleSpaceDrag(x: Float, dx: Float) {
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
    }

    private fun handleDeleteSlide(x: Float, dx: Float) {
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

    private fun handleArrowMove(kv: QwertyKeyView, cmd: QwertyCommand, dx: Float, dy: Float) {
        val scale = (100f / flickSensitivityValue.coerceIn(50, 200)).coerceIn(0.6f, 1.6f)
        val threshold = dp(15f) * scale
        val resolved = if (kotlin.math.hypot(dx, dy) < threshold) {
            cmd
        } else if (abs(dy) >= abs(dx) * 0.85f) {
            if (dy < 0f) QwertyCommand.CURSOR_UP else QwertyCommand.CURSOR_DOWN
        } else {
            if (dx < 0f) QwertyCommand.CURSOR_LEFT else QwertyCommand.CURSOR_RIGHT
        }
        if (resolved != activeArrowCommand) {
            activeArrowCommand = resolved
            if (!cursorRepeatStarted) {
                popups.showArrowPopup(kv, resolved, showPopup)
                mainHandler.removeCallbacks(cursorRepeatRunnable)
                mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
            }
            onStepFeedback()
        } else if (!cursorRepeatStarted && resolved == cmd && abs(dy) >= dp(7f) && abs(dy) > abs(dx)) {
            mainHandler.removeCallbacks(cursorRepeatRunnable)
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        }
    }

    private fun handleCharKeyMove(kv: QwertyKeyView, charKey: QwertyKeyAction.CharKey, dx: Float, dy: Float) {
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
                    popups.updateKeyPopupText(altUp.toString())
                    onStepFeedback()
                }
            } else if (upFlickDigitFired && dy > -dp(10f)) {
                upFlickDigitFired = false
                popups.updateKeyPopupText(keyDisplayLabel(kv.spec))
            }
        }
        if (mode == QwertyMode.ENGLISH && charKey.lower != charKey.upper) {
            if (dy >= dp(18f) && abs(dy) >= abs(dx) * 0.8f) {
                if (!downFlickUpperFired) {
                    downFlickUpperFired = true
                    upFlickDigitFired = false
                    mainHandler.removeCallbacks(longPressAccentRunnable)
                    popups.updateKeyPopupText(charKey.upper.toString())
                    onStepFeedback()
                }
            } else if (downFlickUpperFired && dy < dp(10f)) {
                downFlickUpperFired = false
                popups.updateKeyPopupText(keyDisplayLabel(kv.spec))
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
        val pickedAccent = popups.selectedAccentOrNull()
        val wasUpFlickDigit = upFlickDigitFired
        val wasDownFlickUpper = downFlickUpperFired
        val resolvedArrow = activeArrowCommand
        clearActiveState()
        when (val action = kv.spec.action) {
            is QwertyKeyAction.CharKey -> {
                val ch = when {
                    pickedAccent != null -> pickedAccent
                    wasUpFlickDigit && action.altUp != null -> action.altUp
                    wasDownFlickUpper -> action.upper
                    renderState.shiftState != QwertyShiftState.OFF -> action.upper
                    else -> action.lower
                }
                onChar(ch)
                if (renderState.shiftState == QwertyShiftState.ONCE) {
                    renderState.shiftState = QwertyShiftState.OFF
                    invalidateKeys()
                }
            }
            is QwertyKeyAction.CmdKey -> {
                if (action.command == QwertyCommand.SHIFT) {
                    val now = System.currentTimeMillis()
                    renderState.shiftState = when (renderState.shiftState) {
                        QwertyShiftState.OFF -> QwertyShiftState.ONCE
                        QwertyShiftState.ONCE -> if (now - lastShiftTapTime < 350L) QwertyShiftState.CAPS else QwertyShiftState.OFF
                        QwertyShiftState.CAPS -> QwertyShiftState.OFF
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

    private fun clearActiveState() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(longPressAccentRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        mainHandler.removeCallbacks(oneHandedLongPressRunnable)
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
        popups.dismissAll()
    }

    private fun keyDisplayLabel(spec: QwertyKeySpec): String =
        QwertyLayoutCatalog.displayLabel(
            spec,
            mode,
            renderState.shiftState,
            renderState.punctuationCommaText,
            renderState.punctuationPeriodText,
        )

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
}
