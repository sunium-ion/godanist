package io.github.suniumion.godanist.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeEditorControllerTest {

    @Test
    fun shouldOfferOtpBlocksIncognitoPasswordsUrisAndEmails() {
        val normalText = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val numberPin = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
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
        val noPersonalized = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }

        assertTrue(ImeEditorController.shouldOfferOtp(normalText, isTemporaryIncognito = false))
        assertTrue(ImeEditorController.shouldOfferOtp(numberPin, isTemporaryIncognito = false))

        assertFalse(ImeEditorController.shouldOfferOtp(normalText, isTemporaryIncognito = true))
        assertFalse(ImeEditorController.shouldOfferOtp(password, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(numberPassword, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(uriField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(emailField, isTemporaryIncognito = false))
        assertFalse(ImeEditorController.shouldOfferOtp(noPersonalized, isTemporaryIncognito = false))
    }
}
