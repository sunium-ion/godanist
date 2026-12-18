package io.github.suniumion.godanist.keyboard.common

import android.graphics.Typeface
import io.github.suniumion.godanist.theme.GboardDefaultPalette

interface KeyboardAppearanceTarget {
    var showKeyBorders: Boolean
    fun setPalette(palette: GboardDefaultPalette.Palette)
    fun setKeyboardFont(typeface: Typeface?)
}
