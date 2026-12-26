package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.R
import com.syncwave.app.databinding.ItemPeerCardBinding
import com.syncwave.app.model.AudioOutputType
import com.syncwave.app.model.PeerDevice

class PeerListAdapter(
    private val onPeerClicked: ((PeerDevice) -> Unit)? = null
) : RecyclerView.Adapter<PeerListAdapter.PeerVH>() {

    private var items: List<PeerDevice> = emptyList()
    private val pastelColors = intArrayOf(
        R.color.sw_pastel_mint,
        R.color.sw_pastel_lavender,
        R.color.sw_pastel_sky,
        R.color.sw_pastel_pink,
        R.color.sw_pastel_amber,
        R.color.sw_pastel_teal
    )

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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PeerVH {
        val binding = ItemPeerCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PeerVH(binding)
    }

    override fun onBindViewHolder(holder: PeerVH, position: Int) {
        val peer = items[position]
        val colorRes = pastelColors[position % pastelColors.size]
        holder.binding.peerCardRoot.setCardBackgroundColor(
            ContextCompat.getColor(holder.itemView.context, colorRes)
        )
        ProfileAvatarHelper.bindAvatar(
            holder.itemView.context,
            holder.binding.ivPeerAvatar,
            peer.avatarId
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

        val roleTag = when {
            peer.isHostDevice && peer.isActiveDj -> "Host • Playing"
            peer.isHostDevice -> "Host"
            peer.isActiveDj -> "Playing now"
            else -> ""
        }
        val zoneBadge = if (peer.zoneRole != com.syncwave.app.model.SpatialZoneRole.BOOST) {
            "[${peer.zoneRole.shortBadge}]"
        } else {
            ""
        }
        val rttTag = if (peer.syncRttMs > 0L) "${peer.syncRttMs} ms" else ""
        val metaText = listOf(zoneBadge, roleTag, rttTag).filter { it.isNotBlank() }.joinToString(" • ")
        if (metaText.isNotBlank()) {
            holder.binding.tvPeerMeta.visibility = View.VISIBLE
            holder.binding.tvPeerMeta.text = metaText
        } else {
            holder.binding.tvPeerMeta.visibility = View.GONE
        }

        holder.binding.peerCardRoot.setOnClickListener {
            onPeerClicked?.invoke(peer)
        }
    }

    class PeerVH(val binding: ItemPeerCardBinding) : RecyclerView.ViewHolder(binding.root)
}
