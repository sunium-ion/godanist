package io.github.suniumion.godanist.mozc

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import com.google.android.apps.inputmethod.libs.mozc.session.MozcJni
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Capability
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Command
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Context as MozcContext
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Input
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Output
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Preedit
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.SessionCommand
import org.mozc.android.inputmethod.japanese.protobuf.ProtoConfig.Config
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class MozcCandidateItem(
    val id: Int,
    val value: String,
    val description: String = "",
)

data class MozcUiSnapshot(
    val consumed: Boolean,
    val preeditText: CharSequence?,
    val rawPreedit: String,
    val hasPreedit: Boolean,
    val pendingTailAscii: String,
    val committedText: String?,
    val deletePrecedingLength: Int,
    val candidates: List<MozcCandidateItem>,
    val focusedCandidateIndex: Int,
    val isZeroQuery: Boolean,
    val unconsumedFallbackAction: FallbackAction? = null,
) {
    enum class FallbackAction {
        BACKSPACE,
        ENTER,
        SPACE,
        CURSOR_LEFT,
        CURSOR_RIGHT,
    }
}

class MozcSessionManager internal constructor(
    context: Context,
    private val highlightColor: Int = 0x558AB4F8,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mozc-session").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    private var sessionId: Long = 0L
    private var currentTable: SpecialRomanjiTable = SpecialRomanjiTable.GODAN_TO_HIRAGANA
    private var currentCompositionMode: CompositionMode = CompositionMode.HIRAGANA
    private var currentIncognito: Boolean = false
    private var lastPendingTailAscii: String = ""
    private var modeInitialized: Boolean = false

    @Volatile
    var onSnapshot: ((MozcUiSnapshot) -> Unit)? = null

    fun initializeAsync(onReady: ((String) -> Unit)? = null) {
        executor.execute {
            val version = MozcDataInitializer.ensureInitialized(appContext)
            ensureSessionLocked()
            if (onReady != null) {
                mainHandler.post { onReady(version) }
            }
        }
    }

    fun initializeSync(): String = executor.submit(Callable {
        val version = MozcDataInitializer.ensureInitialized(appContext)
        ensureSessionLocked()
        version
    }).get()

    fun setInputMode(table: SpecialRomanjiTable, compositionMode: CompositionMode = CompositionMode.HIRAGANA) {
        executor.execute {
            setInputModeLocked(table, compositionMode)
        }
    }

    fun setInputModeSync(table: SpecialRomanjiTable, compositionMode: CompositionMode = CompositionMode.HIRAGANA) {
        executor.submit {
            setInputModeLocked(table, compositionMode)
        }.get()
    }

    private fun setInputModeLocked(table: SpecialRomanjiTable, compositionMode: CompositionMode) {
        ensureSessionLocked()
        if (!modeInitialized || currentTable != table) {
            currentTable = table
            applyRequestLocked()
        }
        if (!modeInitialized || currentCompositionMode != compositionMode) {
            currentCompositionMode = compositionMode
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.TURN_ON_IME)
                            .setCompositionMode(compositionMode),
                    ),
            )
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.SWITCH_COMPOSITION_MODE)
                            .setCompositionMode(compositionMode),
                    ),
            )
            modeInitialized = true
        }
    }

    fun updateConfig(incognitoMode: Boolean) {
        executor.execute {
            ensureSessionLocked()
            if (currentIncognito != incognitoMode) {
                currentIncognito = incognitoMode
                applyConfigLocked()
            }
        }
    }

    fun sendGodanCode(code: String, precedingText: String = "") {
        dispatch { sendGodanCodeLocked(code, precedingText) }
    }

    fun sendGodanCodeSync(code: String, precedingText: String = ""): MozcUiSnapshot =
        executor.submit(Callable { sendGodanCodeLocked(code, precedingText) }).get()

    fun sendChar(ch: Char, precedingText: String = "") {
        dispatch { sendCharsLocked(ch.toString(), precedingText) }
    }

    fun sendCharSync(ch: Char, precedingText: String = ""): MozcUiSnapshot =
        executor.submit(Callable { sendCharsLocked(ch.toString(), precedingText) }).get()

    fun sendSpecialKey(specialKey: SpecialKey, fallback: MozcUiSnapshot.FallbackAction? = null) {
        dispatch { sendSpecialKeyLocked(specialKey, fallback) }
    }

    fun sendSpecialKeySync(
        specialKey: SpecialKey,
        fallback: MozcUiSnapshot.FallbackAction? = null,
    ): MozcUiSnapshot =
        executor.submit(Callable { sendSpecialKeyLocked(specialKey, fallback) }).get()

    fun submitCandidate(candidateId: Int) {
        dispatch { submitCandidateLocked(candidateId) }
    }

    fun submitCandidateSync(candidateId: Int): MozcUiSnapshot =
        executor.submit(Callable { submitCandidateLocked(candidateId) }).get()

    fun sendUndo() {
        dispatch { sendUndoLocked() }
    }

    fun sendUndoSync(): MozcUiSnapshot =
        executor.submit(Callable { sendUndoLocked() }).get()

    fun requestNextWordPrediction(precedingText: String) {
        dispatch { requestNwpLocked(precedingText) }
    }

    fun requestNextWordPredictionSync(precedingText: String): MozcUiSnapshot =
        executor.submit(Callable { requestNwpLocked(precedingText) }).get()

    fun deleteCandidateFromHistory(candidateId: Int) {
        dispatch {
            ensureSessionLocked()
            val out = evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.DELETE_CANDIDATE_FROM_HISTORY)
                            .setId(candidateId),
                    ),
            )
            toSnapshot(out)
        }
    }

    fun resetContext() {
        executor.execute {
            ensureSessionLocked()
            lastPendingTailAscii = ""
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.RESET_CONTEXT),
                    ),
            )
        }
    }

    fun revertAndReset() {
        executor.execute {
            ensureSessionLocked()
            lastPendingTailAscii = ""
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.REVERT),
                    ),
            )
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.RESET_CONTEXT),
                    ),
            )
        }
    }

    fun syncData() {
        executor.execute {
            if (sessionId != 0L) {
                evalRawLocked(Input.newBuilder().setType(Input.CommandType.SYNC_DATA))
            }
        }
    }

    fun clearLearningHistory(onDone: (() -> Unit)? = null) {
        executor.execute {
            ensureSessionLocked()
            evalRawLocked(Input.newBuilder().setType(Input.CommandType.CLEAR_USER_HISTORY))
            evalRawLocked(Input.newBuilder().setType(Input.CommandType.CLEAR_USER_PREDICTION))
            evalRawLocked(Input.newBuilder().setType(Input.CommandType.SYNC_DATA))
            if (onDone != null) mainHandler.post(onDone)
        }
    }

    fun reloadUserDictionary() {
        executor.execute {
            if (sessionId != 0L) {
                evalRawLocked(Input.newBuilder().setType(Input.CommandType.RELOAD_AND_WAIT))
            }
        }
    }

    fun shutdown() {
        executor.execute {
            if (sessionId != 0L) {
                evalRawLocked(Input.newBuilder().setType(Input.CommandType.SYNC_DATA))
                evalRawLocked(
                    Input.newBuilder()
                        .setType(Input.CommandType.DELETE_SESSION)
                        .setId(sessionId),
                )
                sessionId = 0L
            }
        }
        executor.shutdown()
    }

    private fun dispatch(block: () -> MozcUiSnapshot) {
        executor.execute {
            val snapshot = block()
            mainHandler.post { onSnapshot?.invoke(snapshot) }
        }
    }

    private fun ensureSessionLocked() {
        MozcDataInitializer.ensureInitialized(appContext)
        if (sessionId != 0L) return

        val createOut = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.CREATE_SESSION)
                .setCapability(
                    Capability.newBuilder()
                        .setTextDeletion(Capability.TextDeletionCapabilityType.DELETE_PRECEDING_TEXT),
                ),
        )
        sessionId = createOut.id
        applyRequestLocked()
        applyConfigLocked()
        if (!modeInitialized) {
            val initialMode = if (currentCompositionMode == CompositionMode.DIRECT) {
                CompositionMode.HIRAGANA
            } else {
                currentCompositionMode
            }
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.TURN_ON_IME)
                            .setCompositionMode(initialMode),
                    ),
            )
            modeInitialized = true
        }
    }

    private fun applyRequestLocked() {
        val req = Request.newBuilder()
            .setZeroQuerySuggestion(true)
            .setMixedConversion(true)
            .setAutoPartialSuggestion(true)
            .setEmojiRewriterCapability(Request.RewriterCapability.ALL.number)
            .setSpecialRomanjiTable(currentTable)
            .setKanaModifierInsensitiveConversion(currentTable == SpecialRomanjiTable.GODAN_TO_HIRAGANA)
            .setSpaceOnAlphanumeric(Request.SpaceOnAlphanumeric.COMMIT)
            .setCrossingEdgeBehavior(Request.CrossingEdgeBehavior.COMMIT_WITHOUT_CONSUMING)
            .build()

        evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SET_REQUEST)
                .setId(sessionId)
                .setRequest(req),
        )
    }

    private fun applyConfigLocked() {
        val cfg = Config.newBuilder()
            .setSessionKeymap(Config.SessionKeymap.MOBILE)
            .setIncognitoMode(currentIncognito)
            .setUseDictionarySuggest(true)
            .setUseHistorySuggest(!currentIncognito)
            .setUseEmojiConversion(true)
            .build()

        evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SET_CONFIG)
                .setConfig(cfg),
        )
    }

    private fun sendGodanCodeLocked(code: String, precedingText: String): MozcUiSnapshot {
        ensureSessionLocked()
        val seq = GodanMozcKeyTranslator.toMozcKeySequence(code, lastPendingTailAscii)
        return sendCharsLocked(seq, precedingText)
    }

    private fun sendCharsLocked(chars: String, precedingText: String): MozcUiSnapshot {
        ensureSessionLocked()
        if (chars.isEmpty()) {
            return MozcUiSnapshot(
                consumed = false,
                preeditText = null,
                rawPreedit = "",
                hasPreedit = false,
                pendingTailAscii = lastPendingTailAscii,
                committedText = null,
                deletePrecedingLength = 0,
                candidates = emptyList(),
                focusedCandidateIndex = -1,
                isZeroQuery = false,
            )
        }

        val committedBuffer = StringBuilder()
        var lastOut: Output = Output.getDefaultInstance()

        for (i in chars.indices) {
            val ch = chars[i]
            val input = Input.newBuilder()
                .setType(Input.CommandType.SEND_KEY)
                .setId(sessionId)
                .setKey(KeyEvent.newBuilder().setKeyCode(ch.code))
            if (i == 0 && precedingText.isNotEmpty()) {
                input.setContext(MozcContext.newBuilder().setPrecedingText(precedingText))
            }
            lastOut = evalRawLocked(input)
            if (lastOut.hasResult() && lastOut.result.value.isNotEmpty()) {
                committedBuffer.append(lastOut.result.value)
            }
        }
        return toSnapshot(lastOut, committedOverride = committedBuffer.toString().ifEmpty { null })
    }

    private fun sendSpecialKeyLocked(
        specialKey: SpecialKey,
        fallback: MozcUiSnapshot.FallbackAction?,
    ): MozcUiSnapshot {
        ensureSessionLocked()
        val out = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_KEY)
                .setId(sessionId)
                .setKey(KeyEvent.newBuilder().setSpecialKey(specialKey)),
        )
        return toSnapshot(out, unconsumedFallbackAction = if (!out.consumed) fallback else null)
    }

    private fun submitCandidateLocked(candidateId: Int): MozcUiSnapshot {
        ensureSessionLocked()
        val out = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_COMMAND)
                .setId(sessionId)
                .setCommand(
                    SessionCommand.newBuilder()
                        .setType(SessionCommand.CommandType.SUBMIT_CANDIDATE)
                        .setId(candidateId),
                ),
        )
        return toSnapshot(out)
    }

    private fun sendUndoLocked(): MozcUiSnapshot {
        ensureSessionLocked()
        val out = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_COMMAND)
                .setId(sessionId)
                .setCommand(
                    SessionCommand.newBuilder()
                        .setType(SessionCommand.CommandType.UNDO_OR_REWIND),
                ),
        )
        return toSnapshot(out)
    }

    private fun requestNwpLocked(precedingText: String): MozcUiSnapshot {
        ensureSessionLocked()
        val out = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_COMMAND)
                .setId(sessionId)
                .setCommand(
                    SessionCommand.newBuilder()
                        .setType(SessionCommand.CommandType.REQUEST_NWP),
                )
                .setContext(MozcContext.newBuilder().setPrecedingText(precedingText)),
        )
        return toSnapshot(out)
    }

    private fun evalRawLocked(inputBuilder: Input.Builder): Output {
        val command = Command.newBuilder().setInput(inputBuilder.build()).build()
        val outBytes = MozcJni.evalCommand(command.toByteArray())
        return Command.parseFrom(outBytes).output
    }

    private fun toSnapshot(
        output: Output,
        committedOverride: String? = null,
        unconsumedFallbackAction: MozcUiSnapshot.FallbackAction? = null,
    ): MozcUiSnapshot {
        val rawPreeditBuilder = StringBuilder()
        var spannablePreedit: SpannableStringBuilder? = null
        if (output.hasPreedit() && output.preedit.segmentCount > 0) {
            val sb = SpannableStringBuilder()
            for (seg in output.preedit.segmentList) {
                val start = sb.length
                val text = seg.value
                sb.append(text)
                rawPreeditBuilder.append(text)
                val end = sb.length
                when (seg.annotation) {
                    Preedit.Segment.Annotation.HIGHLIGHT -> {
                        sb.setSpan(BackgroundColorSpan(highlightColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    Preedit.Segment.Annotation.UNDERLINE -> {
                        sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    else -> Unit
                }
            }
            spannablePreedit = sb
        }

        val rawPreedit = rawPreeditBuilder.toString()
        val pendingTail = extractPendingTailAscii(rawPreedit)
        lastPendingTailAscii = pendingTail

        val committed = committedOverride ?: if (output.hasResult() && output.result.value.isNotEmpty()) {
            output.result.value
        } else {
            null
        }

        val deletePreceding = if (output.hasDeletionRange() && output.deletionRange.length > 0) {
            output.deletionRange.length
        } else {
            0
        }

        val candidateList = if (output.hasAllCandidateWords()) output.allCandidateWords else null
        val candidates = candidateList?.candidatesList?.map { cw ->
            MozcCandidateItem(
                id = cw.id,
                value = cw.value,
                description = if (cw.hasAnnotation()) cw.annotation.description else "",
            )
        }.orEmpty()
        val focusedIdx = if (candidateList != null && candidateList.hasFocusedIndex()) {
            candidateList.focusedIndex
        } else {
            -1
        }

        return MozcUiSnapshot(
            consumed = output.consumed,
            preeditText = spannablePreedit,
            rawPreedit = rawPreedit,
            hasPreedit = rawPreedit.isNotEmpty(),
            pendingTailAscii = pendingTail,
            committedText = committed,
            deletePrecedingLength = deletePreceding,
            candidates = candidates,
            focusedCandidateIndex = focusedIdx,
            isZeroQuery = rawPreedit.isEmpty() && candidates.isNotEmpty(),
            unconsumedFallbackAction = unconsumedFallbackAction,
        )
    }

    companion object {
        @Volatile
        private var instance: MozcSessionManager? = null

        fun getInstance(context: Context): MozcSessionManager =
            instance ?: synchronized(this) {
                instance ?: MozcSessionManager(context.applicationContext).also { instance = it }
            }

        internal fun extractPendingTailAscii(rawPreedit: String): String {
            if (rawPreedit.isEmpty()) return ""
            var i = rawPreedit.length
            while (i > 0) {
                val c = rawPreedit[i - 1]
                if (c in 'a'..'z' || c in 'ａ'..'ｚ') {
                    i--
                } else {
                    break
                }
            }
            if (i == rawPreedit.length) return ""
            return rawPreedit.substring(i).map { c ->
                if (c in 'ａ'..'ｚ') (c.code - 0xFEE0).toChar() else c
            }.joinToString("")
        }
    }
}
