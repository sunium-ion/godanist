package io.github.suniumion.godanist.ime

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import io.github.suniumion.godanist.settings.EnglishKeyboardMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable

class ImeLayerControllerTest {

    private class InMemoryContext : ContextWrapper(null) {
        private val prefs = object : SharedPreferences {
            private val map = mutableMapOf<String, Any?>()
            override fun getAll(): MutableMap<String, *> = map.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
            @Suppress("UNCHECKED_CAST")
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = map.containsKey(key)
            override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                private val pending = mutableMapOf<String, Any?>()
                override fun putString(k: String?, v: String?) = apply { if (k != null) pending[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = this
                override fun putInt(k: String?, v: Int) = apply { if (k != null) pending[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) pending[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) pending[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) pending[k] = v }
                override fun remove(k: String?) = apply { if (k != null) pending[k] = null }
                override fun clear() = this
                override fun commit() = true.also { apply() }
                override fun apply() {
                    pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                }
            }
        }
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
    }

    @Test
    fun openSymbolsGuardsRepeatedCallsAndRestoresUnderlyingLayer() {
        val controller = ImeLayerController()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)
        assertTrue(controller.isOverlayLayer())

        // Calling openSymbols() while already on SYMBOLS must not overwrite return layer
        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)

        controller.closeSymbols()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)
        assertFalse(controller.isOverlayLayer())
    }

    @Test
    fun switchingBetweenOverlaysPreservesOriginalTextLayer() {
        val controller = ImeLayerController()
        controller.openClipboard()
        assertEquals(ActiveLayer.CLIPBOARD, controller.activeLayer)

        // Opening symbols from clipboard still remembers GODAN as the underlying text layer
        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)
        controller.closeSymbols()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        assertTrue(controller.openTextEditing())
        assertFalse(controller.openTextEditing())
        controller.closeTextEditing()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)
    }

    @Test
    fun englishModePreservesEnglishLayerAndMozcMode() {
        val prefs = PreferencesRepository(InMemoryContext())
        val controller = ImeLayerController()
        controller.isJapaneseMode = false

        assertEquals(
            SpecialRomanjiTable.DEFAULT_TABLE to CompositionMode.HALF_ASCII,
            controller.mozcModeForLanguage(prefs),
        )
        // Overlay layers stay intact while mozcModeForLanguage is queried
        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)
        assertEquals(
            SpecialRomanjiTable.DEFAULT_TABLE to CompositionMode.HALF_ASCII,
            controller.mozcModeForLanguage(prefs),
        )
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)

        controller.closeSymbols()
        prefs.englishKeyboard = EnglishKeyboardMode.FLICK_12KEY
        controller.syncWithLanguageMode(prefs)
        assertEquals(ActiveLayer.FLICK_EN, controller.activeLayer)
        assertFalse(controller.isJapaneseMode)
    }

    @Test
    fun closeOverlayIfActiveRestoresUnderlyingTextLayerAndIgnoresNonOverlayLayers() {
        val prefs = PreferencesRepository(InMemoryContext())
        val controller = ImeLayerController()

        // Non-overlay layers are left untouched
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)
        assertFalse(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.enterNumberMode()
        assertEquals(ActiveLayer.NUMBER, controller.activeLayer)
        assertFalse(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.NUMBER, controller.activeLayer)

        // Overlay layers restore the underlying Japanese layer
        controller.syncWithLanguageMode(prefs)
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.openSymbols()
        assertTrue(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.openClipboard()
        assertTrue(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.openTextEditing()
        assertTrue(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        // Overlay layers restore the underlying English layer
        controller.isJapaneseMode = false
        controller.syncWithLanguageMode(prefs)
        assertEquals(ActiveLayer.QWERTY_EN, controller.activeLayer)

        controller.openClipboard()
        assertTrue(controller.closeOverlayIfActive())
        assertEquals(ActiveLayer.QWERTY_EN, controller.activeLayer)
    }
}
