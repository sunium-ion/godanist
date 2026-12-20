package io.github.suniumion.godanist.clipboard

import android.content.Context
import android.content.res.Configuration
import io.github.suniumion.godanist.ui.dp
import android.graphics.Typeface
import android.text.Selection
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.GboardDefaultPalette

/**
 * Floating clipboard entry editor hosted directly inside the IME window so users can edit an
 * entry using Godanist itself without restarting the IME session or dismissing the keyboard.
 */
class ClipboardEditPopupView(context: Context) : FrameLayout(context) {

    var onSave: (entryId: String, newText: String) -> Unit = { _, _ -> }
    var onCancel: () -> Unit = {}
    var onUserCursorMoved: (offset: Int) -> Unit = {}
        set(value) {
            field = value
            editText.onUserCursorMoved = value
        }
    var onSelectionChanged: (selStart: Int, selEnd: Int) -> Unit = { _, _ -> }
        set(value) {
            field = value
            editText.onSelectionChangedListener = value
        }
    var onKeyTouchFeedback: () -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
    private var editingEntryId: String? = null

    private val cardView: LinearLayout
    private val titleView: TextView
    private val cancelButton: TextView
    private val saveButton: TextView
    private val editText: InImeEditText

    init {
        background = null
        clipToPadding = false
        clipChildren = false
        setPadding(dp(12), dp(8), dp(12), dp(8))
        visibility = View.GONE

        cardView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = dp(6).toFloat()
            setPadding(dp(14), dp(10), dp(14), dp(12))
            isClickable = true
            isFocusable = true
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleView = TextView(context).apply {
            setText(R.string.clipboard_edit_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        headerRow.addView(
            titleView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )

        cancelButton = TextView(context).apply {
            setText(R.string.clipboard_edit_cancel)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onKeyTouchFeedback()
                onCancel()
            }
        }
        headerRow.addView(
            cancelButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        saveButton = TextView(context).apply {
            setText(R.string.clipboard_edit_save)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(5), dp(14), dp(5))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onKeyTouchFeedback()
                val id = editingEntryId ?: return@setOnClickListener
                val text = currentText()
                if (text.isBlank()) return@setOnClickListener
                onSave(id, text)
            }
        }
        headerRow.addView(
            saveButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(6)
            },
        )
        cardView.addView(
            headerRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        editText = InImeEditText(context).apply {
            onUserCursorMoved = { offset -> this@ClipboardEditPopupView.onUserCursorMoved(offset) }
            doAfterTextChanged { updateSaveButtonState() }
        }
        cardView.addView(
            editText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
            },
        )

        addView(
            cardView,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        applyTheme()
        updateSaveButtonState()
    }

    fun open(entry: ClipboardEntry): Pair<InputConnection, EditorInfo> {
        editingEntryId = entry.id
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        editText.maxLines = if (isLandscape) 3 else 5
        editText.setText(entry.text)
        val len = editText.text?.length ?: 0
        editText.editableText?.let { Selection.setSelection(it, len) }
        editText.setEditingActive(true)
        visibility = View.VISIBLE
        editText.requestFocus()
        updateSaveButtonState()

        val editorInfo = EditorInfo().apply {
            inputType = editText.inputType
            imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            initialSelStart = len
            initialSelEnd = len
            packageName = context.packageName
        }
        val ic = checkNotNull(editText.onCreateInputConnection(editorInfo)) {
            "InImeEditText failed to create InputConnection"
        }
        return ic to editorInfo
    }

    fun close() {
        editingEntryId = null
        editText.setEditingActive(false)
        visibility = View.GONE
    }

    fun currentText(): String = editText.text?.toString().orEmpty()

    fun moveCursorVertical(deltaLine: Int, extendSelection: Boolean = false) {
        editText.moveCursorVerticalByLine(deltaLine, extendSelection)
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        val base = typeface ?: Typeface.DEFAULT
        val bold = Typeface.create(base, Typeface.BOLD)
        titleView.typeface = bold
        cancelButton.typeface = bold
        saveButton.typeface = bold
        editText.typeface = base
    }

    private fun updateSaveButtonState() {
        val enabled = !editText.text.isNullOrBlank()
        saveButton.isEnabled = enabled
        saveButton.alpha = if (enabled) 1f else 0.4f
    }

    private fun applyTheme() {
        val strokePx = dp(1).coerceAtLeast(1)
        cardView.background = KeyboardViewUtils.roundedRectDrawable(
            fillColor = palette.popupSurface,
            radiusPx = dp(16).toFloat(),
            strokeColor = palette.candidateDivider,
            strokeWidth = strokePx,
        )
        titleView.setTextColor(palette.text)

        val pillRadius = dp(999).toFloat()
        cancelButton.setTextColor(palette.subText)
        cancelButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = 0x00000000,
            pressedColor = palette.specialKeyPressed,
            radiusPx = pillRadius,
        )

        saveButton.setTextColor(palette.enterText)
        saveButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = palette.enterKey,
            pressedColor = palette.enterKeyPressed,
            radiusPx = pillRadius,
        )

        val focusStrokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(2)
        editText.setTextColor(palette.text)
        editText.setHintTextColor(palette.subText)
        editText.setAccentColor(palette.accent)
        editText.background = KeyboardViewUtils.roundedRectDrawable(
            fillColor = palette.background,
            radiusPx = dp(10).toFloat(),
            strokeColor = palette.accent,
            strokeWidth = focusStrokePx,
        )
    }
}
