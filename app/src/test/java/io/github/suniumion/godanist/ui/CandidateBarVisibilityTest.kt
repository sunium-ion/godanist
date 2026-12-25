package io.github.suniumion.godanist.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateBarVisibilityTest {

    @Test
    fun showsQuickMenuWhenIdleWithoutCandidatesOrInlineViews() {
        val state = CandidateBarView.computeBarVisibility(
            hasCandidates = false,
            hasInlineChildren = false,
            hasReadyInlineContent = false,
        )
        assertEquals(
            CandidateBarView.BarVisibilityState(
                showQuickMenu = true,
                showInlineScroll = false,
                showCandidates = false,
            ),
            state,
        )
    }

    @Test
    fun keepsQuickMenuVisibleAboveInlineScrollWhileInlineSurfaceIsNotReady() {
        val state = CandidateBarView.computeBarVisibility(
            hasCandidates = false,
            hasInlineChildren = true,
            hasReadyInlineContent = false,
        )
        assertEquals(
            CandidateBarView.BarVisibilityState(
                showQuickMenu = true,
                showInlineScroll = true,
                showCandidates = false,
            ),
            state,
        )
    }

    @Test
    fun hidesQuickMenuOnceInlineContentIsReady() {
        val state = CandidateBarView.computeBarVisibility(
            hasCandidates = false,
            hasInlineChildren = true,
            hasReadyInlineContent = true,
        )
        assertEquals(
            CandidateBarView.BarVisibilityState(
                showQuickMenu = false,
                showInlineScroll = true,
                showCandidates = false,
            ),
            state,
        )
    }

    @Test
    fun candidatesOverrideBothQuickMenuAndInlineViews() {
        val state = CandidateBarView.computeBarVisibility(
            hasCandidates = true,
            hasInlineChildren = true,
            hasReadyInlineContent = true,
        )
        assertEquals(
            CandidateBarView.BarVisibilityState(
                showQuickMenu = false,
                showInlineScroll = false,
                showCandidates = true,
            ),
            state,
        )
    }
}
