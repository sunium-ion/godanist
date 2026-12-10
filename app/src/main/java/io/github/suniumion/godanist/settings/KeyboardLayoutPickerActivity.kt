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
import androidx.appcompat.widget.SwitchCompat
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

class KeyboardLayoutPickerActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        const val EXTRA_KIND = "layout_kind"
        const val KIND_JAPANESE = "japanese"
        const val KIND_ENGLISH = "english"
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var kind: String
    private lateinit var carouselAdapter: PreviewCarouselAdapter

    private var bordersSwitch: SwitchCompat? = null
    private var godanVariantRow: View? = null
    private var godanVariantSummary: TextView? = null
    private var numberRowSwitch: SwitchCompat? = null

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
            setPadding(0, SettingsUi.dp(this@KeyboardLayoutPickerActivity, 8), 0, p * 2)
        }

        // Top: Horizontal scrolling preview carousel (~80% scale of 100%-height keyboard)
        val screenWidth = resources.displayMetrics.widthPixels
        val cardWidth = (screenWidth * 0.84f).toInt()
        val peekPadding = ((screenWidth - cardWidth) / 2).coerceAtLeast(SettingsUi.dp(this, 12))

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

        val initialSelected: Any = if (kind == KIND_ENGLISH) prefs.englishKeyboard else prefs.japaneseKeyboard
        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        val rv = RecyclerView(this).apply {
            this.layoutManager = layoutManager
            clipToPadding = false
            setPadding(peekPadding, SettingsUi.dp(context, 4), peekPadding, SettingsUi.dp(context, 8))
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }

        carouselAdapter = PreviewCarouselAdapter(options, initialSelected, cardWidth) { selected ->
            when (selected) {
                is JapaneseKeyboardMode -> prefs.japaneseKeyboard = selected
                is EnglishKeyboardMode -> prefs.englishKeyboard = selected
            }
            carouselAdapter.updateSelection(selected)
            refreshOptionVisibility()
        }
        rv.adapter = carouselAdapter
        PagerSnapHelper().attachToRecyclerView(rv)
        val selectedIdx = options.indexOfFirst { it.first == initialSelected }.coerceAtLeast(0)
        if (selectedIdx > 0) {
            rv.scrollToPosition(selectedIdx)
        }
        content.addView(rv)

        // Bottom: Options section
        val optionsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = SettingsUi.dp(this@KeyboardLayoutPickerActivity, 16)
            setPadding(p, SettingsUi.dp(this@KeyboardLayoutPickerActivity, 8), p, 0)
        }

        // Shared across Japanese and English pages, synced via SharedPreferences
        bordersSwitch = SettingsUi.addSwitchRow(
            optionsContainer,
            title = getString(R.string.settings_key_borders_title),
            initialChecked = prefs.showKeyBorders,
        ) { checked ->
            prefs.showKeyBorders = checked
            carouselAdapter.notifyDataSetChanged()
        }

        if (kind == KIND_JAPANESE) {
            val (vRow, vSum) = SettingsUi.addActionRow(
                optionsContainer,
                title = getString(R.string.settings_godan_variant_title),
                summary = "",
            ) {
                showGodanVariantDialog()
            }
            godanVariantRow = vRow
            godanVariantSummary = vSum
        }

        numberRowSwitch = SettingsUi.addSwitchRow(
            optionsContainer,
            title = getString(R.string.settings_number_row_title),
            initialChecked = prefs.showQwertyNumberRow,
        ) { checked ->
            prefs.showQwertyNumberRow = checked
            carouselAdapter.notifyDataSetChanged()
        }

        content.addView(optionsContainer)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        refreshOptionVisibility()
    }

    override fun onDestroy() {
        prefs.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            PreferencesRepository.KEY_KEY_BORDERS -> {
                val enabled = prefs.showKeyBorders
                bordersSwitch?.let { if (it.isChecked != enabled) it.isChecked = enabled }
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_GODAN_LAYOUT_STYLE -> {
                refreshOptionVisibility()
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_QWERTY_NUMBER_ROW -> {
                val showNum = prefs.showQwertyNumberRow
                numberRowSwitch?.let { if (it.isChecked != showNum) it.isChecked = showNum }
                carouselAdapter.notifyDataSetChanged()
            }
            PreferencesRepository.KEY_JAPANESE_KEYBOARD -> {
                if (kind == KIND_JAPANESE) {
                    carouselAdapter.updateSelection(prefs.japaneseKeyboard)
                    refreshOptionVisibility()
                }
            }
            PreferencesRepository.KEY_ENGLISH_KEYBOARD -> {
                if (kind == KIND_ENGLISH) {
                    carouselAdapter.updateSelection(prefs.englishKeyboard)
                    refreshOptionVisibility()
                }
            }
        }
    }

    private fun refreshOptionVisibility() {
        if (kind == KIND_JAPANESE) {
            val isGodan = prefs.japaneseKeyboard == JapaneseKeyboardMode.GODAN
            val isRomajiQwerty = prefs.japaneseKeyboard == JapaneseKeyboardMode.ROMAJI_QWERTY
            godanVariantRow?.isVisible = isGodan
            godanVariantSummary?.text = getString(
                if (prefs.godanLayoutStyle == GodanLayoutStyle.ORIGINAL) {
                    R.string.settings_godan_variant_original
                } else {
                    R.string.settings_godan_variant_plus
                },
            )
            (numberRowSwitch?.parent as? View)?.isVisible = isRomajiQwerty
        } else {
            val isEnQwerty = prefs.englishKeyboard == EnglishKeyboardMode.QWERTY
            (numberRowSwitch?.parent as? View)?.isVisible = isEnQwerty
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
                refreshOptionVisibility()
                carouselAdapter.notifyDataSetChanged()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class PreviewCarouselAdapter(
        private val options: List<Pair<Any, String>>,
        private var selected: Any,
        private val cardWidthPx: Int,
        private val onSelect: (Any) -> Unit,
    ) : RecyclerView.Adapter<PreviewCarouselAdapter.Holder>() {

        inner class Holder(
            val card: MaterialCardView,
            val titleView: TextView,
            val badgeView: TextView,
            val previewContainer: ScaledPreviewContainer,
        ) : RecyclerView.ViewHolder(card)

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
            val palette = when (prefs.themeMode) {
                ThemeMode.DYNAMIC -> GboardDefaultPalette.dynamic(ctx, sysDark)
                ThemeMode.LIGHT -> GboardDefaultPalette.light
                ThemeMode.DARK -> GboardDefaultPalette.dark
                ThemeMode.SYSTEM -> GboardDefaultPalette.forNightMode(sysDark)
            }
            val font = KeyboardFontResolver.resolve(ctx, prefs.keyboardFont)

            // Always render at 100% keyboard height; ScaledPreviewContainer scales to card width (~80%).
            val fullW = ctx.resources.displayMetrics.widthPixels
            val fullH = SettingsUi.dp(ctx, 242)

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
