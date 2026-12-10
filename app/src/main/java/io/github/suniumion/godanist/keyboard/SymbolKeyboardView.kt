package io.github.suniumion.godanist.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons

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
) : LinearLayout(context, attrs) {

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterButton.invalidate()
        }

    var showKeyBorders: Boolean = true
        set(value) {
            field = value
            applyThemeToStaticChrome()
            gridAdapter.notifyDataSetChanged()
        }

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
    private val backspaceButton: IconActionView
    private val enterButton: IconActionView

    private val gridLayoutManager: GridLayoutManager
    private val gridAdapter = SymbolGridAdapter()

    private val repeatRunnable = object : Runnable {
        override fun run() {
            if (!isBackspacePressed) return
            onInteraction()
            onStepFeedback()
            onCommand(SymbolCommand.BACKSPACE)
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }
    private var isBackspacePressed = false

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

        backspaceButton = IconActionView(context, isEnter = false).apply {
            contentDescription = "Backspace"
            setupBackspaceTouchListener(this)
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.0f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        enterButton = IconActionView(context, isEnter = true).apply {
            contentDescription = "Enter"
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onCommand(SymbolCommand.ENTER)
            }
        }
        bottomBar.addView(
            enterButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.15f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(BOTTOM_BAR_HEIGHT_DP)))

        setPalette(palette)
        reloadCurrentCategory()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyThemeToStaticChrome()
        rebuildSubTabs()
        updateMajorTabStyles()
        gridAdapter.notifyDataSetChanged()
    }

    fun setKeyboardFont(typeface: Typeface?) {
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
                typeface = if (selected) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
                background = if (selected) {
                    roundedDrawable(palette.candidateHighlight, dp(14).toFloat(), strokeColor = palette.accent, strokeWidth = dp(1))
                } else {
                    roundedDrawable(0x00000000, dp(14).toFloat())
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
            tab.typeface = if (selected) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            tab.background = if (selected) {
                roundedDrawable(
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

        backspaceButton.background = keyBackground(
            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
            pressedColor = palette.specialKeyPressed,
        )
        backspaceButton.invalidate()

        enterButton.background = if (showKeyBorders) {
            keyBackground(
                normalColor = palette.enterKey,
                pressedColor = palette.enterKeyPressed,
            )
        } else {
            null
        }
        enterButton.invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBackspaceTouchListener(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    isBackspacePressed = true
                    onInteraction()
                    onKeyTouchFeedback()
                    onCommand(SymbolCommand.BACKSPACE)
                    removeCallbacks(repeatRunnable)
                    postDelayed(repeatRunnable, REPEAT_INITIAL_DELAY_MS)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    cancelBackspaceRepeat()
                    true
                }

                else -> false
            }
        }
    }

    private fun cancelBackspaceRepeat() {
        isBackspacePressed = false
        removeCallbacks(repeatRunnable)
    }

    private fun isWideCell(item: String): Boolean {
        if (activeMajor == SymbolMajorCategory.KAOMOJI) return true
        return item.length >= 3 && !SymbolCatalog.isDirectCommitSymbol(item) ||
            (SymbolCatalog.isDirectCommitSymbol(item) && item.codePointCount(0, item.length) >= 3 && !item.contains('\uFE0F'))
    }

    private fun keyBackground(normalColor: Int, pressedColor: Int): StateListDrawable {
        val radius = dp(7).toFloat()
        val normal = roundedDrawable(normalColor, radius)
        val pressed = roundedDrawable(pressedColor, radius)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun roundedDrawable(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidth: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeWidth > 0) {
            setStroke(strokeWidth, strokeColor)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
                    historyStore.record(item)
                    if (currentDirectCommit || SymbolCatalog.isDirectCommitSymbol(item)) {
                        onDirectLiteral(item)
                    } else {
                        onLiteral(item)
                    }
                }
            }
        }
    }

    private inner class IconActionView(
        context: Context,
        private val isEnter: Boolean,
    ) : View(context) {
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPath = Path()
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pillRect = android.graphics.RectF()

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            if (isEnter && !showKeyBorders) {
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            if (isEnter && !showKeyBorders) {
                val enterW = (w * 0.80f).coerceIn(dp(38).toFloat(), (w - dp(8)).coerceAtLeast(dp(38).toFloat()))
                val enterH = (h * 0.64f).coerceIn(dp(28).toFloat(), dp(36).toFloat())
                pillRect.set(cx - enterW * 0.5f, cy - enterH * 0.5f, cx + enterW * 0.5f, cy + enterH * 0.5f)
                pillPaint.color = if (isPressed) palette.enterKeyPressed else palette.enterKey
                val radius = minOf(pillRect.width(), pillRect.height()) * 0.5f
                canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
            }
            val r = if (isEnter && !showKeyBorders) {
                minOf(pillRect.width(), pillRect.height()) * 0.25f
            } else {
                minOf(width, height) * 0.24f
            }
            val ink = if (isEnter) palette.enterText else palette.text
            val stroke = (resources.displayMetrics.density * 1.9f).coerceAtLeast(2f)
            if (isEnter) {
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, enterAction, ink, stroke, iconPaint, iconPath)
            } else {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, r, ink, stroke, iconPaint, iconPath)
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "godanist_symbol_history"
        private const val GRID_SPAN_COUNT = 6
        private const val SUB_TAB_HEIGHT_DP = 38
        private const val BOTTOM_BAR_HEIGHT_DP = 46
        private const val CELL_HEIGHT_DP = 42
        private const val REPEAT_INITIAL_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 55L
    }
}
