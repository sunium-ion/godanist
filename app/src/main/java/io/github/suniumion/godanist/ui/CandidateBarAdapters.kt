package io.github.suniumion.godanist.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import io.github.suniumion.godanist.mozc.MozcCandidateItem
import io.github.suniumion.godanist.theme.GboardDefaultPalette

internal class SingleCandidateHolder(
    view: View,
    val textView: TextView,
    val divider: View,
    val density: Float,
    val highlightDrawable: GradientDrawable,
) : RecyclerView.ViewHolder(view)

internal class RowCellSlot(
    val cell: LinearLayout,
    val valueView: TextView,
    val descView: TextView,
    val divider: View,
    val highlightDrawable: GradientDrawable,
)

internal class RowHolder(
    view: View,
    val rowLayout: LinearLayout,
    val density: Float,
    val slots: MutableList<RowCellSlot> = ArrayList(),
) : RecyclerView.ViewHolder(view)

internal class SingleRowCandidateAdapter(
    private val itemsProvider: () -> List<MozcCandidateItem>,
    private val focusedIndexProvider: () -> Int,
    private val paletteProvider: () -> GboardDefaultPalette.Palette,
    private val typefaceProvider: () -> Typeface?,
    private val onCandidateClick: (MozcCandidateItem) -> Unit,
    private val onCandidateLongClick: (MozcCandidateItem) -> Unit,
) : RecyclerView.Adapter<SingleCandidateHolder>() {

    override fun getItemCount(): Int = itemsProvider().size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SingleCandidateHolder {
        val density = parent.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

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
                LinearLayout.LayoutParams.WRAP_CONTENT,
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
        val highlightDrawable = GradientDrawable().apply {
            cornerRadius = 18f * density
        }
        return SingleCandidateHolder(container, tv, divider, density, highlightDrawable)
    }

    override fun onBindViewHolder(holder: SingleCandidateHolder, position: Int) {
        val items = itemsProvider()
        val item = items[position]
        val focusedIndex = focusedIndexProvider()
        val palette = paletteProvider()
        val customTypeface = typefaceProvider()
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
            holder.highlightDrawable.apply { setColor(palette.candidateHighlight) }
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

internal class RowGroupedCandidateAdapter(
    private val packedRowsProvider: () -> List<List<CandidateBarView.PackedCell>>,
    private val focusedIndexProvider: () -> Int,
    private val paletteProvider: () -> GboardDefaultPalette.Palette,
    private val typefaceProvider: () -> Typeface?,
    private val onCandidateClick: (MozcCandidateItem) -> Unit,
    private val onCandidateLongClick: (MozcCandidateItem) -> Unit,
) : RecyclerView.Adapter<RowHolder>() {

    override fun getItemCount(): Int = packedRowsProvider().size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        val density = parent.resources.displayMetrics.density
        val wrapper = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (38 * density).toInt(),
            )
        }
        val row = LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        wrapper.addView(row)
        return RowHolder(wrapper, row, density)
    }

    override fun onBindViewHolder(holder: RowHolder, position: Int) {
        val rowLayout = holder.rowLayout
        val density = holder.density
        fun dp(value: Int) = (value * density).toInt()

        val focusedIndex = focusedIndexProvider()
        val palette = paletteProvider()
        val customTypeface = typefaceProvider()
        val baseTf = customTypeface ?: Typeface.SANS_SERIF
        val boldTf = Typeface.create(baseTf, Typeface.BOLD)

        val rowItems = packedRowsProvider()[position]
        val divW = dp(1).coerceAtLeast(1)
        val cornerRadiusPx = dp(8).toFloat()

        while (holder.slots.size < rowItems.size) {
            val ctx = rowLayout.context
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(2), dp(4), dp(2))
                layoutParams = LinearLayout.LayoutParams(0, dp(30))
            }
            val valueView = TextView(ctx).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            }
            val descView = TextView(ctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = dp(72)
                setPadding(dp(3), dp(6), 0, 0)
            }
            cell.addView(valueView)
            cell.addView(descView)
            val divider = View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(divW, dp(18))
            }
            rowLayout.addView(cell)
            rowLayout.addView(divider)
            val highlightDrawable = GradientDrawable().apply { cornerRadius = cornerRadiusPx }
            holder.slots.add(RowCellSlot(cell, valueView, descView, divider, highlightDrawable))
        }

        for (idxInRow in rowItems.indices) {
            val cellSpec = rowItems[idxInRow]
            val slot = holder.slots[idxInRow]
            val isFocused = cellSpec.index == focusedIndex || (focusedIndex < 0 && cellSpec.index == 0)

            slot.cell.isVisible = true
            val lp = slot.cell.layoutParams as LinearLayout.LayoutParams
            if (lp.width != cellSpec.widthPx) {
                lp.width = cellSpec.widthPx
                slot.cell.layoutParams = lp
            }
            slot.cell.background = if (isFocused) {
                slot.highlightDrawable.apply { setColor(palette.candidateHighlight) }
            } else {
                null
            }
            slot.cell.setOnClickListener { onCandidateClick(cellSpec.item) }
            slot.cell.setOnLongClickListener {
                onCandidateLongClick(cellSpec.item)
                true
            }

            slot.valueView.text = cellSpec.item.value
            slot.valueView.setTextColor(palette.text)
            slot.valueView.typeface = if (isFocused) boldTf else baseTf
            slot.valueView.textScaleX = cellSpec.textScaleX

            if (cellSpec.item.description.isNotEmpty()) {
                slot.descView.isVisible = true
                slot.descView.text = cellSpec.item.description
                slot.descView.setTextColor(palette.subText)
            } else {
                slot.descView.isVisible = false
            }

            slot.divider.setBackgroundColor(palette.candidateDivider)
            slot.divider.isVisible = idxInRow < rowItems.lastIndex
        }

        for (i in rowItems.size until holder.slots.size) {
            val slot = holder.slots[i]
            slot.cell.isVisible = false
            slot.divider.isVisible = false
        }
    }
}
