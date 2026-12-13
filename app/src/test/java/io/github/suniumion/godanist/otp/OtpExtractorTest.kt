package io.github.suniumion.godanist.otp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpExtractorTest {

    @Test
    fun extractsJapaneseVerificationCode() {
        assertEquals(
            "482910",
            OtpExtractor.extract("SMS", "あなたの認証コードは482910です。5分間有効です。"),
        )
        assertEquals(
            "1234",
            OtpExtractor.extract("銀行", "確認コード: 1234"),
        )
    }

    @Test
    fun extractsGooglePrefixedCode() {
        assertEquals(
            "654321",
            OtpExtractor.extract("Messages", "G-654321 is your Google verification code."),
        )
    }

    @Test
    fun extractsEnglishOtpAndPrefersSixDigits() {
        assertEquals(
            "908172",
            OtpExtractor.extract("Security", "Use verification code 908172 within 10 minutes."),
        )
    }

    @Test
    fun ignoresNonOtpNumbers() {
        assertNull(OtpExtractor.extract("友だち", "今日の18:30に駅前で待ち合わせしよう"))
        assertNull(OtpExtractor.extract("Amazon", "お支払い金額は12800円です"))
        assertNull(OtpExtractor.extract("電話", "着信: 090-1234-5678"))
        assertNull(OtpExtractor.extract("予定", "2026年12月11日の確認です"))
        assertNull(OtpExtractor.extract("Shopping", "Order 123456 barcode scanned"))
        assertNull(OtpExtractor.extract("News", "Public opinion poll 2026 results"))
    }
}
