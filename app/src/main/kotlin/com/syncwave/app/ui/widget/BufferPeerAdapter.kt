package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.R
import com.syncwave.app.databinding.ItemBufferPeerBinding
import com.syncwave.app.model.PeerDevice

class BufferPeerAdapter : RecyclerView.Adapter<BufferPeerAdapter.BufferVH>() {

    private var items: List<PeerDevice> = emptyList()

    fun submitList(list: List<PeerDevice>?) {
        val next = list?.toList().orEmpty()
        val previous = items
        items = next
        dispatchSyncDiff(
            oldList = previous,
            newList = next,
            sameItem = { a, b -> a.endpointId == b.endpointId }
        )
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BufferVH {
        val binding = ItemBufferPeerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BufferVH(binding)
    }

    override fun onBindViewHolder(holder: BufferVH, position: Int) {
        val peer = items[position]
        val ctx = holder.itemView.context
        if (peer.bufferedReady) {
            holder.binding.tvBufferPeerLabel.text = ctx.getString(R.string.peer_ready_fmt, peer.deviceName)
            holder.binding.pbPeerBuffer.progress = 100
            holder.binding.ivBufferReadyCheck.visibility = View.VISIBLE
        } else {
            holder.binding.tvBufferPeerLabel.text = ctx.getString(
                R.string.peer_buffering_fmt,
                peer.deviceName,
                peer.bufferProgressPct
            )
            holder.binding.pbPeerBuffer.progress = peer.bufferProgressPct
            holder.binding.ivBufferReadyCheck.visibility = View.INVISIBLE
        }
    }

    class BufferVH(val binding: ItemBufferPeerBinding) : RecyclerView.ViewHolder(binding.root)
}
