package io.github.suniumion.godanist.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.mozc.UserDictionaryInfo
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import java.io.File

class GodanistBackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeAppContext(
        private val prefsByName: MutableMap<String, MapSharedPreferences> = mutableMapOf(),
    ) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { MapSharedPreferences() }
    }

    private class MapSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int =
            (values[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long =
            (values[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float =
            (values[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) values.clear()
                for ((k, v) in pending) {
                    if (v == null) values.remove(k) else values[k] = v
                }
            }
        }
    }

    @Test
    fun exportsAndRestoresPreferencesDictionariesAndPinnedClipboard() {
        val srcCtx = FakeAppContext()
        val srcPrefs = PreferencesRepository(srcCtx).apply {
            punctuationStyle = PunctuationStyle.COMMA_PERIOD
            symbolSlashStyle = SymbolSlashStyle.SLASH
            keyboardHeightScale = 110
            useHalfWidthSpace = true
        }
        val srcDictFile = File(tempFolder.newFolder("src"), "user_dictionary.db")
        val srcDictStore = UserDictionaryStore(srcDictFile)
        srcDictStore.saveDictionaries(
            listOf(
                UserDictionaryInfo(
                    id = 1L,
                    name = "仕事",
                    enabled = true,
                    entries = listOf(UserDictionaryItem("てすと", "テスト語", PosType.NOUN, "memo")),
                ),
            ),
        )
        val srcClip = ClipboardHistoryStore(MapSharedPreferences()).apply {
            recordingEnabled = true
            record("unpinned-entry")
            record("pinned-entry")
            togglePin(getEntries().first { it.text == "pinned-entry" }.id)
        }

        val json = GodanistBackupManager.exportJson(srcPrefs, srcDictStore, srcClip, nowMs = 12345L)

        val dstCtx = FakeAppContext()
        val dstPrefs = PreferencesRepository(dstCtx)
        val dstDictFile = File(tempFolder.newFolder("dst"), "user_dictionary.db")
        val dstDictStore = UserDictionaryStore(dstDictFile)
        val dstClip = ClipboardHistoryStore(MapSharedPreferences())

        assertTrue(GodanistBackupManager.importJson(json, dstPrefs, dstDictStore, dstClip))
        assertEquals(PunctuationStyle.COMMA_PERIOD, dstPrefs.punctuationStyle)
        assertEquals(SymbolSlashStyle.SLASH, dstPrefs.symbolSlashStyle)
        assertEquals(110, dstPrefs.keyboardHeightScale)
        assertTrue(dstPrefs.useHalfWidthSpace)

        val restoredDicts = dstDictStore.loadDictionaries()
        assertEquals(1, restoredDicts.size)
        assertEquals("仕事", restoredDicts[0].name)
        assertEquals("テスト語", restoredDicts[0].entries[0].word)

        val restoredClips = dstClip.getEntries()
        assertEquals(listOf("pinned-entry"), restoredClips.map { it.text })
        assertTrue(restoredClips[0].pinned)
        assertFalse(GodanistBackupManager.importJson("{invalid", dstPrefs, dstDictStore, dstClip))
    }

    @Test
    fun rejectsMalformedBackupAtomicallyAndIgnoresUnknownOrWrongTypedPrefs() {
        val ctx = FakeAppContext()
        val prefs = PreferencesRepository(ctx).apply {
            keyboardHeightScale = 105
            useHalfWidthSpace = false
        }
        val dictStore = UserDictionaryStore(File(tempFolder.newFolder("atomic"), "user_dictionary.db"))
        val clipStore = ClipboardHistoryStore(MapSharedPreferences())

        // Malformed userDictionaries element (non-object) must not mutate preferences!
        val brokenJson = """
            {
              "version": 1,
              "preferences": {
                "keyboard_height_scale": 120,
                "half_width_space": true
              },
              "userDictionaries": ["not-an-object"]
            }
        """.trimIndent()
        assertFalse(GodanistBackupManager.importJson(brokenJson, prefs, dictStore, clipStore))
        assertEquals(105, prefs.keyboardHeightScale)
        assertFalse(prefs.useHalfWidthSpace)

        // Unknown keys and mismatched types are safely ignored without throwing ClassCastException later
        val dirtyPrefsJson = """
            {
              "version": 1,
              "preferences": {
                "unknown_key": "evil",
                "keyboard_height_scale": "not-an-int",
                "half_width_space": "not-a-bool",
                "punctuation_style": 12345,
                "show_popup": false
              }
            }
        """.trimIndent()
        assertTrue(GodanistBackupManager.importJson(dirtyPrefsJson, prefs, dictStore, clipStore))
        assertEquals(105, prefs.keyboardHeightScale)
        assertFalse(prefs.useHalfWidthSpace)
        assertEquals(PunctuationStyle.TOUTEN_KUTEN, prefs.punctuationStyle)
        assertFalse(prefs.showPopup)
        assertFalse(prefs.prefs.contains("unknown_key"))

        // Version 0 or missing version is rejected
        assertFalse(GodanistBackupManager.importJson("""{"version": 0}""", prefs, dictStore, clipStore))
    }
}
