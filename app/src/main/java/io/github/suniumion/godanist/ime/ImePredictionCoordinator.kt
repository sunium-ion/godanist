package io.github.suniumion.godanist.ime

import android.view.inputmethod.InputConnection
import io.github.suniumion.godanist.prediction.EnglishWordPredictor
import io.github.suniumion.godanist.mozc.GeneralNextWordPredictor
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import io.github.suniumion.godanist.otp.OtpNotificationStore

internal class ImePredictionCoordinator {

    private var prevCommittedToken: String = ""
    private var lastCommittedToken: String = ""

    fun resetChain() {
        prevCommittedToken = ""
        lastCommittedToken = ""
    }

    fun recordCommittedToken(
        token: String,
        nextWordHistory: NextWordHistoryStore?,
        canLearnJapanese: Boolean,
    ) {
        if (!canLearnJapanese) {
            resetChain()
            return
        }
        if (token.isEmpty()) return
        val last = token.last()
        if (last == '。' || last == '！' || last == '？' || last == '!' || last == '?' ||
            last == '、' || last == '\n' || last == '\r' || last == ' ' || last == '　'
        ) {
            resetChain()
            return
        }
        nextWordHistory?.recordTransition(prevCommittedToken, lastCommittedToken, token)
        prevCommittedToken = lastCommittedToken
        lastCommittedToken = token
    }

    fun prependOtpIfAvailable(
        items: List<MozcCandidateItem>,
        otpAutoFillEnabled: Boolean,
        hasPreedit: Boolean,
        otpLabel: String = "認証コード",
    ): List<MozcCandidateItem> {
        if (!otpAutoFillEnabled || hasPreedit) return items
        val entry = OtpNotificationStore.current() ?: return items
        val otpItem = MozcCandidateItem(
            id = -3000,
            value = entry.code,
            description = otpLabel,
            isOtpCandidate = true,
        )
        return listOf(otpItem) + items.filterNot { it.value == entry.code }
    }

    fun refreshOtpInCandidates(
        currentItems: List<MozcCandidateItem>,
        otpAutoFillEnabled: Boolean,
        hasPreedit: Boolean,
        otpLabel: String = "認証コード",
    ): List<MozcCandidateItem> {
        val withoutOtp = currentItems.filterNot { it.isOtpCandidate }
        return prependOtpIfAvailable(
            items = withoutOtp,
            otpAutoFillEnabled = otpAutoFillEnabled,
            hasPreedit = hasPreedit,
            otpLabel = otpLabel,
        )
    }

    fun shouldCollapseExpandedCandidates(snapshot: MozcUiSnapshot): Boolean =
        !snapshot.hasPreedit && !snapshot.committedText.isNullOrEmpty()

    fun canDeleteCandidateFromHistory(item: MozcCandidateItem): Boolean = when {
        item.isOtpCandidate -> false
        item.isEnglishPrediction -> item.learnedHistoryKey != null
        item.isSyntheticNwp -> item.learnedHistoryKey != null
        else -> item.id >= 0
    }

    fun enrichWithNextWordPredictions(
        snapshot: MozcUiSnapshot,
        precedingText: String,
        nextWordHistory: NextWordHistoryStore?,
        canPredict: Boolean,
        learningEnabled: Boolean,
    ): List<MozcCandidateItem> {
        if (snapshot.hasPreedit ||
            !canPredict ||
            (!snapshot.isZeroQuery && !snapshot.isNwpContext)
        ) {
            return snapshot.candidates
        }
        val preceding = precedingText.ifEmpty { snapshot.committedText.orEmpty() }
        if (preceding.isEmpty()) return snapshot.candidates

        val learnedAll = if (learningEnabled && nextWordHistory != null) {
            nextWordHistory.predict(preceding, prevCommittedToken, lastCommittedToken, maxResults = 8)
        } else {
            emptyList()
        }
        val twoTokenKey = if (prevCommittedToken.isNotEmpty() && lastCommittedToken.isNotEmpty()) {
            prevCommittedToken + lastCommittedToken
        } else {
            ""
        }
        val (highSpecLearned, otherLearned) = learnedAll.partition {
            (twoTokenKey.isNotEmpty() && it.key == twoTokenKey) ||
                (lastCommittedToken.isNotEmpty() && it.key.length > lastCommittedToken.length)
        }
        val general = GeneralNextWordPredictor.predict(preceding)

        val maxCandidates = 18
        val seen = HashSet<String>(maxCandidates * 2)
        val merged = ArrayList<MozcCandidateItem>(maxCandidates)
        var synthIdx = 0

        fun addSynthetic(value: String, learnedKey: String?) {
            if (merged.size >= maxCandidates) return
            if (seen.add(value)) {
                merged.add(
                    MozcCandidateItem(
                        id = -1000 - synthIdx++,
                        value = value,
                        isSyntheticNwp = true,
                        learnedHistoryKey = learnedKey,
                    ),
                )
            }
        }

        for (item in highSpecLearned) {
            addSynthetic(item.value, item.key)
        }
        for (cand in snapshot.candidates) {
            if (merged.size >= maxCandidates) break
            if (seen.add(cand.value)) {
                merged.add(cand)
            }
        }
        for (item in otherLearned) {
            addSynthetic(item.value, item.key)
        }
        for (value in general) {
            addSynthetic(value, null)
        }
        return merged
    }

    fun computeEnglishCandidates(
        englishPredictor: EnglishWordPredictor,
        ic: InputConnection,
        useHistory: Boolean,
        otpAutoFillEnabled: Boolean,
        hasPreedit: Boolean,
        otpLabel: String = "認証コード",
    ): List<MozcCandidateItem> {
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        if (after.isNotEmpty() && after[0].isLetter()) {
            return emptyList()
        }
        val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        val prefix = EnglishWordPredictor.extractTrailingWord(before)
        if (prefix.isEmpty()) {
            return prependOtpIfAvailable(emptyList(), otpAutoFillEnabled, hasPreedit, otpLabel)
        }
        val predictions = englishPredictor.predict(
            prefix = prefix,
            maxResults = 12,
            useHistory = useHistory,
        )
        val items = predictions.mapIndexed { idx, pred ->
            MozcCandidateItem(
                id = -2000 - idx,
                value = pred.word,
                isEnglishPrediction = true,
                learnedHistoryKey = if (pred.fromHistory) pred.word else null,
            )
        }
        return prependOtpIfAvailable(items, otpAutoFillEnabled, hasPreedit, otpLabel)
    }
}
