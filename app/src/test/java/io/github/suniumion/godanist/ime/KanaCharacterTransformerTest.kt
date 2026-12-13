package io.github.suniumion.godanist.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KanaCharacterTransformerTest {

    @Test
    fun cycleRotatesKanaModifiersCorrectly() {
        assertEquals('ぁ', KanaCharacterTransformer.transform('あ', KanaModifierKind.CYCLE))
        assertEquals('あ', KanaCharacterTransformer.transform('ぁ', KanaModifierKind.CYCLE))

        assertEquals('ぅ', KanaCharacterTransformer.transform('う', KanaModifierKind.CYCLE))
        assertEquals('ゔ', KanaCharacterTransformer.transform('ぅ', KanaModifierKind.CYCLE))
        assertEquals('う', KanaCharacterTransformer.transform('ゔ', KanaModifierKind.CYCLE))

        assertEquals('っ', KanaCharacterTransformer.transform('つ', KanaModifierKind.CYCLE))
        assertEquals('づ', KanaCharacterTransformer.transform('っ', KanaModifierKind.CYCLE))
        assertEquals('つ', KanaCharacterTransformer.transform('づ', KanaModifierKind.CYCLE))

        assertEquals('ば', KanaCharacterTransformer.transform('は', KanaModifierKind.CYCLE))
        assertEquals('ぱ', KanaCharacterTransformer.transform('ば', KanaModifierKind.CYCLE))
        assertEquals('は', KanaCharacterTransformer.transform('ぱ', KanaModifierKind.CYCLE))

        assertEquals('ゞ', KanaCharacterTransformer.transform('ゝ', KanaModifierKind.CYCLE))
        assertEquals('ヾ', KanaCharacterTransformer.transform('ヽ', KanaModifierKind.CYCLE))
        assertNull(KanaCharacterTransformer.transform('ん', KanaModifierKind.CYCLE))
    }

    @Test
    fun directDakutenHandakutenAndSmallTransformsWork() {
        assertEquals('が', KanaCharacterTransformer.transform('か', KanaModifierKind.DAKUTEN))
        assertEquals('ば', KanaCharacterTransformer.transform('ぱ', KanaModifierKind.DAKUTEN))
        assertNull(KanaCharacterTransformer.transform('あ', KanaModifierKind.DAKUTEN))

        assertEquals('ぱ', KanaCharacterTransformer.transform('は', KanaModifierKind.HANDAKUTEN))
        assertEquals('は', KanaCharacterTransformer.transform('ぱ', KanaModifierKind.HANDAKUTEN))
        assertNull(KanaCharacterTransformer.transform('か', KanaModifierKind.HANDAKUTEN))

        assertEquals('っ', KanaCharacterTransformer.transform('づ', KanaModifierKind.SMALL))
        assertEquals('ヵ', KanaCharacterTransformer.transform('か', KanaModifierKind.SMALL))
        assertEquals('ヶ', KanaCharacterTransformer.transform('け', KanaModifierKind.SMALL))
        assertNull(KanaCharacterTransformer.transform('さ', KanaModifierKind.SMALL))
    }
}
