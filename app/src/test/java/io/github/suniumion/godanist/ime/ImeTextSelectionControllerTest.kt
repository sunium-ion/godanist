package io.github.suniumion.godanist.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ImeTextSelectionControllerTest {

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
}
