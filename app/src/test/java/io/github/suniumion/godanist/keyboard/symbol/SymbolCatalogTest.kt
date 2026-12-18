package io.github.suniumion.godanist.keyboard.symbol

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolCatalogTest {

    @Test
    fun subCategoriesMatchGoogleJapaneseInputStructure() {
        assertTrue(SymbolCatalog.subCategoriesFor(SymbolMajorCategory.HISTORY).isEmpty())

        assertEquals(
            listOf("一般", "全角", "括弧", "矢印", "数学", "図形", "数字", "ギリシャ"),
            SymbolCatalog.subCategoriesFor(SymbolMajorCategory.SYMBOLS).map { it.label },
        )
        assertEquals(
            listOf("喜", "驚・困", "挨拶・他"),
            SymbolCatalog.subCategoriesFor(SymbolMajorCategory.KAOMOJI).map { it.label },
        )
        assertEquals(
            listOf("顔・反応", "生活・自然"),
            SymbolCatalog.subCategoriesFor(SymbolMajorCategory.EMOJI).map { it.label },
        )
    }

    @Test
    fun everySubCategoryHasUniqueNonEmptyItems() {
        val allCategories = listOf(
            SymbolMajorCategory.SYMBOLS,
            SymbolMajorCategory.KAOMOJI,
            SymbolMajorCategory.EMOJI,
        )
        for (major in allCategories) {
            for (sub in SymbolCatalog.subCategoriesFor(major)) {
                assertTrue("${sub.id} should not be empty", sub.items.isNotEmpty())
                assertEquals(
                    "${sub.id} should not contain duplicates",
                    sub.items.size,
                    sub.items.distinct().size,
                )
            }
        }
    }

    @Test
    fun generalAndBracketsPreferHalfWidthAndFullWidthIsSeparated() {
        val general = SymbolCatalog.symbolSubCategories.first { it.id == "general" }.items
        val fullwidth = SymbolCatalog.symbolSubCategories.first { it.id == "fullwidth" }.items
        val brackets = SymbolCatalog.symbolSubCategories.first { it.id == "brackets" }.items

        assertTrue(general.contains("!"))
        assertTrue(general.contains("?"))
        assertTrue(general.contains("("))
        assertFalse(general.contains("！"))
        assertFalse(general.contains("？"))
        assertFalse(general.contains("（"))
        assertFalse(general.contains("、"))

        assertTrue(fullwidth.contains("、"))
        assertTrue(fullwidth.contains("。"))
        assertTrue(fullwidth.contains("！"))
        assertTrue(fullwidth.contains("（"))
        assertTrue(fullwidth.contains("〒"))

        assertTrue(brackets.contains("("))
        assertTrue(brackets.contains("["))
        assertTrue(brackets.contains("「"))
        assertFalse(brackets.contains("（"))
        assertFalse(brackets.contains("［"))
        assertFalse(brackets.contains("＜"))
    }

    @Test
    fun isDirectCommitSymbolDistinguishesSymbolsFromKaomojiAndEmoji() {
        assertFalse(SymbolCatalog.isDirectCommitSymbol("!"))
        assertFalse(SymbolCatalog.isDirectCommitSymbol("、"))
        assertFalse(SymbolCatalog.isDirectCommitSymbol("→"))
        assertFalse(SymbolCatalog.isDirectCommitSymbol("α"))
        assertFalse(SymbolCatalog.isDirectCommitSymbol("①"))
        assertFalse(SymbolCatalog.isDirectCommitSymbol("○"))

        assertTrue(SymbolCatalog.isDirectCommitSymbol("(^^)"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("m(_ _)m"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("😀"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("👍"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("☀️"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("❤️"))
        assertTrue(SymbolCatalog.isDirectCommitSymbol("✌️"))
    }

    @Test
    fun historyStoreMaintainsMruDedupCapAndClear() {
        val prefs = InMemorySharedPreferences()
        val store = SymbolHistoryStore(prefs, maxSize = 3)

        assertTrue(store.getHistory().isEmpty())

        store.record("")
        store.record("   ")
        assertTrue(store.getHistory().isEmpty())

        store.record("、")
        store.record("😀")
        store.record("(^^)")
        assertEquals(listOf("(^^)", "😀", "、"), store.getHistory())

        // Re-recording an existing item moves it to the front without duplicating
        store.record("、")
        assertEquals(listOf("、", "(^^)", "😀"), store.getHistory())

        // Exceeding maxSize evicts the oldest entry
        store.record("→")
        assertEquals(listOf("→", "、", "(^^)"), store.getHistory())

        store.clear()
        assertTrue(store.getHistory().isEmpty())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {}
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearRequested) {
                    data.clear()
                }
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }
}
