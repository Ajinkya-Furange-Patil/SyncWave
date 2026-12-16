package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.data.SessionWithTracks
import com.syncwave.app.databinding.ItemSessionHistoryBinding

class SessionHistoryAdapter(
    private val onDeleteClicked: (SessionWithTracks) -> Unit
) : RecyclerView.Adapter<SessionHistoryAdapter.SessionVH>() {

    private var items: List<SessionWithTracks> = emptyList()

    fun submitList(list: List<SessionWithTracks>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionVH {
        val binding = ItemSessionHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SessionVH(binding)
    }

    override fun onBindViewHolder(holder: SessionVH, position: Int) {
        val item = items[position]
        holder.binding.tvSessionTitle.text = "ROOM-${item.teamId} • ${item.role}"
        val trackSummary = item.tracks.joinToString(", ") { it.trackName }.ifBlank { "Live Session" }
        holder.binding.tvSessionMeta.text = "${item.peerCount} Peers • $trackSummary"
        holder.binding.btnDeleteSession.setOnClickListener { onDeleteClicked(item) }
    }

    override fun getItemCount(): Int = items.size

    class SessionVH(val binding: ItemSessionHistoryBinding) : RecyclerView.ViewHolder(binding.root)
}
