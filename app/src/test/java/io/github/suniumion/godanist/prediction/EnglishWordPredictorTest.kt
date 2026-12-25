package io.github.suniumion.godanist.prediction

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishWordPredictorTest {

    private val sampleDict = listOf(
        "the", "hello", "help", "held", "I'm", "don't", "receive", "Android", "recommend",
    )

    @Test
    fun extractsTrailingWordBeforeCursor() {
        assertEquals("hel", EnglishWordPredictor.extractTrailingWord("Hello hel"))
        assertEquals("don't", EnglishWordPredictor.extractTrailingWord("Please don't"))
        assertEquals("", EnglishWordPredictor.extractTrailingWord("Hello "))
        assertEquals("", EnglishWordPredictor.extractTrailingWord("123"))
        assertEquals("world", EnglishWordPredictor.extractTrailingWord("hello,world"))
    }

    @Test
    fun predictsPrefixesSmartCasingAndApostropheShortcuts() {
        val predictor = EnglishWordPredictor(sampleDict)

        val hel = predictor.predict("hel").map { it.word }
        assertEquals(listOf("hello", "help", "held"), hel)

        val capHel = predictor.predict("Hel").map { it.word }
        assertEquals(listOf("Hello", "Help", "Held"), capHel)

        val upperHel = predictor.predict("HEL").map { it.word }
        assertEquals(listOf("HELLO", "HELP", "HELD"), upperHel)

        assertTrue(predictor.predict("im").any { it.word == "I'm" })
        assertTrue(predictor.predict("dont").any { it.word == "don't" })
        assertTrue(predictor.predict("and").any { it.word == "Android" })
    }

    @Test
    fun correctsSingleTypoWhenPrefixMatchesAreSparse() {
        val predictor = EnglishWordPredictor(sampleDict)
        assertTrue(predictor.predict("teh").any { it.word == "the" })
        assertTrue(predictor.predict("ehllo").any { it.word == "hello" })
        assertTrue(predictor.predict("jello").any { it.word == "hello" })
        assertTrue(predictor.predict("ello").any { it.word == "hello" })
        assertTrue(predictor.predict("xhello").any { it.word == "hello" })
        assertTrue(predictor.predict("recieve").any { it.word == "receive" })
        assertTrue(predictor.predict("helo").any { it.word == "hello" })
        assertTrue(predictor.predict("helllo").any { it.word == "hello" })
    }

    @Test
    fun historyBoostsLearnedWordsAndRespectsIncognitoAndRemoval() {
        val prefs = InMemorySharedPreferences()
        val predictor = EnglishWordPredictor(sampleDict, prefs)

        predictor.recordUsage("help")
        predictor.recordUsage("help")
        val boosted = predictor.predict("hel")
        assertEquals("help", boosted.first().word)
        assertTrue(boosted.first().fromHistory)

        // With useHistory = false (incognito), dictionary frequency order applies
        val incognito = predictor.predict("hel", useHistory = false)
        assertEquals("hello", incognito.first().word)
        assertFalse(incognito.first().fromHistory)

        predictor.removeUsage("help")
        assertEquals("hello", predictor.predict("hel").first().word)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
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
            override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearRequested) data.clear()
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }
}
