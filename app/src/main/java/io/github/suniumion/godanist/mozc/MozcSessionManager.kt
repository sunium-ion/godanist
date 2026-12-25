package io.github.suniumion.godanist.mozc

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.apps.inputmethod.libs.mozc.session.MozcJni
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Capability
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Command
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Context as MozcContext
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.DecoderExperimentParams
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Input
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Output
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.SessionCommand
import org.mozc.android.inputmethod.japanese.protobuf.ProtoConfig.Config
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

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
    private var currentPunctuationMethod: Config.PunctuationMethod = Config.PunctuationMethod.TOUTEN_KUTEN
    private var currentSymbolMethod: Config.SymbolMethod = Config.SymbolMethod.CORNER_BRACKET_MIDDLE_DOT
    private var lastRawPreedit: String = ""
    private var lastPendingTailAscii: String = ""
    private var lastSegmentCount: Int = 0
    private var lastHighlightedSegmentIndex: Int = -1
    private var lastFocusedCandidateId: Int = -1
    private var modeInitialized: Boolean = false
    private val sessionGeneration = AtomicLong(0L)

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
        sessionGeneration.incrementAndGet()
        executor.execute {
            runCatching { setInputModeLocked(table, compositionMode) }
                .onFailure { Log.w(TAG, "Failed to set Mozc input mode", it) }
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

    fun updatePunctuationAndSymbolConfig(
        punctuationMethod: Config.PunctuationMethod,
        symbolMethod: Config.SymbolMethod,
    ) {
        executor.execute {
            ensureSessionLocked()
            if (currentPunctuationMethod != punctuationMethod || currentSymbolMethod != symbolMethod) {
                currentPunctuationMethod = punctuationMethod
                currentSymbolMethod = symbolMethod
                applyConfigLocked()
            }
        }
    }

    fun reconvert(
        text: String,
        table: SpecialRomanjiTable = currentTable,
        replaceSelection: Boolean = false,
        deletePrecedingLength: Int = 0,
    ) {
        if (text.isEmpty()) return
        val expectedGen = sessionGeneration.incrementAndGet()
        executor.execute {
            if (sessionGeneration.get() != expectedGen) return@execute
            val snapshot = runCatching {
                reconvertLocked(text, table, replaceSelection, deletePrecedingLength)
            }.onFailure {
                Log.w(TAG, "Mozc reconvert failed", it)
            }.getOrNull() ?: return@execute
            mainHandler.post {
                if (sessionGeneration.get() == expectedGen) {
                    onSnapshot?.invoke(snapshot)
                }
            }
        }
    }

    fun reconvertSync(
        text: String,
        table: SpecialRomanjiTable = currentTable,
        replaceSelection: Boolean = false,
        deletePrecedingLength: Int = 0,
    ): MozcUiSnapshot =
        executor.submit(Callable { reconvertLocked(text, table, replaceSelection, deletePrecedingLength) }).get()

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

    fun sendLiteralInJapaneseMode(text: String, precedingText: String = "") {
        dispatch { sendLiteralInJapaneseModeLocked(text, precedingText) }
    }

    fun sendLiteralInJapaneseModeSync(text: String, precedingText: String = ""): MozcUiSnapshot =
        executor.submit(Callable { sendLiteralInJapaneseModeLocked(text, precedingText) }).get()

    fun replaceLastPreeditChar(
        expectedLastChar: Char,
        replacementChar: Char,
        precedingBeforePreedit: String = "",
    ) {
        dispatchOptional {
            replaceLastPreeditCharLocked(expectedLastChar, replacementChar, precedingBeforePreedit)
        }
    }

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
        sessionGeneration.incrementAndGet()
        executor.execute {
            runCatching {
                ensureSessionLocked()
                lastRawPreedit = ""
                lastPendingTailAscii = ""
                lastSegmentCount = 0
                lastHighlightedSegmentIndex = -1
                lastFocusedCandidateId = -1
                evalRawLocked(
                    Input.newBuilder()
                        .setType(Input.CommandType.SEND_COMMAND)
                        .setId(sessionId)
                        .setCommand(
                            SessionCommand.newBuilder()
                                .setType(SessionCommand.CommandType.RESET_CONTEXT),
                        ),
                )
            }.onFailure {
                Log.w(TAG, "Failed to reset Mozc context", it)
            }
        }
    }

    fun revertAndReset() {
        sessionGeneration.incrementAndGet()
        executor.execute {
            runCatching {
                ensureSessionLocked()
                lastRawPreedit = ""
                lastPendingTailAscii = ""
                lastSegmentCount = 0
                lastHighlightedSegmentIndex = -1
                lastFocusedCandidateId = -1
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
            }.onFailure {
                Log.w(TAG, "Failed to revert and reset Mozc context", it)
            }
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
        dispatchOptional { block() }
    }

    private fun dispatchOptional(block: () -> MozcUiSnapshot?) {
        val expectedGen = sessionGeneration.get()
        executor.execute {
            if (sessionGeneration.get() != expectedGen) return@execute
            val snapshot = runCatching { block() }
                .onFailure { Log.w(TAG, "Mozc dispatch failed", it) }
                .getOrNull() ?: return@execute
            mainHandler.post {
                if (sessionGeneration.get() == expectedGen) {
                    onSnapshot?.invoke(snapshot)
                }
            }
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
        val experimentParams = DecoderExperimentParams.newBuilder()
            .setEnableWeekdayZeroQueryPrediction(true)
            .setUserHistoryEnableCompoundNounPartialMatch(true)
            .build()
        val req = Request.newBuilder()
            .setZeroQuerySuggestion(true)
            .setMixedConversion(true)
            .setAutoPartialSuggestion(true)
            .setEmojiRewriterCapability(Request.RewriterCapability.ALL.number)
            .setSpecialRomanjiTable(currentTable)
            .setKanaModifierInsensitiveConversion(currentTable == SpecialRomanjiTable.GODAN_TO_HIRAGANA)
            .setSpaceOnAlphanumeric(Request.SpaceOnAlphanumeric.COMMIT)
            .setCrossingEdgeBehavior(Request.CrossingEdgeBehavior.COMMIT_WITHOUT_CONSUMING)
            .setDecoderExperimentParams(experimentParams)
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
            .setHistoryLearningLevel(
                if (currentIncognito) {
                    Config.HistoryLearningLevel.READ_ONLY
                } else {
                    Config.HistoryLearningLevel.DEFAULT_HISTORY
                },
            )
            .setSuggestionsSize(9)
            .setUseDictionarySuggest(true)
            .setUseHistorySuggest(!currentIncognito)
            .setUseEmojiConversion(true)
            .setPunctuationMethod(currentPunctuationMethod)
            .setSymbolMethod(currentSymbolMethod)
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

    private fun sendLiteralInJapaneseModeLocked(text: String, precedingText: String): MozcUiSnapshot {
        ensureSessionLocked()
        if (text.isEmpty()) {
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

        val keyBuilder = KeyEvent.newBuilder()
        if (text.length == 1) {
            val ch = text[0]
            val asciiDigit = when (ch) {
                in '0'..'9' -> ch
                in '０'..'９' -> ('0'.code + (ch.code - '０'.code)).toChar()
                else -> null
            }
            if (asciiDigit != null) {
                keyBuilder.setKeyCode(asciiDigit.code)
            } else {
                keyBuilder.setKeyString(text).setInputStyle(KeyEvent.InputStyle.AS_IS)
            }
        } else {
            keyBuilder.setKeyString(text).setInputStyle(KeyEvent.InputStyle.AS_IS)
        }

        val input = Input.newBuilder()
            .setType(Input.CommandType.SEND_KEY)
            .setId(sessionId)
            .setKey(keyBuilder)
        if (precedingText.isNotEmpty()) {
            input.setContext(MozcContext.newBuilder().setPrecedingText(precedingText))
        }
        val out = evalRawLocked(input)
        val noResult = !out.hasResult() || out.result.value.isEmpty()
        val fallbackLiteral = if (!out.consumed && !out.hasPreedit() && noResult) text else null
        return toSnapshot(out, unconsumedLiteralText = fallbackLiteral)
    }

    private fun replaceLastPreeditCharLocked(
        expectedLastChar: Char,
        replacementChar: Char,
        precedingBeforePreedit: String,
    ): MozcUiSnapshot? {
        ensureSessionLocked()
        if (!canReplaceLastPreeditChar(
                rawPreedit = lastRawPreedit,
                highlightedSegmentIndex = lastHighlightedSegmentIndex,
                pendingTailAscii = lastPendingTailAscii,
                expectedLastChar = expectedLastChar,
            )
        ) {
            return null
        }
        val beforeRawPreedit = lastRawPreedit
        val backOut = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_KEY)
                .setId(sessionId)
                .setKey(KeyEvent.newBuilder().setSpecialKey(SpecialKey.BACKSPACE)),
        )
        val afterBackRawPreedit = MozcSnapshotConverter.extractRawPreedit(backOut)
        if (!didBackspaceRemoveLastPreeditChar(beforeRawPreedit, afterBackRawPreedit)) {
            return toSnapshot(backOut)
        }
        val preceding = if (afterBackRawPreedit.isEmpty()) precedingBeforePreedit else ""
        return sendLiteralInJapaneseModeLocked(replacementChar.toString(), preceding)
    }

    private fun sendSpecialKeyLocked(
        specialKey: SpecialKey,
        fallback: MozcUiSnapshot.FallbackAction?,
    ): MozcUiSnapshot {
        ensureSessionLocked()
        if (specialKey == SpecialKey.ENTER &&
            lastSegmentCount > 1 &&
            lastHighlightedSegmentIndex in 0 until (lastSegmentCount - 1) &&
            lastFocusedCandidateId >= 0
        ) {
            val out = evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.SUBMIT_CANDIDATE)
                            .setId(lastFocusedCandidateId),
                    ),
            )
            return toSnapshot(out, isNwpRequest = true)
        }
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
        if (lastSegmentCount > 1 && lastHighlightedSegmentIndex in 0 until (lastSegmentCount - 1)) {
            evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_COMMAND)
                    .setId(sessionId)
                    .setCommand(
                        SessionCommand.newBuilder()
                            .setType(SessionCommand.CommandType.SELECT_CANDIDATE)
                            .setId(candidateId),
                    ),
            )
            val movedOut = evalRawLocked(
                Input.newBuilder()
                    .setType(Input.CommandType.SEND_KEY)
                    .setId(sessionId)
                    .setKey(KeyEvent.newBuilder().setSpecialKey(SpecialKey.RIGHT)),
            )
            return toSnapshot(movedOut)
        }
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
        return toSnapshot(out, isNwpRequest = true)
    }

    private fun reconvertLocked(
        text: String,
        table: SpecialRomanjiTable,
        replaceSelection: Boolean,
        deletePrecedingLength: Int,
    ): MozcUiSnapshot {
        ensureSessionLocked()
        setInputModeLocked(table, CompositionMode.HIRAGANA)
        lastRawPreedit = ""
        lastPendingTailAscii = ""
        lastSegmentCount = 0
        lastHighlightedSegmentIndex = -1
        lastFocusedCandidateId = -1
        evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_COMMAND)
                .setId(sessionId)
                .setCommand(
                    SessionCommand.newBuilder()
                        .setType(SessionCommand.CommandType.RESET_CONTEXT),
                ),
        )
        val out = evalRawLocked(
            Input.newBuilder()
                .setType(Input.CommandType.SEND_COMMAND)
                .setId(sessionId)
                .setCommand(
                    SessionCommand.newBuilder()
                        .setType(SessionCommand.CommandType.CONVERT_REVERSE)
                        .setText(text),
                ),
        )
        val succeeded = (out.hasPreedit() && out.preedit.segmentCount > 0) ||
            (out.hasResult() && out.result.value.isNotEmpty())
        if (!succeeded) {
            return toSnapshot(
                out,
                deletePrecedingOverride = 0,
                replaceSelection = false,
                unconsumedLiteralText = null,
            )
        }
        return toSnapshot(
            out,
            deletePrecedingOverride = if (!replaceSelection && deletePrecedingLength > 0) {
                deletePrecedingLength
            } else {
                null
            },
            replaceSelection = replaceSelection,
        )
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
        return toSnapshot(out, isNwpRequest = true)
    }

    private fun evalRawLocked(inputBuilder: Input.Builder): Output {
        val command = Command.newBuilder().setInput(inputBuilder.build()).build()
        val outBytes = MozcJni.evalCommand(command.toByteArray())
        return Command.parseFrom(outBytes).output
    }

    private fun toSnapshot(
        output: Output,
        committedOverride: String? = null,
        deletePrecedingOverride: Int? = null,
        replaceSelection: Boolean = false,
        unconsumedFallbackAction: MozcUiSnapshot.FallbackAction? = null,
        isNwpRequest: Boolean = false,
        unconsumedLiteralText: String? = null,
    ): MozcUiSnapshot {
        val result = MozcSnapshotConverter.toSnapshot(
            output = output,
            highlightColor = highlightColor,
            committedOverride = committedOverride,
            deletePrecedingOverride = deletePrecedingOverride,
            replaceSelection = replaceSelection,
            unconsumedFallbackAction = unconsumedFallbackAction,
            isNwpRequest = isNwpRequest,
            unconsumedLiteralText = unconsumedLiteralText,
        )
        lastSegmentCount = result.segmentCount
        lastHighlightedSegmentIndex = result.highlightedSegmentIndex
        lastRawPreedit = result.snapshot.rawPreedit
        lastPendingTailAscii = result.pendingTailAscii
        lastFocusedCandidateId = result.focusedCandidateId
        return result.snapshot
    }

    companion object {
        private const val TAG = "MozcSessionManager"

        @Volatile
        private var instance: MozcSessionManager? = null

        fun getInstance(context: Context): MozcSessionManager =
            instance ?: synchronized(this) {
                instance ?: MozcSessionManager(context.applicationContext).also { instance = it }
            }

        internal fun extractPendingTailAscii(rawPreedit: String): String =
            MozcSnapshotConverter.extractPendingTailAscii(rawPreedit)

        internal fun canReplaceLastPreeditChar(
            rawPreedit: String,
            highlightedSegmentIndex: Int,
            pendingTailAscii: String,
            expectedLastChar: Char,
        ): Boolean =
            rawPreedit.isNotEmpty() &&
                highlightedSegmentIndex < 0 &&
                pendingTailAscii.isEmpty() &&
                rawPreedit.last() == expectedLastChar

        internal fun didBackspaceRemoveLastPreeditChar(
            beforeRawPreedit: String,
            afterRawPreedit: String,
        ): Boolean =
            beforeRawPreedit.isNotEmpty() &&
                afterRawPreedit == beforeRawPreedit.dropLast(1)
    }
}
