package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateAnnotationFormatterTest {

    @Test
    fun formatsSmallKanaAsShou() {
        assertEquals("[小]", CandidateAnnotationFormatter.format("ぁ", ""))
        assertEquals("[小]", CandidateAnnotationFormatter.format("っ", "[ひらがな]"))
        assertEquals("[小]", CandidateAnnotationFormatter.format("ャ", "[カタカナ]"))
        assertEquals("[小]", CandidateAnnotationFormatter.format("ヶ", ""))
    }

    @Test
    fun formatsLookalikeKanaAndKanjiIncludingBeAndPe() {
        assertEquals("[かな]", CandidateAnnotationFormatter.format("へ", ""))
        assertEquals("[カナ]", CandidateAnnotationFormatter.format("ヘ", ""))
        assertEquals("[かな]", CandidateAnnotationFormatter.format("べ", ""))
        assertEquals("[カナ]", CandidateAnnotationFormatter.format("ベ", ""))
        assertEquals("[かな]", CandidateAnnotationFormatter.format("ぺ", ""))
        assertEquals("[カナ]", CandidateAnnotationFormatter.format("ペ", ""))
        assertEquals("[カナ]", CandidateAnnotationFormatter.format("ニ", ""))
        assertEquals("[漢字]", CandidateAnnotationFormatter.format("二", ""))
        assertEquals("[カナ]", CandidateAnnotationFormatter.format("カ", ""))
        assertEquals("[漢字]", CandidateAnnotationFormatter.format("力", ""))
        assertEquals("[長音]", CandidateAnnotationFormatter.format("ー", ""))
        assertEquals("[漢字]", CandidateAnnotationFormatter.format("一", ""))
    }

    @Test
    fun keepsAllowedWhitelistAnnotationsAndConfusableSymbols() {
        assertEquals("[環境依存]", CandidateAnnotationFormatter.format("①", "[環境依存文字]"))
        assertEquals("[部首]", CandidateAnnotationFormatter.format("亻", "部首: にんべん"))
        assertEquals("[部首]", CandidateAnnotationFormatter.format("⺅", ""))
        assertEquals("[ギリシャ]", CandidateAnnotationFormatter.format("α", "ギリシャ文字小文字"))
        assertEquals("[全]", CandidateAnnotationFormatter.format("Ａ", "[全角]"))
        assertEquals("[半]", CandidateAnnotationFormatter.format("A", "[半角]"))
        assertEquals("[丸数字]", CandidateAnnotationFormatter.format("⑴", "丸付き数字"))
        assertEquals("全角マイナス", CandidateAnnotationFormatter.format("−", "全角マイナス"))
        assertEquals("全角スペース", CandidateAnnotationFormatter.format("　", "全角スペース"))
        assertEquals("全角ダッシュ", CandidateAnnotationFormatter.format("―", "全角ダッシュ・とても長い説明"))
    }

    @Test
    fun hidesNonWhitelistedMozcDescriptionsByDefault() {
        assertEquals("", CandidateAnnotationFormatter.format("→", "右矢印"))
        assertEquals("", CandidateAnnotationFormatter.format("★", "黒星"))
        assertEquals("", CandidateAnnotationFormatter.format("※", "米印・注意記号"))
        assertEquals("", CandidateAnnotationFormatter.format("鷗", "印刷標準字体"))
        assertEquals("", CandidateAnnotationFormatter.format("國", "旧字体"))
        assertEquals("", CandidateAnnotationFormatter.format("榮", "異体字"))
        assertEquals("", CandidateAnnotationFormatter.format("東京", "何らかの未許可説明"))
        assertEquals("", CandidateAnnotationFormatter.format("東京", ""))
    }
}
