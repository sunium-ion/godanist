package io.github.suniumion.godanist.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.keyboard.godan.GodanLayoutStyle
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

    private open class MapSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()
        var failNextCommit: Boolean = false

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
                if (failNextCommit) {
                    failNextCommit = false
                    return false
                }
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

        // Version 0, unsupported future version, or wrong-typed section is rejected
        assertFalse(GodanistBackupManager.importJson("""{"version": 0}""", prefs, dictStore, clipStore))
        assertFalse(GodanistBackupManager.importJson("""{"version": 99}""", prefs, dictStore, clipStore))
        assertFalse(GodanistBackupManager.importJson("""{"version": 1, "preferences": []}""", prefs, dictStore, clipStore))
    }

    @Test
    fun validatesNumericRangesAndKnownEnumValuesStrict() {
        val ctx = FakeAppContext()
        val prefs = PreferencesRepository(ctx).apply {
            oneHandedScale = 84
            keyboardHeightScale = 100
            flickSensitivity = 100
            themeMode = ThemeMode.DARK
            clipboardRetention = ClipboardRetention.OFF
            godanLayoutStyle = GodanLayoutStyle.PLUS
        }
        val dictStore = UserDictionaryStore(File(tempFolder.newFolder("validate"), "user_dictionary.db"))
        val clipStore = ClipboardHistoryStore(MapSharedPreferences())

        // Out-of-range ints, fractional numbers, overflow longs, and unknown enum values must NOT enter SharedPreferences
        val outOfRangeAndUnknownEnumJson = """
            {
              "version": 1,
              "preferences": {
                "one_handed_scale": 74,
                "keyboard_height_scale": 121,
                "flick_sensitivity": 9999999999999,
                "theme_mode": "neon_hack",
                "clipboard_retention": "forever_and_ever",
                "last_one_handed_side": "off",
                "godan_layout_style": "unknown_layout",
                "japanese_keyboard": "japanese_flick"
              }
            }
        """.trimIndent()
        assertTrue(GodanistBackupManager.importJson(outOfRangeAndUnknownEnumJson, prefs, dictStore, clipStore))
        assertEquals(84, prefs.prefs.getInt(PreferencesRepository.KEY_ONE_HANDED_SCALE, -1))
        assertEquals(100, prefs.prefs.getInt(PreferencesRepository.KEY_HEIGHT_SCALE, -1))
        assertEquals(100, prefs.prefs.getInt(PreferencesRepository.KEY_FLICK_SENSITIVITY, -1))
        assertEquals(ThemeMode.DARK.prefValue, prefs.prefs.getString(PreferencesRepository.KEY_THEME_MODE, null))
        assertEquals(ClipboardRetention.OFF.prefValue, prefs.prefs.getString(PreferencesRepository.KEY_CLIPBOARD_RETENTION, null))
        assertFalse(prefs.prefs.contains(PreferencesRepository.KEY_LAST_ONE_HANDED_SIDE))
        assertEquals("plus", prefs.prefs.getString(PreferencesRepository.KEY_GODAN_LAYOUT_STYLE, null))
        assertEquals(JapaneseKeyboardMode.JAPANESE_FLICK, prefs.japaneseKeyboard)

        // Valid boundary ints and valid enums succeed
        val validBoundaryJson = """
            {
              "version": 1,
              "preferences": {
                "one_handed_scale": 75,
                "keyboard_height_scale": 120,
                "flick_sensitivity": 60,
                "godan_layout_style": "original",
                "last_one_handed_side": "left",
                "clipboard_retention": "24h"
              }
            }
        """.trimIndent()
        assertTrue(GodanistBackupManager.importJson(validBoundaryJson, prefs, dictStore, clipStore))
        assertEquals(75, prefs.oneHandedScale)
        assertEquals(120, prefs.keyboardHeightScale)
        assertEquals(60, prefs.flickSensitivity)
        assertEquals(GodanLayoutStyle.ORIGINAL, prefs.godanLayoutStyle)
        assertEquals(OneHandedMode.LEFT, prefs.lastOneHandedSide)
        assertEquals(ClipboardRetention.TWENTY_FOUR_HOURS, prefs.clipboardRetention)

        // Unknown PosType, NO_POS, non-positive dictionary id, and negative clipboard timestamp are rejected
        val badPosJson = """
            {
              "version": 1,
              "userDictionaries": [
                {"id": 1, "name": "d", "enabled": true, "entries": [{"reading": "あ", "word": "亜", "pos": "UNKNOWN_POS"}]}
              ]
            }
        """.trimIndent()
        assertFalse(GodanistBackupManager.importJson(badPosJson, prefs, dictStore, clipStore))

        val noPosJson = """
            {
              "version": 1,
              "userDictionaries": [
                {"id": 1, "name": "d", "enabled": true, "entries": [{"reading": "あ", "word": "亜", "pos": "NO_POS"}]}
              ]
            }
        """.trimIndent()
        assertFalse(GodanistBackupManager.importJson(noPosJson, prefs, dictStore, clipStore))

        val badDictIdJson = """
            {
              "version": 1,
              "userDictionaries": [
                {"id": 0, "name": "d", "enabled": true, "entries": []}
              ]
            }
        """.trimIndent()
        assertFalse(GodanistBackupManager.importJson(badDictIdJson, prefs, dictStore, clipStore))

        val negativeTimestampJson = """
            {
              "version": 1,
              "pinnedClipboard": [
                {"id": "clip-1", "text": "hello", "timestampMs": -1}
              ]
            }
        """.trimIndent()
        assertFalse(GodanistBackupManager.importJson(negativeTimestampJson, prefs, dictStore, clipStore))
    }

    @Test
    fun rollsBackPreferencesAndDictionariesOnMidImportFailure() {
        val ctx = FakeAppContext()
        val prefs = PreferencesRepository(ctx).apply {
            keyboardHeightScale = 95
            punctuationStyle = PunctuationStyle.TOUTEN_PERIOD
            showPopup = true
        }
        val dictDir = tempFolder.newFolder("rollback")
        val dictFile = File(dictDir, "user_dictionary.db")
        val dictStore = UserDictionaryStore(dictFile).apply {
            saveDictionaries(
                listOf(
                    UserDictionaryInfo(
                        id = 1L,
                        name = "既存辞書",
                        enabled = true,
                        entries = listOf(UserDictionaryItem("もと", "元の単語", PosType.NOUN, "")),
                    ),
                ),
            )
        }
        val clipPrefs = MapSharedPreferences()
        val clipStore = ClipboardHistoryStore(clipPrefs).apply {
            recordingEnabled = true
            record("existing-pinned")
            togglePin(getEntries().first().id)
        }

        val incomingJson = """
            {
              "version": 1,
              "preferences": {
                "keyboard_height_scale": 118,
                "punctuation_style": "comma_period",
                "show_popup": false
              },
              "userDictionaries": [
                {
                  "id": 2,
                  "name": "新辞書",
                  "enabled": true,
                  "entries": [
                    {"reading": "しん", "word": "新単語", "pos": "PROPER_NOUN", "comment": ""}
                  ]
                }
              ],
              "pinnedClipboard": [
                {"id": "new-pin-1", "text": "incoming-pinned", "timestampMs": 50000}
              ]
            }
        """.trimIndent()

        // 1. Fail at the last step (clipboard commit fails after prefs & dictionaries already wrote)
        clipPrefs.failNextCommit = true
        assertFalse(GodanistBackupManager.importJson(incomingJson, prefs, dictStore, clipStore))

        // Verify ALL three stores rolled back to their exact pre-import state
        assertEquals(95, prefs.keyboardHeightScale)
        assertEquals(PunctuationStyle.TOUTEN_PERIOD, prefs.punctuationStyle)
        assertTrue(prefs.showPopup)

        val dictsAfterClipFailure = dictStore.loadDictionaries()
        assertEquals(1, dictsAfterClipFailure.size)
        assertEquals("既存辞書", dictsAfterClipFailure[0].name)
        assertEquals("元の単語", dictsAfterClipFailure[0].entries[0].word)

        assertEquals(listOf("existing-pinned"), clipStore.getEntries().map { it.text })

        // 2. Fail mid-way in userDictStore.saveDictionaries (storageFile blocked by a non-empty directory)
        dictFile.delete()
        dictFile.mkdirs()
        File(dictFile, "blocker").writeText("block")

        assertFalse(GodanistBackupManager.importJson(incomingJson, prefs, dictStore, clipStore))

        // Unblock storageFile and verify masterDbFile/metaFile and prefs were rolled back cleanly
        File(dictFile, "blocker").delete()
        dictFile.delete()

        assertEquals(95, prefs.keyboardHeightScale)
        assertEquals(PunctuationStyle.TOUTEN_PERIOD, prefs.punctuationStyle)
        assertTrue(prefs.showPopup)

        val dictsAfterDictFailure = dictStore.loadDictionaries()
        assertEquals(1, dictsAfterDictFailure.size)
        assertEquals("既存辞書", dictsAfterDictFailure[0].name)
        assertEquals("元の単語", dictsAfterDictFailure[0].entries[0].word)
        assertEquals(listOf("existing-pinned"), clipStore.getEntries().map { it.text })
    }
}
