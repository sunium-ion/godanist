package io.github.suniumion.godanist.ime

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.godan.GodanCommand
import io.github.suniumion.godanist.godan.GodanKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyCommand
import io.github.suniumion.godanist.keyboard.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyMode
import io.github.suniumion.godanist.keyboard.SymbolCommand
import io.github.suniumion.godanist.keyboard.SymbolKeyboardView
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.settings.JapaneseKeyboardMode
import io.github.suniumion.godanist.settings.OneHandedMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import io.github.suniumion.godanist.settings.SettingsActivity
import io.github.suniumion.godanist.settings.ThemeMode
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.ui.CandidateBarView
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable

class GodanistImeService : InputMethodService(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    private enum class ActiveLayer {
        GODAN,
        QWERTY_EN,
        QWERTY_ROMAJI,
        SYMBOLS,
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var mozc: MozcSessionManager

    private lateinit var rootContainer: FrameLayout
    private lateinit var imeShell: LinearLayout
    private lateinit var candidateBar: CandidateBarView
    private lateinit var keyboardContainer: FrameLayout
    private lateinit var godanView: GodanKeyboardView
    private lateinit var qwertyView: QwertyKeyboardView
    private lateinit var symbolView: SymbolKeyboardView

    private var activeLayer: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeSymbols: ActiveLayer = ActiveLayer.GODAN
    private var isJapaneseMode: Boolean = true
    private val editorSync = ImeEditorSync()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var deleteRepeatRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)

        val palette = resolveCurrentPalette()
        mozc = MozcSessionManager.getInstance(this).apply {
            onSnapshot = ::applyMozcSnapshot
            initializeAsync()
        }
    }

    override fun onCreateInputView(): View {
        rootContainer = FrameLayout(this)

        imeShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        candidateBar = CandidateBarView(this).apply {
            onCandidateClick = { item ->
                performKeyFeedback()
                mozc.submitCandidate(item.id)
            }
            onCandidateLongClick = { item ->
                confirmDeleteLearnedCandidate(item.id, item.value)
            }
            onOpenSettings = {
                val intent = Intent(this@GodanistImeService, SettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            onCycleTheme = {
                prefs.themeMode = when (prefs.themeMode) {
                    ThemeMode.DYNAMIC -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.DARK
                    ThemeMode.DARK, ThemeMode.SYSTEM -> ThemeMode.DYNAMIC
                }
            }
            onToggleOneHanded = {
                prefs.oneHandedMode = when (prefs.oneHandedMode) {
                    OneHandedMode.OFF -> OneHandedMode.RIGHT
                    OneHandedMode.RIGHT -> OneHandedMode.LEFT
                    OneHandedMode.LEFT -> OneHandedMode.OFF
                }
            }
            onExpandChanged = { expanded ->
                updateHeightsForExpansion(expanded)
            }
        }

        keyboardContainer = FrameLayout(this)

        godanView = GodanKeyboardView(this).apply {
            onCode = { code ->
                performKeyFeedback()
                mozc.sendGodanCode(code, precedingTextIfStartingComposition())
            }
            onLiteral = { literal ->
                performKeyFeedback()
                commitLiteralText(literal)
            }
            onCommand = { cmd -> handleGodanCommand(cmd) }
            onDeleteRepeat = { active -> setDeleteRepeat(active) }
            onSlotTouchFeedback = { performKeyFeedback() }
        }

        qwertyView = QwertyKeyboardView(this).apply {
            onChar = { ch ->
                performKeyFeedback()
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI) {
                    mozc.sendChar(ch, precedingTextIfStartingComposition())
                } else {
                    commitLiteralText(ch.toString())
                }
            }
            onCommand = { cmd -> handleQwertyCommand(cmd) }
        }

        symbolView = SymbolKeyboardView(this).apply {
            onLiteral = { text ->
                performKeyFeedback()
                commitLiteralText(text)
            }
            onCommand = { cmd -> handleSymbolCommand(cmd) }
        }

        keyboardContainer.addView(godanView, matchParentParams())
        keyboardContainer.addView(qwertyView, matchParentParams())
        keyboardContainer.addView(symbolView, matchParentParams())

        imeShell.addView(
            candidateBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)),
        )
        imeShell.addView(
            keyboardContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboardHeightPx()),
        )

        rootContainer.addView(
            imeShell,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(0, 0, 0, navBars.bottom)
            insets
        }

        applyAllPreferences()
        updateActiveLayerViews()
        return rootContainer
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        mozc.onSnapshot = ::applyMozcSnapshot
        editorSync.onStartInput(info)

        val isPasswordOrIncognito = isIncognitoEditor(info)
        mozc.updateConfig(incognitoMode = !prefs.learningEnabled || isPasswordOrIncognito)
        mozc.resetContext()
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }

        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val subtypeLocale = imm?.currentInputMethodSubtype?.locale.orEmpty()
        isJapaneseMode = !subtypeLocale.startsWith("en", ignoreCase = true)
        val enterAction = EnterAction.fromEditorInfo(info)
        if (::godanView.isInitialized) godanView.enterAction = enterAction
        if (::qwertyView.isInitialized) qwertyView.enterAction = enterAction
        if (::symbolView.isInitialized) symbolView.enterAction = enterAction
        syncLayerWithLanguageMode()
        applyAllPreferences()
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val locale = newSubtype?.locale.orEmpty()
        isJapaneseMode = !locale.startsWith("en", ignoreCase = true)
        finishAndResetComposition()
        syncLayerWithLanguageMode()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        setDeleteRepeat(false)
        mozc.syncData()
        editorSync.clearComposingFlag()
        if (::godanView.isInitialized) godanView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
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
        when (editorSync.handleUpdateSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)) {
            ImeEditorSync.SelectionAction.IGNORED_SELF_EDIT -> return
            ImeEditorSync.SelectionAction.RESET_ACTIVE_COMPOSITION -> {
                currentInputConnection?.finishComposingText()
                mozc.revertAndReset()
                if (::godanView.isInitialized) godanView.hasComposingText = false
                if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.CLEAR_SELECTION_NON_EMPTY -> {
                mozc.resetContext()
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET -> {
                if (isJapaneseMode && !isIncognitoEditor(currentInputEditorInfo)) {
                    val preceding = currentPrecedingText()
                    if (preceding.isNotEmpty()) {
                        mozc.requestNextWordPrediction(preceding)
                    } else if (::candidateBar.isInitialized) {
                        candidateBar.submitCandidates(emptyList())
                    }
                }
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        applyAllPreferences()
        if (key == PreferencesRepository.KEY_JAPANESE_KEYBOARD && isJapaneseMode && activeLayer != ActiveLayer.SYMBOLS) {
            finishAndResetComposition()
            syncLayerWithLanguageMode()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyAllPreferences()
    }

    override fun onDestroy() {
        setDeleteRepeat(false)
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        mozc.onSnapshot = null
        mozc.syncData()
        super.onDestroy()
    }

    private fun handleGodanCommand(cmd: GodanCommand) {
        when (cmd) {
            GodanCommand.UNDO -> {
                performKeyFeedback()
                mozc.sendUndo()
            }
            GodanCommand.BACKSPACE -> {
                performKeyFeedback()
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
            }
            GodanCommand.CURSOR_LEFT -> {
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_LEFT, MozcUiSnapshot.FallbackAction.CURSOR_LEFT)
                } else {
                    moveEditorCursor(-1)
                }
            }
            GodanCommand.CURSOR_RIGHT -> {
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_RIGHT, MozcUiSnapshot.FallbackAction.CURSOR_RIGHT)
                } else {
                    moveEditorCursor(+1)
                }
            }
            GodanCommand.CURSOR_UP -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_UP)
            GodanCommand.CURSOR_DOWN -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_DOWN)
            GodanCommand.SYMBOL_LAYER -> {
                performKeyFeedback()
                finishAndResetComposition()
                layerBeforeSymbols = activeLayer
                activeLayer = ActiveLayer.SYMBOLS
                updateActiveLayerViews()
            }
            GodanCommand.MODE_SWITCH -> {
                performKeyFeedback()
                toggleLanguageMode()
            }
            GodanCommand.SPACE -> {
                performKeyFeedback()
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                }
            }
            GodanCommand.ENTER -> {
                performKeyFeedback()
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            GodanCommand.SHOW_IME_PICKER -> {
                performKeyFeedback()
                showInputMethodPicker()
            }
        }
    }

    private fun handleQwertyCommand(cmd: QwertyCommand) {
        when (cmd) {
            QwertyCommand.BACKSPACE -> {
                performKeyFeedback()
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
            }
            QwertyCommand.ENTER -> {
                performKeyFeedback()
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            QwertyCommand.SPACE -> {
                performKeyFeedback()
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                }
            }
            QwertyCommand.SYMBOL_LAYER -> {
                performKeyFeedback()
                finishAndResetComposition()
                layerBeforeSymbols = activeLayer
                activeLayer = ActiveLayer.SYMBOLS
                updateActiveLayerViews()
            }
            QwertyCommand.MODE_SWITCH -> {
                performKeyFeedback()
                toggleLanguageMode()
            }
            QwertyCommand.SHOW_IME_PICKER -> {
                performKeyFeedback()
                showInputMethodPicker()
            }
            QwertyCommand.CURSOR_LEFT -> {
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_LEFT, MozcUiSnapshot.FallbackAction.CURSOR_LEFT)
                } else {
                    moveEditorCursor(-1)
                }
            }
            QwertyCommand.CURSOR_RIGHT -> {
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_RIGHT, MozcUiSnapshot.FallbackAction.CURSOR_RIGHT)
                } else {
                    moveEditorCursor(+1)
                }
            }
            QwertyCommand.SHIFT -> Unit
        }
    }

    private fun handleSymbolCommand(cmd: SymbolCommand) {
        when (cmd) {
            SymbolCommand.BACK_TO_PREVIOUS -> {
                performKeyFeedback()
                activeLayer = layerBeforeSymbols
                updateActiveLayerViews()
            }
            SymbolCommand.BACKSPACE -> {
                performKeyFeedback()
                performEditorBackspace()
            }
            SymbolCommand.SPACE -> {
                performKeyFeedback()
                commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
            }
            SymbolCommand.ENTER -> {
                performKeyFeedback()
                performEditorEnter()
            }
            SymbolCommand.TOGGLE_PAGE -> Unit
        }
    }

    private fun applyMozcSnapshot(snapshot: MozcUiSnapshot) {
        editorSync.applyMozcSnapshot(currentInputConnection, snapshot)

        if (::godanView.isInitialized) {
            godanView.hasComposingText = snapshot.hasPreedit
        }
        if (::qwertyView.isInitialized) {
            qwertyView.hasComposingText = snapshot.hasPreedit
        }
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(snapshot.candidates, snapshot.focusedCandidateIndex)
        }

        when (snapshot.unconsumedFallbackAction) {
            MozcUiSnapshot.FallbackAction.BACKSPACE -> performEditorBackspace()
            MozcUiSnapshot.FallbackAction.ENTER -> performEditorEnter()
            MozcUiSnapshot.FallbackAction.SPACE -> commitLiteralText(
                if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ",
            )
            MozcUiSnapshot.FallbackAction.CURSOR_LEFT -> moveEditorCursor(-1)
            MozcUiSnapshot.FallbackAction.CURSOR_RIGHT -> moveEditorCursor(+1)
            null -> Unit
        }
    }

    private fun commitLiteralText(text: String) {
        val ic = currentInputConnection ?: return
        if (editorSync.hasPreeditInEditor) {
            ic.finishComposingText()
            editorSync.clearComposingFlag()
            mozc.revertAndReset()
        } else {
            mozc.resetContext()
        }
        ic.beginBatchEdit()
        try {
            ic.commitText(text, 1)
            editorSync.recordLiteralCommit(text.length)
        } finally {
            ic.endBatchEdit()
        }
        if (::godanView.isInitialized) godanView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun performEditorBackspace() {
        val ic = currentInputConnection ?: return
        mozc.resetContext()
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        ic.deleteSurroundingText(1, 0)
        editorSync.recordLiteralBackspace(1)
    }

    private fun performEditorEnter() {
        val ic = currentInputConnection ?: return
        mozc.resetContext()
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        val info = currentInputEditorInfo
        val actionId = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val isMultiLine = info != null &&
            (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!isMultiLine && actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(actionId)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun moveEditorCursor(delta: Int) {
        sendDownUpKeyEvents(if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    private fun finishAndResetComposition() {
        if (editorSync.hasPreeditInEditor) {
            currentInputConnection?.finishComposingText()
            editorSync.clearComposingFlag()
            mozc.revertAndReset()
        } else {
            mozc.resetContext()
        }
        if (::godanView.isInitialized) godanView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun toggleLanguageMode() {
        finishAndResetComposition()
        isJapaneseMode = !isJapaneseMode
        syncLayerWithLanguageMode()
    }

    private fun syncLayerWithLanguageMode() {
        if (isJapaneseMode) {
            val jpMode = prefs.japaneseKeyboard
            activeLayer = if (jpMode == JapaneseKeyboardMode.ROMAJI_QWERTY) {
                ActiveLayer.QWERTY_ROMAJI
            } else {
                ActiveLayer.GODAN
            }
            val table = if (jpMode == JapaneseKeyboardMode.ROMAJI_QWERTY) {
                SpecialRomanjiTable.QWERTY_MOBILE_TO_HIRAGANA
            } else {
                SpecialRomanjiTable.GODAN_TO_HIRAGANA
            }
            mozc.setInputMode(table, CompositionMode.HIRAGANA)
        } else {
            activeLayer = ActiveLayer.QWERTY_EN
            mozc.setInputMode(SpecialRomanjiTable.DEFAULT_TABLE, CompositionMode.HALF_ASCII)
        }
        if (::godanView.isInitialized) {
            updateActiveLayerViews()
        }
    }

    private fun updateActiveLayerViews() {
        godanView.isVisible = activeLayer == ActiveLayer.GODAN
        qwertyView.isVisible = activeLayer == ActiveLayer.QWERTY_EN || activeLayer == ActiveLayer.QWERTY_ROMAJI
        symbolView.isVisible = activeLayer == ActiveLayer.SYMBOLS

        if (activeLayer == ActiveLayer.QWERTY_EN) {
            qwertyView.mode = QwertyMode.ENGLISH
        } else if (activeLayer == ActiveLayer.QWERTY_ROMAJI) {
            qwertyView.mode = QwertyMode.ROMAJI_JAPANESE
        }
    }

    private fun applyAllPreferences() {
        if (!::rootContainer.isInitialized) return
        val palette = resolveCurrentPalette()
        rootContainer.setBackgroundColor(palette.background)
        imeShell.setBackgroundColor(palette.background)
        candidateBar.setPalette(palette)
        candidateBar.setOneHandedActive(prefs.oneHandedMode != OneHandedMode.OFF)

        godanView.setPalette(palette)
        godanView.layoutStyle = prefs.godanLayoutStyle
        godanView.showPopup = prefs.showPopup
        godanView.showDirectionalHints = prefs.showFlickGuide

        qwertyView.setPalette(palette)
        qwertyView.showPopup = prefs.showPopup
        qwertyView.showNumberRow = prefs.showQwertyNumberRow

        symbolView.setPalette(palette)

        val oneHanded = prefs.oneHandedMode
        val shellLp = imeShell.layoutParams as FrameLayout.LayoutParams
        val widthPx = resources.displayMetrics.widthPixels
        when (oneHanded) {
            OneHandedMode.OFF -> {
                shellLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                shellLp.gravity = Gravity.BOTTOM
            }
            OneHandedMode.LEFT -> {
                shellLp.width = (widthPx * 0.84f).toInt()
                shellLp.gravity = Gravity.BOTTOM or Gravity.START
            }
            OneHandedMode.RIGHT -> {
                shellLp.width = (widthPx * 0.84f).toInt()
                shellLp.gravity = Gravity.BOTTOM or Gravity.END
            }
        }
        imeShell.layoutParams = shellLp
        updateHeightsForExpansion(candidateBar.isExpanded)
    }

    private fun updateHeightsForExpansion(expanded: Boolean) {
        val kbdHeight = keyboardHeightPx()
        val barLp = candidateBar.layoutParams as LinearLayout.LayoutParams
        val kbdLp = keyboardContainer.layoutParams as LinearLayout.LayoutParams
        if (expanded) {
            barLp.height = dp(46) + kbdHeight
            keyboardContainer.isVisible = false
        } else {
            barLp.height = dp(46)
            kbdLp.height = kbdHeight
            keyboardContainer.isVisible = true
        }
        candidateBar.layoutParams = barLp
        keyboardContainer.layoutParams = kbdLp
    }

    private fun keyboardHeightPx(): Int {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val baseDp = if (isLandscape) 176 else 242
        return dp((baseDp * prefs.keyboardHeightScale / 100f).toInt())
    }

    private fun resolveCurrentPalette(): GboardDefaultPalette.Palette {
        val sysDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        return when (prefs.themeMode) {
            ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(this, sysDark)
            ThemeMode.LIGHT -> GboardDefaultPalette.light
            ThemeMode.DARK -> GboardDefaultPalette.dark
            ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
        }
    }

    private fun setDeleteRepeat(active: Boolean) {
        deleteRepeatRunnable?.let { mainHandler.removeCallbacks(it) }
        deleteRepeatRunnable = null
        if (!active) return
        val runnable = object : Runnable {
            override fun run() {
                if (activeLayer == ActiveLayer.GODAN && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
                performKeyFeedback()
                mainHandler.postDelayed(this, 65L)
            }
        }
        deleteRepeatRunnable = runnable
        runnable.run()
    }

    private fun performKeyFeedback() {
        if (prefs.vibrationEnabled && ::rootContainer.isInitialized) {
            rootContainer.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
        }
        if (prefs.keySoundEnabled) {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audio?.playSoundEffect(AudioManager.FX_KEY_CLICK, -1f)
        }
    }

    private fun showInputMethodPicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun confirmDeleteLearnedCandidate(candidateId: Int, text: String) {
        val dialog = AlertDialog.Builder(this)
            .setMessage(getString(R.string.candidate_delete_confirm, text))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                mozc.deleteCandidateFromHistory(candidateId)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.window?.let { win ->
            val attrs = win.attributes
            attrs.token = rootContainer.windowToken
            attrs.type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            win.attributes = attrs
        }
        dialog.show()
    }

    private fun precedingTextIfStartingComposition(): String =
        if (editorSync.hasPreeditInEditor) "" else currentPrecedingText()

    private fun currentPrecedingText(): String =
        currentInputConnection?.getTextBeforeCursor(32, 0)?.toString().orEmpty()

    private fun isIncognitoEditor(info: EditorInfo?): Boolean {
        if (info == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        ) {
            return true
        }
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun matchParentParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
