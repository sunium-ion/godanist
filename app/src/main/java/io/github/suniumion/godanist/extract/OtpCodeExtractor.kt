package io.github.suniumion.godanist.extract

/**
 * Extracts one-time verification codes (OTP / 2FA) from notification text, using
 * [TextEntityScanner] to avoid misidentifying embedded URLs, emails, or phone numbers as OTPs.
 */
object OtpCodeExtractor {

    private val CONTEXT_KEYWORDS = listOf(
        // Japanese
        "認証コード",
        "確認コード",
        "ワンタイム",
        "パスコード",
        "セキュリティコード",
        "暗証番号",
        "認証番号",
        "確認番号",
        "2段階",
        "二段階",
        "ログインコード",
        // English multi-word / long keywords
        "verification code",
        "security code",
        "passcode",
        "one-time",
        "one time",
        "login code",
        "sign-in code",
        "auth code",
        "authentication code",
    )

    private val NON_OTP_CODE_PHRASES = Regex(
        """\b(?:error|status|zip|postal|promo|coupon|area|country|exit|http|source|bar|qr|discount|referral)\s+code\b""",
        RegexOption.IGNORE_CASE,
    )

    private val WORD_BOUNDARY_KEYWORDS = listOf(
        Regex("""\bverify\b""", RegexOption.IGNORE_CASE),
        Regex("""\b2fa\b""", RegexOption.IGNORE_CASE),
        Regex("""\botp\b""", RegexOption.IGNORE_CASE),
        Regex("""\bpin\b""", RegexOption.IGNORE_CASE),
        Regex("""\bcode\b""", RegexOption.IGNORE_CASE),
    )

    private val PREFIXED_CODE_REGEX = Regex("""(?<![A-Za-z0-9])G-(\d{4,8})(?!\d)""")
    private val DIGIT_RUN_REGEX = Regex("""(?<!\d)(\d{4,8})(?!\d)""")
    private val SEPARATED_SIX_DIGIT_REGEX = Regex("""(?<![\d-])(\d{3})[- ](\d{3})(?![\d-])""")

    fun extract(vararg parts: CharSequence?): String? {
        val combined = parts
            .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
        if (combined.isEmpty()) return null

        val scanText = TextWidthNormalizer.toPhoneAndDigitScanText(combined)

        PREFIXED_CODE_REGEX.find(scanText)?.let { match ->
            return match.groupValues[1]
        }

        val lower = combined.lowercase()
        val scrubbedForWordKeywords = NON_OTP_CODE_PHRASES.replace(combined, " ")
        val hasContext = CONTEXT_KEYWORDS.any { lower.contains(it) } ||
            WORD_BOUNDARY_KEYWORDS.any { it.containsMatchIn(scrubbedForWordKeywords) }
        if (!hasContext) return null

        val excludedSpans = TextEntityScanner.scan(combined)

        val candidates = DIGIT_RUN_REGEX.findAll(scanText)
            .filter { match ->
                val start = match.range.first
                val end = match.range.last + 1
                val insideEntity = excludedSpans.any { span -> start < span.end && end > span.start }
                !insideEntity && !isLikelyNonOtpBoundary(scanText, start, end, match.groupValues[1])
            }
            .map { it.groupValues[1] }
            .toMutableList()

        if (candidates.none { it.length == 6 }) {
            for (match in SEPARATED_SIX_DIGIT_REGEX.findAll(scanText)) {
                val start = match.range.first
                val end = match.range.last + 1
                val insideEntity = excludedSpans.any { span -> start < span.end && end > span.start }
                val compact = match.groupValues[1] + match.groupValues[2]
                if (!insideEntity && !isLikelyNonOtpBoundary(scanText, start, end, compact)) {
                    candidates.add(compact)
                }
            }
        }

        if (candidates.isEmpty()) return null
        // Prefer 6-digit codes, then 4/5/7/8-digit codes.
        return candidates.firstOrNull { it.length == 6 } ?: candidates.first()
    }

    private fun isLikelyNonOtpBoundary(text: String, start: Int, end: Int, value: String): Boolean {
        val prevChar = if (start > 0) text[start - 1] else ' '
        val nextChar = if (end < text.length) text[end] else ' '

        // Skip times (12:34), dates (12/11), hyphenated segments, decimals, currencies.
        if (prevChar == ':' || nextChar == ':' || prevChar == '/' || nextChar == '/') return true
        if (prevChar == '-' || nextChar == '-' || prevChar == '.') return true
        if (nextChar == '.' && end + 1 < text.length && text[end + 1].isDigit()) return true
        if (prevChar == '+' || prevChar == '¥' || prevChar == '￥' || prevChar == '$') return true
        if (nextChar == '年' || nextChar == '月' || nextChar == '日' || nextChar == '円' || nextChar == '時' || nextChar == '分') {
            return true
        }
        // Skip Japanese phone-like parenthesized subscriber runs such as (03)1234567
        if (value.startsWith("0") && value.length >= 7 && prevChar == ')') {
            return true
        }
        return false
    }
}
