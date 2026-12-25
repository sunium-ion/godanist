package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NextWordHistoryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun learnsSingleAndTwoTokenTransitionsAndPersistsToDisk() {
        val file = tempFolder.newFile("nwp_history.tsv")
        val now = 1_700_000_000_000L

        val store = NextWordHistoryStore(file)
        store.recordTransition("", "確認", "しました", now)
        store.recordTransition("", "東京", "駅", now)
        store.recordTransition("推し", "の", "ライブ", now)
        store.flushSync()

        // Reload from disk to verify persistence
        val reloaded = NextWordHistoryStore(file)

        val confirmPreds = reloaded.predict("確認", lastToken = "確認", nowMs = now)
        assertEquals("しました", confirmPreds.firstOrNull()?.value)

        val tokyoPreds = reloaded.predict("東京", lastToken = "東京", nowMs = now)
        assertEquals("駅", tokyoPreds.firstOrNull()?.value)

        // 2-token context "推しの" recalls "ライブ", while bare "の" does not leak "ライブ"
        val oshinoPreds = reloaded.predict("今日は推しの", prevToken = "推し", lastToken = "の", nowMs = now)
        assertEquals("ライブ", oshinoPreds.firstOrNull()?.value)

        val bareNoPreds = reloaded.predict("今日の", prevToken = "今日", lastToken = "の", nowMs = now)
        assertFalse(bareNoPreds.any { it.value == "ライブ" })

        // Suffix scan works even without prevToken/lastToken (e.g. cursor tap after reopening app)
        val suffixScan = reloaded.predict("推しの", nowMs = now)
        assertEquals("ライブ", suffixScan.firstOrNull()?.value)
    }

    @Test
    fun ranksByFrequencyAndRecencyAndSupportsDeletionAndClear() {
        val file = tempFolder.newFile("nwp_history_rank.tsv")
        val dayMs = 86_400_000L
        val t0 = 1_700_000_000_000L

        val store = NextWordHistoryStore(file)
        store.recordTransition("", "仕事", "終わり", t0)
        store.recordTransition("", "仕事", "中", t0 + 20 * dayMs)
        store.recordTransition("", "仕事", "中", t0 + 20 * dayMs)

        val ranked = store.predict("仕事", nowMs = t0 + 20 * dayMs)
        assertEquals(listOf("中", "終わり"), ranked.map { it.value })

        store.deleteTransition("仕事", "中")
        val afterDelete = store.predict("仕事", nowMs = t0 + 20 * dayMs)
        assertEquals(listOf("終わり"), afterDelete.map { it.value })

        store.clear()
        assertTrue(store.predict("仕事", nowMs = t0 + 20 * dayMs).isEmpty())
    }

    @Test
    fun retainsUnsavedStateWhenDiskSaveFails() {
        val directoryAsTarget = tempFolder.newFolder("not_a_file")
        val store = NextWordHistoryStore(directoryAsTarget)

        store.recordTransition("", "確認", "しました")
        store.flushSync()

        assertTrue(store.hasUnsavedChanges())
    }
}
