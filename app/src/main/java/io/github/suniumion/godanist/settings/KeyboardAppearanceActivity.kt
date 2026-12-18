package io.github.suniumion.godanist.settings

import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.godan.GodanLayoutStyle
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import io.github.suniumion.godanist.theme.ThemePaletteResolver

class KeyboardAppearanceActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: PreferencesRepository
    private var previewIsJapanese: Boolean = true

    private lateinit var tabJp: TextView
    private lateinit var tabEn: TextView
    private lateinit var carouselView: RecyclerView
    private lateinit var carouselAdapter: KeyboardPreviewCarouselAdapter

    private var godanVariantRow: View? = null
    private var godanVariantSummary: TextView? = null
    private var numberRowSwitch: SwitchCompat? = null
    private var flickGuideSwitch: SwitchCompat? = null
    private var bordersSwitch: SwitchCompat? = null
    private var twoRowSwitch: SwitchCompat? = null

    private val themeCards = mutableMapOf<ThemeMode, MaterialCardView>()
    private val themeLabels = mutableMapOf<ThemeMode, TextView>()
    private val fontCards = mutableMapOf<KeyboardFont, MaterialCardView>()
    private val fontLabels = mutableMapOf<KeyboardFont, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            previewIsJapanese = savedInstanceState.getBoolean(STATE_PREVIEW_IS_JAPANESE, true)
        }
        prefs = PreferencesRepository(this)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsUi.resolveColor(this@KeyboardAppearanceActivity, android.R.attr.colorBackground))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.settings_appearance_page_title)
            setNavigationIcon(AppCompatR.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Fixed top live preview header with JP/EN tabs + horizontal layout carousel
        val previewHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, SettingsUi.dp(this@KeyboardAppearanceActivity, 4), 0, SettingsUi.dp(this@KeyboardAppearanceActivity, 10))
        }

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = SettingsUi.dp(this@KeyboardAppearanceActivity, 8) }
        }
        tabJp = createTabChip(getString(R.string.settings_preview_tab_jp)) {
            if (!previewIsJapanese) {
                previewIsJapanese = true
                refreshPreviewTabs()
                reloadCarouselOptions(scrollToSelected = true)
                refreshPerKeyboardOptions()
            }
        }
        tabEn = createTabChip(getString(R.string.settings_preview_tab_en)) {
            if (previewIsJapanese) {
                previewIsJapanese = false
                refreshPreviewTabs()
                reloadCarouselOptions(scrollToSelected = true)
                refreshPerKeyboardOptions()
            }
        }
        tabRow.addView(tabJp)
        tabRow.addView(tabEn)
        previewHeader.addView(tabRow)

        val screenWidth = resources.displayMetrics.widthPixels
        val cardWidth = (screenWidth * 0.84f).toInt()
        val peekPadding = ((screenWidth - cardWidth) / 2).coerceAtLeast(SettingsUi.dp(this, 12))

        carouselView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@KeyboardAppearanceActivity, LinearLayoutManager.HORIZONTAL, false)
            clipToPadding = false
            setPadding(peekPadding, SettingsUi.dp(context, 2), peekPadding, SettingsUi.dp(context, 2))
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }
        carouselAdapter = KeyboardPreviewCarouselAdapter(cardWidth, prefs) { selected ->
            when (selected) {
                is JapaneseKeyboardMode -> prefs.japaneseKeyboard = selected
                is EnglishKeyboardMode -> prefs.englishKeyboard = selected
            }
            carouselAdapter.updateSelection(selected)
            refreshPerKeyboardOptions()
        }
        carouselView.adapter = carouselAdapter
        PagerSnapHelper().attachToRecyclerView(carouselView)
        previewHeader.addView(carouselView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(previewHeader, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val divider = View(this).apply {
            setBackgroundColor(SettingsUi.resolveColor(this@KeyboardAppearanceActivity, MaterialR.attr.colorOutlineVariant))
        }
        root.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // Scrollable controls below
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, SettingsUi.dp(this@KeyboardAppearanceActivity, 4), 0, SettingsUi.dp(this@KeyboardAppearanceActivity, 32))
        }

        // Per-keyboard options section
        SettingsUi.addSectionHeader(content, getString(R.string.settings_section_keyboard_options))
        val (vRow, vSum) = SettingsUi.addActionRow(
            content,
            title = getString(R.string.settings_godan_variant_title),
            summary = "",
        ) {
            showGodanVariantDialog()
        }
        godanVariantRow = vRow
        godanVariantSummary = vSum

        numberRowSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_number_row_title),
            initialChecked = prefs.showQwertyNumberRow,
        ) { checked ->
            prefs.showQwertyNumberRow = checked
        }

        flickGuideSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_flick_guide_title),
            initialChecked = prefs.showFlickGuide,
        ) { checked ->
            prefs.showFlickGuide = checked
        }

        // Theme section
        SettingsUi.addSectionHeader(content, getString(R.string.settings_theme_title))
        content.addView(buildThemeSwatchRow())

        // Font section
        SettingsUi.addSectionHeader(content, getString(R.string.settings_font_title))
        content.addView(buildFontChipRow())

        // Size & Display section
        SettingsUi.addSectionHeader(content, getString(R.string.settings_section_appearance))
        SettingsUi.addSliderRow(
            content,
            title = getString(R.string.settings_height_title),
            min = 85,
            max = 120,
            initial = prefs.keyboardHeightScale,
            formatValue = { "$it%" },
        ) { scale ->
            prefs.keyboardHeightScale = scale
        }

        bordersSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_key_borders_title),
            initialChecked = prefs.showKeyBorders,
        ) { checked ->
            prefs.showKeyBorders = checked
        }

        twoRowSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_two_row_candidates_title),
            initialChecked = prefs.twoRowCandidates,
        ) { checked ->
            prefs.twoRowCandidates = checked
        }

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        refreshPreviewTabs()
        reloadCarouselOptions(scrollToSelected = true)
        refreshPerKeyboardOptions()
        refreshThemeSelection()
        refreshFontSelection()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_PREVIEW_IS_JAPANESE, previewIsJapanese)
    }

    override fun onDestroy() {
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    companion object {
        private const val STATE_PREVIEW_IS_JAPANESE = "preview_is_japanese"
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            PreferencesRepository.KEY_JAPANESE_KEYBOARD -> {
                if (previewIsJapanese) {
                    carouselAdapter.updateSelection(prefs.japaneseKeyboard)
                    refreshPerKeyboardOptions()
                }
            }
            PreferencesRepository.KEY_ENGLISH_KEYBOARD -> {
                if (!previewIsJapanese) {
                    carouselAdapter.updateSelection(prefs.englishKeyboard)
                    refreshPerKeyboardOptions()
                }
            }
            PreferencesRepository.KEY_GODAN_LAYOUT_STYLE -> {
                refreshPerKeyboardOptions()
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_QWERTY_NUMBER_ROW -> {
                val checked = prefs.showQwertyNumberRow
                numberRowSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_THEME_MODE -> {
                refreshThemeSelection()
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_KEYBOARD_FONT -> {
                refreshFontSelection()
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_KEY_BORDERS -> {
                val checked = prefs.showKeyBorders
                bordersSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_FLICK_GUIDE -> {
                val checked = prefs.showFlickGuide
                flickGuideSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_TWO_ROW_CANDIDATES -> {
                val checked = prefs.twoRowCandidates
                twoRowSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
            }
            PreferencesRepository.KEY_HEIGHT_SCALE -> carouselAdapter.notifyDataSetChanged()
        }
    }

    private fun createTabChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            val h = SettingsUi.dp(context, 16)
            val v = SettingsUi.dp(context, 6)
            setPadding(h, v, h, v)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = SettingsUi.dp(context, 4)
                marginEnd = SettingsUi.dp(context, 4)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun refreshPreviewTabs() {
        val primary = SettingsUi.resolveColor(this, AppCompatR.attr.colorPrimary)
        val onPrimary = SettingsUi.resolveColor(this, MaterialR.attr.colorOnPrimary)
        val surfaceVariant = SettingsUi.resolveColor(this, MaterialR.attr.colorSurfaceVariant)
        val onSurfaceVariant = SettingsUi.resolveColor(this, MaterialR.attr.colorOnSurfaceVariant)
        val radius = SettingsUi.dp(this, 999).toFloat()

        fun styleTab(tv: TextView, selected: Boolean) {
            tv.background = GradientDrawable().apply {
                cornerRadius = radius
                setColor(if (selected) primary else surfaceVariant)
            }
            tv.setTextColor(if (selected) onPrimary else onSurfaceVariant)
        }
        styleTab(tabJp, previewIsJapanese)
        styleTab(tabEn, !previewIsJapanese)
    }

    private fun reloadCarouselOptions(scrollToSelected: Boolean) {
        val options: List<Pair<Any, String>> = if (previewIsJapanese) {
            listOf(
                JapaneseKeyboardMode.GODAN to getString(R.string.settings_jp_godan),
                JapaneseKeyboardMode.JAPANESE_FLICK to getString(R.string.settings_jp_flick),
                JapaneseKeyboardMode.ROMAJI_QWERTY to getString(R.string.settings_jp_romaji),
            )
        } else {
            listOf(
                EnglishKeyboardMode.QWERTY to getString(R.string.settings_en_qwerty),
                EnglishKeyboardMode.FLICK_12KEY to getString(R.string.settings_en_flick),
            )
        }
        val selected: Any = if (previewIsJapanese) prefs.japaneseKeyboard else prefs.englishKeyboard
        carouselAdapter.setOptions(options, selected)
        if (scrollToSelected) {
            val idx = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
            carouselView.scrollToPosition(idx)
        }
    }

    private fun refreshPerKeyboardOptions() {
        val isGodan = previewIsJapanese && prefs.japaneseKeyboard == JapaneseKeyboardMode.GODAN
        val isQwerty = (previewIsJapanese && prefs.japaneseKeyboard == JapaneseKeyboardMode.ROMAJI_QWERTY) ||
            (!previewIsJapanese && prefs.englishKeyboard == EnglishKeyboardMode.QWERTY)
        val isFlickCapable = (previewIsJapanese && prefs.japaneseKeyboard != JapaneseKeyboardMode.ROMAJI_QWERTY) ||
            (!previewIsJapanese && prefs.englishKeyboard == EnglishKeyboardMode.FLICK_12KEY)

        godanVariantRow?.isVisible = isGodan
        godanVariantSummary?.text = getString(
            if (prefs.godanLayoutStyle == GodanLayoutStyle.ORIGINAL) {
                R.string.settings_godan_variant_original
            } else {
                R.string.settings_godan_variant_plus
            },
        )
        (numberRowSwitch?.parent as? View)?.isVisible = isQwerty
        (flickGuideSwitch?.parent as? View)?.isVisible = isFlickCapable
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
                refreshPerKeyboardOptions()
                carouselAdapter.notifyDataSetChanged()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun buildThemeSwatchRow(): View {
        val options = listOf(
            ThemeMode.DYNAMIC to getString(R.string.settings_theme_dynamic),
            ThemeMode.SYSTEM to getString(R.string.settings_theme_system),
            ThemeMode.LIGHT to getString(R.string.settings_theme_light),
            ThemeMode.DARK to getString(R.string.settings_theme_dark),
        )

        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            val p = SettingsUi.dp(context, 12)
            setPadding(p, SettingsUi.dp(context, 4), p, SettingsUi.dp(context, 4))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        for ((mode, label) in options) {
            val palette = ThemePaletteResolver.resolve(this, mode)
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    SettingsUi.dp(context, 118),
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = SettingsUi.dp(context, 4)
                    marginEnd = SettingsUi.dp(context, 4)
                }
                radius = SettingsUi.dp(context, 14).toFloat()
                cardElevation = 0f
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    prefs.themeMode = mode
                    refreshThemeSelection()
                    carouselAdapter.notifyDataSetChanged()
                }
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val p = SettingsUi.dp(context, 10)
                setPadding(p, p, p, p)
            }
            val swatchBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    SettingsUi.dp(context, 38),
                ).apply { bottomMargin = SettingsUi.dp(context, 8) }
                background = GradientDrawable().apply {
                    cornerRadius = SettingsUi.dp(context, 8).toFloat()
                    setColor(palette.background)
                    setStroke(1, palette.candidateDivider)
                }
            }
            for (dotColor in listOf(palette.key, palette.specialKey, palette.enterKey)) {
                swatchBox.addView(
                    View(this).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(dotColor)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            SettingsUi.dp(context, 16),
                            SettingsUi.dp(context, 16),
                        ).apply {
                            marginStart = SettingsUi.dp(context, 3)
                            marginEnd = SettingsUi.dp(context, 3)
                        }
                    },
                )
            }
            val titleView = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            inner.addView(swatchBox)
            inner.addView(titleView)
            card.addView(inner)
            row.addView(card)
            themeCards[mode] = card
            themeLabels[mode] = titleView
        }

        hScroll.addView(row)
        return hScroll
    }

    private fun buildFontChipRow(): View {
        val options = listOf(
            KeyboardFont.INTER to getString(R.string.settings_font_inter),
            KeyboardFont.SYSTEM to getString(R.string.settings_font_system),
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val p = SettingsUi.dp(context, 12)
            setPadding(p, SettingsUi.dp(context, 4), p, SettingsUi.dp(context, 4))
        }
        for ((font, label) in options) {
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = SettingsUi.dp(context, 4)
                    marginEnd = SettingsUi.dp(context, 4)
                }
                radius = SettingsUi.dp(context, 14).toFloat()
                cardElevation = 0f
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    prefs.keyboardFont = font
                    refreshFontSelection()
                    carouselAdapter.notifyDataSetChanged()
                }
            }
            val tv = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                typeface = KeyboardFontResolver.resolve(context, font) ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                val pv = SettingsUi.dp(context, 14)
                val ph = SettingsUi.dp(context, 8)
                setPadding(ph, pv, ph, pv)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            card.addView(tv)
            row.addView(card)
            fontCards[font] = card
            fontLabels[font] = tv
        }
        return row
    }

    private fun refreshThemeSelection() {
        val current = prefs.themeMode
        val primary = SettingsUi.resolveColor(this, AppCompatR.attr.colorPrimary)
        val outline = SettingsUi.resolveColor(this, MaterialR.attr.colorOutlineVariant)
        val onSurface = SettingsUi.resolveColor(this, MaterialR.attr.colorOnSurface)
        for ((mode, card) in themeCards) {
            val selected = mode == current
            card.strokeWidth = SettingsUi.dp(this, if (selected) 2 else 1)
            card.strokeColor = if (selected) primary else outline
            themeLabels[mode]?.setTextColor(if (selected) primary else onSurface)
        }
    }

    private fun refreshFontSelection() {
        val current = prefs.keyboardFont
        val primary = SettingsUi.resolveColor(this, AppCompatR.attr.colorPrimary)
        val outline = SettingsUi.resolveColor(this, MaterialR.attr.colorOutlineVariant)
        val onSurface = SettingsUi.resolveColor(this, MaterialR.attr.colorOnSurface)
        for ((font, card) in fontCards) {
            val selected = font == current
            card.strokeWidth = SettingsUi.dp(this, if (selected) 2 else 1)
            card.strokeColor = if (selected) primary else outline
            fontLabels[font]?.setTextColor(if (selected) primary else onSurface)
        }
    }
}
