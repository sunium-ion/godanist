package io.github.suniumion.godanist.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons

enum class NumberPadMode {
    NUMBER,
    PHONE,
    DATETIME;

    companion object {
        fun fromInputType(inputType: Int): NumberPadMode? = when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> NUMBER
            InputType.TYPE_CLASS_PHONE -> PHONE
            InputType.TYPE_CLASS_DATETIME -> DATETIME
            else -> null
        }
    }
}

enum class NumberCommand {
    BACKSPACE,
    SPACE,
    ENTER,
    SWITCH_TO_TEXT,
}

class NumberKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var mode: NumberPadMode = NumberPadMode.NUMBER
        set(value) {
            if (field == value) return
            field = value
            rebuildRows()
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterViews.forEach { it.invalidate() }
        }

    var showKeyBorders: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            applyTheme()
        }

    var onLiteral: (String) -> Unit = {}
    var onCommand: (NumberCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressLeftHanded: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
    private var customTypeface: Typeface? = null

    private sealed interface KeyCell {
        data class Digit(val text: String) : KeyCell
        data class Symbol(val text: String) : KeyCell
        data class Cmd(val command: NumberCommand, val label: String = "") : KeyCell
    }

    private data class BoundKey(
        val view: View,
        val cell: KeyCell,
    )

    private val boundKeys = mutableListOf<BoundKey>()
    private val enterViews = mutableListOf<IconActionView>()
    private val backspaceViews = mutableListOf<IconActionView>()

    private val repeatRunnable = object : Runnable {
        override fun run() {
            if (!isBackspacePressed) return
            onInteraction()
            onStepFeedback()
            onCommand(NumberCommand.BACKSPACE)
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }
    private var isBackspacePressed = false

    init {
        orientation = VERTICAL
        setPadding(dp(4), dp(6), dp(4), dp(6))
        rebuildRows()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        applyTheme()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            cancelBackspaceRepeat()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            cancelBackspaceRepeat()
        }
    }

    override fun onDetachedFromWindow() {
        cancelBackspaceRepeat()
        super.onDetachedFromWindow()
    }

    private fun rowsForMode(padMode: NumberPadMode): List<List<KeyCell>> = when (padMode) {
        NumberPadMode.NUMBER -> listOf(
            listOf(KeyCell.Symbol("-"), KeyCell.Digit("1"), KeyCell.Digit("2"), KeyCell.Digit("3"), KeyCell.Cmd(NumberCommand.BACKSPACE)),
            listOf(KeyCell.Symbol("+"), KeyCell.Digit("4"), KeyCell.Digit("5"), KeyCell.Digit("6"), KeyCell.Cmd(NumberCommand.SPACE, "␣")),
            listOf(KeyCell.Symbol(","), KeyCell.Digit("7"), KeyCell.Digit("8"), KeyCell.Digit("9"), KeyCell.Symbol("/")),
            listOf(KeyCell.Cmd(NumberCommand.SWITCH_TO_TEXT, "あa"), KeyCell.Symbol("."), KeyCell.Digit("0"), KeyCell.Symbol(":"), KeyCell.Cmd(NumberCommand.ENTER)),
        )
        NumberPadMode.PHONE -> listOf(
            listOf(KeyCell.Symbol("("), KeyCell.Digit("1"), KeyCell.Digit("2"), KeyCell.Digit("3"), KeyCell.Cmd(NumberCommand.BACKSPACE)),
            listOf(KeyCell.Symbol(")"), KeyCell.Digit("4"), KeyCell.Digit("5"), KeyCell.Digit("6"), KeyCell.Symbol("-")),
            listOf(KeyCell.Symbol("+"), KeyCell.Digit("7"), KeyCell.Digit("8"), KeyCell.Digit("9"), KeyCell.Cmd(NumberCommand.SPACE, "␣")),
            listOf(KeyCell.Cmd(NumberCommand.SWITCH_TO_TEXT, "あa"), KeyCell.Symbol("*"), KeyCell.Digit("0"), KeyCell.Symbol("#"), KeyCell.Cmd(NumberCommand.ENTER)),
        )
        NumberPadMode.DATETIME -> listOf(
            listOf(KeyCell.Symbol("-"), KeyCell.Digit("1"), KeyCell.Digit("2"), KeyCell.Digit("3"), KeyCell.Cmd(NumberCommand.BACKSPACE)),
            listOf(KeyCell.Symbol("/"), KeyCell.Digit("4"), KeyCell.Digit("5"), KeyCell.Digit("6"), KeyCell.Cmd(NumberCommand.SPACE, "␣")),
            listOf(KeyCell.Symbol(":"), KeyCell.Digit("7"), KeyCell.Digit("8"), KeyCell.Digit("9"), KeyCell.Symbol(".")),
            listOf(KeyCell.Cmd(NumberCommand.SWITCH_TO_TEXT, "あa"), KeyCell.Symbol(","), KeyCell.Digit("0"), KeyCell.Symbol("+"), KeyCell.Cmd(NumberCommand.ENTER)),
        )
    }

    private fun rebuildRows() {
        cancelBackspaceRepeat()
        removeAllViews()
        boundKeys.clear()
        enterViews.clear()
        backspaceViews.clear()

        val rows = rowsForMode(mode)
        for (row in rows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.forEachIndexed { colIndex, cell ->
                val weight = COLUMN_WEIGHTS[colIndex]
                val view = createKeyView(cell)
                boundKeys += BoundKey(view, cell)
                rowLayout.addView(
                    view,
                    LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
                        setMargins(dp(3), dp(3), dp(3), dp(3))
                    },
                )
            }
            addView(rowLayout, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        applyTheme()
    }

    private fun createKeyView(cell: KeyCell): View = when (cell) {
        is KeyCell.Digit -> TextView(context).apply {
            text = cell.text
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onLiteral(cell.text)
            }
        }
        is KeyCell.Symbol -> TextView(context).apply {
            text = cell.text
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onLiteral(cell.text)
            }
        }
        is KeyCell.Cmd -> when (cell.command) {
            NumberCommand.BACKSPACE -> IconActionView(context, isEnter = false).apply {
                contentDescription = "Backspace"
                backspaceViews += this
                setupBackspaceTouchListener(this)
            }
            NumberCommand.ENTER -> IconActionView(context, isEnter = true).apply {
                contentDescription = "Enter"
                enterViews += this
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(NumberCommand.ENTER)
                }
                setOnLongClickListener {
                    onInteraction()
                    onStepFeedback()
                    onLongPressRightHanded()
                    true
                }
            }
            NumberCommand.SPACE -> TextView(context).apply {
                text = cell.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(NumberCommand.SPACE)
                }
            }
            NumberCommand.SWITCH_TO_TEXT -> TextView(context).apply {
                text = cell.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(NumberCommand.SWITCH_TO_TEXT)
                }
                setOnLongClickListener {
                    onStepFeedback()
                    onLongPressLeftHanded()
                    true
                }
            }
        }
    }

    private fun applyTheme() {
        setBackgroundColor(palette.background)
        val baseTf = customTypeface ?: Typeface.SANS_SERIF
        for (bound in boundKeys) {
            when (val cell = bound.cell) {
                is KeyCell.Digit -> {
                    val tv = bound.view as TextView
                    tv.setTextColor(palette.text)
                    tv.typeface = baseTf
                    tv.background = keyBackground(
                        normalColor = if (showKeyBorders) palette.key else 0x00000000,
                        pressedColor = palette.keyPressed,
                    )
                }
                is KeyCell.Symbol -> {
                    val tv = bound.view as TextView
                    tv.setTextColor(palette.text)
                    tv.typeface = baseTf
                    tv.background = keyBackground(
                        normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
                        pressedColor = palette.specialKeyPressed,
                    )
                }
                is KeyCell.Cmd -> when (cell.command) {
                    NumberCommand.ENTER -> {
                        bound.view.background = null
                        bound.view.invalidate()
                    }
                    NumberCommand.BACKSPACE -> {
                        bound.view.background = keyBackground(
                            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
                            pressedColor = palette.specialKeyPressed,
                        )
                        bound.view.invalidate()
                    }
                    NumberCommand.SPACE, NumberCommand.SWITCH_TO_TEXT -> {
                        val tv = bound.view as TextView
                        tv.setTextColor(palette.text)
                        tv.typeface = baseTf
                        tv.background = keyBackground(
                            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
                            pressedColor = palette.specialKeyPressed,
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBackspaceTouchListener(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    isBackspacePressed = true
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(NumberCommand.BACKSPACE)
                    removeCallbacks(repeatRunnable)
                    postDelayed(repeatRunnable, REPEAT_INITIAL_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    cancelBackspaceRepeat()
                    true
                }
                else -> false
            }
        }
    }

    fun cancelBackspaceRepeat() {
        isBackspacePressed = false
        removeCallbacks(repeatRunnable)
    }

    private fun keyBackground(normalColor: Int, pressedColor: Int): StateListDrawable {
        val radius = dp(8f)
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(normalColor)
        }
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(pressedColor)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private inner class IconActionView(
        context: Context,
        private val isEnter: Boolean,
    ) : View(context) {
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pillRect = android.graphics.RectF()

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            if (isEnter) {
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            if (isEnter) {
                KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, pillRect)
                val radius = minOf(pillRect.width(), pillRect.height()) * 0.5f
                if (showKeyBorders) {
                    pillPaint.color = palette.keyShadow
                    val shadowOffset = resources.displayMetrics.density
                    pillRect.offset(0f, shadowOffset)
                    canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
                    pillRect.offset(0f, -shadowOffset)
                }
                pillPaint.color = if (isPressed) palette.enterKeyPressed else palette.enterKey
                canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
            }
            val r = if (isEnter) {
                KeyboardKeyIcons.enterPillIconRadius(pillRect)
            } else {
                minOf(width, height) * 0.24f
            }
            val ink = if (isEnter) palette.enterText else palette.text
            val stroke = if (isEnter) resources.displayMetrics.density * 2.0f else (resources.displayMetrics.density * 1.9f).coerceAtLeast(2f)
            if (isEnter) {
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, enterAction, ink, stroke, iconPaint, iconPath)
            } else {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, r, ink, stroke, iconPaint, iconPath)
            }
        }
    }

    companion object {
        private val COLUMN_WEIGHTS = floatArrayOf(0.88f, 1.25f, 1.25f, 1.25f, 1.05f)
        private const val REPEAT_INITIAL_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 55L
    }
}
