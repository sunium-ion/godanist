package io.github.suniumion.godanist.extract

import com.google.i18n.phonenumbers.PhoneNumberUtil
import org.nibor.autolink.LinkExtractor
import org.nibor.autolink.LinkType
import java.util.EnumSet

internal enum class TextEntityType {
    URL,
    EMAIL,
    PHONE,
}

internal data class DetectedTextEntity(
    val type: TextEntityType,
    val start: Int,
    val end: Int,
    val value: String,
)

/**
 * Shared entity scanner powered by `autolink-java` (URLs & emails) and Google `libphonenumber`
 * (Japanese & international phone numbers), used by both clipboard extraction and OTP filtering.
 */
internal object TextEntityScanner {

    private val LINK_EXTRACTOR: LinkExtractor = LinkExtractor.builder()
        .linkTypes(EnumSet.of(LinkType.URL, LinkType.EMAIL))
        .build()

    private val COMPACT_PAREN_JP_PHONE_REGEX = Regex(
        """(?<![0-9])(?:0\d{1,4}\(\d{1,4}\)\d{4}|\(0\d{1,4}\)\s*\d{1,4}-\d{4})(?![0-9])""",
    )

    fun scan(rawText: String): List<DetectedTextEntity> {
        if (rawText.isBlank()) return emptyList()

        val matches = ArrayList<DetectedTextEntity>()

        // 1. URLs & Emails via autolink-java
        val linkScanText = TextWidthNormalizer.toUrlEmailScanText(rawText)
        val links = LINK_EXTRACTOR.extractLinks(linkScanText).toList()

        for (span in links) {
            if (span.type != LinkType.URL) continue
            val value = rawText.substring(span.beginIndex, span.endIndex)
            if (!isValidHttpUrlHost(value)) continue
            matches.add(DetectedTextEntity(TextEntityType.URL, span.beginIndex, span.endIndex, value))
        }

        for (span in links) {
            if (span.type != LinkType.EMAIL) continue
            if (overlapsAny(matches, span.beginIndex, span.endIndex)) continue
            val value = rawText.substring(span.beginIndex, span.endIndex)
            matches.add(DetectedTextEntity(TextEntityType.EMAIL, span.beginIndex, span.endIndex, value))
        }

        // 2. Phone numbers via Google libphonenumber
        val phoneScanText = TextWidthNormalizer.toPhoneAndDigitScanText(rawText)
        val phoneUtil = PhoneNumberUtil.getInstance()

        for (match in phoneUtil.findNumbers(phoneScanText, "JP", PhoneNumberUtil.Leniency.POSSIBLE, Long.MAX_VALUE)) {
            val start = match.start()
            val end = match.end()
            if (overlapsAny(matches, start, end)) continue
            if (!hasCleanPhoneBoundaries(phoneScanText, start, end)) continue

            val candidate = phoneScanText.substring(start, end).trim(' ', '-')
            val digits = candidate.filter { it in '0'..'9' }
            if (!isAcceptedPhoneShape(candidate, digits)) continue

            val hasSeparator = candidate.any { it == '-' || it == '(' || it == ')' || it == ' ' || it == '+' }
            if (!hasSeparator && (!isUnseparatedJpMobileOrSpecial(digits) || !phoneUtil.isValidNumber(match.number()))) {
                continue
            }

            matches.add(DetectedTextEntity(TextEntityType.PHONE, start, end, candidate))
        }

        // Supplementary pass for compact Japanese parenthesis notations (e.g. 03(2222)3333, (06) 4444-5555)
        for (m in COMPACT_PAREN_JP_PHONE_REGEX.findAll(phoneScanText)) {
            val start = m.range.first
            val end = m.range.last + 1
            if (overlapsAny(matches, start, end)) continue
            if (!hasCleanPhoneBoundaries(phoneScanText, start, end)) continue
            val candidate = m.value
            val parsed = runCatching { phoneUtil.parse(candidate, "JP") }.getOrNull() ?: continue
            if (!phoneUtil.isPossibleNumber(parsed)) continue
            matches.add(DetectedTextEntity(TextEntityType.PHONE, start, end, candidate))
        }

        matches.sortBy { it.start }
        return matches
    }

    private fun overlapsAny(existing: List<DetectedTextEntity>, start: Int, end: Int): Boolean =
        existing.any { start < it.end && end > it.start }

    private fun isValidHttpUrlHost(url: String): Boolean {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0 || schemeEnd + 3 >= url.length) return false
        val scheme = url.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return false
        val afterScheme = url.substring(schemeEnd + 3)
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isEmpty()) return false
        val hostNoPort = host.substringBefore(':')
        return hostNoPort == "localhost" || hostNoPort.contains('.')
    }

    private fun hasCleanPhoneBoundaries(text: String, start: Int, end: Int): Boolean {
        if (start > 0) {
            val prev = text[start - 1]
            if (isAsciiAlphaNum(prev) || prev == '.' || prev == '_' || prev == '/') {
                return false
            }
        }
        if (end < text.length) {
            val next = text[end]
            if (isAsciiAlphaNum(next) || next == '.' || next == '_' || next == '/') {
                return false
            }
        }
        return true
    }

    private fun isAcceptedPhoneShape(candidate: String, digits: String): Boolean {
        if (candidate.isEmpty()) return false
        val openParens = candidate.count { it == '(' }
        val closeParens = candidate.count { it == ')' }
        if (openParens != closeParens || openParens > 1) return false

        if (candidate.startsWith('+')) {
            if (candidate.indexOf('+', startIndex = 1) >= 0) return false
            return digits.length in 10..15
        }
        if (!digits.startsWith('0') || digits.startsWith("00")) return false
        return digits.length == 10 || digits.length == 11
    }

    private fun isUnseparatedJpMobileOrSpecial(digits: String): Boolean =
        when (digits.length) {
            10 -> digits.startsWith("0120") || digits.startsWith("0570")
            11 -> digits.startsWith("090") ||
                digits.startsWith("080") ||
                digits.startsWith("070") ||
                digits.startsWith("050") ||
                digits.startsWith("0800")
            else -> false
        }

    private fun isAsciiAlphaNum(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'z' || ch in 'A'..'Z'
}
