package io.github.suniumion.godanist.keyboard.number

import android.text.InputType

enum class NumberPadMode {
    NUMBER,
    PHONE,
    DATETIME;

    companion object {
        fun fromInputType(inputType: Int): NumberPadMode? = when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> NUMBER
            InputType.TYPE_CLASS_PHONE -> PHONE
            InputType.TYPE_CLASS_DATETIME -> DATETIME
            else -> null
        }
    }
}

enum class NumberCommand {
    BACKSPACE,
    SPACE,
    ENTER,
    SWITCH_TO_TEXT,
}
