package io.github.suniumion.godanist.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.godan.GodanCommand
import io.github.suniumion.godanist.godan.GodanDirection
import io.github.suniumion.godanist.godan.GodanFlickPopup
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

enum class FlickKeyboardMode {
    JAPANESE,
    ENGLISH,
}

enum class FlickCommand {
    UNDO,
    BACKSPACE,
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
    SYMBOL_LAYER,
    MODE_SWITCH,
    SPACE,
    ENTER,
    KANA_MOD_CYCLE,
    KANA_MOD_DAKUTEN,
    KANA_MOD_HANDAKUTEN,
    KANA_MOD_SMALL,
    CASE_TOGGLE,
}

/**
 * Gboard-compliant 12-key flick keyboard supporting both Japanese kana flick and English 12-key flick.
 */
class FlickKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {

    enum class ShiftState { OFF, ONCE, CAPS }

    private sealed interface SlotAction {
        data class Literal(val text: String) : SlotAction
        data class Cmd(val command: FlickCommand) : SlotAction
    }

    private data class FlickSlot(
        val label: String,
        val action: SlotAction,
    )

    private data class FlickKeySpec(
        val col: Int,
        val row: Int,
        val rowSpan: Int = 1,
        val isSpecial: Boolean = false,
        val isEnter: Boolean = false,
        val isSpace: Boolean = false,
        val isLetterGroup: Boolean = false,
        val subHint: String = "",
        val center: FlickSlot,
        val left: FlickSlot? = null,
        val up: FlickSlot? = null,
        val right: FlickSlot? = null,
        val down: FlickSlot? = null,
    ) {
        fun slotFor(dir: GodanDirection): FlickSlot? = when (dir) {
            GodanDirection.CENTER -> center
            GodanDirection.LEFT -> left
            GodanDirection.UP -> up
            GodanDirection.RIGHT -> right
            GodanDirection.DOWN -> down
        }
    }

    var mode: FlickKeyboardMode = FlickKeyboardMode.JAPANESE
        set(value) {
            if (field != value) {
                field = value
                shiftState = ShiftState.OFF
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
    var showFlickGuide: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.invalidate() }
            }
        }

    var showKeyBorders: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.invalidate() }
                invalidate()
            }
        }

    var useHalfWidthSpace: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.invalidate() }
            }
        }

    var hasComposingText: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.invalidate() }
            }
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            if (field != value) {
                field = value
                keyViews.forEach { it.invalidate() }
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

    private var shiftState: ShiftState = ShiftState.OFF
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

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )
    private var keyboardTypeface: Typeface? = null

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
        if ((current.spec.center.action as? SlotAction.Cmd)?.command == FlickCommand.BACKSPACE &&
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
            val cmd = (slot.action as? SlotAction.Cmd)?.command ?: return
            onCommand(cmd)
            onStepFeedback()
            mainHandler.postDelayed(this, 80L)
        }
    }

    private val oneHandedLongPressRunnable = Runnable {
        val current = activeKey ?: return@Runnable
        if (!inputAllowed() || activeDirection != GodanDirection.CENTER) return@Runnable
        val cmd = (current.spec.center.action as? SlotAction.Cmd)?.command ?: return@Runnable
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

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        keyboardTypeface = typeface
        popup.updateStyle(
            surfaceColor = palette.popupSurface,
            textColor = palette.text,
            accentColor = palette.accent,
            typeface = typeface,
        )
        keyViews.forEach {
            it.customTypeface = typeface
            it.invalidate()
        }
    }

    fun resetShiftIfOnce() {
        if (shiftState == ShiftState.ONCE) {
            shiftState = ShiftState.OFF
            keyViews.forEach { it.invalidate() }
        }
    }

    fun setShiftOnceIfOff() {
        if (mode == FlickKeyboardMode.ENGLISH && shiftState == ShiftState.OFF) {
            shiftState = ShiftState.ONCE
            keyViews.forEach { it.invalidate() }
        }
    }

    fun cycleShiftFromCaseToggle() {
        val now = System.currentTimeMillis()
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> if (now - lastShiftTapTime < 350L) ShiftState.CAPS else ShiftState.OFF
            ShiftState.CAPS -> ShiftState.OFF
        }
        lastShiftTapTime = now
        keyViews.forEach { it.invalidate() }
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        colDividerPaint.color = palette.candidateDivider
        popup.updateStyle(
            surfaceColor = palette.popupSurface,
            textColor = palette.text,
            accentColor = palette.accent,
            typeface = keyboardTypeface,
        )
        keyViews.forEach { it.invalidate() }
        invalidate()
    }

    private fun rebuildKeys() {
        clearActiveKeyState()
        removeAllViews()
        keyViews.clear()
        keys = if (mode == FlickKeyboardMode.JAPANESE) buildJapaneseKeys() else buildEnglishKeys()
        for (spec in keys) {
            val kv = FlickKeyView(spec).apply {
                customTypeface = keyboardTypeface
            }
            keyViews += kv
            addView(kv)
        }
        requestLayout()
    }

    private fun buildJapaneseKeys(): List<FlickKeySpec> = listOf(
        // Left column
        FlickKeySpec(
            col = 0, row = 0, isSpecial = true,
            center = FlickSlot("↶", SlotAction.Cmd(FlickCommand.UNDO)),
        ),
        FlickKeySpec(
            col = 0, row = 1, isSpecial = true,
            center = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            left = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", SlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", SlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 2, isSpecial = true,
            center = FlickSlot("!?#", SlotAction.Cmd(FlickCommand.SYMBOL_LAYER)),
        ),
        FlickKeySpec(
            col = 0, row = 3, isSpecial = true,
            center = FlickSlot("あa", SlotAction.Cmd(FlickCommand.MODE_SWITCH)),
        ),
        // Kana 3x4 grid
        kanaKey(1, 0, "あ", "い", "う", "え", "お"),
        kanaKey(2, 0, "か", "き", "く", "け", "こ"),
        kanaKey(3, 0, "さ", "し", "す", "せ", "そ"),
        kanaKey(1, 1, "た", "ち", "つ", "て", "と"),
        kanaKey(2, 1, "な", "に", "ぬ", "ね", "の"),
        kanaKey(3, 1, "は", "ひ", "ふ", "へ", "ほ"),
        kanaKey(1, 2, "ま", "み", "む", "め", "も"),
        kanaKey(2, 2, "や", "「", "ゆ", "」", "よ"),
        kanaKey(3, 2, "ら", "り", "る", "れ", "ろ"),
        FlickKeySpec(
            col = 1, row = 3, isSpecial = true,
            center = FlickSlot("゛゜小", SlotAction.Cmd(FlickCommand.KANA_MOD_CYCLE)),
            left = FlickSlot("゛", SlotAction.Cmd(FlickCommand.KANA_MOD_DAKUTEN)),
            up = FlickSlot("゜", SlotAction.Cmd(FlickCommand.KANA_MOD_HANDAKUTEN)),
            right = FlickSlot("小", SlotAction.Cmd(FlickCommand.KANA_MOD_SMALL)),
        ),
        kanaKey(2, 3, "わ", "を", "ん", "ー", "〜"),
        FlickKeySpec(
            col = 3, row = 3,
            center = FlickSlot("、", SlotAction.Literal("、")),
            left = FlickSlot("。", SlotAction.Literal("。")),
            up = FlickSlot("?", SlotAction.Literal("?")),
            right = FlickSlot("!", SlotAction.Literal("!")),
            down = FlickSlot("…", SlotAction.Literal("…")),
            subHint = "。?!",
        ),
        // Right column
        FlickKeySpec(
            col = 4, row = 0, isSpecial = true,
            center = FlickSlot("⌫", SlotAction.Cmd(FlickCommand.BACKSPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 1, isSpecial = true,
            center = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            left = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", SlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", SlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 4, row = 2, isSpecial = true, isSpace = true,
            center = FlickSlot("空白", SlotAction.Cmd(FlickCommand.SPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 3, isSpecial = true, isEnter = true,
            center = FlickSlot("Enter", SlotAction.Cmd(FlickCommand.ENTER)),
        ),
    )

    private fun buildEnglishKeys(): List<FlickKeySpec> = listOf(
        // Left column
        FlickKeySpec(
            col = 0, row = 0, isSpecial = true,
            center = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            left = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", SlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", SlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 1, isSpecial = true,
            center = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            left = FlickSlot("◀", SlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", SlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", SlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", SlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 2, isSpecial = true,
            center = FlickSlot("!?#", SlotAction.Cmd(FlickCommand.SYMBOL_LAYER)),
        ),
        FlickKeySpec(
            col = 0, row = 3, isSpecial = true,
            center = FlickSlot("あa", SlotAction.Cmd(FlickCommand.MODE_SWITCH)),
        ),
        // English 3x4 grid
        FlickKeySpec(
            col = 1, row = 0,
            center = FlickSlot("@", SlotAction.Literal("@")),
            left = FlickSlot("#", SlotAction.Literal("#")),
            up = FlickSlot("/", SlotAction.Literal("/")),
            right = FlickSlot("&", SlotAction.Literal("&")),
            down = FlickSlot("_", SlotAction.Literal("_")),
            subHint = "#/",
        ),
        englishGroupKey(2, 0, "a", "b", "c", null),
        englishGroupKey(3, 0, "d", "e", "f", null),
        englishGroupKey(1, 1, "g", "h", "i", null),
        englishGroupKey(2, 1, "j", "k", "l", null),
        englishGroupKey(3, 1, "m", "n", "o", null),
        englishGroupKey(1, 2, "p", "q", "r", "s"),
        englishGroupKey(2, 2, "t", "u", "v", null),
        englishGroupKey(3, 2, "w", "x", "y", "z"),
        FlickKeySpec(
            col = 1, row = 3, isSpecial = true,
            center = FlickSlot("a/A", SlotAction.Cmd(FlickCommand.CASE_TOGGLE)),
        ),
        FlickKeySpec(
            col = 2, row = 3,
            center = FlickSlot("'", SlotAction.Literal("'")),
            left = FlickSlot("-", SlotAction.Literal("-")),
            up = FlickSlot(".", SlotAction.Literal(".")),
            right = FlickSlot(",", SlotAction.Literal(",")),
            down = FlickSlot("/", SlotAction.Literal("/")),
            subHint = "-.,",
        ),
        FlickKeySpec(
            col = 3, row = 3,
            center = FlickSlot("?", SlotAction.Literal("?")),
            left = FlickSlot("!", SlotAction.Literal("!")),
            up = FlickSlot(":", SlotAction.Literal(":")),
            right = FlickSlot(";", SlotAction.Literal(";")),
            down = FlickSlot("\"", SlotAction.Literal("\"")),
            subHint = "!:",
        ),
        // Right column
        FlickKeySpec(
            col = 4, row = 0, isSpecial = true,
            center = FlickSlot("⌫", SlotAction.Cmd(FlickCommand.BACKSPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 1, isSpecial = true, isSpace = true,
            center = FlickSlot("Space", SlotAction.Cmd(FlickCommand.SPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 2, rowSpan = 2, isSpecial = true, isEnter = true,
            center = FlickSlot("Enter", SlotAction.Cmd(FlickCommand.ENTER)),
        ),
    )

    private fun kanaKey(
        col: Int,
        row: Int,
        c: String,
        l: String,
        u: String,
        r: String,
        d: String,
    ): FlickKeySpec = FlickKeySpec(
        col = col,
        row = row,
        center = FlickSlot(c, SlotAction.Literal(c)),
        left = FlickSlot(l, SlotAction.Literal(l)),
        up = FlickSlot(u, SlotAction.Literal(u)),
        right = FlickSlot(r, SlotAction.Literal(r)),
        down = FlickSlot(d, SlotAction.Literal(d)),
    )

    private fun englishGroupKey(
        col: Int,
        row: Int,
        c: String,
        l: String,
        u: String,
        r: String?,
    ): FlickKeySpec = FlickKeySpec(
        col = col,
        row = row,
        isLetterGroup = true,
        subHint = if (r != null) "$c$l$u$r" else "$c$l$u",
        center = FlickSlot(c, SlotAction.Literal(c)),
        left = FlickSlot(l, SlotAction.Literal(l)),
        up = FlickSlot(u, SlotAction.Literal(u)),
        right = r?.let { FlickSlot(it, SlotAction.Literal(it)) },
    )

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

        val cmd = (hitKey.spec.center.action as? SlotAction.Cmd)?.command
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
        val cmd = (key.spec.center.action as? SlotAction.Cmd)?.command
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
            }
            onStepFeedback()
        }
    }

    private fun resolveDirection(spec: FlickKeySpec, dx: Float, dy: Float): GodanDirection {
        val scale = (100f / flickSensitivityValue.coerceIn(50, 200)).coerceIn(0.6f, 1.6f)
        val threshold = dp(24f) * scale
        if (hypot(dx, dy) < threshold) return GodanDirection.CENTER

        val primary = if (abs(dx) >= abs(dy)) {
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
        val cmd = (slot.action as? SlotAction.Cmd)?.command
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
        val label = if (key.spec.isLetterGroup && shiftState != ShiftState.OFF) {
            slot.label.uppercase()
        } else {
            slot.label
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
            is SlotAction.Literal -> {
                val out = if (key.spec.isLetterGroup && shiftState != ShiftState.OFF) {
                    action.text.uppercase()
                } else {
                    action.text
                }
                onLiteral(out)
                if (key.spec.isLetterGroup && shiftState == ShiftState.ONCE) {
                    shiftState = ShiftState.OFF
                    keyViews.forEach { it.invalidate() }
                }
            }
            is SlotAction.Cmd -> onCommand(action.command)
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
        val cmd = (spec.center.action as? SlotAction.Cmd)?.command
        return cmd == FlickCommand.CURSOR_LEFT || cmd == FlickCommand.CURSOR_RIGHT
    }

    private fun findKeyAt(x: Float, y: Float): FlickKeyView? =
        keyViews.firstOrNull { kv ->
            x >= kv.left && x < kv.right && y >= kv.top && y < kv.bottom
        }

    private inner class FlickKeyView(val spec: FlickKeySpec) : View(context) {
        var isKeyPressed: Boolean = false
        var customTypeface: Typeface? = null

        private val rect = RectF()
        private val shadowRect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            if (spec.isEnter) {
                KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, rect)
            } else {
                val padX = dp(3f)
                val padY = dp(3.5f)
                rect.set(padX, padY, w - padX, h - padY)
            }
            val radius = if (spec.isEnter) min(rect.width(), rect.height()) * 0.5f else dp(8f)

            val baseFill = when {
                spec.isEnter -> palette.enterKey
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
                baseFill
            }

            if (showKeyBorders) {
                shadowRect.set(rect.left, rect.top + dp(1f), rect.right, rect.bottom + dp(1f))
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            } else if (spec.isEnter || isKeyPressed) {
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            }

            val ink = when {
                spec.isEnter -> palette.enterText
                else -> palette.text
            }

            val cx = rect.centerX()
            val cy = rect.centerY()
            val minDim = min(rect.width(), rect.height())
            val cmd = (spec.center.action as? SlotAction.Cmd)?.command

            when (cmd) {
                FlickCommand.ENTER -> {
                    val r = KeyboardKeyIcons.enterPillIconRadius(rect)
                    KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, enterAction, ink, dp(2.0f), iconPaint, iconPath)
                    return
                }
                FlickCommand.BACKSPACE -> {
                    KeyboardKeyIcons.drawBackspace(canvas, cx, cy, min(dp(11.5f), minDim * 0.23f), ink, dp(1.85f), iconPaint, iconPath)
                    return
                }
                FlickCommand.UNDO -> {
                    KeyboardKeyIcons.drawUndo(canvas, cx, cy, min(dp(11.0f), minDim * 0.23f), ink, dp(2.0f), iconPaint, iconPath)
                    return
                }
                FlickCommand.CURSOR_LEFT, FlickCommand.CURSOR_RIGHT -> {
                    KeyboardKeyIcons.drawTriangleHorizontal(
                        canvas, cx, cy, KeyboardKeyIcons.cursorTriangleRadius(rect, resources.displayMetrics.density),
                        pointRight = (cmd == FlickCommand.CURSOR_RIGHT),
                        ink = ink,
                        paint = iconPaint,
                        path = iconPath,
                    )
                    return
                }
                FlickCommand.SPACE -> {
                    if (mode == FlickKeyboardMode.JAPANESE && hasComposingText) {
                        centerPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
                        centerPaint.textSize = sp(15f)
                        centerPaint.color = ink
                        val fm = centerPaint.fontMetrics
                        canvas.drawText("変換", cx, cy - (fm.ascent + fm.descent) * 0.5f, centerPaint)
                    } else {
                        KeyboardKeyIcons.drawSpaceBar(
                            canvas, cx, cy, KeyboardKeyIcons.spaceBarRadius(rect, resources.displayMetrics.density),
                            ink, dp(2.0f), iconPaint, iconPath,
                            isHalfWidth = (mode == FlickKeyboardMode.ENGLISH) || useHalfWidthSpace,
                        )
                    }
                    return
                }
                FlickCommand.MODE_SWITCH -> {
                    centerPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
                    val isJp = mode == FlickKeyboardMode.JAPANESE
                    val large = sp(20f)
                    val small = sp(13f)
                    centerPaint.textSize = if (isJp) large else small
                    val wJp = centerPaint.measureText("あ")
                    centerPaint.textSize = if (isJp) small else large
                    val wEn = centerPaint.measureText("a")
                    val startX = cx - (wJp + wEn) * 0.5f
                    centerPaint.textAlign = Paint.Align.LEFT

                    centerPaint.textSize = if (isJp) large else small
                    val fmJp = centerPaint.fontMetrics
                    centerPaint.color = if (isJp) ink else ColorUtils.setAlphaComponent(ink, 110)
                    canvas.drawText("あ", startX, cy - (fmJp.ascent + fmJp.descent) * 0.5f, centerPaint)

                    centerPaint.textSize = if (isJp) small else large
                    val fmEn = centerPaint.fontMetrics
                    centerPaint.color = if (isJp) ColorUtils.setAlphaComponent(ink, 110) else ink
                    canvas.drawText("a", startX + wJp, cy - (fmEn.ascent + fmEn.descent) * 0.5f, centerPaint)

                    centerPaint.textAlign = Paint.Align.CENTER
                    return
                }
                else -> Unit
            }

            // Standard text / letter group keys
            centerPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
            val mainText = if (spec.isLetterGroup && shiftState != ShiftState.OFF) {
                spec.center.label.uppercase()
            } else {
                spec.center.label
            }
            val subText = if (spec.isLetterGroup && shiftState != ShiftState.OFF) {
                spec.subHint.uppercase()
            } else {
                spec.subHint
            }

            if (spec.isLetterGroup) {
                centerPaint.textSize = sp(20f)
                centerPaint.color = ink
                val fm = centerPaint.fontMetrics
                val mainY = if (showFlickGuide && subText.isNotEmpty()) {
                    cy - dp(3f) - (fm.ascent + fm.descent) * 0.5f
                } else {
                    cy - (fm.ascent + fm.descent) * 0.5f
                }
                canvas.drawText(mainText, cx, mainY, centerPaint)

                if (showFlickGuide && subText.isNotEmpty()) {
                    subPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
                    subPaint.textSize = sp(10f)
                    subPaint.color = ColorUtils.setAlphaComponent(palette.subText, 175)
                    val sfm = subPaint.fontMetrics
                    canvas.drawText(subText, cx, rect.bottom - dp(5f) - sfm.descent, subPaint)
                }
            } else {
                val hasDirectionalHints = showFlickGuide && !spec.isSpecial && listOfNotNull(
                    spec.left, spec.up, spec.right, spec.down,
                ).any { it.label.isNotEmpty() }

                centerPaint.textSize = when {
                    cmd == FlickCommand.SYMBOL_LAYER -> sp(15.5f)
                    mainText.length >= 3 -> sp(14f)
                    mainText.length == 2 -> sp(15.5f)
                    hasDirectionalHints -> sp(18.5f)
                    else -> sp(21f)
                }
                centerPaint.color = if (isKeyPressed && activeDirection == GodanDirection.CENTER && !spec.isSpecial) {
                    palette.accent
                } else {
                    ink
                }
                if (mainText == "、" || mainText == "。") {
                    KeyboardKeyIcons.drawJapanesePunctuationFrame(
                        canvas = canvas,
                        cx = cx,
                        cy = cy,
                        boxHalf = centerPaint.textSize * 0.43f,
                        ink = ColorUtils.setAlphaComponent(centerPaint.color, 175),
                        strokeWidth = dp(1.1f),
                        paint = iconPaint,
                        path = iconPath,
                    )
                }
                val fm = centerPaint.fontMetrics
                canvas.drawText(mainText, cx, cy - (fm.ascent + fm.descent) * 0.5f, centerPaint)

                if (hasDirectionalHints) {
                    drawDirectionalHints(canvas)
                }
            }
        }

        private fun drawDirectionalHints(canvas: Canvas) {
            val hintSize = (min(rect.width(), rect.height()) * 0.19f).coerceIn(sp(9f), sp(11.5f))
            subPaint.typeface = customTypeface ?: Typeface.SANS_SERIF
            subPaint.textSize = hintSize
            val sfm = subPaint.fontMetrics
            val verticalCenterOffset = -(sfm.ascent + sfm.descent) * 0.5f
            val dimInk = ColorUtils.setAlphaComponent(palette.subText, 185)

            fun drawHint(slot: FlickSlot?, dir: GodanDirection, x: Float, baselineY: Float) {
                if (slot == null || slot.label.isEmpty()) return
                val selected = isKeyPressed && activeDirection == dir
                subPaint.color = if (selected) palette.accent else dimInk
                subPaint.typeface = if (selected) {
                    Typeface.create(customTypeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
                } else {
                    customTypeface ?: Typeface.SANS_SERIF
                }
                if (slot.label == "、" || slot.label == "。") {
                    val pillCy = baselineY - verticalCenterOffset
                    KeyboardKeyIcons.drawJapanesePunctuationFrame(
                        canvas = canvas,
                        cx = x,
                        cy = pillCy,
                        boxHalf = hintSize * 0.43f,
                        ink = if (selected) palette.accent else dimInk,
                        strokeWidth = dp(0.85f),
                        paint = iconPaint,
                        path = iconPath,
                    )
                }
                canvas.drawText(slot.label, x, baselineY, subPaint)
            }

            val cx = rect.centerX()
            val hintOffsetX = min(rect.width() * 0.25f, dp(19f))
            val midY = rect.centerY() + verticalCenterOffset
            val upY = rect.top + dp(1.5f) - sfm.ascent
            val downY = rect.bottom - dp(1.5f) - sfm.descent

            drawHint(spec.left, GodanDirection.LEFT, cx - hintOffsetX, midY)
            drawHint(spec.right, GodanDirection.RIGHT, cx + hintOffsetX, midY)
            drawHint(spec.up, GodanDirection.UP, cx, upY)
            drawHint(spec.down, GodanDirection.DOWN, cx, downY)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
