package io.github.suniumion.godanist

import android.text.Selection
import android.text.SpanWatcher
import android.text.Spannable
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.suniumion.godanist.ime.ImeEditorSync
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.assertEquals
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
class RomajiAndGodanEditorIntegrationTest {

    private lateinit var mozc: MozcSessionManager
    private lateinit var editText: EditText
    private lateinit var ic: InputConnection
    private lateinit var sync: ImeEditorSync
    private var lastSnapshot: MozcUiSnapshot? = null
    private var oldSelStart = 0
    private var oldSelEnd = 0

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        mozc = MozcSessionManager.getInstance(context)
        mozc.initializeSync()
        mozc.setInputModeSync(SpecialRomanjiTable.QWERTY_MOBILE_TO_HIRAGANA, CompositionMode.HIRAGANA)
        mozc.clearLearningHistory()
        Thread.sleep(100)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            editText = EditText(context)
            val editorInfo = EditorInfo()
            ic = editText.onCreateInputConnection(editorInfo)!!
            sync = ImeEditorSync()
            sync.onStartInput(editorInfo)
            oldSelStart = 0
            oldSelEnd = 0
            lastSnapshot = null

            editText.text.setSpan(
                object : SpanWatcher {
                    override fun onSpanAdded(text: Spannable, what: Any, start: Int, end: Int) {
                        if (what === Selection.SELECTION_START || what === Selection.SELECTION_END) {
                            dispatchSelectionUpdate(text)
                        }
                    }

                    override fun onSpanRemoved(text: Spannable, what: Any, start: Int, end: Int) = Unit

                    override fun onSpanChanged(
                        text: Spannable,
                        what: Any,
                        ostart: Int,
                        oend: Int,
                        nstart: Int,
                        nend: Int,
                    ) {
                        if (what === Selection.SELECTION_START || what === Selection.SELECTION_END) {
                            dispatchSelectionUpdate(text)
                        }
                    }
                },
                0,
                0,
                Spannable.SPAN_INCLUSIVE_INCLUSIVE,
            )
        }
    }

    @After
    fun tearDown() {
        mozc.resetContext()
    }

    private fun dispatchSelectionUpdate(text: Spannable) {
        val newStart = Selection.getSelectionStart(text)
        val newEnd = Selection.getSelectionEnd(text)
        val candStart = android.view.inputmethod.BaseInputConnection.getComposingSpanStart(text)
        val candEnd = android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(text)
        val action = sync.handleUpdateSelection(newStart, newEnd, candStart, candEnd)
        oldSelStart = newStart
        oldSelEnd = newEnd
        if (action == ImeEditorSync.SelectionAction.RESET_ACTIVE_COMPOSITION) {
            ic.finishComposingText()
            mozc.revertAndReset()
            lastSnapshot = null
        }
    }

    private fun applyOnMain(snapshot: MozcUiSnapshot): MozcUiSnapshot {
        lastSnapshot = snapshot
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            sync.applyMozcSnapshot(ic, snapshot)
        }
        return snapshot
    }

    private fun typeRomaji(seq: String): MozcUiSnapshot {
        var snap: MozcUiSnapshot? = null
        for (ch in seq) {
            snap = applyOnMain(mozc.sendCharSync(ch))
        }
        return snap!!
    }

    private fun editorText(): String {
        var text = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            text = editText.text.toString()
        }
        return text
    }

    private fun composingRange(): Pair<Int, Int> {
        var range = -1 to -1
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val t = editText.text
            range = android.view.inputmethod.BaseInputConnection.getComposingSpanStart(t) to
                android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(t)
        }
        return range
    }

    @Test
    fun romajiMultiSyllableCompositionConversionAndCommitWithSelectionCallbacks() {
        val snap = typeRomaji("nihongo")
        assertEquals("にほんご", editorText())
        assertEquals("にほんご", snap.rawPreedit)
        assertTrue(sync.hasPreeditInEditor)

        val converted = applyOnMain(mozc.sendSpecialKeySync(SpecialKey.SPACE))
        assertTrue(
            "Expected 日本語 in conversion candidates: ${converted.candidates.map { it.value }}",
            converted.candidates.any { it.value == "日本語" },
        )
        assertEquals("日本語", editorText())

        applyOnMain(mozc.sendSpecialKeySync(SpecialKey.ENTER))
        assertEquals("日本語", editorText())
        assertFalse(sync.hasPreeditInEditor)
        assertEquals(-1 to -1, composingRange())
    }

    @Test
    fun romajiPunctuationAndDoubleConsonantAndN() {
        typeRomaji("ryokou,ikou.")
        assertEquals("りょこう、いこう。", editorText())
        applyOnMain(mozc.sendSpecialKeySync(SpecialKey.ENTER))

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            editText.setText("")
            sync.onStartInput(EditorInfo())
        }
        typeRomaji("gakkou")
        assertEquals("がっこう", editorText())
        applyOnMain(mozc.sendSpecialKeySync(SpecialKey.ENTER))

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            editText.setText("")
            sync.onStartInput(EditorInfo())
        }
        typeRomaji("kanji")
        assertEquals("かんじ", editorText())
    }

    @Test
    fun zeroQueryNextWordPredictionSurvivesCommitAndSelectionCallback() {
        typeRomaji("arigatou")
        assertEquals("ありがとう", editorText())

        val spaceSnap = applyOnMain(mozc.sendSpecialKeySync(SpecialKey.SPACE))
        val arigatou = spaceSnap.candidates.firstOrNull { it.value == "ありがとう" }
        assertNotNull(arigatou)

        val nwpSnap = applyOnMain(mozc.submitCandidateSync(arigatou!!.id))
        assertEquals("ありがとう", editorText())
        assertFalse(sync.hasPreeditInEditor)
        assertTrue("Expected ZeroQuery NWP after commit", nwpSnap.isZeroQuery)
        val gozaimasu = nwpSnap.candidates.firstOrNull { it.value.contains("ございます") }
        assertNotNull("Expected ございます in ${nwpSnap.candidates.map { it.value }}", gozaimasu)

        applyOnMain(mozc.submitCandidateSync(gozaimasu!!.id))
        assertEquals("ありがとう${gozaimasu.value}", editorText())
    }

    @Test
    fun settingsActivityLifecycleDoesNotClobberSharedMozcSessionTable() {
        mozc.setInputModeSync(SpecialRomanjiTable.QWERTY_MOBILE_TO_HIRAGANA, CompositionMode.HIRAGANA)
        ActivityScenario.launch(SettingsActivity::class.java).use {
            Thread.sleep(200)
        }
        // After SettingsActivity closes, shared singleton must still convert Romaji cleanly.
        typeRomaji("nihongo")
        assertEquals("にほんご", editorText())
    }
}
