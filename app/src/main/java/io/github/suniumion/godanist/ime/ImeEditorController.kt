package io.github.suniumion.godanist.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import java.text.BreakIterator

internal object ImeEditorController {

    fun isIncognitoEditor(info: EditorInfo?, isTemporaryIncognito: Boolean): Boolean {
        if (isTemporaryIncognito) return true
        if (info == null) return false
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) {
            return true
        }
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun shouldOfferOtp(info: EditorInfo?, isTemporaryIncognito: Boolean): Boolean {
        if (info == null) return false
        if (isIncognitoEditor(info, isTemporaryIncognito)) return false
        return when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            -> true
            InputType.TYPE_CLASS_TEXT -> {
                val multiLineFlags =
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE
                if ((info.inputType and multiLineFlags) != 0) return false
                val variation = info.inputType and InputType.TYPE_MASK_VARIATION
                variation != InputType.TYPE_TEXT_VARIATION_URI &&
                    variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
                    variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
                    variation != InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT &&
                    variation != InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE &&
                    variation != InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE &&
                    variation != InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS &&
                    variation != InputType.TYPE_TEXT_VARIATION_PERSON_NAME &&
                    variation != InputType.TYPE_TEXT_VARIATION_FILTER
            }
            else -> false
        }
    }

    fun shouldAppendSpaceAfterEnglishPrediction(info: EditorInfo?): Boolean {
        if (info == null) return true
        if ((info.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
            return true
        }
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_URI
    }

    fun commitTextBatch(ic: InputConnection, text: String, editorSync: ImeEditorSync) {
        ic.beginBatchEdit()
        try {
            ic.commitText(text, 1)
            editorSync.recordLiteralCommit(text.length)
        } finally {
            ic.endBatchEdit()
        }
    }

    fun replacePrefixAndCommit(
        ic: InputConnection,
        prefixLength: Int,
        output: String,
        editorSync: ImeEditorSync,
    ) {
        ic.beginBatchEdit()
        try {
            if (prefixLength > 0) {
                ic.deleteSurroundingText(prefixLength, 0)
                editorSync.recordLiteralBackspace(prefixLength)
            }
            ic.commitText(output, 1)
            editorSync.recordLiteralCommit(output.length)
        } finally {
            ic.endBatchEdit()
        }
    }

    fun performBackspace(ic: InputConnection, editorSync: ImeEditorSync) {
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            editorSync.recordLiteralCommit(0)
            return
        }
        ic.deleteSurroundingText(1, 0)
        editorSync.recordLiteralBackspace(1)
    }

    fun performEnter(ic: InputConnection, info: EditorInfo?, sendKey: (Int) -> Unit) {
        val actionId = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val isMultiLine = info != null && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!isMultiLine && actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(actionId)
        } else {
            sendKey(KeyEvent.KEYCODE_ENTER)
        }
    }

    fun moveCursorHorizontal(ic: InputConnection, delta: Int, sendKey: (Int) -> Unit) {
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            val selStart = extracted.selectionStart.coerceIn(0, text.length)
            val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
            val targetPos = if (selStart != selEnd) {
                if (delta < 0) minOf(selStart, selEnd) else maxOf(selStart, selEnd)
            } else {
                val it = BreakIterator.getCharacterInstance()
                it.setText(text.toString())
                if (delta < 0) {
                    val prev = it.preceding(selStart)
                    if (prev == BreakIterator.DONE) 0 else prev
                } else {
                    val next = it.following(selEnd)
                    if (next == BreakIterator.DONE) text.length else next
                }
            }
            ic.setSelection(targetPos, targetPos)
            return
        }

        // Fallback when editor doesn't support ExtractedText: guard boundaries so DPAD never escapes focus.
        if (delta < 0) {
            if (!ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) {
                sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
            }
        } else {
            if (!ic.getTextAfterCursor(1, 0).isNullOrEmpty()) {
                sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            }
        }
    }

    fun moveCursorVertical(
        ic: InputConnection,
        info: EditorInfo?,
        deltaY: Int,
        sendKey: (Int) -> Unit,
    ) {
        val isMultiLineFlag = info != null && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        val hasNewline = text?.contains('\n') == true

        if (!isMultiLineFlag && !hasNewline) {
            return
        }

        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            val selStart = extracted.selectionStart.coerceIn(0, text.length)
            val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
            if (deltaY < 0 && minOf(selStart, selEnd) == 0) return
            if (deltaY > 0 && maxOf(selStart, selEnd) >= text.length) return
        } else {
            if (deltaY < 0 && ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) return
            if (deltaY > 0 && ic.getTextAfterCursor(1, 0).isNullOrEmpty()) return
        }

        sendKey(if (deltaY < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
    }
}
