package io.github.suniumion.godanist.clipboard

import android.content.Context
import android.graphics.Canvas
import io.github.suniumion.godanist.ui.dp
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.keyboard.common.KeyRepeatController
import io.github.suniumion.godanist.keyboard.common.KeyboardActionKeyView
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.common.KeyboardViewUtils
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import kotlin.math.abs
import kotlin.math.roundToInt

class ClipboardKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), KeyboardAppearanceTarget {

    var enterAction: EnterAction = EnterAction.NEWLINE
        set(value) {
            field = value
            enterButton.enterAction = value
        }

    override var showKeyBorders: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            applyTheme()
            notifyContentChanged()
        }

    var historyRecordingEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    var onPasteText: (String) -> Unit = {}
    var onEditEntry: (ClipboardEntry) -> Unit = {}
    var onBack: () -> Unit = {}
    var onBackspace: () -> Unit = {}
    var onEnter: () -> Unit = {}
    var onInteraction: () -> Unit = {}
    var onKeyTouchFeedback: () -> Unit = {}
    var onStepFeedback: () -> Unit = {}
    var onLongPressRightHanded: () -> Unit = {}

    private var palette: GboardDefaultPalette.Palette = GboardDefaultPalette.light
    private var customTypeface: Typeface? = null
    private var store: ClipboardHistoryStore? = null
    private var entries: List<ClipboardEntry> = emptyList()

    private val headerBar: LinearLayout
    private val titleView: TextView
    private val clearButton: TextView
    private val headerDivider: View
    private val contentFrame: FrameLayout
    private val recyclerView: RecyclerView
    private val emptyView: TextView
    private val bottomDivider: View
    private val bottomBar: LinearLayout
    private val backButton: TextView
    private val backspaceButton: KeyboardActionKeyView
    private val enterButton: KeyboardActionKeyView

    private val adapter = ClipboardAdapter()
    private val clipboardItemAnimator = ClipboardItemAnimator(dp(8).toFloat())
    private val staggeredLayoutManager = StaggeredGridLayoutManager(
        GRID_SPAN_COUNT,
        StaggeredGridLayoutManager.VERTICAL,
    ).apply {
        gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
    }

    private val backspaceRepeat = KeyRepeatController(this) {
        onInteraction()
        onStepFeedback()
        onBackspace()
    }

    private val swipeCallback = object : ItemTouchHelper.SimpleCallback(
        0,
        ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
    ) {
        override fun isLongPressDragEnabled(): Boolean = false

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean = false

        override fun onChildDraw(
            c: Canvas,
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            dX: Float,
            dY: Float,
            actionState: Int,
            isCurrentlyActive: Boolean,
        ) {
            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                val width = viewHolder.itemView.width.coerceAtLeast(1).toFloat()
                val progress = (abs(dX) / width).coerceIn(0f, 1f)
                viewHolder.itemView.alpha = 1f - progress
            }
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.alpha = 1f
            viewHolder.itemView.translationX = 0f
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
            val pos = viewHolder.bindingAdapterPosition
            if (pos !in entries.indices) return
            val target = entries[pos]
            onInteraction()
            onStepFeedback()
            entries = entries.toMutableList().apply { removeAt(pos) }
            updateHeaderAndEmptyState(entries)
            adapter.notifyItemRemoved(pos)
            store?.delete(target.id)
        }
    }

    init {
        orientation = VERTICAL
        setPadding(0, dp(2), 0, dp(4))

        headerBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(8), dp(2))
        }
        titleView = TextView(context).apply {
            text = context.getString(R.string.toolbar_clipboard)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER_VERTICAL
        }
        headerBar.addView(titleView, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        clearButton = TextView(context).apply {
            text = "履歴クリア"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                store?.clearUnpinned()
                refresh()
            }
        }
        headerBar.addView(clearButton, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(headerBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT_DP)))

        headerDivider = View(context)
        addView(headerDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        contentFrame = FrameLayout(context)
        recyclerView = RecyclerView(context).apply {
            layoutManager = staggeredLayoutManager
            adapter = this@ClipboardKeyboardView.adapter
            itemAnimator = clipboardItemAnimator
            clipToPadding = false
            setPadding(dp(6), dp(6), dp(6), dp(6))
            overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        ItemTouchHelper(swipeCallback).attachToRecyclerView(recyclerView)
        contentFrame.addView(
            recyclerView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        emptyView = TextView(context).apply {
            text = "コピーしたテキストがここに表示されます"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            visibility = View.GONE
        }
        contentFrame.addView(
            emptyView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(contentFrame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        bottomDivider = View(context)
        addView(bottomDivider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), 0)
        }
        backButton = TextView(context).apply {
            text = "戻る"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onBack()
            }
        }
        bottomBar.addView(
            backButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        bottomBar.addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 2.2f))

        backspaceButton = KeyboardActionKeyView(context, isEnter = false).apply {
            contentDescription = "Backspace"
            backspaceRepeat.attachToTouchView(this) {
                onInteraction()
                onKeyTouchFeedback()
                onBackspace()
            }
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        enterButton = KeyboardActionKeyView(context, isEnter = true).apply {
            contentDescription = "Enter"
            setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onEnter()
            }
            setOnLongClickListener {
                onInteraction()
                onStepFeedback()
                onLongPressRightHanded()
                true
            }
        }
        bottomBar.addView(
            enterButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.3f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )
        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(BOTTOM_BAR_HEIGHT_DP)))

        applyTheme()
        refresh()
    }

    fun setStore(historyStore: ClipboardHistoryStore) {
        this.store = historyStore
        refresh()
    }

    fun refresh() {
        val next = store?.getEntries().orEmpty()
        updateHeaderAndEmptyState(next)
        if (next == entries) return
        val diff = DiffUtil.calculateDiff(ClipboardDiffCallback(entries, next, PAYLOAD_CONTENT), true)
        entries = next
        diff.dispatchUpdatesTo(adapter)
    }

    private fun updateHeaderAndEmptyState(list: List<ClipboardEntry>) {
        val hasUnpinned = list.any { !it.pinned }
        clearButton.isEnabled = hasUnpinned
        clearButton.alpha = if (hasUnpinned) 1f else 0.4f
        emptyView.text = if (historyRecordingEnabled) {
            "コピーしたテキストがここに表示されます"
        } else {
            "クリップボード履歴はオフになっています（設定から変更できます）"
        }
        emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        recyclerView.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun notifyContentChanged() {
        if (entries.isNotEmpty()) {
            adapter.notifyItemRangeChanged(0, entries.size, PAYLOAD_CONTENT)
        }
    }

    override fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
        notifyContentChanged()
    }

    override fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        val base = typeface ?: Typeface.DEFAULT
        titleView.typeface = Typeface.create(base, Typeface.BOLD)
        clearButton.typeface = base
        emptyView.typeface = base
        backButton.typeface = base
        staggeredLayoutManager.invalidateSpanAssignments()
        notifyContentChanged()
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

    fun cancelBackspaceRepeat() {
        backspaceRepeat.cancel()
    }

    private fun applyTheme() {
        setBackgroundColor(palette.background)
        headerDivider.setBackgroundColor(palette.candidateDivider)
        bottomDivider.setBackgroundColor(palette.candidateDivider)
        titleView.setTextColor(palette.text)
        clearButton.setTextColor(palette.subText)
        val radius = dp(8).toFloat()
        clearButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = 0x00000000,
            pressedColor = palette.specialKeyPressed,
            radiusPx = radius,
        )
        emptyView.setTextColor(palette.subText)

        backButton.setTextColor(palette.text)
        backButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
            pressedColor = palette.specialKeyPressed,
            radiusPx = radius,
        )

        backspaceButton.palette = palette
        backspaceButton.showKeyBorders = showKeyBorders
        backspaceButton.background = KeyboardViewUtils.roundedStateDrawable(
            normalColor = if (showKeyBorders) palette.specialKey else 0x00000000,
            pressedColor = palette.specialKeyPressed,
            radiusPx = radius,
        )

        enterButton.palette = palette
        enterButton.showKeyBorders = showKeyBorders
        enterButton.background = null
    }

    private inner class ClipboardAdapter : RecyclerView.Adapter<ClipboardCardHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipboardCardHolder {
            val cardView = ClipboardCardView(parent.context).apply {
                isClickable = true
                isFocusable = true
                isLongClickable = true
                layoutParams = StaggeredGridLayoutManager.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            val holder = ClipboardCardHolder(cardView)

            cardView.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                val current = entries.getOrNull(pos) ?: return@setOnClickListener
                onInteraction()
                onKeyTouchFeedback()
                onPasteText(current.text)
            }
            cardView.setOnLongClickListener {
                val pos = holder.bindingAdapterPosition
                val current = entries.getOrNull(pos) ?: return@setOnLongClickListener true
                onInteraction()
                onStepFeedback()
                val willPin = !current.pinned
                store?.togglePin(current.id)
                val next = store?.getEntries().orEmpty()
                val newPos = next.indexOfFirst { it.id == current.id }
                entries = next
                updateHeaderAndEmptyState(next)
                if (newPos >= 0) {
                    clipboardItemAnimator.elevatedMoveEntryId = current.id
                    if (pos != newPos) {
                        adapter.notifyItemMoved(pos, newPos)
                        adapter.notifyItemChanged(newPos, PAYLOAD_CONTENT)
                        if (willPin && newPos == 0) {
                            recyclerView.scrollToPosition(0)
                        }
                    } else {
                        adapter.notifyItemChanged(pos, PAYLOAD_CONTENT)
                    }
                }
                true
            }
            cardView.editButton.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                val current = entries.getOrNull(pos) ?: return@setOnClickListener
                onInteraction()
                onKeyTouchFeedback()
                onEditEntry(current)
            }

            return holder
        }

        override fun getItemCount(): Int = entries.size

        override fun onBindViewHolder(holder: ClipboardCardHolder, position: Int) {
            holder.itemView.alpha = 1f
            holder.itemView.translationX = 0f
            holder.itemView.translationY = 0f
            holder.itemView.translationZ = 0f
            bindHolder(holder, entries[position])
        }

        override fun onBindViewHolder(
            holder: ClipboardCardHolder,
            position: Int,
            payloads: MutableList<Any>,
        ) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
            } else {
                bindHolder(holder, entries[position])
            }
        }

        private fun bindHolder(holder: ClipboardCardHolder, entry: ClipboardEntry) {
            holder.boundEntryId = entry.id
            val card = holder.cardView
            val displayText = entry.text.trimEnd('\r', '\n').ifEmpty { entry.text }
            card.textView.text = displayText
            card.textView.setTextColor(palette.text)
            card.textView.typeface = customTypeface ?: Typeface.DEFAULT

            val normalColor = if (showKeyBorders) palette.key else palette.candidateHighlight
            val pressedColor = palette.keyPressed
            val strokeColor = if (entry.pinned) palette.accent else 0
            val strokeWidth = if (entry.pinned) {
                (1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(2)
            } else {
                0
            }
            card.updateAppearance(
                normalBg = normalColor,
                pressedBg = pressedColor,
                strokeColor = strokeColor,
                strokeWidthPx = strokeWidth,
                iconTint = palette.subText,
                iconPressedBg = palette.specialKeyPressed,
            )
        }
    }

    companion object {
        private const val GRID_SPAN_COUNT = 2
        private const val HEADER_HEIGHT_DP = 38
        private const val BOTTOM_BAR_HEIGHT_DP = 46
        private val PAYLOAD_CONTENT = Any()
    }
}
