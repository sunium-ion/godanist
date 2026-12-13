package io.github.suniumion.godanist.ime

import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.theme.GboardDefaultPalette

internal class ImeInlineAutofillController {

    private var generation: Int = 0
    var pendingViews: List<View> = emptyList()
        private set

    fun reset() {
        generation++
        pendingViews = emptyList()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun createRequest(
        context: Context,
        palette: GboardDefaultPalette.Palette,
    ): InlineSuggestionsRequest {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val chipBg = Icon.createWithResource(context, R.drawable.bg_inline_suggestion_chip).apply {
            setTint(palette.key)
        }
        val iconSize = dp(20)
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBg)
                    .setPadding(dp(8), dp(2), dp(8), dp(2))
                    .build(),
            )
            .setChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBg)
                    .setPadding(dp(10), dp(2), dp(10), dp(2))
                    .build(),
            )
            .setStartIconStyle(
                ImageViewStyle.Builder()
                    .setLayoutMargin(0, 0, dp(6), 0)
                    .setMaxWidth(iconSize)
                    .setMaxHeight(iconSize)
                    .build(),
            )
            .setEndIconStyle(
                ImageViewStyle.Builder()
                    .setLayoutMargin(dp(6), 0, 0, 0)
                    .setMaxWidth(iconSize)
                    .setMaxHeight(iconSize)
                    .build(),
            )
            .setTitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(palette.text)
                    .setTextSize(13.5f)
                    .build(),
            )
            .setSubtitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(palette.subText)
                    .setTextSize(11.5f)
                    .build(),
            )
            .build()
        val stylesBundle = UiVersions.newStylesBuilder()
            .addStyle(style)
            .build()
        val maxChipWidth = (context.resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(240))
        val spec = InlinePresentationSpec.Builder(
            Size(dp(40), dp(32)),
            Size(maxChipWidth, dp(42)),
        ).setStyle(stylesBundle).build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineSuggestionsRequest.SUGGESTION_COUNT_UNLIMITED)
            .setSupportedLocales(context.resources.configuration.locales)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun handleResponse(
        context: Context,
        response: InlineSuggestionsResponse,
        onViewsReady: (List<View>) -> Unit,
    ): Boolean {
        val suggestions = response.inlineSuggestions
        val gen = ++generation
        if (suggestions.isEmpty()) {
            pendingViews = emptyList()
            onViewsReady(emptyList())
            return true
        }
        val inflated = arrayOfNulls<View>(suggestions.size)
        var remaining = suggestions.size
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        suggestions.forEachIndexed { index, suggestion ->
            try {
                suggestion.inflate(context, size, context.mainExecutor) { contentView ->
                    if (gen != generation) return@inflate
                    if (contentView != null) {
                        contentView.setZOrderedOnTop(true)
                    }
                    inflated[index] = contentView
                    remaining--
                    if (remaining == 0) {
                        val ready = inflated.filterNotNull()
                        pendingViews = ready
                        onViewsReady(ready)
                    }
                }
            } catch (_: Throwable) {
                if (gen == generation) {
                    remaining--
                    if (remaining == 0) {
                        val ready = inflated.filterNotNull()
                        pendingViews = ready
                        onViewsReady(ready)
                    }
                }
            }
        }
        return true
    }
}
