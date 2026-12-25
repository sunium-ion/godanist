package io.github.suniumion.godanist.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import io.github.suniumion.godanist.settings.ClipboardRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeEditorControllerTest {

    @Test
    fun shouldOfferOtpAllowsSingleLineTextWebEditNumberAndPhone() {
        val normalText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val webEditText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        }
        val numberPin = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val phoneOtp = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_PHONE
        }

        assertTrue(ImeEditorController.shouldOfferOtp(normalText, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.shouldOfferOtp(webEditText, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.shouldOfferOtp(numberPin, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.shouldOfferOtp(phoneOtp, isTemporaryIncognito = false))
    }

    @Test
    fun shouldOfferOtpBlocksNullIncognitoPasswordsUrisEmailsMultiLineAndMessageFields() {
        val untypedField = EditorInfo().apply {
            inputType = InputType.TYPE_NULL
        }
        val dateTimeField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_DATETIME
        }
        val normalText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val multiLineText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val imeMultiLineText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE
        }
        val longMessageField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE
        }
        val shortMessageField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
        }
        val emailSubjectField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT
        }
        val password = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val numberPassword = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val uriField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val emailField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val webEmailField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        }
        val postalField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS
        }
        val personNameField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
        }
        val filterField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_FILTER
        }
        val noPersonalized = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }

        assertFalse(ImeEditorController.shouldOfferOtp(null, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(untypedField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(dateTimeField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(normalText, isTemporaryIncognito = true))
        assertFalse(ImeEditorController.shouldOfferOtp(multiLineText, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(imeMultiLineText, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(longMessageField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(shortMessageField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(emailSubjectField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(password, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(numberPassword, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(uriField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(emailField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(webEmailField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(postalField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(personNameField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(filterField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(noPersonalized, isTemporaryIncognito = false))
    }

    @Test
    fun isIncognitoEditorDistinguishesClassSpecificVariationBits() {
        val uriField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val numberPassword = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val webPassword = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }

        assertFalse(ImeEditorController.isIncognitoEditor(uriField, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.isIncognitoEditor(numberPassword, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.isIncognitoEditor(webPassword, isTemporaryIncognito = false))
    }

    @Test
    fun isShortReconvertibleSelectionEnforcesLengthScriptAndPreeditRules() {
        assertTrue(ImeEditorController.isShortReconvertibleSelection("漢字", hasPreedit = false, isJapaneseMode = true))
        assertTrue(ImeEditorController.isShortReconvertibleSelection("nihongo", hasPreedit = false, isJapaneseMode = true))
        assertTrue(
            ImeEditorController.isShortReconvertibleSelection(
                "あ".repeat(ImeEditorController.MAX_SPACE_RECONVERT_CODE_POINTS),
                hasPreedit = false,
                isJapaneseMode = true,
            ),
        )
        assertFalse(
            ImeEditorController.isShortReconvertibleSelection(
                "あ".repeat(ImeEditorController.MAX_SPACE_RECONVERT_CODE_POINTS + 1),
                hasPreedit = false,
                isJapaneseMode = true,
            ),
        )
        assertFalse(ImeEditorController.isShortReconvertibleSelection("", hasPreedit = false, isJapaneseMode = true))
        assertFalse(ImeEditorController.isShortReconvertibleSelection("   ", hasPreedit = false, isJapaneseMode = true))
        assertFalse(ImeEditorController.isShortReconvertibleSelection("漢字\n次行", hasPreedit = false, isJapaneseMode = true))
        assertFalse(ImeEditorController.isShortReconvertibleSelection("漢字\t次", hasPreedit = false, isJapaneseMode = true))
        assertFalse(ImeEditorController.isShortReconvertibleSelection("漢字", hasPreedit = true, isJapaneseMode = true))

        // In English mode, only selections containing Japanese script trigger Space-to-reconvert
        assertFalse(ImeEditorController.isShortReconvertibleSelection("hello", hasPreedit = false, isJapaneseMode = false))
        assertTrue(ImeEditorController.isShortReconvertibleSelection("かんじ", hasPreedit = false, isJapaneseMode = false))
        assertTrue(ImeEditorController.isShortReconvertibleSelection("漢字", hasPreedit = false, isJapaneseMode = false))
        assertTrue(ImeEditorController.isShortReconvertibleSelection("abcカタカナ", hasPreedit = false, isJapaneseMode = false))
    }

    @Test
    fun canMoveCursorVerticallySupportsMultiLineFlagsLongMessageWebAndNewlines() {
        val singleLine = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        val multiLine = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val imeMultiLine = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE
        }
        val longMessage = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE
        }
        val webTextarea = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            imeOptions = EditorInfo.IME_ACTION_NONE
        }
        val webSearchBox = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val numberField = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        assertFalse(ImeEditorController.canMoveCursorVertically(singleLine, hasNewline = false))
        assertTrue(ImeEditorController.canMoveCursorVertically(singleLine, hasNewline = true))
        assertTrue(ImeEditorController.canMoveCursorVertically(multiLine, hasNewline = false))
        assertTrue(ImeEditorController.canMoveCursorVertically(imeMultiLine, hasNewline = false))
        assertTrue(ImeEditorController.canMoveCursorVertically(longMessage, hasNewline = false))
        assertTrue(ImeEditorController.canMoveCursorVertically(webTextarea, hasNewline = false))
        assertFalse(ImeEditorController.canMoveCursorVertically(webSearchBox, hasNewline = false))
        assertFalse(ImeEditorController.canMoveCursorVertically(numberField, hasNewline = false))
    }

    @Test
    fun shouldObserveClipboardRequiresVisibleNonIncognitoViewAndRetentionEnabled() {
        assertFalse(
            ImeEditorController.shouldObserveClipboard(
                retention = ClipboardRetention.TWENTY_FOUR_HOURS,
                isIncognito = false,
                isInputViewActive = false,
            ),
        )
        assertFalse(
            ImeEditorController.shouldObserveClipboard(
                retention = ClipboardRetention.TWENTY_FOUR_HOURS,
                isIncognito = true,
                isInputViewActive = true,
            ),
        )
        assertFalse(
            ImeEditorController.shouldObserveClipboard(
                retention = ClipboardRetention.OFF,
                isIncognito = false,
                isInputViewActive = true,
            ),
        )
        assertTrue(
            ImeEditorController.shouldObserveClipboard(
                retention = ClipboardRetention.TWENTY_FOUR_HOURS,
                isIncognito = false,
                isInputViewActive = true,
            ),
        )
    }

    @Test
    fun extractPrecedingTextBeforePreeditDropsComposingSuffix() {
        assertEquals("東京", ImeEditorController.extractPrecedingTextBeforePreedit("東京か", 1))
        assertEquals("", ImeEditorController.extractPrecedingTextBeforePreedit("か", 1))
        assertEquals("今日", ImeEditorController.extractPrecedingTextBeforePreedit("今日はあ", 2))
        assertEquals("", ImeEditorController.extractPrecedingTextBeforePreedit("あ", 2))
        assertEquals("東京", ImeEditorController.extractPrecedingTextBeforePreedit("東京", 0))
    }

    @Test
    fun computeBackspaceDeleteLengthPreservesSurrogatePairsAndGraphemeClusters() {
        assertEquals(1, ImeEditorController.computeBackspaceDeleteLength(null))
        assertEquals(1, ImeEditorController.computeBackspaceDeleteLength(""))
        assertEquals(1, ImeEditorController.computeBackspaceDeleteLength("abc"))
        assertEquals(1, ImeEditorController.computeBackspaceDeleteLength("あいう"))
        assertEquals(2, ImeEditorController.computeBackspaceDeleteLength("a\uD83D\uDE00"))
        assertEquals(2, ImeEditorController.computeBackspaceDeleteLength("\uD83D\uDE00\uD83D\uDE01"))
        assertEquals(2, ImeEditorController.computeBackspaceDeleteLength("a\u2764\uFE0F"))
        assertEquals(2, ImeEditorController.computeBackspaceDeleteLength("ae\u0301"))
        assertEquals(2, ImeEditorController.computeBackspaceDeleteLength("a\r\n"))
    }

    @Test
    fun buildPrecedingTextAfterCommitHandlesLaggyAndSynchronousEditors() {
        assertEquals(
            "確認しました",
            ImeEditorController.buildPrecedingTextAfterCommit("確認", "しました", "確認しました"),
        )
        assertEquals(
            "確認しました",
            ImeEditorController.buildPrecedingTextAfterCommit("確認", "しました", "確認"),
        )
        assertEquals(
            "確認確認",
            ImeEditorController.buildPrecedingTextAfterCommit("確認", "確認", "確認"),
        )
        assertEquals(
            "確認確認",
            ImeEditorController.buildPrecedingTextAfterCommit("確認", "確認", "確認確認"),
        )
        assertEquals(
            "東京",
            ImeEditorController.buildPrecedingTextAfterCommit("", "東京", ""),
        )
        assertEquals(
            "あいうえ",
            ImeEditorController.buildPrecedingTextAfterCommit("かき", "あいうえ", "かき", maxLength = 4),
        )
    }
}
