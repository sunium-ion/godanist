package io.github.suniumion.godanist.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.suniumion.godanist.godan.GodanLayoutStyle

enum class JapaneseKeyboardMode(val prefValue: String) {
    GODAN("godan"),
    JAPANESE_FLICK("japanese_flick"),
    ROMAJI_QWERTY("romaji_qwerty");

    companion object {
        fun fromPref(value: String?): JapaneseKeyboardMode =
            entries.firstOrNull { it.prefValue == value } ?: GODAN
    }
}

enum class EnglishKeyboardMode(val prefValue: String) {
    QWERTY("qwerty"),
    FLICK_12KEY("flick_12key");

    companion object {
        fun fromPref(value: String?): EnglishKeyboardMode =
            entries.firstOrNull { it.prefValue == value } ?: QWERTY
    }
}

enum class ThemeMode(val prefValue: String) {
    DYNAMIC("dynamic"),
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPref(value: String?): ThemeMode =
            entries.firstOrNull { it.prefValue == value } ?: DYNAMIC
    }
}

enum class OneHandedMode(val prefValue: String) {
    OFF("off"),
    LEFT("left"),
    RIGHT("right");

    companion object {
        fun fromPref(value: String?): OneHandedMode =
            entries.firstOrNull { it.prefValue == value } ?: OFF
    }
}

enum class KeyboardFont(val prefValue: String) {
    SYSTEM("system"),
    INTER("inter");

    companion object {
        fun fromPref(value: String?): KeyboardFont =
            entries.firstOrNull { it.prefValue == value } ?: INTER
    }
}

enum class ClipboardRetention(val prefValue: String, val durationMs: Long?) {
    OFF("off", null),
    ONE_HOUR("1h", 60L * 60L * 1000L),
    THREE_HOURS("3h", 3L * 60L * 60L * 1000L),
    TWENTY_FOUR_HOURS("24h", 24L * 60L * 60L * 1000L),
    THREE_DAYS("3d", 3L * 24L * 60L * 60L * 1000L),
    SEVEN_DAYS("7d", 7L * 24L * 60L * 60L * 1000L),
    UNTIL_REBOOT("reboot", null),
    UNLIMITED("unlimited", null);

    fun applyTo(
        store: io.github.suniumion.godanist.keyboard.ClipboardHistoryStore,
        bootTimeMs: Long = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime(),
    ) {
        store.retentionDurationMs = durationMs
        store.minTimestampMs = if (this == UNTIL_REBOOT) bootTimeMs else null
    }

    companion object {
        fun fromPref(value: String?): ClipboardRetention =
            entries.firstOrNull { it.prefValue == value } ?: TWENTY_FOUR_HOURS
    }
}

class PreferencesRepository(context: Context) {
    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var japaneseKeyboard: JapaneseKeyboardMode
        get() = JapaneseKeyboardMode.fromPref(prefs.getString(KEY_JAPANESE_KEYBOARD, null))
        set(value) = prefs.edit().putString(KEY_JAPANESE_KEYBOARD, value.prefValue).apply()

    var englishKeyboard: EnglishKeyboardMode
        get() = EnglishKeyboardMode.fromPref(prefs.getString(KEY_ENGLISH_KEYBOARD, null))
        set(value) = prefs.edit().putString(KEY_ENGLISH_KEYBOARD, value.prefValue).apply()

    var godanLayoutStyle: GodanLayoutStyle
        get() = when (prefs.getString(KEY_GODAN_LAYOUT_STYLE, null)) {
            "original" -> GodanLayoutStyle.ORIGINAL
            else -> GodanLayoutStyle.PLUS
        }
        set(value) = prefs.edit().putString(
            KEY_GODAN_LAYOUT_STYLE,
            if (value == GodanLayoutStyle.ORIGINAL) "original" else "plus",
        ).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromPref(prefs.getString(KEY_THEME_MODE, null))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.prefValue).apply()

    var keyboardFont: KeyboardFont
        get() = KeyboardFont.fromPref(prefs.getString(KEY_KEYBOARD_FONT, null))
        set(value) = prefs.edit().putString(KEY_KEYBOARD_FONT, value.prefValue).apply()

    var oneHandedMode: OneHandedMode
        get() = OneHandedMode.fromPref(prefs.getString(KEY_ONE_HANDED_MODE, null))
        set(value) {
            prefs.edit().apply {
                putString(KEY_ONE_HANDED_MODE, value.prefValue)
                if (value == OneHandedMode.LEFT || value == OneHandedMode.RIGHT) {
                    putString(KEY_LAST_ONE_HANDED_SIDE, value.prefValue)
                }
            }.apply()
        }

    var lastOneHandedSide: OneHandedMode
        get() = when (prefs.getString(KEY_LAST_ONE_HANDED_SIDE, null)) {
            OneHandedMode.LEFT.prefValue -> OneHandedMode.LEFT
            else -> OneHandedMode.RIGHT
        }
        set(value) {
            if (value == OneHandedMode.LEFT || value == OneHandedMode.RIGHT) {
                prefs.edit().putString(KEY_LAST_ONE_HANDED_SIDE, value.prefValue).apply()
            }
        }

    var oneHandedScale: Int
        get() = prefs.getInt(KEY_ONE_HANDED_SCALE, 84).coerceIn(75, 92)
        set(value) = prefs.edit().putInt(KEY_ONE_HANDED_SCALE, value.coerceIn(75, 92)).apply()

    fun cycleOneHandedScale(): Int {
        val current = oneHandedScale
        val next = ONE_HANDED_SCALE_STEPS.firstOrNull { it > current } ?: ONE_HANDED_SCALE_STEPS.first()
        oneHandedScale = next
        return next
    }

    var keySoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND, false)
        set(value) = prefs.edit().putBoolean(KEY_SOUND, value).apply()

    var vibrationEnabled: Boolean
        get() = prefs.getBoolean(KEY_VIBRATION, true)
        set(value) = prefs.edit().putBoolean(KEY_VIBRATION, value).apply()

    var showPopup: Boolean
        get() = prefs.getBoolean(KEY_POPUP, true)
        set(value) = prefs.edit().putBoolean(KEY_POPUP, value).apply()

    var showFlickGuide: Boolean
        get() = prefs.getBoolean(KEY_FLICK_GUIDE, true)
        set(value) = prefs.edit().putBoolean(KEY_FLICK_GUIDE, value).apply()

    var showKeyBorders: Boolean
        get() = prefs.getBoolean(KEY_KEY_BORDERS, false)
        set(value) = prefs.edit().putBoolean(KEY_KEY_BORDERS, value).apply()

    var showQwertyNumberRow: Boolean
        get() = prefs.getBoolean(KEY_QWERTY_NUMBER_ROW, false)
        set(value) = prefs.edit().putBoolean(KEY_QWERTY_NUMBER_ROW, value).apply()

    var useHalfWidthSpace: Boolean
        get() = prefs.getBoolean(KEY_HALF_WIDTH_SPACE, false)
        set(value) = prefs.edit().putBoolean(KEY_HALF_WIDTH_SPACE, value).apply()

    var twoRowCandidates: Boolean
        get() = prefs.getBoolean(KEY_TWO_ROW_CANDIDATES, true)
        set(value) = prefs.edit().putBoolean(KEY_TWO_ROW_CANDIDATES, value).apply()

    var keyboardHeightScale: Int
        get() = prefs.getInt(KEY_HEIGHT_SCALE, 100).coerceIn(85, 120)
        set(value) = prefs.edit().putInt(KEY_HEIGHT_SCALE, value.coerceIn(85, 120)).apply()

    var flickSensitivity: Int
        get() = prefs.getInt(KEY_FLICK_SENSITIVITY, 100).coerceIn(60, 170)
        set(value) = prefs.edit().putInt(KEY_FLICK_SENSITIVITY, value.coerceIn(60, 170)).apply()

    var userDictionaryEnabled: Boolean
        get() = prefs.getBoolean(KEY_USER_DICT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_USER_DICT_ENABLED, value).apply()

    var learningEnabled: Boolean
        get() = prefs.getBoolean(KEY_LEARNING_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LEARNING_ENABLED, value).apply()

    var otpAutoFillEnabled: Boolean
        get() = prefs.getBoolean(KEY_OTP_AUTO_FILL, true)
        set(value) = prefs.edit().putBoolean(KEY_OTP_AUTO_FILL, value).apply()

    var clipboardRetention: ClipboardRetention
        get() = ClipboardRetention.fromPref(prefs.getString(KEY_CLIPBOARD_RETENTION, null))
        set(value) = prefs.edit().putString(KEY_CLIPBOARD_RETENTION, value.prefValue).apply()

    var learningClearedAt: Long
        get() = prefs.getLong(KEY_LEARNING_CLEARED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LEARNING_CLEARED_AT, value).apply()

    companion object {
        private const val PREFS_NAME = "godanist_prefs"
        const val KEY_JAPANESE_KEYBOARD = "japanese_keyboard"
        const val KEY_ENGLISH_KEYBOARD = "english_keyboard"
        const val KEY_GODAN_LAYOUT_STYLE = "godan_layout_style"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_KEYBOARD_FONT = "keyboard_font"
        const val KEY_ONE_HANDED_MODE = "one_handed_mode"
        const val KEY_LAST_ONE_HANDED_SIDE = "last_one_handed_side"
        const val KEY_ONE_HANDED_SCALE = "one_handed_scale"
        val ONE_HANDED_SCALE_STEPS = intArrayOf(78, 84, 90)
        const val KEY_SOUND = "key_sound"
        const val KEY_VIBRATION = "key_vibration"
        const val KEY_POPUP = "show_popup"
        const val KEY_FLICK_GUIDE = "show_flick_guide"
        const val KEY_KEY_BORDERS = "show_key_borders"
        const val KEY_QWERTY_NUMBER_ROW = "qwerty_number_row"
        const val KEY_HALF_WIDTH_SPACE = "half_width_space"
        const val KEY_TWO_ROW_CANDIDATES = "two_row_candidates"
        const val KEY_HEIGHT_SCALE = "keyboard_height_scale"
        const val KEY_FLICK_SENSITIVITY = "flick_sensitivity"
        const val KEY_USER_DICT_ENABLED = "user_dictionary_enabled"
        const val KEY_LEARNING_ENABLED = "learning_enabled"
        const val KEY_OTP_AUTO_FILL = "otp_auto_fill_enabled"
        const val KEY_CLIPBOARD_RETENTION = "clipboard_retention"
        const val KEY_LEARNING_CLEARED_AT = "learning_cleared_at"
    }
}
