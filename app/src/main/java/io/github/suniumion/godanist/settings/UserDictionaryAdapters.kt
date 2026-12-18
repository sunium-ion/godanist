package io.github.suniumion.godanist.settings

import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import io.github.suniumion.godanist.mozc.UserDictionaryInfo
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryPos

internal class DictionaryListAdapter(
    private val dictionariesProvider: () -> List<UserDictionaryInfo>,
    private val onToggleEnabled: (UserDictionaryInfo, Boolean) -> Unit,
    private val onOpenDictionary: (UserDictionaryInfo) -> Unit,
    private val onLongClickDictionary: (UserDictionaryInfo) -> Unit,
) : RecyclerView.Adapter<DictionaryListAdapter.Holder>() {

    inner class Holder(
        val card: MaterialCardView,
        val title: TextView,
        val subtitle: TextView,
        val enabledSwitch: MaterialSwitch,
    ) : RecyclerView.ViewHolder(card)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val density = parent.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val card = MaterialCardView(parent.context).apply {
            radius = dp(12).toFloat()
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val row = LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
        }
        val textCol = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val title = TextView(parent.context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val subtitle = TextView(parent.context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            alpha = 0.72f
        }
        textCol.addView(title)
        textCol.addView(subtitle)
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val sw = MaterialSwitch(parent.context)
        row.addView(sw)
        card.addView(row)
        return Holder(card, title, subtitle, sw)
    }

    override fun getItemCount(): Int = dictionariesProvider().size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val dict = dictionariesProvider()[position]
        holder.title.text = dict.name
        holder.subtitle.text = "${dict.entries.size}語 ・ ${if (dict.enabled) "有効" else "無効"}"
        holder.enabledSwitch.setOnCheckedChangeListener(null)
        holder.enabledSwitch.isChecked = dict.enabled
        holder.enabledSwitch.setOnCheckedChangeListener { _, isChecked ->
            onToggleEnabled(dict, isChecked)
            holder.subtitle.text = "${dict.entries.size}語 ・ ${if (isChecked) "有効" else "無効"}"
        }
        holder.card.setOnClickListener { onOpenDictionary(dict) }
        holder.card.setOnLongClickListener {
            onLongClickDictionary(dict)
            true
        }
    }
}

internal class EntryListAdapter(
    private val onClickEntry: (dictId: Long, origIndex: Int, item: UserDictionaryItem) -> Unit,
) : RecyclerView.Adapter<EntryListAdapter.Holder>() {

    private var dictId: Long = 0L
    private var rows: List<Pair<Int, UserDictionaryItem>> = emptyList()

    fun submit(dictId: Long, rows: List<Pair<Int, UserDictionaryItem>>) {
        this.dictId = dictId
        this.rows = rows
        notifyDataSetChanged()
    }

    inner class Holder(
        val card: MaterialCardView,
        val mainText: TextView,
        val metaText: TextView,
    ) : RecyclerView.ViewHolder(card)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val density = parent.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val card = MaterialCardView(parent.context).apply {
            radius = dp(10).toFloat()
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(6)
            }
        }
        val col = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val mainText = TextView(parent.context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val metaText = TextView(parent.context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            alpha = 0.72f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(mainText)
        col.addView(metaText)
        card.addView(col)
        return Holder(card, mainText, metaText)
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val (origIndex, item) = rows[position]
        holder.mainText.text = "${item.reading}  →  ${item.word}"
        val posLabel = UserDictionaryPos.labelOf(item.pos)
        holder.metaText.text = if (item.comment.isNotEmpty()) {
            "$posLabel ・ ${item.comment}"
        } else {
            posLabel
        }
        holder.card.setOnClickListener {
            onClickEntry(dictId, origIndex, item)
        }
    }
}
