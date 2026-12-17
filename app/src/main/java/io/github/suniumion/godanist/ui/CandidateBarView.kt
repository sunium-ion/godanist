package io.github.suniumion.godanist.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.theme.GboardDefaultPalette

class CandidateBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var onCandidateClick: (MozcCandidateItem) -> Unit = {}
    var onCandidateLongClick: (MozcCandidateItem) -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onCycleTheme: () -> Unit = {}
    var onToggleOneHanded: () -> Unit = {}
    var onOpenClipboard: () -> Unit = {}
    var onOpenTextEditing: () -> Unit = {}
    var onToggleIncognito: () -> Unit = {}
    var onExpandChanged: (Boolean) -> Unit = {}
    var onHasCandidatesChanged: (Boolean) -> Unit = {}

    private enum class LayoutMode {
        SINGLE_ROW,
        TWO_ROW,
        EXPANDED_GRID,
    }

    data class PackedCell(
        val index: Int,
        val item: MozcCandidateItem,
        val widthPx: Int,
        val textScaleX: Float,
    )

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.forNightMode(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )

    private var candidatesExpanded = false
    private var twoRowMode = true
    private var incognitoActive = false
    private var activeLayoutMode = LayoutMode.SINGLE_ROW
    private var items: List<MozcCandidateItem> = emptyList()
    private var packedRows: List<List<PackedCell>> = emptyList()
    private var focusedIndex: Int = -1
    private var customTypeface: Typeface? = null

    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15.5f, resources.displayMetrics)
    }

    private val quickMenuRow: LinearLayout
    private val inlineScrollView: HorizontalScrollView
    private val inlineRow: LinearLayout
    private val settingsBtn: ImageButton
    private val themeBtn: ImageButton
    private val oneHandedBtn: ImageButton
    private val clipboardBtn: ImageButton
    private val textEditingBtn: ImageButton
    private val incognitoBtn: ImageButton
    private val recyclerView: RecyclerView
    private val expandBtn: ImageButton
    private val singleRowAdapter = SingleRowAdapter()
    private val rowGroupedAdapter = RowGroupedCandidateAdapter()

    init {
        setPadding(dp(4), dp(2), dp(4), dp(2))

        settingsBtn = createIconButton(R.drawable.ic_settings_24, R.string.toolbar_settings) {
            onOpenSettings()
        }
        themeBtn = createIconButton(R.drawable.ic_palette_24, R.string.toolbar_theme) {
            onCycleTheme()
        }
        oneHandedBtn = createIconButton(R.drawable.ic_one_handed_24, R.string.toolbar_one_handed) {
            onToggleOneHanded()
        }
        clipboardBtn = createIconButton(R.drawable.ic_clipboard_24, R.string.toolbar_clipboard) {
            onOpenClipboard()
        }
        textEditingBtn = createIconButton(R.drawable.ic_text_select_24, R.string.toolbar_text_editing) {
            onOpenTextEditing()
        }
        incognitoBtn = createIconButton(R.drawable.ic_incognito_24, R.string.toolbar_incognito) {
            onToggleIncognito()
        }

        quickMenuRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(settingsBtn)
            addView(themeBtn)
            addView(oneHandedBtn)
            addView(clipboardBtn)
            addView(textEditingBtn)
            addView(incognitoBtn)
        }

        recyclerView = RecyclerView(context).apply {
            itemAnimator = null
            overScrollMode = OVER_SCROLL_NEVER
            layoutManager = createSingleRowLayoutManager()
            this.adapter = singleRowAdapter
            addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                val newW = right - left
                val oldW = oldRight - oldLeft
                if (newW > 0 && newW != oldW && activeLayoutMode != LayoutMode.SINGLE_ROW) {
                    post {
                        if (activeLayoutMode != LayoutMode.SINGLE_ROW && width > 0) {
                            rebuildRows(width)
                            rowGroupedAdapter.notifyDataSetChanged()
                        }
                    }
                }
            }
        }

        expandBtn = createIconButton(R.drawable.ic_expand_more_24, R.string.candidate_expand) {
            setExpanded(!candidatesExpanded)
        }.apply {
            isVisible = false
        }

        addView(
            recyclerView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            quickMenuRow,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL or Gravity.START),
        )

        inlineRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        inlineScrollView = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            overScrollMode = OVER_SCROLL_NEVER
            isVisible = false
            addView(
                inlineRow,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
        addView(
            inlineScrollView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            expandBtn,
            LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(2)
                marginEnd = dp(2)
            },
        )

        updateQuickMenuVisibility()
        applyPalette()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyPalette()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        measurePaint.typeface = Typeface.create(typeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
        if (activeLayoutMode != LayoutMode.SINGLE_ROW) {
            rebuildRows()
            rowGroupedAdapter.notifyDataSetChanged()
        } else {
            singleRowAdapter.notifyDataSetChanged()
        }
    }

    fun setOneHandedActive(active: Boolean) {
        oneHandedBtn.setImageResource(
            if (active) R.drawable.ic_one_handed_active_24 else R.drawable.ic_one_handed_24,
        )
    }

    fun setIncognitoActive(active: Boolean) {
        if (incognitoActive == active) return
        incognitoActive = active
        updateIncognitoButtonStyle()
    }

    fun setTwoRowMode(enabled: Boolean) {
        if (twoRowMode == enabled) return
        twoRowMode = enabled
        updateLayoutManagerIfNeeded()
        if (activeLayoutMode != LayoutMode.SINGLE_ROW) {
            rebuildRows()
            rowGroupedAdapter.notifyDataSetChanged()
        } else {
            singleRowAdapter.notifyDataSetChanged()
        }
    }

    val hasCandidates: Boolean
        get() = items.isNotEmpty()

    private var currentInlineViews: List<View> = emptyList()

    fun setInlineSuggestions(views: List<View>) {
        if (views.size == currentInlineViews.size && views.indices.all { views[it] === currentInlineViews[it] }) {
            updateQuickMenuVisibility()
            return
        }
        currentInlineViews = views
        inlineRow.removeAllViews()
        for (view in views) {
            val existingLp = view.layoutParams
            val w = existingLp?.width?.takeIf { it > 0 } ?: ViewGroup.LayoutParams.WRAP_CONTENT
            val h = existingLp?.height?.takeIf { it > 0 } ?: dp(38)
            (view.parent as? ViewGroup)?.removeView(view)
            inlineRow.addView(
                view,
                LinearLayout.LayoutParams(w, h).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                },
            )
        }
        inlineScrollView.scrollTo(0, 0)
        updateQuickMenuVisibility()
    }

    fun clearInlineSuggestions() {
        if (inlineRow.childCount > 0 || currentInlineViews.isNotEmpty()) {
            setInlineSuggestions(emptyList())
        }
    }

    fun submitCandidates(candidates: List<MozcCandidateItem>, focusedIndex: Int = -1) {
        val hadCandidates = this.items.isNotEmpty()
        this.items = candidates
        this.focusedIndex = focusedIndex
        if (candidates.isEmpty() && candidatesExpanded) {
            setExpanded(false)
        }
        expandBtn.isVisible = candidates.isNotEmpty()
        updateQuickMenuVisibility()
        updateLayoutManagerIfNeeded()

        if (activeLayoutMode == LayoutMode.SINGLE_ROW) {
            packedRows = emptyList()
            singleRowAdapter.notifyDataSetChanged()
            if (candidates.isNotEmpty()) {
                recyclerView.scrollToPosition(focusedIndex.coerceAtLeast(0).coerceAtMost(candidates.lastIndex))
            }
        } else {
            rebuildRows()
            rowGroupedAdapter.notifyDataSetChanged()
            if (packedRows.isNotEmpty()) {
                val targetIndex = if (focusedIndex >= 0) focusedIndex else 0
                val targetRow = packedRows.indexOfFirst { row -> row.any { it.index == targetIndex } }
                    .coerceAtLeast(0)
                recyclerView.scrollToPosition(targetRow)
            }
        }

        val nowHasCandidates = candidates.isNotEmpty()
        if (hadCandidates != nowHasCandidates) {
            onHasCandidatesChanged(nowHasCandidates)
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
        updateLayoutManagerIfNeeded()
        if (activeLayoutMode != LayoutMode.SINGLE_ROW) {
            rebuildRows()
            rowGroupedAdapter.notifyDataSetChanged()
        } else {
            singleRowAdapter.notifyDataSetChanged()
        }
        onExpandChanged(expanded)
    }

    val isExpanded: Boolean
        get() = candidatesExpanded

    private fun desiredLayoutMode(): LayoutMode = when {
        candidatesExpanded -> LayoutMode.EXPANDED_GRID
        twoRowMode && items.isNotEmpty() -> LayoutMode.TWO_ROW
        else -> LayoutMode.SINGLE_ROW
    }

    private fun updateLayoutManagerIfNeeded() {
        val desired = desiredLayoutMode()
        if (desired == activeLayoutMode) return
        activeLayoutMode = desired
        recyclerView.recycledViewPool.clear()
        val rvLp = recyclerView.layoutParams as LayoutParams
        if (desired == LayoutMode.SINGLE_ROW) {
            rvLp.marginEnd = if (items.isNotEmpty()) dp(40) else 0
            recyclerView.layoutParams = rvLp
            recyclerView.layoutManager = createSingleRowLayoutManager()
            recyclerView.swapAdapter(singleRowAdapter, true)
        } else {
            rvLp.marginEnd = 0
            recyclerView.layoutParams = rvLp
            recyclerView.layoutManager = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
            recyclerView.swapAdapter(rowGroupedAdapter, true)
        }
    }

    private fun createSingleRowLayoutManager(): RecyclerView.LayoutManager =
        LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)

    private fun rebuildRows(explicitWidthPx: Int = recyclerView.width) {
        val availableWidth = if (explicitWidthPx > 0) {
            explicitWidthPx
        } else {
            (resources.displayMetrics.widthPixels - dp(8)).coerceAtLeast(dp(200))
        }
        val arrowReserve = CandidateRowPacker.row0ArrowReservePx(availableWidth) { dp(it) }
        val expandLp = expandBtn.layoutParams as LayoutParams
        val targetMarginEnd = ((arrowReserve - dp(34)) / 2).coerceAtLeast(0)
        if (expandLp.marginEnd != targetMarginEnd) {
            expandLp.marginEnd = targetMarginEnd
            expandBtn.layoutParams = expandLp
        }
        packedRows = packIntoJustifiedRows(
            candidates = items,
            fullWidthPx = availableWidth,
            firstRowRightReservePx = arrowReserve,
            measureTextWidth = { measurePaint.measureText(it) },
            dp = { dp(it) },
        )
    }

    private fun updateQuickMenuVisibility() {
        val hasInline = inlineRow.childCount > 0
        quickMenuRow.isVisible = items.isEmpty() && !hasInline
        inlineScrollView.isVisible = items.isEmpty() && hasInline
        recyclerView.isVisible = items.isNotEmpty()
        if (activeLayoutMode == LayoutMode.SINGLE_ROW) {
            val rvLp = recyclerView.layoutParams as LayoutParams
            val targetMarginEnd = if (items.isNotEmpty()) dp(40) else 0
            if (rvLp.marginEnd != targetMarginEnd) {
                rvLp.marginEnd = targetMarginEnd
                recyclerView.layoutParams = rvLp
            }
        }
    }

    private fun applyPalette() {
        setBackgroundColor(palette.background)
        val tint = palette.toolbarIcon
        listOf(settingsBtn, themeBtn, oneHandedBtn, clipboardBtn, textEditingBtn).forEach { btn ->
            btn.setColorFilter(tint)
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(palette.specialKey, 150))
            }
        }
        updateIncognitoButtonStyle()
        expandBtn.setColorFilter(tint)
        expandBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(palette.specialKey, 55))
        }
        singleRowAdapter.notifyDataSetChanged()
        rowGroupedAdapter.notifyDataSetChanged()
    }

    private fun updateIncognitoButtonStyle() {
        incognitoBtn.setColorFilter(if (incognitoActive) palette.enterText else palette.toolbarIcon)
        incognitoBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                if (incognitoActive) {
                    palette.accent
                } else {
                    ColorUtils.setAlphaComponent(palette.specialKey, 150)
                },
            )
        }
    }

    private fun createIconButton(iconRes: Int, contentDescRes: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(iconRes)
            contentDescription = context.getString(contentDescRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val size = dp(34)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { onClick() }
        }

    private inner class SingleRowAdapter : RecyclerView.Adapter<SingleCandidateHolder>() {
        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SingleCandidateHolder {
            val container = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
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
                layoutParams = LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    dp(34),
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
            }
            val divider = View(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(1).coerceAtLeast(1), dp(18))
            }
            container.addView(tv)
            container.addView(divider)
            return SingleCandidateHolder(container, tv, divider)
        }

        override fun onBindViewHolder(holder: SingleCandidateHolder, position: Int) {
            val item = items[position]
            val isFocused = position == focusedIndex || (focusedIndex < 0 && position == 0)
            holder.textView.text = if (item.description.isNotEmpty()) {
                SpannableStringBuilder(item.value).apply {
                    val start = length
                    append(" ").append(item.description)
                    setSpan(RelativeSizeSpan(0.62f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(ForegroundColorSpan(palette.subText), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else {
                item.value
            }
            holder.textView.setTextColor(palette.text)
            val baseTf = customTypeface ?: Typeface.SANS_SERIF
            holder.textView.typeface = if (isFocused) Typeface.create(baseTf, Typeface.BOLD) else baseTf
            holder.textView.background = if (isFocused) {
                GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(palette.candidateHighlight)
                }
            } else {
                null
            }
            holder.textView.setOnClickListener { onCandidateClick(item) }
            holder.textView.setOnLongClickListener {
                onCandidateLongClick(item)
                true
            }
            holder.divider.setBackgroundColor(palette.candidateDivider)
            holder.divider.isVisible = position < items.lastIndex
        }
    }

    private inner class RowGroupedCandidateAdapter : RecyclerView.Adapter<RowHolder>() {
        override fun getItemCount(): Int = packedRows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val wrapper = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(38),
                )
            }
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                )
            }
            wrapper.addView(row)
            return RowHolder(wrapper, row)
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val rowLayout = holder.rowLayout
            rowLayout.removeAllViews()
            rowLayout.setPadding(0, 0, 0, 0)
            val rowItems = packedRows[position]
            val divW = dp(1).coerceAtLeast(1)
            rowItems.forEachIndexed { idxInRow, cellSpec ->
                val isFocused = cellSpec.index == focusedIndex || (focusedIndex < 0 && cellSpec.index == 0)
                val cell = LinearLayout(rowLayout.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(2), dp(4), dp(2))
                    layoutParams = LinearLayout.LayoutParams(
                        cellSpec.widthPx,
                        dp(30),
                    )
                    background = if (isFocused) {
                        GradientDrawable().apply {
                            cornerRadius = dp(8).toFloat()
                            setColor(palette.candidateHighlight)
                        }
                    } else {
                        null
                    }
                    setOnClickListener { onCandidateClick(cellSpec.item) }
                    setOnLongClickListener {
                        onCandidateLongClick(cellSpec.item)
                        true
                    }
                }
                val tv = TextView(rowLayout.context).apply {
                    text = cellSpec.item.value
                    setTextColor(palette.text)
                    val baseTf = customTypeface ?: Typeface.SANS_SERIF
                    typeface = if (isFocused) Typeface.create(baseTf, Typeface.BOLD) else baseTf
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    textScaleX = cellSpec.textScaleX
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                }
                cell.addView(tv)
                if (cellSpec.item.description.isNotEmpty()) {
                    val desc = TextView(rowLayout.context).apply {
                        text = cellSpec.item.description
                        setTextColor(palette.subText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        maxWidth = dp(72)
                        setPadding(dp(3), dp(6), 0, 0)
                    }
                    cell.addView(desc)
                }
                rowLayout.addView(cell)

                if (idxInRow < rowItems.lastIndex) {
                    val vDiv = View(rowLayout.context).apply {
                        setBackgroundColor(palette.candidateDivider)
                        layoutParams = LinearLayout.LayoutParams(divW, dp(18))
                    }
                    rowLayout.addView(vDiv)
                }
            }
        }
    }

    private class SingleCandidateHolder(
        view: View,
        val textView: TextView,
        val divider: View,
    ) : RecyclerView.ViewHolder(view)

    private class RowHolder(
        view: View,
        val rowLayout: LinearLayout,
    ) : RecyclerView.ViewHolder(view)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        internal fun packIntoJustifiedRows(
            candidates: List<MozcCandidateItem>,
            fullWidthPx: Int,
            firstRowRightReservePx: Int,
            measureTextWidth: (String) -> Float,
            dp: (Int) -> Int,
        ): List<List<PackedCell>> = CandidateRowPacker.packIntoJustifiedRows(
            candidates = candidates,
            fullWidthPx = fullWidthPx,
            firstRowRightReservePx = firstRowRightReservePx,
            measureTextWidth = measureTextWidth,
            dp = dp,
        )
    }
}
