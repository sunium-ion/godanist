package io.github.suniumion.godanist.ime

internal enum class KanaModifierKind {
    CYCLE,
    DAKUTEN,
    HANDAKUTEN,
    SMALL,
}

internal object KanaCharacterTransformer {

    private val cycleMap = mapOf(
        'あ' to 'ぁ', 'ぁ' to 'あ',
        'い' to 'ぃ', 'ぃ' to 'い',
        'う' to 'ぅ', 'ぅ' to 'ゔ', 'ゔ' to 'う',
        'え' to 'ぇ', 'ぇ' to 'え',
        'お' to 'ぉ', 'ぉ' to 'お',
        'か' to 'が', 'が' to 'か',
        'き' to 'ぎ', 'ぎ' to 'き',
        'く' to 'ぐ', 'ぐ' to 'く',
        'け' to 'げ', 'げ' to 'け',
        'こ' to 'ご', 'ご' to 'こ',
        'さ' to 'ざ', 'ざ' to 'さ',
        'し' to 'じ', 'じ' to 'し',
        'す' to 'ず', 'ず' to 'す',
        'せ' to 'ぜ', 'ぜ' to 'せ',
        'そ' to 'ぞ', 'ぞ' to 'そ',
        'た' to 'だ', 'だ' to 'た',
        'ち' to 'ぢ', 'ぢ' to 'ち',
        'つ' to 'っ', 'っ' to 'づ', 'づ' to 'つ',
        'て' to 'で', 'で' to 'て',
        'と' to 'ど', 'ど' to 'と',
        'は' to 'ば', 'ば' to 'ぱ', 'ぱ' to 'は',
        'ひ' to 'び', 'び' to 'ぴ', 'ぴ' to 'ひ',
        'ふ' to 'ぶ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
        'へ' to 'べ', 'べ' to 'ぺ', 'ぺ' to 'へ',
        'ほ' to 'ぼ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
        'や' to 'ゃ', 'ゃ' to 'や',
        'ゆ' to 'ゅ', 'ゅ' to 'ゆ',
        'よ' to 'ょ', 'ょ' to 'よ',
        'わ' to 'ゎ', 'ゎ' to 'わ',
        'ゝ' to 'ゞ', 'ゞ' to 'ゝ',
        'ヽ' to 'ヾ', 'ヾ' to 'ヽ',
    )

    private val dakutenMap = mapOf(
        'う' to 'ゔ', 'ゔ' to 'う',
        'か' to 'が', 'が' to 'か', 'き' to 'ぎ', 'ぎ' to 'き', 'く' to 'ぐ', 'ぐ' to 'く', 'け' to 'げ', 'げ' to 'け', 'こ' to 'ご', 'ご' to 'こ',
        'さ' to 'ざ', 'ざ' to 'さ', 'し' to 'じ', 'じ' to 'し', 'す' to 'ず', 'ず' to 'す', 'せ' to 'ぜ', 'ぜ' to 'せ', 'そ' to 'ぞ', 'ぞ' to 'そ',
        'た' to 'だ', 'だ' to 'た', 'ち' to 'ぢ', 'ぢ' to 'ち', 'つ' to 'づ', 'づ' to 'つ', 'て' to 'で', 'で' to 'て', 'と' to 'ど', 'ど' to 'と',
        'は' to 'ば', 'ば' to 'は', 'ぱ' to 'ば',
        'ひ' to 'び', 'び' to 'ひ', 'ぴ' to 'び',
        'ふ' to 'ぶ', 'ぶ' to 'ふ', 'ぷ' to 'ぶ',
        'へ' to 'べ', 'べ' to 'へ', 'ぺ' to 'べ',
        'ほ' to 'ぼ', 'ぼ' to 'ほ', 'ぽ' to 'ぼ',
    )

    private val handakutenMap = mapOf(
        'は' to 'ぱ', 'ば' to 'ぱ', 'ぱ' to 'は',
        'ひ' to 'ぴ', 'び' to 'ぴ', 'ぴ' to 'ひ',
        'ふ' to 'ぷ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
        'へ' to 'ぺ', 'べ' to 'ぺ', 'ぺ' to 'へ',
        'ほ' to 'ぽ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
    )

    private val smallMap = mapOf(
        'あ' to 'ぁ', 'ぁ' to 'あ', 'い' to 'ぃ', 'ぃ' to 'い', 'う' to 'ぅ', 'ぅ' to 'う', 'え' to 'ぇ', 'ぇ' to 'え', 'お' to 'ぉ', 'ぉ' to 'お',
        'つ' to 'っ', 'っ' to 'つ', 'づ' to 'っ',
        'や' to 'ゃ', 'ゃ' to 'や', 'ゆ' to 'ゅ', 'ゅ' to 'ゆ', 'よ' to 'ょ', 'ょ' to 'よ',
        'わ' to 'ゎ', 'ゎ' to 'わ',
        'か' to 'ヵ', 'ヵ' to 'か', 'け' to 'ヶ', 'ヶ' to 'け',
    )

    fun transform(ch: Char, kind: KanaModifierKind): Char? = when (kind) {
        KanaModifierKind.CYCLE -> cycleMap[ch]
        KanaModifierKind.DAKUTEN -> dakutenMap[ch]
        KanaModifierKind.HANDAKUTEN -> handakutenMap[ch]
        KanaModifierKind.SMALL -> smallMap[ch]
    }
}
