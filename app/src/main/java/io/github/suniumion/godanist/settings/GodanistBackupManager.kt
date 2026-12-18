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

    private val INT_PREF_KEYS = setOf(
        PreferencesRepository.KEY_ONE_HANDED_SCALE,
        PreferencesRepository.KEY_HEIGHT_SCALE,
        PreferencesRepository.KEY_FLICK_SENSITIVITY,
    )

    private val LONG_PREF_KEYS = setOf(
        PreferencesRepository.KEY_LEARNING_CLEARED_AT,
    )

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
            if (key == PreferencesRepository.KEY_LEARNING_CLEARED_AT) continue
            when (value) {
                is Boolean, is Int, is Long, is String -> prefsJson.put(key, value)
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

        val prefsJson = root.optJSONObject("preferences")
        if (prefsJson != null) {
            val editor = prefs.prefs.edit()
            val keys = prefsJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key == PreferencesRepository.KEY_LEARNING_CLEARED_AT) continue
                val value = prefsJson.opt(key) ?: continue
                when {
                    value is Boolean -> editor.putBoolean(key, value)
                    key in INT_PREF_KEYS && value is Number -> editor.putInt(key, value.toInt())
                    key in LONG_PREF_KEYS && value is Number -> editor.putLong(key, value.toLong())
                    value is Int -> editor.putInt(key, value)
                    value is Long -> editor.putLong(key, value)
                    value is String -> editor.putString(key, value)
                }
            }
            editor.apply()
        }

        val dictsArray = root.optJSONArray("userDictionaries")
        if (dictsArray != null) {
            val dictionaries = buildList {
                for (i in 0 until dictsArray.length()) {
                    val obj = dictsArray.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", (i + 1).toLong())
                    val name = obj.optString("name", "")
                    val enabled = obj.optBoolean("enabled", true)
                    val entriesArray = obj.optJSONArray("entries")
                    val entries = buildList {
                        if (entriesArray != null) {
                            for (j in 0 until entriesArray.length()) {
                                val e = entriesArray.optJSONObject(j) ?: continue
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
            userDictStore.saveDictionaries(dictionaries)
        }

        val pinnedArray = root.optJSONArray("pinnedClipboard")
        if (pinnedArray != null) {
            val pinned = buildList {
                for (i in 0 until pinnedArray.length()) {
                    val obj = pinnedArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    val text = obj.optString("text", "")
                    val ts = obj.optLong("timestampMs", System.currentTimeMillis())
                    if (id.isNotEmpty() && text.isNotBlank()) {
                        add(ClipboardEntry(id = id, text = text, timestampMs = ts, pinned = true))
                    }
                }
            }
            clipboardStore.restorePinnedEntries(pinned)
        }
        true
    }.getOrDefault(false)
}
