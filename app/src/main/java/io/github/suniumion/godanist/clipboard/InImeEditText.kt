package io.github.suniumion.godanist.clipboard

import android.annotation.SuppressLint
import android.content.Context
import io.github.suniumion.godanist.ui.dp
import io.github.suniumion.godanist.ui.dpF
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.InputType
import android.text.Selection
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.EditText
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs

/**
 * Custom [EditText] designed to live inside a non-focusable `InputMethodService` window, with a
 * self-drawn blinking caret, selection highlight, tap-to-position cursor, and disabled system
 * ActionMode toolbar.
 */
internal class InImeEditText(context: Context) : EditText(context) {

    var onUserCursorMoved: (offset: Int) -> Unit = {}
    var onSelectionChangedListener: ((selStart: Int, selEnd: Int) -> Unit)? = null

    private var isActiveEditing = false
    private var cursorBlinkVisible = true
    private var accentColor = GboardDefaultPalette.light.accent

    private val cursorWidthPx = dpF(2f)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var movedBeyondSlop = false

    private val selectionPath = Path()
    private val selectionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (!isActiveEditing) return
            cursorBlinkVisible = !cursorBlinkVisible
            invalidate()
            postDelayed(this, BLINK_INTERVAL_MS)
        }
    }

    private val disabledActionModeCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
        override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
        override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false
        override fun onDestroyActionMode(mode: ActionMode?) {}
    }

    init {
        setHint(R.string.clipboard_edit_hint)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = 2
        maxLines = 5
        gravity = Gravity.TOP or Gravity.START
        isVerticalScrollBarEnabled = true
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        showSoftInputOnFocus = false
        isFocusable = true
        isFocusableInTouchMode = true
        isCursorVisible = false
        isLongClickable = false
        customSelectionActionModeCallback = disabledActionModeCallback
        customInsertionActionModeCallback = disabledActionModeCallback
        setAccentColor(accentColor)
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        selectionBgPaint.color = ColorUtils.setAlphaComponent(color, 85)
        caretPaint.color = color
        invalidate()
    }

    fun setEditingActive(active: Boolean) {
        isActiveEditing = active
        if (active) {
            revealCaret()
        } else {
            removeCallbacks(blinkRunnable)
            cursorBlinkVisible = false
            invalidate()
        }
    }

    fun revealCaret() {
        if (!isActiveEditing) return
        cursorBlinkVisible = true
        removeCallbacks(blinkRunnable)
        postDelayed(blinkRunnable, BLINK_INTERVAL_MS)
        val sel = selectionEnd.coerceIn(0, text?.length ?: 0)
        post { bringPointIntoView(sel) }
        invalidate()
    }

    fun moveCursorVerticalByLine(deltaLine: Int) {
        val lyt = layout ?: return
        val editable = editableText ?: return
        val len = editable.length
        val pos = Selection.getSelectionEnd(editable).coerceIn(0, len)
        val curLine = lyt.getLineForOffset(pos)
        val targetLine = curLine + deltaLine
        val nextPos = when {
            targetLine < 0 -> 0
            targetLine >= lyt.lineCount -> len
            else -> {
                val horiz = lyt.getPrimaryHorizontal(pos)
                lyt.getOffsetForHorizontal(targetLine, horiz).coerceIn(0, len)
            }
        }
        Selection.setSelection(editable, nextPos)
        revealCaret()
    }

    override fun onTextChanged(
        text: CharSequence?,
        start: Int,
        lengthBefore: Int,
        lengthAfter: Int,
    ) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        if (isActiveEditing) {
            revealCaret()
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (isActiveEditing) {
            revealCaret()
            onSelectionChangedListener?.invoke(selStart, selEnd)
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            removeCallbacks(blinkRunnable)
        } else if (isActiveEditing) {
            revealCaret()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(blinkRunnable)
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                movedBeyondSlop = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                    movedBeyondSlop = true
                }
            }
        }
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && !movedBeyondSlop && isActiveEditing) {
            val len = text?.length ?: 0
            val offset = getOffsetForPosition(event.x, event.y).coerceIn(0, len)
            editableText?.let { Selection.setSelection(it, offset) }
            revealCaret()
            onUserCursorMoved(offset)
        }
        return handled
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        val textLen = text?.length ?: 0
        val selStart = selectionStart
        val selEnd = selectionEnd
        val lyt = layout

        if (isActiveEditing && lyt != null && selStart >= 0 && selEnd >= 0 && selStart != selEnd) {
            val s = minOf(selStart, selEnd).coerceIn(0, textLen)
            val e = maxOf(selStart, selEnd).coerceIn(0, textLen)
            if (s != e) {
                lyt.getSelectionPath(s, e, selectionPath)
                canvas.save()
                canvas.translate(totalPaddingLeft.toFloat(), extendedPaddingTop.toFloat())
                canvas.drawPath(selectionPath, selectionBgPaint)
                canvas.restore()
            }
        }

        super.onDraw(canvas)

        if (isActiveEditing && lyt != null && selStart >= 0 && selStart == selEnd && cursorBlinkVisible) {
            val pos = selStart.coerceIn(0, textLen)
            val line = lyt.getLineForOffset(pos)
            val x = totalPaddingLeft + lyt.getPrimaryHorizontal(pos)
            val top = extendedPaddingTop + lyt.getLineTop(line).toFloat() + dpF(1f)
            val bottom = extendedPaddingTop + lyt.getLineBottom(line).toFloat() - dpF(1f)
            canvas.drawRect(
                x - cursorWidthPx * 0.5f,
                top,
                x + cursorWidthPx * 0.5f,
                maxOf(top + 2f, bottom),
                caretPaint,
            )
        }
    }

    companion object {
        private const val BLINK_INTERVAL_MS = 530L
    }
}
