package io.github.suniumion.godanist.keyboard.number

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberPadModeTest {

    @Test
    fun mapsNumericPhoneAndDatetimeInputTypes() {
        assertEquals(
            NumberPadMode.NUMBER,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_NUMBER),
        )
        assertEquals(
            NumberPadMode.NUMBER,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL),
        )
        assertEquals(
            NumberPadMode.NUMBER,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED),
        )
        assertEquals(
            NumberPadMode.NUMBER,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD),
        )

        assertEquals(
            NumberPadMode.PHONE,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_PHONE),
        )

        assertEquals(
            NumberPadMode.DATETIME,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_DATETIME),
        )
        assertEquals(
            NumberPadMode.DATETIME,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE),
        )
        assertEquals(
            NumberPadMode.DATETIME,
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME),
        )
    }

    @Test
    fun returnsNullForNonNumericInputTypes() {
        assertNull(NumberPadMode.fromInputType(0))
        assertNull(NumberPadMode.fromInputType(InputType.TYPE_CLASS_TEXT))
        assertNull(
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
        )
        assertNull(
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
        )
        assertNull(
            NumberPadMode.fromInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI),
        )
    }
}
