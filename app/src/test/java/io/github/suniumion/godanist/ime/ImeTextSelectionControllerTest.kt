package io.github.suniumion.godanist.ime

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeTextSelectionControllerTest {

    private class FakeInputConnection(
        initialText: String,
        var selStart: Int,
        var selEnd: Int,
    ) : InputConnection {
        private var text: String = initialText

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText =
            ExtractedText().apply {
                this.text = this@FakeInputConnection.text
                selectionStart = selStart
                selectionEnd = selEnd
            }

        override fun getSelectedText(flags: Int): CharSequence? =
            if (selStart == selEnd) null else text.substring(minOf(selStart, selEnd), maxOf(selStart, selEnd))

        override fun setSelection(start: Int, end: Int): Boolean {
            selStart = start.coerceIn(0, text.length)
            selEnd = end.coerceIn(0, text.length)
            return true
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = ""
        override fun getCursorCapsMode(reqModes: Int): Int = 0
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean = false
        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean = false
        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean = false
        override fun setComposingRegion(start: Int, end: Int): Boolean = false
        override fun finishComposingText(): Boolean = false
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean = false
        override fun commitCompletion(text: CompletionInfo?): Boolean = false
        override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = false
        override fun performEditorAction(editorAction: Int): Boolean = false
        override fun performContextMenuAction(id: Int): Boolean = false
        override fun beginBatchEdit(): Boolean = true
        override fun endBatchEdit(): Boolean = true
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
    fun stepGraphemeRespectsSurrogatePairsAndBoundaries() {
        val text = "aあ😀b"
        assertEquals(0, ImeTextSelectionController.stepGrapheme(text, 0, -1))
        assertEquals(1, ImeTextSelectionController.stepGrapheme(text, 0, +1))
        assertEquals(2, ImeTextSelectionController.stepGrapheme(text, 1, +1))
        assertEquals(4, ImeTextSelectionController.stepGrapheme(text, 2, +1))
        assertEquals(5, ImeTextSelectionController.stepGrapheme(text, 4, +1))
        assertEquals(5, ImeTextSelectionController.stepGrapheme(text, 5, +1))
        assertEquals(2, ImeTextSelectionController.stepGrapheme(text, 4, -1))
    }

    @Test
    fun computeBoundaryTargetJumpsLineFirstThenDocument() {
        val text = "first\nsecond\nthird"
        // Inside "second" (indices 6..12)
        assertEquals(6, ImeTextSelectionController.computeBoundaryTarget(text, 9, toEnd = false))
        assertEquals(0, ImeTextSelectionController.computeBoundaryTarget(text, 6, toEnd = false))
        assertEquals(12, ImeTextSelectionController.computeBoundaryTarget(text, 9, toEnd = true))
        assertEquals(text.length, ImeTextSelectionController.computeBoundaryTarget(text, 12, toEnd = true))
    }

    @Test
    fun stepVerticalLinePreservesColumnAndClamps() {
        val text = "abcdef\nhi\n12345"
        // From 'e' at index 4 on line 0 -> down to line 1 ("hi", len 2 -> index 7 + 2 = 9)
        assertEquals(9, ImeTextSelectionController.stepVerticalLine(text, 4, +1))
        // From 'h' at index 7 on line 1 -> up to line 0 index 0
        assertEquals(0, ImeTextSelectionController.stepVerticalLine(text, 7, -1))
        // From index 4 on line 0 -> up clamps to 0
        assertEquals(0, ImeTextSelectionController.stepVerticalLine(text, 4, -1))
        // From index 11 on line 2 -> down clamps to text.length
        assertEquals(text.length, ImeTextSelectionController.stepVerticalLine(text, 11, +1))
    }

    @Test
    fun resolveSelectionEndpointsPreservesAnchorAcrossDirectionReversal() {
        // User anchored at 5 and moved focus left to 2 => editor reports (2, 5)
        assertEquals(
            5 to 2,
            ImeTextSelectionController.resolveSelectionEndpoints(
                textLength = 10,
                selStart = 2,
                selEnd = 5,
                cachedAnchor = 5,
                cachedFocus = 2,
            ),
        )
        // If editor selection changed externally to (1, 4), re-sync to (1, 4)
        assertEquals(
            1 to 4,
            ImeTextSelectionController.resolveSelectionEndpoints(
                textLength = 10,
                selStart = 1,
                selEnd = 4,
                cachedAnchor = 5,
                cachedFocus = 2,
            ),
        )
    }

    @Test
    fun selectionPersistsAcrossRepeatedCursorMovesAndDirectionReversal() {
        val ic = FakeInputConnection("あいうえお", selStart = 2, selEnd = 2)
        val sc = ImeTextSelectionController()

        assertTrue(sc.toggleSelection(ic))
        assertTrue(sc.isSelecting)

        sc.moveHorizontal(ic, -1) {}
        assertEquals(1 to 2, ic.selStart to ic.selEnd)
        assertTrue(sc.isSelecting)

        sc.moveHorizontal(ic, -1) {}
        assertEquals(0 to 2, ic.selStart to ic.selEnd)
        assertTrue(sc.isSelecting)

        // Reverse direction past anchor (2) -> selection flips to (2, 3)
        sc.moveHorizontal(ic, +1) {}
        assertEquals(1 to 2, ic.selStart to ic.selEnd)
        sc.moveHorizontal(ic, +1) {}
        assertEquals(2 to 2, ic.selStart to ic.selEnd)
        sc.moveHorizontal(ic, +1) {}
        assertEquals(2 to 3, ic.selStart to ic.selEnd)
        assertTrue(sc.isSelecting)
    }

    @Test
    fun syncFromExistingSelectionDetectsActiveRangeAndExtendsWithoutCollapsing() {
        val selectedIc = FakeInputConnection("東京都渋谷区", selStart = 0, selEnd = 3)
        val sc = ImeTextSelectionController()

        assertTrue(sc.syncFromExistingSelection(selectedIc))
        assertTrue(sc.isSelecting)

        sc.moveHorizontal(selectedIc, +1) {}
        assertEquals(0 to 4, selectedIc.selStart to selectedIc.selEnd)
        assertTrue(sc.isSelecting)

        val caretIc = FakeInputConnection("東京都渋谷区", selStart = 2, selEnd = 2)
        assertFalse(sc.syncFromExistingSelection(caretIc))
        assertFalse(sc.isSelecting)
    }
}
