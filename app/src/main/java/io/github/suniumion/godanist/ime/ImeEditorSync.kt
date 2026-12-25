package io.github.suniumion.godanist.ime

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.github.suniumion.godanist.mozc.MozcUiSnapshot

/**
 * Deterministic synchronization between Mozc snapshots (`commitText`, `setComposingText`,
 * `deleteSurroundingText`) and Android's asynchronous `onUpdateSelection` callbacks.
 */
internal class ImeEditorSync {
    var hasPreeditInEditor: Boolean = false
        private set
    var currentPreeditLength: Int = 0
        private set

    private var editorSelStart: Int = -1
    private var editorSelEnd: Int = -1
    private var editorCandStart: Int = -1
    private var editorCandEnd: Int = -1

    private var expectedSelStart: Int = -1
    private var expectedSelEnd: Int = -1
    private var expectedCandStart: Int = -1
    private var expectedCandEnd: Int = -1

    private var selfEditInFlightCount: Int = 0

    fun onStartInput(info: EditorInfo?) {
        editorSelStart = info?.initialSelStart ?: -1
        editorSelEnd = info?.initialSelEnd ?: -1
        editorCandStart = -1
        editorCandEnd = -1
        setExpectedEditorState(editorSelStart, editorSelEnd, -1, -1)
        hasPreeditInEditor = false
        currentPreeditLength = 0
        selfEditInFlightCount = 0
    }

    fun clearComposingFlag() {
        hasPreeditInEditor = false
        currentPreeditLength = 0
        editorCandStart = -1
        editorCandEnd = -1
        expectedCandStart = -1
        expectedCandEnd = -1
    }

    fun syncSelection(selStart: Int, selEnd: Int) {
        if (hasPreeditInEditor || selStart < 0 || selEnd < 0) return
        editorSelStart = selStart
        editorSelEnd = selEnd
        expectedSelStart = selStart
        expectedSelEnd = selEnd
    }

    fun applyMozcSnapshot(ic: InputConnection?, snapshot: MozcUiSnapshot) {
        if (ic == null) return
        if (snapshot.replaceSelection) {
            if (snapshot.preeditText.isNullOrEmpty() && snapshot.committedText.isNullOrEmpty()) {
                return
            }
            if (!hasPreeditInEditor && ic.getSelectedText(0).isNullOrEmpty()) {
                return
            }
        }

        var cursor = when {
            editorCandStart >= 0 -> editorCandStart
            editorSelStart >= 0 -> minOf(editorSelStart, editorSelEnd)
            else -> -1
        }
        var didMutateIc = false

        ic.beginBatchEdit()
        try {
            if (snapshot.replaceSelection) {
                if (hasPreeditInEditor) {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    hasPreeditInEditor = false
                    currentPreeditLength = 0
                }
                ic.commitText("", 1)
                didMutateIc = true
            }
            if (snapshot.deletePrecedingLength > 0) {
                if (hasPreeditInEditor) {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    hasPreeditInEditor = false
                    currentPreeditLength = 0
                }
                ic.deleteSurroundingText(snapshot.deletePrecedingLength, 0)
                if (cursor >= 0) {
                    cursor = (cursor - snapshot.deletePrecedingLength).coerceAtLeast(0)
                }
                didMutateIc = true
            }

            val committed = snapshot.committedText
            val preedit = snapshot.preeditText

            when {
                !committed.isNullOrEmpty() && !preedit.isNullOrEmpty() -> {
                    ic.commitText(committed, 1)
                    if (cursor >= 0) cursor += committed.length
                    ic.setComposingText(preedit, 1)
                    val candStart = cursor
                    if (cursor >= 0) cursor += preedit.length
                    hasPreeditInEditor = true
                    currentPreeditLength = preedit.length
                    setExpectedEditorState(cursor, cursor, candStart, cursor)
                    didMutateIc = true
                }
                !committed.isNullOrEmpty() -> {
                    ic.commitText(committed, 1)
                    if (cursor >= 0) cursor += committed.length
                    hasPreeditInEditor = false
                    currentPreeditLength = 0
                    setExpectedEditorState(cursor, cursor, -1, -1)
                    didMutateIc = true
                }
                !preedit.isNullOrEmpty() -> {
                    ic.setComposingText(preedit, 1)
                    val candStart = cursor
                    if (cursor >= 0) cursor += preedit.length
                    hasPreeditInEditor = true
                    currentPreeditLength = preedit.length
                    setExpectedEditorState(cursor, cursor, candStart, cursor)
                    didMutateIc = true
                }
                hasPreeditInEditor -> {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    hasPreeditInEditor = false
                    currentPreeditLength = 0
                    setExpectedEditorState(cursor, cursor, -1, -1)
                    didMutateIc = true
                }
            }
        } finally {
            ic.endBatchEdit()
        }

        if (didMutateIc) {
            editorSelStart = expectedSelStart
            editorSelEnd = expectedSelEnd
            editorCandStart = expectedCandStart
            editorCandEnd = expectedCandEnd
            selfEditInFlightCount = (selfEditInFlightCount + 1).coerceAtMost(8)
        }
    }

    fun recordLiteralCommit(textLength: Int) {
        val base = when {
            editorCandStart >= 0 -> editorCandStart
            editorSelStart >= 0 -> minOf(editorSelStart, editorSelEnd)
            else -> -1
        }
        val next = if (base >= 0) base + textLength else -1
        hasPreeditInEditor = false
        currentPreeditLength = 0
        setExpectedEditorState(next, next, -1, -1)
        editorSelStart = expectedSelStart
        editorSelEnd = expectedSelEnd
        editorCandStart = -1
        editorCandEnd = -1
        selfEditInFlightCount = (selfEditInFlightCount + 1).coerceAtMost(8)
    }

    fun recordLiteralBackspace(deletedCount: Int) {
        val base = if (editorSelStart >= 0) minOf(editorSelStart, editorSelEnd) else -1
        val next = if (base >= 0) (base - deletedCount).coerceAtLeast(0) else -1
        hasPreeditInEditor = false
        currentPreeditLength = 0
        setExpectedEditorState(next, next, -1, -1)
        editorSelStart = expectedSelStart
        editorSelEnd = expectedSelEnd
        editorCandStart = -1
        editorCandEnd = -1
        selfEditInFlightCount = (selfEditInFlightCount + 1).coerceAtMost(8)
    }

    fun recordLiteralReplace(deletedCount: Int, committedLength: Int) {
        val base = when {
            editorCandStart >= 0 -> editorCandStart
            editorSelStart >= 0 -> minOf(editorSelStart, editorSelEnd)
            else -> -1
        }
        val afterDelete = if (base >= 0) (base - deletedCount.coerceAtLeast(0)).coerceAtLeast(0) else -1
        val next = if (afterDelete >= 0) afterDelete + committedLength else -1
        hasPreeditInEditor = false
        currentPreeditLength = 0
        setExpectedEditorState(next, next, -1, -1)
        editorSelStart = expectedSelStart
        editorSelEnd = expectedSelEnd
        editorCandStart = -1
        editorCandEnd = -1
        selfEditInFlightCount = (selfEditInFlightCount + 1).coerceAtMost(8)
    }

    enum class SelectionAction {
        IGNORED_SELF_EDIT,
        RESET_ACTIVE_COMPOSITION,
        CLEAR_SELECTION_NON_EMPTY,
        REQUEST_NWP_IF_AT_CARET,
    }

    fun handleUpdateSelection(
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ): SelectionAction {
        editorSelStart = newSelStart
        editorSelEnd = newSelEnd
        editorCandStart = candidatesStart
        editorCandEnd = candidatesEnd

        if (expectedSelStart >= 0 &&
            newSelStart == expectedSelStart &&
            newSelEnd == expectedSelEnd &&
            candidatesStart == expectedCandStart &&
            candidatesEnd == expectedCandEnd
        ) {
            if (selfEditInFlightCount > 0) selfEditInFlightCount--
            return SelectionAction.IGNORED_SELF_EDIT
        }

        if (hasPreeditInEditor &&
            candidatesStart >= 0 &&
            candidatesEnd >= candidatesStart &&
            (candidatesEnd - candidatesStart) == currentPreeditLength &&
            newSelStart == candidatesEnd &&
            newSelEnd == candidatesEnd
        ) {
            setExpectedEditorState(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
            if (selfEditInFlightCount > 0) selfEditInFlightCount--
            return SelectionAction.IGNORED_SELF_EDIT
        }

        if (selfEditInFlightCount > 0 &&
            newSelStart == newSelEnd &&
            ((!hasPreeditInEditor && candidatesStart == -1) || (hasPreeditInEditor && candidatesStart >= 0))
        ) {
            selfEditInFlightCount--
            setExpectedEditorState(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
            return SelectionAction.IGNORED_SELF_EDIT
        }

        selfEditInFlightCount = 0
        setExpectedEditorState(newSelStart, newSelEnd, -1, -1)

        if (hasPreeditInEditor) {
            hasPreeditInEditor = false
            currentPreeditLength = 0
            return SelectionAction.RESET_ACTIVE_COMPOSITION
        }

        if (newSelStart != newSelEnd) {
            return SelectionAction.CLEAR_SELECTION_NON_EMPTY
        }

        return SelectionAction.REQUEST_NWP_IF_AT_CARET
    }

    private fun setExpectedEditorState(
        selStart: Int,
        selEnd: Int,
        candStart: Int,
        candEnd: Int,
    ) {
        expectedSelStart = selStart
        expectedSelEnd = selEnd
        expectedCandStart = candStart
        expectedCandEnd = candEnd
    }
}
