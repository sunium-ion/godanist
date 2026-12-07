package io.github.suniumion.godanist.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.theme.GboardDefaultPalette

class CandidateBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var onCandidateClick: (MozcCandidateItem) -> Unit = {}
    var onCandidateLongClick: (MozcCandidateItem) -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onCycleTheme: () -> Unit = {}
    var onToggleOneHanded: () -> Unit = {}
    var onExpandChanged: (Boolean) -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )

    private var quickMenuExpanded = false
    private var candidatesExpanded = false
    private var items: List<MozcCandidateItem> = emptyList()
    private var focusedIndex: Int = -1

    private val menuToggleBtn: ImageButton
    private val quickMenuRow: LinearLayout
    private val settingsBtn: ImageButton
    private val themeBtn: ImageButton
    private val oneHandedBtn: ImageButton
    private val recyclerView: RecyclerView
    private val expandBtn: ImageButton
    private val adapter = CandidateAdapter()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(2))

        menuToggleBtn = createIconButton(R.drawable.ic_chevron_right_24, R.string.toolbar_menu) {
            quickMenuExpanded = !quickMenuExpanded
            updateQuickMenuVisibility()
        }
        settingsBtn = createIconButton(R.drawable.ic_settings_24, R.string.toolbar_settings) {
            onOpenSettings()
        }
        themeBtn = createIconButton(R.drawable.ic_palette_24, R.string.toolbar_theme) {
            onCycleTheme()
        }
        oneHandedBtn = createIconButton(R.drawable.ic_one_handed_24, R.string.toolbar_one_handed) {
            onToggleOneHanded()
        }

        quickMenuRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(settingsBtn)
            addView(themeBtn)
            addView(oneHandedBtn)
        }

        recyclerView = RecyclerView(context).apply {
            itemAnimator = null
            overScrollMode = OVER_SCROLL_NEVER
            layoutManager = createCollapsedLayoutManager()
            this.adapter = this@CandidateBarView.adapter
        }

        expandBtn = createIconButton(R.drawable.ic_expand_more_24, R.string.candidate_expand) {
            setExpanded(!candidatesExpanded)
        }.apply {
            isVisible = false
        }

        addView(menuToggleBtn)
        addView(quickMenuRow)
        addView(
            recyclerView,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1f),
        )
        addView(expandBtn)

        updateQuickMenuVisibility()
        applyPalette()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    fun setOneHandedActive(active: Boolean) {
        oneHandedBtn.setImageResource(
            if (active) R.drawable.ic_one_handed_active_24 else R.drawable.ic_one_handed_24,
        )
    }

    fun submitCandidates(candidates: List<MozcCandidateItem>, focusedIndex: Int = -1) {
        this.items = candidates
        this.focusedIndex = focusedIndex
        if (candidates.isEmpty() && candidatesExpanded) {
            setExpanded(false)
        }
        if (candidates.isNotEmpty() && quickMenuExpanded) {
            quickMenuExpanded = false
        }
        expandBtn.isVisible = candidates.isNotEmpty()
        updateQuickMenuVisibility()
        adapter.notifyDataSetChanged()
        if (candidates.isNotEmpty()) {
            recyclerView.scrollToPosition(0)
        }
    }

    fun setExpanded(expanded: Boolean) {
        if (candidatesExpanded == expanded) return
        candidatesExpanded = expanded
        expandBtn.setImageResource(
            if (expanded) R.drawable.ic_expand_less_24 else R.drawable.ic_expand_more_24,
        )
        expandBtn.contentDescription = context.getString(
            if (expanded) R.string.candidate_collapse else R.string.candidate_expand,
        )
        recyclerView.recycledViewPool.clear()
        recyclerView.layoutManager = if (expanded) {
            GridLayoutManager(context, 3, GridLayoutManager.VERTICAL, false)
        } else {
            createCollapsedLayoutManager()
        }
        recyclerView.swapAdapter(adapter, true)
        onExpandChanged(expanded)
    }

    val isExpanded: Boolean
        get() = candidatesExpanded

    private fun createCollapsedLayoutManager(): RecyclerView.LayoutManager =
        LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)

    private fun updateQuickMenuVisibility() {
        val showToolbar = items.isEmpty() || quickMenuExpanded
        quickMenuRow.isVisible = showToolbar
        menuToggleBtn.isVisible = items.isNotEmpty()
        menuToggleBtn.setImageResource(
            if (quickMenuExpanded) R.drawable.ic_chevron_left_24 else R.drawable.ic_chevron_right_24,
        )
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        val tint = palette.toolbarIcon
        listOf(menuToggleBtn, settingsBtn, themeBtn, oneHandedBtn, expandBtn).forEach { btn ->
            btn.setColorFilter(tint)
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(palette.specialKey, 150))
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun createIconButton(iconRes: Int, contentDescRes: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(iconRes)
            contentDescription = context.getString(contentDescRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val size = dp(34)
            layoutParams = LayoutParams(size, size).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { onClick() }
        }

    private inner class CandidateAdapter : RecyclerView.Adapter<CandidateHolder>() {
        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CandidateHolder {
            val container = LinearLayout(parent.context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    if (candidatesExpanded) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(38),
                )
            }
            val tv = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minWidth = dp(52)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(dp(14), dp(5), dp(14), dp(5))
                layoutParams = LayoutParams(
                    if (candidatesExpanded) 0 else LayoutParams.WRAP_CONTENT,
                    dp(34),
                    if (candidatesExpanded) 1f else 0f,
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
            }
            val divider = View(parent.context).apply {
                layoutParams = LayoutParams(dp(1).coerceAtLeast(1), dp(18))
            }
            container.addView(tv)
            container.addView(divider)
            return CandidateHolder(container, tv, divider)
        }

        override fun onBindViewHolder(holder: CandidateHolder, position: Int) {
            val item = items[position]
            val isFocused = position == focusedIndex || (focusedIndex < 0 && position == 0)
            holder.textView.text = item.value
            holder.textView.setTextColor(palette.text)
            holder.textView.typeface = if (isFocused) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            holder.textView.background = if (isFocused) {
                GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(palette.candidateHighlight)
                }
            } else {
                null
            }
            holder.divider.setBackgroundColor(palette.candidateDivider)
            holder.divider.isVisible = !candidatesExpanded && position < items.lastIndex

            holder.itemView.setOnClickListener { onCandidateClick(item) }
            holder.itemView.setOnLongClickListener {
                onCandidateLongClick(item)
                true
            }
        }
    }

    private class CandidateHolder(
        view: View,
        val textView: TextView,
        val divider: View,
    ) : RecyclerView.ViewHolder(view)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
