package io.github.suniumion.godanist.ime

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.clipboard.ClipboardEditPopupView
import io.github.suniumion.godanist.clipboard.ClipboardEntry
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.clipboard.ClipboardKeyboardView
import io.github.suniumion.godanist.godan.GodanCommand
import io.github.suniumion.godanist.godan.GodanKeyboardView
import io.github.suniumion.godanist.keyboard.flick.FlickCommand
import io.github.suniumion.godanist.keyboard.flick.FlickKeyboardMode
import io.github.suniumion.godanist.keyboard.flick.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.number.NumberCommand
import io.github.suniumion.godanist.keyboard.number.NumberKeyboardView
import io.github.suniumion.godanist.keyboard.number.NumberPadMode
import io.github.suniumion.godanist.keyboard.qwerty.QwertyCommand
import io.github.suniumion.godanist.keyboard.qwerty.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.qwerty.QwertyMode
import io.github.suniumion.godanist.keyboard.symbol.SymbolCommand
import io.github.suniumion.godanist.keyboard.symbol.SymbolKeyboardView
import io.github.suniumion.godanist.keyboard.editing.TextEditingCommand
import io.github.suniumion.godanist.keyboard.editing.TextEditingKeyboardView
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import io.github.suniumion.godanist.otp.OtpNotificationStore
import io.github.suniumion.godanist.prediction.EnglishWordPredictor
import io.github.suniumion.godanist.settings.ClipboardRetention
import io.github.suniumion.godanist.settings.EnglishKeyboardMode
import io.github.suniumion.godanist.settings.JapaneseKeyboardMode
import io.github.suniumion.godanist.settings.OneHandedMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import io.github.suniumion.godanist.settings.SettingsActivity
import io.github.suniumion.godanist.settings.ThemeMode
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import io.github.suniumion.godanist.theme.ThemePaletteResolver
import io.github.suniumion.godanist.ui.CandidateBarView
import io.github.suniumion.godanist.ui.dp
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable
import kotlin.math.roundToInt

class GodanistImeService : InputMethodService(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    private enum class ActiveLayer {
        GODAN,
        FLICK_JP,
        FLICK_EN,
        QWERTY_EN,
        QWERTY_ROMAJI,
        SYMBOLS,
        CLIPBOARD,
        TEXT_EDITING,
        NUMBER,
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var mozc: MozcSessionManager
    private lateinit var nextWordHistory: NextWordHistoryStore
    private lateinit var clipboardStore: ClipboardHistoryStore
    private lateinit var englishPredictor: EnglishWordPredictor

    private lateinit var rootContainer: LinearLayout
    private lateinit var keyboardAreaFrame: FrameLayout
    private lateinit var clipboardEditPopup: ClipboardEditPopupView
    private lateinit var scaledImeContainer: ScaledImeContainer
    private lateinit var imeShell: LinearLayout
    private lateinit var candidateBar: CandidateBarView
    private lateinit var keyboardContainer: FrameLayout
    private lateinit var godanView: GodanKeyboardView
    private lateinit var flickView: FlickKeyboardView
    private lateinit var qwertyView: QwertyKeyboardView
    private lateinit var symbolView: SymbolKeyboardView
    private lateinit var clipboardView: ClipboardKeyboardView
    private lateinit var textEditingView: TextEditingKeyboardView
    private lateinit var numberView: NumberKeyboardView
    private lateinit var oneHandedSidePanel: OneHandedSidePanelView

    private var activeLayer: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeSymbols: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeClipboard: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeTextEditing: ActiveLayer = ActiveLayer.GODAN
    private var isJapaneseMode: Boolean = true
    private val editorSync = ImeEditorSync()
    private val predictionCoordinator = ImePredictionCoordinator()
    private val inlineAutofill = ImeInlineAutofillController()
    private val selectionController = ImeTextSelectionController()
    private val clipboardEditController = ImeClipboardEditController(editorSync)
    private val deleteDialog = ImeCandidateDeleteDialog()
    private lateinit var feedbackController: ImeFeedbackController

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastActionWasEnglish12KeyChar: Boolean = false
    private var isTemporaryIncognito: Boolean = false
    private var pendingClipboardSuggestions: List<String> = emptyList()
    private var pendingClipboardAtMs: Long = 0L

    private val otpStoreListener: () -> Unit = {
        if (::candidateBar.isInitialized && !editorSync.hasPreeditInEditor) {
            if (isEnglishTextLayer()) {
                updateEnglishPredictions()
            } else {
                candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
        feedbackController = ImeFeedbackController(this, prefs)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)
        OtpNotificationStore.addListener(otpStoreListener)
        nextWordHistory = NextWordHistoryStore.getInstance(this)
        englishPredictor = EnglishWordPredictor.fromAssets(this)
        clipboardStore = ClipboardHistoryStore(
            getSharedPreferences(ClipboardHistoryStore.PREFS_NAME, MODE_PRIVATE),
        ).apply {
            prefs.clipboardRetention.applyTo(this)
            val clipboardEnabled = prefs.clipboardRetention != ClipboardRetention.OFF
            recordingEnabled = clipboardEnabled
            attachSystemClipboard(this@GodanistImeService)
            onChanged = {
                mainHandler.post {
                    if (::clipboardView.isInitialized && activeLayer == ActiveLayer.CLIPBOARD) {
                        clipboardView.refresh()
                    }
                }
            }
            onRecorded = { recordedTexts ->
                mainHandler.post {
                    offerClipboardInlineSuggestions(recordedTexts)
                }
            }
            if (clipboardEnabled) {
                startObserving()
            } else {
                clearUnpinned()
            }
        }

        mozc = MozcSessionManager.getInstance(this).apply {
            onSnapshot = ::applyMozcSnapshot
            initializeAsync()
        }
    }

    override fun onCreateInputView(): View {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = null
        }
        clipboardEditPopup = ClipboardEditPopupView(this).apply {
            onSave = { _, _ -> closeClipboardEditor(save = true, returnToClipboard = true) }
            onCancel = { closeClipboardEditor(save = false, returnToClipboard = true) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onUserCursorMoved = { offset ->
                finishAndResetComposition()
                predictionCoordinator.resetChain()
                selectionController.reset()
                if (::textEditingView.isInitialized) textEditingView.selectionActive = false
                editorSync.handleUpdateSelection(offset, offset, -1, -1)
            }
        }
        rootContainer.addView(
            clipboardEditPopup,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        keyboardAreaFrame = FrameLayout(this)
        imeShell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        candidateBar = createCandidateBar()
        keyboardContainer = FrameLayout(this)
        createKeyboardViews()

        keyboardContainer.addView(godanView, matchParentParams())
        keyboardContainer.addView(flickView, matchParentParams())
        keyboardContainer.addView(qwertyView, matchParentParams())
        keyboardContainer.addView(symbolView, matchParentParams())
        keyboardContainer.addView(clipboardView, matchParentParams())
        keyboardContainer.addView(textEditingView, matchParentParams())
        keyboardContainer.addView(numberView, matchParentParams())

        imeShell.addView(
            candidateBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)),
        )
        imeShell.addView(
            keyboardContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboardHeightPx()),
        )

        scaledImeContainer = ScaledImeContainer(this).apply {
            addView(
                imeShell,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        keyboardAreaFrame.addView(
            scaledImeContainer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        oneHandedSidePanel = OneHandedSidePanelView(this).apply {
            onExit = {
                prefs.oneHandedMode = OneHandedMode.OFF
                performKeyFeedback()
            }
            onSwitchSide = {
                prefs.oneHandedMode = if (prefs.oneHandedMode == OneHandedMode.LEFT) {
                    OneHandedMode.RIGHT
                } else {
                    OneHandedMode.LEFT
                }
                performKeyFeedback()
            }
            onResize = {
                prefs.cycleOneHandedScale()
                performKeyFeedback()
            }
        }
        keyboardAreaFrame.addView(
            oneHandedSidePanel,
            FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END),
        )
        rootContainer.addView(
            keyboardAreaFrame,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(0, 0, 0, navBars.bottom)
            insets
        }

        applyAllPreferences()
        updateActiveLayerViews()
        refreshClipboardInlineSuggestions()
        return rootContainer
    }

    private fun createCandidateBar(): CandidateBarView = CandidateBarView(this).apply {
        onCandidateClick = { item ->
            performKeyFeedback()
            when {
                item.isOtpCandidate -> commitOtpCandidate(item.value)
                item.isEnglishPrediction -> commitEnglishPrediction(item.value)
                item.isSyntheticNwp -> commitSyntheticNwpCandidate(item.value)
                else -> mozc.submitCandidate(item.id)
            }
        }
        onCandidateLongClick = { item ->
            if (!item.isOtpCandidate && (!item.isSyntheticNwp || item.learnedHistoryKey != null)) {
                confirmDeleteLearnedCandidate(item)
            }
        }
        onOpenSettings = {
            startActivity(
                Intent(this@GodanistImeService, SettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
        onCycleTheme = {
            performKeyFeedback()
            prefs.themeMode = when (prefs.themeMode) {
                ThemeMode.DYNAMIC -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.DARK, ThemeMode.SYSTEM -> ThemeMode.DYNAMIC
            }
        }
        onToggleOneHanded = {
            performKeyFeedback()
            prefs.oneHandedMode = if (prefs.oneHandedMode == OneHandedMode.OFF) {
                prefs.lastOneHandedSide
            } else {
                OneHandedMode.OFF
            }
        }
        onOpenClipboard = {
            performKeyFeedback()
            if (clipboardEditController.isEditing) {
                closeClipboardEditor(save = false, returnToClipboard = true)
            } else {
                finishAndResetComposition()
                clipboardStore.syncFromSystemClipboard()
                if (activeLayer != ActiveLayer.CLIPBOARD) {
                    layerBeforeClipboard = underlyingTextLayer(activeLayer)
                    activeLayer = ActiveLayer.CLIPBOARD
                    updateActiveLayerViews()
                } else {
                    clipboardView.refresh()
                }
            }
        }
        onOpenTextEditing = {
            performKeyFeedback()
            finishAndResetComposition()
            selectionController.reset()
            textEditingView.selectionActive = false
            if (activeLayer != ActiveLayer.TEXT_EDITING) {
                layerBeforeTextEditing = underlyingTextLayer(activeLayer)
                activeLayer = ActiveLayer.TEXT_EDITING
                updateActiveLayerViews()
            }
        }
        onToggleIncognito = {
            performKeyFeedback()
            isTemporaryIncognito = !isTemporaryIncognito
            candidateBar.setIncognitoActive(isTemporaryIncognito)
            syncIncognitoState()
            if (isTemporaryIncognito) {
                predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
                if (!editorSync.hasPreeditInEditor) {
                    if (isEnglishTextLayer()) {
                        updateEnglishPredictions()
                    } else {
                        candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
                    }
                }
            } else if (isEnglishTextLayer() && !editorSync.hasPreeditInEditor) {
                updateEnglishPredictions()
            }
        }
        onExpandChanged = { expanded -> updateHeightsForExpansion(expanded) }
        onHasCandidatesChanged = { updateHeightsForExpansion(isExpanded) }
    }

    private fun createKeyboardViews() {
        godanView = GodanKeyboardView(this).apply {
            onCode = { code ->
                when (code) {
                    "*" -> applyKanaModifier(KanaModifierKind.CYCLE)
                    "\"" -> applyKanaModifier(KanaModifierKind.DAKUTEN)
                    "'" -> applyKanaModifier(KanaModifierKind.HANDAKUTEN)
                    "`" -> applyKanaModifier(KanaModifierKind.SMALL)
                    else -> mozc.sendGodanCode(code, precedingTextIfStartingComposition())
                }
            }
            onLiteral = { literal ->
                mozc.sendLiteralInJapaneseMode(literal, precedingTextIfStartingComposition())
            }
            onCommand = { cmd -> handleGodanCommand(cmd) }
            onDeleteRepeat = { active -> setDeleteRepeat(active) }
            onSlotTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        flickView = FlickKeyboardView(this).apply {
            onLiteral = { literal ->
                if (activeLayer == ActiveLayer.FLICK_JP) {
                    lastActionWasEnglish12KeyChar = false
                    mozc.sendLiteralInJapaneseMode(literal, precedingTextIfStartingComposition())
                } else {
                    val ch = literal.firstOrNull()
                    if (ch != null && !ch.isLetter() && ch != '\'') {
                        recordCompletedEnglishWordIfAllowed()
                    }
                    commitLiteralText(literal)
                    lastActionWasEnglish12KeyChar = literal.length == 1 && literal[0].isLetter()
                    if (activeLayer == ActiveLayer.FLICK_EN) {
                        updateEnglishPredictions()
                    }
                }
            }
            onCommand = { cmd -> handleFlickCommand(cmd) }
            onDeleteRepeat = { active -> setDeleteRepeat(active) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        qwertyView = QwertyKeyboardView(this).apply {
            onChar = { ch ->
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI) {
                    if (ch.code > 0x7F) {
                        mozc.sendLiteralInJapaneseMode(ch.toString(), precedingTextIfStartingComposition())
                    } else {
                        mozc.sendChar(ch, precedingTextIfStartingComposition())
                    }
                } else {
                    if (activeLayer == ActiveLayer.QWERTY_EN && !ch.isLetter() && ch != '\'') {
                        recordCompletedEnglishWordIfAllowed()
                    }
                    commitLiteralText(ch.toString())
                    if (activeLayer == ActiveLayer.QWERTY_EN) {
                        updateEnglishPredictions()
                    }
                }
            }
            onCommand = { cmd -> handleQwertyCommand(cmd) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        symbolView = SymbolKeyboardView(this).apply {
            onLiteral = { text ->
                if (isJapaneseMode) {
                    mozc.sendLiteralInJapaneseMode(text, precedingTextIfStartingComposition())
                } else {
                    commitLiteralText(text)
                }
            }
            onDirectLiteral = { text -> commitLiteralText(text) }
            onCommand = { cmd -> handleSymbolCommand(cmd) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
        }

        clipboardView = ClipboardKeyboardView(this).apply {
            setStore(clipboardStore)
            onPasteText = { text -> commitLiteralText(text) }
            onEditEntry = { entry -> openClipboardEditor(entry) }
            onBack = {
                activeLayer = layerBeforeClipboard
                updateActiveLayerViews()
            }
            onBackspace = { handleSymbolCommand(SymbolCommand.BACKSPACE) }
            onEnter = { handleSymbolCommand(SymbolCommand.ENTER) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        textEditingView = TextEditingKeyboardView(this).apply {
            onCommand = { cmd -> handleTextEditingCommand(cmd) }
            onBack = {
                selectionController.reset()
                selectionActive = false
                activeLayer = layerBeforeTextEditing
                updateActiveLayerViews()
            }
            onBackspace = {
                selectionController.reset()
                selectionActive = false
                performEditorBackspace()
            }
            onEnter = {
                selectionController.reset()
                selectionActive = false
                performEditorEnter()
            }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        numberView = NumberKeyboardView(this).apply {
            onLiteral = { text -> commitLiteralText(text) }
            onCommand = { cmd -> handleNumberCommand(cmd) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) {
            inlineAutofill.reset()
            if (::candidateBar.isInitialized) {
                candidateBar.clearInlineSuggestions()
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        mozc.onSnapshot = ::applyMozcSnapshot
        editorSync.onStartInput(info)
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false

        syncIncognitoState(info)
        mozc.resetContext()
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
            if (inlineAutofill.pendingViews.isNotEmpty()) {
                candidateBar.setInlineSuggestions(inlineAutofill.pendingViews)
            }
        }

        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val subtypeLocale = imm?.currentInputMethodSubtype?.locale.orEmpty()
        isJapaneseMode = !subtypeLocale.startsWith("en", ignoreCase = true)
        applyEnterActionToKeyboards(EnterAction.fromEditorInfo(info))
        selectionController.reset()
        clipboardStore.syncFromSystemClipboard()
        refreshClipboardInlineSuggestions()

        val numberMode = NumberPadMode.fromInputType(info?.inputType ?: 0)
        if (numberMode != null) {
            if (::numberView.isInitialized) numberView.mode = numberMode
            activeLayer = ActiveLayer.NUMBER
            mozc.setInputMode(SpecialRomanjiTable.DEFAULT_TABLE, CompositionMode.HALF_ASCII)
            if (::godanView.isInitialized) {
                updateActiveLayerViews()
            }
        } else {
            syncLayerWithLanguageMode()
        }
        applyAllPreferences()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (::clipboardStore.isInitialized) {
            clipboardStore.syncFromSystemClipboard()
        }
        refreshClipboardInlineSuggestions()
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val locale = newSubtype?.locale.orEmpty()
        isJapaneseMode = !locale.startsWith("en", ignoreCase = true)
        finishAndResetComposition()
        syncLayerWithLanguageMode()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        clipboardEditController.resetBackFlag()
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        deleteDialog.dismiss()
        cancelAllKeyboardInputs()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        clipboardEditController.resetBackFlag()
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        deleteDialog.dismiss()
        cancelAllKeyboardInputs()
        setDeleteRepeat(false)
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        nextWordHistory.flushSync()
        mozc.syncData()
        editorSync.clearComposingFlag()
        setKeyboardsComposing(false)
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
            if (finishingInput) {
                candidateBar.clearInlineSuggestions()
            }
        }
        if (finishingInput) {
            inlineAutofill.reset()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? =
        inlineAutofill.createRequest(this, resolveCurrentPalette())

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean =
        inlineAutofill.handleResponse(this, response) { ready ->
            if (::candidateBar.isInitialized) {
                if (ready.isEmpty()) candidateBar.clearInlineSuggestions()
                else candidateBar.setInlineSuggestions(ready)
            }
        }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK &&
            clipboardEditController.handleBackDown { closeClipboardEditor(save = false, returnToClipboard = true) }
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && clipboardEditController.handleBackUp()) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (clipboardEditController.isInputRouted) return
        when (editorSync.handleUpdateSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)) {
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT -> return
            ImeEditorSync.SelectionAction.RESET_ACTIVE_COMPOSITION -> {
                predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
                activeInputConnection()?.finishComposingText()
                mozc.revertAndReset()
                setKeyboardsComposing(false)
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.CLEAR_SELECTION_NON_EMPTY -> {
                predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
                mozc.resetContext()
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET -> {
                predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
                if (activeLayer != ActiveLayer.NUMBER && isJapaneseMode && !isEffectiveIncognito()) {
                    val preceding = currentPrecedingText()
                    if (preceding.isNotEmpty()) {
                        mozc.requestNextWordPrediction(preceding)
                    } else if (::candidateBar.isInitialized) {
                        candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
                    }
                } else if (isEnglishTextLayer()) {
                    updateEnglishPredictions()
                }
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == PreferencesRepository.KEY_LAST_ONE_HANDED_SIDE) return
        applyAllPreferences()
        if (key == PreferencesRepository.KEY_LEARNING_ENABLED ||
            key == PreferencesRepository.KEY_CLIPBOARD_RETENTION
        ) {
            syncIncognitoState()
        } else if (key == PreferencesRepository.KEY_LEARNING_CLEARED_AT) {
            if (::englishPredictor.isInitialized) {
                englishPredictor.reloadHistory()
            }
            if (::symbolView.isInitialized) {
                symbolView.clearHistory()
            }
        }
        if ((key == PreferencesRepository.KEY_JAPANESE_KEYBOARD && isJapaneseMode ||
                key == PreferencesRepository.KEY_ENGLISH_KEYBOARD && !isJapaneseMode) &&
            activeLayer != ActiveLayer.SYMBOLS &&
            activeLayer != ActiveLayer.CLIPBOARD &&
            activeLayer != ActiveLayer.TEXT_EDITING &&
            activeLayer != ActiveLayer.NUMBER
        ) {
            finishAndResetComposition()
            syncLayerWithLanguageMode()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cancelAllKeyboardInputs()
        applyAllPreferences()
    }

    override fun onDestroy() {
        deleteDialog.dismiss()
        cancelAllKeyboardInputs()
        if (::feedbackController.isInitialized) feedbackController.cancel()
        clipboardStore.onChanged = {}
        clipboardStore.stopObserving()
        OtpNotificationStore.removeListener(otpStoreListener)
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        mozc.onSnapshot = null
        inlineAutofill.reset()
        mainHandler.removeCallbacksAndMessages(null)
        nextWordHistory.flushSync()
        mozc.syncData()
        super.onDestroy()
    }

    private fun handleGodanCommand(cmd: GodanCommand) {
        when (cmd) {
            GodanCommand.UNDO -> mozc.sendUndo()
            GodanCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = true)
            GodanCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = true)
            GodanCommand.SYMBOL_LAYER -> openSymbolLayer()
            GodanCommand.MODE_SWITCH -> toggleLanguageMode()
            GodanCommand.SPACE -> dispatchSpace(routeToMozcWhenComposing = true)
            GodanCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = true)
            GodanCommand.SHOW_IME_PICKER -> showInputMethodPicker()
        }
    }

    private fun handleQwertyCommand(cmd: QwertyCommand) {
        val isRomaji = activeLayer == ActiveLayer.QWERTY_ROMAJI
        when (cmd) {
            QwertyCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = isRomaji)
            QwertyCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = isRomaji)
            QwertyCommand.SPACE -> dispatchSpace(
                routeToMozcWhenComposing = isRomaji,
                recordEnglishWord = activeLayer == ActiveLayer.QWERTY_EN,
            )
            QwertyCommand.SYMBOL_LAYER -> openSymbolLayer()
            QwertyCommand.MODE_SWITCH -> toggleLanguageMode()
            QwertyCommand.SHOW_IME_PICKER -> showInputMethodPicker()
            QwertyCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = isRomaji)
            QwertyCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = isRomaji)
            QwertyCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = isRomaji)
            QwertyCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = isRomaji)
            QwertyCommand.SHIFT -> Unit
        }
    }

    private fun handleFlickCommand(cmd: FlickCommand) {
        if (cmd != FlickCommand.CASE_TOGGLE) {
            lastActionWasEnglish12KeyChar = false
        }
        val isJpFlick = activeLayer == ActiveLayer.FLICK_JP
        when (cmd) {
            FlickCommand.UNDO -> mozc.sendUndo()
            FlickCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = isJpFlick)
            FlickCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = isJpFlick)
            FlickCommand.SYMBOL_LAYER -> openSymbolLayer()
            FlickCommand.MODE_SWITCH -> toggleLanguageMode()
            FlickCommand.SPACE -> {
                dispatchSpace(
                    routeToMozcWhenComposing = isJpFlick,
                    recordEnglishWord = activeLayer == ActiveLayer.FLICK_EN,
                )
                if (!editorSync.hasPreeditInEditor && activeLayer == ActiveLayer.FLICK_EN) {
                    candidateBar.submitCandidates(emptyList())
                }
            }
            FlickCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = isJpFlick)
            FlickCommand.KANA_MOD_CYCLE -> applyKanaModifier(KanaModifierKind.CYCLE)
            FlickCommand.KANA_MOD_DAKUTEN -> applyKanaModifier(KanaModifierKind.DAKUTEN)
            FlickCommand.KANA_MOD_HANDAKUTEN -> applyKanaModifier(KanaModifierKind.HANDAKUTEN)
            FlickCommand.KANA_MOD_SMALL -> applyKanaModifier(KanaModifierKind.SMALL)
            FlickCommand.CASE_TOGGLE -> handleFlickCaseToggle()
        }
    }

    private fun handleFlickCaseToggle() {
        val ic = activeInputConnection()
        val prev = if (lastActionWasEnglish12KeyChar) {
            ic?.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull()
        } else {
            null
        }
        if (prev != null && (prev in 'a'..'z' || prev in 'A'..'Z')) {
            val toggled = if (prev.isLowerCase()) prev.uppercaseChar() else prev.lowercaseChar()
            ic?.deleteSurroundingText(1, 0)
            commitLiteralText(toggled.toString())
            updateEnglishPredictions()
        } else {
            flickView.cycleShiftFromCaseToggle()
        }
    }

    private fun handleNumberCommand(cmd: NumberCommand) {
        when (cmd) {
            NumberCommand.BACKSPACE -> performEditorBackspace()
            NumberCommand.SPACE -> commitLiteralText(" ")
            NumberCommand.ENTER -> performEditorEnter()
            NumberCommand.SWITCH_TO_TEXT -> syncLayerWithLanguageMode()
        }
    }

    private fun handleSymbolCommand(cmd: SymbolCommand) {
        when (cmd) {
            SymbolCommand.BACK_TO_PREVIOUS -> {
                activeLayer = layerBeforeSymbols
                updateActiveLayerViews()
            }
            SymbolCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = isJapaneseMode)
            SymbolCommand.SPACE -> dispatchSpace(routeToMozcWhenComposing = isJapaneseMode)
            SymbolCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = isJapaneseMode)
            SymbolCommand.TOGGLE_PAGE -> Unit
        }
    }

    private fun handleTextEditingCommand(cmd: TextEditingCommand) {
        val ic = activeInputConnection() ?: return
        when (cmd) {
            TextEditingCommand.CURSOR_LEFT -> selectionController.moveHorizontal(ic, -1, ::dispatchActiveKeyEvent)
            TextEditingCommand.CURSOR_RIGHT -> selectionController.moveHorizontal(ic, +1, ::dispatchActiveKeyEvent)
            TextEditingCommand.CURSOR_UP -> selectionController.moveVertical(ic, activeEditorInfo(), -1, ::dispatchActiveKeyEvent)
            TextEditingCommand.CURSOR_DOWN -> selectionController.moveVertical(ic, activeEditorInfo(), +1, ::dispatchActiveKeyEvent)
            TextEditingCommand.LINE_START -> selectionController.moveToBoundary(ic, toEnd = false)
            TextEditingCommand.LINE_END -> selectionController.moveToBoundary(ic, toEnd = true)
            TextEditingCommand.TOGGLE_SELECT -> selectionController.toggleSelection(ic)
            TextEditingCommand.SELECT_ALL -> selectionController.selectAll(ic)
            TextEditingCommand.CUT -> {
                selectionController.cut(this, ic, editorSync)
                clipboardStore.syncFromSystemClipboard()
            }
            TextEditingCommand.COPY -> {
                selectionController.copy(this, ic)
                clipboardStore.syncFromSystemClipboard()
            }
            TextEditingCommand.PASTE -> selectionController.paste(this, ic, editorSync)
            TextEditingCommand.UNDO -> selectionController.undo(ic)
        }
        if (::textEditingView.isInitialized) {
            textEditingView.selectionActive = selectionController.isSelecting
        }
    }

    private fun underlyingTextLayer(layer: ActiveLayer): ActiveLayer = when (layer) {
        ActiveLayer.SYMBOLS -> layerBeforeSymbols
        ActiveLayer.CLIPBOARD -> layerBeforeClipboard
        ActiveLayer.TEXT_EDITING -> layerBeforeTextEditing
        else -> layer
    }

    private fun openSymbolLayer() {
        finishAndResetComposition()
        layerBeforeSymbols = activeLayer
        activeLayer = ActiveLayer.SYMBOLS
        updateActiveLayerViews()
    }

    private fun dispatchBackspace(routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && editorSync.hasPreeditInEditor) {
            mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
        } else {
            performEditorBackspace()
        }
    }

    private fun dispatchEnter(routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && editorSync.hasPreeditInEditor) {
            mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
        } else {
            performEditorEnter()
        }
    }

    private fun dispatchSpace(routeToMozcWhenComposing: Boolean, recordEnglishWord: Boolean = false) {
        if (routeToMozcWhenComposing && editorSync.hasPreeditInEditor) {
            mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
        } else {
            if (recordEnglishWord) {
                recordCompletedEnglishWordIfAllowed()
            }
            commitLiteralText(currentSpaceText())
        }
    }

    private fun dispatchCursorHorizontal(delta: Int, routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && editorSync.hasPreeditInEditor) {
            if (delta < 0) {
                mozc.sendSpecialKey(SpecialKey.VIRTUAL_LEFT, MozcUiSnapshot.FallbackAction.CURSOR_LEFT)
            } else {
                mozc.sendSpecialKey(SpecialKey.VIRTUAL_RIGHT, MozcUiSnapshot.FallbackAction.CURSOR_RIGHT)
            }
        } else {
            moveEditorCursor(delta)
        }
    }

    private fun dispatchCursorVertical(deltaY: Int, blockWhenComposing: Boolean) {
        if (!(blockWhenComposing && editorSync.hasPreeditInEditor)) {
            moveEditorCursorVertical(deltaY)
        }
    }

    private fun recordCompletedEnglishWordIfAllowed() {
        if (!prefs.learningEnabled || isEffectiveIncognito()) return
        val completed = currentEnglishTrailingWord()
        if (completed.length >= 2) {
            englishPredictor.recordUsage(completed)
        }
    }

    private fun toggleOneHandedMode(target: OneHandedMode) {
        prefs.oneHandedMode = if (prefs.oneHandedMode == target) OneHandedMode.OFF else target
    }

    private fun applyKanaModifier(kind: KanaModifierKind) {
        val lastChar = activeInputConnection()?.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull() ?: return
        val nextChar = KanaCharacterTransformer.transform(lastChar, kind) ?: return
        if (nextChar == lastChar) return
        if (editorSync.hasPreeditInEditor) {
            mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
            mozc.sendLiteralInJapaneseMode(nextChar.toString(), precedingTextIfStartingComposition())
        } else {
            activeInputConnection()?.deleteSurroundingText(1, 0)
            commitLiteralText(nextChar.toString())
        }
    }

    private fun applyMozcSnapshot(snapshot: MozcUiSnapshot) {
        if (snapshot.deletePrecedingLength > 0) {
            predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        } else if (!snapshot.committedText.isNullOrEmpty()) {
            recordCommittedToken(snapshot.committedText)
        }
        editorSync.applyMozcSnapshot(activeInputConnection(), snapshot)
        setKeyboardsComposing(snapshot.hasPreedit)

        if (::candidateBar.isInitialized) {
            val canPredictNwp = isJapaneseMode && activeLayer != ActiveLayer.NUMBER && !isEffectiveIncognito()
            val enriched = predictionCoordinator.enrichWithNextWordPredictions(
                snapshot = snapshot,
                precedingText = currentPrecedingText(),
                nextWordHistory = if (::nextWordHistory.isInitialized) nextWordHistory else null,
                canPredict = canPredictNwp,
                learningEnabled = prefs.learningEnabled,
            )
            val candidates = prependOtpCandidateIfAvailable(enriched)
            candidateBar.submitCandidates(candidates, snapshot.focusedCandidateIndex)
        }

        when (snapshot.unconsumedFallbackAction) {
            MozcUiSnapshot.FallbackAction.BACKSPACE -> performEditorBackspace()
            MozcUiSnapshot.FallbackAction.ENTER -> performEditorEnter()
            MozcUiSnapshot.FallbackAction.SPACE -> commitLiteralText(currentSpaceText())
            MozcUiSnapshot.FallbackAction.CURSOR_LEFT -> moveEditorCursor(-1)
            MozcUiSnapshot.FallbackAction.CURSOR_RIGHT -> moveEditorCursor(+1)
            null -> Unit
        }
        if (!snapshot.unconsumedLiteralText.isNullOrEmpty()) {
            commitLiteralText(snapshot.unconsumedLiteralText)
        }
    }

    private fun commitSyntheticNwpCandidate(text: String) {
        recordCommittedToken(text)
        commitLiteralText(text, resetHistoryChain = false)
        if (isJapaneseMode && !isEffectiveIncognito()) {
            val preceding = currentPrecedingText().ifEmpty { text }
            if (preceding.isNotEmpty()) {
                mozc.requestNextWordPrediction(preceding)
            }
        }
    }

    private fun commitLiteralText(text: String, resetHistoryChain: Boolean = true) {
        val ic = activeInputConnection() ?: return
        if (resetHistoryChain) {
            predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        }
        if (editorSync.hasPreeditInEditor) {
            ic.finishComposingText()
            editorSync.clearComposingFlag()
            mozc.revertAndReset()
        } else {
            mozc.resetContext()
        }
        ImeEditorController.commitTextBatch(ic, text, editorSync)
        setKeyboardsComposing(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun performEditorBackspace() {
        val ic = activeInputConnection() ?: return
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        mozc.resetContext()
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        ImeEditorController.performBackspace(ic, editorSync)
        if (isEnglishTextLayer()) {
            updateEnglishPredictions()
        }
    }

    private fun performEditorEnter() {
        val ic = activeInputConnection() ?: return
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        mozc.resetContext()
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        ImeEditorController.performEnter(ic, activeEditorInfo(), ::dispatchActiveKeyEvent)
    }

    private fun moveEditorCursor(delta: Int) {
        val ic = activeInputConnection() ?: return
        ImeEditorController.moveCursorHorizontal(ic, delta, ::dispatchActiveKeyEvent)
    }

    private fun moveEditorCursorVertical(deltaY: Int) {
        val ic = activeInputConnection() ?: return
        ImeEditorController.moveCursorVertical(ic, activeEditorInfo(), deltaY, ::dispatchActiveKeyEvent)
    }

    private fun finishAndResetComposition() {
        if (editorSync.hasPreeditInEditor) {
            activeInputConnection()?.finishComposingText()
            editorSync.clearComposingFlag()
            mozc.revertAndReset()
        } else {
            mozc.resetContext()
        }
        setKeyboardsComposing(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun activeInputConnection(): InputConnection? =
        clipboardEditController.activeInputConnection(currentInputConnection)

    private fun activeEditorInfo(): EditorInfo? =
        clipboardEditController.activeEditorInfo(currentInputEditorInfo)

    private fun dispatchActiveKeyEvent(keyCode: Int) {
        val popup = if (::clipboardEditPopup.isInitialized) clipboardEditPopup else null
        clipboardEditController.dispatchKeyEvent(keyCode, popup, ::sendDownUpKeyEvents)
    }

    private fun applyEnterActionToKeyboards(enterAction: EnterAction) {
        if (::godanView.isInitialized) godanView.enterAction = enterAction
        if (::flickView.isInitialized) flickView.enterAction = enterAction
        if (::qwertyView.isInitialized) qwertyView.enterAction = enterAction
        if (::symbolView.isInitialized) symbolView.enterAction = enterAction
        if (::clipboardView.isInitialized) clipboardView.enterAction = enterAction
        if (::textEditingView.isInitialized) {
            textEditingView.enterAction = enterAction
            textEditingView.selectionActive = false
        }
        if (::numberView.isInitialized) numberView.enterAction = enterAction
    }

    private fun openClipboardEditor(entry: ClipboardEntry) {
        if (!::clipboardEditPopup.isInitialized) return
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        finishAndResetComposition()
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false

        val info = clipboardEditController.open(entry, clipboardEditPopup)
        editorSync.onStartInput(info)
        applyEnterActionToKeyboards(EnterAction.NEWLINE)
        activeLayer = underlyingTextLayer(layerBeforeClipboard)
        updateActiveLayerViews()
    }

    private fun closeClipboardEditor(save: Boolean, returnToClipboard: Boolean) {
        if (!clipboardEditController.isEditing) return
        finishAndResetComposition()
        val popup = if (::clipboardEditPopup.isInitialized) clipboardEditPopup else null
        clipboardEditController.close(popup, save) { id, updated ->
            clipboardStore.updateText(id, updated)
        }

        editorSync.onStartInput(currentInputEditorInfo)
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        applyEnterActionToKeyboards(EnterAction.fromEditorInfo(currentInputEditorInfo))

        if (returnToClipboard && ::clipboardView.isInitialized) {
            activeLayer = ActiveLayer.CLIPBOARD
            updateActiveLayerViews()
        }
    }

    private fun setKeyboardsComposing(composing: Boolean) {
        if (::godanView.isInitialized) godanView.hasComposingText = composing
        if (::flickView.isInitialized) flickView.hasComposingText = composing
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = composing
    }

    private fun currentSpaceText(): String =
        if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " "

    private fun isEffectiveIncognito(info: EditorInfo? = activeEditorInfo()): Boolean =
        ImeEditorController.isIncognitoEditor(info, isTemporaryIncognito)

    private fun isEnglishTextLayer(): Boolean =
        activeLayer == ActiveLayer.QWERTY_EN || activeLayer == ActiveLayer.FLICK_EN

    private fun toggleLanguageMode() {
        predictionCoordinator.resetChain()
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
        finishAndResetComposition()
        isJapaneseMode = !isJapaneseMode
        syncLayerWithLanguageMode()
    }

    private fun syncLayerWithLanguageMode() {
        if (isJapaneseMode) {
            val jpMode = prefs.japaneseKeyboard
            activeLayer = when (jpMode) {
                JapaneseKeyboardMode.GODAN -> ActiveLayer.GODAN
                JapaneseKeyboardMode.JAPANESE_FLICK -> ActiveLayer.FLICK_JP
                JapaneseKeyboardMode.ROMAJI_QWERTY -> ActiveLayer.QWERTY_ROMAJI
            }
            val table = when (jpMode) {
                JapaneseKeyboardMode.GODAN -> SpecialRomanjiTable.GODAN_TO_HIRAGANA
                JapaneseKeyboardMode.JAPANESE_FLICK -> SpecialRomanjiTable.TWELVE_KEYS_TO_HIRAGANA
                JapaneseKeyboardMode.ROMAJI_QWERTY -> SpecialRomanjiTable.QWERTY_MOBILE_TO_HIRAGANA
            }
            mozc.setInputMode(table, CompositionMode.HIRAGANA)
        } else {
            activeLayer = if (prefs.englishKeyboard == EnglishKeyboardMode.FLICK_12KEY) {
                ActiveLayer.FLICK_EN
            } else {
                ActiveLayer.QWERTY_EN
            }
            mozc.setInputMode(SpecialRomanjiTable.DEFAULT_TABLE, CompositionMode.HALF_ASCII)
        }
        if (::godanView.isInitialized) {
            updateActiveLayerViews()
        }
    }

    private fun updateActiveLayerViews() {
        godanView.isVisible = activeLayer == ActiveLayer.GODAN
        flickView.isVisible = activeLayer == ActiveLayer.FLICK_JP || activeLayer == ActiveLayer.FLICK_EN
        qwertyView.isVisible = activeLayer == ActiveLayer.QWERTY_EN || activeLayer == ActiveLayer.QWERTY_ROMAJI
        symbolView.isVisible = activeLayer == ActiveLayer.SYMBOLS
        clipboardView.isVisible = activeLayer == ActiveLayer.CLIPBOARD
        textEditingView.isVisible = activeLayer == ActiveLayer.TEXT_EDITING
        numberView.isVisible = activeLayer == ActiveLayer.NUMBER

        when (activeLayer) {
            ActiveLayer.FLICK_JP -> flickView.mode = FlickKeyboardMode.JAPANESE
            ActiveLayer.FLICK_EN -> flickView.mode = FlickKeyboardMode.ENGLISH
            ActiveLayer.QWERTY_EN -> qwertyView.mode = QwertyMode.ENGLISH
            ActiveLayer.QWERTY_ROMAJI -> qwertyView.mode = QwertyMode.ROMAJI_JAPANESE
            ActiveLayer.SYMBOLS -> symbolView.refreshHistory()
            ActiveLayer.CLIPBOARD -> clipboardView.refresh()
            else -> Unit
        }
        if (::candidateBar.isInitialized && ::keyboardContainer.isInitialized) {
            updateHeightsForExpansion(candidateBar.isExpanded)
        }
    }

    private fun applyAllPreferences() {
        if (!::rootContainer.isInitialized) return
        val palette = resolveCurrentPalette()
        val font = KeyboardFontResolver.resolve(this, prefs.keyboardFont)
        rootContainer.background = null
        keyboardAreaFrame.setBackgroundColor(palette.background)
        imeShell.setBackgroundColor(palette.background)
        clipboardEditPopup.setPalette(palette)
        clipboardEditPopup.setKeyboardFont(font)
        candidateBar.setPalette(palette)
        candidateBar.setKeyboardFont(font)
        candidateBar.setOneHandedActive(prefs.oneHandedMode != OneHandedMode.OFF)
        candidateBar.setIncognitoActive(isTemporaryIncognito)
        candidateBar.setTwoRowMode(prefs.twoRowCandidates)

        godanView.setPalette(palette)
        godanView.setKeyboardFont(font)
        godanView.layoutStyle = prefs.godanLayoutStyle
        godanView.showPopup = prefs.showPopup
        godanView.showDirectionalHints = prefs.showFlickGuide
        godanView.showKeyBorders = prefs.showKeyBorders
        godanView.useHalfWidthSpace = prefs.useHalfWidthSpace
        godanView.flickSensitivityValue = prefs.flickSensitivity

        flickView.setPalette(palette)
        flickView.setKeyboardFont(font)
        flickView.showPopup = prefs.showPopup
        flickView.showFlickGuide = prefs.showFlickGuide
        flickView.showKeyBorders = prefs.showKeyBorders
        flickView.useHalfWidthSpace = prefs.useHalfWidthSpace
        flickView.flickSensitivityValue = prefs.flickSensitivity

        qwertyView.setPalette(palette)
        qwertyView.setKeyboardFont(font)
        qwertyView.showPopup = prefs.showPopup
        qwertyView.showNumberRow = prefs.showQwertyNumberRow
        qwertyView.showKeyBorders = prefs.showKeyBorders
        qwertyView.flickSensitivityValue = prefs.flickSensitivity

        symbolView.setPalette(palette)
        symbolView.setKeyboardFont(font)
        symbolView.showKeyBorders = prefs.showKeyBorders

        val clipboardEnabled = prefs.clipboardRetention != ClipboardRetention.OFF
        prefs.clipboardRetention.applyTo(clipboardStore)
        if (clipboardEnabled) {
            clipboardStore.recordingEnabled = !isEffectiveIncognito()
            clipboardStore.pruneExpired()
            clipboardStore.startObserving()
        } else {
            clipboardStore.recordingEnabled = false
            clipboardStore.stopObserving()
            clipboardStore.clearUnpinned()
        }
        clipboardView.historyRecordingEnabled = clipboardEnabled
        clipboardView.setPalette(palette)
        clipboardView.setKeyboardFont(font)
        clipboardView.showKeyBorders = prefs.showKeyBorders

        textEditingView.setPalette(palette)
        textEditingView.setKeyboardFont(font)
        textEditingView.showKeyBorders = prefs.showKeyBorders

        numberView.setPalette(palette)
        numberView.setKeyboardFont(font)
        numberView.showKeyBorders = prefs.showKeyBorders

        val oneHanded = prefs.oneHandedMode
        val widthPx = resources.displayMetrics.widthPixels
        val shellLp = scaledImeContainer.layoutParams as FrameLayout.LayoutParams
        val effectiveScale: Float
        val emptyWidth: Int

        if (oneHanded == OneHandedMode.OFF) {
            effectiveScale = 1f
            emptyWidth = 0
            shellLp.width = ViewGroup.LayoutParams.MATCH_PARENT
            shellLp.gravity = Gravity.BOTTOM
        } else {
            val desiredScale = prefs.oneHandedScale / 100f
            val rawShellWidth = (widthPx * desiredScale).toInt()
            emptyWidth = (widthPx - rawShellWidth).coerceAtLeast(dp(40))
            val shellWidth = (widthPx - emptyWidth).coerceAtLeast(dp(180))
            effectiveScale = (shellWidth.toFloat() / widthPx.coerceAtLeast(1).toFloat()).coerceIn(0.5f, 1f)
            shellLp.width = shellWidth
            shellLp.gravity = Gravity.BOTTOM or if (oneHanded == OneHandedMode.LEFT) Gravity.START else Gravity.END
        }
        scaledImeContainer.unscaledWidthPx = widthPx
        scaledImeContainer.contentScale = effectiveScale
        scaledImeContainer.layoutParams = shellLp
        oneHandedSidePanel.bind(
            mode = oneHanded,
            emptyWidthPx = emptyWidth,
            scalePercent = prefs.oneHandedScale,
            toolbarIconColor = palette.toolbarIcon,
        )
        updateHeightsForExpansion(candidateBar.isExpanded)
    }

    private fun updateHeightsForExpansion(expanded: Boolean) {
        val kbdHeight = keyboardHeightPx()
        val barLp = candidateBar.layoutParams as LinearLayout.LayoutParams
        val kbdLp = keyboardContainer.layoutParams as LinearLayout.LayoutParams
        val useTwoRows = ::candidateBar.isInitialized && prefs.twoRowCandidates && candidateBar.hasCandidates
        val barBaseHeight = if (useTwoRows) dp(80) else dp(46)
        if (activeLayer == ActiveLayer.SYMBOLS || activeLayer == ActiveLayer.CLIPBOARD || activeLayer == ActiveLayer.TEXT_EDITING) {
            candidateBar.isVisible = false
            keyboardContainer.isVisible = true
            kbdLp.height = dp(46) + kbdHeight
        } else if (expanded) {
            candidateBar.isVisible = true
            barLp.height = barBaseHeight + kbdHeight
            keyboardContainer.isVisible = false
        } else {
            candidateBar.isVisible = true
            barLp.height = barBaseHeight
            kbdLp.height = kbdHeight
            keyboardContainer.isVisible = true
        }
        candidateBar.layoutParams = barLp
        keyboardContainer.layoutParams = kbdLp
        if (::scaledImeContainer.isInitialized) {
            scaledImeContainer.requestLayout()
        }
        if (::oneHandedSidePanel.isInitialized) {
            val unscaledTotalHeight = (if (candidateBar.isVisible) barLp.height else 0) +
                (if (keyboardContainer.isVisible) kbdLp.height else 0)
            val visualTotalHeight = if (::scaledImeContainer.isInitialized) {
                (unscaledTotalHeight * scaledImeContainer.contentScale).roundToInt()
            } else {
                unscaledTotalHeight
            }
            oneHandedSidePanel.updateHeightIfVisible(visualTotalHeight)
        }
    }

    private fun keyboardHeightPx(): Int {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val baseDp = if (isLandscape) 176 else 250
        return dp((baseDp * prefs.keyboardHeightScale / 100f).toInt())
    }

    private fun resolveCurrentPalette(): GboardDefaultPalette.Palette =
        ThemePaletteResolver.resolve(this, prefs.themeMode)

    private fun setDeleteRepeat(active: Boolean) {
        val host = if (::rootContainer.isInitialized) rootContainer else null
        feedbackController.setDeleteRepeat(active, host) {
            if ((activeLayer == ActiveLayer.GODAN || activeLayer == ActiveLayer.FLICK_JP) && editorSync.hasPreeditInEditor) {
                mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
            } else {
                performEditorBackspace()
            }
        }
    }

    private fun performKeyFeedback() {
        val host = if (::rootContainer.isInitialized) rootContainer else null
        feedbackController.performKeyFeedback(host)
    }

    private fun performStepFeedback() {
        val host = if (::rootContainer.isInitialized) rootContainer else null
        feedbackController.performStepFeedback(host)
    }

    private fun showInputMethodPicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun syncIncognitoState(info: EditorInfo? = activeEditorInfo()) {
        val editorOrTempIncognito = isEffectiveIncognito(info)
        val effectiveLearningOff = !prefs.learningEnabled || editorOrTempIncognito
        mozc.updateConfig(incognitoMode = effectiveLearningOff)
        if (::symbolView.isInitialized) {
            symbolView.recordHistory = !effectiveLearningOff
        }
        if (::clipboardStore.isInitialized) {
            clipboardStore.recordingEnabled = prefs.clipboardRetention != ClipboardRetention.OFF && !editorOrTempIncognito
        }
    }

    private fun cancelAllKeyboardInputs() {
        if (::godanView.isInitialized) godanView.cancelInput()
        if (::flickView.isInitialized) flickView.cancelInput()
        if (::qwertyView.isInitialized) qwertyView.cancelInput()
        if (::symbolView.isInitialized) symbolView.cancelBackspaceRepeat()
        if (::clipboardView.isInitialized) clipboardView.cancelBackspaceRepeat()
        if (::textEditingView.isInitialized) textEditingView.cancelRepeats()
        if (::numberView.isInitialized) numberView.cancelBackspaceRepeat()
    }

    private fun confirmDeleteLearnedCandidate(item: MozcCandidateItem) {
        if (!::rootContainer.isInitialized) return
        deleteDialog.show(this, rootContainer, item) {
            val preceding = currentPrecedingText()
            if (item.isEnglishPrediction && item.learnedHistoryKey != null && ::englishPredictor.isInitialized) {
                englishPredictor.removeUsage(item.learnedHistoryKey)
                updateEnglishPredictions()
            } else if (!item.isSyntheticNwp) {
                mozc.deleteCandidateFromHistory(item.id)
                if (::nextWordHistory.isInitialized && preceding.isNotEmpty()) {
                    nextWordHistory.deleteValueForPreceding(preceding, item.value)
                }
            } else if (item.learnedHistoryKey != null && ::nextWordHistory.isInitialized) {
                nextWordHistory.deleteTransition(item.learnedHistoryKey, item.value)
                if (preceding.isNotEmpty()) {
                    mozc.requestNextWordPrediction(preceding)
                }
            }
        }
    }

    private fun currentEnglishTrailingWord(): String {
        val before = activeInputConnection()?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        return EnglishWordPredictor.extractTrailingWord(before)
    }

    private fun updateEnglishPredictions() {
        if (!::candidateBar.isInitialized || !::englishPredictor.isInitialized) return
        if (!isEnglishTextLayer()) {
            candidateBar.submitCandidates(emptyList())
            return
        }
        val ic = activeInputConnection() ?: return
        val items = predictionCoordinator.computeEnglishCandidates(
            englishPredictor = englishPredictor,
            ic = ic,
            useHistory = prefs.learningEnabled && !isEffectiveIncognito(),
            otpAutoFillEnabled = prefs.otpAutoFillEnabled,
            hasPreedit = editorSync.hasPreeditInEditor,
        )
        candidateBar.submitCandidates(items, focusedIndex = -1)
    }

    private fun prependOtpCandidateIfAvailable(items: List<MozcCandidateItem>): List<MozcCandidateItem> =
        predictionCoordinator.prependOtpIfAvailable(items, prefs.otpAutoFillEnabled, editorSync.hasPreeditInEditor)

    private fun commitOtpCandidate(code: String) {
        commitLiteralText(code)
        OtpNotificationStore.consume()
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }
    }

    private fun commitEnglishPrediction(word: String) {
        val ic = activeInputConnection() ?: return
        val prefix = currentEnglishTrailingWord()
        val appendSpace = ImeEditorController.shouldAppendSpaceAfterEnglishPrediction(activeEditorInfo())
        val output = if (appendSpace) "$word " else word

        ImeEditorController.replacePrefixAndCommit(ic, prefix.length, output, editorSync)
        if (prefs.learningEnabled && !isEffectiveIncognito()) {
            englishPredictor.recordUsage(word)
        }
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }
    }

    private fun recordCommittedToken(token: String) {
        predictionCoordinator.recordCommittedToken(
            token = token,
            nextWordHistory = if (::nextWordHistory.isInitialized) nextWordHistory else null,
            canLearnJapanese = prefs.learningEnabled && !isEffectiveIncognito() && isJapaneseMode,
        )
    }

    private fun precedingTextIfStartingComposition(): String =
        if (editorSync.hasPreeditInEditor) "" else currentPrecedingText()

    private fun currentPrecedingText(): String =
        activeInputConnection()?.getTextBeforeCursor(32, 0)?.toString().orEmpty()

    private fun matchParentParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun offerClipboardInlineSuggestions(texts: List<String>) {
        if (texts.isEmpty() || isEffectiveIncognito()) return
        pendingClipboardSuggestions = texts
        pendingClipboardAtMs = System.currentTimeMillis()
        refreshClipboardInlineSuggestions()
    }

    private fun refreshClipboardInlineSuggestions() {
        if (!::candidateBar.isInitialized) return
        val expired = System.currentTimeMillis() - pendingClipboardAtMs > CLIPBOARD_INLINE_TTL_MS
        if (pendingClipboardSuggestions.isEmpty() || isEffectiveIncognito() || expired) {
            pendingClipboardSuggestions = emptyList()
            candidateBar.clearClipboardSuggestions()
            return
        }
        candidateBar.setClipboardSuggestions(
            texts = pendingClipboardSuggestions,
            onSelect = { text ->
                performKeyFeedback()
                commitLiteralText(text)
                clearClipboardInlineSuggestions()
            },
            onDismiss = {
                performKeyFeedback()
                clearClipboardInlineSuggestions()
            },
        )
    }

    private fun clearClipboardInlineSuggestions() {
        pendingClipboardSuggestions = emptyList()
        if (::candidateBar.isInitialized) {
            candidateBar.clearClipboardSuggestions()
        }
    }

    companion object {
        private const val CLIPBOARD_INLINE_TTL_MS = 2 * 60 * 1000L
    }
}
