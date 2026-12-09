package io.github.suniumion.godanist.mozc

import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType

data class UserDictionaryPosOption(
    val pos: PosType,
    val label: String,
)

object UserDictionaryPos {

    val options: List<UserDictionaryPosOption> = listOf(
        UserDictionaryPosOption(PosType.NOUN, "名詞"),
        UserDictionaryPosOption(PosType.ABBREVIATION, "短縮よみ"),
        UserDictionaryPosOption(PosType.SUGGESTION_ONLY, "サジェストのみ"),
        UserDictionaryPosOption(PosType.PROPER_NOUN, "固有名詞"),
        UserDictionaryPosOption(PosType.PERSONAL_NAME, "人名"),
        UserDictionaryPosOption(PosType.FAMILY_NAME, "姓"),
        UserDictionaryPosOption(PosType.FIRST_NAME, "名"),
        UserDictionaryPosOption(PosType.ORGANIZATION_NAME, "組織"),
        UserDictionaryPosOption(PosType.PLACE_NAME, "地名"),
        UserDictionaryPosOption(PosType.SA_IRREGULAR_CONJUGATION_NOUN, "名詞サ変"),
        UserDictionaryPosOption(PosType.ADJECTIVE_VERBAL_NOUN, "名詞形動"),
        UserDictionaryPosOption(PosType.NUMBER, "数"),
        UserDictionaryPosOption(PosType.ALPHABET, "アルファベット"),
        UserDictionaryPosOption(PosType.SYMBOL, "記号"),
        UserDictionaryPosOption(PosType.EMOTICON, "顔文字"),
        UserDictionaryPosOption(PosType.ADVERB, "副詞"),
        UserDictionaryPosOption(PosType.PRENOUN_ADJECTIVAL, "連体詞"),
        UserDictionaryPosOption(PosType.CONJUNCTION, "接続詞"),
        UserDictionaryPosOption(PosType.INTERJECTION, "感動詞"),
        UserDictionaryPosOption(PosType.PREFIX, "接頭語"),
        UserDictionaryPosOption(PosType.COUNTER_SUFFIX, "助数詞"),
        UserDictionaryPosOption(PosType.GENERIC_SUFFIX, "接尾一般"),
        UserDictionaryPosOption(PosType.PERSON_NAME_SUFFIX, "接尾人名"),
        UserDictionaryPosOption(PosType.PLACE_NAME_SUFFIX, "接尾地名"),
        UserDictionaryPosOption(PosType.WA_GROUP1_VERB, "動詞ワ行五段"),
        UserDictionaryPosOption(PosType.KA_GROUP1_VERB, "動詞カ行五段"),
        UserDictionaryPosOption(PosType.SA_GROUP1_VERB, "動詞サ行五段"),
        UserDictionaryPosOption(PosType.TA_GROUP1_VERB, "動詞タ行五段"),
        UserDictionaryPosOption(PosType.NA_GROUP1_VERB, "動詞ナ行五段"),
        UserDictionaryPosOption(PosType.MA_GROUP1_VERB, "動詞マ行五段"),
        UserDictionaryPosOption(PosType.RA_GROUP1_VERB, "動詞ラ行五段"),
        UserDictionaryPosOption(PosType.GA_GROUP1_VERB, "動詞ガ行五段"),
        UserDictionaryPosOption(PosType.BA_GROUP1_VERB, "動詞バ行五段"),
        UserDictionaryPosOption(PosType.HA_GROUP1_VERB, "動詞ハ行五段"),
        UserDictionaryPosOption(PosType.GROUP2_VERB, "動詞一段"),
        UserDictionaryPosOption(PosType.KURU_GROUP3_VERB, "動詞カ変"),
        UserDictionaryPosOption(PosType.SURU_GROUP3_VERB, "動詞サ変"),
        UserDictionaryPosOption(PosType.ZURU_GROUP3_VERB, "動詞ザ変"),
        UserDictionaryPosOption(PosType.RU_GROUP3_VERB, "動詞ラ変"),
        UserDictionaryPosOption(PosType.ADJECTIVE, "形容詞"),
        UserDictionaryPosOption(PosType.SENTENCE_ENDING_PARTICLE, "終助詞"),
        UserDictionaryPosOption(PosType.PUNCTUATION, "句読点"),
        UserDictionaryPosOption(PosType.FREE_STANDING_WORD, "独立語"),
        UserDictionaryPosOption(PosType.SUPPRESSION_WORD, "抑制単語"),
    )

    private val labelByPos: Map<PosType, String> = options.associate { it.pos to it.label }

    private val posByLabel: Map<String, PosType> = buildMap {
        for (option in options) {
            put(option.label, option.pos)
        }
        put("品詞なし", PosType.NO_POS)
        put("サ変名詞", PosType.SA_IRREGULAR_CONJUGATION_NOUN)
        put("形容動詞", PosType.ADJECTIVE_VERBAL_NOUN)
    }

    fun labelOf(pos: PosType): String = labelByPos[pos] ?: "名詞"

    fun indexOf(pos: PosType): Int = options.indexOfFirst { it.pos == pos }.let { if (it >= 0) it else 0 }

    fun parse(nameOrLabel: String): PosType {
        val trimmed = nameOrLabel.trim()
        if (trimmed.isEmpty()) return PosType.NOUN
        posByLabel[trimmed]?.let { return it }
        return PosType.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            ?: PosType.NOUN
    }
}
