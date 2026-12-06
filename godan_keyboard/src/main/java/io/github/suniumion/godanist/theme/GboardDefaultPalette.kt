package io.github.suniumion.godanist.theme

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils

/**
 * Canonical Gboard Default Light/Dark palette shared across all keyboards, candidate bars, and previews.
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
    )

    val light = Palette(
        background = 0xFFECEFF4.toInt(),
        key = Color.WHITE,
        keyPressed = 0xFFE2E7F0.toInt(),
        specialKey = 0xFFD3DBE8.toInt(),
        specialKeyPressed = 0xFFC0CBD9.toInt(),
        enterKey = 0xFF1A73E8.toInt(),
        enterKeyPressed = 0xFF1557B0.toInt(),
        vowelKey = 0xFFDFE8F7.toInt(),
        text = 0xFF1F1F1F.toInt(),
        subText = 0xFF5F6368.toInt(),
        enterText = Color.WHITE,
        accent = 0xFF1A73E8.toInt(),
        candidateHighlight = 0xFFD3E3FD.toInt(),
        candidateDivider = 0x33000000,
        toolbarIcon = 0xFF444746.toInt(),
    )

    val dark = Palette(
        background = 0xFF1B1C1F.toInt(),
        key = 0xFF2D2E32.toInt(),
        keyPressed = 0xFF3C4048.toInt(),
        specialKey = 0xFF23252A.toInt(),
        specialKeyPressed = 0xFF32363E.toInt(),
        enterKey = 0xFF8AB4F8.toInt(),
        enterKeyPressed = 0xFF669DF6.toInt(),
        vowelKey = 0xFF343946.toInt(),
        text = 0xFFE3E3E3.toInt(),
        subText = 0xFF9AA0A6.toInt(),
        enterText = 0xFF1B1C1F.toInt(),
        accent = 0xFF8AB4F8.toInt(),
        candidateHighlight = 0xFF344563.toInt(),
        candidateDivider = 0x3AFFFFFF,
        toolbarIcon = 0xFFC4C7C5.toInt(),
    )

    fun forNightMode(isDark: Boolean): Palette = if (isDark) dark else light

    fun createKeyDrawable(
        @ColorInt idleColor: Int,
        @ColorInt pressedColor: Int,
        radiusPx: Float,
        shadowHeightPx: Int,
    ): StateListDrawable {
        val shadowDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(ColorUtils.setAlphaComponent(Color.BLACK, 26))
        }
        val idleSurface = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(idleColor)
        }
        val idleLayer = LayerDrawable(arrayOf(shadowDrawable, idleSurface)).apply {
            setLayerInset(0, 0, shadowHeightPx, 0, 0)
            setLayerInset(1, 0, 0, 0, shadowHeightPx)
        }

        val pressedSurface = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(pressedColor)
        }
        val pressedLayer = LayerDrawable(arrayOf(pressedSurface)).apply {
            setLayerInset(0, 0, shadowHeightPx, 0, 0)
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedLayer)
            addState(intArrayOf(), idleLayer)
        }
    }
}
