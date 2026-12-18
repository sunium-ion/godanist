package io.github.suniumion.godanist.settings

import io.github.suniumion.godanist.clipboard.ClipboardEntry
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.mozc.UserDictionaryInfo
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryStore
import org.json.JSONArray
import org.json.JSONObject
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType

internal object GodanistBackupManager {
    private const val BACKUP_VERSION = 1

    private val BOOLEAN_PREF_KEYS = setOf(
        PreferencesRepository.KEY_SOUND,
        PreferencesRepository.KEY_VIBRATION,
        PreferencesRepository.KEY_POPUP,
        PreferencesRepository.KEY_FLICK_GUIDE,
        PreferencesRepository.KEY_KEY_BORDERS,
        PreferencesRepository.KEY_QWERTY_NUMBER_ROW,
        PreferencesRepository.KEY_HALF_WIDTH_SPACE,
        PreferencesRepository.KEY_TWO_ROW_CANDIDATES,
        PreferencesRepository.KEY_USER_DICT_ENABLED,
        PreferencesRepository.KEY_LEARNING_ENABLED,
        PreferencesRepository.KEY_OTP_AUTO_FILL,
    )

    private val INT_PREF_KEYS = setOf(
        PreferencesRepository.KEY_ONE_HANDED_SCALE,
        PreferencesRepository.KEY_HEIGHT_SCALE,
        PreferencesRepository.KEY_FLICK_SENSITIVITY,
    )

    private val STRING_PREF_KEYS = setOf(
        PreferencesRepository.KEY_JAPANESE_KEYBOARD,
        PreferencesRepository.KEY_ENGLISH_KEYBOARD,
        PreferencesRepository.KEY_GODAN_LAYOUT_STYLE,
        PreferencesRepository.KEY_THEME_MODE,
        PreferencesRepository.KEY_KEYBOARD_FONT,
        PreferencesRepository.KEY_ONE_HANDED_MODE,
        PreferencesRepository.KEY_LAST_ONE_HANDED_SIDE,
        PreferencesRepository.KEY_CLIPBOARD_RETENTION,
        PreferencesRepository.KEY_PUNCTUATION_STYLE,
        PreferencesRepository.KEY_SYMBOL_SLASH_STYLE,
    )

    private sealed interface PrefEntry {
        val key: String

        data class BoolPref(override val key: String, val value: Boolean) : PrefEntry
        data class IntPref(override val key: String, val value: Int) : PrefEntry
        data class StringPref(override val key: String, val value: String) : PrefEntry
    }

    fun exportJson(
        prefs: PreferencesRepository,
        userDictStore: UserDictionaryStore,
        clipboardStore: ClipboardHistoryStore,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val root = JSONObject()
        root.put("version", BACKUP_VERSION)
        root.put("exportedAtMs", nowMs)

        val prefsJson = JSONObject()
        for ((key, value) in prefs.prefs.all) {
            when {
                key in BOOLEAN_PREF_KEYS && value is Boolean -> prefsJson.put(key, value)
                key in INT_PREF_KEYS && value is Int -> prefsJson.put(key, value)
                key in STRING_PREF_KEYS && value is String -> prefsJson.put(key, value)
            }
        }
        root.put("preferences", prefsJson)

        val dictsArray = JSONArray()
        for (dict in userDictStore.loadDictionaries()) {
            val dictJson = JSONObject()
            dictJson.put("id", dict.id)
            dictJson.put("name", dict.name)
            dictJson.put("enabled", dict.enabled)
            val entriesArray = JSONArray()
            for (entry in dict.entries) {
                entriesArray.put(
                    JSONObject().apply {
                        put("reading", entry.reading)
                        put("word", entry.word)
                        put("pos", entry.pos.name)
                        put("comment", entry.comment)
                    },
                )
            }
            dictJson.put("entries", entriesArray)
            dictsArray.put(dictJson)
        }
        root.put("userDictionaries", dictsArray)

        val pinnedArray = JSONArray()
        for (entry in clipboardStore.getEntries()) {
            if (!entry.pinned) continue
            pinnedArray.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("text", entry.text)
                    put("timestampMs", entry.timestampMs)
                },
            )
        }
        root.put("pinnedClipboard", pinnedArray)

        return root.toString(2)
    }

    fun importJson(
        rawJson: String,
        prefs: PreferencesRepository,
        userDictStore: UserDictionaryStore,
        clipboardStore: ClipboardHistoryStore,
    ): Boolean = runCatching {
        val root = JSONObject(rawJson)
        val version = root.optInt("version", 0)
        if (version < 1) return false

        // Parse and validate all sections before mutating any persisted state (atomic import).
        val parsedPrefs = parsePreferences(root.optJSONObject("preferences"))
        val parsedDictionaries = parseDictionaries(root.optJSONArray("userDictionaries"))
        val parsedPinned = parsePinnedClipboard(root.optJSONArray("pinnedClipboard"))

        if (parsedPrefs != null) {
            val editor = prefs.prefs.edit()
            for (entry in parsedPrefs) {
                when (entry) {
                    is PrefEntry.BoolPref -> editor.putBoolean(entry.key, entry.value)
                    is PrefEntry.IntPref -> editor.putInt(entry.key, entry.value)
                    is PrefEntry.StringPref -> editor.putString(entry.key, entry.value)
                }
            }
            editor.apply()
        }
        if (parsedDictionaries != null) {
            userDictStore.saveDictionaries(parsedDictionaries)
        }
        if (parsedPinned != null) {
            clipboardStore.restorePinnedEntries(parsedPinned)
        }
        true
    }.getOrDefault(false)

    private fun parsePreferences(prefsJson: JSONObject?): List<PrefEntry>? {
        prefsJson ?: return null
        val result = ArrayList<PrefEntry>()
        val keys = prefsJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = prefsJson.opt(key) ?: continue
            when (key) {
                in BOOLEAN_PREF_KEYS -> {
                    if (value is Boolean) result += PrefEntry.BoolPref(key, value)
                }
                in INT_PREF_KEYS -> {
                    if (value is Number) result += PrefEntry.IntPref(key, value.toInt())
                }
                in STRING_PREF_KEYS -> {
                    if (value is String) result += PrefEntry.StringPref(key, value)
                }
            }
        }
        return result
    }

    private fun parseDictionaries(dictsArray: JSONArray?): List<UserDictionaryInfo>? {
        dictsArray ?: return null
        return buildList {
            for (i in 0 until dictsArray.length()) {
                val obj = dictsArray.getJSONObject(i)
                val id = obj.optLong("id", (i + 1).toLong())
                val name = obj.optString("name", "")
                val enabled = obj.optBoolean("enabled", true)
                val entriesArray = obj.optJSONArray("entries")
                val entries = buildList {
                    if (entriesArray != null) {
                        for (j in 0 until entriesArray.length()) {
                            val e = entriesArray.getJSONObject(j)
                            val reading = e.optString("reading", "")
                            val word = e.optString("word", "")
                            if (reading.isBlank() || word.isBlank()) continue
                            val posName = e.optString("pos", PosType.NOUN.name)
                            val pos = runCatching { PosType.valueOf(posName) }.getOrDefault(PosType.NOUN)
                            add(
                                UserDictionaryItem(
                                    reading = reading,
                                    word = word,
                                    pos = pos,
                                    comment = e.optString("comment", ""),
                                ),
                            )
                        }
                    }
                }
                add(UserDictionaryInfo(id = id, name = name, enabled = enabled, entries = entries))
            }
        }
    }

    private fun parsePinnedClipboard(pinnedArray: JSONArray?): List<ClipboardEntry>? {
        pinnedArray ?: return null
        return buildList {
            for (i in 0 until pinnedArray.length()) {
                val obj = pinnedArray.getJSONObject(i)
                val id = obj.optString("id", "")
                val text = obj.optString("text", "")
                val ts = obj.optLong("timestampMs", System.currentTimeMillis())
                if (id.isNotEmpty() && text.isNotBlank()) {
                    add(ClipboardEntry(id = id, text = text, timestampMs = ts, pinned = true))
                }
            }
        }
    }
}
