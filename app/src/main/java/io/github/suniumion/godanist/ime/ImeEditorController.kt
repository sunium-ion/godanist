package io.github.suniumion.godanist.ime

import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import io.github.suniumion.godanist.settings.ClipboardRetention
import java.text.BreakIterator

internal object ImeEditorController {

    const val MAX_SPACE_RECONVERT_CODE_POINTS = 20
    const val MAX_SPACE_RECONVERT_UTF16_UNITS = 40

    fun isReconvertibleTarget(text: String): Boolean =
        text.isNotBlank() &&
            text.none { it == '\n' || it == '\r' || it == '\t' || Character.isISOControl(it.code) }

    fun extractPrecedingTextBeforePreedit(textBeforeCursor: String, preeditLength: Int): String {
        val dropLen = preeditLength.coerceAtLeast(0)
        if (dropLen == 0) return textBeforeCursor
        if (textBeforeCursor.length <= dropLen) return ""
        return textBeforeCursor.dropLast(dropLen)
    }

    fun buildPrecedingTextAfterCommit(
        beforeCommit: String,
        committedText: String,
        afterCommitFromEditor: String,
        maxLength: Int = 32,
    ): String {
        if (committedText.isEmpty()) return afterCommitFromEditor.takeLast(maxLength)
        val editorReflected = afterCommitFromEditor.endsWith(committedText) &&
            (afterCommitFromEditor != beforeCommit || beforeCommit.length >= maxLength)
        val resolved = if (editorReflected) afterCommitFromEditor else beforeCommit + committedText
        return resolved.takeLast(maxLength)
    }

    fun containsJapaneseScript(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val isJp = cp in 0x3040..0x309F || // Hiragana
                cp in 0x30A0..0x30FF || // Katakana
                cp in 0x31F0..0x31FF || // Katakana Phonetic Extensions
                cp in 0xFF66..0xFF9F || // Halfwidth Katakana
                cp in 0x3400..0x4DBF || // CJK Unified Ideographs Extension A
                cp in 0x4E00..0x9FFF || // CJK Unified Ideographs
                cp in 0xF900..0xFAFF || // CJK Compatibility Ideographs
                cp in 0x3005..0x3007 || // Ideographic iteration / closing marks (々 〆 〇)
                cp == 0x30FC // Prolonged sound mark (ー)
            if (isJp) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun isShortReconvertibleSelection(
        selectedText: CharSequence?,
        hasPreedit: Boolean,
        isJapaneseMode: Boolean,
    ): Boolean {
        if (hasPreedit || selectedText == null) return false
        val text = selectedText.toString()
        if (!isReconvertibleTarget(text)) return false
        val cpCount = text.codePointCount(0, text.length)
        if (cpCount !in 1..MAX_SPACE_RECONVERT_CODE_POINTS) return false
        return if (isJapaneseMode) true else containsJapaneseScript(text)
    }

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

    fun shouldObserveClipboard(
        retention: ClipboardRetention,
        isIncognito: Boolean,
        isInputViewActive: Boolean,
    ): Boolean = retention != ClipboardRetention.OFF && !isIncognito && isInputViewActive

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
        val deleted = prefixLength.coerceAtLeast(0)
        ic.beginBatchEdit()
        try {
            if (deleted > 0) {
                ic.deleteSurroundingText(deleted, 0)
            }
            ic.commitText(output, 1)
            editorSync.recordLiteralReplace(deleted, output.length)
        } finally {
            ic.endBatchEdit()
        }
    }

    internal fun computeBackspaceDeleteLength(textBeforeCursor: CharSequence?): Int {
        if (textBeforeCursor.isNullOrEmpty()) return 1
        val s = textBeforeCursor.toString()
        val it = BreakIterator.getCharacterInstance()
        it.setText(s)
        val prev = it.preceding(s.length)
        var deleteLen = if (prev == BreakIterator.DONE) 1 else (s.length - prev).coerceAtLeast(1)
        val cutIndex = s.length - deleteLen
        if (cutIndex > 0 &&
            Character.isHighSurrogate(s[cutIndex - 1]) &&
            Character.isLowSurrogate(s[cutIndex])
        ) {
            deleteLen += 1
        }
        return deleteLen.coerceAtMost(s.length)
    }

    fun performBackspace(ic: InputConnection, editorSync: ImeEditorSync) {
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            editorSync.recordLiteralCommit(0)
            return
        }
        val deleteLen = computeBackspaceDeleteLength(ic.getTextBeforeCursor(32, 0))
        ic.deleteSurroundingText(deleteLen, 0)
        editorSync.recordLiteralBackspace(deleteLen)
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

    fun canMoveCursorVertically(info: EditorInfo?, hasNewline: Boolean): Boolean {
        if (hasNewline) return true
        if (info == null) return true
        val inputType = info.inputType
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        if (inputClass == InputType.TYPE_NULL) return true
        if (inputClass != InputType.TYPE_CLASS_TEXT) return false
        val multiLineFlags =
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE
        if ((inputType and multiLineFlags) != 0) return true
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE) return true
        if (variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) {
            val noEnter = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            return noEnter ||
                action == EditorInfo.IME_ACTION_NONE ||
                action == EditorInfo.IME_ACTION_UNSPECIFIED
        }
        return false
    }

    fun sendSoftKeyEvent(ic: InputConnection, keyCode: Int, shift: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        val deviceId = KeyCharacterMap.VIRTUAL_KEYBOARD
        if (shift) {
            val meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta, deviceId, 0, flags))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta, deviceId, 0, flags))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta, deviceId, 0, flags))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0, deviceId, 0, flags))
        } else {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, deviceId, 0, flags))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, 0, deviceId, 0, flags))
        }
    }

    fun moveCursorVertical(
        ic: InputConnection,
        info: EditorInfo?,
        deltaY: Int,
        sendKey: (Int) -> Unit,
    ) {
        if (deltaY == 0) return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        val hasNewline = text != null && (text.contains('\n') || text.contains('\r'))

        if (!canMoveCursorVertically(info, hasNewline)) {
            return
        }

        if (extracted != null && text != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
            val selStart = extracted.selectionStart.coerceIn(0, text.length)
            val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
            if (selStart != selEnd) {
                val minSel = minOf(selStart, selEnd)
                val maxSel = maxOf(selStart, selEnd)
                if (deltaY < 0 && minSel == 0) {
                    ic.setSelection(0, 0)
                    return
                }
                if (deltaY > 0 && maxSel >= text.length) {
                    ic.setSelection(text.length, text.length)
                    return
                }
            } else {
                if (deltaY < 0 && selStart == 0) return
                if (deltaY > 0 && selEnd >= text.length) return
            }
        } else {
            if (deltaY < 0 && ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) return
            if (deltaY > 0 && ic.getTextAfterCursor(1, 0).isNullOrEmpty()) return
        }

        sendKey(if (deltaY < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
    }
}
