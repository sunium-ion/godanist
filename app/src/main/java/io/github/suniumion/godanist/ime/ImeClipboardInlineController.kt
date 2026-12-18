package io.github.suniumion.godanist.ime

import io.github.suniumion.godanist.ui.CandidateBarView

internal class ImeClipboardInlineController {

    private var pendingTexts: List<String> = emptyList()
    private var offeredAtMs: Long = 0L

    fun offer(
        texts: List<String>,
        isIncognito: Boolean,
        candidateBar: CandidateBarView?,
        onSelect: (String) -> Unit,
        onDismissFeedback: () -> Unit,
    ) {
        if (texts.isEmpty() || isIncognito) return
        pendingTexts = texts
        offeredAtMs = System.currentTimeMillis()
        refresh(isIncognito, candidateBar, onSelect, onDismissFeedback)
    }

    fun refresh(
        isIncognito: Boolean,
        candidateBar: CandidateBarView?,
        onSelect: (String) -> Unit,
        onDismissFeedback: () -> Unit,
    ) {
        val bar = candidateBar ?: return
        val expired = System.currentTimeMillis() - offeredAtMs > CLIPBOARD_INLINE_TTL_MS
        if (pendingTexts.isEmpty() || isIncognito || expired) {
            pendingTexts = emptyList()
            bar.clearClipboardSuggestions()
            return
        }
        bar.setClipboardSuggestions(
            texts = pendingTexts,
            onSelect = { text ->
                onSelect(text)
                clear(bar)
            },
            onDismiss = {
                onDismissFeedback()
                clear(bar)
            },
        )
    }

    fun clear(candidateBar: CandidateBarView?) {
        pendingTexts = emptyList()
        candidateBar?.clearClipboardSuggestions()
    }

    companion object {
        private const val CLIPBOARD_INLINE_TTL_MS = 2 * 60 * 1000L
    }
}
