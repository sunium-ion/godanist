package io.github.suniumion.godanist.theme

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.inputmethod.EditorInfo
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

enum class EnterAction {
    NEWLINE,
    SEARCH,
    SEND,
    NEXT,
    DONE,
    GO;

    companion object {
        fun fromEditorInfo(info: EditorInfo?): EnterAction {
            if (info == null) return NEWLINE
            val isMultiLine = (info.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
            if (isMultiLine) return NEWLINE
            return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_SEARCH -> SEARCH
                EditorInfo.IME_ACTION_SEND -> SEND
                EditorInfo.IME_ACTION_NEXT -> NEXT
                EditorInfo.IME_ACTION_DONE -> DONE
                EditorInfo.IME_ACTION_GO -> GO
                else -> NEWLINE
            }
        }
    }
}

/**
 * Canonical Gboard Light / Dark / Material You Dynamic palette shared across
 * Godan, QWERTY, Symbol, CandidateBar, and Settings previews.
 */
object GboardDefaultPalette {
    data class Palette(
        @param:ColorInt val background: Int,
        @param:ColorInt val key: Int,
        @param:ColorInt val keyPressed: Int,
        @param:ColorInt val specialKey: Int,
        @param:ColorInt val specialKeyPressed: Int,
        @param:ColorInt val enterKey: Int,
        @param:ColorInt val enterKeyPressed: Int,
        @param:ColorInt val vowelKey: Int,
        @param:ColorInt val text: Int,
        @param:ColorInt val subText: Int,
        @param:ColorInt val enterText: Int,
        @param:ColorInt val accent: Int,
        @param:ColorInt val candidateHighlight: Int,
        @param:ColorInt val candidateDivider: Int,
        @param:ColorInt val toolbarIcon: Int,
        @param:ColorInt val popupSurface: Int,
        @param:ColorInt val keyShadow: Int,
    )

    val light = Palette(
        background = 0xFFECEFF4.toInt(),
        key = Color.WHITE,
        keyPressed = 0xFFE0E6F0.toInt(),
        specialKey = 0xFFD6DEE9.toInt(),
        specialKeyPressed = 0xFFC2CDDC.toInt(),
        enterKey = 0xFF1A73E8.toInt(),
        enterKeyPressed = 0xFF1557B0.toInt(),
        vowelKey = 0xFFE3ECFA.toInt(),
        text = 0xFF1F1F1F.toInt(),
        subText = 0xFF5F6368.toInt(),
        enterText = Color.WHITE,
        accent = 0xFF1A73E8.toInt(),
        candidateHighlight = 0xFFD3E3FD.toInt(),
        candidateDivider = 0x29000000,
        toolbarIcon = 0xFF444746.toInt(),
        popupSurface = Color.WHITE,
        keyShadow = 0x1E000000,
    )

    val dark = Palette(
        background = 0xFF1B1C1F.toInt(),
        key = 0xFF2D2E32.toInt(),
        keyPressed = 0xFF3E424A.toInt(),
        specialKey = 0xFF24262B.toInt(),
        specialKeyPressed = 0xFF343840.toInt(),
        enterKey = 0xFFA8C7FA.toInt(),
        enterKeyPressed = 0xFF7CACF8.toInt(),
        vowelKey = 0xFF333946.toInt(),
        text = 0xFFE3E3E3.toInt(),
        subText = 0xFF9AA0A6.toInt(),
        enterText = 0xFF062E6F.toInt(),
        accent = 0xFFA8C7FA.toInt(),
        candidateHighlight = 0xFF344563.toInt(),
        candidateDivider = 0x33FFFFFF,
        toolbarIcon = 0xFFC4C7C5.toInt(),
        popupSurface = 0xFF3B3D42.toInt(),
        keyShadow = 0x33000000,
    )

    fun forNightMode(isDark: Boolean): Palette = if (isDark) dark else light

    fun dynamic(context: Context, isDark: Boolean): Palette {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return forNightMode(isDark)
        }
        return runCatching {
            fun c(resId: Int) = ContextCompat.getColor(context, resId)
            if (isDark) {
                val bg = c(android.R.color.system_neutral1_900)
                val key = c(android.R.color.system_neutral1_800)
                val special = c(android.R.color.system_neutral2_800)
                val accent = c(android.R.color.system_accent1_200)
                val enterText = c(android.R.color.system_accent1_900)
                Palette(
                    background = bg,
                    key = key,
                    keyPressed = ColorUtils.blendARGB(key, Color.WHITE, 0.14f),
                    specialKey = special,
                    specialKeyPressed = ColorUtils.blendARGB(special, Color.WHITE, 0.14f),
                    enterKey = accent,
                    enterKeyPressed = ColorUtils.blendARGB(accent, Color.BLACK, 0.16f),
                    vowelKey = ColorUtils.blendARGB(key, accent, 0.14f),
                    text = c(android.R.color.system_neutral1_50),
                    subText = c(android.R.color.system_neutral2_300),
                    enterText = enterText,
                    accent = accent,
                    candidateHighlight = c(android.R.color.system_accent1_700),
                    candidateDivider = 0x33FFFFFF,
                    toolbarIcon = c(android.R.color.system_neutral2_200),
                    popupSurface = c(android.R.color.system_neutral1_700),
                    keyShadow = 0x33000000,
                )
            } else {
                val bg = c(android.R.color.system_neutral2_100)
                val key = Color.WHITE
                val special = c(android.R.color.system_neutral2_200)
                val accent = c(android.R.color.system_accent1_600)
                Palette(
                    background = bg,
                    key = key,
                    keyPressed = c(android.R.color.system_neutral2_200),
                    specialKey = special,
                    specialKeyPressed = c(android.R.color.system_neutral2_300),
                    enterKey = accent,
                    enterKeyPressed = ColorUtils.blendARGB(accent, Color.BLACK, 0.14f),
                    vowelKey = ColorUtils.blendARGB(key, accent, 0.10f),
                    text = c(android.R.color.system_neutral1_900),
                    subText = c(android.R.color.system_neutral2_600),
                    enterText = Color.WHITE,
                    accent = accent,
                    candidateHighlight = c(android.R.color.system_accent1_100),
                    candidateDivider = 0x26000000,
                    toolbarIcon = c(android.R.color.system_neutral2_700),
                    popupSurface = Color.WHITE,
                    keyShadow = 0x1E000000,
                )
            }
        }.getOrElse { forNightMode(isDark) }
    }
}
