package com.syncwave.app.ui.widget

import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

internal fun <T> RecyclerView.Adapter<*>.dispatchSyncDiff(
    oldList: List<T>,
    newList: List<T>,
    sameItem: (T, T) -> Boolean,
    sameContent: (T, T) -> Boolean = { a, b -> a == b }
) {
    val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size

        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            sameItem(oldList[oldItemPosition], newList[newItemPosition])

        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            sameContent(oldList[oldItemPosition], newList[newItemPosition])
    })
    result.dispatchUpdatesTo(this)
}
