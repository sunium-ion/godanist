package io.github.suniumion.godanist.ime

import android.content.Context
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
import android.view.inputmethod.ExtractedTextRequest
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
import io.github.suniumion.godanist.keyboard.godan.GodanCommand
import io.github.suniumion.godanist.keyboard.godan.GodanKeyboardView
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
import io.github.suniumion.godanist.settings.PunctuationStyle
import io.github.suniumion.godanist.settings.SettingsActivity
import io.github.suniumion.godanist.settings.SymbolSlashStyle
import io.github.suniumion.godanist.settings.ThemeMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoConfig.Config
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

    private lateinit var prefs: PreferencesRepository
    private lateinit var mozc: MozcSessionManager
    private lateinit var nextWordHistory: NextWordHistoryStore
    private lateinit var clipboardStore: ClipboardHistoryStore
    private var englishPredictor: EnglishWordPredictor? = null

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

    private val layerController = ImeLayerController()
    private val appearanceController = ImeAppearanceController()
    private val editorSync = ImeEditorSync()
    private val predictionCoordinator = ImePredictionCoordinator()
    private val inlineAutofill = ImeInlineAutofillController()
    private val clipboardInlineController = ImeClipboardInlineController()
    private val selectionController = ImeTextSelectionController()
    private val clipboardEditController = ImeClipboardEditController(editorSync)
    private val deleteDialog = ImeCandidateDeleteDialog()
    private lateinit var feedbackController: ImeFeedbackController

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isTemporaryIncognito: Boolean = false
    private var isInputViewActive: Boolean = false
    private var isServiceDestroyed: Boolean = false

    private val commandRouter = ImeCommandRouter(
        object : ImeCommandHost {
            override val context: Context get() = this@GodanistImeService
            override val mozc: MozcSessionManager get() = this@GodanistImeService.mozc
            override val editorSync: ImeEditorSync get() = this@GodanistImeService.editorSync
            override val selectionController: ImeTextSelectionController get() = this@GodanistImeService.selectionController
            override val layerController: ImeLayerController get() = this@GodanistImeService.layerController
            override val clipboardStore: ClipboardHistoryStore get() = this@GodanistImeService.clipboardStore

            override fun activeInputConnection(): InputConnection? = this@GodanistImeService.activeInputConnection()
            override fun activeEditorInfo(): EditorInfo? = this@GodanistImeService.activeEditorInfo()
            override fun dispatchActiveKeyEvent(keyCode: Int) = this@GodanistImeService.dispatchActiveKeyEvent(keyCode)
            override fun currentSpaceText(): String = this@GodanistImeService.currentSpaceText()
            override fun precedingTextIfStartingComposition(): String = this@GodanistImeService.precedingTextIfStartingComposition()
            override fun precedingTextBeforePreedit(): String = this@GodanistImeService.precedingTextBeforePreedit()
            override fun commitLiteralText(text: String, resetHistoryChain: Boolean) =
                this@GodanistImeService.commitLiteralText(text, resetHistoryChain)
            override fun replacePrecedingCharsAndCommit(deleteLength: Int, text: String, resetHistoryChain: Boolean) =
                this@GodanistImeService.replacePrecedingCharsAndCommit(deleteLength, text, resetHistoryChain)
            override fun performEditorBackspace() = this@GodanistImeService.performEditorBackspace()
            override fun performEditorEnter() = this@GodanistImeService.performEditorEnter()
            override fun moveEditorCursor(delta: Int) = this@GodanistImeService.moveEditorCursor(delta)
            override fun moveEditorCursorVertical(deltaY: Int) = this@GodanistImeService.moveEditorCursorVertical(deltaY)
            override fun moveRoutedClipboardVertical(deltaY: Int, extendSelection: Boolean): Boolean =
                this@GodanistImeService.moveRoutedClipboardVertical(deltaY, extendSelection)
            override fun finishAndResetComposition() = this@GodanistImeService.finishAndResetComposition()
            override fun resetSelectionState() = this@GodanistImeService.resetSelectionState()
            override fun syncLayerWithLanguageMode() = this@GodanistImeService.syncLayerWithLanguageMode()
            override fun updateActiveLayerViews() = this@GodanistImeService.updateActiveLayerViews()
            override fun toggleLanguageMode() = this@GodanistImeService.toggleLanguageMode()
            override fun showInputMethodPicker() = this@GodanistImeService.showInputMethodPicker()
            override fun recordCompletedEnglishWordIfAllowed() = this@GodanistImeService.recordCompletedEnglishWordIfAllowed()
            override fun updateEnglishPredictions() = this@GodanistImeService.updateEnglishPredictions()
            override fun clearCandidates() {
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            override fun cycleFlickShift() {
                if (::flickView.isInitialized) flickView.cycleShiftFromCaseToggle()
            }
            override fun syncTextEditingSelectionActive() {
                if (::textEditingView.isInitialized) {
                    textEditingView.selectionActive = selectionController.isSelecting
                }
            }
            override fun canReconvertCurrentSelection(): Boolean =
                this@GodanistImeService.canReconvertCurrentSelection()
            override fun performReconvert() = this@GodanistImeService.performReconvert()
        },
    )

    private val otpStoreListener: () -> Unit = {
        if (isInputViewActive && ::candidateBar.isInitialized && !editorSync.hasPreeditInEditor) {
            if (isEnglishTextLayer()) {
                updateEnglishPredictions()
            } else {
                val current = candidateBar.currentCandidates
                val updated = predictionCoordinator.refreshOtpInCandidates(
                    currentItems = current,
                    otpAutoFillEnabled = isOtpAllowed(),
                    hasPreedit = editorSync.hasPreeditInEditor,
                    otpLabel = getString(R.string.candidate_otp_label),
                )
                if (updated != current) {
                    candidateBar.submitCandidates(updated, focusedIndex = -1)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
        val initialLocale = (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.currentInputMethodSubtype?.locale.orEmpty()
        if (initialLocale.isNotEmpty()) {
            layerController.isJapaneseMode = !initialLocale.startsWith("en", ignoreCase = true)
        }
        feedbackController = ImeFeedbackController(this, prefs)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)
        OtpNotificationStore.addListener(otpStoreListener)
        nextWordHistory = NextWordHistoryStore.getInstance(this)
        EnglishWordPredictor.loadAsync(this) { predictor ->
            if (isServiceDestroyed) return@loadAsync
            englishPredictor = predictor
            if (isInputViewActive && isEnglishTextLayer()) {
                updateEnglishPredictions()
            }
        }
        clipboardStore = ClipboardHistoryStore(
            getSharedPreferences(ClipboardHistoryStore.PREFS_NAME, MODE_PRIVATE),
        ).apply {
            prefs.clipboardRetention.applyTo(this)
            val clipboardEnabled = prefs.clipboardRetention != ClipboardRetention.OFF
            // Fail-closed: recording stays disabled until onStartInputView/syncIncognitoState verifies a non-incognito editor.
            recordingEnabled = false
            attachSystemClipboard(this@GodanistImeService)
            onChanged = {
                mainHandler.post {
                    if (::clipboardView.isInitialized && layerController.activeLayer == ActiveLayer.CLIPBOARD) {
                        clipboardView.refresh()
                    }
                }
            }
            onRecorded = { recordedTexts ->
                mainHandler.post {
                    clipboardInlineController.offer(
                        texts = recordedTexts,
                        isIncognito = isEffectiveIncognito(),
                        candidateBar = if (::candidateBar.isInitialized) candidateBar else null,
                        onSelect = { text ->
                            performKeyFeedback()
                            commitLiteralText(text)
                        },
                        onDismissFeedback = ::performKeyFeedback,
                    )
                }
            }
            if (!clipboardEnabled) {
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
                resetTransientInputState()
                editorSync.handleUpdateSelection(offset, offset, -1, -1)
            }
            onSelectionChanged = { selStart, selEnd ->
                if (clipboardEditController.isInputRouted && !editorSync.hasPreeditInEditor) {
                    updateSpaceReconvertState(selStart, selEnd)
                }
            }
        }
        rootContainer.addView(
            clipboardEditPopup,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        keyboardAreaFrame = FrameLayout(this)
        keyboardAreaFrame.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            val newWidth = right - left
            val oldWidth = oldRight - oldLeft
            if (newWidth > 0 && newWidth != oldWidth && prefs.oneHandedMode != OneHandedMode.OFF) {
                view.post { applyAllPreferences() }
            }
        }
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
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, appearanceController.keyboardHeightPx(this, prefs)),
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

        syncIncognitoState()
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
            if (predictionCoordinator.canDeleteCandidateFromHistory(item)) {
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
                resetSelectionState()
                clipboardStore.syncFromSystemClipboard()
                if (layerController.openClipboard()) {
                    updateActiveLayerViews()
                } else {
                    clipboardView.refresh()
                }
            }
        }
        onOpenTextEditing = {
            performKeyFeedback()
            finishAndResetComposition()
            selectionController.syncFromExistingSelection(activeInputConnection())
            if (::textEditingView.isInitialized) {
                textEditingView.selectionActive = selectionController.isSelecting
            }
            if (layerController.openTextEditing()) {
                updateActiveLayerViews()
            }
        }
        onToggleIncognito = {
            performKeyFeedback()
            isTemporaryIncognito = !isTemporaryIncognito
            candidateBar.setIncognitoActive(isTemporaryIncognito)
            resetTransientInputState()
            if (!editorSync.hasPreeditInEditor) {
                mozc.resetContext()
            }
            syncIncognitoState()
            refreshClipboardInlineSuggestions()
            if (!editorSync.hasPreeditInEditor) {
                if (isEnglishTextLayer()) {
                    updateEnglishPredictions()
                } else {
                    candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
                }
            }
        }
        onExpandChanged = { expanded -> updateHeightsForExpansion(expanded) }
        onHasCandidatesChanged = { updateHeightsForExpansion(isExpanded) }
    }

    private fun createKeyboardViews() {
        godanView = GodanKeyboardView(this).apply {
            onCode = { code ->
                when (code) {
                    "*" -> commandRouter.applyKanaModifier(KanaModifierKind.CYCLE)
                    "\"" -> commandRouter.applyKanaModifier(KanaModifierKind.DAKUTEN)
                    "'" -> commandRouter.applyKanaModifier(KanaModifierKind.HANDAKUTEN)
                    "`" -> commandRouter.applyKanaModifier(KanaModifierKind.SMALL)
                    else -> mozc.sendGodanCode(code, precedingTextIfStartingComposition())
                }
            }
            onLiteral = { literal ->
                mozc.sendLiteralInJapaneseMode(literal, precedingTextIfStartingComposition())
            }
            onCommand = commandRouter::handleGodanCommand
            onDeleteRepeat = { active -> setDeleteRepeat(active) }
            onSlotTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        flickView = FlickKeyboardView(this).apply {
            onLiteral = { literal ->
                if (layerController.activeLayer == ActiveLayer.FLICK_JP) {
                    commandRouter.lastActionWasEnglish12KeyChar = false
                    mozc.sendLiteralInJapaneseMode(literal, precedingTextIfStartingComposition())
                } else {
                    val ch = literal.firstOrNull()
                    if (ch != null && !ch.isLetter() && ch != '\'') {
                        recordCompletedEnglishWordIfAllowed()
                    }
                    commitLiteralText(literal)
                    commandRouter.lastActionWasEnglish12KeyChar = literal.length == 1 && literal[0].isLetter()
                    if (layerController.activeLayer == ActiveLayer.FLICK_EN) {
                        updateEnglishPredictions()
                    }
                }
            }
            onCommand = commandRouter::handleFlickCommand
            onDeleteRepeat = { active -> setDeleteRepeat(active) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        qwertyView = QwertyKeyboardView(this).apply {
            onChar = { ch ->
                if (layerController.activeLayer == ActiveLayer.QWERTY_ROMAJI) {
                    if (ch.code > 0x7F) {
                        mozc.sendLiteralInJapaneseMode(ch.toString(), precedingTextIfStartingComposition())
                    } else {
                        mozc.sendChar(ch, precedingTextIfStartingComposition())
                    }
                } else {
                    if (layerController.activeLayer == ActiveLayer.QWERTY_EN && !ch.isLetter() && ch != '\'') {
                        recordCompletedEnglishWordIfAllowed()
                    }
                    commitLiteralText(ch.toString())
                    if (layerController.activeLayer == ActiveLayer.QWERTY_EN) {
                        updateEnglishPredictions()
                    }
                }
            }
            onCommand = commandRouter::handleQwertyCommand
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        symbolView = SymbolKeyboardView(this).apply {
            onLiteral = { text ->
                if (layerController.isJapaneseMode) {
                    mozc.sendLiteralInJapaneseMode(text, precedingTextIfStartingComposition())
                } else {
                    commitLiteralText(text)
                }
            }
            onDirectLiteral = { text -> commitLiteralText(text) }
            onCommand = commandRouter::handleSymbolCommand
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
        }

        clipboardView = ClipboardKeyboardView(this).apply {
            setStore(clipboardStore)
            onPasteText = { text -> commitLiteralText(text) }
            onEditEntry = { entry -> openClipboardEditor(entry) }
            onBack = {
                layerController.closeClipboard()
                updateActiveLayerViews()
            }
            onBackspace = { commandRouter.handleSymbolCommand(SymbolCommand.BACKSPACE) }
            onEnter = { commandRouter.handleSymbolCommand(SymbolCommand.ENTER) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        textEditingView = TextEditingKeyboardView(this).apply {
            onCommand = commandRouter::handleTextEditingCommand
            onBack = {
                resetSelectionState()
                layerController.closeTextEditing()
                updateActiveLayerViews()
            }
            onBackspace = {
                resetSelectionState()
                performEditorBackspace()
            }
            onEnter = {
                resetSelectionState()
                performEditorEnter()
            }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        numberView = NumberKeyboardView(this).apply {
            onLiteral = { text -> commitLiteralText(text) }
            onCommand = commandRouter::handleNumberCommand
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
        isInputViewActive = true
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        mozc.onSnapshot = ::applyMozcSnapshot
        editorSync.onStartInput(info)
        if (restarting) {
            predictionCoordinator.resetChain()
        } else {
            resetTransientInputState()
        }

        syncIncognitoState(info)
        mozc.resetContext()

        applyEnterActionToKeyboards(EnterAction.fromEditorInfo(info))
        refreshClipboardInlineSuggestions()

        val numberMode = NumberPadMode.fromInputType(info?.inputType ?: 0)
        if (numberMode != null) {
            if (::numberView.isInitialized) numberView.mode = numberMode
            layerController.enterNumberMode()
            mozc.setInputMode(SpecialRomanjiTable.DEFAULT_TABLE, CompositionMode.HALF_ASCII)
            if (::godanView.isInitialized) {
                updateActiveLayerViews()
            }
        } else if (restarting && layerController.isOverlayLayer()) {
            val (table, mode) = layerController.mozcModeForLanguage(prefs)
            mozc.setInputMode(table, mode)
            if (::godanView.isInitialized) {
                updateActiveLayerViews()
            }
        } else {
            syncLayerWithLanguageMode()
        }
        if (::candidateBar.isInitialized) {
            candidateBar.setExpanded(false)
        }
        applyAllPreferences()
        if (::candidateBar.isInitialized) {
            if (isEnglishTextLayer()) {
                updateEnglishPredictions()
            } else {
                candidateBar.submitCandidates(
                    prependOtpCandidateIfAvailable(emptyList()),
                    focusedIndex = -1,
                    collapseIfExpanded = true,
                )
            }
            if (inlineAutofill.pendingViews.isNotEmpty()) {
                candidateBar.setInlineSuggestions(inlineAutofill.pendingViews)
            }
        }
        updateSpaceReconvertState(info?.initialSelStart, info?.initialSelEnd)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        isInputViewActive = true
        syncIncognitoState()
        refreshClipboardInlineSuggestions()
        if (::candidateBar.isInitialized && ::keyboardContainer.isInitialized) {
            if (!layerController.isOverlayLayer() && !candidateBar.isVisible) {
                updateHeightsForExpansion(candidateBar.isExpanded)
            }
            if (::rootContainer.isInitialized) {
                rootContainer.requestLayout()
            }
        }
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val locale = newSubtype?.locale.orEmpty()
        layerController.isJapaneseMode = !locale.startsWith("en", ignoreCase = true)
        finishAndResetComposition()
        syncLayerWithLanguageMode()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        isInputViewActive = false
        if (::clipboardStore.isInitialized) {
            clipboardStore.recordingEnabled = false
            clipboardStore.stopObserving()
        }
        clipboardEditController.resetBackFlag()
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        inlineAutofill.reset()
        if (::candidateBar.isInitialized) {
            candidateBar.setExpanded(false)
            candidateBar.clearInlineSuggestions()
        }
        if (layerController.closeOverlayIfActive() && ::godanView.isInitialized) {
            updateActiveLayerViews()
        }
        deleteDialog.dismiss()
        cancelAllKeyboardInputs()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isInputViewActive = false
        clipboardEditController.resetBackFlag()
        if (clipboardEditController.isEditing) {
            closeClipboardEditor(save = false, returnToClipboard = false)
        }
        deleteDialog.dismiss()
        cancelAllKeyboardInputs()
        setDeleteRepeat(false)
        resetTransientInputState()
        nextWordHistory.flushSync()
        mozc.syncData()
        editorSync.clearComposingFlag()
        setKeyboardsComposing(false)
        setKeyboardsReconvertSelection(false)
        inlineAutofill.reset()
        if (::candidateBar.isInitialized) {
            candidateBar.setExpanded(false)
            candidateBar.clearInlineSuggestions()
            candidateBar.submitCandidates(emptyList())
        }
        if (::clipboardStore.isInitialized) {
            clipboardStore.recordingEnabled = false
            clipboardStore.stopObserving()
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
        val action = editorSync.handleUpdateSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        updateSpaceReconvertState(newSelStart, newSelEnd)
        when (action) {
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT -> return
            ImeEditorSync.SelectionAction.RESET_ACTIVE_COMPOSITION -> {
                predictionCoordinator.resetChain()
                activeInputConnection()?.finishComposingText()
                mozc.revertAndReset()
                setKeyboardsComposing(false)
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.CLEAR_SELECTION_NON_EMPTY -> {
                predictionCoordinator.resetChain()
                mozc.resetContext()
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET -> {
                predictionCoordinator.resetChain()
                if (::candidateBar.isInitialized && candidateBar.isExpanded) {
                    candidateBar.setExpanded(false)
                }
                if (layerController.activeLayer != ActiveLayer.NUMBER && layerController.isJapaneseMode && !isEffectiveIncognito()) {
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
            if (key == PreferencesRepository.KEY_LEARNING_ENABLED && !prefs.learningEnabled) {
                predictionCoordinator.resetChain()
            }
            syncIncognitoState()
        } else if (key == PreferencesRepository.KEY_LEARNING_CLEARED_AT) {
            englishPredictor?.reloadHistory()
            if (::symbolView.isInitialized) {
                symbolView.clearHistory()
            }
        }
        if ((key == PreferencesRepository.KEY_JAPANESE_KEYBOARD && layerController.isJapaneseMode ||
                key == PreferencesRepository.KEY_ENGLISH_KEYBOARD && !layerController.isJapaneseMode) &&
            layerController.isTextLayoutLayer()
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
        isServiceDestroyed = true
        isInputViewActive = false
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

    private fun recordCompletedEnglishWordIfAllowed() {
        if (!prefs.learningEnabled || isEffectiveIncognito()) return
        val completed = currentEnglishTrailingWord()
        if (completed.length >= 2) {
            englishPredictor?.recordUsage(completed)
        }
    }

    private fun toggleOneHandedMode(target: OneHandedMode) {
        prefs.oneHandedMode = if (prefs.oneHandedMode == target) OneHandedMode.OFF else target
    }

    private fun applyMozcSnapshot(snapshot: MozcUiSnapshot) {
        if (snapshot.deletePrecedingLength > 0) {
            resetTransientInputState()
        } else if (!snapshot.committedText.isNullOrEmpty()) {
            recordCommittedToken(snapshot.committedText)
        }
        editorSync.applyMozcSnapshot(activeInputConnection(), snapshot)
        setKeyboardsComposing(snapshot.hasPreedit)
        if (snapshot.hasPreedit || !snapshot.committedText.isNullOrEmpty()) {
            setKeyboardsReconvertSelection(false)
        }

        if (::candidateBar.isInitialized) {
            val canPredictNwp = layerController.isJapaneseMode &&
                layerController.activeLayer != ActiveLayer.NUMBER &&
                !isEffectiveIncognito()
            val enriched = predictionCoordinator.enrichWithNextWordPredictions(
                snapshot = snapshot,
                precedingText = currentPrecedingText(),
                nextWordHistory = if (::nextWordHistory.isInitialized) nextWordHistory else null,
                canPredict = canPredictNwp,
                learningEnabled = prefs.learningEnabled,
            )
            val candidates = prependOtpCandidateIfAvailable(enriched)
            candidateBar.submitCandidates(
                candidates = candidates,
                focusedIndex = snapshot.focusedCandidateIndex,
                collapseIfExpanded = predictionCoordinator.shouldCollapseExpandedCandidates(snapshot),
            )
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
        val beforeCommit = currentPrecedingText()
        recordCommittedToken(text)
        commitLiteralText(text, resetHistoryChain = false)
        if (layerController.isJapaneseMode && !isEffectiveIncognito()) {
            val preceding = ImeEditorController.buildPrecedingTextAfterCommit(
                beforeCommit = beforeCommit,
                committedText = text,
                afterCommitFromEditor = currentPrecedingText(),
            )
            if (preceding.isNotEmpty()) {
                mozc.requestNextWordPrediction(preceding)
            }
        }
    }

    private fun commitLiteralText(text: String, resetHistoryChain: Boolean = true) {
        val ic = activeInputConnection() ?: return
        if (resetHistoryChain) {
            resetTransientInputState()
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
        setKeyboardsReconvertSelection(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun replacePrecedingCharsAndCommit(
        deleteLength: Int,
        text: String,
        resetHistoryChain: Boolean = true,
    ) {
        val ic = activeInputConnection() ?: return
        if (resetHistoryChain) {
            resetTransientInputState()
        }
        if (editorSync.hasPreeditInEditor) {
            ic.finishComposingText()
            editorSync.clearComposingFlag()
            mozc.revertAndReset()
        } else {
            mozc.resetContext()
        }
        ImeEditorController.replacePrefixAndCommit(ic, deleteLength, text, editorSync)
        setKeyboardsComposing(false)
        setKeyboardsReconvertSelection(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun performEditorBackspace() {
        val ic = activeInputConnection() ?: return
        resetTransientInputState()
        mozc.resetContext()
        setKeyboardsReconvertSelection(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        ImeEditorController.performBackspace(ic, editorSync)
        if (isEnglishTextLayer()) {
            updateEnglishPredictions()
        }
    }

    private fun performEditorEnter() {
        val ic = activeInputConnection() ?: return
        resetTransientInputState()
        mozc.resetContext()
        setKeyboardsReconvertSelection(false)
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        ImeEditorController.performEnter(ic, activeEditorInfo(), ::dispatchActiveKeyEvent)
    }

    private fun moveEditorCursor(delta: Int) {
        val ic = activeInputConnection() ?: return
        ImeEditorController.moveCursorHorizontal(ic, delta, ::dispatchActiveKeyEvent)
    }

    private fun moveEditorCursorVertical(deltaY: Int) {
        if (moveRoutedClipboardVertical(deltaY, extendSelection = false)) return
        val ic = activeInputConnection() ?: return
        ImeEditorController.moveCursorVertical(ic, activeEditorInfo(), deltaY, ::dispatchActiveKeyEvent)
    }

    private fun moveRoutedClipboardVertical(deltaY: Int, extendSelection: Boolean): Boolean {
        val popup = if (::clipboardEditPopup.isInitialized) clipboardEditPopup else null
        return clipboardEditController.moveVerticalIfRouted(popup, deltaY, extendSelection)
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
        resetTransientInputState()

        val info = clipboardEditController.open(entry, clipboardEditPopup)
        editorSync.onStartInput(info)
        applyEnterActionToKeyboards(EnterAction.NEWLINE)
        layerController.restoreClipboardUnderlyingForEdit()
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
        resetTransientInputState()
        applyEnterActionToKeyboards(EnterAction.fromEditorInfo(currentInputEditorInfo))

        if (returnToClipboard && ::clipboardView.isInitialized) {
            layerController.openClipboard()
            updateActiveLayerViews()
        }
    }

    private fun setKeyboardsComposing(composing: Boolean) {
        if (::godanView.isInitialized) godanView.hasComposingText = composing
        if (::flickView.isInitialized) flickView.hasComposingText = composing
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = composing
    }

    private fun setKeyboardsReconvertSelection(active: Boolean) {
        if (::godanView.isInitialized) godanView.hasReconvertSelection = active
        if (::flickView.isInitialized) flickView.hasReconvertSelection = active
        if (::qwertyView.isInitialized) qwertyView.hasReconvertSelection = active
    }

    private fun canReconvertCurrentSelection(): Boolean {
        val ic = activeInputConnection() ?: return false
        return ImeEditorController.isShortReconvertibleSelection(
            selectedText = ic.getSelectedText(0),
            hasPreedit = editorSync.hasPreeditInEditor,
            isJapaneseMode = layerController.isJapaneseMode,
        )
    }

    private fun updateSpaceReconvertState(selStart: Int? = null, selEnd: Int? = null) {
        if (editorSync.hasPreeditInEditor) {
            setKeyboardsReconvertSelection(false)
            return
        }
        if (selStart != null && selEnd != null) {
            if (selStart == selEnd || selStart < 0 || selEnd < 0) {
                setKeyboardsReconvertSelection(false)
                return
            }
            if (kotlin.math.abs(selEnd - selStart) > ImeEditorController.MAX_SPACE_RECONVERT_UTF16_UNITS) {
                setKeyboardsReconvertSelection(false)
                return
            }
        }
        setKeyboardsReconvertSelection(canReconvertCurrentSelection())
    }

    private fun performReconvert() {
        val ic = activeInputConnection() ?: return
        finishAndResetComposition()
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null && extracted.selectionStart >= 0 && extracted.selectionEnd >= 0) {
            editorSync.syncSelection(extracted.selectionStart, extracted.selectionEnd)
        }
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val target: String
        val hadSelection: Boolean
        if (selected.isNotEmpty()) {
            target = selected
            hadSelection = true
        } else {
            val before = ic.getTextBeforeCursor(24, 0)?.toString().orEmpty()
            target = extractTrailingReconvertClause(before)
            hadSelection = false
        }
        if (!ImeEditorController.isReconvertibleTarget(target)) return

        resetTransientInputState()
        layerController.isJapaneseMode = true
        val (table, _) = layerController.syncWithLanguageMode(prefs)
        if (::godanView.isInitialized) {
            updateActiveLayerViews()
        }
        mozc.reconvert(
            text = target,
            table = table,
            replaceSelection = hadSelection,
            deletePrecedingLength = if (hadSelection) 0 else target.length,
        )
    }

    private fun extractTrailingReconvertClause(before: String): String {
        if (before.isEmpty()) return ""
        var i = before.length - 1
        while (i >= 0) {
            val ch = before[i]
            if (ch.isWhitespace() || ch in "、。，．！？!?「」『』（）()[]【】・/／:：;；") {
                break
            }
            i--
        }
        return before.substring(i + 1)
    }

    private fun currentSpaceText(): String =
        if (layerController.isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " "

    private fun isEffectiveIncognito(info: EditorInfo? = activeEditorInfo()): Boolean =
        ImeEditorController.isIncognitoEditor(info, isTemporaryIncognito)

    private fun isEnglishTextLayer(): Boolean = layerController.isEnglishTextLayer()

    private fun toggleLanguageMode() {
        resetTransientInputState()
        finishAndResetComposition()
        layerController.isJapaneseMode = !layerController.isJapaneseMode
        syncLayerWithLanguageMode()
        updateSpaceReconvertState()
    }

    private fun resetSelectionState() {
        selectionController.reset()
        if (::textEditingView.isInitialized) textEditingView.selectionActive = false
    }

    private fun resetTransientInputState() {
        predictionCoordinator.resetChain()
        resetSelectionState()
    }

    private fun syncLayerWithLanguageMode() {
        val (table, mode) = layerController.syncWithLanguageMode(prefs)
        mozc.setInputMode(table, mode)
        if (::godanView.isInitialized) {
            updateActiveLayerViews()
        }
    }

    private fun updateActiveLayerViews() {
        val activeLayer = layerController.activeLayer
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
        updateSpaceReconvertState()
    }

    private fun buildAppearanceTargets(): ImeAppearanceTargets? {
        if (!::rootContainer.isInitialized ||
            !::candidateBar.isInitialized ||
            !::keyboardContainer.isInitialized ||
            !::godanView.isInitialized
        ) {
            return null
        }
        return ImeAppearanceTargets(
            rootContainer = rootContainer,
            keyboardAreaFrame = keyboardAreaFrame,
            imeShell = imeShell,
            scaledImeContainer = scaledImeContainer,
            oneHandedSidePanel = oneHandedSidePanel,
            clipboardEditPopup = clipboardEditPopup,
            candidateBar = candidateBar,
            keyboardContainer = keyboardContainer,
            godanView = godanView,
            flickView = flickView,
            qwertyView = qwertyView,
            symbolView = symbolView,
            clipboardView = clipboardView,
            textEditingView = textEditingView,
            numberView = numberView,
        )
    }

    private fun applyAllPreferences() {
        syncMozcPunctuationAndSymbolConfig()
        val targets = buildAppearanceTargets() ?: return
        appearanceController.applyAllPreferences(
            context = this,
            targets = targets,
            prefs = prefs,
            clipboardStore = clipboardStore,
            layerController = layerController,
            isEffectiveIncognito = isEffectiveIncognito(),
            isTemporaryIncognito = isTemporaryIncognito,
            isInputViewActive = isInputViewActive,
        )
    }

    private fun syncMozcPunctuationAndSymbolConfig() {
        if (!::mozc.isInitialized) return
        val punctMethod = when (prefs.punctuationStyle) {
            PunctuationStyle.TOUTEN_KUTEN -> Config.PunctuationMethod.TOUTEN_KUTEN
            PunctuationStyle.TOUTEN_PERIOD -> Config.PunctuationMethod.TOUTEN_PERIOD
            PunctuationStyle.COMMA_KUTEN -> Config.PunctuationMethod.COMMA_KUTEN
            PunctuationStyle.COMMA_PERIOD -> Config.PunctuationMethod.COMMA_PERIOD
        }
        val symbolMethod = when (prefs.symbolSlashStyle) {
            SymbolSlashStyle.MIDDLE_DOT -> Config.SymbolMethod.CORNER_BRACKET_MIDDLE_DOT
            SymbolSlashStyle.SLASH -> Config.SymbolMethod.CORNER_BRACKET_SLASH
        }
        mozc.updatePunctuationAndSymbolConfig(punctMethod, symbolMethod)
    }

    private fun updateHeightsForExpansion(expanded: Boolean) {
        val targets = buildAppearanceTargets() ?: return
        appearanceController.updateHeightsForExpansion(
            context = this,
            targets = targets,
            prefs = prefs,
            layerController = layerController,
            expanded = expanded,
        )
    }

    private fun resolveCurrentPalette(): GboardDefaultPalette.Palette =
        appearanceController.resolvePalette(this, prefs)

    private fun setDeleteRepeat(active: Boolean) {
        val host = if (::rootContainer.isInitialized) rootContainer else null
        feedbackController.setDeleteRepeat(active, host) {
            if ((layerController.activeLayer == ActiveLayer.GODAN || layerController.activeLayer == ActiveLayer.FLICK_JP) && editorSync.hasPreeditInEditor) {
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
            val activeClipboard = ImeEditorController.shouldObserveClipboard(
                retention = prefs.clipboardRetention,
                isIncognito = editorOrTempIncognito,
                isInputViewActive = isInputViewActive,
            )
            clipboardStore.recordingEnabled = activeClipboard
            if (activeClipboard) {
                clipboardStore.startObserving()
            } else {
                clipboardStore.stopObserving()
            }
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
        if (!predictionCoordinator.canDeleteCandidateFromHistory(item)) return
        deleteDialog.show(this, rootContainer, item) {
            val preceding = currentPrecedingText()
            when {
                item.isEnglishPrediction -> {
                    val key = item.learnedHistoryKey
                    val predictor = englishPredictor
                    if (key != null && predictor != null) {
                        predictor.removeUsage(key)
                        updateEnglishPredictions()
                    }
                }
                item.isSyntheticNwp -> {
                    val key = item.learnedHistoryKey
                    if (key != null && ::nextWordHistory.isInitialized) {
                        nextWordHistory.deleteTransition(key, item.value)
                        if (preceding.isNotEmpty()) {
                            mozc.requestNextWordPrediction(preceding)
                        }
                    }
                }
                !item.isOtpCandidate && item.id >= 0 -> {
                    mozc.deleteCandidateFromHistory(item.id)
                    if (::nextWordHistory.isInitialized && preceding.isNotEmpty()) {
                        nextWordHistory.deleteValueForPreceding(preceding, item.value)
                    }
                }
            }
        }
    }

    private fun currentEnglishTrailingWord(): String {
        val before = activeInputConnection()?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        return EnglishWordPredictor.extractTrailingWord(before)
    }

    private fun updateEnglishPredictions() {
        val predictor = englishPredictor
        if (!::candidateBar.isInitialized || predictor == null) return
        if (!isEnglishTextLayer()) {
            candidateBar.submitCandidates(emptyList())
            return
        }
        val ic = activeInputConnection() ?: return
        val items = predictionCoordinator.computeEnglishCandidates(
            englishPredictor = predictor,
            ic = ic,
            useHistory = prefs.learningEnabled && !isEffectiveIncognito(),
            otpAutoFillEnabled = isOtpAllowed(),
            hasPreedit = editorSync.hasPreeditInEditor,
            otpLabel = getString(R.string.candidate_otp_label),
        )
        candidateBar.submitCandidates(items, focusedIndex = -1)
    }

    private fun isOtpAllowed(): Boolean =
        prefs.otpAutoFillEnabled && ImeEditorController.shouldOfferOtp(activeEditorInfo(), isTemporaryIncognito)

    private fun prependOtpCandidateIfAvailable(items: List<MozcCandidateItem>): List<MozcCandidateItem> =
        predictionCoordinator.prependOtpIfAvailable(
            items = items,
            otpAutoFillEnabled = isOtpAllowed(),
            hasPreedit = editorSync.hasPreeditInEditor,
            otpLabel = getString(R.string.candidate_otp_label),
        )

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
            englishPredictor?.recordUsage(word)
        }
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }
    }

    private fun recordCommittedToken(token: String) {
        predictionCoordinator.recordCommittedToken(
            token = token,
            nextWordHistory = if (::nextWordHistory.isInitialized) nextWordHistory else null,
            canLearnJapanese = prefs.learningEnabled && !isEffectiveIncognito() && layerController.isJapaneseMode,
        )
    }

    private fun precedingTextIfStartingComposition(): String =
        if (editorSync.hasPreeditInEditor) "" else currentPrecedingText()

    private fun precedingTextBeforePreedit(): String {
        val preeditLen = editorSync.currentPreeditLength.coerceAtLeast(0)
        val before = activeInputConnection()?.getTextBeforeCursor(32 + preeditLen, 0)?.toString().orEmpty()
        return ImeEditorController.extractPrecedingTextBeforePreedit(before, preeditLen)
    }

    private fun currentPrecedingText(): String =
        activeInputConnection()?.getTextBeforeCursor(32, 0)?.toString().orEmpty()

    private fun matchParentParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun refreshClipboardInlineSuggestions() {
        clipboardInlineController.refresh(
            isIncognito = isEffectiveIncognito(),
            candidateBar = if (::candidateBar.isInitialized) candidateBar else null,
            onSelect = { text ->
                performKeyFeedback()
                commitLiteralText(text)
            },
            onDismissFeedback = ::performKeyFeedback,
        )
    }
}
