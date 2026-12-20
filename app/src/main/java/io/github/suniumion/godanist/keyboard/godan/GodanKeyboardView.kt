package io.github.suniumion.godanist.keyboard.godan

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs
import kotlin.math.hypot

class GodanKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs), KeyboardAppearanceTarget {

    var hasComposingText: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.hasComposingText = value }
            }
        }

    var hasReconvertSelection: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.hasReconvertSelection = value }
            }
        }

    var layoutStyle: GodanLayoutStyle = GodanLayoutStyle.PLUS
        set(value) {
            if (field != value) {
                field = value
                cancelInput()
                val specs = GodanDefaultLayout.keysFor(value)
                keyViews.forEachIndexed { idx, kv -> kv.spec = specs[idx] }
                applyPalette()
            }
        }

    var showPopup: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (!value) popup.dismiss()
            }
        }

    var showDirectionalHints: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.showDirectionalHints = value }
            }
        }

    override var showKeyBorders: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.showKeyBorders = value }
            }
        }

    var useHalfWidthSpace: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.useHalfWidthSpace = value }
            }
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.enterAction = value }
            }
        }

    var longPressTimeoutMs: Long = 300L
    var flickSensitivityValue: Int = 100
    var punctuationCommaText: String = "、"
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.punctuationCommaText = value }
            }
        }
    var punctuationPeriodText: String = "。"
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.punctuationPeriodText = value }
            }
        }
    var symbolSlashText: String = "・"
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.symbolSlashText = value }
            }
        }
    var inputAllowed: () -> Boolean = { true }

    var onCode: (String) -> Unit = {}
    var onLiteral: (String) -> Unit = {}
    var onCommand: (GodanCommand) -> Unit = {}
    var onDeleteRepeat: (Boolean) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onSlotTouchFeedback: (GodanKeySpec) -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressLeftHanded: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private val keys: List<GodanKeySpec> = GodanDefaultLayout.keys
    private val keyViews: List<GodanKeyView> = keys.map { GodanKeyView(context, it) }
    private val popup = GodanFlickPopup(this)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val colWeights = floatArrayOf(0.90f, 1.05f, 1.05f, 1.05f, 0.95f)
    private val weightSum = colWeights.sum()
    private val colDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = dp(1f).coerceAtLeast(1f)
    }

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )
    private var keyboardTypeface: Typeface? = null

    private var activePointerId: Int? = null
    private var activeKey: GodanKeyView? = null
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

    private val oneHandedLongPressRunnable = Runnable {
        val current = activeKey ?: return@Runnable
        if (!inputAllowed() || activeDirection != GodanDirection.CENTER) return@Runnable
        val cmd = (current.spec.center.action as? GodanSlotAction.Command)?.command ?: return@Runnable
        when (cmd) {
            GodanCommand.MODE_SWITCH -> {
                oneHandedLongPressTriggered = true
                popup.dismiss()
                onStepFeedback()
                onLongPressLeftHanded()
            }
            GodanCommand.ENTER -> {
                oneHandedLongPressTriggered = true
                popup.dismiss()
                onStepFeedback()
                onLongPressRightHanded()
            }
            else -> Unit
        }
    }

    private val deleteRepeatRunnable = Runnable {
        val current = activeKey ?: return@Runnable
        if ((current.spec.center.action as? GodanSlotAction.Command)?.command == GodanCommand.BACKSPACE &&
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
            val cmd = (slot.action as? GodanSlotAction.Command)?.command ?: return
            onCommand(cmd)
            onStepFeedback()
            mainHandler.postDelayed(this, 80L)
        }
    }

    init {
        isMotionEventSplittingEnabled = true
        setPadding(dp(4), dp(4), dp(4), dp(4))
        keyViews.forEach { addView(it) }
        applyPalette()
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
        keyboardTypeface = typeface
        keyViews.forEach { it.customTypeface = typeface }
        applyPalette()
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        keyViews.forEach { kv ->
            kv.keySurfaceColor = palette.key
            kv.keyPressedColor = palette.keyPressed
            kv.vowelSurfaceColor = palette.vowelKey
            kv.functionSurfaceColor = palette.specialKey
            kv.functionPressedColor = palette.specialKeyPressed
            kv.enterSurfaceColor = palette.enterKey
            kv.enterPressedColor = palette.enterKeyPressed
            kv.keyShadowColor = palette.keyShadow
            kv.keyInkColor = palette.text
            kv.functionInkColor = palette.text
            kv.enterInkColor = palette.enterText
            kv.accentColor = palette.accent
            kv.invalidate()
        }
        popup.updateStyle(palette.popupSurface, palette.text, palette.accent, keyboardTypeface)
        colDividerPaint.color = palette.candidateDivider
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = innerH / GodanDefaultLayout.ROWS

        for (kv in keyViews) {
            val colW = (innerW * (colWeights[kv.spec.col] / weightSum)).toInt()
            val h = (rowH * kv.spec.rowSpan).toInt()
            kv.measure(
                MeasureSpec.makeMeasureSpec(colW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val innerW = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val innerH = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        val rowH = innerH / GodanDefaultLayout.ROWS

        val colStarts = FloatArray(GodanDefaultLayout.COLS)
        var acc = paddingLeft.toFloat()
        for (c in 0 until GodanDefaultLayout.COLS) {
            colStarts[c] = acc
            acc += innerW * (colWeights[c] / weightSum)
        }

        for (kv in keyViews) {
            val left = colStarts[kv.spec.col].toInt()
            val right = (colStarts[kv.spec.col] + innerW * (colWeights[kv.spec.col] / weightSum)).toInt()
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!inputAllowed()) {
            cancelInput()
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
                val hitNewKey = findKeyAt(newX, newY)
                if (hitNewKey != null) {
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
                if (pointerId == activePointerId) {
                    finishActivePointer()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val pointerId = event.getPointerId(event.actionIndex)
                if (pointerId == activePointerId) {
                    finishActivePointer()
                } else {
                    clearActiveKeyState()
                }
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
        hitKey.activeDirection = GodanDirection.CENTER
        onSlotTouchFeedback(hitKey.spec)
        updatePopupForActiveKey()

        val cmd = (hitKey.spec.center.action as? GodanSlotAction.Command)?.command
        if (cmd == GodanCommand.BACKSPACE) {
            mainHandler.postDelayed(deleteRepeatRunnable, longPressTimeoutMs)
        } else if (isCursorKey(hitKey.spec)) {
            mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
        } else if (cmd == GodanCommand.MODE_SWITCH || cmd == GodanCommand.ENTER) {
            mainHandler.postDelayed(oneHandedLongPressRunnable, (longPressTimeoutMs + 120L).coerceAtLeast(380L))
        }
    }

    private fun handleMove(x: Float, y: Float) {
        val key = activeKey ?: return
        val cmd = (key.spec.center.action as? GodanSlotAction.Command)?.command
        val dx = x - downX
        val dy = y - downY

        if (cmd == GodanCommand.SPACE) {
            if (!inSpaceDrag && abs(dx) >= dp(14f)) {
                inSpaceDrag = true
                lastSpaceDragX = x
                popup.dismiss()
            }
            if (inSpaceDrag) {
                val step = dp(14f)
                while (x - lastSpaceDragX >= step) {
                    onCommand(GodanCommand.CURSOR_RIGHT)
                    onStepFeedback()
                    lastSpaceDragX += step
                }
                while (lastSpaceDragX - x >= step) {
                    onCommand(GodanCommand.CURSOR_LEFT)
                    onStepFeedback()
                    lastSpaceDragX -= step
                }
            }
            return
        }

        if (cmd == GodanCommand.BACKSPACE) {
            if (!inDeleteSlide && dx <= -dp(20f)) {
                mainHandler.removeCallbacks(deleteRepeatRunnable)
                if (deleteRepeatStarted) {
                    onDeleteRepeat(false)
                    deleteRepeatStarted = false
                }
                inDeleteSlide = true
                lastDeleteSlideX = x
                popup.dismiss()
                onCommand(GodanCommand.BACKSPACE)
                onStepFeedback()
            }
            if (inDeleteSlide) {
                val step = dp(18f)
                while (lastDeleteSlideX - x >= step) {
                    onCommand(GodanCommand.BACKSPACE)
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
            key.activeDirection = resolvedDirection
            onStepFeedback()
            if (!cursorRepeatStarted) {
                updatePopupForActiveKey()
                if (isCursorKey(key.spec)) {
                    mainHandler.removeCallbacks(cursorRepeatRunnable)
                    mainHandler.postDelayed(cursorRepeatRunnable, longPressTimeoutMs)
                }
            }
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

    private fun resolveDirection(spec: GodanKeySpec, dx: Float, dy: Float): GodanDirection {
        val scale = (100f / flickSensitivityValue.coerceIn(50, 200)).coerceIn(0.6f, 1.6f)
        val isCursor = isCursorKey(spec)
        val baseDp = if (isCursor) 17f else 26f
        val threshold = dp(baseDp) * scale
        if (hypot(dx, dy) < threshold) {
            return GodanDirection.CENTER
        }

        val modifierActive = !spec.isDynamicGlobeMod || hasComposingText
        fun hasActiveSlot(dir: GodanDirection): Boolean {
            if (dir == GodanDirection.CENTER) return true
            return modifierActive && spec.slotFor(dir) != null
        }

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

        if (hasActiveSlot(primary)) {
            return primary
        }

        val horizThreshold = threshold * 1.15f
        if (dx <= -horizThreshold && hasActiveSlot(GodanDirection.LEFT)) {
            return GodanDirection.LEFT
        }
        if (dx >= horizThreshold && hasActiveSlot(GodanDirection.RIGHT)) {
            return GodanDirection.RIGHT
        }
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
        if (key.spec.isDynamicGlobeMod && !hasComposingText) {
            popup.dismiss()
            return
        }
        val slot = key.spec.slotFor(activeDirection) ?: key.spec.center
        val cmd = (slot.action as? GodanSlotAction.Command)?.command
        val isUtilityTapOnly = activeDirection == GodanDirection.CENTER &&
            cmd != null &&
            !isCursorKey(key.spec)
        if (isUtilityTapOnly) {
            popup.dismiss()
            return
        }
        if (cmd == GodanCommand.CURSOR_LEFT ||
            cmd == GodanCommand.CURSOR_RIGHT ||
            cmd == GodanCommand.CURSOR_UP ||
            cmd == GodanCommand.CURSOR_DOWN
        ) {
            popup.showArrow(key, cmd)
            return
        }
        val text = if (key.spec.isDynamicGlobeMod && activeDirection == GodanDirection.CENTER) {
            "゛゜"
        } else {
            mapLiteralText(slot.popup)
        }
        popup.show(key, text, activeDirection != GodanDirection.CENTER)
    }

    private fun finishActivePointer() {
        val shouldCommit = !inSpaceDrag && !inDeleteSlide && !deleteRepeatStarted && !cursorRepeatStarted && !oneHandedLongPressTriggered
        if (shouldCommit) {
            commitActiveKey()
        } else {
            clearActiveKeyState()
        }
    }

    private fun commitActiveKey() {
        val key = activeKey ?: run {
            clearActiveKeyState()
            return
        }
        val dir = activeDirection
        clearActiveKeyState()

        if (key.spec.isDynamicGlobeMod && !hasComposingText) {
            onCommand(GodanCommand.SHOW_IME_PICKER)
            return
        }

        val slot = key.spec.slotFor(dir) ?: key.spec.center
        when (val action = slot.action) {
            is GodanSlotAction.Code -> onCode(action.code)
            is GodanSlotAction.Literal -> onLiteral(mapLiteralText(action.text))
            is GodanSlotAction.Command -> onCommand(action.command)
            GodanSlotAction.DynamicGlobeOrModifier -> {
                if (hasComposingText) {
                    onCode("*")
                } else {
                    onCommand(GodanCommand.SHOW_IME_PICKER)
                }
            }
        }
    }

    fun cancelInput() {
        clearActiveKeyState()
    }

    private fun mapLiteralText(text: String): String = when (text) {
        "、" -> punctuationCommaText
        "。" -> punctuationPeriodText
        "・" -> symbolSlashText
        else -> text
    }

    private fun clearActiveKeyState() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        mainHandler.removeCallbacks(oneHandedLongPressRunnable)
        oneHandedLongPressTriggered = false
        if (deleteRepeatStarted) {
            deleteRepeatStarted = false
            onDeleteRepeat(false)
        }
        activeKey?.let {
            it.isKeyPressed = false
            it.activeDirection = GodanDirection.CENTER
        }
        activePointerId = null
        activeKey = null
        activeDirection = GodanDirection.CENTER
        inSpaceDrag = false
        inDeleteSlide = false
        deleteRepeatStarted = false
        cursorRepeatStarted = false
        popup.dismiss()
    }

    private fun findKeyAt(x: Float, y: Float): GodanKeyView? {
        for (kv in keyViews) {
            if (x >= kv.left && x < kv.right && y >= kv.top && y < kv.bottom) {
                return kv
            }
        }
        return null
    }

    private fun isCursorKey(spec: GodanKeySpec): Boolean {
        val cmd = (spec.center.action as? GodanSlotAction.Command)?.command
        return cmd == GodanCommand.CURSOR_LEFT || cmd == GodanCommand.CURSOR_RIGHT
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) cancelInput()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) cancelInput()
    }

    override fun onDetachedFromWindow() {
        cancelInput()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
