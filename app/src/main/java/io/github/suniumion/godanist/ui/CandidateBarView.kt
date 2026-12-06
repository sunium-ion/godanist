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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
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
        setPadding(dp(4), dp(2), dp(4), dp(2))

        menuToggleBtn = createIconButton(R.drawable.ic_chevron_right_24, R.string.toolbar_menu) {
            quickMenuExpanded = !quickMenuExpanded
            updateQuickMenuVisibility()
        }
        settingsBtn = createIconButton(android.R.drawable.ic_menu_manage, R.string.toolbar_settings) {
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
            isVisible = false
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

        expandBtn = createIconButton(android.R.drawable.arrow_down_float, R.string.candidate_expand) {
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
        expandBtn.isVisible = candidates.isNotEmpty()
        adapter.notifyDataSetChanged()
        if (candidates.isNotEmpty()) {
            recyclerView.scrollToPosition(0)
        }
    }

    fun setExpanded(expanded: Boolean) {
        if (candidatesExpanded == expanded) return
        candidatesExpanded = expanded
        expandBtn.setImageResource(
            if (expanded) android.R.drawable.arrow_up_float else android.R.drawable.arrow_down_float,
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
        StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.HORIZONTAL)

    private fun updateQuickMenuVisibility() {
        quickMenuRow.isVisible = quickMenuExpanded
        menuToggleBtn.setImageResource(
            if (quickMenuExpanded) R.drawable.ic_chevron_left_24 else R.drawable.ic_chevron_right_24,
        )
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        val tint = palette.toolbarIcon
        listOf(menuToggleBtn, settingsBtn, themeBtn, oneHandedBtn, expandBtn).forEach {
            it.setColorFilter(tint)
        }
        adapter.notifyDataSetChanged()
    }

    private fun createIconButton(iconRes: Int, contentDescRes: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(iconRes)
            contentDescription = context.getString(contentDescRes)
            background = null
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            val size = dp(36)
            layoutParams = LayoutParams(size, size).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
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
                    dp(34),
                )
            }
            val tv = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setPadding(dp(12), dp(4), dp(12), dp(4))
                layoutParams = LayoutParams(
                    if (candidatesExpanded) 0 else LayoutParams.WRAP_CONTENT,
                    LayoutParams.MATCH_PARENT,
                    if (candidatesExpanded) 1f else 0f,
                )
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
            val isFocused = position == focusedIndex
            holder.textView.text = item.value
            holder.textView.setTextColor(palette.text)
            holder.textView.typeface = if (isFocused) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            holder.textView.background = if (isFocused) {
                GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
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
