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
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentTeamBinding
import com.syncwave.app.mesh.ApkShareManager
import com.syncwave.app.mesh.HttpAudioSidecarServer
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.ui.widget.BufferPeerAdapter
import com.syncwave.app.ui.widget.PeerListAdapter
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.ReferralManager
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
    private var hostSettingsExpanded = false
    private var activeInviteDialog: WaveyDialogs.InviteDialogHandle? = null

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
            shell.clearPendingDjRequest()
        }
        binding.btnDeclineDj.setOnClickListener {
            shell.app.meshManager.djTokenManager.decidePendingRequest(false, shell.app.meshManager)
            shell.clearPendingDjRequest()
        }
        binding.btnAcceptPauseAll.setOnClickListener {
            val req = shell.pendingPauseAllRequest ?: return@setOnClickListener
            shell.app.meshManager.decidePauseAllRequest(req.first, approved = true)
            shell.clearPendingPauseAllRequest()
        }
        binding.btnDeclinePauseAll.setOnClickListener {
            val req = shell.pendingPauseAllRequest ?: return@setOnClickListener
            shell.app.meshManager.decidePauseAllRequest(req.first, approved = false)
            shell.clearPendingPauseAllRequest()
        }
        binding.btnEndSession.setOnClickListener {
            shell.endCurrentSession()
        }
        binding.btnMemberOpenPlayer.setOnClickListener {
            shell.switchTab(R.id.nav_studio)
        }
        binding.btnMemberRequestDj.setOnClickListener {
            if (shell.app.meshManager.isLocalActiveDj()) {
                shell.yieldDjControlToHost()
            } else {
                shell.app.meshManager.requestDjRole(shell.currentShareMode)
                WaveyDialogs.showToast(requireContext(), "Turn request sent to Host")
            }
        }
        binding.btnRoomHostQuick.setOnClickListener {
            shell.startHostSession()
        }
        binding.btnRoomJoinQuick.setOnClickListener {
            startActivity(android.content.Intent(requireContext(), MemberJoinActivity::class.java))
        }
        binding.tvToggleHostSettings.setOnClickListener {
            hostSettingsExpanded = !hostSettingsExpanded
            refreshUi()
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
        binding.btnInviteFriends.setOnClickListener {
            openInviteFriendsModal(shell)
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
        val mesh = shell.app.meshManager
        val code = mesh.currentTeamCode
        val inSession = code.isNotBlank()
        val isHost = mesh.isHost

        b.tvTeamHeader.text = if (inSession) {
            getString(R.string.team_header_fmt, code)
        } else {
            getString(R.string.team_no_active_session)
        }
        ProfileAvatarHelper.bindAvatar(requireContext(), b.ivRoomUserAvatar)
        b.tvRoomUserName.text = getString(R.string.room_you_badge_fmt, mesh.localDisplayName())
        b.llRoomSelfUser.setOnClickListener { shell.switchTab(R.id.nav_profile) }
        b.btnEndSession.visibility = if (inSession) View.VISIBLE else View.GONE
        b.btnEndSession.setText(if (isHost) R.string.end_session else R.string.leave_room)

        // Receiver / Member Connected Room Status Card
        if (inSession && !isHost) {
            b.cardMemberRoomStatus.visibility = View.VISIBLE
            val connected = mesh.isRoomConnected
            val reconnecting = mesh.isReconnecting
            val peerList = mesh.getRoomRosterOrPeers()
            val ctx = requireContext()
            if (reconnecting) {
                b.cardMemberRoomStatus.setCardBackgroundColor(
                    ContextCompat.getColor(ctx, R.color.wavey_warning_bg)
                )
                b.tvMemberStatusBadge.setText(R.string.member_reconnecting_badge)
                b.tvMemberStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.wavey_warning_text))
            } else if (connected) {
                b.cardMemberRoomStatus.setCardBackgroundColor(
                    ContextCompat.getColor(ctx, R.color.sw_pastel_mint)
                )
                b.tvMemberStatusBadge.setText(R.string.member_connected_badge)
                b.tvMemberStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.sw_status_ready))
            } else {
                b.cardMemberRoomStatus.setCardBackgroundColor(
                    ContextCompat.getColor(ctx, R.color.sw_surface_white)
                )
                b.tvMemberStatusBadge.setText(R.string.member_connecting_badge)
                b.tvMemberStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.sw_coral_dark))
            }
            val measuredRtt = peerList.firstOrNull { it.isHostDevice && it.syncRttMs > 0L }?.syncRttMs
                ?: mesh.clockSync.lastRttMs
            val stability = mesh.latestStabilitySnapshot
            b.tvMemberSyncSpeed.text = when {
                reconnecting -> "${mesh.reconnectAttempt.coerceAtLeast(1)}/${Constants.AUTO_REJOIN_MAX_ATTEMPTS}"
                !connected -> "Searching Wi-Fi / Hotspot…"
                measuredRtt > 0L -> "Sync: ${measuredRtt} ms • ${stability.formatSummaryLabel()}"
                else -> "Sync target: < 20 ms"
            }
            val hostName = mesh.hostDisplayName.ifBlank {
                peerList.firstOrNull { it.isHostDevice }?.deviceName ?: "Host"
            }
            val deviceTotal = if (connected) peerList.size + 1 else 1
            b.tvMemberHostInfo.text = when {
                reconnecting -> getString(
                    R.string.member_reconnecting_progress_fmt,
                    code,
                    mesh.reconnectAttempt.coerceAtLeast(1),
                    Constants.AUTO_REJOIN_MAX_ATTEMPTS
                )
                connected -> "Host: $hostName • $deviceTotal phone${if (deviceTotal == 1) "" else "s"} in room"
                else -> "Joining Room $code…"
            }
            b.tvMemberNowPlaying.text = when {
                reconnecting -> "Back on Wi-Fi or Hotspot? SyncWave will rejoin automatically."
                !connected -> "Stay on the same Wi-Fi or Host Hotspot"
                shell.hasSelectedAudio -> {
                    val dj = shell.activeDjLabel.ifBlank { mesh.currentDjDisplayLabel() }
                    val src = shell.activeTrackTitle.ifBlank { shell.activeSourceLabel }
                    "Playing now: $dj • $src"
                }
                else -> "Nothing playing yet — Host can start a song or app"
            }
            val myOut = if (mesh.localOutputType == com.syncwave.app.model.AudioOutputType.HEADSET) {
                "Headphones"
            } else {
                "Phone Speaker"
            }
            b.tvMemberMyOutput.text = "This phone: $myOut (switches automatically)"
            val iAmDj = mesh.isLocalActiveDj()
            b.btnMemberRequestDj.isEnabled = connected
            b.btnMemberRequestDj.setText(
                if (iAmDj) R.string.member_give_back_turn else R.string.member_take_turn
            )
            b.btnMemberOpenPlayer.isEnabled = connected
        } else {
            b.cardMemberRoomStatus.visibility = View.GONE
        }

        b.tvToggleHostSettings.visibility = if (inSession && isHost) View.VISIBLE else View.GONE
        b.tvToggleHostSettings.text = if (hostSettingsExpanded) {
            "${getString(R.string.room_options_toggle)} ▲"
        } else {
            "${getString(R.string.room_options_toggle)} ▾"
        }
        b.cardDjPolicy.visibility = if (inSession && isHost && hostSettingsExpanded) View.VISIBLE else View.GONE
        if (inSession && isHost) {
            val keyLocked = mesh.admissionMode == RoomAdmissionMode.KEY_LOCKED
            b.llHostRoomPasscode.visibility = if (keyLocked) View.VISIBLE else View.GONE
            if (keyLocked) {
                b.tvHostRoomPasscode.text = getString(R.string.host_room_key_fmt, mesh.roomPasscode)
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
                b.tvHttpSidecarUrl.text = "Browser stream ready on :${Constants.HTTP_SIDECAR_PORT}"
            } else {
                b.tvHttpSidecarUrl.visibility = View.GONE
            }
        }

        val pendingJoin = shell.pendingJoinRequest
        if (inSession && isHost && pendingJoin != null) {
            b.cardIncomingJoinRequest.visibility = View.VISIBLE
            b.tvIncomingJoinName.text = getString(R.string.join_request_fmt, pendingJoin.deviceName)
        } else {
            b.cardIncomingJoinRequest.visibility = View.GONE
        }

        if (inSession && isHost) {
            b.cardHostRoomQr.visibility = View.VISIBLE
            b.tvRoomQrTitle.text = getString(R.string.room_qr_title_fmt, code)
            val localIps = RoomQrCodec.getLocalIpv4Addresses()
            val hotspotActive = mesh.isInstantHotspotActive
            b.btnInstantHotspot.setText(
                if (hotspotActive) R.string.stop_instant_hotspot else R.string.start_instant_hotspot
            )
            b.tvHostNetworkInfo.text = when {
                hotspotActive -> {
                    val ipLabel = localIps.firstOrNull() ?: "Preparing…"
                    "Hotspot: ${mesh.instantHotspotSsid} • Pass: ${mesh.instantHotspotPassphrase} • $ipLabel"
                }
                localIps.isNotEmpty() -> {
                    val band = com.syncwave.app.util.RadioCheckHelper.getWifiBandInfo(requireContext()).bandLabel
                    "Room Code: $code • $band (Tap for details)"
                }
                else ->
                    getString(R.string.host_no_lan_ip_hint)
            }
            val payload = mesh.currentRoomQrPayload.ifBlank {
                RoomQrCodec.encode(
                    code,
                    localIps,
                    mesh.instantHotspotSsid,
                    mesh.instantHotspotPassphrase,
                    mesh.roomSecret
                )
            }
            if (payload != lastQrPayload) {
                lastQrPayload = payload
                qrGeneratedAtMs = System.currentTimeMillis()
                val qrBmp = RoomQrCodec.generateQrBitmap(payload, 440)
                b.ivHostRoomQr.setImageBitmap(qrBmp)
            }
            val sessionInvites = mesh.friendsJoinedViaInvite
            val qrApkDownloads = shell.coreService?.latestApkDownloadProgress()?.qrDownloadsCompleted ?: 0
            val totalPts = ReferralManager.getPoints(requireContext())
            if (sessionInvites > 0 || qrApkDownloads > 0 || totalPts > 0) {
                b.tvInviteBadge.visibility = View.VISIBLE
                val latestName = mesh.lastInvitedPeerName
                b.tvInviteBadge.text = when {
                    sessionInvites == 1 && latestName.isNotBlank() ->
                        "${getString(R.string.invite_celebrate_fmt, latestName)} (+10 pts each • Total $totalPts pts)"
                    sessionInvites > 1 && latestName.isNotBlank() ->
                        "🎉 $sessionInvites referred friends joined (latest: $latestName • Total $totalPts pts)"
                    sessionInvites > 0 ->
                        "🎉 $sessionInvites referred friend${if (sessionInvites == 1) "" else "s"} joined ($totalPts pts)"
                    qrApkDownloads > 0 ->
                        "APK downloaded via QR $qrApkDownloads time${if (qrApkDownloads == 1) "" else "s"} • Waiting for friend to join"
                    else ->
                        "Verified Referral Points: $totalPts pts (+10 pts each)"
                }
            } else {
                b.tvInviteBadge.visibility = View.GONE
            }
            updateQrFreshnessText()
        } else {
            b.cardHostRoomQr.visibility = View.GONE
            lastQrPayload = ""
            qrGeneratedAtMs = 0L
        }

        val pending = shell.pendingDjRequest
        if (inSession && isHost && pending != null) {
            b.cardIncomingDjRequest.visibility = View.VISIBLE
            b.tvIncomingDjName.text = getString(R.string.dj_request_fmt, pending.deviceName)
        } else {
            b.cardIncomingDjRequest.visibility = View.GONE
        }

        val pendingPause = shell.pendingPauseAllRequest
        if (inSession && isHost && pendingPause != null) {
            b.cardIncomingPauseAllRequest.visibility = View.VISIBLE
            b.tvIncomingPauseAllName.text = getString(R.string.pause_all_request_fmt, pendingPause.second)
        } else {
            b.cardIncomingPauseAllRequest.visibility = View.GONE
        }

        val rawPeers = if (shell.latestPeers.isNotEmpty()) shell.latestPeers else mesh.getRoomRosterOrPeers()
        val filtered = if (queryFilter.isBlank()) {
            rawPeers
        } else {
            rawPeers.filter { it.deviceName.contains(queryFilter, ignoreCase = true) }
        }
        peerAdapter.submitList(filtered)

        b.etSearchPeers.visibility = if (inSession && (rawPeers.size >= 4 || queryFilter.isNotBlank())) {
            View.VISIBLE
        } else {
            View.GONE
        }
        b.tvRoomPeersHeading.visibility = if (inSession && rawPeers.isNotEmpty()) View.VISIBLE else View.GONE
        b.tvRoomPeersHeading.text = getString(R.string.room_people_heading_fmt, rawPeers.size + 1)

        b.llRoomIdleActions.visibility = if (!inSession) View.VISIBLE else View.GONE
        val showEmptyHint = when {
            !inSession -> true
            queryFilter.isNotBlank() && filtered.isEmpty() -> true
            !isHost && mesh.isRoomConnected -> false
            filtered.isEmpty() -> true
            else -> false
        }
        b.tvTeamEmptyHint.visibility = if (showEmptyHint) View.VISIBLE else View.GONE
        b.tvTeamEmptyHint.text = when {
            !inSession -> getString(R.string.team_empty_idle)
            queryFilter.isNotBlank() -> getString(R.string.team_no_search_match)
            !isHost -> getString(R.string.room_member_connecting_fmt, code)
            else -> getString(R.string.team_waiting_peers_fmt, code)
        }

        val showBuffer = inSession && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LOCAL_FILE
        b.audioBufferSection.visibility = if (showBuffer) View.VISIBLE else View.GONE
        if (showBuffer) {
            b.tvBufferTrackTitle.text = shell.activeTrackTitle.ifBlank { getString(R.string.studio_no_audio_title) }
            b.tvBufferTrackPct.text = getString(R.string.buffered_pct_fmt, shell.currentBufferPct)
            bufferAdapter.submitList(rawPeers)
            val allBuffered = rawPeers.isNotEmpty() && rawPeers.all { it.bufferedReady }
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
        val rtt = if (peer.syncRttMs > 0L) {
            val quality = if (peer.syncRttMs <= 20L) "Great" else "Busy Wi-Fi"
            "${peer.syncRttMs} ms ($quality)"
        } else {
            "Checking…"
        }
        val role = when {
            peer.isHostDevice && peer.isActiveDj -> "Room Host (Playing Now)"
            peer.isHostDevice -> "Room Host"
            peer.isActiveDj -> "Playing Now"
            else -> "Listening"
        }
        val outLabel = if (peer.outputType == com.syncwave.app.model.AudioOutputType.HEADSET) {
            "Headphones"
        } else {
            "Phone Speaker"
        }
        val summary = "Role: $role\nSpeaker Zone: ${peer.zoneRole.label}\nSound Output: $outLabel\nSync Delay: $rtt"
        if (shell.app.meshManager.isHost && !peer.isHostDevice) {
            WaveyDialogs.showAction(
                context = ctx,
                title = peer.deviceName,
                message = summary,
                positiveLabel = getString(R.string.peer_speaker_role_btn),
                negativeLabel = getString(R.string.close_dialog)
            ) {
                WaveyDialogs.showSpatialRoleSelector(
                    context = ctx,
                    currentRole = peer.zoneRole,
                    targetName = peer.deviceName,
                    onRemovePeer = { shell.app.meshManager.kickPeer(peer.endpointId) }
                ) { chosen ->
                    shell.app.meshManager.assignPeerZoneRole(peer.endpointId, chosen)
                }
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

    private fun openInviteFriendsModal(shell: MainShellActivity) {
        val ctx = context ?: return
        val localIp = RoomQrCodec.getLocalIpv4Addresses().firstOrNull()
        if (localIp.isNullOrBlank()) {
            WaveyDialogs.showAction(
                context = ctx,
                title = "Start Wi-Fi or Hotspot First",
                message = "Connect both phones to the same Wi-Fi, or tap Instant Hotspot first so your friend can download SyncWave offline.",
                positiveLabel = getString(R.string.ok_label),
                negativeLabel = null
            )
            return
        }
        val svc = shell.coreService
        if (svc == null) {
            Toast.makeText(ctx, "Starting server… try again", Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val refId = ReferralManager.getOrCreateUserId(ctx)
        val refName = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
            ?: getString(R.string.default_user_name)
        val refTok = ReferralManager.issueInviteToken(ctx)

        svc.apkProgressListener = { prog ->
            activeInviteDialog?.updateProgress(prog)
            refreshUi()
        }
        svc.setInviteApkServerEnabled(true, refId, refName, refTok) { started ->
            if (!started || _binding == null) {
                Toast.makeText(ctx, "Could not start offline invite server (:45457)", Toast.LENGTH_SHORT).show()
                return@setInviteApkServerEnabled
            }
            val baseUrl = svc.inviteFriendUrl() ?: RoomQrCodec.encodeInviteUrl(localIp)
            val port = android.net.Uri.parse(baseUrl).port.takeIf { it > 0 } ?: Constants.HTTP_SIDECAR_PORT
            val qrUrl = RoomQrCodec.encodeQrInviteUrl(localIp, port, refId, refName, refTok)
            val websiteUrl = RoomQrCodec.encodeWebsiteInviteUrl(
                roomCode = shell.app.meshManager.currentTeamCode,
                referrerId = refId,
                referrerName = refName,
                referralToken = refTok
            )
            val qrBmp = RoomQrCodec.generateInviteQrBitmap(qrUrl, 460)
            val apkCandidate = ApkShareManager.resolveApkCandidate(ctx.applicationContext)
            activeInviteDialog?.dismiss()
            activeInviteDialog = WaveyDialogs.showInviteFriendDialog(
                context = ctx,
                inviteUrl = baseUrl,
                qrBitmap = qrBmp,
                apkCandidate = apkCandidate,
                initialProgress = svc.latestApkDownloadProgress(),
                sessionInviteJoins = shell.app.meshManager.friendsJoinedViaInvite,
                totalInviteJoins = shell.app.meshManager.totalFriendsJoinedViaInvite(),
                onShareLink = {
                    val shareText = buildString {
                        append("Join my SyncWave Room ${shell.app.meshManager.currentTeamCode} & earn +10 pts each!\n")
                        append("Online download website: $websiteUrl\n")
                        append("Offline (same Wi-Fi/Hotspot): $qrUrl")
                    }
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                    }
                    startActivity(android.content.Intent.createChooser(intent, getString(R.string.invite_share_link)))
                },
                onClosed = {
                    svc.apkProgressListener = null
                }
            )
        }
    }

    fun onFriendJoinedViaInvite(peerName: String, sessionCount: Int, totalCount: Int) {
        activeInviteDialog?.onFriendJoinedCelebration(peerName, sessionCount, totalCount)
        val badge = _binding?.tvInviteBadge ?: return
        badge.visibility = View.VISIBLE
        badge.text = getString(R.string.invite_celebrate_fmt, peerName)
        badge.scaleX = 0.85f
        badge.scaleY = 0.85f
        badge.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(420L)
            .setInterpolator(OvershootInterpolator(2.2f))
            .start()
    }

    private fun showDiagnosticsDialog(shell: MainShellActivity) {
        val ctx = context ?: return
        WaveyDialogs.showDiagnostics(ctx, shell.app.meshManager.getDiagnosticsReport())
    }

    override fun onDestroyView() {
        uiHandler.removeCallbacks(qrFreshnessTicker)
        lastQrPayload = ""
        activeInviteDialog?.dismiss()
        activeInviteDialog = null
        (activity as? MainShellActivity)?.coreService?.apkProgressListener = null
        _binding = null
        super.onDestroyView()
    }
}
