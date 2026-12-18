package io.github.suniumion.godanist.keyboard.number

import android.content.Context
import android.graphics.Typeface
import io.github.suniumion.godanist.ui.dp
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.suniumion.godanist.keyboard.common.KeyRepeatController
import io.github.suniumion.godanist.keyboard.common.KeyboardActionKeyView
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette

class NumberKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), KeyboardAppearanceTarget {

    var mode: NumberPadMode = NumberPadMode.NUMBER
        set(value) {
            if (field == value) return
            field = value
            rebuildRows()
        }

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterViews.forEach { it.enterAction = value }
        }

    override var showKeyBorders: Boolean = true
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
    private val enterViews = mutableListOf<KeyboardActionKeyView>()
    private val backspaceViews = mutableListOf<KeyboardActionKeyView>()

    private val backspaceRepeat = KeyRepeatController(this) {
        onInteraction()
        onStepFeedback()
        onCommand(NumberCommand.BACKSPACE)
    }

    init {
        orientation = VERTICAL
        setPadding(dp(4), dp(6), dp(4), dp(6))
        rebuildRows()
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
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
            NumberCommand.BACKSPACE -> KeyboardActionKeyView(context, isEnter = false).apply {
                contentDescription = "Backspace"
                backspaceViews += this
                backspaceRepeat.attachToTouchView(this) {
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(NumberCommand.BACKSPACE)
                }
            }
            NumberCommand.ENTER -> KeyboardActionKeyView(context, isEnter = true).apply {
                contentDescription = "Enter"
                enterAction = this@NumberKeyboardView.enterAction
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
                        val actionView = bound.view as KeyboardActionKeyView
                        actionView.palette = palette
                        actionView.showKeyBorders = showKeyBorders
                        actionView.background = null
                    }
                    NumberCommand.BACKSPACE -> {
                        val actionView = bound.view as KeyboardActionKeyView
                        actionView.palette = palette
                        actionView.showKeyBorders = showKeyBorders
                        actionView.background = keyBackground(
                            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
                            pressedColor = palette.specialKeyPressed,
                        )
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

    fun cancelBackspaceRepeat() {
        backspaceRepeat.cancel()
    }

    private fun keyBackground(normalColor: Int, pressedColor: Int) =
        KeyboardViewUtils.roundedStateDrawable(
            normalColor = normalColor,
            pressedColor = pressedColor,
            radiusPx = dp(8f),
        )

    companion object {
        private val COLUMN_WEIGHTS = floatArrayOf(0.88f, 1.25f, 1.25f, 1.25f, 1.05f)
    }
}
