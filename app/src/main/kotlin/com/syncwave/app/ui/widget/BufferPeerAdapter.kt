package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.R
import com.syncwave.app.databinding.ItemBufferPeerBinding
import com.syncwave.app.model.PeerDevice

class BufferPeerAdapter : ListAdapter<PeerDevice, BufferPeerAdapter.BufferVH>(DIFF_CALLBACK) {

    override fun submitList(list: List<PeerDevice>?) {
        super.submitList(list?.toList())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BufferVH {
        val binding = ItemBufferPeerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BufferVH(binding)
    }

    override fun onBindViewHolder(holder: BufferVH, position: Int) {
        val peer = getItem(position)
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

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<PeerDevice>() {
            override fun areItemsTheSame(oldItem: PeerDevice, newItem: PeerDevice): Boolean =
                oldItem.endpointId == newItem.endpointId

            override fun areContentsTheSame(oldItem: PeerDevice, newItem: PeerDevice): Boolean =
                oldItem == newItem
        }
    }
}
