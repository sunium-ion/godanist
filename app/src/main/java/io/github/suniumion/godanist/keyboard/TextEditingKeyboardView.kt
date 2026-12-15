package io.github.suniumion.godanist.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons
import kotlin.math.min

enum class TextEditingCommand {
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
    LINE_START,
    LINE_END,
    TOGGLE_SELECT,
    SELECT_ALL,
    CUT,
    COPY,
    PASTE,
    UNDO,
}

class TextEditingKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterButton.invalidate()
        }

    var showKeyBorders: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            applyTheme()
        }

    var selectionActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            selectionBadge.isVisible = value
            selectToggleKeyView?.invalidate()
        }

    var onCommand: (TextEditingCommand) -> Unit = {}
    var onBack: () -> Unit = {}
    var onBackspace: () -> Unit = {}
    var onEnter: () -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
    private var customTypeface: Typeface? = null

    private val headerBar: LinearLayout
    private val titleView: TextView
    private val selectionBadge: TextView
    private val headerDivider: View
    private val gridContainer: LinearLayout
    private val bottomDivider: View
    private val bottomBar: LinearLayout
    private val backButton: TextView
    private val backspaceButton: IconActionView
    private val enterButton: IconActionView

    private val gridKeyViews = mutableListOf<EditGridKeyView>()
    private var selectToggleKeyView: EditGridKeyView? = null

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatingCommand: TextEditingCommand? = null
    private var isBackspacePressed = false

    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            val cmd = repeatingCommand ?: return
            onInteraction()
            onStepFeedback()
            onCommand(cmd)
            repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            if (!isBackspacePressed) return
            onInteraction()
            onStepFeedback()
            onBackspace()
            repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    init {
        orientation = VERTICAL
        setPadding(0, dp(2), 0, dp(4))

        headerBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(10), dp(2))
        }
        titleView = TextView(context).apply {
            text = context.getString(R.string.toolbar_text_editing)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER_VERTICAL
        }
        headerBar.addView(titleView, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        selectionBadge = TextView(context).apply {
            text = "選択中"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(2), dp(10), dp(2))
            isVisible = false
        }
        headerBar.addView(selectionBadge, LayoutParams(LayoutParams.WRAP_CONTENT, dp(24)))
        addView(headerBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT_DP)))

        headerDivider = View(context)
        addView(headerDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        gridContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val rowsSpec = listOf(
            listOf(
                CellSpec(TextEditingCommand.LINE_START, "先頭", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                CellSpec(TextEditingCommand.CURSOR_UP, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                CellSpec(TextEditingCommand.LINE_END, "末尾", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                CellSpec(TextEditingCommand.CUT, "切り取り", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
            listOf(
                CellSpec(TextEditingCommand.CURSOR_LEFT, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                CellSpec(TextEditingCommand.TOGGLE_SELECT, "選択", isAccentCapable = true, isRepeatable = false, isSpecial = false),
                CellSpec(TextEditingCommand.CURSOR_RIGHT, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                CellSpec(TextEditingCommand.COPY, "コピー", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
            listOf(
                CellSpec(TextEditingCommand.SELECT_ALL, "全選択", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                CellSpec(TextEditingCommand.CURSOR_DOWN, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                CellSpec(TextEditingCommand.UNDO, "元に戻す", isAccentCapable = false, isRepeatable = false, isSpecial = true),
                CellSpec(TextEditingCommand.PASTE, "貼り付け", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
        )
        for (rowCells in rowsSpec) {
            val rowView = LinearLayout(context).apply {
                orientation = HORIZONTAL
            }
            for (spec in rowCells) {
                val cellView = EditGridKeyView(context, spec)
                if (spec.command == TextEditingCommand.TOGGLE_SELECT) {
                    selectToggleKeyView = cellView
                }
                gridKeyViews += cellView
                rowView.addView(
                    cellView,
                    LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(3), dp(3), dp(3), dp(3))
                    },
                )
            }
            gridContainer.addView(rowView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        addView(gridContainer, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        bottomDivider = View(context)
        addView(bottomDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), 0)
        }
        backButton = TextView(context).apply {
            text = "戻る"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onBack()
            }
        }
        bottomBar.addView(
            backButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )
        bottomBar.addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 2.2f))

        backspaceButton = IconActionView(context, isEnter = false).apply {
            contentDescription = "Backspace"
            setupBackspaceTouchListener(this)
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        enterButton = IconActionView(context, isEnter = true).apply {
            contentDescription = "Enter"
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onEnter()
            }
            setOnLongClickListener {
                onInteraction()
                onStepFeedback()
                onLongPressRightHanded()
                true
            }
        }
        bottomBar.addView(
            enterButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.3f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )
        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(BOTTOM_BAR_HEIGHT_DP)))

        applyTheme()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        val base = typeface ?: Typeface.DEFAULT
        titleView.typeface = Typeface.create(base, Typeface.BOLD)
        selectionBadge.typeface = Typeface.create(base, Typeface.BOLD)
        backButton.typeface = base
        gridKeyViews.forEach { it.invalidate() }
    }

    fun cancelRepeats() {
        repeatingCommand = null
        repeatHandler.removeCallbacks(cursorRepeatRunnable)
        isBackspacePressed = false
        repeatHandler.removeCallbacks(backspaceRepeatRunnable)
        gridKeyViews.forEach {
            if (it.isKeyPressed) {
                it.isKeyPressed = false
                it.invalidate()
            }
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) cancelRepeats()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) cancelRepeats()
    }

    override fun onDetachedFromWindow() {
        cancelRepeats()
        super.onDetachedFromWindow()
    }

    private fun applyTheme() {
        setBackgroundColor(palette.background)
        titleView.setTextColor(palette.text)
        selectionBadge.setTextColor(palette.enterText)
        selectionBadge.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(palette.accent)
        }
        headerDivider.setBackgroundColor(palette.candidateDivider)
        bottomDivider.setBackgroundColor(palette.candidateDivider)

        backButton.setTextColor(palette.text)
        backButton.background = actionBg(palette.specialKey, palette.specialKeyPressed, dp(8).toFloat())
        backspaceButton.invalidate()
        enterButton.invalidate()
        gridKeyViews.forEach { it.invalidate() }
    }

    private fun actionBg(normal: Int, pressed: Int, cornerRadius: Float): StateListDrawable {
        val pressedDrawable = GradientDrawable().apply {
            this.cornerRadius = cornerRadius
            setColor(pressed)
        }
        val normalDrawable = GradientDrawable().apply {
            this.cornerRadius = cornerRadius
            setColor(if (showKeyBorders) normal else 0x00000000)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
            addState(intArrayOf(), normalDrawable)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBackspaceTouchListener(view: View) {
        view.isClickable = true
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.invalidate()
                    onInteraction()
                    onKeyTouchFeedback()
                    onBackspace()
                    isBackspacePressed = true
                    repeatHandler.removeCallbacks(backspaceRepeatRunnable)
                    repeatHandler.postDelayed(backspaceRepeatRunnable, REPEAT_INITIAL_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    v.invalidate()
                    isBackspacePressed = false
                    repeatHandler.removeCallbacks(backspaceRepeatRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private data class CellSpec(
        val command: TextEditingCommand,
        val label: String,
        val isAccentCapable: Boolean,
        val isRepeatable: Boolean,
        val isSpecial: Boolean,
    )

    @SuppressLint("ClickableViewAccessibility")
    private inner class EditGridKeyView(
        context: Context,
        val spec: CellSpec,
    ) : View(context) {

        var isKeyPressed: Boolean = false
        private val rect = RectF()
        private val shadowRect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()

        init {
            isClickable = true
            isFocusable = true
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        isKeyPressed = true
                        invalidate()
                        onInteraction()
                        onKeyTouchFeedback()
                        onCommand(spec.command)
                        if (spec.isRepeatable) {
                            repeatingCommand = spec.command
                            repeatHandler.removeCallbacks(cursorRepeatRunnable)
                            repeatHandler.postDelayed(cursorRepeatRunnable, REPEAT_INITIAL_DELAY_MS)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isKeyPressed = false
                        invalidate()
                        if (repeatingCommand == spec.command) {
                            repeatingCommand = null
                            repeatHandler.removeCallbacks(cursorRepeatRunnable)
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            rect.set(0f, 0f, w, h)
            val radius = dp(8).toFloat()
            val isAccentActive = spec.isAccentCapable && selectionActive

            val baseFill = when {
                isAccentActive -> palette.accent
                spec.isSpecial -> palette.specialKey
                else -> palette.key
            }
            val fill = if (isKeyPressed) {
                when {
                    isAccentActive -> palette.enterKeyPressed
                    spec.isSpecial -> palette.specialKeyPressed
                    else -> palette.keyPressed
                }
            } else {
                baseFill
            }

            if (showKeyBorders) {
                val borderRect = RectF(rect.left, rect.top, rect.right, rect.bottom - dp(1).toFloat())
                shadowRect.set(borderRect.left, borderRect.top + dp(1).toFloat(), borderRect.right, borderRect.bottom + dp(1).toFloat())
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
                bgPaint.color = fill
                canvas.drawRoundRect(borderRect, radius, radius, bgPaint)
            } else if (isAccentActive || isKeyPressed) {
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            }

            val ink = if (isAccentActive) palette.enterText else palette.text
            val cx = rect.centerX()
            val cy = rect.centerY()
            val minDim = min(rect.width(), rect.height())

            when (spec.command) {
                TextEditingCommand.CURSOR_LEFT, TextEditingCommand.CURSOR_RIGHT -> {
                    val triR = minOf(dp(8).toFloat(), minDim * 0.23f)
                    KeyboardKeyIcons.drawTriangleHorizontal(
                        canvas = canvas,
                        cx = cx,
                        cy = cy,
                        r = triR,
                        pointRight = spec.command == TextEditingCommand.CURSOR_RIGHT,
                        ink = ink,
                        paint = iconPaint,
                        path = iconPath,
                    )
                }
                TextEditingCommand.CURSOR_UP, TextEditingCommand.CURSOR_DOWN -> {
                    val triR = minOf(dp(8).toFloat(), minDim * 0.23f)
                    KeyboardKeyIcons.drawTriangleVertical(
                        canvas = canvas,
                        cx = cx,
                        cy = cy,
                        r = triR,
                        pointDown = spec.command == TextEditingCommand.CURSOR_DOWN,
                        ink = ink,
                        paint = iconPaint,
                        path = iconPath,
                    )
                }
                TextEditingCommand.LINE_START, TextEditingCommand.LINE_END -> {
                    val arrowR = minOf(dp(7).toFloat(), minDim * 0.20f)
                    val iconCy = cy - dp(7).toFloat()
                    KeyboardKeyIcons.drawBoundaryArrow(
                        canvas = canvas,
                        cx = cx,
                        cy = iconCy,
                        r = arrowR,
                        toEnd = spec.command == TextEditingCommand.LINE_END,
                        ink = ink,
                        strokeWidth = dp(1.7f),
                        paint = iconPaint,
                        path = iconPath,
                    )
                    textPaint.typeface = customTypeface ?: Typeface.DEFAULT
                    textPaint.color = ink
                    textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, resources.displayMetrics)
                    val fm = textPaint.fontMetrics
                    val labelCy = cy + dp(9).toFloat()
                    canvas.drawText(spec.label, cx, labelCy - (fm.ascent + fm.descent) * 0.5f, textPaint)
                }
                else -> {
                    val baseTf = customTypeface ?: Typeface.DEFAULT
                    textPaint.typeface = if (isAccentActive) Typeface.create(baseTf, Typeface.BOLD) else baseTf
                    textPaint.color = ink
                    textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13.5f, resources.displayMetrics)
                    val fm = textPaint.fontMetrics
                    canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
                }
            }
        }
    }

    private inner class IconActionView(
        context: Context,
        private val isEnter: Boolean,
    ) : View(context) {

        private val rect = RectF()
        private val shadowRect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()

        init {
            isClickable = true
            isFocusable = true
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            if (isEnter) {
                KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, rect)
            } else {
                rect.set(0f, 0f, w, h)
            }
            val radius = if (isEnter) min(rect.width(), rect.height()) * 0.5f else dp(8).toFloat()

            val fill = if (isPressed) {
                if (isEnter) palette.enterKeyPressed else palette.specialKeyPressed
            } else {
                if (isEnter) palette.enterKey else palette.specialKey
            }

            if (showKeyBorders) {
                shadowRect.set(rect.left, rect.top + dp(1).toFloat(), rect.right, rect.bottom + dp(1).toFloat())
                shadowPaint.color = palette.keyShadow
                canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            } else if (isEnter || isPressed) {
                bgPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, bgPaint)
            }

            val cx = rect.centerX()
            val cy = rect.centerY()
            val ink = if (isEnter) palette.enterText else palette.text
            if (isEnter) {
                val r = KeyboardKeyIcons.enterPillIconRadius(rect)
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, enterAction, ink, dp(2.0f), iconPaint, iconPath)
            } else {
                val minDim = min(rect.width(), rect.height())
                val r = min(dp(11.5f), minDim * 0.24f)
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, r, ink, dp(1.85f), iconPaint, iconPath)
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        const val HEADER_HEIGHT_DP = 34
        const val BOTTOM_BAR_HEIGHT_DP = 44
        const val REPEAT_INITIAL_DELAY_MS = 300L
        const val REPEAT_INTERVAL_MS = 65L
    }
}
