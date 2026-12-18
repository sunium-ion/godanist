package io.github.suniumion.godanist.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardEntityExtractorTest {

    @Test
    fun extractsUrlsEmailsAndJapaneseOrInternationalPhonesFromProse() {
        val sample = """
            詳細はこちら（https://example.com/path_(v1)/page?q=1&b=2）。
            問い合わせ: support@example.co.jp または 03-1234-5678 / ０９０－９８７６－５４３２ / +81-90-1111-2222 まで。
            フリーダイヤル: 0120123456、代表: 03(2222)3333、別記: (06) 4444-5555。
        """.trimIndent()

        assertEquals(
            listOf(
                "https://example.com/path_(v1)/page?q=1&b=2",
                "support@example.co.jp",
                "03-1234-5678",
                "090-9876-5432",
                "+81-90-1111-2222",
            ),
            ClipboardEntityExtractor.extract(sample),
        )
    }

    @Test
    fun respectsOrderAndCapBeyondFive() {
        val sample = "03(2222)3333 (06) 4444-5555 0120123456 09011112222 08033334444 07055556666"
        assertEquals(
            listOf(
                "03(2222)3333",
                "(06) 4444-5555",
                "0120123456",
                "09011112222",
                "08033334444",
            ),
            ClipboardEntityExtractor.extract(sample),
        )
    }

    @Test
    fun standaloneEntityDoesNotDuplicateSourceText() {
        assertTrue(ClipboardEntityExtractor.extract("https://example.com/foo").isEmpty())
        assertTrue(ClipboardEntityExtractor.extract("  090-1234-5678  ").isEmpty())
        assertTrue(ClipboardEntityExtractor.extract("user@example.com").isEmpty())
    }

    @Test
    fun rejectsDatesPostalCodesVersionsAndRandomNumbers() {
        val sample = """
            更新日: 2026-12-18
            郵便番号: 〒123-4567
            バージョン: v0.1.1 / 1234567890
            注文番号: 0123456789
            URL内数字: https://example.com/item/090-1234-5678/detail
        """.trimIndent()

        assertEquals(
            listOf("https://example.com/item/090-1234-5678/detail"),
            ClipboardEntityExtractor.extract(sample),
        )
    }

    @Test
    fun deduplicatesRepeatedEntitiesAndTrimsTrailingSentencePunctuation() {
        val sample = "リンクは https://example.org/a. と https://example.org/a, です。電話は090-1111-2222と090-1111-2222!"
        assertEquals(
            listOf("https://example.org/a", "090-1111-2222"),
            ClipboardEntityExtractor.extract(sample),
        )
    }
}
