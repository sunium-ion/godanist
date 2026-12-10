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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.R as AppCompatR
import androidx.core.view.isVisible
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

class KeyboardLayoutPickerActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        const val EXTRA_KIND = "layout_kind"
        const val KIND_JAPANESE = "japanese"
        const val KIND_ENGLISH = "english"
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var kind: String
    private lateinit var listContainer: LinearLayout
    private var bordersSwitch: SwitchCompat? = null

    private data class CardBinding<T>(
        val mode: T,
        val card: MaterialCardView,
        val titleView: TextView,
        val badgeView: TextView,
        val previewView: View,
    )

    private val bindings = mutableListOf<CardBinding<Any>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PreferencesRepository(this)
        prefs.prefs.registerOnSharedPreferenceChangeListener(this)
        kind = intent.getStringExtra(EXTRA_KIND) ?: KIND_JAPANESE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsUi.resolveColor(this@KeyboardLayoutPickerActivity, android.R.attr.colorBackground))
        }

        val toolbar = MaterialToolbar(this).apply {
            title = getString(
                if (kind == KIND_ENGLISH) R.string.settings_en_keyboard_title else R.string.settings_jp_keyboard_title,
            )
            setNavigationIcon(AppCompatR.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 16)
            setPadding(p, SettingsUi.dp(this@KeyboardLayoutPickerActivity, 8), p, p * 2)
        }

        bordersSwitch = SettingsUi.addSwitchRow(
            content,
            title = getString(R.string.settings_key_borders_title),
            initialChecked = prefs.showKeyBorders,
        ) { checked ->
            prefs.showKeyBorders = checked
            applyRealTimeBorders(checked)
        }

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 8) }
        }
        content.addView(listContainer)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        buildCards()
        refreshSelectionStates()
    }

    override fun onDestroy() {
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == PreferencesRepository.KEY_KEY_BORDERS) {
            val enabled = prefs.showKeyBorders
            bordersSwitch?.let {
                if (it.isChecked != enabled) it.isChecked = enabled
            }
            applyRealTimeBorders(enabled)
        } else if (key == PreferencesRepository.KEY_JAPANESE_KEYBOARD || key == PreferencesRepository.KEY_ENGLISH_KEYBOARD) {
            refreshSelectionStates()
        }
    }

    private fun buildCards() {
        listContainer.removeAllViews()
        bindings.clear()

        val sysDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val palette = when (prefs.themeMode) {
            ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(this, sysDark)
            ThemeMode.LIGHT -> GboardDefaultPalette.light
            ThemeMode.DARK -> GboardDefaultPalette.dark
            ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
        }
        val font = KeyboardFontResolver.resolve(this, prefs.keyboardFont)

        // Always render at 100% keyboard height, scaled to ~80% of screen width.
        val fullW = resources.displayMetrics.widthPixels
        val fullH = SettingsUi.dp(this, 242)

        val options: List<Pair<Any, String>> = if (kind == KIND_ENGLISH) {
            listOf(
                EnglishKeyboardMode.QWERTY to getString(R.string.settings_en_qwerty),
                EnglishKeyboardMode.FLICK_12KEY to getString(R.string.settings_en_flick),
            )
        } else {
            listOf(
                JapaneseKeyboardMode.GODAN to getString(R.string.settings_jp_godan),
                JapaneseKeyboardMode.JAPANESE_FLICK to getString(R.string.settings_jp_flick),
                JapaneseKeyboardMode.ROMAJI_QWERTY to getString(R.string.settings_jp_romaji),
            )
        }

        for ((mode, label) in options) {
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 14) }
                radius = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 16).toFloat()
                cardElevation = 0f
                isClickable = true
                isFocusable = true
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val p = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 12)
                setPadding(p, p, p, p)
            }
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 10) }
            }
            val titleView = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val badgeView = TextView(this).apply {
                text = getString(R.string.settings_selected_badge)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                val h = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 8)
                val v = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 3)
                setPadding(h, v, h, v)
                background = GradientDrawable().apply {
                    cornerRadius = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 999).toFloat()
                    setColor(SettingsUi.resolveColor(this@KeyboardLayoutPickerActivity, AppCompatR.attr.colorPrimary))
                }
                setTextColor(SettingsUi.resolveColor(this@KeyboardLayoutPickerActivity, MaterialR.attr.colorOnPrimary))
            }
            header.addView(titleView)
            header.addView(badgeView)

            val previewView: View = when (mode) {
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
                    this.mode = FlickKeyboardMode.JAPANESE
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                JapaneseKeyboardMode.ROMAJI_QWERTY -> QwertyKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = QwertyMode.ROMAJI_JAPANESE
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                EnglishKeyboardMode.FLICK_12KEY -> FlickKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = FlickKeyboardMode.ENGLISH
                    showFlickGuide = prefs.showFlickGuide
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                EnglishKeyboardMode.QWERTY -> QwertyKeyboardView(this).apply {
                    setPalette(palette)
                    setKeyboardFont(font)
                    this.mode = QwertyMode.ENGLISH
                    showNumberRow = prefs.showQwertyNumberRow
                    showKeyBorders = prefs.showKeyBorders
                    inputAllowed = { false }
                }
                else -> QwertyKeyboardView(this).apply { inputAllowed = { false } }
            }

            val previewWidthPx = (fullW * 0.80f).toInt()
            val previewContainer = ScaledPreviewContainer(this, previewWidthPx, fullW, fullH).apply {
                clipChildren = true
                clipToPadding = true
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, SettingsUi.dp(this@KeyboardLayoutPickerActivity, 10).toFloat())
                    }
                }
                layoutParams = LinearLayout.LayoutParams(previewWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                addView(previewView, FrameLayout.LayoutParams(fullW, fullH))
            }

            inner.addView(header)
            inner.addView(previewContainer)
            card.addView(inner)
            card.setOnClickListener {
                when (mode) {
                    is JapaneseKeyboardMode -> prefs.japaneseKeyboard = mode
                    is EnglishKeyboardMode -> prefs.englishKeyboard = mode
                }
                refreshSelectionStates()
            }

            listContainer.addView(card)
            bindings += CardBinding(mode, card, titleView, badgeView, previewView)
        }
    }

    private fun applyRealTimeBorders(showBorders: Boolean) {
        for (binding in bindings) {
            when (val v = binding.previewView) {
                is GodanKeyboardView -> v.showKeyBorders = showBorders
                is FlickKeyboardView -> v.showKeyBorders = showBorders
                is QwertyKeyboardView -> v.showKeyBorders = showBorders
            }
        }
    }

    private fun refreshSelectionStates() {
        val currentSelected: Any = if (kind == KIND_ENGLISH) prefs.englishKeyboard else prefs.japaneseKeyboard
        for (binding in bindings) {
            val isSelected = binding.mode == currentSelected
            binding.titleView.setTextColor(
                SettingsUi.resolveColor(
                    this,
                    if (isSelected) AppCompatR.attr.colorPrimary else MaterialR.attr.colorOnSurface,
                ),
            )
            binding.badgeView.isVisible = isSelected
            binding.card.strokeWidth = SettingsUi.dp(this, if (isSelected) 2 else 1)
            binding.card.strokeColor = SettingsUi.resolveColor(
                this,
                if (isSelected) AppCompatR.attr.colorPrimary else MaterialR.attr.colorOutlineVariant,
            )
        }
    }

    private class ScaledPreviewContainer(
        context: Context,
        private val previewWidthPx: Int,
        private val fullWidthPx: Int,
        private val fullHeightPx: Int,
    ) : FrameLayout(context) {

        override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = previewWidthPx.coerceAtMost(MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1))
            val scale = w.toFloat() / fullWidthPx.toFloat()
            val scaledH = (fullHeightPx * scale).toInt().coerceAtLeast(1)
            val childWSpec = MeasureSpec.makeMeasureSpec(fullWidthPx, MeasureSpec.EXACTLY)
            val childHSpec = MeasureSpec.makeMeasureSpec(fullHeightPx, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) {
                getChildAt(i).measure(childWSpec, childHSpec)
            }
            setMeasuredDimension(w, scaledH)
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val w = (right - left).coerceAtLeast(1)
            val scale = w.toFloat() / fullWidthPx.toFloat()
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.layout(0, 0, fullWidthPx, fullHeightPx)
                child.pivotX = 0f
                child.pivotY = 0f
                child.scaleX = scale
                child.scaleY = scale
            }
        }
    }
}
