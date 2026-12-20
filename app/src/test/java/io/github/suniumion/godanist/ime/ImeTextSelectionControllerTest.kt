package io.github.suniumion.godanist.ime

import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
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
        val sentKeyEvents = mutableListOf<KeyEvent?>()
        val setSelectionCalls = mutableListOf<Pair<Int, Int>>()

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText =
            ExtractedText().apply {
                this.text = this@FakeInputConnection.text
                selectionStart = selStart
                selectionEnd = selEnd
            }

        override fun getSelectedText(flags: Int): CharSequence? =
            if (selStart == selEnd) null else text.substring(minOf(selStart, selEnd), maxOf(selStart, selEnd))

        override fun setSelection(start: Int, end: Int): Boolean {
            setSelectionCalls += start to end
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
        override fun sendKeyEvent(event: KeyEvent?): Boolean {
            sentKeyEvents += event
            return true
        }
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
    fun moveVerticalDispatchesShiftPlusDpadLifecycleAndAllowsSelectAllShrink() {
        val multiLineInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }

        // 1. After selectAll (0..10), UP shrinks from focus=10 rather than blocking on minSel==0,
        //    while DOWN is blocked because focus is already at text.length.
        val icSelectAll = FakeInputConnection("line1\nline2", selStart = 0, selEnd = 11)
        val sc = ImeTextSelectionController()
        sc.selectAll(icSelectAll)

        sc.moveVertical(icSelectAll, multiLineInfo, +1, {})
        assertEquals(0, icSelectAll.sentKeyEvents.size)

        sc.moveVertical(icSelectAll, multiLineInfo, -1, {})
        // Shift down, DPAD_UP down, DPAD_UP up, Shift up = 4 KeyEvents
        assertEquals(4, icSelectAll.sentKeyEvents.size)

        // 2. Even without explicit '\n' (soft-wrapped multi-line field), moveVertical works
        val wrappedIc = FakeInputConnection("soft wrapped long text", selStart = 12, selEnd = 12)
        val sc2 = ImeTextSelectionController()
        sc2.toggleSelection(wrappedIc)
        sc2.moveVertical(wrappedIc, multiLineInfo, -1, {})
        assertEquals(4, wrappedIc.sentKeyEvents.size)

        // 3. Backward horizontal selection (anchor=4, focus=1) syncs directional (4, 1) before vertical Shift+DPAD
        val backwardIc = FakeInputConnection("abcd\nefgh", selStart = 4, selEnd = 4)
        val sc3 = ImeTextSelectionController()
        sc3.toggleSelection(backwardIc)
        sc3.moveHorizontal(backwardIc, -1) {}
        sc3.moveHorizontal(backwardIc, -1) {}
        assertEquals(4 to 2, backwardIc.selStart to backwardIc.selEnd)
        // Simulate an editor normalizing (4, 2) -> (2, 4) before vertical move
        backwardIc.selStart = 2
        backwardIc.selEnd = 4
        backwardIc.setSelectionCalls.clear()
        sc3.moveVertical(backwardIc, multiLineInfo, -1, {})
        assertEquals(listOf(4 to 2), backwardIc.setSelectionCalls)
        assertEquals(4, backwardIc.sentKeyEvents.size)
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
        // After vertical Shift+DPAD, cachedFocus is null while cachedAnchor=5; normalized (1, 5) resolves to (5, 1)
        assertEquals(
            5 to 1,
            ImeTextSelectionController.resolveSelectionEndpoints(
                textLength = 10,
                selStart = 1,
                selEnd = 5,
                cachedAnchor = 5,
                cachedFocus = null,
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
        assertEquals(2 to 1, ic.selStart to ic.selEnd)
        assertTrue(sc.isSelecting)

        sc.moveHorizontal(ic, -1) {}
        assertEquals(2 to 0, ic.selStart to ic.selEnd)
        assertTrue(sc.isSelecting)

        // Reverse direction past anchor (2) -> selection flips to (2, 3)
        sc.moveHorizontal(ic, +1) {}
        assertEquals(2 to 1, ic.selStart to ic.selEnd)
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
