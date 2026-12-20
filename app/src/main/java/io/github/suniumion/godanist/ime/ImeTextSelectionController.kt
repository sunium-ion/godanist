package io.github.suniumion.godanist.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import java.text.BreakIterator

internal class ImeTextSelectionController {

    var isSelecting: Boolean = false
        private set

    private var anchorIndex: Int? = null
    private var focusIndex: Int? = null

    fun reset() {
        isSelecting = false
        anchorIndex = null
        focusIndex = null
    }

    fun syncFromExistingSelection(ic: InputConnection?): Boolean {
        if (ic == null) {
            reset()
            return false
        }
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
            val start = extracted.selectionStart.coerceIn(0, text.length)
            val end = extracted.selectionEnd.coerceIn(0, text.length)
            if (start != end) {
                anchorIndex = start
                focusIndex = end
                isSelecting = true
                return true
            }
            reset()
            return false
        }
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            anchorIndex = null
            focusIndex = null
            isSelecting = true
            return true
        }
        reset()
        return false
    }

    fun toggleSelection(ic: InputConnection?): Boolean {
        if (!isSelecting) {
            val extracted = ic?.getExtractedText(ExtractedTextRequest(), 0)
            val text = extracted?.text
            if (extracted != null && text != null && extracted.selectionStart >= 0) {
                val start = extracted.selectionStart.coerceIn(0, text.length)
                val end = extracted.selectionEnd.coerceIn(0, text.length)
                anchorIndex = start
                focusIndex = end
            } else {
                anchorIndex = null
                focusIndex = null
            }
            isSelecting = true
            return true
        }

        if (ic != null) {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
            val text = extracted?.text
            if (extracted != null && text != null && extracted.selectionStart >= 0) {
                val selStart = extracted.selectionStart.coerceIn(0, text.length)
                val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
                if (selStart != selEnd) {
                    val collapsePos = (focusIndex ?: maxOf(selStart, selEnd)).coerceIn(0, text.length)
                    ic.setSelection(collapsePos, collapsePos)
                }
            }
        }
        reset()
        return false
    }

    fun moveHorizontal(ic: InputConnection, delta: Int, sendKey: (Int) -> Unit) {
        if (!isSelecting) {
            anchorIndex = null
            focusIndex = null
            ImeEditorController.moveCursorHorizontal(ic, delta, sendKey)
            return
        }
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            val (anchor, focus) = resolveSelectionEndpoints(
                textLength = text.length,
                selStart = extracted.selectionStart,
                selEnd = extracted.selectionEnd,
                cachedAnchor = anchorIndex,
                cachedFocus = focusIndex,
            )
            val nextFocus = stepGrapheme(text.toString(), focus, delta)
            anchorIndex = anchor
            focusIndex = nextFocus
            ic.setSelection(anchor, nextFocus)
            return
        }

        val hasSelection = !ic.getSelectedText(0).isNullOrEmpty()
        if (delta < 0) {
            if (hasSelection || !ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) {
                ImeEditorController.sendSoftKeyEvent(ic, KeyEvent.KEYCODE_DPAD_LEFT, shift = true)
            }
        } else {
            if (hasSelection || !ic.getTextAfterCursor(1, 0).isNullOrEmpty()) {
                ImeEditorController.sendSoftKeyEvent(ic, KeyEvent.KEYCODE_DPAD_RIGHT, shift = true)
            }
        }
    }

    fun moveVertical(
        ic: InputConnection,
        info: EditorInfo?,
        deltaY: Int,
        sendKey: (Int) -> Unit,
        inImeVerticalHandler: ((deltaY: Int, extendSelection: Boolean) -> Boolean)? = null,
    ) {
        if (deltaY == 0) return
        if (inImeVerticalHandler?.invoke(deltaY, isSelecting) == true) {
            if (isSelecting) {
                val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
                val text = extracted?.text
                if (extracted != null && text != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
                    anchorIndex = extracted.selectionStart.coerceIn(0, text.length)
                    focusIndex = extracted.selectionEnd.coerceIn(0, text.length)
                } else {
                    focusIndex = null
                }
            } else {
                anchorIndex = null
                focusIndex = null
            }
            return
        }
        if (!isSelecting) {
            anchorIndex = null
            focusIndex = null
            ImeEditorController.moveCursorVertical(ic, info, deltaY, sendKey)
            return
        }

        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        val hasNewline = text != null && (text.contains('\n') || text.contains('\r'))
        if (!ImeEditorController.canMoveCursorVertically(info, hasNewline)) {
            return
        }

        if (extracted != null && text != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
            val (anchor, focus) = resolveSelectionEndpoints(
                textLength = text.length,
                selStart = extracted.selectionStart,
                selEnd = extracted.selectionEnd,
                cachedAnchor = anchorIndex,
                cachedFocus = focusIndex,
            )
            if (deltaY < 0 && focus <= 0) return
            if (deltaY > 0 && focus >= text.length) return

            val rawStart = extracted.selectionStart.coerceIn(0, text.length)
            val rawEnd = extracted.selectionEnd.coerceIn(0, text.length)
            if (anchor != focus && (rawStart != anchor || rawEnd != focus)) {
                ic.setSelection(anchor, focus)
            }
            anchorIndex = anchor
            focusIndex = null
        } else {
            val hasSelection = !ic.getSelectedText(0).isNullOrEmpty()
            if (!hasSelection) {
                if (deltaY < 0 && ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) return
                if (deltaY > 0 && ic.getTextAfterCursor(1, 0).isNullOrEmpty()) return
            }
            focusIndex = null
        }

        val keyCode = if (deltaY < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
        ImeEditorController.sendSoftKeyEvent(ic, keyCode, shift = true)
    }

    fun moveToBoundary(ic: InputConnection, toEnd: Boolean) {
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            if (isSelecting) {
                val (anchor, focus) = resolveSelectionEndpoints(
                    textLength = text.length,
                    selStart = extracted.selectionStart,
                    selEnd = extracted.selectionEnd,
                    cachedAnchor = anchorIndex,
                    cachedFocus = focusIndex,
                )
                val target = computeBoundaryTarget(text.toString(), focus, toEnd)
                anchorIndex = anchor
                focusIndex = target
                ic.setSelection(anchor, target)
            } else {
                val cur = if (toEnd) {
                    maxOf(extracted.selectionStart, extracted.selectionEnd).coerceIn(0, text.length)
                } else {
                    minOf(extracted.selectionStart, extracted.selectionEnd).coerceIn(0, text.length)
                }
                val target = computeBoundaryTarget(text.toString(), cur, toEnd)
                anchorIndex = null
                focusIndex = null
                ic.setSelection(target, target)
            }
            return
        }

        val keyCode = if (toEnd) KeyEvent.KEYCODE_MOVE_END else KeyEvent.KEYCODE_MOVE_HOME
        ImeEditorController.sendSoftKeyEvent(ic, keyCode, shift = isSelecting)
    }

    fun selectAll(ic: InputConnection) {
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && text.isNotEmpty()) {
            ic.setSelection(0, text.length)
            anchorIndex = 0
            focusIndex = text.length
            isSelecting = true
            return
        }
        ic.performContextMenuAction(android.R.id.selectAll)
        anchorIndex = null
        focusIndex = null
        isSelecting = true
    }

    fun cut(context: Context, ic: InputConnection, editorSync: ImeEditorSync) {
        val handled = ic.performContextMenuAction(android.R.id.cut)
        if (!handled) {
            val selected = ic.getSelectedText(0)?.toString().orEmpty()
            if (selected.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Godanist", selected))
                ImeEditorController.commitTextBatch(ic, "", editorSync)
            }
        }
        reset()
    }

    fun copy(context: Context, ic: InputConnection) {
        val handled = ic.performContextMenuAction(android.R.id.copy)
        if (!handled) {
            val selected = ic.getSelectedText(0)?.toString().orEmpty()
            if (selected.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Godanist", selected))
            }
        }
        reset()
    }

    fun paste(context: Context, ic: InputConnection, editorSync: ImeEditorSync) {
        val handled = ic.performContextMenuAction(android.R.id.paste)
        if (!handled) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = runCatching {
                cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            }.onFailure {
                Log.w(TAG, "Failed to read clipboard text for paste (${it.javaClass.simpleName})")
            }.getOrNull().orEmpty()
            if (clipText.isNotEmpty()) {
                ImeEditorController.commitTextBatch(ic, clipText, editorSync)
            }
        }
        reset()
    }

    fun undo(ic: InputConnection) {
        ic.performContextMenuAction(android.R.id.undo)
        reset()
    }

    companion object {
        private const val TAG = "ImeTextSelection"

        fun resolveSelectionEndpoints(
            textLength: Int,
            selStart: Int,
            selEnd: Int,
            cachedAnchor: Int?,
            cachedFocus: Int?,
        ): Pair<Int, Int> {
            val s = selStart.coerceIn(0, textLength)
            val e = selEnd.coerceIn(0, textLength)
            val minSel = minOf(s, e)
            val maxSel = maxOf(s, e)
            if (cachedAnchor != null && cachedFocus != null) {
                val a = cachedAnchor.coerceIn(0, textLength)
                val f = cachedFocus.coerceIn(0, textLength)
                if (minOf(a, f) == minSel && maxOf(a, f) == maxSel) {
                    return a to f
                }
            }
            if (cachedAnchor != null && cachedFocus == null) {
                val a = cachedAnchor.coerceIn(0, textLength)
                if (s == a) return a to e
                if (e == a) return a to s
            }
            return s to e
        }

        fun stepGrapheme(text: String, pos: Int, delta: Int): Int {
            val clamped = pos.coerceIn(0, text.length)
            if (text.isEmpty() || delta == 0) return clamped
            val it = BreakIterator.getCharacterInstance()
            it.setText(text)
            return if (delta < 0) {
                val prev = it.preceding(clamped)
                if (prev == BreakIterator.DONE) 0 else prev
            } else {
                val next = it.following(clamped)
                if (next == BreakIterator.DONE) text.length else next
            }
        }

        fun computeBoundaryTarget(text: String, pos: Int, toEnd: Boolean): Int {
            val p = pos.coerceIn(0, text.length)
            return if (!toEnd) {
                val prevNewline = text.lastIndexOf('\n', startIndex = (p - 1).coerceAtLeast(0))
                val lineStart = if (p == 0) 0 else if (prevNewline >= 0) prevNewline + 1 else 0
                if (p == lineStart) 0 else lineStart
            } else {
                val nextNewline = text.indexOf('\n', startIndex = p)
                val nextLineEnd = if (nextNewline >= 0) nextNewline else text.length
                if (p == nextLineEnd) text.length else nextLineEnd
            }
        }
    }
}
