package io.github.suniumion.godanist.settings

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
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
import io.github.suniumion.godanist.godan.GodanKeyboardView
import io.github.suniumion.godanist.godan.GodanLayoutStyle
import io.github.suniumion.godanist.keyboard.FlickKeyboardMode
import io.github.suniumion.godanist.keyboard.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.QwertyMode
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardFontResolver

class KeyboardAppearanceActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: PreferencesRepository
    private var previewIsJapanese: Boolean = true

    private lateinit var tabJp: TextView
    private lateinit var tabEn: TextView
    private lateinit var carouselView: RecyclerView
    private lateinit var carouselAdapter: PreviewCarouselAdapter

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
        carouselAdapter = PreviewCarouselAdapter(cardWidth) { selected ->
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
        val sysDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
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
            val palette = resolvePaletteFor(mode, sysDark)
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

    private fun resolvePaletteFor(mode: ThemeMode, sysDark: Boolean): GboardDefaultPalette.Palette =
        when (mode) {
            ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(this, sysDark)
            ThemeMode.LIGHT -> GboardDefaultPalette.light
            ThemeMode.DARK -> GboardDefaultPalette.dark
            ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
        }

    private inner class PreviewCarouselAdapter(
        private val cardWidthPx: Int,
        private val onSelect: (Any) -> Unit,
    ) : RecyclerView.Adapter<PreviewCarouselAdapter.Holder>() {

        private var options: List<Pair<Any, String>> = emptyList()
        private var selected: Any = JapaneseKeyboardMode.GODAN

        inner class Holder(
            val card: MaterialCardView,
            val titleView: TextView,
            val badgeView: TextView,
            val previewContainer: ScaledPreviewContainer,
        ) : RecyclerView.ViewHolder(card)

        fun setOptions(nextOptions: List<Pair<Any, String>>, nextSelected: Any) {
            options = nextOptions
            selected = nextSelected
            notifyDataSetChanged()
        }

        fun updateSelection(next: Any) {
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
                val p = SettingsUi.dp(ctx, 10)
                setPadding(p, p, p, p)
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = SettingsUi.dp(ctx, 6) }
            }
            val titleView = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val badgeView = TextView(ctx).apply {
                text = ctx.getString(R.string.settings_selected_badge)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                val h = SettingsUi.dp(ctx, 8)
                val v = SettingsUi.dp(ctx, 2)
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
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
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
            val palette = resolvePaletteFor(prefs.themeMode, sysDark)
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
                    useHalfWidthSpace = prefs.useHalfWidthSpace
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.JAPANESE_FLICK -> FlickKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = FlickKeyboardMode.JAPANESE
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    useHalfWidthSpace = prefs.useHalfWidthSpace
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.ROMAJI_QWERTY -> QwertyKeyboardView(ctx).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = QwertyMode.ROMAJI_JAPANESE
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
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
                    inputAllowed = { false }
                }
                else -> QwertyKeyboardView(ctx).apply { inputAllowed = { false } }
            }
            holder.previewContainer.setTargetKeyboard(preview, fullW, fullH)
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

        override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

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
