package io.github.suniumion.godanist.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.godan.GodanKeyboardView
import io.github.suniumion.godanist.godan.GodanLayoutStyle
import io.github.suniumion.godanist.ime.GodanistImeService
import io.github.suniumion.godanist.keyboard.FlickKeyboardMode
import io.github.suniumion.godanist.keyboard.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyMode
import io.github.suniumion.godanist.mozc.MozcDataInitializer
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.NextWordHistoryStore
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryStore
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: PreferencesRepository
    private lateinit var userDictStore: UserDictionaryStore
    private lateinit var mozc: MozcSessionManager

    private lateinit var setupCard: MaterialCardView
    private lateinit var setupTitle: TextView
    private lateinit var setupSummary: TextView
    private lateinit var setupButton: MaterialButton

    private lateinit var jpCarouselAdapter: PreviewCarouselAdapter<JapaneseKeyboardMode>
    private lateinit var enCarouselAdapter: PreviewCarouselAdapter<EnglishKeyboardMode>
    private lateinit var variantRow: View
    private lateinit var variantSummary: TextView
    private lateinit var themeSummary: TextView
    private lateinit var fontSummary: TextView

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
        buildLanguageSection(list)
        buildThemeSection(list)
        buildAppearanceSection(list)
        buildOperationSection(list)
        buildDictionarySection(list)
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

    private fun buildLanguageSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_languages))

        val options = listOf(
            JapaneseKeyboardMode.GODAN to getString(R.string.settings_jp_godan),
            JapaneseKeyboardMode.JAPANESE_FLICK to getString(R.string.settings_jp_flick),
            JapaneseKeyboardMode.ROMAJI_QWERTY to getString(R.string.settings_jp_romaji),
        )
        val screenWidth = resources.displayMetrics.widthPixels
        val cardWidth = (screenWidth * 0.84f).toInt()
        val peekPadding = ((screenWidth - cardWidth) / 2).coerceAtLeast(SettingsUi.dp(this, 12))

        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        val snapHelper = PagerSnapHelper()
        val rv = RecyclerView(this).apply {
            this.layoutManager = layoutManager
            clipToPadding = false
            setPadding(peekPadding, SettingsUi.dp(context, 4), peekPadding, SettingsUi.dp(context, 4))
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }

        jpCarouselAdapter = PreviewCarouselAdapter(options, prefs.japaneseKeyboard, cardWidth) { selected ->
            prefs.japaneseKeyboard = selected
            refreshDynamicStates()
        }
        rv.adapter = jpCarouselAdapter
        snapHelper.attachToRecyclerView(rv)
        container.addView(rv)

        val (vRow, vSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_godan_variant_title),
            summary = "",
        ) {
            showGodanVariantDialog()
        }
        variantRow = vRow
        variantSummary = vSum

        SettingsUi.addSectionHeader(container, getString(R.string.settings_en_keyboard_title))
        val enOptions = listOf(
            EnglishKeyboardMode.QWERTY to getString(R.string.settings_en_qwerty),
            EnglishKeyboardMode.FLICK_12KEY to getString(R.string.settings_en_flick),
        )
        val enRv = RecyclerView(this).apply {
            this.layoutManager = LinearLayoutManager(this@SettingsActivity, LinearLayoutManager.HORIZONTAL, false)
            clipToPadding = false
            setPadding(peekPadding, SettingsUi.dp(context, 4), peekPadding, SettingsUi.dp(context, 4))
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }
        enCarouselAdapter = PreviewCarouselAdapter(enOptions, prefs.englishKeyboard, cardWidth) { selected ->
            prefs.englishKeyboard = selected
            refreshDynamicStates()
        }
        enRv.adapter = enCarouselAdapter
        PagerSnapHelper().attachToRecyclerView(enRv)
        container.addView(enRv)

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_number_row_title),
            initialChecked = prefs.showQwertyNumberRow,
        ) { prefs.showQwertyNumberRow = it }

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

    private fun buildThemeSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_theme))

        val (_, tSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_theme_title),
            summary = "",
        ) {
            showThemeDialog()
        }
        themeSummary = tSum
    }

    private fun buildAppearanceSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_appearance))

        val (_, fSum) = SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_font_title),
            summary = "",
        ) {
            showFontDialog()
        }
        fontSummary = fSum

        SettingsUi.addSliderRow(
            container,
            title = getString(R.string.settings_height_title),
            min = 85,
            max = 120,
            initial = prefs.keyboardHeightScale,
            formatValue = { "$it%" },
        ) { prefs.keyboardHeightScale = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_key_borders_title),
            initialChecked = prefs.showKeyBorders,
        ) { prefs.showKeyBorders = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_two_row_candidates_title),
            initialChecked = prefs.twoRowCandidates,
        ) { prefs.twoRowCandidates = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_flick_guide_title),
            initialChecked = prefs.showFlickGuide,
        ) { prefs.showFlickGuide = it }

        SettingsUi.addSwitchRow(
            container,
            title = getString(R.string.settings_popup_title),
            initialChecked = prefs.showPopup,
        ) { prefs.showPopup = it }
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
            mozc.updateConfig(incognitoMode = !enabled)
        }

        SettingsUi.addActionRow(
            container,
            title = getString(R.string.settings_learning_clear_title),
            summary = getString(R.string.settings_learning_clear_summary),
        ) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.settings_learning_clear_confirm)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    NextWordHistoryStore.getInstance(this).clear()
                    mozc.clearLearningHistory {
                        Toast.makeText(this, R.string.settings_learning_cleared, Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun buildAboutSection(container: LinearLayout) {
        SettingsUi.addSectionHeader(container, getString(R.string.settings_section_about))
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
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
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

        jpCarouselAdapter.updateSelection(prefs.japaneseKeyboard)
        enCarouselAdapter.updateSelection(prefs.englishKeyboard)
        variantRow.isVisible = prefs.japaneseKeyboard == JapaneseKeyboardMode.GODAN
        variantSummary.text = getString(
            if (prefs.godanLayoutStyle == GodanLayoutStyle.ORIGINAL) {
                R.string.settings_godan_variant_original
            } else {
                R.string.settings_godan_variant_plus
            },
        )
        themeSummary.text = when (prefs.themeMode) {
            ThemeMode.DYNAMIC -> getString(R.string.settings_theme_dynamic)
            ThemeMode.SYSTEM -> getString(R.string.settings_theme_system)
            ThemeMode.LIGHT -> getString(R.string.settings_theme_light)
            ThemeMode.DARK -> getString(R.string.settings_theme_dark)
        }
        fontSummary.text = when (prefs.keyboardFont) {
            KeyboardFont.SYSTEM -> getString(R.string.settings_font_system)
            KeyboardFont.INTER -> getString(R.string.settings_font_inter)
        }
    }

    private fun showGodanVariantDialog() {
        val items = arrayOf(
            getString(R.string.settings_godan_variant_plus),
            getString(R.string.settings_godan_variant_original),
        )
        val checked = if (prefs.godanLayoutStyle == GodanLayoutStyle.ORIGINAL) 1 else 0
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_godan_variant_title)
            .setSingleChoiceItems(items, checked) { dialog, which ->
                prefs.godanLayoutStyle = if (which == 1) GodanLayoutStyle.ORIGINAL else GodanLayoutStyle.PLUS
                refreshDynamicStates()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showThemeDialog() {
        val modes = listOf(ThemeMode.DYNAMIC, ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
        val labels = arrayOf(
            getString(R.string.settings_theme_dynamic),
            getString(R.string.settings_theme_system),
            getString(R.string.settings_theme_light),
            getString(R.string.settings_theme_dark),
        )
        val checked = modes.indexOf(prefs.themeMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_theme_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.themeMode = modes[which]
                refreshDynamicStates()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showFontDialog() {
        val fonts = listOf(KeyboardFont.INTER, KeyboardFont.SYSTEM)
        val labels = arrayOf(
            getString(R.string.settings_font_inter),
            getString(R.string.settings_font_system),
        )
        val checked = fonts.indexOf(prefs.keyboardFont).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_font_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.keyboardFont = fonts[which]
                refreshDynamicStates()
                jpCarouselAdapter.notifyDataSetChanged()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showUserDictionaryDialog() {
        val entries = userDictStore.loadEntries().toMutableList()
        val labels = if (entries.isEmpty()) {
            arrayOf(getString(R.string.user_dict_empty))
        } else {
            entries.map { "${it.reading}  →  ${it.word} (${it.pos.name})" }.toTypedArray()
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.user_dict_title)
            .setItems(labels) { _, which ->
                if (entries.isNotEmpty() && which in entries.indices) {
                    val item = entries[which]
                    MaterialAlertDialogBuilder(this)
                        .setMessage("${item.reading} → ${item.word}")
                        .setPositiveButton(android.R.string.ok, null)
                        .setNegativeButton(android.R.string.cut) { _, _ ->
                            userDictStore.deleteAt(which)
                            mozc.reloadUserDictionary()
                            showUserDictionaryDialog()
                        }
                        .show()
                }
            }
            .setPositiveButton(R.string.user_dict_add) { _, _ ->
                showAddUserDictEntryDialog()
            }
            .setNeutralButton(R.string.user_dict_import) { _, _ ->
                showImportExportTsvDialog()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAddUserDictEntryDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = SettingsUi.dp(this@SettingsActivity, 16)
            setPadding(p, p, p, p)
        }
        val readingEt = EditText(this).apply { hint = getString(R.string.user_dict_reading) }
        val wordEt = EditText(this).apply { hint = getString(R.string.user_dict_word) }
        val posOptions = listOf(PosType.NOUN, PosType.PERSONAL_NAME, PosType.PLACE_NAME, PosType.ABBREVIATION, PosType.SUGGESTION_ONLY)
        val posSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                posOptions.map { it.name },
            )
        }
        box.addView(readingEt)
        box.addView(wordEt)
        box.addView(posSpinner)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.user_dict_add)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val r = readingEt.text.toString().trim()
                val w = wordEt.text.toString().trim()
                if (r.isNotEmpty() && w.isNotEmpty()) {
                    userDictStore.addOrUpdate(UserDictionaryItem(r, w, posOptions[posSpinner.selectedItemPosition]))
                    mozc.reloadUserDictionary()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showImportExportTsvDialog() {
        val tsvInput = EditText(this).apply {
            minLines = 5
            hint = "reading\tword\tNOUN"
            setText(userDictStore.exportTsv())
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("${getString(R.string.user_dict_import)} / ${getString(R.string.user_dict_export)}")
            .setView(tsvInput)
            .setPositiveButton(R.string.user_dict_import) { _, _ ->
                userDictStore.importTsv(tsvInput.text.toString())
                mozc.reloadUserDictionary()
            }
            .setNeutralButton(android.R.string.copy) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Godanist User Dictionary TSV", tsvInput.text.toString()))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showLicensesDialog() {
        val mozcCredits = runCatching {
            assets.open("licenses/mozc_credits.html").bufferedReader().use { it.readText() }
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
            .show()
    }

    private inner class PreviewCarouselAdapter<T>(
        private val options: List<Pair<T, String>>,
        private var selected: T,
        private val cardWidthPx: Int,
        private val onSelect: (T) -> Unit,
    ) : RecyclerView.Adapter<PreviewCarouselAdapter<T>.Holder>() {

        inner class Holder(
            val card: MaterialCardView,
            val titleView: TextView,
            val badgeView: TextView,
            val previewContainer: FrameLayout,
        ) : RecyclerView.ViewHolder(card)

        fun updateSelection(next: T) {
            selected = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = options.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val margin = SettingsUi.dp(ctx, 6)
            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(cardWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = margin
                    marginEnd = margin
                }
                radius = SettingsUi.dp(ctx, 16).toFloat()
                cardElevation = 0f
                isClickable = true
                isFocusable = true
            }
            val inner = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = SettingsUi.dp(ctx, 12)
                setPadding(p, p, p, p)
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = SettingsUi.dp(ctx, 8) }
            }
            val titleView = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val badgeView = TextView(ctx).apply {
                text = ctx.getString(R.string.settings_selected_badge)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                val h = SettingsUi.dp(ctx, 8)
                val v = SettingsUi.dp(ctx, 3)
                setPadding(h, v, h, v)
                background = GradientDrawable().apply {
                    cornerRadius = SettingsUi.dp(ctx, 999).toFloat()
                    setColor(SettingsUi.resolveColor(ctx, AppCompatR.attr.colorPrimary))
                }
                setTextColor(SettingsUi.resolveColor(ctx, MaterialR.attr.colorOnPrimary))
            }
            header.addView(titleView)
            header.addView(badgeView)

            val previewContainer = ScaledPreviewContainer(ctx).apply {
                clipChildren = true
                clipToPadding = true
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, SettingsUi.dp(ctx, 10).toFloat())
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            inner.addView(header)
            inner.addView(previewContainer)
            card.addView(inner)
            return Holder(card, titleView, badgeView, previewContainer)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (mode, label) = options[position]
            val isSelected = mode == selected
            val ctx = holder.card.context

            holder.titleView.text = label
            holder.titleView.setTextColor(
                SettingsUi.resolveColor(
                    ctx,
                    if (isSelected) AppCompatR.attr.colorPrimary else MaterialR.attr.colorOnSurface,
                ),
            )
            holder.badgeView.isVisible = isSelected
            holder.card.strokeWidth = SettingsUi.dp(ctx, if (isSelected) 2 else 1)
            holder.card.strokeColor = SettingsUi.resolveColor(
                ctx,
                if (isSelected) AppCompatR.attr.colorPrimary else MaterialR.attr.colorOutlineVariant,
            )

            val sysDark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val palette = when (prefs.themeMode) {
                ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(ctx, sysDark)
                ThemeMode.LIGHT -> GboardDefaultPalette.light
                ThemeMode.DARK -> GboardDefaultPalette.dark
                ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
            }

            val font = KeyboardFontResolver.resolve(ctx, prefs.keyboardFont)
            val fullW = ctx.resources.displayMetrics.widthPixels
            val fullH = SettingsUi.dp(ctx, (242 * prefs.keyboardHeightScale / 100f).toInt())
            val preview: View = when (mode) {
                JapaneseKeyboardMode.GODAN -> GodanKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    layoutStyle = prefs.godanLayoutStyle
                    showDirectionalHints = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.JAPANESE_FLICK -> FlickKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = FlickKeyboardMode.JAPANESE
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.ROMAJI_QWERTY -> QwertyKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = QwertyMode.ROMAJI_JAPANESE
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    isEnabled = false
                }
                EnglishKeyboardMode.FLICK_12KEY -> FlickKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = FlickKeyboardMode.ENGLISH
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                EnglishKeyboardMode.QWERTY -> QwertyKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = QwertyMode.ENGLISH
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    isEnabled = false
                }
                else -> QwertyKeyboardView(ctx)
            }
            (holder.previewContainer as ScaledPreviewContainer).setTargetKeyboard(preview, fullW, fullH)
            holder.card.setOnClickListener {
                if (mode != selected) onSelect(mode)
            }
        }
    }

    private class ScaledPreviewContainer(context: Context) : FrameLayout(context) {
        private var targetW: Int = 1080
        private var targetH: Int = 700

        fun setTargetKeyboard(view: View, fullWidthPx: Int, fullHeightPx: Int) {
            removeAllViews()
            targetW = fullWidthPx.coerceAtLeast(1)
            targetH = fullHeightPx.coerceAtLeast(1)
            addView(view, LayoutParams(targetW, targetH))
            requestLayout()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val availW = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
            val scale = availW.toFloat() / targetW.toFloat()
            val scaledH = (targetH * scale).toInt().coerceAtLeast(1)
            val childWSpec = MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY)
            val childHSpec = MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) {
                getChildAt(i).measure(childWSpec, childHSpec)
            }
            setMeasuredDimension(availW, scaledH)
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val availW = (right - left).coerceAtLeast(1)
            val scale = availW.toFloat() / targetW.toFloat()
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.layout(0, 0, targetW, targetH)
                child.pivotX = 0f
                child.pivotY = 0f
                child.scaleX = scale
                child.scaleY = scale
            }
        }
    }
}
