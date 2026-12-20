package io.github.suniumion.godanist.keyboard.flick

import android.annotation.SuppressLint
import android.content.Context
import io.github.suniumion.godanist.ui.dp
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.godan.GodanCommand
import io.github.suniumion.godanist.keyboard.godan.GodanDirection
import io.github.suniumion.godanist.keyboard.godan.GodanFlickPopup
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Gboard-compliant 12-key flick keyboard supporting both Japanese kana flick and English 12-key flick.
 */
class FlickKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs), KeyboardAppearanceTarget {

    enum class ShiftState { OFF, ONCE, CAPS }

    private val renderState = FlickRenderState(
        palette = GboardDefaultPalette.forNightMode(
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
        ),
    )

    var mode: FlickKeyboardMode
        get() = renderState.mode
        set(value) {
            if (renderState.mode != value) {
                renderState.mode = value
                renderState.shiftState = ShiftState.OFF
                rebuildKeys()
            }
        }

    var showPopup: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (!value) popup.dismiss()
            }
        }

    var showFlickGuide: Boolean
        get() = renderState.showFlickGuide
        set(value) {
            if (renderState.showFlickGuide != value) {
                renderState.showFlickGuide = value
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

    override var showKeyBorders: Boolean
        get() = renderState.showKeyBorders
        set(value) {
            if (renderState.showKeyBorders != value) {
                renderState.showKeyBorders = value
                invalidateKeys()
                invalidate()
            }
        }

    var useHalfWidthSpace: Boolean
        get() = renderState.useHalfWidthSpace
        set(value) {
            if (renderState.useHalfWidthSpace != value) {
                renderState.useHalfWidthSpace = value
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

    var hasComposingText: Boolean
        get() = renderState.hasComposingText
        set(value) {
            if (renderState.hasComposingText != value) {
                renderState.hasComposingText = value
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

    var longPressTimeoutMs: Long = 300L
    var flickSensitivityValue: Int = 72
    var inputAllowed: () -> Boolean = { true }

    var onLiteral: (String) -> Unit = {}
    var onCommand: (FlickCommand) -> Unit = {}
    var onDeleteRepeat: (Boolean) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressLeftHanded: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private var lastShiftTapTime: Long = 0L

    private var keys: List<FlickKeySpec> = emptyList()
    private val keyViews = mutableListOf<FlickKeyView>()
    private val popup = GodanFlickPopup(this)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val colWeights = floatArrayOf(0.90f, 1.05f, 1.05f, 1.05f, 0.95f)
    private val weightSum = colWeights.sum()
    private val colDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = dp(1f).coerceAtLeast(1f)
    }

    private var activePointerId: Int? = null
    private var activeKey: FlickKeyView? = null
    private var activeDirection: GodanDirection = GodanDirection.CENTER
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var inSpaceDrag: Boolean = false
    private var lastSpaceDragX: Float = 0f
    private var inDeleteSlide: Boolean = false
    private var lastDeleteSlideX: Float = 0f
    private var deleteRepeatStarted: Boolean = false
    private var cursorRepeatStarted: Boolean = false
    private var oneHandedLongPressTriggered: Boolean = false

    private val deleteRepeatRunnable = Runnable {
        val current = activeKey ?: return@Runnable
        if ((current.spec.center.action as? FlickSlotAction.Cmd)?.command == FlickCommand.BACKSPACE &&
            !inDeleteSlide && inputAllowed()
        ) {
            deleteRepeatStarted = true
            popup.dismiss()
            onDeleteRepeat(true)
        }
    }

    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            val current = activeKey ?: return
            if (!inputAllowed() || !isCursorKey(current.spec)) return
            cursorRepeatStarted = true
            popup.dismiss()
            val slot = current.spec.slotFor(activeDirection) ?: current.spec.center
            val cmd = (slot.action as? FlickSlotAction.Cmd)?.command ?: return
            onCommand(cmd)
            onStepFeedback()
            mainHandler.postDelayed(this, 80L)
        }
    }

    private val oneHandedLongPressRunnable = Runnable {
        val current = activeKey ?: return@Runnable
        if (!inputAllowed() || activeDirection != GodanDirection.CENTER) return@Runnable
        val cmd = (current.spec.center.action as? FlickSlotAction.Cmd)?.command ?: return@Runnable
        when (cmd) {
            FlickCommand.MODE_SWITCH -> {
                oneHandedLongPressTriggered = true
                popup.dismiss()
                onStepFeedback()
                onLongPressLeftHanded()
            }
            FlickCommand.ENTER -> {
                oneHandedLongPressTriggered = true
                popup.dismiss()
                onStepFeedback()
                onLongPressRightHanded()
            }
            else -> Unit
        }
    }

    init {
        isMotionEventSplittingEnabled = true
        setPadding(dp(4), dp(4), dp(4), dp(4))
        rebuildKeys()
        applyPalette()
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        renderState.palette = palette
        applyPalette()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
        renderState.customTypeface = typeface
        popup.updateStyle(
            surfaceColor = renderState.palette.popupSurface,
            textColor = renderState.palette.text,
            accentColor = renderState.palette.accent,
            typeface = typeface,
        )
        invalidateKeys()
    }

    fun resetShiftIfOnce() {
        if (renderState.shiftState == ShiftState.ONCE) {
            renderState.shiftState = ShiftState.OFF
            invalidateKeys()
        }
    }

    fun setShiftOnceIfOff() {
        if (mode == FlickKeyboardMode.ENGLISH && renderState.shiftState == ShiftState.OFF) {
            renderState.shiftState = ShiftState.ONCE
            invalidateKeys()
        }
    }

    fun cycleShiftFromCaseToggle() {
        val now = System.currentTimeMillis()
        renderState.shiftState = when (renderState.shiftState) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> if (now - lastShiftTapTime < 350L) ShiftState.CAPS else ShiftState.OFF
            ShiftState.CAPS -> ShiftState.OFF
        }
        lastShiftTapTime = now
        invalidateKeys()
    }

    private fun invalidateKeys() {
        keyViews.forEach { it.invalidate() }
    }

    private fun applyPalette() {
        val palette = renderState.palette
        setBackgroundColor(palette.background)
        colDividerPaint.color = palette.candidateDivider
        popup.updateStyle(
            surfaceColor = palette.popupSurface,
            textColor = palette.text,
            accentColor = palette.accent,
            typeface = renderState.customTypeface,
        )
        invalidateKeys()
        invalidate()
    }

    private fun rebuildKeys() {
        clearActiveKeyState()
        removeAllViews()
        keyViews.clear()
        keys = FlickLayoutCatalog.buildKeys(mode)
        for (spec in keys) {
            val kv = FlickKeyView(context, spec, renderState) { activeDirection }
            keyViews += kv
            addView(kv)
        }
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val desiredHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            dp(224)
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        setMeasuredDimension(width, desiredHeight)

        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (desiredHeight - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = innerH / 4f
        val colWidths = FloatArray(5) { idx -> innerW * (colWeights[idx] / weightSum) }

        for (kv in keyViews) {
            val w = colWidths[kv.spec.col].toInt().coerceAtLeast(1)
            val h = (rowH * kv.spec.rowSpan).toInt().coerceAtLeast(1)
            kv.measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val innerW = (r - l - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (b - t - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = innerH / 4f

        val colStarts = FloatArray(6)
        colStarts[0] = paddingLeft.toFloat()
        for (i in 0 until 5) {
            colStarts[i + 1] = colStarts[i] + innerW * (colWeights[i] / weightSum)
        }

        for (kv in keyViews) {
            val left = colStarts[kv.spec.col].toInt()
            val right = colStarts[kv.spec.col + 1].toInt()
            val top = (paddingTop + kv.spec.row * rowH).toInt()
            val bottom = (paddingTop + (kv.spec.row + kv.spec.rowSpan) * rowH).toInt()
            kv.layout(left, top, right, bottom)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!showKeyBorders && width > 0 && height > 0) {
            val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
            val xLeft = paddingLeft + innerW * (colWeights[0] / weightSum)
            val xRight = paddingLeft + innerW * ((colWeights[0] + colWeights[1] + colWeights[2] + colWeights[3]) / weightSum)
            val topY = paddingTop + dp(12f)
            val bottomY = height - paddingBottom - dp(12f)
            if (bottomY > topY) {
                canvas.drawLine(xLeft, topY, xLeft, bottomY, colDividerPaint)
                canvas.drawLine(xRight, topY, xRight, bottomY, colDividerPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!inputAllowed()) {
            if (activeKey != null) cancelInput()
            return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pointerIndex = event.actionIndex
                startPointerTracking(event.getPointerId(pointerIndex), event.getX(pointerIndex), event.getY(pointerIndex))
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val pointerIndex = event.actionIndex
                val newPointerId = event.getPointerId(pointerIndex)
                val newX = event.getX(pointerIndex)
                val newY = event.getY(pointerIndex)
                if (findKeyAt(newX, newY) != null) {
                    if (activeKey != null && !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted && !cursorRepeatStarted && !oneHandedLongPressTriggered) {
                        commitActiveKey()
                    } else {
                        clearActiveKeyState()
                    }
                    startPointerTracking(newPointerId, newX, newY)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerId = activePointerId ?: return true
                val pointerIndex = event.findPointerIndex(pointerId)
                if (pointerIndex < 0) return true
                handleMove(event.getX(pointerIndex), event.getY(pointerIndex))
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pointerId = event.getPointerId(event.actionIndex)
                if (pointerId == activePointerId) finishActivePointer()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pointerId = event.getPointerId(event.actionIndex)
                if (pointerId == activePointerId) finishActivePointer() else clearActiveKeyState()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelInput()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startPointerTracking(pointerId: Int, x: Float, y: Float) {
        val hitKey = findKeyAt(x, y) ?: return
        onInteraction()
        activePointerId = pointerId
        activeKey = hitKey
        activeDirection = GodanDirection.CENTER
        downX = x
        downY = y
        inSpaceDrag = false
        lastSpaceDragX = x
        inDeleteSlide = false
        lastDeleteSlideX = x
        deleteRepeatStarted = false
        cursorRepeatStarted = false
        oneHandedLongPressTriggered = false

        hitKey.isKeyPressed = true
        hitKey.invalidate()
        onKeyTouchFeedback()
        updatePopupForActiveKey()

        val cmd = (hitKey.spec.center.action as? FlickSlotAction.Cmd)?.command
        if (cmd == FlickCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (isCursorKey(hitKey.spec)) {
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == FlickCommand.MODE_SWITCH || cmd == FlickCommand.ENTER) {
            mainHandler.postDelayed(oneHandedLongPressRunnable, (longPressTimeoutMs + 120L).coerceAtLeast(380L))
        }
    }

    private fun handleMove(x: Float, y: Float) {
        val key = activeKey ?: return
        val cmd = (key.spec.center.action as? FlickSlotAction.Cmd)?.command
        val dx = x - downX
        val dy = y - downY

        if (cmd == FlickCommand.SPACE) {
            if (!inSpaceDrag && abs(dx) >= dp(14f)) {
                inSpaceDrag = true
                lastSpaceDragX = x
                popup.dismiss()
            }
            if (inSpaceDrag) {
                val step = dp(14f)
                while (x - lastSpaceDragX >= step) {
                    onCommand(FlickCommand.CURSOR_RIGHT)
                    onStepFeedback()
                    lastSpaceDragX += step
                }
                while (lastSpaceDragX - x >= step) {
                    onCommand(FlickCommand.CURSOR_LEFT)
                    onStepFeedback()
                    lastSpaceDragX -= step
                }
            }
            return
        }

        if (cmd == FlickCommand.BACKSPACE) {
            if (!inDeleteSlide && dx <= -dp(20f)) {
                mainHandler.removeCallbacks(deleteRepeatRunnable)
                if (deleteRepeatStarted) {
                    deleteRepeatStarted = false
                    onDeleteRepeat(false)
                }
                inDeleteSlide = true
                lastDeleteSlideX = x
                popup.dismiss()
                onCommand(FlickCommand.BACKSPACE)
                onStepFeedback()
            }
            if (inDeleteSlide) {
                val step = dp(18f)
                while (lastDeleteSlideX - x >= step) {
                    onCommand(FlickCommand.BACKSPACE)
                    onStepFeedback()
                    lastDeleteSlideX -= step
                }
            }
            return
        }

        if (hypot(dx, dy) >= dp(14f)) {
            mainHandler.removeCallbacks(oneHandedLongPressRunnable)
        }

        val resolvedDirection = resolveDirection(key.spec, dx, dy)
        if (resolvedDirection != activeDirection) {
            activeDirection = resolvedDirection
            if (!cursorRepeatStarted) {
                updatePopupForActiveKey()
                if (isCursorKey(key.spec)) {
                    mainHandler.removeCallbacks(cursorRepeatRunnable)
                    mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
                }
            }
            onStepFeedback()
        } else if (isCursorKey(key.spec) &&
            !cursorRepeatStarted &&
            resolvedDirection == GodanDirection.CENTER &&
            abs(dy) >= dp(7f) &&
            abs(dy) > abs(dx)
        ) {
            mainHandler.removeCallbacks(cursorRepeatRunnable)
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        }
    }

    private fun resolveDirection(spec: FlickKeySpec, dx: Float, dy: Float): GodanDirection {
        val scale = (100f / flickSensitivityValue.coerceIn(50, 200)).coerceIn(0.6f, 1.6f)
        val isCursor = isCursorKey(spec)
        val baseDp = if (isCursor) 17f else 24f
        val threshold = dp(baseDp) * scale
        if (hypot(dx, dy) < threshold) return GodanDirection.CENTER

        val primary = if (isCursor) {
            if (abs(dy) >= abs(dx) * 0.85f) {
                if (dy < 0f) GodanDirection.UP else GodanDirection.DOWN
            } else {
                if (dx < 0f) GodanDirection.LEFT else GodanDirection.RIGHT
            }
        } else if (abs(dx) >= abs(dy)) {
            if (dx < 0f) GodanDirection.LEFT else GodanDirection.RIGHT
        } else {
            if (dy < 0f) GodanDirection.UP else GodanDirection.DOWN
        }
        if (spec.slotFor(primary) != null) return primary
        return GodanDirection.CENTER
    }

    private fun updatePopupForActiveKey() {
        if (!showPopup) {
            popup.dismiss()
            return
        }
        val key = activeKey ?: run {
            popup.dismiss()
            return
        }
        val slot = key.spec.slotFor(activeDirection) ?: key.spec.center
        val cmd = (slot.action as? FlickSlotAction.Cmd)?.command
        if (cmd == FlickCommand.SPACE || cmd == FlickCommand.ENTER || cmd == FlickCommand.BACKSPACE ||
            cmd == FlickCommand.MODE_SWITCH || cmd == FlickCommand.SYMBOL_LAYER || cmd == FlickCommand.UNDO ||
            cmd == FlickCommand.CASE_TOGGLE
        ) {
            popup.dismiss()
            return
        }
        val arrowCmd = when (cmd) {
            FlickCommand.CURSOR_LEFT -> GodanCommand.CURSOR_LEFT
            FlickCommand.CURSOR_RIGHT -> GodanCommand.CURSOR_RIGHT
            FlickCommand.CURSOR_UP -> GodanCommand.CURSOR_UP
            FlickCommand.CURSOR_DOWN -> GodanCommand.CURSOR_DOWN
            else -> null
        }
        if (arrowCmd != null) {
            popup.showArrow(key, arrowCmd)
            return
        }
        val label = when {
            key.spec.isLetterGroup && renderState.shiftState != ShiftState.OFF -> slot.label.uppercase()
            slot.label == "、" -> renderState.punctuationCommaText
            slot.label == "。" -> renderState.punctuationPeriodText
            else -> slot.label
        }
        popup.show(key, label, activeDirection != GodanDirection.CENTER)
    }

    private fun finishActivePointer() {
        val shouldCommit = !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted && !cursorRepeatStarted && !oneHandedLongPressTriggered
        if (shouldCommit) commitActiveKey() else clearActiveKeyState()
    }

    private fun commitActiveKey() {
        val key = activeKey ?: run {
            clearActiveKeyState()
            return
        }
        val dir = activeDirection
        clearActiveKeyState()
        val slot = key.spec.slotFor(dir) ?: key.spec.center
        when (val action = slot.action) {
            is FlickSlotAction.Literal -> {
                val mapped = when (action.text) {
                    "、" -> renderState.punctuationCommaText
                    "。" -> renderState.punctuationPeriodText
                    else -> action.text
                }
                val out = if (key.spec.isLetterGroup && renderState.shiftState != ShiftState.OFF) {
                    mapped.uppercase()
                } else {
                    mapped
                }
                onLiteral(out)
                if (key.spec.isLetterGroup && renderState.shiftState == ShiftState.ONCE) {
                    renderState.shiftState = ShiftState.OFF
                    invalidateKeys()
                }
            }
            is FlickSlotAction.Cmd -> onCommand(action.command)
        }
    }

    fun cancelInput() {
        clearActiveKeyState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            clearActiveKeyState()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            clearActiveKeyState()
        }
    }

    override fun onDetachedFromWindow() {
        clearActiveKeyState()
        super.onDetachedFromWindow()
    }

    private fun clearActiveKeyState() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        mainHandler.removeCallbacks(oneHandedLongPressRunnable)
        if (deleteRepeatStarted) {
            deleteRepeatStarted = false
            onDeleteRepeat(false)
        }
        activeKey?.let {
            it.isKeyPressed = false
            it.invalidate()
        }
        activePointerId = null
        activeKey = null
        activeDirection = GodanDirection.CENTER
        inSpaceDrag = false
        inDeleteSlide = false
        deleteRepeatStarted = false
        cursorRepeatStarted = false
        oneHandedLongPressTriggered = false
        popup.dismiss()
    }

    private fun isCursorKey(spec: FlickKeySpec): Boolean {
        val cmd = (spec.center.action as? FlickSlotAction.Cmd)?.command
        return cmd == FlickCommand.CURSOR_LEFT || cmd == FlickCommand.CURSOR_RIGHT
    }

    private fun findKeyAt(x: Float, y: Float): FlickKeyView? =
        keyViews.firstOrNull { kv ->
            x >= kv.left && x < kv.right && y >= kv.top && y < kv.bottom
        }
}
