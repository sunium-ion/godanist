package io.github.suniumion.godanist.theme

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.settings.KeyboardFont

object KeyboardFontResolver {

    @Volatile
    private var cachedInter: Typeface? = null

    fun resolve(context: Context, font: KeyboardFont): Typeface? = when (font) {
        KeyboardFont.SYSTEM -> null
        KeyboardFont.INTER -> cachedInter ?: ResourcesCompat.getFont(context, R.font.inter)
            ?.also { cachedInter = it }
    }
}
