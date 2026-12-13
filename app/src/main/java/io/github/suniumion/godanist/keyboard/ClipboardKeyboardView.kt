package io.github.suniumion.godanist.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.suniumion.godanist.R
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardKeyIcons

class ClipboardKeyboardView @JvmOverloads constructor(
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
            if (field == value) return
            field = value
            applyTheme()
            adapter.notifyDataSetChanged()
        }

    var historyRecordingEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    var onPasteText: (String) -> Unit = {}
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
    private val backspaceButton: IconActionView
    private val enterButton: IconActionView

    private val adapter = ClipboardAdapter()

    private val repeatRunnable = object : Runnable {
        override fun run() {
            if (!isBackspacePressed) return
            onInteraction()
            onStepFeedback()
            onBackspace()
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }
    private var isBackspacePressed = false

    init {
        orientation = VERTICAL
        setPadding(0, dp(2), 0, dp(4))

        headerBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(8), dp(2))
        }
        titleView = TextView(context).apply {
            text = context.getString(io.github.suniumion.godanist.R.string.toolbar_clipboard)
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
            layoutManager = GridLayoutManager(context, GRID_SPAN_COUNT)
            adapter = this@ClipboardKeyboardView.adapter
            clipToPadding = false
            setPadding(dp(6), dp(6), dp(6), dp(6))
            overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        }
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

        backspaceButton = IconActionView(context, isEnter = false).apply {
            contentDescription = "Backspace"
            setupBackspaceTouchListener(this)
        }
        bottomBar.addView(
            backspaceButton,
            LayoutParams(0, LayoutParams.MATCH_PARENT, 1.1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            },
        )

        enterButton = IconActionView(context, isEnter = true).apply {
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
        entries = store?.getEntries().orEmpty()
        val hasUnpinned = entries.any { !it.pinned }
        clearButton.isEnabled = hasUnpinned
        clearButton.alpha = if (hasUnpinned) 1f else 0.4f
        emptyView.text = if (historyRecordingEnabled) {
            "コピーしたテキストがここに表示されます"
        } else {
            "クリップボード履歴はオフになっています（設定から変更できます）"
        }
        emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        recyclerView.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
        adapter.notifyDataSetChanged()
    }

    fun setPalette(palette: GboardDefaultPalette.Palette) {
        this.palette = palette
        applyTheme()
        adapter.notifyDataSetChanged()
    }

    fun setKeyboardFont(typeface: Typeface?) {
        customTypeface = typeface
        val base = typeface ?: Typeface.DEFAULT
        titleView.typeface = Typeface.create(base, Typeface.BOLD)
        clearButton.typeface = base
        emptyView.typeface = base
        backButton.typeface = base
        adapter.notifyDataSetChanged()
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

    private fun applyTheme() {
        setBackgroundColor(palette.background)
        headerDivider.setBackgroundColor(palette.candidateDivider)
        bottomDivider.setBackgroundColor(palette.candidateDivider)
        titleView.setTextColor(palette.text)
        clearButton.setTextColor(palette.subText)
        clearButton.background = keyBackground(
            normalColor = 0x00000000,
            pressedColor = palette.specialKeyPressed,
        )
        emptyView.setTextColor(palette.subText)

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

        enterButton.background = null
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
                    onBackspace()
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

    fun cancelBackspaceRepeat() {
        isBackspacePressed = false
        removeCallbacks(repeatRunnable)
    }

    private fun keyBackground(
        normalColor: Int,
        pressedColor: Int,
        strokeColor: Int = 0,
        strokeWidth: Int = 0,
    ): StateListDrawable {
        val radius = dp(8).toFloat()
        val normal = roundedDrawable(normalColor, radius, strokeColor, strokeWidth)
        val pressed = roundedDrawable(pressedColor, radius, strokeColor, strokeWidth)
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

    private inner class ClipboardAdapter : RecyclerView.Adapter<ClipboardAdapter.CardHolder>() {

        inner class CardHolder(
            val container: LinearLayout,
            val textView: TextView,
            val pinButton: ImageView,
            val deleteButton: TextView,
        ) : RecyclerView.ViewHolder(container)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
            val container = LinearLayout(parent.context).apply {
                orientation = VERTICAL
                setPadding(dp(10), dp(6), dp(6), dp(8))
                isClickable = true
                isFocusable = true
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    dp(CARD_HEIGHT_DP),
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }

            val topRow = LinearLayout(parent.context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            val pinBtn = ImageView(parent.context).apply {
                setImageResource(R.drawable.ic_push_pin_24)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "ピン留め"
                setPadding(dp(5), dp(3), dp(5), dp(3))
                layoutParams = LayoutParams(dp(26), dp(24))
                isClickable = true
                isFocusable = true
            }
            val delBtn = TextView(parent.context).apply {
                text = "✕"
                contentDescription = "削除"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(2), dp(6), dp(2))
                isClickable = true
                isFocusable = true
            }
            topRow.addView(pinBtn)
            topRow.addView(delBtn)
            container.addView(topRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            val body = TextView(parent.context).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.TOP or Gravity.START
            }
            container.addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

            return CardHolder(container, body, pinBtn, delBtn)
        }

        override fun getItemCount(): Int = entries.size

        override fun onBindViewHolder(holder: CardHolder, position: Int) {
            val entry = entries[position]
            holder.textView.text = entry.text
            holder.textView.setTextColor(palette.text)
            holder.textView.typeface = customTypeface ?: Typeface.DEFAULT

            holder.pinButton.imageTintList = ColorStateList.valueOf(
                if (entry.pinned) palette.accent else palette.subText,
            )
            holder.pinButton.alpha = if (entry.pinned) 1f else 0.55f
            holder.deleteButton.setTextColor(palette.subText)

            val strokeColor = if (entry.pinned) palette.accent else 0
            val strokeWidth = if (entry.pinned) dp(1).coerceAtLeast(1) else 0
            holder.container.background = keyBackground(
                normalColor = if (showKeyBorders) palette.key else palette.candidateHighlight,
                pressedColor = palette.keyPressed,
                strokeColor = strokeColor,
                strokeWidth = strokeWidth,
            )

            holder.container.setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                onPasteText(entry.text)
            }
            holder.pinButton.setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                store?.togglePin(entry.id)
                refresh()
            }
            holder.deleteButton.setOnClickListener {
                onInteraction()
                onKeyTouchFeedback()
                store?.delete(entry.id)
                refresh()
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
            if (isEnter) {
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            if (isEnter) {
                KeyboardKeyIcons.computeEnterPillRect(w, h, resources.displayMetrics.density, pillRect)
                val radius = minOf(pillRect.width(), pillRect.height()) * 0.5f
                if (showKeyBorders) {
                    pillPaint.color = palette.keyShadow
                    val shadowOffset = resources.displayMetrics.density
                    pillRect.offset(0f, shadowOffset)
                    canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
                    pillRect.offset(0f, -shadowOffset)
                }
                pillPaint.color = if (isPressed) palette.enterKeyPressed else palette.enterKey
                canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
            }
            val r = if (isEnter) {
                KeyboardKeyIcons.enterPillIconRadius(pillRect)
            } else {
                minOf(width, height) * 0.24f
            }
            val ink = if (isEnter) palette.enterText else palette.text
            val stroke = if (isEnter) resources.displayMetrics.density * 2.0f else (resources.displayMetrics.density * 1.9f).coerceAtLeast(2f)
            if (isEnter) {
                KeyboardKeyIcons.drawEnterAction(canvas, cx, cy, r, enterAction, ink, stroke, iconPaint, iconPath)
            } else {
                KeyboardKeyIcons.drawBackspace(canvas, cx, cy, r, ink, stroke, iconPaint, iconPath)
            }
        }
    }

    companion object {
        private const val GRID_SPAN_COUNT = 2
        private const val HEADER_HEIGHT_DP = 38
        private const val BOTTOM_BAR_HEIGHT_DP = 46
        private const val CARD_HEIGHT_DP = 92
        private const val REPEAT_INITIAL_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 55L
    }
}
