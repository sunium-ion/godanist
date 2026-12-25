package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MozcKanaModifierGuardTest {

    @Test
    fun canReplaceLastPreeditCharAllowsUnconvertedMatchingTailAndBlocksConvertedOrPendingStates() {
        assertTrue(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "か",
                highlightedSegmentIndex = -1,
                pendingTailAscii = "",
                expectedLastChar = 'か',
            ),
        )
        assertTrue(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "かき",
                highlightedSegmentIndex = -1,
                pendingTailAscii = "",
                expectedLastChar = 'き',
            ),
        )
        assertFalse(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "漢字",
                highlightedSegmentIndex = 0,
                pendingTailAscii = "",
                expectedLastChar = '字',
            ),
        )
        assertFalse(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "かk",
                highlightedSegmentIndex = -1,
                pendingTailAscii = "k",
                expectedLastChar = 'k',
            ),
        )
        assertFalse(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "か",
                highlightedSegmentIndex = -1,
                pendingTailAscii = "",
                expectedLastChar = 'き',
            ),
        )
        assertFalse(
            MozcSessionManager.canReplaceLastPreeditChar(
                rawPreedit = "",
                highlightedSegmentIndex = -1,
                pendingTailAscii = "",
                expectedLastChar = 'か',
            ),
        )
    }

    @Test
    fun didBackspaceRemoveLastPreeditCharVerifiesExpectedShrink() {
        assertTrue(MozcSessionManager.didBackspaceRemoveLastPreeditChar("か", ""))
        assertTrue(MozcSessionManager.didBackspaceRemoveLastPreeditChar("かき", "か"))
        assertFalse(MozcSessionManager.didBackspaceRemoveLastPreeditChar("漢字", "かんじ"))
        assertFalse(MozcSessionManager.didBackspaceRemoveLastPreeditChar("か", "か"))
        assertFalse(MozcSessionManager.didBackspaceRemoveLastPreeditChar("", ""))
    }
}
