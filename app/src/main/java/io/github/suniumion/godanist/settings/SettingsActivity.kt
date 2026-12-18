package io.github.suniumion.godanist.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.ime.GodanistImeService
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.prediction.EnglishWordPredictor
import io.github.suniumion.godanist.keyboard.symbol.SymbolHistoryStore
import io.github.suniumion.godanist.mozc.MozcDataInitializer
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryStore
import io.github.suniumion.godanist.otp.OtpNotificationListenerService
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: PreferencesRepository
    private lateinit var userDictStore: UserDictionaryStore
    private lateinit var mozc: MozcSessionManager

    private lateinit var setupCard: MaterialCardView
    private lateinit var setupTitle: TextView
    private lateinit var setupSummary: TextView
    private lateinit var setupButton: MaterialButton

    private lateinit var keyboardAppearanceSummary: TextView
    private lateinit var punctuationStyleSummary: TextView
    private lateinit var symbolSlashStyleSummary: TextView
    private lateinit var otpPermissionSummary: TextView
    private lateinit var clipboardRetentionSummary: TextView

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            val clipboardStore = ClipboardHistoryStore(
                getSharedPreferences(ClipboardHistoryStore.PREFS_NAME, MODE_PRIVATE),
            )
            val json = GodanistBackupManager.exportJson(prefs, userDictStore, clipboardStore)
            val stream = contentResolver.openOutputStream(uri)
                ?: run {
                    Log.w(TAG, "Failed to open output stream for backup export")
                    return@runCatching false
                }
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            }
            true
        }.onFailure {
            Log.w(TAG, "Failed to export backup", it)
        }.getOrDefault(false)
        Toast.makeText(
            this,
            if (ok) R.string.settings_backup_exported else R.string.settings_backup_export_failed,
            Toast.LENGTH_SHORT,
        ).show()
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val clipboardStore = ClipboardHistoryStore(
            getSharedPreferences(ClipboardHistoryStore.PREFS_NAME, MODE_PRIVATE),
        )
        val ok = runCatching {
            val stream = contentResolver.openInputStream(uri)
                ?: run {
                    Log.w(TAG, "Failed to open input stream for backup import")
                    return@runCatching false
                }
            val raw = stream.bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            GodanistBackupManager.importJson(raw, prefs, userDictStore, clipboardStore)
        }.onFailure {
            Log.w(TAG, "Failed to import backup", it)
        }.getOrDefault(false)
        if (ok) {
            prefs.clipboardRetention.applyTo(clipboardStore)
            if (prefs.clipboardRetention == ClipboardRetention.OFF) {
                clipboardStore.clearUnpinned()
            } else {
                clipboardStore.pruneExpired()
            }
            userDictStore.syncMozcDb()
            mozc.reloadUserDictionary()
            refreshDynamicStates()
        }
        Toast.makeText(
            this,
            if (ok) R.string.settings_backup_imported else R.string.settings_backup_import_failed,
            Toast.LENGTH_SHORT,
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        prefs = PreferencesRepository(this)
        userDictStore = UserDictionaryStore(
            MozcDataInitializer.userDictionaryFile(this),
            isMasterEnabled = { prefs.userDictionaryEnabled },
        )
        mozc = MozcSessionManager.getInstance(this).apply { initializeAsync() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsUi.resolveColor(this@SettingsActivity, MaterialR.attr.colorSurface))
        }

        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.settings_title)
        }
        root.addView(
            toolbar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val (scroll, list) = SettingsUi.buildScrollContainer(this)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        buildSetupCard(list)
        buildKeyboardAndAppearanceSection(list)
        buildOperationSection(list)
        buildAssistSection(list)
        buildDictionarySection(list)
        buildBackupSection(list)
        buildAboutSection(list)

        setContentView(root)
        refreshDynamicStates()
    }

    override fun onResume() {
        super.onResume()
        refreshDynamicStates()
    }

    override fun onDestroy() {
        mozc.syncData()
        super.onDestroy()
    }

    private fun buildSetupCard(container: LinearLayout) {
        val card = MaterialCardView(this).apply {
            radius = SettingsUi.dp(this@SettingsActivity, 16).toFloat()
            cardElevation = 0f
            strokeWidth = SettingsUi.dp(this@SettingsActivity, 1)
            strokeColor = SettingsUi.resolveColor(this@SettingsActivity, MaterialR.attr.colorOutlineVariant)
            setCardBackgroundColor(SettingsUi.resolveColor(this@SettingsActivity, MaterialR.attr.colorSurfaceContainerLow))
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = SettingsUi.dp(this@SettingsActivity, 16)
            setPadding(p, p, p, p)
        }
        setupTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(SettingsUi.resolveColor(this@SettingsActivity, MaterialR.attr.colorOnSurface))
        }
        setupSummary = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(SettingsUi.resolveColor(this@SettingsActivity, MaterialR.attr.colorOnSurfaceVariant))
        }
        setupButton = MaterialButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = SettingsUi.dp(this@SettingsActivity, 10)
            }
        }
        inner.addView(setupTitle)
        inner.addView(setupSummary)
        inner.addView(setupButton)
        card.addView(inner)

        setupCard = card
        val m = SettingsUi.dp(this, 16)
        container.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                setMargins(m, SettingsUi.dp(this@SettingsActivity, 8), m, SettingsUi.dp(this@SettingsActivity, 8))
            },
        )
    }

    private fun buildKeyboardAndAppearanceSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_languages))

        val (_, summaryView) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_appearance_page_title),
            summary = "",
        ) {
            startActivity(Intent(this, KeyboardAppearanceActivity::class.java))
        }
        keyboardAppearanceSummary = summaryView

        val tryInputLayout = TextInputLayout(
            this,
            null,
            MaterialR.attr.textInputOutlinedStyle,
        ).apply {
            hint = getString(R.string.settings_try_typing_hint)
            val r = SettingsUi.dp(this@SettingsActivity, 16).toFloat()
            setBoxCornerRadii(r, r, r, r)
        }
        val tryInput = TextInputEditText(tryInputLayout.context)
        tryInputLayout.addView(tryInput)
        val m = SettingsUi.dp(this, 16)
        container.addView(
            tryInputLayout,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                setMargins(m, SettingsUi.dp(this@SettingsActivity, 10), m, SettingsUi.dp(this@SettingsActivity, 4))
            },
        )
    }

    private fun buildOperationSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_operation))

        SettingsUi.addSliderRow(
            container,
            title = getString(R.string.settings_flick_sensitivity_title),
            min = 60,
            max = 170,
            initial = prefs.flickSensitivity,
            formatValue = { "$it%" },
        ) { prefs.flickSensitivity = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_popup_title),
            initialChecked = prefs.showPopup,
        ) { prefs.showPopup = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_vibration_title),
            initialChecked = prefs.vibrationEnabled,
        ) { prefs.vibrationEnabled = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_sound_title),
            initialChecked = prefs.keySoundEnabled,
        ) { prefs.keySoundEnabled = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_half_space_title),
            initialChecked = prefs.useHalfWidthSpace,
        ) { prefs.useHalfWidthSpace = it }

        val (_, punctSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_punctuation_style_title),
            summary = "",
        ) {
            showPunctuationStyleDialog()
        }
        punctuationStyleSummary = punctSum

        val (_, slashSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_symbol_slash_style_title),
            summary = "",
        ) {
            showSymbolSlashStyleDialog()
        }
        symbolSlashStyleSummary = slashSum
    }

    private fun showPunctuationStyleDialog() {
        val options = PunctuationStyle.entries
        val labels = options.map(::punctuationStyleLabel).toTypedArray()
        val checked = options.indexOf(prefs.punctuationStyle).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_punctuation_style_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.punctuationStyle = options[which]
                refreshDynamicStates()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSymbolSlashStyleDialog() {
        val options = SymbolSlashStyle.entries
        val labels = options.map(::symbolSlashStyleLabel).toTypedArray()
        val checked = options.indexOf(prefs.symbolSlashStyle).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_symbol_slash_style_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.symbolSlashStyle = options[which]
                refreshDynamicStates()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun punctuationStyleLabel(style: PunctuationStyle): String = when (style) {
        PunctuationStyle.TOUTEN_KUTEN -> getString(R.string.settings_punctuation_touten_kuten)
        PunctuationStyle.TOUTEN_PERIOD -> getString(R.string.settings_punctuation_touten_period)
        PunctuationStyle.COMMA_KUTEN -> getString(R.string.settings_punctuation_comma_kuten)
        PunctuationStyle.COMMA_PERIOD -> getString(R.string.settings_punctuation_comma_period)
    }

    private fun symbolSlashStyleLabel(style: SymbolSlashStyle): String = when (style) {
        SymbolSlashStyle.MIDDLE_DOT -> getString(R.string.settings_symbol_middle_dot)
        SymbolSlashStyle.SLASH -> getString(R.string.settings_symbol_slash)
    }

    private fun buildAssistSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_assist))

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_otp_autofill_title),
            initialChecked = prefs.otpAutoFillEnabled,
        ) { enabled ->
            prefs.otpAutoFillEnabled = enabled
        }

        val (_, otpPermSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_otp_permission_title),
            summary = "",
        ) {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        otpPermissionSummary = otpPermSum

        val (_, retentionSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_clipboard_retention_title),
            summary = "",
        ) {
            showClipboardRetentionDialog()
        }
        clipboardRetentionSummary = retentionSum
    }

    private fun showClipboardRetentionDialog() {
        val options = ClipboardRetention.entries
        val labels = options.map { clipboardRetentionLabel(it) }.toTypedArray()
        val checked = options.indexOf(prefs.clipboardRetention).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_clipboard_retention_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val selected = options[which]
                prefs.clipboardRetention = selected
                ClipboardHistoryStore(
                    getSharedPreferences(ClipboardHistoryStore.PREFS_NAME, MODE_PRIVATE),
                ).apply {
                    selected.applyTo(this)
                    if (selected == ClipboardRetention.OFF) {
                        clearUnpinned()
                    } else {
                        pruneExpired()
                    }
                }
                refreshClipboardRetentionSummary()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun clipboardRetentionLabel(retention: ClipboardRetention): String = when (retention) {
        ClipboardRetention.OFF -> getString(R.string.settings_clipboard_retention_off)
        ClipboardRetention.ONE_HOUR -> getString(R.string.settings_clipboard_retention_1h)
        ClipboardRetention.THREE_HOURS -> getString(R.string.settings_clipboard_retention_3h)
        ClipboardRetention.TWENTY_FOUR_HOURS -> getString(R.string.settings_clipboard_retention_24h)
        ClipboardRetention.THREE_DAYS -> getString(R.string.settings_clipboard_retention_3d)
        ClipboardRetention.SEVEN_DAYS -> getString(R.string.settings_clipboard_retention_7d)
        ClipboardRetention.UNTIL_REBOOT -> getString(R.string.settings_clipboard_retention_reboot)
        ClipboardRetention.UNLIMITED -> getString(R.string.settings_clipboard_retention_unlimited)
    }

    private fun refreshClipboardRetentionSummary() {
        clipboardRetentionSummary.text = if (prefs.clipboardRetention == ClipboardRetention.OFF) {
            getString(R.string.settings_clipboard_retention_off_summary)
        } else {
            getString(
                R.string.settings_clipboard_retention_summary_format,
                clipboardRetentionLabel(prefs.clipboardRetention),
            )
        }
    }

    private fun buildDictionarySection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_dictionary))

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_user_dict_enable_title),
            initialChecked = prefs.userDictionaryEnabled,
        ) { enabled ->
            prefs.userDictionaryEnabled = enabled
            userDictStore.syncMozcDb()
            mozc.reloadUserDictionary()
        }

        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_user_dict_manage_title),
            summary = getString(R.string.settings_user_dict_manage_summary),
        ) {
            startActivity(Intent(this, UserDictionaryActivity::class.java))
        }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_learning_enable_title),
            summary = getString(R.string.settings_learning_enable_summary),
            initialChecked = prefs.learningEnabled,
        ) { enabled ->
            prefs.learningEnabled = enabled
            if (!enabled) {
                mozc.updateConfig(incognitoMode = true)
            }
        }

        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_learning_clear_title),
            summary = getString(R.string.settings_learning_clear_summary),
        ) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.settings_learning_clear_confirm)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val appCtx = applicationContext
                    NextWordHistoryStore.getInstance(appCtx).clear()
                    appCtx.getSharedPreferences(EnglishWordPredictor.PREFS_NAME, MODE_PRIVATE)
                        .edit().clear().apply()
                    appCtx.getSharedPreferences(SymbolHistoryStore.PREFS_NAME, MODE_PRIVATE)
                        .edit().clear().apply()
                    prefs.learningClearedAt = System.currentTimeMillis()
                    mozc.clearLearningHistory {
                        Toast.makeText(appCtx, R.string.settings_learning_cleared, Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun buildBackupSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_backup))

        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_backup_export_title),
            summary = getString(R.string.settings_backup_export_summary),
        ) {
            val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exportBackupLauncher.launch("godanist-backup-$stamp.json")
        }

        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_backup_import_title),
            summary = getString(R.string.settings_backup_import_summary),
        ) {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }

    private fun buildAboutSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_about))
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "-"
        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_version_title),
            summary = versionName,
        ) {}
        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_licenses_title),
            summary = getString(R.string.settings_licenses_summary),
        ) {
            showLicensesDialog()
        }
    }

    private fun refreshDynamicStates() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val targetComponent = ComponentName(this, GodanistImeService::class.java)
        val enabled = imm?.enabledInputMethodList?.any { it.component == targetComponent } == true
        val currentId = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val selected = currentId == targetComponent.flattenToShortString() ||
            currentId == targetComponent.flattenToString()

        if (!enabled) {
            setupCard.isVisible = true
            setupTitle.setText(R.string.settings_setup_enable_title)
            setupSummary.setText(R.string.settings_setup_enable_summary)
            setupButton.isVisible = true
            setupButton.setText(R.string.settings_setup_enable_button)
            setupButton.setOnClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            }
        } else if (!selected) {
            setupCard.isVisible = true
            setupTitle.setText(R.string.settings_setup_select_title)
            setupSummary.setText(R.string.settings_setup_select_summary)
            setupButton.isVisible = true
            setupButton.setText(R.string.settings_setup_select_button)
            setupButton.setOnClickListener { imm?.showInputMethodPicker() }
        } else {
            setupCard.isVisible = true
            setupTitle.setText(R.string.settings_setup_ready)
            setupSummary.text = ""
            setupButton.isVisible = false
        }

        val jpLabel = when (prefs.japaneseKeyboard) {
            JapaneseKeyboardMode.GODAN -> getString(R.string.settings_jp_godan)
            JapaneseKeyboardMode.JAPANESE_FLICK -> getString(R.string.settings_jp_flick)
            JapaneseKeyboardMode.ROMAJI_QWERTY -> getString(R.string.settings_jp_romaji)
        }
        val enLabel = when (prefs.englishKeyboard) {
            EnglishKeyboardMode.QWERTY -> getString(R.string.settings_en_qwerty)
            EnglishKeyboardMode.FLICK_12KEY -> getString(R.string.settings_en_flick)
        }
        val themeLabel = when (prefs.themeMode) {
            ThemeMode.DYNAMIC -> getString(R.string.settings_theme_dynamic)
            ThemeMode.SYSTEM -> getString(R.string.settings_theme_system)
            ThemeMode.LIGHT -> getString(R.string.settings_theme_light)
            ThemeMode.DARK -> getString(R.string.settings_theme_dark)
        }
        val fontLabel = when (prefs.keyboardFont) {
            KeyboardFont.SYSTEM -> getString(R.string.settings_font_system)
            KeyboardFont.INTER -> getString(R.string.settings_font_inter)
        }
        keyboardAppearanceSummary.text = "$jpLabel / $enLabel ・ $themeLabel ・ $fontLabel"
        punctuationStyleSummary.text = punctuationStyleLabel(prefs.punctuationStyle)
        symbolSlashStyleSummary.text = symbolSlashStyleLabel(prefs.symbolSlashStyle)
        otpPermissionSummary.text = getString(
            if (OtpNotificationListenerService.isNotificationAccessEnabled(this)) {
                R.string.settings_otp_permission_granted
            } else {
                R.string.settings_otp_permission_missing
            },
        )
        refreshClipboardRetentionSummary()
    }

    private fun showLicensesDialog() {
        val mozcCredits = runCatching {
            assets.open("licenses/mozc_credits.html").bufferedReader().use { it.readText() }
        }.onFailure {
            Log.w(TAG, "Failed to load mozc_credits.html asset", it)
        }.getOrDefault("")
        val html = """
            <html><body style="font-family:sans-serif;padding:12px;">
            <h3>Godanist</h3>
            <p>MIT License &copy; 2026 sunium_ion</p>
            <h3>SudachiDict (mozcdic-ut-sudachidict)</h3>
            <p>Apache License, Version 2.0 &mdash; Works Applications / UTUMI Hirosi</p>
            <h3>Protocol Buffers (protobuf-javalite) &amp; AndroidX</h3>
            <p>BSD-3-Clause / Apache License, Version 2.0</p>
            <h3>Inter Font</h3>
            <p>SIL Open Font License 1.1 &mdash; Rasmus Andersson</p>
            <h3>libphonenumber</h3>
            <p>Apache License, Version 2.0 &mdash; Google</p>
            <h3>autolink-java</h3>
            <p>MIT License &mdash; Robin Stocker</p>
            <hr/>
            $mozcCredits
            </body></html>
        """.trimIndent()
        val webView = WebView(this).apply {
            loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_licenses_title)
            .setView(webView)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener {
                webView.stopLoading()
                webView.destroy()
            }
            .show()
    }

    companion object {
        private const val TAG = "SettingsActivity"
    }
}
