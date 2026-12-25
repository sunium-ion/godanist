package io.github.suniumion.godanist.ime

import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImePredictionCoordinatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun recordCommittedTokenResetsChainAndSkipsLearningWhenDisabledOrIncognito() {
        val store = NextWordHistoryStore(tempFolder.newFile("nwp_history.tsv"))
        val coordinator = ImePredictionCoordinator()

        // Commit a token in normal learning mode
        coordinator.recordCommittedToken("秘密", store, canLearnJapanese = true)

        // Switching to incognito / learning disabled must immediately reset the chain
        // and never retain the token in memory for subsequent transitions.
        coordinator.recordCommittedToken("の", store, canLearnJapanese = false)
        coordinator.recordCommittedToken("合言葉", store, canLearnJapanese = false)

        // Returning to normal learning mode: "秘密" or "合言葉" must NOT link to "公開"
        coordinator.recordCommittedToken("公開", store, canLearnJapanese = true)

        assertTrue(store.predict("秘密").isEmpty())
        assertTrue(store.predict("秘密の").isEmpty())
        assertTrue(store.predict("合言葉").isEmpty())

        // Subsequent normal transition after "公開" works normally
        coordinator.recordCommittedToken("情報", store, canLearnJapanese = true)
        assertEquals("情報", store.predict("公開").firstOrNull()?.value)
    }

    @Test
    fun recordCommittedTokenWithEmptyTokenStillResetsChainWhenLearningDisallowed() {
        val store = NextWordHistoryStore(tempFolder.newFile("nwp_history_empty.tsv"))
        val coordinator = ImePredictionCoordinator()

        coordinator.recordCommittedToken("東京", store, canLearnJapanese = true)
        coordinator.recordCommittedToken("", store, canLearnJapanese = false)
        coordinator.recordCommittedToken("駅", store, canLearnJapanese = true)

        assertTrue(store.predict("東京").isEmpty())
    }

    @Test
    fun shouldCollapseExpandedCandidatesOnlyAfterCommitCompletesWithoutPreedit() {
        val coordinator = ImePredictionCoordinator()

        fun snapshot(
            hasPreedit: Boolean,
            committedText: String?,
            isNwpContext: Boolean = false,
        ) = MozcUiSnapshot(
            consumed = true,
            preeditText = if (hasPreedit) "変換中" else null,
            rawPreedit = if (hasPreedit) "変換中" else "",
            hasPreedit = hasPreedit,
            pendingTailAscii = "",
            committedText = committedText,
            deletePrecedingLength = 0,
            candidates = emptyList(),
            focusedCandidateIndex = -1,
            isZeroQuery = !hasPreedit,
            isNwpContext = isNwpContext,
        )

        assertTrue(
            coordinator.shouldCollapseExpandedCandidates(
                snapshot(hasPreedit = false, committedText = "今日", isNwpContext = true),
            ),
        )
        assertTrue(
            coordinator.shouldCollapseExpandedCandidates(
                snapshot(hasPreedit = false, committedText = "です", isNwpContext = true),
            ),
        )
        assertFalse(
            coordinator.shouldCollapseExpandedCandidates(
                snapshot(hasPreedit = true, committedText = null),
            ),
        )
        assertFalse(
            coordinator.shouldCollapseExpandedCandidates(
                snapshot(hasPreedit = true, committedText = "今日"),
            ),
        )
        assertFalse(
            coordinator.shouldCollapseExpandedCandidates(
                snapshot(hasPreedit = false, committedText = null, isNwpContext = true),
            ),
        )
    }
}
