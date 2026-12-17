package com.syncwave.app.ui

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentTeamBinding
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.model.ShareMode
import com.syncwave.app.ui.widget.BufferPeerAdapter
import com.syncwave.app.ui.widget.PeerListAdapter
import com.syncwave.app.util.Constants

class TeamFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentTeamBinding? = null
    private val binding get() = _binding!!
    private val peerAdapter = PeerListAdapter()
    private val bufferAdapter = BufferPeerAdapter()
    private var queryFilter = ""
    private var lastQrPayload = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTeamBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = requireActivity() as MainShellActivity

        binding.rvPeerGrid.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvPeerGrid.adapter = peerAdapter

        binding.rvBufferPeers.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBufferPeers.adapter = bufferAdapter

        binding.etSearchPeers.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                queryFilter = s?.toString().orEmpty().trim()
                refreshUi()
            }
        })

        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        binding.switchRequireDjApproval.isChecked = prefs.getBoolean(Constants.PREF_REQUIRE_DJ_APPROVAL, true)
        binding.switchRequireDjApproval.setOnCheckedChangeListener { _, isChecked ->
            shell.app.meshManager.djTokenManager.requireHostApproval = isChecked
            prefs.edit().putBoolean(Constants.PREF_REQUIRE_DJ_APPROVAL, isChecked).apply()
        }

        binding.btnAcceptDj.setOnClickListener {
            shell.app.meshManager.djTokenManager.decidePendingRequest(true, shell.app.meshManager)
            binding.cardIncomingDjRequest.visibility = View.GONE
        }
        binding.btnDeclineDj.setOnClickListener {
            shell.app.meshManager.djTokenManager.decidePendingRequest(false, shell.app.meshManager)
            binding.cardIncomingDjRequest.visibility = View.GONE
        }
        binding.btnEndSession.setOnClickListener {
            shell.endCurrentSession()
        }
        binding.btnReadyToSync.setOnClickListener {
            shell.switchTab(R.id.nav_studio)
        }

        refreshUi()
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val code = shell.app.meshManager.currentTeamCode
        val inSession = code.isNotBlank()

        b.tvTeamHeader.text = if (inSession) {
            getString(R.string.team_header_fmt, code)
        } else {
            getString(R.string.team_no_active_session)
        }
        b.btnEndSession.visibility = if (inSession) View.VISIBLE else View.GONE
        b.cardDjPolicy.visibility = if (inSession && shell.app.meshManager.isHost) View.VISIBLE else View.GONE

        if (inSession && shell.app.meshManager.isHost) {
            b.cardHostRoomQr.visibility = View.VISIBLE
            b.tvRoomQrTitle.text = getString(R.string.room_qr_title_fmt, code)
            val payload = shell.app.meshManager.currentRoomQrPayload.ifBlank {
                RoomQrCodec.encode(code, RoomQrCodec.getLocalIpv4Addresses())
            }
            if (payload != lastQrPayload) {
                lastQrPayload = payload
                val qrBmp = RoomQrCodec.generateQrBitmap(payload, 440)
                b.ivHostRoomQr.setImageBitmap(qrBmp)
            }
        } else {
            b.cardHostRoomQr.visibility = View.GONE
            lastQrPayload = ""
        }

        val pending = shell.pendingDjRequest
        if (inSession && shell.app.meshManager.isHost && pending != null) {
            b.cardIncomingDjRequest.visibility = View.VISIBLE
            b.tvIncomingDjName.text = getString(R.string.dj_request_fmt, pending.deviceName)
        } else {
            b.cardIncomingDjRequest.visibility = View.GONE
        }

        val filtered = if (queryFilter.isBlank()) {
            shell.latestPeers
        } else {
            shell.latestPeers.filter { it.deviceName.contains(queryFilter, ignoreCase = true) }
        }
        peerAdapter.submitList(filtered)

        b.tvTeamEmptyHint.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        b.tvTeamEmptyHint.text = when {
            !inSession -> getString(R.string.team_empty_idle)
            queryFilter.isNotBlank() -> getString(R.string.team_no_search_match)
            !shell.app.meshManager.isHost -> getString(R.string.room_member_connecting_fmt, code)
            else -> getString(R.string.team_waiting_peers_fmt, code)
        }

        val showBuffer = inSession && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LOCAL_FILE
        b.audioBufferSection.visibility = if (showBuffer) View.VISIBLE else View.GONE
        if (showBuffer) {
            b.tvBufferTrackTitle.text = shell.activeTrackTitle.ifBlank { getString(R.string.studio_no_audio_title) }
            b.tvBufferTrackPct.text = getString(R.string.buffered_pct_fmt, shell.currentBufferPct)
            bufferAdapter.submitList(shell.latestPeers)
            val allBuffered = shell.latestPeers.isNotEmpty() && shell.latestPeers.all { it.bufferedReady }
            b.btnReadyToSync.isEnabled = allBuffered
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
