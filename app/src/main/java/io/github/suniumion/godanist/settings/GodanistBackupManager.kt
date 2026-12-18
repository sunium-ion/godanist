package io.github.suniumion.godanist.settings

import android.content.SharedPreferences
import android.util.Log
import io.github.suniumion.godanist.clipboard.ClipboardEntry
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.mozc.UserDictionaryInfo
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryStore
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType

internal object GodanistBackupManager {
    private const val TAG = "GodanistBackupManager"
    private const val BACKUP_VERSION = 1
    private const val MAX_CLIPBOARD_ID_CHARS = 256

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

    private val INT_PREF_RANGES: Map<String, IntRange> = mapOf(
        PreferencesRepository.KEY_ONE_HANDED_SCALE to 75..92,
        PreferencesRepository.KEY_HEIGHT_SCALE to 85..120,
        PreferencesRepository.KEY_FLICK_SENSITIVITY to 60..170,
    )

    private val STRING_PREF_ALLOWED_VALUES: Map<String, Set<String>> = mapOf(
        PreferencesRepository.KEY_JAPANESE_KEYBOARD to JapaneseKeyboardMode.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_ENGLISH_KEYBOARD to EnglishKeyboardMode.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_GODAN_LAYOUT_STYLE to setOf("original", "plus"),
        PreferencesRepository.KEY_THEME_MODE to ThemeMode.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_KEYBOARD_FONT to KeyboardFont.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_ONE_HANDED_MODE to OneHandedMode.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_LAST_ONE_HANDED_SIDE to setOf(
            OneHandedMode.LEFT.prefValue,
            OneHandedMode.RIGHT.prefValue,
        ),
        PreferencesRepository.KEY_CLIPBOARD_RETENTION to ClipboardRetention.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_PUNCTUATION_STYLE to PunctuationStyle.entries.mapTo(LinkedHashSet()) { it.prefValue },
        PreferencesRepository.KEY_SYMBOL_SLASH_STYLE to SymbolSlashStyle.entries.mapTo(LinkedHashSet()) { it.prefValue },
    )

    private val KNOWN_POS_TYPES: Map<String, PosType> =
        PosType.entries.filter { it != PosType.NO_POS }.associateBy { it.name }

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
                key in INT_PREF_RANGES && value is Int && value in INT_PREF_RANGES.getValue(key) ->
                    prefsJson.put(key, value)
                key in STRING_PREF_ALLOWED_VALUES &&
                    value is String &&
                    value in STRING_PREF_ALLOWED_VALUES.getValue(key) ->
                    prefsJson.put(key, value)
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
        val version = toExactIntOrNull(root.opt("version")) ?: return false
        if (version !in 1..BACKUP_VERSION) {
            Log.w(TAG, "Unsupported backup version: $version")
            return false
        }

        // Parse and validate all sections before mutating any persisted state.
        val prefsObj = if (root.has("preferences") && !root.isNull("preferences")) {
            root.getJSONObject("preferences")
        } else {
            null
        }
        val dictsArr = if (root.has("userDictionaries") && !root.isNull("userDictionaries")) {
            root.getJSONArray("userDictionaries")
        } else {
            null
        }
        val pinnedArr = if (root.has("pinnedClipboard") && !root.isNull("pinnedClipboard")) {
            root.getJSONArray("pinnedClipboard")
        } else {
            null
        }

        val parsedPrefs = parsePreferences(prefsObj)
        val parsedDictionaries = parseDictionaries(dictsArr)
        val parsedPinned = parsePinnedClipboard(pinnedArr)

        val prevPrefsSnapshot = HashMap(prefs.prefs.all)
        val prevDictSnapshot = userDictStore.captureSnapshot()
        val prevClipSnapshot = clipboardStore.captureSnapshot()

        try {
            if (parsedPrefs != null) {
                val editor = prefs.prefs.edit()
                for (entry in parsedPrefs) {
                    when (entry) {
                        is PrefEntry.BoolPref -> editor.putBoolean(entry.key, entry.value)
                        is PrefEntry.IntPref -> editor.putInt(entry.key, entry.value)
                        is PrefEntry.StringPref -> editor.putString(entry.key, entry.value)
                    }
                }
                check(editor.commit()) { "Failed to commit imported preferences" }
            }
            if (parsedDictionaries != null) {
                userDictStore.saveDictionaries(parsedDictionaries)
            }
            if (parsedPinned != null) {
                clipboardStore.restorePinnedEntries(parsedPinned)
            }
        } catch (t: Throwable) {
            runCatching { clipboardStore.restoreSnapshot(prevClipSnapshot) }
                .onFailure { Log.w(TAG, "Rollback of clipboard store failed (${it.javaClass.simpleName})") }
            runCatching { userDictStore.restoreSnapshot(prevDictSnapshot) }
                .onFailure { Log.w(TAG, "Rollback of user dictionary store failed", it) }
            runCatching { restorePreferencesSnapshot(prefs.prefs, prevPrefsSnapshot) }
                .onFailure { Log.w(TAG, "Rollback of preferences failed", it) }
            throw t
        }
        true
    }.onFailure { err ->
        // Avoid logging JSONException.message directly, as org.json.JSONTokener embeds the raw JSON payload.
        if (err is JSONException) {
            Log.w(TAG, "Failed to import backup JSON: malformed JSON (${err.javaClass.simpleName})")
        } else {
            Log.w(TAG, "Failed to import backup JSON (${err.javaClass.simpleName}): ${err.message}")
        }
    }.getOrDefault(false)

    private fun parsePreferences(prefsJson: JSONObject?): List<PrefEntry>? {
        prefsJson ?: return null
        val result = ArrayList<PrefEntry>()
        val keys = prefsJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (prefsJson.isNull(key)) continue
            val value = prefsJson.opt(key) ?: continue
            when {
                key in BOOLEAN_PREF_KEYS -> {
                    if (value is Boolean) {
                        result += PrefEntry.BoolPref(key, value)
                    } else {
                        Log.w(TAG, "Ignoring non-boolean preference value for key=$key")
                    }
                }
                key in INT_PREF_RANGES -> {
                    val range = INT_PREF_RANGES.getValue(key)
                    val intVal = toExactIntOrNull(value)
                    if (intVal != null && intVal in range) {
                        result += PrefEntry.IntPref(key, intVal)
                    } else {
                        Log.w(TAG, "Ignoring out-of-range or non-integer preference value for key=$key")
                    }
                }
                key in STRING_PREF_ALLOWED_VALUES -> {
                    val allowed = STRING_PREF_ALLOWED_VALUES.getValue(key)
                    if (value is String && value in allowed) {
                        result += PrefEntry.StringPref(key, value)
                    } else {
                        Log.w(TAG, "Ignoring unknown enum preference value for key=$key")
                    }
                }
            }
        }
        return result
    }

    private fun parseDictionaries(dictsArray: JSONArray?): List<UserDictionaryInfo>? {
        dictsArray ?: return null
        val seenIds = HashSet<Long>()
        return buildList {
            for (i in 0 until dictsArray.length()) {
                val obj = dictsArray.getJSONObject(i)
                val id = if (obj.has("id") && !obj.isNull("id")) {
                    toExactLongOrNull(obj.get("id"))
                        ?: throw IllegalArgumentException("Dictionary id must be an integer")
                } else {
                    (i + 1).toLong()
                }
                require(id > 0L) { "Dictionary id must be positive" }
                require(seenIds.add(id)) { "Duplicate dictionary id" }

                val name = if (obj.has("name") && !obj.isNull("name")) {
                    obj.get("name") as? String
                        ?: throw IllegalArgumentException("Dictionary name must be a string")
                } else {
                    ""
                }
                val enabled = if (obj.has("enabled") && !obj.isNull("enabled")) {
                    obj.get("enabled") as? Boolean
                        ?: throw IllegalArgumentException("Dictionary enabled must be a boolean")
                } else {
                    true
                }
                val entriesArray = if (obj.has("entries") && !obj.isNull("entries")) {
                    obj.getJSONArray("entries")
                } else {
                    null
                }
                val entries = buildList {
                    if (entriesArray != null) {
                        for (j in 0 until entriesArray.length()) {
                            val e = entriesArray.getJSONObject(j)
                            val reading = if (e.has("reading") && !e.isNull("reading")) {
                                e.get("reading") as? String
                                    ?: throw IllegalArgumentException("Entry reading must be a string")
                            } else {
                                ""
                            }
                            val word = if (e.has("word") && !e.isNull("word")) {
                                e.get("word") as? String
                                    ?: throw IllegalArgumentException("Entry word must be a string")
                            } else {
                                ""
                            }
                            if (reading.isBlank() || word.isBlank()) continue

                            val pos = if (e.has("pos") && !e.isNull("pos")) {
                                val posName = e.get("pos") as? String
                                    ?: throw IllegalArgumentException("Entry pos must be a string")
                                KNOWN_POS_TYPES[posName]
                                    ?: throw IllegalArgumentException("Unknown dictionary PosType")
                            } else {
                                PosType.NOUN
                            }
                            val comment = if (e.has("comment") && !e.isNull("comment")) {
                                e.get("comment") as? String
                                    ?: throw IllegalArgumentException("Entry comment must be a string")
                            } else {
                                ""
                            }
                            add(
                                UserDictionaryItem(
                                    reading = reading,
                                    word = word,
                                    pos = pos,
                                    comment = comment,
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
                val id = if (obj.has("id") && !obj.isNull("id")) {
                    obj.get("id") as? String
                        ?: throw IllegalArgumentException("Clipboard id must be a string")
                } else {
                    ""
                }
                val text = if (obj.has("text") && !obj.isNull("text")) {
                    obj.get("text") as? String
                        ?: throw IllegalArgumentException("Clipboard text must be a string")
                } else {
                    ""
                }
                val ts = if (obj.has("timestampMs") && !obj.isNull("timestampMs")) {
                    val parsedTs = toExactLongOrNull(obj.get("timestampMs"))
                        ?: throw IllegalArgumentException("Clipboard timestampMs must be an integer")
                    require(parsedTs >= 0L) { "Clipboard timestampMs must be non-negative" }
                    parsedTs
                } else {
                    System.currentTimeMillis()
                }
                if (id.isNotEmpty() && id.length <= MAX_CLIPBOARD_ID_CHARS && text.isNotBlank()) {
                    add(ClipboardEntry(id = id, text = text, timestampMs = ts, pinned = true))
                }
            }
        }
    }

    private fun toExactIntOrNull(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) value.toInt() else null
        is Short -> value.toInt()
        is Byte -> value.toInt()
        else -> null
    }

    private fun toExactLongOrNull(value: Any?): Long? = when (value) {
        is Long -> value
        is Int -> value.toLong()
        is Short -> value.toLong()
        is Byte -> value.toLong()
        else -> null
    }

    private fun restorePreferencesSnapshot(
        sharedPrefs: SharedPreferences,
        snapshot: Map<String, Any?>,
    ) {
        val editor = sharedPrefs.edit().clear()
        for ((key, value) in snapshot) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        check(editor.commit()) { "Failed to restore preferences snapshot" }
    }
}
