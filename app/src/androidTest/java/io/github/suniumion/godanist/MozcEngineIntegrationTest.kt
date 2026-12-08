package io.github.suniumion.godanist

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.suniumion.godanist.mozc.MozcSessionManager
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable

@RunWith(AndroidJUnit4::class)
class MozcEngineIntegrationTest {

    private lateinit var mozc: MozcSessionManager

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        mozc = MozcSessionManager.getInstance(context)
        val version = mozc.initializeSync()
        assertFalse("Mozc data version should not be empty (minimal fallback?)", version.isBlank())
        mozc.setInputModeSync(SpecialRomanjiTable.GODAN_TO_HIRAGANA, CompositionMode.HIRAGANA)
        mozc.clearLearningHistory()
        Thread.sleep(100)
    }

    @After
    fun tearDown() {
        mozc.resetContext()
    }

    @Test
    fun godanFirstCharPredictionAndMultiPhraseConversion() {
        val snapK = mozc.sendGodanCodeSync("k")
        assertTrue("1st char 'k' should produce preedit", snapK.hasPreedit)
        assertTrue(
            "1st char 'k' should return multi-char Japanese predictions, got: ${snapK.candidates.map { it.value }}",
            snapK.candidates.any { it.value.length >= 2 },
        )

        mozc.sendSpecialKeySync(SpecialKey.BACKSPACE)

        for (code in listOf("ky", "O", "h", "a", "i", "i")) {
            mozc.sendGodanCodeSync(code)
        }
        val phraseSnap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        val values = phraseSnap.candidates.map { it.value }
        assertTrue(
            "Expected 今日はいい or 今日は良い in candidates: $values",
            values.any { it.contains("今日") },
        )
    }

    @Test
    fun nextWordPredictionAndUserHistoryNgramLearningAndUndo() {
        for (code in listOf("a", "r", "i", "g", "a", "t", "O")) {
            mozc.sendGodanCodeSync(code)
        }
        val arigatouSnap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        val arigatouCand = arigatouSnap.candidates.firstOrNull { it.value == "ありがとう" }
        assertNotNull("Expected ありがとう candidate in ${arigatouSnap.candidates.map { it.value }}", arigatouCand)

        val nwpSnap = mozc.submitCandidateSync(arigatouCand!!.id)
        assertTrue("Expected ZeroQuery next-word predictions after submitting ありがとう", nwpSnap.isZeroQuery)
        assertTrue(
            "Expected ございます/ございました in ZeroQuery NWP: ${nwpSnap.candidates.map { it.value }}",
            nwpSnap.candidates.any { it.value.contains("ございま") },
        )

        // Undo test
        val undoSnap = mozc.sendUndoSync()
        assertTrue(
            "Undo should delete preceding text or restore preedit (delete=${undoSnap.deletePrecedingLength}, preedit=${undoSnap.rawPreedit})",
            undoSnap.deletePrecedingLength > 0 || undoSnap.hasPreedit,
        )
        mozc.resetContext()

        // UserHistory N-gram chain test: "おしの" -> "推しの", then "らいぶ" -> "ライブ"
        for (code in listOf("o", "sh", "i", "n", "o")) {
            mozc.sendGodanCodeSync(code)
        }
        val oshinoSnap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        val oshinoCand = oshinoSnap.candidates.firstOrNull { it.value == "推しの" } ?: oshinoSnap.candidates.first()
        mozc.submitCandidateSync(oshinoCand.id)

        for (code in listOf("r", "a", "i", "b", "u")) {
            mozc.sendGodanCodeSync(code)
        }
        val liveSnap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        val liveCand = liveSnap.candidates.firstOrNull { it.value == "ライブ" } ?: liveSnap.candidates.first()
        mozc.submitCandidateSync(liveCand.id)
        mozc.syncData()
        mozc.resetContext()

        // Query again: commit oshinoCand.value and check if liveCand.value is predicted in ZeroQuery
        for (code in listOf("o", "sh", "i", "n", "o")) {
            mozc.sendGodanCodeSync(code)
        }
        val oshino2 = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        val target2 = oshino2.candidates.first { it.value == oshinoCand.value }
        val learnedNwp = mozc.submitCandidateSync(target2.id)
        assertTrue(
            "Expected learned next word '${liveCand.value}' in ${learnedNwp.candidates.map { it.value }}",
            learnedNwp.candidates.any { it.value == liveCand.value },
        )
    }

    @Test
    fun sudachiDictVocabularyIsPresent() {
        // Check a modern term from SudachiDict / Mozc
        for (ch in "vtuber") {
            mozc.sendCharSync(ch)
        }
        mozc.resetContext()

        for (code in listOf("sh", "i", "n", "g", "a", "t", "a", "k", "o", "r", "o", "n", "a")) {
            mozc.sendGodanCodeSync(code)
        }
        val snap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        assertTrue(
            "Expected 新型コロナ in candidates: ${snap.candidates.map { it.value }}",
            snap.candidates.any { it.value.contains("新型コロナ") },
        )
    }

    @Test
    fun numbersAndSymbolsKeepPredictionAlive() {
        // 1. "こーひー" -> "コーヒー"
        mozc.sendGodanCodeSync("k")
        mozc.sendGodanCodeSync("o")
        mozc.sendLiteralInJapaneseModeSync("ー")
        mozc.sendGodanCodeSync("h")
        mozc.sendGodanCodeSync("i")
        val coffeeSnap = mozc.sendLiteralInJapaneseModeSync("ー")
        assertTrue("Expected preedit to stay active for こーひー", coffeeSnap.hasPreedit)
        assertTrue(
            "Expected コーヒー in candidates for こーひー, got: ${coffeeSnap.candidates.map { it.value }}",
            coffeeSnap.candidates.any { it.value == "コーヒー" },
        )
        mozc.resetContext()

        // 2. "１２がつ" -> "12月"
        mozc.sendLiteralInJapaneseModeSync("１")
        mozc.sendLiteralInJapaneseModeSync("２")
        for (code in listOf("g", "a", "t", "u")) {
            mozc.sendGodanCodeSync(code)
        }
        val monthSnap = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        assertTrue("Expected preedit to stay active for 12がつ", monthSnap.hasPreedit)
        assertTrue(
            "Expected 12月 in candidates, got: ${monthSnap.candidates.map { it.value }}",
            monthSnap.candidates.any { it.value.contains("12月") || it.value.contains("１２月") },
        )
        mozc.resetContext()

        // 3. "きょう" + "、" keeps preedit alive
        mozc.sendGodanCodeSync("ky")
        mozc.sendGodanCodeSync("O")
        val commaSnap = mozc.sendLiteralInJapaneseModeSync("、")
        assertTrue(
            "Expected preedit to stay active after '、' (rawPreedit='${commaSnap.rawPreedit}')",
            commaSnap.hasPreedit,
        )
    }

    @Test
    fun partialSegmentSelectionMovesToNextSegmentInsteadOfCommittingAll() {
        // "わたしはきょうとうきょうへいく" -> multiple segments
        for (code in listOf("w", "a", "t", "a", "sh", "i", "h", "a", "ky", "O", "t", "O", "ky", "O", "h", "e", "i", "k", "u")) {
            mozc.sendGodanCodeSync(code)
        }
        val converted = mozc.sendSpecialKeySync(SpecialKey.SPACE)
        assertTrue("Expected multi-segment preedit", converted.hasPreedit)
        assertTrue("Expected candidates for first segment", converted.candidates.isNotEmpty())

        val afterFirstSelect = mozc.submitCandidateSync(converted.candidates.first().id)
        assertTrue(
            "Expected preedit to remain active and move to next segment, but committed='${afterFirstSelect.committedText}'",
            afterFirstSelect.hasPreedit && afterFirstSelect.committedText == null,
        )

        val afterEnterMove = mozc.sendSpecialKeySync(SpecialKey.ENTER)
        assertTrue(
            "Expected ENTER on non-final segment to commit selected segment and keep remaining preedit, got committed='${afterEnterMove.committedText}', hasPreedit=${afterEnterMove.hasPreedit}, rawPreedit='${afterEnterMove.rawPreedit}'",
            !afterEnterMove.committedText.isNullOrEmpty() && afterEnterMove.hasPreedit,
        )
    }
}
