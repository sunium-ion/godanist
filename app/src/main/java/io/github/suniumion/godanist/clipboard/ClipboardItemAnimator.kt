package io.github.suniumion.godanist.clipboard

import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

internal class ClipboardCardHolder(
    val cardView: ClipboardCardView,
    var boundEntryId: String? = null,
) : RecyclerView.ViewHolder(cardView)

/**
 * Animates pinned cards moving smoothly in a straight line to the top of the grid while elevating
 * the moving card cleanly above siblings.
 */
internal class ClipboardItemAnimator(
    private val elevationPx: Float,
) : DefaultItemAnimator() {

    var elevatedMoveEntryId: String? = null

    init {
        supportsChangeAnimations = false
        moveDuration = 320L
        removeDuration = 200L
    }

    override fun canReuseUpdatedViewHolder(
        viewHolder: RecyclerView.ViewHolder,
        payloads: MutableList<Any>,
    ): Boolean = true

    override fun onMoveStarting(item: RecyclerView.ViewHolder?) {
        super.onMoveStarting(item)
        val holder = item as? ClipboardCardHolder ?: return
        if (holder.boundEntryId == elevatedMoveEntryId) {
            holder.itemView.translationZ = elevationPx
        }
    }

    override fun onMoveFinished(item: RecyclerView.ViewHolder?) {
        super.onMoveFinished(item)
        val holder = item as? ClipboardCardHolder ?: return
        holder.itemView.translationZ = 0f
        if (holder.boundEntryId == elevatedMoveEntryId) {
            elevatedMoveEntryId = null
        }
    }
}

internal class ClipboardDiffCallback(
    private val oldList: List<ClipboardEntry>,
    private val newList: List<ClipboardEntry>,
    private val changePayload: Any,
) : DiffUtil.Callback() {

    override fun getOldListSize(): Int = oldList.size

    override fun getNewListSize(): Int = newList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        oldList[oldItemPosition].id == newList[newItemPosition].id

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        oldList[oldItemPosition] == newList[newItemPosition]

    override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any = changePayload
}
