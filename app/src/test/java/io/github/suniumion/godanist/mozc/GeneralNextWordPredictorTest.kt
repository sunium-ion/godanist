package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralNextWordPredictorTest {

    @Test
    fun predictsCaseParticlesForGeneralNouns() {
        val tokyo = GeneralNextWordPredictor.predict("東京")
        assertTrue(tokyo.contains("に"))
        assertTrue(tokyo.contains("で"))

        val sushi = GeneralNextWordPredictor.predict("寿司")
        assertTrue(sushi.contains("を"))
        assertTrue(sushi.contains("は"))
        assertTrue(sushi.contains("が"))

        val smartphone = GeneralNextWordPredictor.predict("スマホ")
        assertTrue(smartphone.contains("を"))
        assertTrue(smartphone.contains("の"))
    }

    @Test
    fun predictsVerbInflectionsForRenyoukeiAndSoundChanges() {
        val ichidan = GeneralNextWordPredictor.predict("食べ")
        assertTrue(ichidan.contains("ます"))
        assertTrue(ichidan.contains("たい"))
        assertTrue(ichidan.contains("ている"))

        val godan = GeneralNextWordPredictor.predict("行き")
        assertTrue(godan.contains("ます"))
        assertTrue(godan.contains("たい"))
        assertTrue(godan.contains("ながら"))

        val sokuonbin = GeneralNextWordPredictor.predict("行っ")
        assertTrue(sokuonbin.contains("て"))
        assertTrue(sokuonbin.contains("た"))
        assertTrue(sokuonbin.contains("ている"))

        val hatsuonbin = GeneralNextWordPredictor.predict("読ん")
        assertTrue(hatsuonbin.contains("で"))
        assertTrue(hatsuonbin.contains("だ"))
        assertTrue(hatsuonbin.contains("でいる"))

        // Nouns ending in ん must not be treated as hatsuonbin verbs
        val nounWithN = GeneralNextWordPredictor.predict("ごはん")
        assertFalse(nounWithN.contains("でいる"))

        val kaIonbin = GeneralNextWordPredictor.predict("書い")
        assertTrue(kaIonbin.contains("て"))
        assertTrue(kaIonbin.contains("た"))

        val gaIonbin = GeneralNextWordPredictor.predict("泳い")
        assertTrue(gaIonbin.contains("で"))
        assertTrue(gaIonbin.contains("だ"))
    }

    @Test
    fun predictsTeFormDictFormTaFormAndAdjectiveInflections() {
        val teForm = GeneralNextWordPredictor.predict("食べて")
        assertTrue(teForm.contains("いる"))
        assertTrue(teForm.contains("みる"))
        assertTrue(teForm.contains("ください"))

        val dictForm = GeneralNextWordPredictor.predict("食べる")
        assertTrue(dictForm.contains("こと"))
        assertTrue(dictForm.contains("と思う"))

        val taForm = GeneralNextWordPredictor.predict("行った")
        assertTrue(taForm.contains("ことがある"))
        assertTrue(taForm.contains("ので"))

        val naiForm = GeneralNextWordPredictor.predict("食べない")
        assertTrue(naiForm.contains("です"))
        assertTrue(naiForm.contains("ほうがいい"))

        val iAdj = GeneralNextWordPredictor.predict("高い")
        assertTrue(iAdj.contains("です"))
        assertTrue(iAdj.contains("けど"))

        val kuForm = GeneralNextWordPredictor.predict("高く")
        assertTrue(kuForm.contains("ない"))
        assertTrue(kuForm.contains("なる"))

        val kattaForm = GeneralNextWordPredictor.predict("高かった")
        assertTrue(kattaForm.contains("です"))

        val naAdj = GeneralNextWordPredictor.predict("便利")
        assertTrue(naAdj.contains("な"))
        assertTrue(naAdj.contains("に"))
        assertTrue(naAdj.contains("です"))
    }

    @Test
    fun predictsSuruFormsParticlesAndPoliteEndings() {
        val confirm = GeneralNextWordPredictor.predict("確認")
        assertTrue(confirm.contains("する"))
        assertTrue(confirm.contains("します"))
        assertTrue(confirm.contains("してください"))

        val afterNo = GeneralNextWordPredictor.predict("今日の")
        assertTrue(afterNo.contains("こと"))
        assertTrue(afterNo.contains("予定"))

        val afterMasu = GeneralNextWordPredictor.predict("行きます")
        assertTrue(afterMasu.contains("。"))
        assertTrue(afterMasu.contains("か"))
    }

    @Test
    fun returnsEmptyAfterSentenceEndingPunctuationOrSpaces() {
        assertEquals(emptyList<String>(), GeneralNextWordPredictor.predict("今日は晴れです。"))
        assertEquals(emptyList<String>(), GeneralNextWordPredictor.predict("Hello "))
        assertEquals(emptyList<String>(), GeneralNextWordPredictor.predict(""))
    }
}
