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
        val code = shell.app.meshManager.currentTeamCode.ifBlank { "----" }
        b.tvTeamHeader.text = getString(R.string.team_header_fmt, code)

        b.cardDjPolicy.visibility = if (shell.app.meshManager.isHost) View.VISIBLE else View.GONE

        val pending = shell.pendingDjRequest
        if (shell.app.meshManager.isHost && pending != null) {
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

        b.audioBufferSection.visibility =
            if (shell.currentShareMode == ShareMode.LOCAL_FILE) View.VISIBLE else View.GONE
        b.tvBufferTrackTitle.text = shell.activeTrackTitle
        b.tvBufferTrackPct.text = getString(R.string.buffered_pct_fmt, shell.currentBufferPct)
        bufferAdapter.submitList(shell.latestPeers)

        val allBuffered = shell.latestPeers.isNotEmpty() && shell.latestPeers.all { it.bufferedReady }
        b.btnReadyToSync.isEnabled = allBuffered
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
