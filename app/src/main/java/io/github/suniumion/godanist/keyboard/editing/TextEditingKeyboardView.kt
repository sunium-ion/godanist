package io.github.suniumion.godanist.keyboard.editing

import android.content.Context
import android.graphics.Typeface
import io.github.suniumion.godanist.ui.dp
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.common.KeyRepeatController
import io.github.suniumion.godanist.keyboard.common.KeyboardActionKeyView
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette

class TextEditingKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), KeyboardAppearanceTarget {

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterButton.enterAction = value
        }

    override var showKeyBorders: Boolean = true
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
    private val reconvertButton: TextView
    private val backspaceButton: KeyboardActionKeyView
    private val enterButton: KeyboardActionKeyView

    private val gridKeyViews = mutableListOf<EditGridKeyView>()
    private var selectToggleKeyView: EditGridKeyView? = null

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatingCommand: TextEditingCommand? = null

    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            val cmd = repeatingCommand ?: return
            onInteraction()
            onStepFeedback()
            onCommand(cmd)
            repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val backspaceRepeat = KeyRepeatController(
        hostView = this,
        initialDelayMs = REPEAT_INITIAL_DELAY_MS,
        intervalMs = REPEAT_INTERVAL_MS,
    ) {
        onInteraction()
        onStepFeedback()
        onBackspace()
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
                EditCellSpec(TextEditingCommand.LINE_START, "先頭", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                EditCellSpec(TextEditingCommand.CURSOR_UP, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                EditCellSpec(TextEditingCommand.LINE_END, "末尾", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                EditCellSpec(TextEditingCommand.CUT, "切り取り", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
            listOf(
                EditCellSpec(TextEditingCommand.CURSOR_LEFT, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                EditCellSpec(TextEditingCommand.TOGGLE_SELECT, "選択", isAccentCapable = true, isRepeatable = false, isSpecial = false),
                EditCellSpec(TextEditingCommand.CURSOR_RIGHT, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                EditCellSpec(TextEditingCommand.COPY, "コピー", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
            listOf(
                EditCellSpec(TextEditingCommand.SELECT_ALL, "全選択", isAccentCapable = false, isRepeatable = false, isSpecial = false),
                EditCellSpec(TextEditingCommand.CURSOR_DOWN, "", isAccentCapable = false, isRepeatable = true, isSpecial = false),
                EditCellSpec(TextEditingCommand.UNDO, "元に戻す", isAccentCapable = false, isRepeatable = false, isSpecial = true),
                EditCellSpec(TextEditingCommand.PASTE, "貼り付け", isAccentCapable = false, isRepeatable = false, isSpecial = true),
            ),
        )
        for (rowCells in rowsSpec) {
            val rowView = LinearLayout(context).apply {
                orientation = HORIZONTAL
            }
            for (spec in rowCells) {
                val cellView = EditGridKeyView(
                    context = context,
                    spec = spec,
                    paletteProvider = { palette },
                    typefaceProvider = { customTypeface },
                    showKeyBordersProvider = { showKeyBorders },
                    isSelectionActiveProvider = { selectionActive },
                    onTouchActionDown = { s ->
                        onInteraction()
                        onKeyTouchFeedback()
                        onCommand(s.command)
                        if (s.isRepeatable) {
                            repeatingCommand = s.command
                            repeatHandler.removeCallbacks(cursorRepeatRunnable)
                            repeatHandler.postDelayed(cursorRepeatRunnable, REPEAT_INITIAL_DELAY_MS)
                        }
                    },
                    onTouchActionEnd = { s ->
                        if (repeatingCommand == s.command) {
                            repeatingCommand = null
                            repeatHandler.removeCallbacks(cursorRepeatRunnable)
                        }
                    },
                )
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
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.3f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )
        reconvertButton = TextView(context).apply {
            text = "再変換"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onCommand(TextEditingCommand.RECONVERT)
            }
        }
        bottomBar.addView(
            reconvertButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )
        bottomBar.addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 0.9f))

        backspaceButton = KeyboardActionKeyView(context, isEnter = false, drawBackspaceBackground = true).apply {
            contentDescription = "Backspace"
            isClickable = true
            isFocusable = true
            backspaceRepeat.attachToTouchView(this) {
                onInteraction()
                onKeyTouchFeedback()
                onBackspace()
            }
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        enterButton = KeyboardActionKeyView(context, isEnter = true).apply {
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

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        val base = typeface ?: Typeface.DEFAULT
        titleView.typeface = Typeface.create(base, Typeface.BOLD)
        selectionBadge.typeface = Typeface.create(base, Typeface.BOLD)
        backButton.typeface = base
        reconvertButton.typeface = base
        gridKeyViews.forEach { it.invalidate() }
    }

    fun cancelRepeats() {
        repeatingCommand = null
        repeatHandler.removeCallbacks(cursorRepeatRunnable)
        backspaceRepeat.cancel()
        gridKeyViews.forEach { it.clearPressed() }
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

        val actionNormal = if (showKeyBorders) palette.specialKey else 0x00000000
        val actionRadius = dp(8).toFloat()
        backButton.setTextColor(palette.text)
        backButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = actionNormal,
            pressedColor = palette.specialKeyPressed,
            radiusPx = actionRadius,
        )
        reconvertButton.setTextColor(palette.text)
        reconvertButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = actionNormal,
            pressedColor = palette.specialKeyPressed,
            radiusPx = actionRadius,
        )
        backspaceButton.palette = palette
        backspaceButton.showKeyBorders = showKeyBorders
        enterButton.palette = palette
        enterButton.showKeyBorders = showKeyBorders
        gridKeyViews.forEach { it.invalidate() }
    }

    private companion object {
        const val HEADER_HEIGHT_DP = 34
        const val BOTTOM_BAR_HEIGHT_DP = 44
        const val REPEAT_INITIAL_DELAY_MS = 300L
        const val REPEAT_INTERVAL_MS = 65L
    }
}
