package com.syncwave.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentTeamBinding
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.ui.widget.BufferPeerAdapter
import com.syncwave.app.ui.widget.PeerListAdapter
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TeamFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentTeamBinding? = null
    private val binding get() = _binding!!
    private lateinit var peerAdapter: PeerListAdapter
    private val bufferAdapter = BufferPeerAdapter()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var queryFilter = ""
    private var lastQrPayload = ""
    private var qrGeneratedAtMs = 0L
    private var suppressSidecarToggle = false

    private val qrFreshnessTicker = object : Runnable {
        override fun run() {
            updateQrFreshnessText()
            uiHandler.postDelayed(this, 15_000L)
        }
    }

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

        peerAdapter = PeerListAdapter { peer ->
            showPeerDetailsDialog(shell, peer)
        }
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

        val initialChip = when (shell.app.meshManager.admissionMode) {
            RoomAdmissionMode.OPEN -> R.id.chipAdmissionOpen
            RoomAdmissionMode.KEY_LOCKED -> R.id.chipAdmissionKey
            RoomAdmissionMode.ASK_HOST -> R.id.chipAdmissionAsk
        }
        binding.chipGroupAdmission.check(initialChip)
        binding.chipGroupAdmission.setOnCheckedStateChangeListener { _, checkedIds ->
            val mode = when (checkedIds.firstOrNull()) {
                R.id.chipAdmissionOpen -> RoomAdmissionMode.OPEN
                R.id.chipAdmissionKey -> RoomAdmissionMode.KEY_LOCKED
                else -> RoomAdmissionMode.ASK_HOST
            }
            shell.app.meshManager.updateAdmissionMode(mode)
            prefs.edit().putString(Constants.PREF_ROOM_ADMISSION_MODE, mode.name).apply()
            refreshUi()
        }
        binding.btnRegenPasscode.setOnClickListener {
            shell.app.meshManager.regenerateRoomPasscode()
            refreshUi()
        }
        binding.switchHttpSidecar.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSidecarToggle) return@setOnCheckedChangeListener
            val svc = shell.coreService
            if (svc == null) {
                suppressSidecarToggle = true
                binding.switchHttpSidecar.isChecked = false
                suppressSidecarToggle = false
                Toast.makeText(requireContext(), "Service initializing… try again", Toast.LENGTH_SHORT).show()
                return@setOnCheckedChangeListener
            }
            svc.setHttpSidecarEnabled(isChecked) {
                refreshUi()
            }
        }
        binding.tvHttpSidecarUrl.setOnClickListener {
            val url = shell.coreService?.httpSidecarBrowserUrl() ?: return@setOnClickListener
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SyncWave Browser Audio", url))
            Toast.makeText(requireContext(), R.string.http_sidecar_copied, Toast.LENGTH_SHORT).show()
        }

        binding.btnAcceptJoin.setOnClickListener {
            val req = shell.pendingJoinRequest ?: return@setOnClickListener
            shell.app.meshManager.decidePendingJoin(req.endpointId, approved = true)
            shell.clearPendingJoinRequest()
        }
        binding.btnDeclineJoin.setOnClickListener {
            val req = shell.pendingJoinRequest ?: return@setOnClickListener
            shell.app.meshManager.decidePendingJoin(req.endpointId, approved = false)
            shell.clearPendingJoinRequest()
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
        binding.btnRegenerateQr.setOnClickListener {
            lastQrPayload = ""
            qrGeneratedAtMs = System.currentTimeMillis()
            shell.app.meshManager.regenerateHostQr()
            refreshUi()
            Toast.makeText(requireContext(), R.string.qr_regenerated_toast, Toast.LENGTH_SHORT).show()
        }
        binding.tvHostNetworkInfo.setOnClickListener {
            showDiagnosticsDialog(shell)
        }
        binding.btnInstantHotspot.setOnClickListener {
            if (shell.app.meshManager.isInstantHotspotActive) {
                shell.app.meshManager.stopInstantHotspot()
                lastQrPayload = ""
                refreshUi()
                Toast.makeText(requireContext(), R.string.instant_hotspot_stopped, Toast.LENGTH_SHORT).show()
            } else {
                binding.btnInstantHotspot.isEnabled = false
                binding.btnInstantHotspot.setText(R.string.starting_instant_hotspot)
                shell.app.meshManager.startInstantHotspot { ok, detail ->
                    val b = _binding ?: return@startInstantHotspot
                    b.btnInstantHotspot.isEnabled = true
                    if (ok) {
                        lastQrPayload = ""
                        refreshUi()
                        Toast.makeText(
                            requireContext(),
                            getString(R.string.instant_hotspot_ready_fmt, detail.orEmpty()),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        refreshUi()
                        WaveyDialogs.showAction(
                            context = requireContext(),
                            title = "Instant Hotspot Unavailable",
                            message = detail ?: "Turn on Mobile Hotspot or connect both phones to the same Wi-Fi router, then tap Refresh QR.",
                            positiveLabel = "Wi-Fi / Hotspot",
                            negativeLabel = "Close"
                        ) {
                            runCatching {
                                startActivity(android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                            }
                        }
                    }
                }
            }
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(qrFreshnessTicker)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(qrFreshnessTicker)
        super.onPause()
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
            val keyLocked = shell.app.meshManager.admissionMode == RoomAdmissionMode.KEY_LOCKED
            b.llHostRoomPasscode.visibility = if (keyLocked) View.VISIBLE else View.GONE
            if (keyLocked) {
                b.tvHostRoomPasscode.text = getString(R.string.host_room_key_fmt, shell.app.meshManager.roomPasscode)
            }
            val sidecarOn = shell.coreService?.isHttpSidecarEnabled == true
            suppressSidecarToggle = true
            b.switchHttpSidecar.isChecked = sidecarOn
            suppressSidecarToggle = false
            val sidecarUrl = shell.coreService?.httpSidecarBrowserUrl()
            if (sidecarOn && sidecarUrl != null) {
                b.tvHttpSidecarUrl.visibility = View.VISIBLE
                b.tvHttpSidecarUrl.text = "Open in browser: $sidecarUrl (Tap to copy)"
            } else if (sidecarOn) {
                b.tvHttpSidecarUrl.visibility = View.VISIBLE
                b.tvHttpSidecarUrl.text = "Listening on :${Constants.HTTP_SIDECAR_PORT} (connect Wi-Fi/Hotspot for LAN URL)"
            } else {
                b.tvHttpSidecarUrl.visibility = View.GONE
            }
        }

        val pendingJoin = shell.pendingJoinRequest
        if (inSession && shell.app.meshManager.isHost && pendingJoin != null) {
            b.cardIncomingJoinRequest.visibility = View.VISIBLE
            b.tvIncomingJoinName.text = getString(R.string.join_request_fmt, pendingJoin.deviceName)
        } else {
            b.cardIncomingJoinRequest.visibility = View.GONE
        }

        if (inSession && shell.app.meshManager.isHost) {
            b.cardHostRoomQr.visibility = View.VISIBLE
            b.tvRoomQrTitle.text = getString(R.string.room_qr_title_fmt, code)
            val localIps = RoomQrCodec.getLocalIpv4Addresses()
            val hotspotActive = shell.app.meshManager.isInstantHotspotActive
            b.btnInstantHotspot.setText(
                if (hotspotActive) R.string.stop_instant_hotspot else R.string.start_instant_hotspot
            )
            b.tvHostNetworkInfo.text = when {
                hotspotActive -> {
                    val ipLabel = localIps.firstOrNull() ?: "Preparing IP..."
                    "Hotspot: ${shell.app.meshManager.instantHotspotSsid} • Pass: ${shell.app.meshManager.instantHotspotPassphrase} • $ipLabel (Tap for diagnostics)"
                }
                localIps.isNotEmpty() ->
                    "Host IP: ${localIps.joinToString(", ")} • Port ${Constants.TCP_CONTROL_PORT} (Tap for diagnostics)"
                else ->
                    getString(R.string.host_no_lan_ip_hint)
            }
            val payload = shell.app.meshManager.currentRoomQrPayload.ifBlank {
                RoomQrCodec.encode(
                    code,
                    localIps,
                    shell.app.meshManager.instantHotspotSsid,
                    shell.app.meshManager.instantHotspotPassphrase,
                    shell.app.meshManager.roomSecret
                )
            }
            if (payload != lastQrPayload) {
                lastQrPayload = payload
                qrGeneratedAtMs = System.currentTimeMillis()
                val qrBmp = RoomQrCodec.generateQrBitmap(payload, 440)
                b.ivHostRoomQr.setImageBitmap(qrBmp)
            }
            updateQrFreshnessText()
        } else {
            b.cardHostRoomQr.visibility = View.GONE
            lastQrPayload = ""
            qrGeneratedAtMs = 0L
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

    private fun updateQrFreshnessText() {
        val b = _binding ?: return
        val ctx = context ?: return
        if (qrGeneratedAtMs <= 0L) return
        val elapsedMs = System.currentTimeMillis() - qrGeneratedAtMs
        if (elapsedMs >= 120_000L) {
            b.tvRoomQrFreshness.text = getString(R.string.qr_stale_warning)
            b.tvRoomQrFreshness.setTextColor(ContextCompat.getColor(ctx, R.color.sw_coral_dark))
        } else {
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(qrGeneratedAtMs))
            b.tvRoomQrFreshness.text = getString(R.string.qr_fresh_fmt, timeStr)
            b.tvRoomQrFreshness.setTextColor(ContextCompat.getColor(ctx, R.color.sw_status_ready))
        }
    }

    private fun showPeerDetailsDialog(shell: MainShellActivity, peer: PeerDevice) {
        val ctx = context ?: return
        val ip = shell.app.meshManager.getPeerIp(peer.endpointId) ?: "Unknown"
        val rtt = if (peer.syncRttMs > 0L) "${peer.syncRttMs} ms (${peer.syncQuality.name})" else "Measuring…"
        val role = if (peer.isActiveDj) "Active DJ" else "Listener"
        val summary = "IP Address: $ip\nOutput: ${peer.outputLabel}\nClock Delay: $rtt\nRole: $role"
        if (shell.app.meshManager.isHost) {
            WaveyDialogs.showAction(
                context = ctx,
                title = peer.deviceName,
                message = summary,
                positiveLabel = getString(R.string.remove_peer),
                negativeLabel = getString(R.string.close_dialog)
            ) {
                shell.app.meshManager.kickPeer(peer.endpointId)
            }
        } else {
            WaveyDialogs.showAction(
                context = ctx,
                title = peer.deviceName,
                message = summary,
                positiveLabel = getString(R.string.ok_label),
                negativeLabel = null
            )
        }
    }

    private fun showDiagnosticsDialog(shell: MainShellActivity) {
        val ctx = context ?: return
        WaveyDialogs.showDiagnostics(ctx, shell.app.meshManager.getDiagnosticsReport())
    }

    override fun onDestroyView() {
        uiHandler.removeCallbacks(qrFreshnessTicker)
        _binding = null
        super.onDestroyView()
    }
}
