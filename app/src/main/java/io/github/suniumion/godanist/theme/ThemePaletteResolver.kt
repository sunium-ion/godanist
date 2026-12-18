package io.github.suniumion.godanist.theme

import android.content.Context
import android.content.res.Configuration
import io.github.suniumion.godanist.settings.ThemeMode

internal object ThemePaletteResolver {

    fun resolve(context: Context, mode: ThemeMode): GboardDefaultPalette.Palette {
        val sysDark =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        return when (mode) {
            ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(context, sysDark)
            ThemeMode.LIGHT -> GboardDefaultPalette.light
            ThemeMode.DARK -> GboardDefaultPalette.dark
            ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
        }
    }
}
