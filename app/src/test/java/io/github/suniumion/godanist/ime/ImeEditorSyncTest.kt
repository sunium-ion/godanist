package io.github.suniumion.godanist.ime

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeEditorSyncTest {

    private class RecordingInputConnection(
        initialText: String,
        var selStart: Int,
        var selEnd: Int,
    ) : InputConnection {
        val text = StringBuilder(initialText)
        var candStart = -1
        var candEnd = -1
        val events = mutableListOf<String>()

        override fun beginBatchEdit(): Boolean = true.also { events += "beginBatchEdit" }
        override fun endBatchEdit(): Boolean = true.also { events += "endBatchEdit" }

        override fun getSelectedText(flags: Int): CharSequence? =
            if (selStart == selEnd) null else text.substring(minOf(selStart, selEnd), maxOf(selStart, selEnd))

        override fun commitText(newText: CharSequence?, newCursorPosition: Int): Boolean {
            val s = newText?.toString().orEmpty()
            events += "commitText($s)"
            val replaceStart = if (candStart >= 0) candStart else minOf(selStart, selEnd)
            val replaceEnd = if (candEnd >= 0) candEnd else maxOf(selStart, selEnd)
            text.replace(replaceStart, replaceEnd, s)
            val cursor = replaceStart + s.length
            selStart = cursor
            selEnd = cursor
            candStart = -1
            candEnd = -1
            return true
        }

        override fun setComposingText(newText: CharSequence?, newCursorPosition: Int): Boolean {
            val s = newText?.toString().orEmpty()
            events += "setComposingText($s)"
            val replaceStart = if (candStart >= 0) candStart else minOf(selStart, selEnd)
            val replaceEnd = if (candEnd >= 0) candEnd else maxOf(selStart, selEnd)
            text.replace(replaceStart, replaceEnd, s)
            val cursor = replaceStart + s.length
            candStart = if (s.isEmpty()) -1 else replaceStart
            candEnd = if (s.isEmpty()) -1 else cursor
            selStart = cursor
            selEnd = cursor
            return true
        }

        override fun finishComposingText(): Boolean {
            events += "finishComposingText"
            candStart = -1
            candEnd = -1
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            events += "deleteSurroundingText($beforeLength,$afterLength)"
            val cur = minOf(selStart, selEnd)
            val delStart = (cur - beforeLength).coerceAtLeast(0)
            text.delete(delStart, cur)
            selStart = delStart
            selEnd = delStart
            return true
        }

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
        override fun getCursorCapsMode(reqModes: Int): Int = 0
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
            val end = minOf(selStart, selEnd).coerceIn(0, text.length)
            val start = (end - n).coerceAtLeast(0)
            return text.substring(start, end)
        }
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean = false
        override fun setComposingRegion(start: Int, end: Int): Boolean = false
        override fun setSelection(start: Int, end: Int): Boolean = false
        override fun commitCompletion(text: CompletionInfo?): Boolean = false
        override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = false
        override fun performEditorAction(editorAction: Int): Boolean = false
        override fun performContextMenuAction(id: Int): Boolean = false
        override fun sendKeyEvent(event: KeyEvent?): Boolean = false
        override fun clearMetaKeyStates(states: Int): Boolean = false
        override fun reportFullscreenMode(enabled: Boolean): Boolean = false
        override fun performPrivateCommand(action: String?, data: Bundle?): Boolean = false
        override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = false
        override fun getHandler() = null
        override fun closeConnection() {}
        override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean = false
    }

    @Test
    fun reconvertWithSelectionBatchesReplacementAndIgnoresSelfSelectionUpdate() {
        val ic = RecordingInputConnection("これは漢字です", selStart = 3, selEnd = 5)
        val sync = ImeEditorSync().apply {
            onStartInput(EditorInfo().apply { initialSelStart = 3; initialSelEnd = 5 })
            syncSelection(3, 5)
        }

        val reconvertSnapshot = MozcUiSnapshot(
            consumed = true,
            preeditText = "漢字",
            rawPreedit = "漢字",
            hasPreedit = true,
            pendingTailAscii = "",
            committedText = null,
            deletePrecedingLength = 0,
            candidates = listOf(MozcCandidateItem(id = 0, value = "感じ")),
            focusedCandidateIndex = 0,
            isZeroQuery = false,
            replaceSelection = true,
        )

        sync.applyMozcSnapshot(ic, reconvertSnapshot)

        assertEquals("これは漢字です", ic.text.toString())
        assertEquals(3 to 5, ic.candStart to ic.candEnd)
        assertEquals(
            listOf("beginBatchEdit", "commitText()", "setComposingText(漢字)", "endBatchEdit"),
            ic.events,
        )
        assertTrue(sync.hasPreeditInEditor)
        assertEquals(
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT,
            sync.handleUpdateSelection(5, 5, 3, 5),
        )
    }

    @Test
    fun reconvertWithoutSelectionBatchesDeleteSurroundingAndComposing() {
        val ic = RecordingInputConnection("これは漢字です", selStart = 5, selEnd = 5)
        val sync = ImeEditorSync().apply {
            onStartInput(EditorInfo().apply { initialSelStart = 5; initialSelEnd = 5 })
            syncSelection(5, 5)
        }

        val reconvertSnapshot = MozcUiSnapshot(
            consumed = true,
            preeditText = "漢字",
            rawPreedit = "漢字",
            hasPreedit = true,
            pendingTailAscii = "",
            committedText = null,
            deletePrecedingLength = 2,
            candidates = listOf(MozcCandidateItem(id = 0, value = "感じ")),
            focusedCandidateIndex = 0,
            isZeroQuery = false,
            replaceSelection = false,
        )

        sync.applyMozcSnapshot(ic, reconvertSnapshot)

        assertEquals("これは漢字です", ic.text.toString())
        assertEquals(3 to 5, ic.candStart to ic.candEnd)
        assertEquals(
            listOf("beginBatchEdit", "deleteSurroundingText(2,0)", "setComposingText(漢字)", "endBatchEdit"),
            ic.events,
        )
        assertEquals(
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT,
            sync.handleUpdateSelection(5, 5, 3, 5),
        )
    }

    @Test
    fun replacePrefixAndCommitIncrementsInFlightCountOnceSoNextCursorMoveIsNotIgnored() {
        val ic = RecordingInputConnection("hel", selStart = 3, selEnd = 3)
        val sync = ImeEditorSync().apply {
            onStartInput(EditorInfo().apply { initialSelStart = 3; initialSelEnd = 3 })
            syncSelection(3, 3)
        }

        ImeEditorController.replacePrefixAndCommit(ic, 3, "hello ", sync)

        assertEquals("hello ", ic.text.toString())
        assertEquals(
            listOf("beginBatchEdit", "deleteSurroundingText(3,0)", "commitText(hello )", "endBatchEdit"),
            ic.events,
        )
        assertEquals(
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT,
            sync.handleUpdateSelection(6, 6, -1, -1),
        )
        assertEquals(
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET,
            sync.handleUpdateSelection(2, 2, -1, -1),
        )
    }

    @Test
    fun singleCharBatchReplacementKeepsExpectedCursorPositionAligned() {
        val ic = RecordingInputConnection("ab", selStart = 2, selEnd = 2)
        val sync = ImeEditorSync().apply {
            onStartInput(EditorInfo().apply { initialSelStart = 2; initialSelEnd = 2 })
            syncSelection(2, 2)
        }

        ImeEditorController.replacePrefixAndCommit(ic, 1, "B", sync)

        assertEquals("aB", ic.text.toString())
        assertEquals(
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT,
            sync.handleUpdateSelection(2, 2, -1, -1),
        )
        assertEquals(
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET,
            sync.handleUpdateSelection(1, 1, -1, -1),
        )
    }

    @Test
    fun performBackspaceDeletesWholeSurrogatePairEmojiAndKeepsSyncAligned() {
        val ic = RecordingInputConnection("a\uD83D\uDE00", selStart = 3, selEnd = 3)
        val sync = ImeEditorSync().apply {
            onStartInput(EditorInfo().apply { initialSelStart = 3; initialSelEnd = 3 })
            syncSelection(3, 3)
        }

        ImeEditorController.performBackspace(ic, sync)

        assertEquals("a", ic.text.toString())
        assertEquals(listOf("deleteSurroundingText(2,0)"), ic.events)
        assertEquals(
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT,
            sync.handleUpdateSelection(1, 1, -1, -1),
        )
        assertEquals(
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET,
            sync.handleUpdateSelection(0, 0, -1, -1),
        )
    }
}
