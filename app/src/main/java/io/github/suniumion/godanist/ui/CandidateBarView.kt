package io.github.suniumion.godanist.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.SurfaceControl
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.inline.InlineContentView
import androidx.annotation.RequiresApi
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

    internal data class BarVisibilityState(
        val showQuickMenu: Boolean,
        val showInlineScroll: Boolean,
        val showCandidates: Boolean,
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
    private val density = resources.displayMetrics.density
    private var customTypeface: Typeface? = null
    private var currentInlineViews: List<View> = emptyList()
    private val activeInlineSurfaceViews = LinkedHashSet<View>()
    private var clipboardSuggestionTexts: List<String> = emptyList()
    private var onClipboardSuggestionSelect: (String) -> Unit = {}
    private var onClipboardSuggestionDismiss: () -> Unit = {}

    // Intentionally bold so width estimation acts as a safe upper bound when a candidate becomes focused/bold.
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
    private val singleRowAdapter = SingleRowCandidateAdapter(
        itemsProvider = { items },
        focusedIndexProvider = { focusedIndex },
        paletteProvider = { palette },
        typefaceProvider = { customTypeface },
        onCandidateClick = { onCandidateClick(it) },
        onCandidateLongClick = { onCandidateLongClick(it) },
    )
    private val rowGroupedAdapter = RowGroupedCandidateAdapter(
        packedRowsProvider = { packedRows },
        focusedIndexProvider = { focusedIndex },
        paletteProvider = { palette },
        typefaceProvider = { customTypeface },
        onCandidateClick = { onCandidateClick(it) },
        onCandidateLongClick = { onCandidateLongClick(it) },
    )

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
            recyclerView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            inlineScrollView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            quickMenuRow,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL or Gravity.START),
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
        if (currentInlineViews.isEmpty() && clipboardSuggestionTexts.isNotEmpty()) {
            rebuildInlineRow()
        }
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

    val currentCandidates: List<MozcCandidateItem>
        get() = items

    fun setInlineSuggestions(views: List<View>) {
        if (views.size == currentInlineViews.size && views.indices.all { views[it] === currentInlineViews[it] }) {
            updateQuickMenuVisibility()
            return
        }
        detachInlineSurfaceCallbacks(currentInlineViews)
        currentInlineViews = views
        rebuildInlineRow()
        updateQuickMenuVisibility()
    }

    fun clearInlineSuggestions() {
        if (currentInlineViews.isNotEmpty()) {
            setInlineSuggestions(emptyList())
        }
    }

    fun setClipboardSuggestions(
        texts: List<String>,
        onSelect: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        clipboardSuggestionTexts = texts
        onClipboardSuggestionSelect = onSelect
        onClipboardSuggestionDismiss = onDismiss
        if (currentInlineViews.isEmpty()) {
            rebuildInlineRow()
            updateQuickMenuVisibility()
        }
    }

    fun clearClipboardSuggestions() {
        if (clipboardSuggestionTexts.isEmpty()) return
        clipboardSuggestionTexts = emptyList()
        if (currentInlineViews.isEmpty()) {
            rebuildInlineRow()
            updateQuickMenuVisibility()
        }
    }

    private fun rebuildInlineRow() {
        inlineRow.removeAllViews()
        if (currentInlineViews.isNotEmpty()) {
            for (view in currentInlineViews) {
                val existingLp = view.layoutParams
                val w = existingLp?.width?.takeIf { it > 0 } ?: ViewGroup.LayoutParams.WRAP_CONTENT
                val h = existingLp?.height?.takeIf { it > 0 } ?: dp(38)
                (view.parent as? ViewGroup)?.removeView(view)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && view is InlineContentView) {
                    attachInlineSurfaceCallback(view)
                }
                inlineRow.addView(
                    view,
                    LinearLayout.LayoutParams(w, h).apply {
                        marginStart = dp(4)
                        marginEnd = dp(4)
                    },
                )
            }
            inlineScrollView.scrollTo(0, 0)
            return
        }

        if (clipboardSuggestionTexts.isEmpty()) return

        val dismissBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(palette.toolbarIcon)
            contentDescription = context.getString(R.string.clipboard_dismiss_inline)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(palette.specialKey, 150))
            }
            setOnClickListener { onClipboardSuggestionDismiss() }
        }
        inlineRow.addView(
            dismissBtn,
            LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                marginStart = dp(2)
                marginEnd = dp(4)
            },
        )

        val baseTf = customTypeface ?: Typeface.SANS_SERIF
        clipboardSuggestionTexts.forEachIndexed { idx, rawText ->
            val displayText = rawText.replace(Regex("\\s+"), " ").trim()
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(4), dp(12), dp(4))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(palette.candidateHighlight)
                    setStroke(dp(1).coerceAtLeast(1), palette.candidateDivider)
                }
                setOnClickListener { onClipboardSuggestionSelect(rawText) }
            }
            if (idx == 0) {
                val icon = ImageView(context).apply {
                    setImageResource(R.drawable.ic_clipboard_24)
                    setColorFilter(palette.toolbarIcon)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }
                chip.addView(
                    icon,
                    LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                        marginEnd = dp(5)
                    },
                )
            }
            val label = TextView(context).apply {
                text = displayText
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = dp(200)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(palette.text)
                typeface = baseTf
            }
            chip.addView(label)
            inlineRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(32),
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(4)
                },
            )
        }
        inlineScrollView.scrollTo(0, 0)
    }

    fun submitCandidates(
        candidates: List<MozcCandidateItem>,
        focusedIndex: Int = -1,
        collapseIfExpanded: Boolean = false,
    ) {
        val hadCandidates = this.items.isNotEmpty()
        this.items = candidates
        this.focusedIndex = focusedIndex
        val shouldCollapse = (candidates.isEmpty() || collapseIfExpanded) && candidatesExpanded
        if (shouldCollapse) {
            candidatesExpanded = false
            updateExpandButtonVisual(expanded = false)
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
        if (shouldCollapse) {
            onExpandChanged(false)
        }
        if (hadCandidates != nowHasCandidates) {
            onHasCandidatesChanged(nowHasCandidates)
        }
    }

    fun setExpanded(expanded: Boolean) {
        if (candidatesExpanded == expanded) return
        candidatesExpanded = expanded
        updateExpandButtonVisual(expanded)
        updateLayoutManagerIfNeeded()
        if (activeLayoutMode != LayoutMode.SINGLE_ROW) {
            rebuildRows()
            rowGroupedAdapter.notifyDataSetChanged()
        } else {
            singleRowAdapter.notifyDataSetChanged()
        }
        onExpandChanged(expanded)
    }

    private fun updateExpandButtonVisual(expanded: Boolean) {
        expandBtn.setImageResource(
            if (expanded) R.drawable.ic_expand_less_24 else R.drawable.ic_expand_more_24,
        )
        expandBtn.contentDescription = context.getString(
            if (expanded) R.string.candidate_collapse else R.string.candidate_expand,
        )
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

    private fun isInlineContentView(view: View): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && view is InlineContentView

    private fun runOnUiThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            post(action)
        }
    }

    private fun detachInlineSurfaceCallbacks(views: List<View>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            for (view in views) {
                if (view is InlineContentView) {
                    view.setSurfaceControlCallback(null)
                }
            }
        }
        activeInlineSurfaceViews.clear()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun attachInlineSurfaceCallback(view: InlineContentView) {
        view.setSurfaceControlCallback(
            object : InlineContentView.SurfaceControlCallback {
                override fun onCreated(surfaceControl: SurfaceControl) {
                    runOnUiThread {
                        if (currentInlineViews.any { it === view } && activeInlineSurfaceViews.add(view)) {
                            updateQuickMenuVisibility()
                        }
                    }
                }

                override fun onDestroyed(surfaceControl: SurfaceControl) {
                    runOnUiThread {
                        if (activeInlineSurfaceViews.remove(view)) {
                            updateQuickMenuVisibility()
                        }
                    }
                }
            },
        )
    }

    private fun updateQuickMenuVisibility() {
        val hasInlineChildren = inlineRow.childCount > 0
        val hasReadyInlineContent = when {
            currentInlineViews.isNotEmpty() -> currentInlineViews.any { v ->
                !isInlineContentView(v) || activeInlineSurfaceViews.contains(v)
            }
            else -> hasInlineChildren
        }
        val visibility = computeBarVisibility(
            hasCandidates = items.isNotEmpty(),
            hasInlineChildren = hasInlineChildren,
            hasReadyInlineContent = hasReadyInlineContent,
        )
        quickMenuRow.isVisible = visibility.showQuickMenu
        inlineScrollView.isVisible = visibility.showInlineScroll
        recyclerView.isVisible = visibility.showCandidates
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
        if (currentInlineViews.isEmpty() && clipboardSuggestionTexts.isNotEmpty()) {
            rebuildInlineRow()
        }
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

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        internal fun computeBarVisibility(
            hasCandidates: Boolean,
            hasInlineChildren: Boolean,
            hasReadyInlineContent: Boolean,
        ): BarVisibilityState = BarVisibilityState(
            showQuickMenu = !hasCandidates && !hasReadyInlineContent,
            showInlineScroll = !hasCandidates && hasInlineChildren,
            showCandidates = hasCandidates,
        )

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
