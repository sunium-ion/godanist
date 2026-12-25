package io.github.suniumion.godanist.settings

import android.content.Context
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.R as AppCompatR
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as MaterialR
import com.google.android.material.card.MaterialCardView
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.godan.GodanKeyboardView
import io.github.suniumion.godanist.keyboard.flick.FlickKeyboardMode
import io.github.suniumion.godanist.keyboard.flick.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.qwerty.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.qwerty.QwertyMode
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import io.github.suniumion.godanist.theme.ThemePaletteResolver

internal class KeyboardPreviewCarouselAdapter(
    private val cardWidthPx: Int,
    private val prefs: PreferencesRepository,
    private val onSelect: (Any) -> Unit,
) : RecyclerView.Adapter<KeyboardPreviewCarouselAdapter.Holder>() {

    private var options: List<Pair<Any, String>> = emptyList()
    private var selected: Any = JapaneseKeyboardMode.GODAN

    inner class Holder(
        val card: MaterialCardView,
        val titleView: TextView,
        val badgeView: TextView,
        val previewContainer: ScaledPreviewContainer,
    ) : RecyclerView.ViewHolder(card) {
        var boundMode: Any? = null
        var boundPreviewView: View? = null
    }

    fun setOptions(nextOptions: List<Pair<Any, String>>, nextSelected: Any) {
        options = nextOptions
        selected = nextSelected
        notifyDataSetChanged()
    }

    fun updateSelection(next: Any) {
        selected = next
        if (options.isNotEmpty()) {
            notifyItemRangeChanged(0, options.size, PAYLOAD_SELECTION)
        }
    }

    fun refreshAppearance(heightOnly: Boolean = false) {
        if (options.isNotEmpty()) {
            notifyItemRangeChanged(
                0,
                options.size,
                if (heightOnly) PAYLOAD_HEIGHT else PAYLOAD_APPEARANCE,
            )
        }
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

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && holder.boundMode == options[position].first && holder.boundPreviewView != null) {
            val (mode, label) = options[position]
            val ctx = holder.card.context
            if (payloads.all { it == PAYLOAD_HEIGHT }) {
                val fullW = ctx.resources.displayMetrics.widthPixels
                val fullH = SettingsUi.dp(ctx, (242 * prefs.keyboardHeightScale / 100f).toInt())
                holder.previewContainer.updateTargetSize(fullW, fullH)
                return
            }
            if (payloads.all { it == PAYLOAD_SELECTION }) {
                bindCardChrome(holder, mode, label)
                return
            }
            bindCardChrome(holder, mode, label)
            val fullW = ctx.resources.displayMetrics.widthPixels
            val fullH = SettingsUi.dp(ctx, (242 * prefs.keyboardHeightScale / 100f).toInt())
            applyPreviewProperties(holder.boundPreviewView!!, mode, ctx)
            holder.previewContainer.updateTargetSize(fullW, fullH)
            return
        }
        onBindViewHolder(holder, position)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val (mode, label) = options[position]
        val ctx = holder.card.context
        bindCardChrome(holder, mode, label)

        val fullW = ctx.resources.displayMetrics.widthPixels
        val fullH = SettingsUi.dp(ctx, (242 * prefs.keyboardHeightScale / 100f).toInt())

        val existing = holder.boundPreviewView
        if (holder.boundMode == mode && existing != null) {
            applyPreviewProperties(existing, mode, ctx)
            holder.previewContainer.updateTargetSize(fullW, fullH)
            return
        }

        val preview: View = when (mode) {
            JapaneseKeyboardMode.GODAN -> GodanKeyboardView(ctx).apply { inputAllowed = { false } }
            JapaneseKeyboardMode.JAPANESE_FLICK -> FlickKeyboardView(ctx).apply {
                this.mode = FlickKeyboardMode.JAPANESE
                inputAllowed = { false }
            }
            JapaneseKeyboardMode.ROMAJI_QWERTY -> QwertyKeyboardView(ctx).apply {
                this.mode = QwertyMode.ROMAJI_JAPANESE
                inputAllowed = { false }
            }
            EnglishKeyboardMode.FLICK_12KEY -> FlickKeyboardView(ctx).apply {
                this.mode = FlickKeyboardMode.ENGLISH
                inputAllowed = { false }
            }
            EnglishKeyboardMode.QWERTY -> QwertyKeyboardView(ctx).apply {
                this.mode = QwertyMode.ENGLISH
                inputAllowed = { false }
            }
            else -> QwertyKeyboardView(ctx).apply { inputAllowed = { false } }
        }
        applyPreviewProperties(preview, mode, ctx)
        holder.boundMode = mode
        holder.boundPreviewView = preview
        holder.previewContainer.setTargetKeyboard(preview, fullW, fullH)
    }

    private fun bindCardChrome(holder: Holder, mode: Any, label: String) {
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
        holder.card.setOnClickListener {
            if (mode != selected) onSelect(mode)
        }
    }

    private fun applyPreviewProperties(preview: View, mode: Any, ctx: Context) {
        val palette = ThemePaletteResolver.resolve(ctx, prefs.themeMode)
        val font = KeyboardFontResolver.resolve(ctx, prefs.keyboardFont)
        when (preview) {
            is GodanKeyboardView -> {
                preview.setPalette(palette)
                preview.setKeyboardFont(font)
                preview.layoutStyle = prefs.godanLayoutStyle
                preview.showDirectionalHints = prefs.showFlickGuide
                preview.showKeyBorders = prefs.showKeyBorders
                preview.useHalfWidthSpace = prefs.useHalfWidthSpace
            }
            is FlickKeyboardView -> {
                preview.setPalette(palette)
                preview.setKeyboardFont(font)
                preview.mode = if (mode == EnglishKeyboardMode.FLICK_12KEY) {
                    FlickKeyboardMode.ENGLISH
                } else {
                    FlickKeyboardMode.JAPANESE
                }
                preview.showFlickGuide = prefs.showFlickGuide
                preview.showKeyBorders = prefs.showKeyBorders
                preview.useHalfWidthSpace = prefs.useHalfWidthSpace
            }
            is QwertyKeyboardView -> {
                preview.setPalette(palette)
                preview.setKeyboardFont(font)
                preview.mode = if (mode == JapaneseKeyboardMode.ROMAJI_QWERTY) {
                    QwertyMode.ROMAJI_JAPANESE
                } else {
                    QwertyMode.ENGLISH
                }
                preview.showNumberRow = prefs.showQwertyNumberRow
                preview.showKeyBorders = prefs.showKeyBorders
            }
        }
    }

    companion object {
        private const val PAYLOAD_APPEARANCE = "appearance"
        private const val PAYLOAD_HEIGHT = "height"
        private const val PAYLOAD_SELECTION = "selection"
    }
}

internal class ScaledPreviewContainer(context: Context) : FrameLayout(context) {
    private var targetW: Int = 1080
    private var targetH: Int = 700

    fun setTargetKeyboard(view: View, fullWidthPx: Int, fullHeightPx: Int) {
        removeAllViews()
        targetW = fullWidthPx.coerceAtLeast(1)
        targetH = fullHeightPx.coerceAtLeast(1)
        addView(view, LayoutParams(targetW, targetH))
        requestLayout()
    }

    fun updateTargetSize(fullWidthPx: Int, fullHeightPx: Int) {
        val nextW = fullWidthPx.coerceAtLeast(1)
        val nextH = fullHeightPx.coerceAtLeast(1)
        if (targetW == nextW && targetH == nextH) return
        targetW = nextW
        targetH = nextH
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val lp = child.layoutParams
            lp.width = targetW
            lp.height = targetH
            child.layoutParams = lp
        }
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
