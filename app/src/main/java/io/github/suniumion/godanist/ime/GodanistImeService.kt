package io.github.suniumion.godanist.ime

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.godan.GodanCommand
import io.github.suniumion.godanist.godan.GodanKeyboardView
import io.github.suniumion.godanist.keyboard.ClipboardHistoryStore
import io.github.suniumion.godanist.keyboard.ClipboardKeyboardView
import io.github.suniumion.godanist.keyboard.EnglishWordPredictor
import io.github.suniumion.godanist.keyboard.FlickCommand
import io.github.suniumion.godanist.keyboard.FlickKeyboardMode
import io.github.suniumion.godanist.keyboard.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.NumberCommand
import io.github.suniumion.godanist.keyboard.NumberKeyboardView
import io.github.suniumion.godanist.keyboard.NumberPadMode
import io.github.suniumion.godanist.keyboard.QwertyCommand
import io.github.suniumion.godanist.keyboard.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyMode
import io.github.suniumion.godanist.settings.ClipboardRetention
import io.github.suniumion.godanist.keyboard.SymbolCommand
import io.github.suniumion.godanist.keyboard.SymbolKeyboardView
import io.github.suniumion.godanist.mozc.GeneralNextWordPredictor
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import io.github.suniumion.godanist.otp.OtpNotificationStore
import io.github.suniumion.godanist.settings.EnglishKeyboardMode
import io.github.suniumion.godanist.settings.JapaneseKeyboardMode
import io.github.suniumion.godanist.settings.OneHandedMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import io.github.suniumion.godanist.settings.SettingsActivity
import io.github.suniumion.godanist.settings.ThemeMode
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import io.github.suniumion.godanist.ui.CandidateBarView
import java.text.BreakIterator
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.CompositionMode
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Request.SpecialRomanjiTable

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
        NUMBER,
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var mozc: MozcSessionManager
    private lateinit var nextWordHistory: NextWordHistoryStore
    private lateinit var clipboardStore: ClipboardHistoryStore
    private lateinit var englishPredictor: EnglishWordPredictor

    private lateinit var rootContainer: FrameLayout
    private lateinit var imeShell: LinearLayout
    private lateinit var candidateBar: CandidateBarView
    private lateinit var keyboardContainer: FrameLayout
    private lateinit var godanView: GodanKeyboardView
    private lateinit var flickView: FlickKeyboardView
    private lateinit var qwertyView: QwertyKeyboardView
    private lateinit var symbolView: SymbolKeyboardView
    private lateinit var clipboardView: ClipboardKeyboardView
    private lateinit var numberView: NumberKeyboardView
    private lateinit var oneHandedSidePanel: LinearLayout
    private lateinit var oneHandedExitBtn: ImageButton
    private lateinit var oneHandedSwitchSideBtn: ImageButton
    private lateinit var oneHandedResizeBtn: LinearLayout
    private lateinit var oneHandedResizeIcon: ImageView
    private lateinit var oneHandedResizeLabel: TextView

    private var activeLayer: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeSymbols: ActiveLayer = ActiveLayer.GODAN
    private var layerBeforeClipboard: ActiveLayer = ActiveLayer.GODAN
    private var isJapaneseMode: Boolean = true
    private val editorSync = ImeEditorSync()
    private var prevCommittedToken: String = ""
    private var lastCommittedToken: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private var deleteRepeatRunnable: Runnable? = null
    private var lastHapticMs: Long = 0L
    private var lastActionWasEnglish12KeyChar: Boolean = false
    private var isTemporaryIncognito: Boolean = false
    private var activeDeleteDialog: AlertDialog? = null
    private val otpStoreListener: () -> Unit = {
        if (::candidateBar.isInitialized && !editorSync.hasPreeditInEditor) {
            if (isEnglishTextLayer()) {
                updateEnglishPredictions()
            } else {
                candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
            }
        }
    }
    private var inlineResponseGeneration: Int = 0
    private var pendingInlineViews: List<View> = emptyList()

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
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
            if (clipboardEnabled) {
                startObserving()
            } else {
                clearUnpinned()
            }
        }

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
                val intent = Intent(this@GodanistImeService, SettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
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
                finishAndResetComposition()
                clipboardStore.syncFromSystemClipboard()
                if (activeLayer != ActiveLayer.CLIPBOARD) {
                    layerBeforeClipboard = if (activeLayer == ActiveLayer.SYMBOLS) layerBeforeSymbols else activeLayer
                    activeLayer = ActiveLayer.CLIPBOARD
                    updateActiveLayerViews()
                } else {
                    clipboardView.refresh()
                }
            }
            onToggleIncognito = {
                performKeyFeedback()
                isTemporaryIncognito = !isTemporaryIncognito
                candidateBar.setIncognitoActive(isTemporaryIncognito)
                syncIncognitoState()
                if (isTemporaryIncognito) {
                    resetCommitHistoryChain()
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
            onExpandChanged = { expanded ->
                updateHeightsForExpansion(expanded)
            }
            onHasCandidatesChanged = {
                updateHeightsForExpansion(isExpanded)
            }
        }

        keyboardContainer = FrameLayout(this)

        godanView = GodanKeyboardView(this).apply {
            onCode = { code ->
                when (code) {
                    "*" -> applyKanaModifier(0)
                    "\"" -> applyKanaModifier(1)
                    "'" -> applyKanaModifier(2)
                    "`" -> applyKanaModifier(3)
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
                    if (ch != null && !ch.isLetter() && ch != '\'' && prefs.learningEnabled && !isIncognitoEditor(currentInputEditorInfo)) {
                        val completed = currentEnglishTrailingWord()
                        if (completed.length >= 2) {
                            englishPredictor.recordUsage(completed)
                        }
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
                    if (activeLayer == ActiveLayer.QWERTY_EN &&
                        !ch.isLetter() &&
                        ch != '\'' &&
                        prefs.learningEnabled &&
                        !isIncognitoEditor(currentInputEditorInfo)
                    ) {
                        val completed = currentEnglishTrailingWord()
                        if (completed.length >= 2) {
                            englishPredictor.recordUsage(completed)
                        }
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

        numberView = NumberKeyboardView(this).apply {
            onLiteral = { text -> commitLiteralText(text) }
            onCommand = { cmd -> handleNumberCommand(cmd) }
            onKeyTouchFeedback = { performKeyFeedback() }
            onStepFeedback = { performStepFeedback() }
            onLongPressLeftHanded = { toggleOneHandedMode(OneHandedMode.LEFT) }
            onLongPressRightHanded = { toggleOneHandedMode(OneHandedMode.RIGHT) }
        }

        keyboardContainer.addView(godanView, matchParentParams())
        keyboardContainer.addView(flickView, matchParentParams())
        keyboardContainer.addView(qwertyView, matchParentParams())
        keyboardContainer.addView(symbolView, matchParentParams())
        keyboardContainer.addView(clipboardView, matchParentParams())
        keyboardContainer.addView(numberView, matchParentParams())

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

        val borderlessRippleBg = TypedValue().also {
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId

        oneHandedExitBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_one_handed_active_24)
            setBackgroundResource(borderlessRippleBg)
            contentDescription = getString(R.string.one_handed_exit)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                prefs.oneHandedMode = OneHandedMode.OFF
                performKeyFeedback()
            }
        }

        oneHandedSwitchSideBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_forward_24)
            setBackgroundResource(borderlessRippleBg)
            contentDescription = getString(R.string.one_handed_switch_side)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                prefs.oneHandedMode = if (prefs.oneHandedMode == OneHandedMode.LEFT) {
                    OneHandedMode.RIGHT
                } else {
                    OneHandedMode.LEFT
                }
                performKeyFeedback()
            }
        }

        oneHandedResizeIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_one_handed_resize_24)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        oneHandedResizeLabel = TextView(this).apply {
            text = "${prefs.oneHandedScale}%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            maxLines = 1
            gravity = Gravity.CENTER
        }
        oneHandedResizeBtn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(borderlessRippleBg)
            contentDescription = getString(R.string.one_handed_resize)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            addView(oneHandedResizeIcon, LinearLayout.LayoutParams(dp(22), dp(22)))
            addView(
                oneHandedResizeLabel,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                },
            )
            setOnClickListener {
                prefs.cycleOneHandedScale()
                performKeyFeedback()
            }
        }

        oneHandedSidePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isVisible = false
            setPadding(dp(2), dp(8), dp(2), dp(8))
            addView(oneHandedExitBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(oneHandedSwitchSideBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(oneHandedResizeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        rootContainer.addView(
            oneHandedSidePanel,
            FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END),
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

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) {
            inlineResponseGeneration++
            pendingInlineViews = emptyList()
            if (::candidateBar.isInitialized) {
                candidateBar.clearInlineSuggestions()
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        mozc.onSnapshot = ::applyMozcSnapshot
        editorSync.onStartInput(info)
        resetCommitHistoryChain()

        syncIncognitoState(info)
        mozc.resetContext()
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
            if (pendingInlineViews.isNotEmpty()) {
                candidateBar.setInlineSuggestions(pendingInlineViews)
            }
        }

        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val subtypeLocale = imm?.currentInputMethodSubtype?.locale.orEmpty()
        isJapaneseMode = !subtypeLocale.startsWith("en", ignoreCase = true)
        val enterAction = EnterAction.fromEditorInfo(info)
        if (::godanView.isInitialized) godanView.enterAction = enterAction
        if (::flickView.isInitialized) flickView.enterAction = enterAction
        if (::qwertyView.isInitialized) qwertyView.enterAction = enterAction
        if (::symbolView.isInitialized) symbolView.enterAction = enterAction
        if (::clipboardView.isInitialized) clipboardView.enterAction = enterAction
        if (::numberView.isInitialized) numberView.enterAction = enterAction
        clipboardStore.syncFromSystemClipboard()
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

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val locale = newSubtype?.locale.orEmpty()
        isJapaneseMode = !locale.startsWith("en", ignoreCase = true)
        finishAndResetComposition()
        syncLayerWithLanguageMode()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        dismissDeleteDialog()
        cancelAllKeyboardInputs()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        dismissDeleteDialog()
        cancelAllKeyboardInputs()
        setDeleteRepeat(false)
        resetCommitHistoryChain()
        nextWordHistory.flushSync()
        mozc.syncData()
        editorSync.clearComposingFlag()
        if (::godanView.isInitialized) godanView.hasComposingText = false
        if (::flickView.isInitialized) flickView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
            if (finishingInput) {
                candidateBar.clearInlineSuggestions()
            }
        }
        if (finishingInput) {
            pendingInlineViews = emptyList()
            inlineResponseGeneration++
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        val palette = resolveCurrentPalette()
        val chipBg = Icon.createWithResource(this, R.drawable.bg_inline_suggestion_chip).apply {
            setTint(palette.key)
        }
        val iconSize = dp(20)
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBg)
                    .setPadding(dp(8), dp(2), dp(8), dp(2))
                    .build(),
            )
            .setChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBg)
                    .setPadding(dp(10), dp(2), dp(10), dp(2))
                    .build(),
            )
            .setStartIconStyle(
                ImageViewStyle.Builder()
                    .setLayoutMargin(0, 0, dp(6), 0)
                    .setMaxWidth(iconSize)
                    .setMaxHeight(iconSize)
                    .build(),
            )
            .setEndIconStyle(
                ImageViewStyle.Builder()
                    .setLayoutMargin(dp(6), 0, 0, 0)
                    .setMaxWidth(iconSize)
                    .setMaxHeight(iconSize)
                    .build(),
            )
            .setTitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(palette.text)
                    .setTextSize(13.5f)
                    .build(),
            )
            .setSubtitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(palette.subText)
                    .setTextSize(11.5f)
                    .build(),
            )
            .build()
        val stylesBundle = UiVersions.newStylesBuilder()
            .addStyle(style)
            .build()
        val maxChipWidth = (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(240))
        val spec = InlinePresentationSpec.Builder(
            Size(dp(40), dp(32)),
            Size(maxChipWidth, dp(42)),
        ).setStyle(stylesBundle).build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineSuggestionsRequest.SUGGESTION_COUNT_UNLIMITED)
            .setSupportedLocales(resources.configuration.locales)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val suggestions = response.inlineSuggestions
        val gen = ++inlineResponseGeneration
        if (suggestions.isEmpty()) {
            pendingInlineViews = emptyList()
            if (::candidateBar.isInitialized) {
                candidateBar.clearInlineSuggestions()
            }
            return true
        }
        val inflated = arrayOfNulls<View>(suggestions.size)
        var remaining = suggestions.size
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        suggestions.forEachIndexed { index, suggestion ->
            try {
                suggestion.inflate(this, size, mainExecutor) { contentView ->
                    if (gen != inlineResponseGeneration) return@inflate
                    if (contentView != null) {
                        contentView.setZOrderedOnTop(true)
                    }
                    inflated[index] = contentView
                    remaining--
                    if (remaining == 0) {
                        val ready = inflated.filterNotNull()
                        pendingInlineViews = ready
                        if (::candidateBar.isInitialized) {
                            candidateBar.setInlineSuggestions(ready)
                        }
                    }
                }
            } catch (_: Throwable) {
                if (gen == inlineResponseGeneration) {
                    remaining--
                    if (remaining == 0) {
                        val ready = inflated.filterNotNull()
                        pendingInlineViews = ready
                        if (::candidateBar.isInitialized) {
                            candidateBar.setInlineSuggestions(ready)
                        }
                    }
                }
            }
        }
        return true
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
                resetCommitHistoryChain()
                currentInputConnection?.finishComposingText()
                mozc.revertAndReset()
                if (::godanView.isInitialized) godanView.hasComposingText = false
                if (::flickView.isInitialized) flickView.hasComposingText = false
                if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.CLEAR_SELECTION_NON_EMPTY -> {
                resetCommitHistoryChain()
                mozc.resetContext()
                if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
            }
            ImeEditorSync.SelectionAction.REQUEST_NWP_IF_AT_CARET -> {
                resetCommitHistoryChain()
                if (activeLayer != ActiveLayer.NUMBER && isJapaneseMode && !isIncognitoEditor(currentInputEditorInfo) && !isTemporaryIncognito) {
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
        dismissDeleteDialog()
        cancelAllKeyboardInputs()
        setDeleteRepeat(false)
        clipboardStore.onChanged = {}
        clipboardStore.stopObserving()
        OtpNotificationStore.removeListener(otpStoreListener)
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        mozc.onSnapshot = null
        inlineResponseGeneration++
        pendingInlineViews = emptyList()
        mainHandler.removeCallbacksAndMessages(null)
        nextWordHistory.flushSync()
        mozc.syncData()
        super.onDestroy()
    }

    private fun handleGodanCommand(cmd: GodanCommand) {
        when (cmd) {
            GodanCommand.UNDO -> mozc.sendUndo()
            GodanCommand.BACKSPACE -> {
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
            GodanCommand.CURSOR_UP -> if (!editorSync.hasPreeditInEditor) moveEditorCursorVertical(-1)
            GodanCommand.CURSOR_DOWN -> if (!editorSync.hasPreeditInEditor) moveEditorCursorVertical(+1)
            GodanCommand.SYMBOL_LAYER -> {
                finishAndResetComposition()
                layerBeforeSymbols = activeLayer
                activeLayer = ActiveLayer.SYMBOLS
                updateActiveLayerViews()
            }
            GodanCommand.MODE_SWITCH -> toggleLanguageMode()
            GodanCommand.SPACE -> {
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                }
            }
            GodanCommand.ENTER -> {
                if (editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            GodanCommand.SHOW_IME_PICKER -> showInputMethodPicker()
        }
    }

    private fun handleQwertyCommand(cmd: QwertyCommand) {
        when (cmd) {
            QwertyCommand.BACKSPACE -> {
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
            }
            QwertyCommand.ENTER -> {
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            QwertyCommand.SPACE -> {
                if (activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    if (activeLayer == ActiveLayer.QWERTY_EN &&
                        prefs.learningEnabled &&
                        !isIncognitoEditor(currentInputEditorInfo)
                    ) {
                        val completed = currentEnglishTrailingWord()
                        if (completed.length >= 2) {
                            englishPredictor.recordUsage(completed)
                        }
                    }
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                }
            }
            QwertyCommand.SYMBOL_LAYER -> {
                finishAndResetComposition()
                layerBeforeSymbols = activeLayer
                activeLayer = ActiveLayer.SYMBOLS
                updateActiveLayerViews()
            }
            QwertyCommand.MODE_SWITCH -> toggleLanguageMode()
            QwertyCommand.SHOW_IME_PICKER -> showInputMethodPicker()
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
            QwertyCommand.CURSOR_UP -> if (!(activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor)) moveEditorCursorVertical(-1)
            QwertyCommand.CURSOR_DOWN -> if (!(activeLayer == ActiveLayer.QWERTY_ROMAJI && editorSync.hasPreeditInEditor)) moveEditorCursorVertical(+1)
            QwertyCommand.SHIFT -> Unit
        }
    }

    private fun handleFlickCommand(cmd: FlickCommand) {
        if (cmd != FlickCommand.CASE_TOGGLE) {
            lastActionWasEnglish12KeyChar = false
        }
        when (cmd) {
            FlickCommand.UNDO -> mozc.sendUndo()
            FlickCommand.BACKSPACE -> {
                if (activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
            }
            FlickCommand.CURSOR_LEFT -> {
                if (activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_LEFT, MozcUiSnapshot.FallbackAction.CURSOR_LEFT)
                } else {
                    moveEditorCursor(-1)
                }
            }
            FlickCommand.CURSOR_RIGHT -> {
                if (activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.VIRTUAL_RIGHT, MozcUiSnapshot.FallbackAction.CURSOR_RIGHT)
                } else {
                    moveEditorCursor(+1)
                }
            }
            FlickCommand.CURSOR_UP -> if (!(activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor)) moveEditorCursorVertical(-1)
            FlickCommand.CURSOR_DOWN -> if (!(activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor)) moveEditorCursorVertical(+1)
            FlickCommand.SYMBOL_LAYER -> {
                finishAndResetComposition()
                layerBeforeSymbols = activeLayer
                activeLayer = ActiveLayer.SYMBOLS
                updateActiveLayerViews()
            }
            FlickCommand.MODE_SWITCH -> toggleLanguageMode()
            FlickCommand.SPACE -> {
                if (activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    if (activeLayer == ActiveLayer.FLICK_EN &&
                        prefs.learningEnabled &&
                        !isIncognitoEditor(currentInputEditorInfo)
                    ) {
                        val completed = currentEnglishTrailingWord()
                        if (completed.length >= 2) {
                            englishPredictor.recordUsage(completed)
                        }
                    }
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                    if (activeLayer == ActiveLayer.FLICK_EN) {
                        candidateBar.submitCandidates(emptyList())
                    }
                }
            }
            FlickCommand.ENTER -> {
                if (activeLayer == ActiveLayer.FLICK_JP && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            FlickCommand.KANA_MOD_CYCLE -> applyKanaModifier(0)
            FlickCommand.KANA_MOD_DAKUTEN -> applyKanaModifier(1)
            FlickCommand.KANA_MOD_HANDAKUTEN -> applyKanaModifier(2)
            FlickCommand.KANA_MOD_SMALL -> applyKanaModifier(3)
            FlickCommand.CASE_TOGGLE -> {
                val ic = currentInputConnection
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
        }
    }

    private fun toggleOneHandedMode(target: OneHandedMode) {
        prefs.oneHandedMode = if (prefs.oneHandedMode == target) OneHandedMode.OFF else target
    }

    private fun applyKanaModifier(kind: Int) {
        val lastChar = currentInputConnection?.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull() ?: return
        val nextChar = transformKanaChar(lastChar, kind) ?: return
        if (nextChar == lastChar) return
        if (editorSync.hasPreeditInEditor) {
            mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
            mozc.sendLiteralInJapaneseMode(nextChar.toString(), precedingTextIfStartingComposition())
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
            commitLiteralText(nextChar.toString())
        }
    }

    private fun transformKanaChar(ch: Char, kind: Int): Char? {
        val cycleMap = mapOf(
            'あ' to 'ぁ', 'ぁ' to 'あ',
            'い' to 'ぃ', 'ぃ' to 'い',
            'う' to 'ぅ', 'ぅ' to 'ゔ', 'ゔ' to 'う',
            'え' to 'ぇ', 'ぇ' to 'え',
            'お' to 'ぉ', 'ぉ' to 'お',
            'か' to 'が', 'が' to 'か',
            'き' to 'ぎ', 'ぎ' to 'き',
            'く' to 'ぐ', 'ぐ' to 'く',
            'け' to 'げ', 'げ' to 'け',
            'こ' to 'ご', 'ご' to 'こ',
            'さ' to 'ざ', 'ざ' to 'さ',
            'し' to 'じ', 'じ' to 'し',
            'す' to 'ず', 'ず' to 'す',
            'せ' to 'ぜ', 'ぜ' to 'せ',
            'そ' to 'ぞ', 'ぞ' to 'そ',
            'た' to 'だ', 'だ' to 'た',
            'ち' to 'ぢ', 'ぢ' to 'ち',
            'つ' to 'っ', 'っ' to 'づ', 'づ' to 'つ',
            'て' to 'で', 'で' to 'て',
            'と' to 'ど', 'ど' to 'と',
            'は' to 'ば', 'ば' to 'ぱ', 'ぱ' to 'は',
            'ひ' to 'び', 'び' to 'ぴ', 'ぴ' to 'ひ',
            'ふ' to 'ぶ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
            'へ' to 'べ', 'べ' to 'ぺ', 'ぺ' to 'へ',
            'ほ' to 'ぼ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
            'や' to 'ゃ', 'ゃ' to 'や',
            'ゆ' to 'ゅ', 'ゅ' to 'ゆ',
            'よ' to 'ょ', 'ょ' to 'よ',
            'わ' to 'ゎ', 'ゎ' to 'わ',
            'ゝ' to 'ゞ', 'ゞ' to 'ゝ',
            'ヽ' to 'ヾ', 'ヾ' to 'ヽ',
        )
        if (kind == 0) return cycleMap[ch]
        val dakuten = mapOf(
            'う' to 'ゔ', 'ゔ' to 'う',
            'か' to 'が', 'が' to 'か', 'き' to 'ぎ', 'ぎ' to 'き', 'く' to 'ぐ', 'ぐ' to 'く', 'け' to 'げ', 'げ' to 'け', 'こ' to 'ご', 'ご' to 'こ',
            'さ' to 'ざ', 'ざ' to 'さ', 'し' to 'じ', 'じ' to 'し', 'す' to 'ず', 'ず' to 'す', 'せ' to 'ぜ', 'ぜ' to 'せ', 'そ' to 'ぞ', 'ぞ' to 'そ',
            'た' to 'だ', 'だ' to 'た', 'ち' to 'ぢ', 'ぢ' to 'ち', 'つ' to 'づ', 'づ' to 'つ', 'て' to 'で', 'で' to 'て', 'と' to 'ど', 'ど' to 'と',
            'は' to 'ば', 'ば' to 'は', 'ぱ' to 'ば',
            'ひ' to 'び', 'び' to 'ひ', 'ぴ' to 'び',
            'ふ' to 'ぶ', 'ぶ' to 'ふ', 'ぷ' to 'ぶ',
            'へ' to 'べ', 'べ' to 'へ', 'ぺ' to 'べ',
            'ほ' to 'ぼ', 'ぼ' to 'ほ', 'ぽ' to 'ぼ',
        )
        val handakuten = mapOf(
            'は' to 'ぱ', 'ば' to 'ぱ', 'ぱ' to 'は',
            'ひ' to 'ぴ', 'び' to 'ぴ', 'ぴ' to 'ひ',
            'ふ' to 'ぷ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
            'へ' to 'ぺ', 'べ' to 'ぺ', 'ぺ' to 'へ',
            'ほ' to 'ぽ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
        )
        val small = mapOf(
            'あ' to 'ぁ', 'ぁ' to 'あ', 'い' to 'ぃ', 'ぃ' to 'い', 'う' to 'ぅ', 'ぅ' to 'う', 'え' to 'ぇ', 'ぇ' to 'え', 'お' to 'ぉ', 'ぉ' to 'お',
            'つ' to 'っ', 'っ' to 'つ', 'づ' to 'っ',
            'や' to 'ゃ', 'ゃ' to 'や', 'ゆ' to 'ゅ', 'ゅ' to 'ゆ', 'よ' to 'ょ', 'ょ' to 'よ',
            'わ' to 'ゎ', 'ゎ' to 'わ',
            'か' to 'ヵ', 'ヵ' to 'か', 'け' to 'ヶ', 'ヶ' to 'け',
        )
        return when (kind) {
            1 -> dakuten[ch]
            2 -> handakuten[ch]
            3 -> small[ch]
            else -> null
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
            SymbolCommand.BACKSPACE -> {
                if (isJapaneseMode && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
            }
            SymbolCommand.SPACE -> {
                if (isJapaneseMode && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
                } else {
                    commitLiteralText(if (isJapaneseMode && !prefs.useHalfWidthSpace) "　" else " ")
                }
            }
            SymbolCommand.ENTER -> {
                if (isJapaneseMode && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
                } else {
                    performEditorEnter()
                }
            }
            SymbolCommand.TOGGLE_PAGE -> Unit
        }
    }

    private fun applyMozcSnapshot(snapshot: MozcUiSnapshot) {
        if (snapshot.deletePrecedingLength > 0) {
            resetCommitHistoryChain()
        } else if (!snapshot.committedText.isNullOrEmpty()) {
            recordCommittedToken(snapshot.committedText)
        }
        editorSync.applyMozcSnapshot(currentInputConnection, snapshot)

        if (::godanView.isInitialized) {
            godanView.hasComposingText = snapshot.hasPreedit
        }
        if (::flickView.isInitialized) {
            flickView.hasComposingText = snapshot.hasPreedit
        }
        if (::qwertyView.isInitialized) {
            qwertyView.hasComposingText = snapshot.hasPreedit
        }
        if (::candidateBar.isInitialized) {
            val candidates = prependOtpCandidateIfAvailable(enrichCandidatesWithNwp(snapshot))
            candidateBar.submitCandidates(candidates, snapshot.focusedCandidateIndex)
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
        if (!snapshot.unconsumedLiteralText.isNullOrEmpty()) {
            commitLiteralText(snapshot.unconsumedLiteralText)
        }
    }

    private fun enrichCandidatesWithNwp(snapshot: MozcUiSnapshot): List<MozcCandidateItem> {
        if (snapshot.hasPreedit ||
            !isJapaneseMode ||
            activeLayer == ActiveLayer.NUMBER ||
            isTemporaryIncognito ||
            isIncognitoEditor(currentInputEditorInfo) ||
            (!snapshot.isZeroQuery && !snapshot.isNwpContext)
        ) {
            return snapshot.candidates
        }
        val preceding = currentPrecedingText().ifEmpty { snapshot.committedText.orEmpty() }
        if (preceding.isEmpty()) return snapshot.candidates

        val learningAllowed = prefs.learningEnabled && ::nextWordHistory.isInitialized
        val learnedAll = if (learningAllowed) {
            nextWordHistory.predict(preceding, prevCommittedToken, lastCommittedToken, maxResults = 8)
        } else {
            emptyList()
        }
        val twoTokenKey = if (prevCommittedToken.isNotEmpty() && lastCommittedToken.isNotEmpty()) {
            prevCommittedToken + lastCommittedToken
        } else {
            ""
        }
        val highSpecLearned = learnedAll.filter {
            it.key == twoTokenKey || (lastCommittedToken.isNotEmpty() && it.key.length > lastCommittedToken.length)
        }
        val otherLearned = learnedAll.filterNot { it in highSpecLearned }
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

    private fun commitSyntheticNwpCandidate(text: String) {
        recordCommittedToken(text)
        commitLiteralText(text, resetHistoryChain = false)
        if (isJapaneseMode && !isIncognitoEditor(currentInputEditorInfo)) {
            val preceding = currentPrecedingText().ifEmpty { text }
            if (preceding.isNotEmpty()) {
                mozc.requestNextWordPrediction(preceding)
            }
        }
    }

    private fun commitLiteralText(text: String, resetHistoryChain: Boolean = true) {
        val ic = currentInputConnection ?: return
        if (resetHistoryChain) {
            resetCommitHistoryChain()
        }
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
        if (::flickView.isInitialized) flickView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun performEditorBackspace() {
        val ic = currentInputConnection ?: return
        resetCommitHistoryChain()
        mozc.resetContext()
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            editorSync.recordLiteralCommit(0)
            if (isEnglishTextLayer()) {
                updateEnglishPredictions()
            }
            return
        }
        ic.deleteSurroundingText(1, 0)
        editorSync.recordLiteralBackspace(1)
        if (isEnglishTextLayer()) {
            updateEnglishPredictions()
        }
    }

    private fun performEditorEnter() {
        val ic = currentInputConnection ?: return
        resetCommitHistoryChain()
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
        val ic = currentInputConnection ?: return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            val selStart = extracted.selectionStart.coerceIn(0, text.length)
            val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
            val targetPos = if (selStart != selEnd) {
                if (delta < 0) minOf(selStart, selEnd) else maxOf(selStart, selEnd)
            } else {
                val it = BreakIterator.getCharacterInstance()
                it.setText(text.toString())
                if (delta < 0) {
                    val prev = it.preceding(selStart)
                    if (prev == BreakIterator.DONE) 0 else prev
                } else {
                    val next = it.following(selEnd)
                    if (next == BreakIterator.DONE) text.length else next
                }
            }
            ic.setSelection(targetPos, targetPos)
            return
        }

        // Fallback when editor doesn't support ExtractedText: guard boundaries so DPAD never escapes focus.
        if (delta < 0) {
            if (!ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            }
        } else {
            if (!ic.getTextAfterCursor(1, 0).isNullOrEmpty()) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            }
        }
    }

    private fun moveEditorCursorVertical(deltaY: Int) {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val isMultiLineFlag = info != null && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val text = extracted?.text
        val hasNewline = text?.contains('\n') == true

        if (!isMultiLineFlag && !hasNewline) {
            // Single-line field: ignore vertical DPAD so focus does not jump outside the text box.
            return
        }

        if (extracted != null && text != null && extracted.selectionStart >= 0) {
            val selStart = extracted.selectionStart.coerceIn(0, text.length)
            val selEnd = extracted.selectionEnd.coerceIn(0, text.length)
            if (deltaY < 0 && minOf(selStart, selEnd) == 0) return
            if (deltaY > 0 && maxOf(selStart, selEnd) >= text.length) return
        } else {
            if (deltaY < 0 && ic.getTextBeforeCursor(1, 0).isNullOrEmpty()) return
            if (deltaY > 0 && ic.getTextAfterCursor(1, 0).isNullOrEmpty()) return
        }

        sendDownUpKeyEvents(if (deltaY < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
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
        if (::flickView.isInitialized) flickView.hasComposingText = false
        if (::qwertyView.isInitialized) qwertyView.hasComposingText = false
        if (::candidateBar.isInitialized) candidateBar.submitCandidates(emptyList())
    }

    private fun isEnglishTextLayer(): Boolean =
        activeLayer == ActiveLayer.QWERTY_EN || activeLayer == ActiveLayer.FLICK_EN

    private fun toggleLanguageMode() {
        resetCommitHistoryChain()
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
        numberView.isVisible = activeLayer == ActiveLayer.NUMBER

        if (activeLayer == ActiveLayer.FLICK_JP) {
            flickView.mode = FlickKeyboardMode.JAPANESE
        } else if (activeLayer == ActiveLayer.FLICK_EN) {
            flickView.mode = FlickKeyboardMode.ENGLISH
        } else if (activeLayer == ActiveLayer.QWERTY_EN) {
            qwertyView.mode = QwertyMode.ENGLISH
        } else if (activeLayer == ActiveLayer.QWERTY_ROMAJI) {
            qwertyView.mode = QwertyMode.ROMAJI_JAPANESE
        } else if (activeLayer == ActiveLayer.SYMBOLS) {
            symbolView.refreshHistory()
        } else if (activeLayer == ActiveLayer.CLIPBOARD) {
            clipboardView.refresh()
        }
        if (::candidateBar.isInitialized && ::keyboardContainer.isInitialized) {
            updateHeightsForExpansion(candidateBar.isExpanded)
        }
    }

    private fun applyAllPreferences() {
        if (!::rootContainer.isInitialized) return
        val palette = resolveCurrentPalette()
        val font = KeyboardFontResolver.resolve(this, prefs.keyboardFont)
        rootContainer.setBackgroundColor(palette.background)
        imeShell.setBackgroundColor(palette.background)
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
            clipboardStore.recordingEnabled = !isTemporaryIncognito && !isIncognitoEditor(currentInputEditorInfo)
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

        numberView.setPalette(palette)
        numberView.setKeyboardFont(font)
        numberView.showKeyBorders = prefs.showKeyBorders

        val oneHanded = prefs.oneHandedMode
        val scale = prefs.oneHandedScale / 100f
        val shellLp = imeShell.layoutParams as FrameLayout.LayoutParams
        val widthPx = resources.displayMetrics.widthPixels
        val rawShellWidth = (widthPx * scale).toInt()
        val emptyWidth = (widthPx - rawShellWidth).coerceAtLeast(dp(40))
        val shellWidth = (widthPx - emptyWidth).coerceAtLeast(dp(180))
        val panelLp = oneHandedSidePanel.layoutParams as FrameLayout.LayoutParams

        when (oneHanded) {
            OneHandedMode.OFF -> {
                shellLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                shellLp.gravity = Gravity.BOTTOM
                oneHandedSidePanel.isVisible = false
            }
            OneHandedMode.LEFT -> {
                shellLp.width = shellWidth
                shellLp.gravity = Gravity.BOTTOM or Gravity.START
                oneHandedSidePanel.isVisible = true
                panelLp.width = emptyWidth
                panelLp.gravity = Gravity.BOTTOM or Gravity.END
                oneHandedSwitchSideBtn.setImageResource(R.drawable.ic_arrow_forward_24)
            }
            OneHandedMode.RIGHT -> {
                shellLp.width = shellWidth
                shellLp.gravity = Gravity.BOTTOM or Gravity.END
                oneHandedSidePanel.isVisible = true
                panelLp.width = emptyWidth
                panelLp.gravity = Gravity.BOTTOM or Gravity.START
                oneHandedSwitchSideBtn.setImageResource(R.drawable.ic_arrow_back_24)
            }
        }
        val iconTint = ColorStateList.valueOf(palette.toolbarIcon)
        oneHandedExitBtn.imageTintList = iconTint
        oneHandedSwitchSideBtn.imageTintList = iconTint
        oneHandedResizeIcon.imageTintList = iconTint
        oneHandedResizeLabel.setTextColor(palette.toolbarIcon)
        oneHandedResizeLabel.text = "${prefs.oneHandedScale}%"

        imeShell.layoutParams = shellLp
        oneHandedSidePanel.layoutParams = panelLp
        updateHeightsForExpansion(candidateBar.isExpanded)
    }

    private fun updateHeightsForExpansion(expanded: Boolean) {
        val kbdHeight = keyboardHeightPx()
        val barLp = candidateBar.layoutParams as LinearLayout.LayoutParams
        val kbdLp = keyboardContainer.layoutParams as LinearLayout.LayoutParams
        val useTwoRows = ::candidateBar.isInitialized && prefs.twoRowCandidates && candidateBar.hasCandidates
        val barBaseHeight = if (useTwoRows) dp(80) else dp(46)
        if (activeLayer == ActiveLayer.SYMBOLS || activeLayer == ActiveLayer.CLIPBOARD) {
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
        if (::oneHandedSidePanel.isInitialized && oneHandedSidePanel.isVisible) {
            val totalHeight = (if (candidateBar.isVisible) barLp.height else 0) +
                (if (keyboardContainer.isVisible) kbdLp.height else 0)
            val panelLp = oneHandedSidePanel.layoutParams as FrameLayout.LayoutParams
            if (panelLp.height != totalHeight) {
                panelLp.height = totalHeight
                oneHandedSidePanel.layoutParams = panelLp
            }
        }
    }

    private fun keyboardHeightPx(): Int {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val baseDp = if (isLandscape) 176 else 250
        val basePx = dp((baseDp * prefs.keyboardHeightScale / 100f).toInt())
        return if (prefs.oneHandedMode != OneHandedMode.OFF) {
            (basePx * (prefs.oneHandedScale / 100f)).toInt()
        } else {
            basePx
        }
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
                if ((activeLayer == ActiveLayer.GODAN || activeLayer == ActiveLayer.FLICK_JP) && editorSync.hasPreeditInEditor) {
                    mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
                } else {
                    performEditorBackspace()
                }
                performStepFeedback()
                mainHandler.postDelayed(this, 65L)
            }
        }
        deleteRepeatRunnable = runnable
        runnable.run()
    }

    private fun performKeyFeedback() {
        if (prefs.vibrationEnabled && ::rootContainer.isInitialized) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastHapticMs >= 16L) {
                lastHapticMs = now
                val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    HapticFeedbackConstants.KEYBOARD_PRESS
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
                rootContainer.performHapticFeedback(effect)
            }
        }
        if (prefs.keySoundEnabled) {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audio?.playSoundEffect(AudioManager.FX_KEY_CLICK, -1f)
        }
    }

    private fun performStepFeedback() {
        if (!prefs.vibrationEnabled || !::rootContainer.isInitialized) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHapticMs < 32L) return
        lastHapticMs = now
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        rootContainer.performHapticFeedback(effect)
    }

    private fun showInputMethodPicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun syncIncognitoState(info: EditorInfo? = currentInputEditorInfo) {
        val editorOrTempIncognito = isTemporaryIncognito || isIncognitoEditor(info)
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
        if (::numberView.isInitialized) numberView.cancelBackspaceRepeat()
    }

    private fun dismissDeleteDialog() {
        activeDeleteDialog?.let {
            if (it.isShowing) {
                runCatching { it.dismiss() }
            }
        }
        activeDeleteDialog = null
    }

    private fun confirmDeleteLearnedCandidate(item: MozcCandidateItem) {
        if (!::rootContainer.isInitialized) return
        val token = rootContainer.windowToken ?: return
        dismissDeleteDialog()
        val dialog = AlertDialog.Builder(this)
            .setMessage(getString(R.string.candidate_delete_confirm, item.value))
            .setPositiveButton(android.R.string.ok) { _, _ ->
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
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnDismissListener {
            if (activeDeleteDialog === dialog) {
                activeDeleteDialog = null
            }
        }
        dialog.window?.let { win ->
            val attrs = win.attributes
            attrs.token = token
            attrs.type = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            win.attributes = attrs
        }
        activeDeleteDialog = dialog
        dialog.show()
    }

    private fun currentEnglishTrailingWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        return EnglishWordPredictor.extractTrailingWord(before)
    }

    private fun shouldAppendSpaceAfterEnglishPrediction(info: EditorInfo?): Boolean {
        if (info == null) return true
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS &&
            variation != InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun updateEnglishPredictions() {
        if (!::candidateBar.isInitialized || !::englishPredictor.isInitialized) return
        if (!isEnglishTextLayer()) {
            candidateBar.submitCandidates(emptyList())
            return
        }
        val ic = currentInputConnection ?: return
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        if (after.isNotEmpty() && after[0].isLetter()) {
            candidateBar.submitCandidates(emptyList())
            return
        }
        val prefix = currentEnglishTrailingWord()
        if (prefix.isEmpty()) {
            candidateBar.submitCandidates(prependOtpCandidateIfAvailable(emptyList()), focusedIndex = -1)
            return
        }
        val useHistory = prefs.learningEnabled && !isTemporaryIncognito && !isIncognitoEditor(currentInputEditorInfo)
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
        candidateBar.submitCandidates(prependOtpCandidateIfAvailable(items), focusedIndex = -1)
    }

    private fun prependOtpCandidateIfAvailable(items: List<MozcCandidateItem>): List<MozcCandidateItem> {
        if (!prefs.otpAutoFillEnabled || editorSync.hasPreeditInEditor) return items
        val entry = OtpNotificationStore.current() ?: return items
        val otpItem = MozcCandidateItem(
            id = -3000,
            value = entry.code,
            description = "認証コード",
            isOtpCandidate = true,
        )
        return listOf(otpItem) + items
    }

    private fun commitOtpCandidate(code: String) {
        commitLiteralText(code)
        OtpNotificationStore.consume()
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }
    }

    private fun commitEnglishPrediction(word: String) {
        val ic = currentInputConnection ?: return
        val prefix = currentEnglishTrailingWord()
        val appendSpace = shouldAppendSpaceAfterEnglishPrediction(currentInputEditorInfo)
        val output = if (appendSpace) "$word " else word

        ic.beginBatchEdit()
        try {
            if (prefix.isNotEmpty()) {
                ic.deleteSurroundingText(prefix.length, 0)
                editorSync.recordLiteralBackspace(prefix.length)
            }
            ic.commitText(output, 1)
            editorSync.recordLiteralCommit(output.length)
        } finally {
            ic.endBatchEdit()
        }
        if (prefs.learningEnabled && !isIncognitoEditor(currentInputEditorInfo)) {
            englishPredictor.recordUsage(word)
        }
        if (::candidateBar.isInitialized) {
            candidateBar.submitCandidates(emptyList())
        }
    }

    private fun resetCommitHistoryChain() {
        prevCommittedToken = ""
        lastCommittedToken = ""
    }

    private fun recordCommittedToken(token: String) {
        if (token.isEmpty()) return
        val last = token.last()
        if (last == '。' || last == '！' || last == '？' || last == '!' || last == '?' ||
            last == '、' || last == '\n' || last == '\r' || last == ' ' || last == '　'
        ) {
            resetCommitHistoryChain()
            return
        }
        if (::nextWordHistory.isInitialized &&
            prefs.learningEnabled &&
            !isIncognitoEditor(currentInputEditorInfo) &&
            isJapaneseMode
        ) {
            nextWordHistory.recordTransition(prevCommittedToken, lastCommittedToken, token)
        }
        prevCommittedToken = lastCommittedToken
        lastCommittedToken = token
    }

    private fun precedingTextIfStartingComposition(): String =
        if (editorSync.hasPreeditInEditor) "" else currentPrecedingText()

    private fun currentPrecedingText(): String =
        currentInputConnection?.getTextBeforeCursor(32, 0)?.toString().orEmpty()

    private fun isIncognitoEditor(info: EditorInfo?): Boolean {
        if (isTemporaryIncognito) return true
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
