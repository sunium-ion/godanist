package io.github.suniumion.godanist.settings

import android.os.SystemClock
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore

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
        store: ClipboardHistoryStore,
        bootTimeMs: Long = System.currentTimeMillis() - SystemClock.elapsedRealtime(),
    ) {
        store.retentionDurationMs = durationMs
        store.minTimestampMs = if (this == UNTIL_REBOOT) bootTimeMs else null
    }

    companion object {
        fun fromPref(value: String?): ClipboardRetention =
            entries.firstOrNull { it.prefValue == value } ?: TWENTY_FOUR_HOURS
    }
}

enum class PunctuationStyle(
    val prefValue: String,
    val commaText: String,
    val periodText: String,
) {
    TOUTEN_KUTEN("touten_kuten", "、", "。"),
    TOUTEN_PERIOD("touten_period", "、", "．"),
    COMMA_KUTEN("comma_kuten", "，", "。"),
    COMMA_PERIOD("comma_period", "，", "．");

    companion object {
        fun fromPref(value: String?): PunctuationStyle =
            entries.firstOrNull { it.prefValue == value } ?: TOUTEN_KUTEN
    }
}

enum class SymbolSlashStyle(
    val prefValue: String,
    val symbolText: String,
) {
    MIDDLE_DOT("middle_dot", "・"),
    SLASH("slash", "／");

    companion object {
        fun fromPref(value: String?): SymbolSlashStyle =
            entries.firstOrNull { it.prefValue == value } ?: MIDDLE_DOT
    }
}
