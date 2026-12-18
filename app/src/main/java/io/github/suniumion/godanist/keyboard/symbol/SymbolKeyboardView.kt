package io.github.suniumion.godanist.keyboard.symbol

import android.content.Context
import android.graphics.Typeface
import io.github.suniumion.godanist.ui.dp
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.keyboard.common.KeyRepeatController
import io.github.suniumion.godanist.keyboard.common.KeyboardActionKeyView
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette

enum class SymbolCommand {
    BACK_TO_PREVIOUS,
    BACKSPACE,
    SPACE,
    ENTER,
    TOGGLE_PAGE,
}

class SymbolKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), KeyboardAppearanceTarget {

    var enterAction: EnterAction = EnterAction.NEWLINE

    override var showKeyBorders: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            applyThemeToStaticChrome()
            gridAdapter.notifyDataSetChanged()
        }

    var recordHistory: Boolean = false

    var onLiteral: (String) -> Unit = {}
    var onDirectLiteral: (String) -> Unit = {}
    var onCommand: (SymbolCommand) -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
    private var customTypeface: Typeface? = null
    private val historyStore = SymbolHistoryStore(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private var activeMajor: SymbolMajorCategory = SymbolMajorCategory.SYMBOLS
    private val selectedSubIndexByMajor = mutableMapOf(
        SymbolMajorCategory.SYMBOLS to 0,
        SymbolMajorCategory.KAOMOJI to 0,
        SymbolMajorCategory.EMOJI to 0,
    )

    private var currentItems: List<String> = emptyList()
    private var currentDirectCommit: Boolean = false

    private val subTabScrollView: HorizontalScrollView
    private val subTabRow: LinearLayout
    private val subTabDivider: View
    private val contentFrame: FrameLayout
    private val recyclerView: RecyclerView
    private val emptyHistoryView: TextView
    private val bottomBarDivider: View
    private val bottomBar: LinearLayout
    private val backButton: TextView
    private val majorTabButtons = LinkedHashMap<SymbolMajorCategory, TextView>()
    private val backspaceButton: KeyboardActionKeyView

    private val gridLayoutManager: GridLayoutManager
    private val gridAdapter = SymbolGridAdapter()

    private val backspaceRepeat = KeyRepeatController(this) {
        onInteraction()
        onStepFeedback()
        onCommand(SymbolCommand.BACKSPACE)
    }

    init {
        orientation = VERTICAL
        setPadding(0, dp(2), 0, dp(4))

        subTabScrollView = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
        }
        subTabRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }
        subTabScrollView.addView(
            subTabRow,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
        )
        addView(subTabScrollView, LayoutParams(LayoutParams.MATCH_PARENT, dp(SUB_TAB_HEIGHT_DP)))

        subTabDivider = View(context)
        addView(subTabDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        contentFrame = FrameLayout(context)
        gridLayoutManager = GridLayoutManager(context, GRID_SPAN_COUNT).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    val item = currentItems.getOrNull(position) ?: return 1
                    return if (isWideCell(item)) 2 else 1
                }
            }
        }
        recyclerView = RecyclerView(context).apply {
            layoutManager = gridLayoutManager
            adapter = gridAdapter
            clipToPadding = false
            setPadding(dp(4), dp(4), dp(4), dp(4))
            overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        contentFrame.addView(
            recyclerView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        emptyHistoryView = TextView(context).apply {
            text = "最近使った記号・顔文字・絵文字がここに表示されます"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            visibility = View.GONE
        }
        contentFrame.addView(
            emptyHistoryView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(contentFrame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        bottomBarDivider = View(context)
        addView(bottomBarDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), 0)
        }

        backButton = TextView(context).apply {
            text = "戻る"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onCommand(SymbolCommand.BACK_TO_PREVIOUS)
            }
        }
        bottomBar.addView(
            backButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        for (category in SymbolMajorCategory.entries) {
            val tab = TextView(context).apply {
                text = category.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 1
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    selectMajorCategory(category)
                }
            }
            majorTabButtons[category] = tab
            bottomBar.addView(
                tab,
                LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                },
            )
        }

        backspaceButton = KeyboardActionKeyView(context, isEnter = false).apply {
            contentDescription = "Backspace"
            backspaceRepeat.attachToTouchView(this) {
                onInteraction()
                onKeyTouchFeedback()
                onCommand(SymbolCommand.BACKSPACE)
            }
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(BOTTOM_BAR_HEIGHT_DP)))

        setPalette(palette)
        reloadCurrentCategory()
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyThemeToStaticChrome()
        rebuildSubTabs()
        updateMajorTabStyles()
        gridAdapter.notifyDataSetChanged()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        val base = typeface ?: Typeface.DEFAULT
        backButton.typeface = base
        emptyHistoryView.typeface = base
        rebuildSubTabs()
        updateMajorTabStyles()
        gridAdapter.notifyDataSetChanged()
    }

    fun refreshHistory() {
        if (activeMajor == SymbolMajorCategory.HISTORY) {
            reloadCurrentCategory()
        }
    }

    fun clearHistory() {
        historyStore.clear()
        refreshHistory()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            cancelBackspaceRepeat()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            cancelBackspaceRepeat()
        }
    }

    override fun onDetachedFromWindow() {
        cancelBackspaceRepeat()
        super.onDetachedFromWindow()
    }

    private fun selectMajorCategory(category: SymbolMajorCategory) {
        if (activeMajor == category) return
        activeMajor = category
        reloadCurrentCategory()
        updateMajorTabStyles()
    }

    private fun reloadCurrentCategory() {
        val subCategories = SymbolCatalog.subCategoriesFor(activeMajor)
        val hasSubTabs = subCategories.isNotEmpty()

        subTabScrollView.visibility = if (hasSubTabs) View.VISIBLE else View.GONE
        subTabDivider.visibility = if (hasSubTabs) View.VISIBLE else View.GONE

        if (activeMajor == SymbolMajorCategory.HISTORY) {
            currentItems = historyStore.getHistory()
            currentDirectCommit = false
            emptyHistoryView.visibility = if (currentItems.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (currentItems.isEmpty()) View.GONE else View.VISIBLE
        } else {
            val selectedIdx = (selectedSubIndexByMajor[activeMajor] ?: 0)
                .coerceIn(0, (subCategories.size - 1).coerceAtLeast(0))
            selectedSubIndexByMajor[activeMajor] = selectedIdx
            val sub = subCategories.getOrNull(selectedIdx)
            currentItems = sub?.items.orEmpty()
            currentDirectCommit = sub?.directCommit ?: false
            emptyHistoryView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
        }

        rebuildSubTabs()
        gridAdapter.notifyDataSetChanged()
        recyclerView.scrollToPosition(0)
    }

    private fun rebuildSubTabs() {
        subTabRow.removeAllViews()
        val subCategories = SymbolCatalog.subCategoriesFor(activeMajor)
        if (subCategories.isEmpty()) return

        val selectedIdx = (selectedSubIndexByMajor[activeMajor] ?: 0)
            .coerceIn(0, subCategories.lastIndex)

        subCategories.forEachIndexed { index, sub ->
            val selected = index == selectedIdx
            val chip = TextView(context).apply {
                text = sub.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(12), dp(4), dp(12), dp(4))
                setTextColor(if (selected) palette.text else palette.subText)
                val baseTf = customTypeface ?: Typeface.DEFAULT
                typeface = if (selected) Typeface.create(baseTf, Typeface.BOLD) else baseTf
                background = if (selected) {
                    KeyboardViewUtils.roundedRectDrawable(palette.candidateHighlight, dp(14).toFloat(), strokeColor = palette.accent, strokeWidth = dp(1))
                } else {
                    KeyboardViewUtils.roundedRectDrawable(0x00000000, dp(14).toFloat())
                }
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    selectedSubIndexByMajor[activeMajor] = index
                    reloadCurrentCategory()
                }
            }
            subTabRow.addView(
                chip,
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                },
            )
        }
    }

    private fun updateMajorTabStyles() {
        for ((category, tab) in majorTabButtons) {
            val selected = category == activeMajor
            tab.setTextColor(if (selected) palette.text else palette.subText)
            val baseTf = customTypeface ?: Typeface.DEFAULT
            tab.typeface = if (selected) Typeface.create(baseTf, Typeface.BOLD) else baseTf
            tab.background = if (selected) {
                KeyboardViewUtils.roundedRectDrawable(
                    palette.candidateHighlight,
                    dp(8).toFloat(),
                    strokeColor = palette.accent,
                    strokeWidth = dp(1),
                )
            } else {
                keyBackground(
                    normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
                    pressedColor = palette.specialKeyPressed,
                )
            }
        }
    }

    private fun applyThemeToStaticChrome() {
        setBackgroundColor(palette.background)
        subTabDivider.setBackgroundColor(palette.candidateDivider)
        bottomBarDivider.setBackgroundColor(palette.candidateDivider)
        emptyHistoryView.setTextColor(palette.subText)

        backButton.setTextColor(palette.text)
        backButton.background = keyBackground(
            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
            pressedColor = palette.specialKeyPressed,
        )

        backspaceButton.palette = palette
        backspaceButton.showKeyBorders = showKeyBorders
        backspaceButton.background = keyBackground(
            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
            pressedColor = palette.specialKeyPressed,
        )
    }

    fun cancelBackspaceRepeat() {
        backspaceRepeat.cancel()
    }

    private fun isWideCell(item: String): Boolean {
        if (activeMajor == SymbolMajorCategory.KAOMOJI) return true
        return item.length >= 3 && !SymbolCatalog.isDirectCommitSymbol(item) ||
            (SymbolCatalog.isDirectCommitSymbol(item) && item.codePointCount(0, item.length) >= 3 && !item.contains('\uFE0F'))
    }

    private fun keyBackground(normalColor: Int, pressedColor: Int) =
        KeyboardViewUtils.roundedStateDrawable(
            normalColor = normalColor,
            pressedColor = pressedColor,
            radiusPx = dp(7).toFloat(),
        )

    private inner class SymbolGridAdapter : RecyclerView.Adapter<SymbolGridAdapter.CellHolder>() {

        inner class CellHolder(val label: TextView) : RecyclerView.ViewHolder(label)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CellHolder {
            val cell = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isClickable = true
                isFocusable = true
                val lp = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    dp(CELL_HEIGHT_DP),
                ).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                layoutParams = lp
            }
            return CellHolder(cell)
        }

        override fun getItemCount(): Int = currentItems.size

        override fun onBindViewHolder(holder: CellHolder, position: Int) {
            val item = currentItems[position]
            val wide = isWideCell(item)
            holder.label.apply {
                text = item
                setTextColor(palette.text)
                typeface = customTypeface ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (wide) 13.5f else 19f)
                setPadding(if (wide) dp(6) else dp(2), 0, if (wide) dp(6) else dp(2), 0)
                background = keyBackground(
                    normalColor = if (showKeyBorders) palette.key else 0x00000000,
                    pressedColor = palette.keyPressed,
                )
                setOnClickListener {
                    onInteraction()
                    onKeyTouchFeedback()
                    if (recordHistory) {
                        historyStore.record(item)
                    }
                    if (currentDirectCommit || SymbolCatalog.isDirectCommitSymbol(item)) {
                        onDirectLiteral(item)
                    } else {
                        onLiteral(item)
                    }
                }
            }
        }
    }

    companion object {
        const val PREFS_NAME = SymbolHistoryStore.PREFS_NAME
        private const val GRID_SPAN_COUNT = 6
        private const val SUB_TAB_HEIGHT_DP = 38
        private const val BOTTOM_BAR_HEIGHT_DP = 46
        private const val CELL_HEIGHT_DP = 42
    }
}
