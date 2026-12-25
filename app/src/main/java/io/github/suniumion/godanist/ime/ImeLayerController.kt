package io.github.suniumion.godanist.ime

import io.github.suniumion.godanist.settings.EnglishKeyboardMode
import io.github.suniumion.godanist.settings.JapaneseKeyboardMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable

internal enum class ActiveLayer {
    GODAN,
    FLICK_JP,
    FLICK_EN,
    QWERTY_EN,
    QWERTY_ROMAJI,
    SYMBOLS,
    CLIPBOARD,
    TEXT_EDITING,
    NUMBER,
}

internal class ImeLayerController {

    var activeLayer: ActiveLayer = ActiveLayer.GODAN
        private set
    var isJapaneseMode: Boolean = true

    private var layerBeforeSymbols: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeClipboard: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeTextEditing: ActiveLayer = ActiveLayer.GODAN

    fun isEnglishTextLayer(): Boolean =
        activeLayer == ActiveLayer.QWERTY_EN || activeLayer == ActiveLayer.FLICK_EN

    fun isOverlayLayer(): Boolean =
        activeLayer == ActiveLayer.SYMBOLS ||
            activeLayer == ActiveLayer.CLIPBOARD ||
            activeLayer == ActiveLayer.TEXT_EDITING

    fun isTextLayoutLayer(): Boolean = !isOverlayLayer() && activeLayer != ActiveLayer.NUMBER

    fun underlyingTextLayer(layer: ActiveLayer = activeLayer): ActiveLayer = when (layer) {
        ActiveLayer.SYMBOLS -> layerBeforeSymbols
        ActiveLayer.CLIPBOARD -> layerBeforeClipboard
        ActiveLayer.TEXT_EDITING -> layerBeforeTextEditing
        else -> layer
    }

    fun openSymbols() {
        if (activeLayer == ActiveLayer.SYMBOLS) return
        layerBeforeSymbols = underlyingTextLayer(activeLayer)
        activeLayer = ActiveLayer.SYMBOLS
    }

    fun closeSymbols() {
        activeLayer = layerBeforeSymbols
    }

    fun openClipboard(): Boolean {
        if (activeLayer == ActiveLayer.CLIPBOARD) return false
        layerBeforeClipboard = underlyingTextLayer(activeLayer)
        activeLayer = ActiveLayer.CLIPBOARD
        return true
    }

    fun closeClipboard() {
        activeLayer = layerBeforeClipboard
    }

    fun openTextEditing(): Boolean {
        if (activeLayer == ActiveLayer.TEXT_EDITING) return false
        layerBeforeTextEditing = underlyingTextLayer(activeLayer)
        activeLayer = ActiveLayer.TEXT_EDITING
        return true
    }

    fun closeTextEditing() {
        activeLayer = layerBeforeTextEditing
    }

    fun restoreClipboardUnderlyingForEdit() {
        activeLayer = underlyingTextLayer(layerBeforeClipboard)
    }

    fun closeOverlayIfActive(): Boolean {
        if (!isOverlayLayer()) return false
        activeLayer = underlyingTextLayer(activeLayer)
        return true
    }

    fun enterNumberMode() {
        activeLayer = ActiveLayer.NUMBER
    }

    fun mozcModeForLanguage(prefs: PreferencesRepository): Pair<SpecialRomanjiTable, CompositionMode> =
        if (isJapaneseMode) {
            val table = when (prefs.japaneseKeyboard) {
                JapaneseKeyboardMode.GODAN -> SpecialRomanjiTable.GODAN_TO_HIRAGANA
                JapaneseKeyboardMode.JAPANESE_FLICK -> SpecialRomanjiTable.TWELVE_KEYS_TO_HIRAGANA
                JapaneseKeyboardMode.ROMAJI_QWERTY -> SpecialRomanjiTable.QWERTY_MOBILE_TO_HIRAGANA
            }
            table to CompositionMode.HIRAGANA
        } else {
            SpecialRomanjiTable.DEFAULT_TABLE to CompositionMode.HALF_ASCII
        }

    fun syncWithLanguageMode(prefs: PreferencesRepository): Pair<SpecialRomanjiTable, CompositionMode> {
        if (isJapaneseMode) {
            activeLayer = when (prefs.japaneseKeyboard) {
                JapaneseKeyboardMode.GODAN -> ActiveLayer.GODAN
                JapaneseKeyboardMode.JAPANESE_FLICK -> ActiveLayer.FLICK_JP
                JapaneseKeyboardMode.ROMAJI_QWERTY -> ActiveLayer.QWERTY_ROMAJI
            }
        } else {
            activeLayer = if (prefs.englishKeyboard == EnglishKeyboardMode.FLICK_12KEY) {
                ActiveLayer.FLICK_EN
            } else {
                ActiveLayer.QWERTY_EN
            }
        }
        return mozcModeForLanguage(prefs)
    }
}
