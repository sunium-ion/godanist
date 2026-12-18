package io.github.suniumion.godanist.ime

import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.github.suniumion.godanist.clipboard.ClipboardEditPopupView
import io.github.suniumion.godanist.clipboard.ClipboardEntry

/**
 * Coordinates the in-IME [ClipboardEditPopupView] session, routing active [InputConnection],
 * [EditorInfo], key events, and Back-button handling while keeping the host app's IME alive.
 */
internal class ImeClipboardEditController(
    private val editorSync: ImeEditorSync,
) {
    private var editingEntryId: String? = null
    private var editInputConnection: InputConnection? = null
    private var editEditorInfo: EditorInfo? = null
    private var consumedBack = false

    val isEditing: Boolean
        get() = editingEntryId != null

    val isInputRouted: Boolean
        get() = editInputConnection != null

    fun activeInputConnection(hostConnection: InputConnection?): InputConnection? =
        editInputConnection ?: hostConnection

    fun activeEditorInfo(hostEditorInfo: EditorInfo?): EditorInfo? =
        editEditorInfo ?: hostEditorInfo

    fun dispatchKeyEvent(
        keyCode: Int,
        popup: ClipboardEditPopupView?,
        hostSendDownUp: (Int) -> Unit,
    ) {
        val editIc = editInputConnection
        if (editIc != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_ENTER -> {
                    editIc.commitText("\n", 1)
                    editorSync.recordLiteralCommit(1)
                }
                KeyEvent.KEYCODE_DPAD_UP -> popup?.moveCursorVertical(-1)
                KeyEvent.KEYCODE_DPAD_DOWN -> popup?.moveCursorVertical(+1)
                else -> {
                    val now = SystemClock.uptimeMillis()
                    editIc.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                    editIc.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                }
            }
            return
        }
        hostSendDownUp(keyCode)
    }

    fun open(
        entry: ClipboardEntry,
        popup: ClipboardEditPopupView,
    ): EditorInfo {
        val (ic, info) = popup.open(entry)
        editingEntryId = entry.id
        editInputConnection = ic
        editEditorInfo = info
        consumedBack = false
        return info
    }

    fun close(
        popup: ClipboardEditPopupView?,
        save: Boolean,
        onCommitSave: (entryId: String, updatedText: String) -> Unit,
    ): Boolean {
        val id = editingEntryId ?: return false
        if (save && popup != null) {
            val updated = popup.currentText()
            if (updated.isNotBlank()) {
                onCommitSave(id, updated)
            }
        }
        popup?.close()
        editingEntryId = null
        editInputConnection = null
        editEditorInfo = null
        consumedBack = false
        return true
    }

    fun handleBackDown(onCloseWithoutSaving: () -> Unit): Boolean {
        if (!isEditing) return false
        consumedBack = true
        onCloseWithoutSaving()
        return true
    }

    fun handleBackUp(): Boolean {
        if (!consumedBack) return false
        consumedBack = false
        return true
    }

    fun resetBackFlag() {
        consumedBack = false
    }
}
