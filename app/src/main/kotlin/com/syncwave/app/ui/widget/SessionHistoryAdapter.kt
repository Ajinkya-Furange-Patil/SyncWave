package com.syncwave.app.ui.widget

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.syncwave.app.R
import com.syncwave.app.data.SessionWithTracks
import com.syncwave.app.databinding.ItemSessionHistoryBinding

class SessionHistoryAdapter(
    private val onSessionClicked: (SessionWithTracks) -> Unit = {},
    private val onDeleteClicked: (SessionWithTracks) -> Unit
) : RecyclerView.Adapter<SessionHistoryAdapter.SessionVH>() {

    data class HistoryUiRow(
        val session: SessionWithTracks,
        val isActive: Boolean
    )

    private var rows: List<HistoryUiRow> = emptyList()
    private var activeRoomCode: String = ""

    fun submitList(list: List<SessionWithTracks>, activeCode: String = activeRoomCode) {
        activeRoomCode = activeCode
        val next = list.map { item ->
            HistoryUiRow(
                session = item,
                isActive = activeCode.isNotBlank() && item.teamId == activeCode
            )
        }
        val previous = rows
        rows = next
        dispatchSyncDiff(
            oldList = previous,
            newList = next,
            sameItem = { a, b -> a.session.sessionId == b.session.sessionId }
        )
    }

    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionVH {
        val binding = ItemSessionHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SessionVH(binding)
    }

    override fun onBindViewHolder(holder: SessionVH, position: Int) {
        val row = rows[position]
        val item = row.session
        val ctx = holder.binding.root.context
        val isActive = row.isActive

        holder.binding.tvSessionTitle.text = "ROOM-${item.teamId} • ${item.role}"
        val trackSummary = item.tracks.joinToString(", ") { it.trackName }.ifBlank { "Room Session" }
        holder.binding.tvSessionMeta.text = "${item.peerCount} Peers • $trackSummary"

        holder.binding.tvSessionActionHint.text = if (isActive) {
            ctx.getString(R.string.active_room_badge)
        } else {
            ctx.getString(R.string.open_room_action)
        }
        holder.binding.badgeSessionState.setCardBackgroundColor(
            ContextCompat.getColor(
                ctx,
                if (isActive) R.color.sw_pastel_mint else R.color.sw_pastel_sky
            )
        )
        holder.binding.cardSessionItem.strokeColor = ContextCompat.getColor(
            ctx,
            if (isActive) R.color.sw_coral_primary else R.color.sw_border_subtle
        )
        holder.binding.cardSessionItem.strokeWidth = if (isActive) 3 else 2

        holder.binding.cardSessionItem.setOnClickListener { onSessionClicked(item) }
        holder.binding.btnDeleteSession.setOnClickListener { onDeleteClicked(item) }
    }

    class SessionVH(val binding: ItemSessionHistoryBinding) : RecyclerView.ViewHolder(binding.root)
}
