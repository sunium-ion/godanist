package io.github.suniumion.godanist.mozc

/**
 * Lightweight offline next-word predictor for general Japanese words,
 * covering inflectional endings (活用語尾), case particles (格助詞), and common continuations.
 *
 * OSS Mozc's built-in zero_query_dict covers fixed phrases, greetings, and numbers,
 * plus user-learned history, but returns no candidates for arbitrary general nouns/verbs/adjectives.
 * This predictor supplements Mozc's NWP output and `NextWordHistoryStore`.
 */
object GeneralNextWordPredictor {

    private val STOP_CHARS = setOf(
        '。', '、', '！', '？', '!', '?', '.', ',', '．', '，', '…',
        '「', '『', '（', '(', '[', '【', '〈', '《', ' ', '　', '\n', '\r', '\t',
    )

    private val CLOSING_BRACKETS = setOf('」', '』', '）', ')', ']', '】', '〉', '》')

    private val POLITE_ENDINGS = listOf(
        "ませんでした", "ましょう", "ました", "ません", "でした", "ます", "です",
    )

    // 撥音便 (ん -> で/だ) verb stems (explicit list to avoid matching さん/ちゃん/ごはん/パン等)
    private val HATSUONBIN_STEMS = listOf(
        "読ん", "よん", "飲ん", "のん", "休ん", "やすん", "住ん", "すん", "進ん", "すすん",
        "楽しん", "たのしん", "頼ん", "たのん", "選ん", "えらん", "遊ん", "あそん",
        "運ん", "はこん", "学ん", "まなん", "飛ん", "とん", "呼ん", "死ん", "しん",
        "踏ん", "ふん", "組ん", "くん", "積ん", "つん", "包ん", "つつん", "噛ん", "かん",
        "悩ん", "なやん", "並ん", "ならん", "結ん", "むすん", "転ん", "ころん",
        "喜ん", "よろこん", "叫ん", "さけん", "沈ん", "しずん", "盗ん", "ぬすん",
        "掴ん", "つかん", "絡ん", "からん", "恨ん", "うらん", "惜しん", "おしん",
        "滲ん", "にじん", "歪ん", "ゆがん", "窪ん", "くぼん", "萎ん", "しぼん",
    )

    // カ行イ音便 (い -> て/た)
    private val KA_IONBIN_STEMS = listOf(
        "書い", "聞い", "歩い", "働い", "動い", "届い", "気づい", "気付い", "開い",
        "置い", "引い", "弾い", "描い", "吹い", "泣い", "抜い", "磨い", "叩い",
        "焼い", "着い", "付い", "続い", "驚い", "輝い", "響い", "抱い", "向い",
        "覗い", "省い", "乾い", "砕い", "招い", "導い", "履い", "掃い", "撒い",
        "巻い", "蒔い", "説い", "解い", "溶い", "突い", "貫い", "築い", "頷い",
        "かい", "きい", "あるい", "はたら", "うごい", "とどい", "きづい", "ひら",
    )

    // ガ行イ音便 (い -> で/だ)
    private val GA_IONBIN_STEMS = listOf(
        "泳い", "およい", "急い", "いそい", "脱い", "ぬい", "繋い", "つない",
        "防い", "ふせい", "注い", "そそい", "稼い", "かせい", "騒い", "さわい",
        "仰い", "あお", "凌い", "しのい", "嗅い", "かい", "研い", "とい",
    )

    // 一段動詞 連用形語幹
    private val ICHIDAN_RENYOU_STEMS = listOf(
        "食べ", "見", "寝", "起き", "調べ", "考え", "教え", "覚え", "忘れ", "決め",
        "変え", "続け", "始め", "終え", "開け", "閉め", "付け", "つけ", "掛け", "かけ",
        "入れ", "見つけ", "見せ", "伝え", "答え", "助け", "上げ", "下げ", "広げ",
        "まとめ", "比べ", "慣れ", "疲れ", "壊れ", "生まれ", "離れ", "遅れ", "信じ",
        "感じ", "閉じ", "過ぎ", "足り", "借り", "降り", "落ち", "でき", "出来",
        "浴び", "伸び", "生き", "逃げ", "投げ", "建て", "育て", "捨て", "触れ",
        "調べ", "数え", "揃え", "迎え", "抑え", "支え", "抱え", "重ね", "尋ね",
        "たべ", "おぼえ", "わすれ", "かんがえ", "おしえ", "きめ", "かえ", "つづけ",
    )

    // 五段動詞 連用形語幹
    private val GODAN_RENYOU_STEMS = listOf(
        "行き", "書き", "聞き", "働き", "歩き", "動き", "話し", "出し", "消し", "直し",
        "戻し", "探し", "渡し", "試し", "待ち", "持ち", "立ち", "勝ち", "読み", "飲み",
        "休み", "住み", "進み", "楽しみ", "頼み", "選び", "遊び", "運び", "学び",
        "飛び", "呼び", "買い", "会い", "使い", "思い", "言い", "笑い", "洗い",
        "手伝い", "払い", "迷い", "違い", "知り", "分かり", "わかり", "作り", "取り",
        "帰り", "入り", "終わり", "始まり", "変わり", "決まり", "集まり", "止まり",
        "残り", "送り", "守り", "座り", "走り", "乗り", "切り", "売り", "降り",
        "いき", "かき", "きき", "はなし", "まち", "もち", "よみ", "のみ", "やすみ",
        "かい", "あい", "つかい", "おもい", "しり", "つくり", "かえり", "はいり",
    )

    private val VOLITIONAL_STEMS = listOf(
        "しよう", "行こう", "食べよう", "見よう", "作ろう", "考えよう", "帰ろう",
        "飲もう", "休もう", "話そう", "書こう", "読もう", "待とう", "始めよう",
    )

    private val KU_FORM_ADJECTIVES = listOf(
        "高く", "安く", "大きく", "小さく", "新しく", "早く", "速く", "遅く",
        "多く", "少なく", "良く", "よく", "悪く", "難しく", "楽しく", "嬉しく",
        "面白く", "すごく", "おいしく", "美味しく", "忙しく", "近く", "遠く",
        "広く", "狭く", "長く", "短く", "強く", "弱く", "軽く", "重く",
        "明るく", "暗く", "暖かく", "涼しく", "寒く", "暑く", "冷たく", "優しく",
        "なく", "たく", "やすく", "にくく", "らしく", "っぽく",
    )

    private val I_ADJECTIVES = listOf(
        "高い", "安い", "大きい", "小さい", "新しい", "古い", "早い", "速い", "遅い",
        "多い", "少ない", "良い", "いい", "悪い", "難しい", "易しい", "楽しい", "嬉しい",
        "面白い", "すごい", "おいしい", "美味しい", "忙しい", "近い", "遠い", "広い",
        "狭い", "長い", "短い", "強い", "弱い", "軽い", "重い", "明るい", "暗い",
        "暖かい", "涼しい", "寒い", "暑い", "冷たい", "優しい", "厳しい", "正しい",
        "素晴らしい", "かわいい", "可愛い", "かっこいい", "格好いい", "危ない", "眠い",
        "痛い", "辛い", "甘い", "酸っぱい", "苦い", "しょっぱい", "若い", "美しい",
    )

    private val I_ADJECTIVE_DERIVATIVE_SUFFIXES = listOf(
        "やすい", "にくい", "らしい", "っぽい", "づらい",
    )

    private val NA_ADJECTIVES = listOf(
        "便利", "不便", "簡単", "複雑", "単純", "大切", "重要", "必要", "不要",
        "大丈夫", "好き", "嫌い", "大好き", "きれい", "綺麗", "静か", "賑やか",
        "元気", "大変", "無理", "普通", "特別", "正確", "自然", "安全", "危険",
        "快適", "微妙", "最高", "最悪", "有名", "親切", "丁寧", "自由", "可能",
        "不可能", "十分", "不十分", "不満", "不安", "心配", "残念", "不思議",
        "上手", "下手", "得意", "苦手", "真面目", "素直", "素敵", "明確",
        "具体的", "基本的", "一般的", "現実的", "効果的", "積極的", "消極的",
        "平和", "健康", "幸せ", "豊富", "完璧", "新鮮", "清潔", "曖昧", "丁寧",
    )

    private val DEMONSTRATIVE_MAP = listOf(
        listOf("これ", "それ", "あれ", "どれ") to listOf("は", "が", "を", "の", "で", "に", "も", "なら", "って", "です"),
        listOf("ここ", "そこ", "あそこ", "どこ") to listOf("は", "に", "で", "から", "まで", "の", "へ", "も", "です"),
        listOf("私", "わたし", "僕", "ぼく", "俺", "おれ", "みんな", "自分", "彼", "彼女", "友達", "家族") to
            listOf("は", "が", "の", "も", "に", "と", "を", "へ", "って"),
    )

    private val TEMPORAL_SUFFIXES = listOf(
        "今日", "明日", "昨日", "明後日", "一昨日",
        "今週", "来週", "先週", "今月", "来月", "先月",
        "今年", "来年", "去年", "昨年", "毎日", "毎週", "毎月", "毎年",
        "最近", "今回", "次回", "前回", "午前", "午後", "朝", "昼", "夜", "夕方", "今朝", "今夜",
    )

    private val PLACE_SUFFIXES = listOf(
        "東京", "大阪", "京都", "横浜", "名古屋", "福岡", "札幌", "日本",
        "会社", "学校", "大学", "駅", "家", "自宅", "職場", "店", "病院", "空港", "会場",
    )

    private val VERBAL_NOUN_SUFFIXES = listOf(
        "確認", "連絡", "相談", "対応", "変更", "追加", "削除", "修正", "保存", "送信",
        "準備", "開始", "終了", "検討", "報告", "共有", "設定", "登録", "使用", "利用",
        "購入", "予約", "移動", "参加", "検索", "説明", "質問", "返事", "返信", "作業",
        "チェック", "テスト", "サポート", "キャンセル", "ダウンロード", "インストール",
        "アップデート", "ログイン", "ログアウト", "リセット", "コピー", "メモ",
        "作成", "編集", "更新", "公開", "表示", "入力", "出力", "選択", "実行", "完了",
        "発生", "解決", "改善", "整理", "比較", "調査", "分析", "計算", "判断", "決定",
        "予定", "計画", "実施", "運用", "管理", "記録", "保存", "提出", "承認", "許可",
        "案内", "紹介", "推薦", "依頼", "注文", "配達", "支払い", "決済", "返金", "交換",
        "勉強", "練習", "運動", "散歩", "旅行", "出張", "帰国", "帰宅", "出発", "到着",
        "食事", "料理", "掃除", "洗濯", "買い物", "録画", "録音", "撮影", "印刷", "翻訳",
    )

    private val HIRAGANA_PAST_VERBS = listOf(
        "した", "きた", "いった", "あった", "なった", "できた", "みた", "いた",
        "もらった", "くれた", "あげた", "しまった", "おいた", "見た", "寝た", "着た",
    )

    private val HIRAGANA_DICT_VERBS = listOf(
        "する", "できる", "ある", "いる", "なる", "くる", "いく", "みる",
        "わかる", "おもう", "いう", "あげる", "くれる", "もらう", "しまう", "おく",
        "見る", "寝る", "着る", "得る",
    )

    private val GODAN_DICT_ENDINGS = setOf('う', 'く', 'ぐ', 'す', 'つ', 'ぬ', 'ぶ', 'む', 'る')

    private val ICHIDAN_STEM_HIRAGANA = setOf(
        'い', 'き', 'ぎ', 'し', 'じ', 'ち', 'に', 'ひ', 'び', 'ぴ', 'み', 'り',
        'え', 'け', 'げ', 'せ', 'ぜ', 'て', 'で', 'ね', 'へ', 'べ', 'ぺ', 'め', 'れ',
    )

    fun predict(precedingText: String, maxResults: Int = 14): List<String> {
        if (precedingText.isEmpty() || maxResults <= 0) return emptyList()
        val last = precedingText.last()
        if (last in STOP_CHARS) return emptyList()

        val results: List<String> = when {
            last in CLOSING_BRACKETS ->
                listOf("と", "の", "は", "が", "を", "に", "で", "も", "です")

            last in '0'..'9' || last in '０'..'９' ->
                listOf("円", "個", "人", "日", "時", "分", "年", "月", "回", "件", "％")

            else -> predictJapaneseToken(precedingText)
        }
        return results.take(maxResults)
    }

    private fun predictJapaneseToken(text: String): List<String> {
        val len = text.length
        val last = text.last()

        // 4. Polite endings
        if (POLITE_ENDINGS.any { text.endsWith(it) }) {
            return if (text.endsWith("ません")) {
                listOf("でした", "。", "か", "ね", "よ", "が", "けど", "ので", "から", "！")
            } else {
                listOf("。", "か", "ね", "よ", "が", "けど", "ので", "から", "！", "？")
            }
        }

        // 5. Sound-change verb stems (促音便 / 撥音便 / イ音便)
        if (last == 'っ') {
            return listOf("て", "た", "ている", "ています", "ていた", "てください", "てみる", "ておく", "てしまう", "たら", "たり", "ても")
        }
        if (HATSUONBIN_STEMS.any { text.endsWith(it) }) {
            return listOf("で", "だ", "でいる", "でいます", "でいた", "でください", "でみる", "でおく", "でしまう", "だら", "だり", "でも")
        }
        if (KA_IONBIN_STEMS.any { text.endsWith(it) }) {
            return listOf("て", "た", "ている", "ています", "ていた", "てください", "てみる", "ておく", "たら", "たり", "ても")
        }
        if (GA_IONBIN_STEMS.any { text.endsWith(it) }) {
            return listOf("で", "だ", "でいる", "でいます", "ていた", "でください", "だら", "だり", "でも")
        }

        // 6. Verb ren'youkei (ます形語幹)
        if (ICHIDAN_RENYOU_STEMS.any { text.endsWith(it) }) {
            return listOf(
                "ます", "ました", "ません", "ましょう", "たい", "て", "ている", "ています",
                "てください", "た", "ない", "られる", "よう", "やすい", "にくい", "すぎる",
            )
        }
        if (GODAN_RENYOU_STEMS.any { text.endsWith(it) }) {
            return listOf(
                "ます", "ました", "ません", "ましょう", "たい", "たいです", "たかった",
                "たくない", "ながら", "やすい", "にくい", "すぎる", "方", "始める", "終わる", "続ける",
            )
        }

        // 7. Te-form / De-form (skip bare particle 'で' right after non-hiragana noun)
        if (text.endsWith("て") || (text.endsWith("で") && len >= 2 && isHiragana(text[len - 2]))) {
            return listOf(
                "いる", "います", "いた", "いました", "いない", "みる", "みます", "おく",
                "しまう", "しまった", "くる", "きた", "いく", "ください", "ほしい", "もらう", "もらえる", "から", "も", "いい",
            )
        }

        // 8. Negative / Desiderative / Volitional / Past-adjective / Ku-form
        if (text.endsWith("かった")) {
            return listOf("です", "ですね", "ですよ", "けど", "ので", "から", "ら", "り", "と思う", "かも", "ね", "よ", "。")
        }
        if (text.endsWith("ない")) {
            return listOf("です", "ですか", "ですね", "けど", "ので", "から", "と", "ように", "で", "でください", "ほうがいい", "かも", "と思う", "はず", "かな", "。")
        }
        if (text.endsWith("たい") || text.endsWith("ほしい") || text.endsWith("欲しい")) {
            return listOf("です", "ですね", "けど", "ので", "から", "と", "な", "と思う", "かも", "。")
        }
        if (text.endsWith("ず") && len >= 2 && isHiragana(text[len - 2])) {
            return listOf("に", "、", "と")
        }
        if (VOLITIONAL_STEMS.any { text.endsWith(it) }) {
            return listOf("と思う", "と思います", "とした", "とする", "か", "かな", "ね", "！")
        }
        if (KU_FORM_ADJECTIVES.any { text.endsWith(it) }) {
            return listOf("ない", "なかった", "なる", "なります", "なった", "なって", "て", "ても", "する", "します", "した", "して", "見える", "感じる")
        }

        // 9. I-adjectives
        if (I_ADJECTIVES.any { text.endsWith(it) } || I_ADJECTIVE_DERIVATIVE_SUFFIXES.any { text.endsWith(it) }) {
            return listOf("です", "ですね", "ですよ", "ですか", "けど", "ですが", "ので", "から", "かも", "かな", "と思う", "と思います", "すぎる", "とき", "こと", "もの", "。")
        }

        // 10. Na-adjectives
        if (NA_ADJECTIVES.any { text.endsWith(it) }) {
            return listOf("な", "に", "だ", "です", "だった", "でした", "ではない", "じゃない", "なら", "なので", "だけど", "ですが", "ですね", "すぎる", "そう", "かも")
        }

        // 11. Particles immediately following a non-hiragana word (e.g. "東京に", "今日の", "アプリを")
        if (len >= 2 && !isHiragana(text[len - 2])) {
            when (last) {
                'の' -> return listOf("こと", "ため", "方", "中", "時", "場合", "話", "予定", "件")
                'に' -> return listOf("は", "も", "ある", "ない", "なる", "ついて", "よると", "対して", "行く", "来る")
                'で' -> return listOf("は", "も", "ある", "ない", "できる", "きた", "した")
                'を' -> return listOf("する", "します", "した", "して", "見る", "使う", "確認", "お願い")
                'は', 'が' -> return listOf("ある", "ない", "いい", "良い", "できる", "必要", "多い", "少ない", "どう")
                'と' -> return listOf("思う", "思います", "いう", "同じ", "一緒")
                'も' -> return listOf("ある", "ない", "いい", "できる", "同じ")
                'へ' -> return listOf("の", "行く", "向かう")
            }
        }

        // 12. Demonstratives / Pronouns
        for ((words, nexts) in DEMONSTRATIVE_MAP) {
            if (words.any { text.endsWith(it) }) {
                return nexts
            }
        }

        // 13. Temporal / Place / Verbal nouns
        if (TEMPORAL_SUFFIXES.any { text.endsWith(it) }) {
            return listOf("は", "の", "も", "から", "まで", "に", "で", "が", "より", "って")
        }
        if (PLACE_SUFFIXES.any { text.endsWith(it) }) {
            return listOf("に", "で", "の", "へ", "から", "まで", "は", "が", "を", "も", "より")
        }
        if (VERBAL_NOUN_SUFFIXES.any { text.endsWith(it) }) {
            return listOf("する", "します", "した", "しました", "して", "しています", "してください", "しない", "したい", "できる", "できます", "される", "を", "が", "の", "は", "に", "中", "済み")
        }

        // 14. Verb ta-form / da-form
        if (isVerbPastForm(text)) {
            return listOf("こと", "ことがある", "の", "のは", "のが", "ので", "から", "けど", "ら", "り", "ばかり", "ところ", "とき", "場合", "後", "方がいい", "みたい", "らしい", "と思う", "はず", "かも", "よ", "ね", "。")
        }

        // 15. Verb dictionary form (終止形・連体形)
        if (isVerbDictForm(text)) {
            return listOf("こと", "ことが", "ことを", "の", "のが", "のは", "ため", "ために", "ように", "ので", "から", "けど", "と思う", "と思います", "かも", "かもしれない", "はず", "つもり", "べき", "らしい", "みたい", "とき", "ところ", "場合", "なら", "と", "か", "よ", "ね", "。")
        }

        // 16. General Kanji / Katakana / Prolonged sound mark / Alphanumeric words -> case particles
        if (isKanji(last) || isKatakana(last) || last == 'ー' || last in 'A'..'Z' || last in 'a'..'z') {
            return listOf("は", "が", "を", "に", "の", "で", "と", "も", "へ", "から", "まで", "より", "や", "って", "です", "だ")
        }

        // 17. General hiragana word (at least 2 consecutive hiragana characters)
        if (isHiragana(last) && len >= 2 && isHiragana(text[len - 2])) {
            return listOf("は", "が", "を", "に", "の", "で", "と", "も", "へ", "から", "まで", "です", "だ")
        }

        return emptyList()
    }

    private fun isVerbPastForm(text: String): Boolean {
        if (HIRAGANA_PAST_VERBS.any { text.endsWith(it) }) return true
        val len = text.length
        if (len < 2) return false
        val last = text.last()
        if (last != 'た' && last != 'だ') return false
        val prev = text[len - 2]
        if (isKanji(prev)) return true
        if ((prev == 'っ' || prev == 'い' || prev == 'し' || prev == 'ん' || prev in ICHIDAN_STEM_HIRAGANA) &&
            len >= 3 && isKanji(text[len - 3])
        ) {
            return true
        }
        return false
    }

    private fun isVerbDictForm(text: String): Boolean {
        if (HIRAGANA_DICT_VERBS.any { text.endsWith(it) }) return true
        val len = text.length
        if (len < 2) return false
        val last = text.last()
        if (last !in GODAN_DICT_ENDINGS) return false
        val prev = text[len - 2]
        if (isKanji(prev)) return true
        if (last == 'る' && prev in ICHIDAN_STEM_HIRAGANA && len >= 3 && isKanji(text[len - 3])) {
            return true
        }
        return false
    }

    private fun isHiragana(c: Char): Boolean = c in '\u3041'..'\u3096'
    private fun isKatakana(c: Char): Boolean = c in '\u30A1'..'\u30FA'
    private fun isKanji(c: Char): Boolean =
        c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c == '々' || c == 'ヶ' || c == '〆'
}
