package io.github.suniumion.godanist.extract

import io.github.suniumion.godanist.otp.OtpNotificationStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpCodeExtractorTest {

    @Test
    fun extractsJapaneseVerificationCodeIncludingFullWidth() {
        assertEquals(
            "482910",
            OtpCodeExtractor.extract("SMS", "あなたの認証コードは482910です。5分間有効です。"),
        )
        assertEquals(
            "482910",
            OtpCodeExtractor.extract("SMS", "認証コードは４８２９１０です。"),
        )
        assertEquals(
            "1234",
            OtpCodeExtractor.extract("銀行", "確認コード: 1234"),
        )
    }

    @Test
    fun extractsGooglePrefixedCode() {
        assertEquals(
            "654321",
            OtpCodeExtractor.extract("Messages", "G-654321 is your Google verification code."),
        )
    }

    @Test
    fun extractsEnglishOtpAndPrefersSixDigits() {
        assertEquals(
            "908172",
            OtpCodeExtractor.extract("Security", "Use verification code 908172 within 10 minutes."),
        )
    }

    @Test
    fun ignoresNonOtpNumbersAndEmbeddedUrlsOrPhones() {
        assertNull(OtpCodeExtractor.extract("友だち", "今日の18:30に駅前で待ち合わせしよう"))
        assertNull(OtpCodeExtractor.extract("Amazon", "お支払い金額は12800円です"))
        assertNull(OtpCodeExtractor.extract("電話", "着信: 090-1234-5678"))
        assertNull(OtpCodeExtractor.extract("サポート", "認証コードのお問い合わせは 09012345678 まで"))
        assertNull(OtpCodeExtractor.extract("案内", "認証コードの詳細は https://example.com/auth?id=123456 を確認してください"))
        assertNull(OtpCodeExtractor.extract("予定", "2026年12月11日の確認です"))
        assertNull(OtpCodeExtractor.extract("Shopping", "Order 123456 barcode scanned"))
        assertNull(OtpCodeExtractor.extract("News", "Public opinion poll 2026 results"))
        assertNull(OtpCodeExtractor.extract("Alert", "Error code 4040 occurred"))
        assertNull(OtpCodeExtractor.extract("Sale", "Use coupon code 2026 at checkout"))
        assertNull(OtpCodeExtractor.extract("Address", "Zip code 12345"))
    }

    @Test
    fun extractsSeparatedSixDigitOtpAndDismissesByNotificationKey() {
        assertEquals(
            "123456",
            OtpCodeExtractor.extract("Auth", "Your verification code is 123-456."),
        )
        assertEquals(
            "654321",
            OtpCodeExtractor.extract("認証", "確認コード: 654 321"),
        )

        OtpNotificationStore.consume()
        OtpNotificationStore.offer(code = "123456", sourcePackage = "com.example.sms", notificationKey = "key-1")
        assertEquals("123456", OtpNotificationStore.current()?.code)
        OtpNotificationStore.dismissByNotificationKey("other-key")
        assertEquals("123456", OtpNotificationStore.current()?.code)
        OtpNotificationStore.dismissByNotificationKey("key-1")
        assertNull(OtpNotificationStore.current())
    }
}
