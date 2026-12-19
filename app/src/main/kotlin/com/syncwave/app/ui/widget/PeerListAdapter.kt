package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.R
import com.syncwave.app.databinding.ItemPeerCardBinding
import com.syncwave.app.model.AudioOutputType
import com.syncwave.app.model.PeerDevice

class PeerListAdapter(
    private val onPeerClicked: ((PeerDevice) -> Unit)? = null
) : ListAdapter<PeerDevice, PeerListAdapter.PeerVH>(DIFF_CALLBACK) {

    private val pastelColors = intArrayOf(
        R.color.sw_pastel_mint,
        R.color.sw_pastel_lavender,
        R.color.sw_pastel_sky,
        R.color.sw_pastel_pink,
        R.color.sw_pastel_amber,
        R.color.sw_pastel_teal
    )

    override fun submitList(list: List<PeerDevice>?) {
        super.submitList(list?.toList())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PeerVH {
        val binding = ItemPeerCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PeerVH(binding)
    }

    override fun onBindViewHolder(holder: PeerVH, position: Int) {
        val peer = getItem(position)
        val colorRes = pastelColors[position % pastelColors.size]
        holder.binding.peerCardRoot.setCardBackgroundColor(
            ContextCompat.getColor(holder.itemView.context, colorRes)
        )
        holder.binding.tvPeerName.text = peer.deviceName
        holder.binding.ivDjCrown.visibility = if (peer.isActiveDj) View.VISIBLE else View.GONE

        if (peer.outputType == AudioOutputType.HEADSET) {
            holder.binding.ivPeerOutput.setImageResource(R.drawable.ic_headset)
            holder.binding.tvPeerOutput.text = holder.itemView.context.getString(R.string.headset_badge)
        } else {
            holder.binding.ivPeerOutput.setImageResource(R.drawable.ic_speaker)
            holder.binding.tvPeerOutput.text = holder.itemView.context.getString(R.string.speaker_badge)
        }
        holder.binding.peerCardRoot.setOnClickListener {
            onPeerClicked?.invoke(peer)
        }
    }

    class PeerVH(val binding: ItemPeerCardBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<PeerDevice>() {
            override fun areItemsTheSame(oldItem: PeerDevice, newItem: PeerDevice): Boolean =
                oldItem.endpointId == newItem.endpointId

            override fun areContentsTheSame(oldItem: PeerDevice, newItem: PeerDevice): Boolean =
                oldItem == newItem
        }
    }
}
