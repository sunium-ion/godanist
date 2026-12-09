package io.github.suniumion.godanist.mozc

/**
 * 変換候補の横に表示する注釈（description）をホワイトリスト方式で決定するフォーマッタ。
 * ここに定義した文字・キーワードに該当するものだけを表示し、それ以外の Mozc 注釈は非表示にする。
 */
object CandidateAnnotationFormatter {

    private const val SMALL_KANA_CHARS = "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ"
    private const val MAX_SUMMARY_LENGTH = 8

    // 同形・紛らわしい文字の固定ラベル
    private val lookalikeLabels: Map<String, String> = mapOf(
        "へ" to "[かな]",
        "ヘ" to "[カナ]",
        "べ" to "[かな]",
        "ベ" to "[カナ]",
        "ぺ" to "[かな]",
        "ペ" to "[カナ]",
        "ニ" to "[カナ]",
        "二" to "[漢字]",
        "ロ" to "[カナ]",
        "口" to "[漢字]",
        "エ" to "[カナ]",
        "工" to "[漢字]",
        "カ" to "[カナ]",
        "力" to "[漢字]",
        "タ" to "[カナ]",
        "夕" to "[漢字]",
        "ハ" to "[カナ]",
        "八" to "[漢字]",
        "ト" to "[カナ]",
        "卜" to "[漢字]",
        "ー" to "[長音]",
        "一" to "[漢字]",
    )

    // 紛らわしいため Mozc の説明を要約して残す記号
    private const val CONFUSABLE_SYMBOLS =
        "-‐−–—―~〜～'’‘′\"”“″ 　/／\\￥¥・･：:；;"

    // Mozc の元注釈にこれらの語が含まれる場合に許可・整形して表示する（上から順に判定）
    private val allowedMozcKeywordRules: List<Pair<String, String>> = listOf(
        "環境依存" to "[環境依存]",
        "部首" to "[部首]",
        "ひらがな" to "[かな]",
        "カタカナ" to "[カナ]",
        "ギリシャ" to "[ギリシャ]",
        "キリル" to "[キリル]",
        "ローマ数字" to "[ローマ]",
        "丸数字" to "[丸数字]",
        "丸付き" to "[丸数字]",
        "顔文字" to "[顔文字]",
    )

    private val exactWidthLabels: Map<String, String> = mapOf(
        "[全]" to "[全]",
        "[全角]" to "[全]",
        "全角" to "[全]",
        "[半]" to "[半]",
        "[半角]" to "[半]",
        "半角" to "[半]",
    )

    fun format(value: String, rawDescription: String): String {
        if (value.length == 1) {
            val ch = value[0]
            if (ch in SMALL_KANA_CHARS) return "[小]"
            if (ch in '\u2E80'..'\u2EFF' || ch in '\u2F00'..'\u2FD5') return "[部首]"
        }
        lookalikeLabels[value]?.let { return it }

        val raw = rawDescription.trim()
        if (raw.isEmpty()) return ""

        exactWidthLabels[raw]?.let { return it }
        for ((keyword, label) in allowedMozcKeywordRules) {
            if (raw.contains(keyword)) {
                return label
            }
        }

        if (value.length == 1 && value[0] in CONFUSABLE_SYMBOLS) {
            return summarize(raw)
        }

        // ホワイトリスト外の注釈（印刷標準字体・旧字体・自明な記号名・雑多な漢字説明など）は非表示
        return ""
    }

    private fun summarize(text: String): String {
        if (text.length <= MAX_SUMMARY_LENGTH) return text
        val firstChunk = text.split('・', '、', '(', '（', '：', ':', ' ')
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            .orEmpty()
        val candidate = if (firstChunk.isNotEmpty() && firstChunk.length < text.length) firstChunk else text
        return if (candidate.length <= MAX_SUMMARY_LENGTH) {
            candidate
        } else {
            candidate.take(MAX_SUMMARY_LENGTH - 1) + "…"
        }
    }
}
