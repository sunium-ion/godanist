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
) : RecyclerView.ViewHolder(view)

internal class RowHolder(
    view: View,
    val rowLayout: LinearLayout,
    val density: Float,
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
        return SingleCandidateHolder(container, tv, divider, density)
    }

    override fun onBindViewHolder(holder: SingleCandidateHolder, position: Int) {
        val items = itemsProvider()
        val item = items[position]
        val focusedIndex = focusedIndexProvider()
        val palette = paletteProvider()
        val customTypeface = typefaceProvider()
        val density = holder.density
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
                cornerRadius = 18f * density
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

        rowLayout.removeAllViews()
        rowLayout.setPadding(0, 0, 0, 0)
        val rowItems = packedRowsProvider()[position]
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
