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
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.godan.GodanKeyboardView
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
    private lateinit var previewContainer: ScaledPreviewContainer

    private val themeCards = mutableMapOf<ThemeMode, MaterialCardView>()
    private val themeLabels = mutableMapOf<ThemeMode, TextView>()
    private val fontCards = mutableMapOf<KeyboardFont, MaterialCardView>()
    private val fontLabels = mutableMapOf<KeyboardFont, TextView>()

    private var bordersSwitch: SwitchCompat? = null
    private var flickGuideSwitch: SwitchCompat? = null
    private var twoRowSwitch: SwitchCompat? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PreferencesRepository(this)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsUi.resolveColor(this@KeyboardAppearanceActivity, android.R.attr.colorBackground))
        }

        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.settings_appearance_page_title)
            setNavigationIcon(AppCompatR.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Fixed top live preview header
        val previewHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                SettingsUi.dp(this@KeyboardAppearanceActivity, 16),
                SettingsUi.dp(this@KeyboardAppearanceActivity, 4),
                SettingsUi.dp(this@KeyboardAppearanceActivity, 16),
                SettingsUi.dp(this@KeyboardAppearanceActivity, 12),
            )
        }

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = SettingsUi.dp(this@KeyboardAppearanceActivity, 10) }
        }
        tabJp = createTabChip(getString(R.string.settings_preview_tab_jp)) {
            if (!previewIsJapanese) {
                previewIsJapanese = true
                refreshPreviewTabs()
                rebuildPreview()
            }
        }
        tabEn = createTabChip(getString(R.string.settings_preview_tab_en)) {
            if (previewIsJapanese) {
                previewIsJapanese = false
                refreshPreviewTabs()
                rebuildPreview()
            }
        }
        tabRow.addView(tabJp)
        tabRow.addView(tabEn)
        previewHeader.addView(tabRow)

        val fullW = resources.displayMetrics.widthPixels
        val previewWidthPx = (fullW * 0.80f).toInt()
        previewContainer = ScaledPreviewContainer(this).apply {
            clipChildren = true
            clipToPadding = true
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, SettingsUi.dp(this@KeyboardAppearanceActivity, 10).toFloat())
                }
            }
            layoutParams = LinearLayout.LayoutParams(previewWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        previewHeader.addView(previewContainer)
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
            rebuildPreview()
        }

        bordersSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_key_borders_title),
            initialChecked = prefs.showKeyBorders,
        ) { checked ->
            prefs.showKeyBorders = checked
            rebuildPreview()
        }

        flickGuideSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_flick_guide_title),
            initialChecked = prefs.showFlickGuide,
        ) { checked ->
            prefs.showFlickGuide = checked
            rebuildPreview()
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
        refreshThemeSelection()
        refreshFontSelection()
        rebuildPreview()
    }

    override fun onDestroy() {
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            PreferencesRepository.KEY_THEME_MODE -> {
                refreshThemeSelection()
                rebuildPreview()
            }
            PreferencesRepository.KEY_KEYBOARD_FONT -> {
                refreshFontSelection()
                rebuildPreview()
            }
            PreferencesRepository.KEY_KEY_BORDERS -> {
                val checked = prefs.showKeyBorders
                bordersSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
                rebuildPreview()
            }
            PreferencesRepository.KEY_FLICK_GUIDE -> {
                val checked = prefs.showFlickGuide
                flickGuideSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
                rebuildPreview()
            }
            PreferencesRepository.KEY_TWO_ROW_CANDIDATES -> {
                val checked = prefs.twoRowCandidates
                twoRowSwitch?.let { if (it.isChecked != checked) it.isChecked = checked }
            }
            PreferencesRepository.KEY_HEIGHT_SCALE -> rebuildPreview()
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
                    rebuildPreview()
                }
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val p = SettingsUi.dp(context, 10)
                setPadding(p, p, p, p)
            }
            // Mini color swatch preview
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
                    rebuildPreview()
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

    private fun rebuildPreview() {
        val sysDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val palette = resolvePaletteFor(prefs.themeMode, sysDark)
        val font = KeyboardFontResolver.resolve(this, prefs.keyboardFont)
        val fullW = resources.displayMetrics.widthPixels
        val fullH = SettingsUi.dp(this, (242 * prefs.keyboardHeightScale / 100f).toInt())

        val preview: View = if (previewIsJapanese) {
            when (prefs.japaneseKeyboard) {
                JapaneseKeyboardMode.GODAN -> GodanKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    layoutStyle = prefs.godanLayoutStyle
                    showDirectionalHints = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.JAPANESE_FLICK -> FlickKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    mode = FlickKeyboardMode.JAPANESE
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.ROMAJI_QWERTY -> QwertyKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    mode = QwertyMode.ROMAJI_JAPANESE
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
            }
        } else {
            when (prefs.englishKeyboard) {
                EnglishKeyboardMode.FLICK_12KEY -> FlickKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    mode = FlickKeyboardMode.ENGLISH
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                EnglishKeyboardMode.QWERTY -> QwertyKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    mode = QwertyMode.ENGLISH
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
            }
        }
        previewContainer.setTargetKeyboard(preview, fullW, fullH)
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
