package io.github.suniumion.godanist.clipboard

import android.content.SharedPreferences
import io.github.suniumion.godanist.settings.ClipboardRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryStoreTest {

    private fun newEnabledStore(
        prefs: InMemorySharedPreferences = InMemorySharedPreferences(),
        maxSize: Int = ClipboardHistoryStore.DEFAULT_MAX_SIZE,
        nowProvider: () -> Long = { System.currentTimeMillis() },
    ): ClipboardHistoryStore = ClipboardHistoryStore(prefs, maxSize = maxSize, nowProvider = nowProvider).apply {
        recordingEnabled = true
    }

    @Test
    fun defaultsToFailClosedUntilExplicitlyEnabled() {
        val store = ClipboardHistoryStore(InMemorySharedPreferences())
        assertFalse(store.recordingEnabled)
        assertFalse(store.record("secret-password"))
        assertTrue(store.getEntries().isEmpty())
        assertEquals(ClipboardRetention.OFF, ClipboardRetention.fromPref(null))
    }

    @Test
    fun recordMaintainsMruDedupAndEscapesSpecialChars() {
        var tick = 1000L
        val store = newEnabledStore(maxSize = 4, nowProvider = { tick++ })

        assertFalse(store.record(""))
        assertFalse(store.record("   "))
        assertTrue(store.getEntries().isEmpty())

        assertTrue(store.record("line1\nline2\t\\end"))
        assertTrue(store.record("second"))
        assertEquals(listOf("second", "line1\nline2\t\\end"), store.getEntries().map { it.text })

        // Re-recording moves existing item to the top without duplicating
        assertTrue(store.record("line1\nline2\t\\end"))
        assertEquals(listOf("line1\nline2\t\\end", "second"), store.getEntries().map { it.text })
    }

    @Test
    fun pinPreservesPriorityAcrossEvictionAndClearUnpinned() {
        var tick = 2000L
        val store = newEnabledStore(maxSize = 3, nowProvider = { tick++ })

        store.record("first")
        store.record("second")
        val firstId = store.getEntries().first { it.text == "first" }.id
        store.togglePin(firstId)

        // Pinned entry moves to top
        assertEquals(listOf("first", "second"), store.getEntries().map { it.text })
        assertTrue(store.getEntries().first().pinned)

        // Adding more items up to and beyond cap keeps pinned item intact
        store.record("third")
        store.record("fourth")
        assertEquals(listOf("first", "fourth", "third"), store.getEntries().map { it.text })

        // clearUnpinned removes non-pinned items only
        store.clearUnpinned()
        assertEquals(listOf("first"), store.getEntries().map { it.text })

        // delete removes even pinned item
        store.delete(firstId)
        assertTrue(store.getEntries().isEmpty())
    }

    @Test
    fun retentionExpiresOldUnpinnedEntriesWhileKeepingPinnedAndRecent() {
        var now = 1_000L
        val store = newEnabledStore(maxSize = 10, nowProvider = { now })

        store.record("pinned-old")
        val pinnedId = store.getEntries().first().id
        store.togglePin(pinnedId)

        now = 2_000L
        store.record("unpinned-old")

        now = 9_000L
        store.record("unpinned-recent")

        now = 10_000L
        store.retentionDurationMs = 5_000L

        assertEquals(listOf("pinned-old", "unpinned-recent"), store.getEntries().map { it.text })

        // Expired entry is purged from persisted storage
        store.retentionDurationMs = null
        assertEquals(listOf("pinned-old", "unpinned-recent"), store.getEntries().map { it.text })
    }

    @Test
    fun minTimestampExpiresEntriesBeforeBootWhileKeepingPinnedAndPostBoot() {
        var now = 1_000L
        val store = newEnabledStore(maxSize = 10, nowProvider = { now })

        store.record("pinned-before-boot")
        store.togglePin(store.getEntries().first().id)

        now = 2_000L
        store.record("unpinned-before-boot")

        now = 5_000L // simulated reboot timestamp
        store.record("unpinned-after-boot")

        now = 6_000L
        store.minTimestampMs = 5_000L
        assertTrue(store.pruneExpired())
        assertEquals(listOf("pinned-before-boot", "unpinned-after-boot"), store.getEntries().map { it.text })
    }

    @Test
    fun offRetentionDisablesSyncAndClearUnpinnedIsIdempotent() {
        var tick = 1000L
        var changeCount = 0
        val store = newEnabledStore(maxSize = 10, nowProvider = { tick++ }).apply {
            onChanged = { changeCount++ }
        }

        assertEquals(ClipboardRetention.OFF, ClipboardRetention.fromPref("off"))
        assertEquals(ClipboardRetention.OFF, ClipboardRetention.fromPref(null))

        store.record("pinned-item")
        store.togglePin(store.getEntries().first().id)
        store.record("unpinned-item")
        changeCount = 0

        store.recordingEnabled = false
        assertFalse(store.syncFromSystemClipboard())
        assertFalse(store.record("should-not-record"))

        store.clearUnpinned()
        assertEquals(listOf("pinned-item"), store.getEntries().map { it.text })
        assertEquals(1, changeCount)

        // Calling clearUnpinned again when no unpinned items exist should be a no-op
        store.clearUnpinned()
        assertEquals(1, changeCount)
    }

    @Test
    fun pinMovesEntryStraightToTopAndUnpinPlacesAfterPinned() {
        var tick = 1000L
        val store = newEnabledStore(maxSize = 10, nowProvider = { tick++ })

        store.record("first")
        store.record("second")
        store.record("third")
        // Unpinned order is MRU: third, second, first
        assertEquals(listOf("third", "second", "first"), store.getEntries().map { it.text })

        val firstId = store.getEntries().first { it.text == "first" }.id
        val thirdId = store.getEntries().first { it.text == "third" }.id

        // Pinning third moves it to top (index 0)
        store.togglePin(thirdId)
        assertEquals(listOf("third", "second", "first"), store.getEntries().map { it.text })

        // Pinning first moves it straight to index 0 ahead of already-pinned third
        store.togglePin(firstId)
        assertEquals(listOf("first", "third", "second"), store.getEntries().map { it.text })

        // Unpinning first places it right after remaining pinned entries
        store.togglePin(firstId)
        assertEquals(listOf("third", "first", "second"), store.getEntries().map { it.text })
    }

    @Test
    fun updateTextUpdatesInPlaceValidatesAndDeduplicates() {
        var tick = 1000L
        val store = newEnabledStore(maxSize = 10, nowProvider = { tick++ })

        store.record("alpha")
        store.record("beta")
        store.record("gamma")
        val alphaId = store.getEntries().first { it.text == "alpha" }.id
        val betaId = store.getEntries().first { it.text == "beta" }.id
        store.togglePin(alphaId)
        // Order: alpha (pinned), gamma, beta

        assertFalse(store.updateText(betaId, "   \n "))
        assertFalse(store.updateText("missing-id", "hello"))

        // Update in place preserves order and pin state
        assertTrue(store.updateText(betaId, "beta-edited"))
        assertEquals(listOf("alpha", "gamma", "beta-edited"), store.getEntries().map { it.text })
        assertTrue(store.updateText(alphaId, "alpha-edited"))
        assertEquals(listOf("alpha-edited", "gamma", "beta-edited"), store.getEntries().map { it.text })
        assertTrue(store.getEntries().first().pinned)

        // Updating gamma to match pinned alpha-edited deduplicates and preserves pinned status
        val gammaId = store.getEntries().first { it.text == "gamma" }.id
        assertTrue(store.updateText(gammaId, "alpha-edited"))
        assertEquals(listOf("alpha-edited", "beta-edited"), store.getEntries().map { it.text })
        assertTrue(store.getEntries().first().pinned)
    }

    @Test
    fun recordExtractsEmbeddedEntitiesAndPreservesPinnedEntities() {
        var tick = 1000L
        val store = newEnabledStore(maxSize = 10, nowProvider = { tick++ })

        // Pre-pin the phone number before copying a longer message containing it
        store.record("090-1234-5678")
        val phoneId = store.getEntries().first().id
        store.togglePin(phoneId)

        val message = "連絡先: https://example.com/info と 090-1234-5678 と info@example.com"
        assertTrue(store.record(message))

        // Pinned phone stays at top with pinned=true (not duplicated); full text comes first among unpinned followed by remaining entities
        val entries = store.getEntries()
        assertEquals(
            listOf("090-1234-5678", message, "https://example.com/info", "info@example.com"),
            entries.map { it.text },
        )
        assertTrue(entries[0].pinned)
        assertFalse(entries[1].pinned)
        assertEquals(4, entries.map { it.id }.toSet().size)

        // Copying a standalone URL does not create duplicate entries
        assertTrue(store.record("https://solo.example.jp"))
        assertEquals(
            listOf("090-1234-5678", "https://solo.example.jp", message, "https://example.com/info", "info@example.com"),
            store.getEntries().map { it.text },
        )
    }

    @Test
    fun onRecordedEmitsFullTextAndExtractedEntities() {
        var tick = 1000L
        val recordedBatches = mutableListOf<List<String>>()
        val store = newEnabledStore(maxSize = 10, nowProvider = { tick++ }).apply {
            onRecorded = { recordedBatches += it }
        }

        val message = "詳細 https://example.com/a 電話 090-1111-2222"
        assertTrue(store.record(message))
        assertEquals(
            listOf(listOf(message, "https://example.com/a", "090-1111-2222")),
            recordedBatches,
        )
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {}
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearRequested) {
                    data.clear()
                }
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }
}
