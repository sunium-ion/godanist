package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Test

class GodanMozcKeyTranslatorTest {

    @Test
    fun diphthongAndRimeTranslations() {
        assertEquals("ai", GodanMozcKeyTranslator.toMozcKeySequence("A"))
        assertEquals("uu", GodanMozcKeyTranslator.toMozcKeySequence("U"))
        assertEquals("ei", GodanMozcKeyTranslator.toMozcKeySequence("E"))
        assertEquals("ou", GodanMozcKeyTranslator.toMozcKeySequence("O"))
        assertEquals("xtu", GodanMozcKeyTranslator.toMozcKeySequence("Q"))
    }

    @Test
    fun palatalRimesAdaptToPendingConsonantTail() {
        assertEquals("iu", GodanMozcKeyTranslator.toMozcKeySequence("Y", pendingTailAscii = ""))
        assertEquals("you", GodanMozcKeyTranslator.toMozcKeySequence("Z", pendingTailAscii = ""))
        assertEquals("^u", GodanMozcKeyTranslator.toMozcKeySequence("Y", pendingTailAscii = "k"))
        assertEquals("|u", GodanMozcKeyTranslator.toMozcKeySequence("Z", pendingTailAscii = "k"))
        assertEquals("uu", GodanMozcKeyTranslator.toMozcKeySequence("Y", pendingTailAscii = "ky"))
        assertEquals("uu", GodanMozcKeyTranslator.toMozcKeySequence("Y", pendingTailAscii = "sh"))
        assertEquals("ou", GodanMozcKeyTranslator.toMozcKeySequence("Z", pendingTailAscii = "ch"))
    }

    @Test
    fun nativeGodanTsvCodesPassThrough() {
        for (code in listOf("a", "k", "ky", "sh", "#", "^", "|", "$", "%", "&", "=", "@", "<", ">", "{", "}", "~", "\\", "*", "\"", "'", "`")) {
            assertEquals(code, GodanMozcKeyTranslator.toMozcKeySequence(code, pendingTailAscii = "k"))
        }
    }
}
