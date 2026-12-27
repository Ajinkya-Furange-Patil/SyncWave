package com.syncwave.app.mesh

import android.content.Context
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.data.SessionDao
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.AudioCodecOption
import com.syncwave.app.model.AudioOutputType
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.DetailedOutputType
import com.syncwave.app.model.DeviceAudioProfile
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.model.SpatialZoneRole
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.security.AuthKind
import com.syncwave.app.security.ChaCha20Poly1305
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.security.RoomCrypto
import com.syncwave.app.security.RoomCrypto.toHex
import com.syncwave.app.service.SyncWaveTileService
import com.syncwave.app.sync.AdaptiveJitterController
import com.syncwave.app.sync.ClockSample
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.util.ReferralManager
import com.syncwave.app.sync.NetworkStabilitySnapshot
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import com.syncwave.app.util.RadioCheckHelper
import com.syncwave.app.widget.SyncWaveWidgetProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.security.KeyPair
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class PendingJoinRequest(
    val endpointId: String,
    val deviceName: String,
    val createdAtMs: Long
)

class SyncWaveMeshManager(
    private val context: Context,
    private val sessionDao: SessionDao,
    private val cacheManager: TrackCacheManager
) : DjTokenManager.Listener {

    interface MeshEventListener {
        fun onPeersUpdated(peers: List<PeerDevice>)
        fun onActiveDjUpdated(djId: String, streamId: Int)
        fun onDjApprovalPrompt(request: PendingDjRequest)
        fun onDjApprovalCleared() {}
        fun onDjDecisionReceived(approved: Boolean, reason: String)
        fun onPauseAllApprovalPrompt(requesterId: String, deviceName: String) {}
        fun onGlobalPauseRequested(byName: String, paused: Boolean) {}
        fun onTrackMetadataReceived(meta: TrackMetadata)
        fun onTrackReadyForPlayback(meta: TrackMetadata, localFile: File)
        fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long)
        fun onPositionHeartbeatReceived(hostElapsedMs: Long, positionMs: Long, isPlaying: Boolean) {}
        fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String)
        fun onStreamSilence(sourceApp: String)
        fun onSessionEnded(reason: String)
        fun onDiscoveryTimedOut()
        fun onError(message: String)
        fun onRoomQrUpdated(qrPayload: String) {}
        fun onJoinApprovalPrompt(request: PendingJoinRequest) {}
        fun onKeyRequiredForRoom(roomCode: String) {}
        fun onReconnectingStateChanged(
            isReconnecting: Boolean,
            attempt: Int,
            maxAttempts: Int,
            message: String
        ) {}
        fun onReconnectedToRoom(roomCode: String, isLiveMode: Boolean, effectiveJitterMs: Int) {}
        fun onConnectionStabilityUpdated(snapshot: NetworkStabilitySnapshot) {}
        fun onZoneRoleUpdated(role: SpatialZoneRole) {}
        fun onSilentDiscoChanged(enabled: Boolean, privacySpeakerMuted: Boolean) {}
        fun onCalibrationChirpRequested(targetAnchorMs: Long, isSelfPlay: Boolean) {}
        fun onSharedDeviceProfileReceived(profile: DeviceAudioProfile) {}
        fun onDeviceOutputProfileApplied(detailedOutput: DetailedOutputType, offsetMs: Int) {}
        fun onInviteFriendJoined(peerName: String, sessionInviteCount: Int, totalInviteCount: Int) {}
        fun onReferralVerified(
            peerName: String,
            peerId: String,
            role: String,
            pointsAwarded: Int,
            totalPoints: Int
        ) {}
    }

    private data class HostChallengeState(
        val nonceH: ByteArray,
        val nonceHHex: String,
        val ecdhPair: KeyPair,
        val pubHBase64: String
    )

    private data class PendingAdmission(
        val endpointId: String,
        val deviceName: String,
        val outputType: AudioOutputType,
        val sessionKeys: RoomCrypto.PeerSessionKeys,
        val macH: String,
        val timeoutRunnable: Runnable,
        val viaInvite: Boolean = false,
        val avatarId: String = "wavey_coral",
        val peerRefId: String = "",
        val claimedReferrerId: String = "",
        val referralToken: String = ""
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private val seqCounter = AtomicLong(1)
    private val burstCounter = AtomicInteger(1)
    private val nextMemberSlot = AtomicInteger(1)
    private val secureRandom = SecureRandom()

    private val transport: LanMeshTransport = LanMeshTransport(context, cacheManager)

    @Volatile
    private var anchorEndpointId: String = DjTokenManager.ANCHOR_ID

    val clockSync = ClockSyncProtocol()
    val djTokenManager = DjTokenManager(mainHandler)

    private val verifiedPeers = ConcurrentHashMap<String, PeerDevice>()
    private val pendingAuthTimers = ConcurrentHashMap<String, Runnable>()
    private val pendingHostChallenges = ConcurrentHashMap<String, HostChallengeState>()
    private val pendingAdmissions = ConcurrentHashMap<String, PendingAdmission>()
    private val pingSamples = ConcurrentHashMap<String, MutableList<ClockSample>>()

    var listener: MeshEventListener? = null
    var isHost: Boolean = false
        private set
    var currentTeamCode: String = ""
        private set
    var currentRoomQrPayload: String = ""
        private set
    var currentSessionId: Long = -1L
        private set
    var activeTrackMeta: TrackMetadata? = null
        private set
    private var activeTrackUri: Uri? = null
    var activeLiveSourceLabel: String? = null
        private set
    private var activeLiveStreamId: Int = 1

    @Volatile
    var localMemberEndpointId: String = ""
        private set
    @Volatile
    var hostDisplayName: String = ""
        private set
    @Volatile
    var activeDjDisplayName: String = ""
        private set
    @Volatile
    var pendingDjRequest: PendingDjRequest? = null
        private set
    @Volatile
    var pendingJoinRequest: PendingJoinRequest? = null
        private set
    @Volatile
    var pendingPauseAllRequest: Pair<String, String>? = null
        private set
    @Volatile
    var pendingDjSourceChooser: Boolean = false
    private val latestRoomRoster = CopyOnWriteArrayList<PeerDevice>()

    val isRoomConnected: Boolean
        get() = !isReconnecting && currentTeamCode.isNotBlank() && (verifiedPeers.isNotEmpty() || latestRoomRoster.isNotEmpty())

    @Volatile
    var admissionMode: RoomAdmissionMode = RoomAdmissionMode.ASK_HOST
    @Volatile
    var roomSecret: String = ""
        private set
    @Volatile
    var roomPasscode: String = ""
        private set
    private var roomAudioKey: ByteArray? = null

    // Member handshake scratch state
    private var joinQrSecret: String = ""
    private var joinPasscode: String = ""
    private var memberEcdhPair: KeyPair? = null
    private var memberAuthKey: ByteArray? = null
    private var memberNonceH: ByteArray? = null
    private var memberNonceM: ByteArray? = null
    private var memberNonceHHex: String = ""
    private var memberNonceMHex: String = ""
    private var memberPubH: String = ""
    private var memberPubM: String = ""
    private var memberSessionKeys: RoomCrypto.PeerSessionKeys? = null

    @Volatile
    var activeJitterMs: Int = Constants.DEFAULT_JITTER_MS
    @Volatile
    var userOffsetMs: Int = 0
    @Volatile
    var nativeUdpSocketReady: Boolean = false
        private set
    var localOutputType: AudioOutputType = AudioOutputType.SPEAKER

    @Volatile
    var localDetailedOutput: DetailedOutputType = DetailedOutputType.SPEAKER
        private set

    @Volatile
    var silentDiscoEnabled: Boolean = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(Constants.PREF_SILENT_DISCO, false)
        private set

    @Volatile
    var autoCalibrateOnJoin: Boolean = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(Constants.PREF_AUTO_CALIBRATE_JOIN, false)
        private set

    @Volatile
    var lastAcousticConfidence: Float = 0f
    @Volatile
    var lastAcousticMeasuredMs: Int = 0

    @Volatile
    var friendsJoinedViaInvite: Int = 0
        private set

    @Volatile
    var lastInvitedPeerName: String = ""
        private set

    fun totalFriendsJoinedViaInvite(): Int {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(Constants.PREF_TOTAL_INVITE_JOINS, 0)
    }

    @Volatile
    var localZoneRole: SpatialZoneRole = SpatialZoneRole.fromNameOrDefault(
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_SPATIAL_ROLE, SpatialZoneRole.BOOST.name)
    )
        private set

    @Volatile
    var activeCodecOption: AudioCodecOption = AudioCodecOption.fromNameOrDefault(
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_AUDIO_CODEC, AudioCodecOption.ADPCM.name)
    )
        private set

    @Volatile
    var activeOpusBitrateBps: Int = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(Constants.PREF_OPUS_BITRATE_BPS, Constants.DEFAULT_OPUS_BITRATE_BPS)
        private set

    // Phase 9: Reliability telemetry, walk-out auto-rejoin & dynamic jitter state
    @Volatile
    var captureBlockedCount: Int = 0
        private set
    @Volatile
    var lastCaptureBlockedDurationMs: Long = 0L
        private set
    @Volatile
    var isReconnecting: Boolean = false
        private set
    @Volatile
    var reconnectAttempt: Int = 0
        private set
    @Volatile
    var rejoinAttemptTotal: Int = 0
        private set
    @Volatile
    var rejoinSuccessCount: Int = 0
        private set
    @Volatile
    var lastReconnectStateMessage: String = ""
        private set
    val stabilityController = AdaptiveJitterController()
    @Volatile
    var latestStabilitySnapshot: NetworkStabilitySnapshot = NetworkStabilitySnapshot()
        private set

    private var savedRejoinRoomCode: String = ""
    private var savedRejoinQrPayload: String = ""
    private var savedRejoinPasscode: String = ""
    private var savedRejoinDeviceName: String = ""
    private var savedLastHostIp: String = ""
    @Volatile
    private var suppressAutoRejoin: Boolean = false
    @Volatile
    private var awaitingWifiReturn: Boolean = false
    private var pendingRejoinRunnable: Runnable? = null
    private var stabilityCheckRunnable: Runnable? = null

    val isInstantHotspotActive: Boolean
        get() = transport.networkHelper.isInstantHotspotActive
    val instantHotspotSsid: String
        get() = transport.networkHelper.instantHotspotSsid
    val instantHotspotPassphrase: String
        get() = transport.networkHelper.instantHotspotPassphrase

    private var recalibrateRunnable: Runnable? = null

    private val wifiObserver = object : LocalNetworkHelper.WifiStateObserver {
        override fun onWifiAvailable(network: Network) {
            if (isReconnecting && awaitingWifiReturn && !isHost && currentTeamCode.isNotBlank()) {
                awaitingWifiReturn = false
                pendingRejoinRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingRejoinRunnable = null
                executeAutoRejoinAttempt()
            }
        }

        override fun onWifiLost() {
            if (!isHost && currentTeamCode.isNotBlank() && !suppressAutoRejoin) {
                awaitingWifiReturn = true
            }
        }
    }

    private val transportCallback = object : MeshCallback {
        override fun onEndpointConnected(endpointId: String, remoteIp: InetAddress?) {
            if (!isHost) {
                anchorEndpointId = endpointId
            }
            handleEndpointConnected(endpointId)
        }

        override fun onEndpointDisconnected(endpointId: String) {
            handleEndpointDisconnected(endpointId)
        }

        override fun onControlPacketReceived(endpointId: String, jsonBytes: ByteArray) {
            handleControlPacket(endpointId, jsonBytes)
        }

        override fun onFileTransferProgress(endpointId: String, trackUuid: String, percent: Int) {
            verifiedPeers[endpointId]?.let {
                verifiedPeers[endpointId] = it.copy(bufferProgressPct = percent)
                notifyPeers()
            }
        }

        override fun onFileReceived(endpointId: String, meta: TrackMetadata, file: File) {
            if (isHost) {
                if (endpointId != djTokenManager.activeDjId) return
                val actualSha = HashUtils.sha256Hex(file)
                if (meta.sha256.isNotBlank() && !actualSha.equals(meta.sha256, ignoreCase = true)) {
                    mainHandler.post { listener?.onError("Shared song verification failed") }
                    return
                }
                activeTrackMeta = meta
                activeTrackUri = Uri.fromFile(file)
                activeLiveSourceLabel = null
                verifiedPeers[endpointId]?.let { existing ->
                    verifiedPeers[endpointId] = existing.copy(bufferedReady = true, bufferProgressPct = 100)
                }
                val others = verifiedPeers.keys.filter { it != endpointId }
                if (others.isNotEmpty()) {
                    transport.sendFile(others, Uri.fromFile(file), meta)
                }
                broadcastRoomRoster()
                notifyPeers()
                mainHandler.post { listener?.onTrackReadyForPlayback(meta, file) }
                return
            }

            val ack = buildPacket(
                ControlPacket.TYPE_BUFFERED_READY,
                JSONObject()
                    .put("track_uuid", meta.trackUuid)
                    .put("verified_sha256", HashUtils.sha256Hex(file))
                    .put("status", "READY")
            )
            transport.sendControlPacket(endpointId, ack.toUtf8Bytes())
            mainHandler.post { listener?.onTrackReadyForPlayback(meta, file) }
        }

        override fun onDiscoveryTimedOut() {
            if (isReconnecting && !isHost && currentTeamCode.isNotBlank() && !suppressAutoRejoin) {
                handleReconnectAttemptFailed()
                return
            }
            if (verifiedPeers.isEmpty()) {
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Room not found",
                    message = "Could not find Room $currentTeamCode. Tap to retry.",
                    targetTab = "HOME"
                )
                mainHandler.post { listener?.onDiscoveryTimedOut() }
            }
        }

        override fun onTransportFailed(reason: String) {
            mainHandler.post { listener?.onError(reason) }
        }

        override fun onHostInfoUpdated(qrPayload: String) {
            currentRoomQrPayload = qrPayload
            mainHandler.post { listener?.onRoomQrUpdated(qrPayload) }
        }
    }

    fun generateTeamCode(): String {
        val code = Constants.TEAM_CODE_MIN + secureRandom.nextInt(
            Constants.TEAM_CODE_MAX - Constants.TEAM_CODE_MIN + 1
        )
        return code.toString()
    }

    fun regenerateRoomPasscode(): String {
        val next = RoomCrypto.generateRoomPasscode()
        roomPasscode = next
        return next
    }

    fun updateAdmissionMode(mode: RoomAdmissionMode) {
        admissionMode = mode
        if (mode == RoomAdmissionMode.KEY_LOCKED && roomPasscode.isBlank()) {
            roomPasscode = RoomCrypto.generateRoomPasscode()
        }
    }

    fun decidePendingJoin(endpointId: String, approved: Boolean) {
        if (pendingJoinRequest?.endpointId == endpointId) {
            pendingJoinRequest = null
        }
        com.syncwave.app.util.SyncWaveNotifier.cancel(context, Constants.NOTIF_ID_JOIN_REQUEST)
        val pending = pendingAdmissions.remove(endpointId) ?: return
        mainHandler.removeCallbacks(pending.timeoutRunnable)
        if (!isHost) {
            pending.sessionKeys.wipe()
            return
        }
        if (!approved) {
            pending.sessionKeys.wipe()
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject()
                    .put("error_code", "HOST_DECLINED")
                    .put("message", "Host declined room join request")
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 120L)
            return
        }
        completeHostAdmission(
            endpointId = pending.endpointId,
            deviceName = pending.deviceName,
            outputType = pending.outputType,
            sessionKeys = pending.sessionKeys,
            macH = pending.macH,
            viaInvite = pending.viaInvite,
            avatarId = pending.avatarId,
            peerRefId = pending.peerRefId,
            claimedReferrerId = pending.claimedReferrerId,
            referralToken = pending.referralToken
        )
    }

    fun startHosting(
        teamCode: String = generateTeamCode(),
        deviceName: String = localDisplayName(),
        reuseExistingSession: Boolean = false
    ) {
        stopSession(broadcastEnd = false)
        friendsJoinedViaInvite = 0
        isHost = true
        currentTeamCode = teamCode
        localMemberEndpointId = DjTokenManager.ANCHOR_ID
        hostDisplayName = deviceName
        activeDjDisplayName = deviceName
        clockSync.reset()
        nextMemberSlot.set(1)

        roomSecret = RoomCrypto.generateRoomSecretBase64()
        if (roomPasscode.isBlank()) {
            roomPasscode = RoomCrypto.generateRoomPasscode()
        }
        val audioKey = RoomCrypto.generateRoomAudioKey()
        roomAudioKey = audioKey
        transport.setActiveRoomSecret(roomSecret)

        dbExecutor.execute {
            currentSessionId = if (reuseExistingSession) {
                sessionDao.openOrTouchSession(teamCode, "HOST")
            } else {
                sessionDao.openOrTouchSession(teamCode, "HOST")
            }
        }
        startNativeUdpSocket(isAnchor = true)
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetAudioKey(audioKey, 0) }
        }
        transport.startHosting(teamCode, deviceName, transportCallback)
        schedulePeriodicRecalibration(Constants.SYNC_RECALIBRATE_LIVE_MS)
        scheduleStabilityMonitoring()
    }

    fun startInstantHotspot(onResult: (Boolean, String?) -> Unit) {
        transport.startInstantHotspot(onResult)
    }

    fun stopInstantHotspot() {
        transport.stopInstantHotspot()
    }

    fun regenerateHostQr() {
        if (!isHost || currentTeamCode.isBlank()) return
        transport.refreshHostAdvertisement()
    }

    fun getAnchorAddress(): InetAddress? {
        val map = transport.getPeerAddresses()
        return map[anchorEndpointId] ?: map[DjTokenManager.ANCHOR_ID]
    }

    fun getPeerIp(endpointId: String): String? {
        return transport.getPeerAddresses()[endpointId]?.hostAddress
    }

    fun getPeerSnapshot(): List<PeerDevice> {
        return getRoomRosterOrPeers()
    }

    fun getRoomRosterOrPeers(): List<PeerDevice> {
        if (isHost) return verifiedPeers.values.toList()
        return if (latestRoomRoster.isNotEmpty()) latestRoomRoster.toList() else verifiedPeers.values.toList()
    }

    fun localAvatarId(): String {
        val raw = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_AVATAR_ID, com.syncwave.app.ui.widget.ProfileAvatarHelper.AVATAR_CORAL)
            .orEmpty().trim()
        // Never send private gallery local marker to peers; fallback cleanly to Coral on wire
        return if (raw.isBlank() || raw == com.syncwave.app.ui.widget.ProfileAvatarHelper.AVATAR_GALLERY) {
            com.syncwave.app.ui.widget.ProfileAvatarHelper.AVATAR_CORAL
        } else {
            raw
        }
    }

    fun localDisplayName(): String {
        val raw = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_USER_NAME, "").orEmpty().trim()
        val fallback = Build.MODEL?.trim().orEmpty().ifBlank { "Phone" }
        return if (raw.isBlank() || raw == "TaalMesh User" || raw == "SyncWave User") fallback else raw
    }

    fun isLocalActiveDj(): Boolean {
        return if (isHost) {
            djTokenManager.activeDjId == DjTokenManager.ANCHOR_ID
        } else {
            localMemberEndpointId.isNotBlank() && djTokenManager.activeDjId == localMemberEndpointId
        }
    }

    fun currentDjDisplayLabel(): String {
        if (isLocalActiveDj()) {
            return if (isHost) "You (Host)" else "You (${localDisplayName()})"
        }
        val djId = djTokenManager.activeDjId
        if (djId == DjTokenManager.ANCHOR_ID) {
            return hostDisplayName.ifBlank { "Host" }
        }
        return verifiedPeers[djId]?.deviceName
            ?: latestRoomRoster.firstOrNull { it.endpointId == djId }?.deviceName
            ?: activeDjDisplayName.ifBlank { "Friend" }
    }

    fun kickPeer(endpointId: String) {
        if (!isHost || !verifiedPeers.containsKey(endpointId)) return
        val reject = buildPacket(
            ControlPacket.TYPE_ERROR_REJECT,
            JSONObject()
                .put("error_code", "HOST_REMOVED")
                .put("message", "Removed from room by Host")
        )
        transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
        mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 120L)
    }

    fun getDiagnosticsReport(): String {
        val snap = transport.getDiagnosticsSnapshot()
        val ifaces = if (snap.localInterfaces.isEmpty()) {
            "None (connect Wi-Fi, Mobile Hotspot, or start Instant Hotspot)"
        } else {
            snap.localInterfaces.joinToString(", ") { "${it.ifaceName}: ${it.ip}" }
        }
        val role = when {
            currentTeamCode.isBlank() -> "Idle (no active room)"
            isHost -> "Host • ROOM-$currentTeamCode (${admissionMode.name})"
            else -> "Member • ROOM-$currentTeamCode"
        }
        return buildString {
            appendLine("Role: $role")
            appendLine("Security: ECDH P-256 + HMAC-SHA256 + ChaCha20-Poly1305")
            appendLine("Local IPs: $ifaces")
            appendLine("Hotspot AP: ${snap.instantHotspotSsid.ifBlank { if (transport.networkHelper.hasHotspotInterfaceActive()) "Phone Hotspot Active" else "Off" }}")
            appendLine("Wi-Fi Binding: ${if (snap.wifiBound) "Bound to local Wi-Fi" else "System default"}")
            appendLine("Wi-Fi Band: ${RadioCheckHelper.getWifiBandInfo(context).bandLabel}")
            appendLine("Network Signal: ${latestStabilitySnapshot.formatSummaryLabel()}")
            appendLine("Gateways Probed: ${snap.gateways.joinToString(", ")}")
            appendLine("TCP Control (${Constants.TCP_CONTROL_PORT}): ${if (snap.tcpServerListening) "Listening" else if (snap.connectedSocketCount > 0) "Connected (${snap.connectedSocketCount})" else "Not listening"}")
            appendLine("mDNS (NsdManager): ${snap.nsdStatus}")
            appendLine("UDP Beacon (${Constants.UDP_DISCOVERY_PORT}): ${if (snap.udpDiscoveryActive) "Listening" else if (isHost && snap.running) "Broadcasting" else "Idle"}")
            appendLine("UDP Audio (${Constants.UDP_AUDIO_PORT}): ${if (nativeUdpSocketReady) "Socket ready" else if (!NativeAudioBridge.isLoaded) "Native lib unavailable" else "Not bound"}")
            appendLine("Verified Peers: ${verifiedPeers.size}")
            append("Status: ${snap.lastNote}")
        }
    }

    fun recordLiveSourceHistory(sourceLabel: String) {
        val sid = currentSessionId
        if (sid <= 0L) return
        dbExecutor.execute {
            sessionDao.insertLiveSourceIfMissing(sid, sourceLabel)
        }
    }

    fun recordCaptureBlocked(durationMs: Long) {
        captureBlockedCount += 1
        lastCaptureBlockedDurationMs = durationMs
    }

    fun startJoining(teamCode: String, deviceName: String = localDisplayName(), passcode: String = "") {
        require(Constants.TEAM_CODE_REGEX.matches(teamCode)) { "Room ID must be 4 digits" }
        stopSession(broadcastEnd = false)
        suppressAutoRejoin = false
        isHost = false
        currentTeamCode = teamCode
        joinQrSecret = ""
        joinPasscode = passcode.trim()
        savedRejoinRoomCode = teamCode
        savedRejoinQrPayload = ""
        savedRejoinPasscode = joinPasscode
        savedRejoinDeviceName = deviceName
        localMemberEndpointId = ""
        hostDisplayName = ""
        activeDjDisplayName = ""
        latestRoomRoster.clear()
        anchorEndpointId = DjTokenManager.ANCHOR_ID
        clockSync.reset()

        startNativeUdpSocket(isAnchor = false)
        transport.networkHelper.startWifiMonitor(wifiObserver)
        transport.startJoining(teamCode, deviceName, transportCallback)
        scheduleStabilityMonitoring()
    }

    fun startJoiningFromQr(
        qrPayload: String,
        deviceName: String = localDisplayName(),
        passcode: String = ""
    ): String? {
        val parsed = RoomQrCodec.parse(qrPayload) ?: return null
        stopSession(broadcastEnd = false)
        suppressAutoRejoin = false
        isHost = false
        currentTeamCode = parsed.roomCode
        joinQrSecret = parsed.roomSecret
        joinPasscode = passcode.trim()
        savedRejoinRoomCode = parsed.roomCode
        savedRejoinQrPayload = qrPayload
        savedRejoinPasscode = joinPasscode
        savedRejoinDeviceName = deviceName
        localMemberEndpointId = ""
        hostDisplayName = ""
        activeDjDisplayName = ""
        latestRoomRoster.clear()
        anchorEndpointId = DjTokenManager.ANCHOR_ID
        clockSync.reset()

        startNativeUdpSocket(isAnchor = false)
        transport.networkHelper.startWifiMonitor(wifiObserver)
        transport.startJoiningWithQr(qrPayload, deviceName, transportCallback)
        scheduleStabilityMonitoring()
        return parsed.roomCode
    }

    private fun startNativeUdpSocket(isAnchor: Boolean) {
        if (!NativeAudioBridge.isLoaded) {
            nativeUdpSocketReady = false
            return
        }
        val started = runCatching {
            NativeAudioBridge.nativeStartSocket(Constants.UDP_AUDIO_PORT, isAnchor = isAnchor)
        }.getOrDefault(false)
        nativeUdpSocketReady = started
        if (started) {
            applyCodecToNative()
            runCatching { NativeAudioBridge.nativeSetZoneRole(localZoneRole.code) }
        } else {
            mainHandler.post {
                listener?.onError("Unable to open local UDP audio socket (port ${Constants.UDP_AUDIO_PORT})")
            }
        }
    }

    fun applyCodecToNative() {
        if (!NativeAudioBridge.isLoaded) return
        runCatching {
            NativeAudioBridge.nativeSetAudioCodec(
                useOpus = activeCodecOption == AudioCodecOption.OPUS,
                bitrateBps = activeOpusBitrateBps
            )
        }
    }

    fun isPrivacySpeakerMuted(): Boolean {
        return silentDiscoEnabled && localDetailedOutput == DetailedOutputType.SPEAKER
    }

    fun setSilentDiscoMode(enabled: Boolean) {
        silentDiscoEnabled = enabled
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(Constants.PREF_SILENT_DISCO, enabled)
            .apply()
        if (enabled && activeJitterMs > 35 && localDetailedOutput == DetailedOutputType.WIRED_HEADSET) {
            activeJitterMs = 35
            if (NativeAudioBridge.isLoaded) {
                runCatching { NativeAudioBridge.nativeSetSyncParams(clockSync.thetaMs, 35, userOffsetMs) }
            }
        }
        mainHandler.post { listener?.onSilentDiscoChanged(enabled, isPrivacySpeakerMuted()) }
    }

    fun setAutoCalibrateOnJoin(enabled: Boolean) {
        autoCalibrateOnJoin = enabled
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(Constants.PREF_AUTO_CALIBRATE_JOIN, enabled)
            .apply()
    }

    fun setDetailedOutputAndApplyProfile(detailed: DetailedOutputType) {
        localDetailedOutput = detailed
        localOutputType = detailed.coarseType
        dbExecutor.execute {
            val saved = sessionDao.getDeviceProfile(Build.MODEL, detailed)
            val resolvedOffset = saved?.effectiveOffsetMs ?: detailed.suggestedBaselineOffsetMs
            userOffsetMs = resolvedOffset
            if (NativeAudioBridge.isLoaded) {
                runCatching {
                    NativeAudioBridge.nativeSetSyncParams(clockSync.thetaMs, activeJitterMs, resolvedOffset)
                }
            }
            mainHandler.post {
                listener?.onDeviceOutputProfileApplied(detailed, resolvedOffset)
                listener?.onSilentDiscoChanged(silentDiscoEnabled, isPrivacySpeakerMuted())
            }
        }
    }

    fun saveDeviceAudioProfile(
        outputType: DetailedOutputType,
        offsetMs: Int,
        fineTuneMs: Int,
        confidence: Float = lastAcousticConfidence,
        onSaved: ((DeviceAudioProfile) -> Unit)? = null
    ) {
        val profile = DeviceAudioProfile(
            deviceModel = Build.MODEL,
            outputType = outputType,
            offsetMs = offsetMs.coerceIn(-200, 200),
            fineTuneMs = fineTuneMs.coerceIn(-5, 5),
            confidence = confidence
        )
        lastAcousticMeasuredMs = profile.effectiveOffsetMs
        lastAcousticConfidence = confidence
        if (outputType == localDetailedOutput) {
            userOffsetMs = profile.effectiveOffsetMs
            if (NativeAudioBridge.isLoaded) {
                runCatching {
                    NativeAudioBridge.nativeSetSyncParams(clockSync.thetaMs, activeJitterMs, userOffsetMs)
                }
            }
        }
        dbExecutor.execute {
            sessionDao.upsertDeviceProfile(profile)
            mainHandler.post {
                listener?.onDeviceOutputProfileApplied(outputType, profile.effectiveOffsetMs)
                onSaved?.invoke(profile)
            }
        }
    }

    fun triggerCalibrationChirpForRoom() {
        val targetAnchorMs = SystemClock.elapsedRealtime() + 500L
        if (isHost && verifiedPeers.isNotEmpty()) {
            val pkt = buildPacket(
                ControlPacket.TYPE_CALIBRATION_CHIRP,
                JSONObject().put("target_anchor_ms", targetAnchorMs)
            )
            transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
        }
        mainHandler.post {
            listener?.onCalibrationChirpRequested(targetAnchorMs, isSelfPlay = true)
        }
    }

    fun broadcastDeviceProfileForSharing(profile: DeviceAudioProfile) {
        if (currentTeamCode.isBlank()) return
        val pkt = buildPacket(
            ControlPacket.TYPE_CALIBRATION_PROFILE,
            JSONObject().apply {
                put("device_model", profile.deviceModel)
                put("output_type", profile.outputType.name)
                put("offset_ms", profile.offsetMs)
                put("fine_tune_ms", profile.fineTuneMs)
                put("confidence", profile.confidence.toDouble())
            }
        )
        val targets = if (isHost) verifiedPeers.keys.toList() else listOfNotNull(anchorEndpointId.takeIf { verifiedPeers.containsKey(it) })
        if (targets.isNotEmpty()) {
            transport.broadcastControlPacket(targets, pkt.toUtf8Bytes())
        }
    }

    fun setAudioQualityConfig(codec: AudioCodecOption, bitrateBps: Int) {
        activeCodecOption = codec
        activeOpusBitrateBps = bitrateBps
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(Constants.PREF_AUDIO_CODEC, codec.name)
            .putInt(Constants.PREF_OPUS_BITRATE_BPS, bitrateBps)
            .apply()
        applyCodecToNative()
    }

    fun setLocalZoneRole(role: SpatialZoneRole, persist: Boolean = true) {
        localZoneRole = role
        if (persist) {
            context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(Constants.PREF_SPATIAL_ROLE, role.name)
                .apply()
        }
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetZoneRole(role.code) }
        }
        mainHandler.post { listener?.onZoneRoleUpdated(role) }
        com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
            context = context,
            title = "Speaker role updated",
            message = "Your phone is now set to: ${role.label}",
            targetTab = "STUDIO"
        )
    }

    fun assignPeerZoneRole(endpointId: String, role: SpatialZoneRole) {
        if (!isHost || currentTeamCode.isBlank()) return
        if (endpointId == localMemberEndpointId || endpointId == DjTokenManager.ANCHOR_ID) {
            setLocalZoneRole(role, persist = true)
            broadcastRoomRoster()
            notifyPeers()
            return
        }
        verifiedPeers[endpointId]?.let { existing ->
            verifiedPeers[endpointId] = existing.copy(zoneRole = role)
            val pkt = buildPacket(
                ControlPacket.TYPE_ZONE_ROLE,
                JSONObject()
                    .put("peer_id", endpointId)
                    .put("zone_role", role.name)
            )
            transport.sendControlPacket(endpointId, pkt.toUtf8Bytes())
            broadcastRoomRoster()
            notifyPeers()
        }
    }

    fun clearAllRoomsHistory(onCleared: (() -> Unit)? = null) {
        stopSession(broadcastEnd = true)
        dbExecutor.execute {
            sessionDao.clearAllHistory()
            mainHandler.post { onCleared?.invoke() }
        }
    }

    fun requestPauseAllFromHost() {
        if (currentTeamCode.isBlank()) return
        if (isHost) {
            val pkt = buildPacket(
                ControlPacket.TYPE_PAUSE_ALL_DECISION,
                JSONObject().put("approved", true).put("paused", true).put("by_name", localDisplayName())
            )
            transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
            mainHandler.post { listener?.onGlobalPauseRequested(localDisplayName(), paused = true) }
            return
        }
        val pkt = buildPacket(
            ControlPacket.TYPE_PAUSE_ALL_REQUEST,
            JSONObject().put("device_name", localDisplayName())
        )
        transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
    }

    fun decidePauseAllRequest(requesterId: String, approved: Boolean) {
        pendingPauseAllRequest = null
        com.syncwave.app.util.SyncWaveNotifier.cancel(context, Constants.NOTIF_ID_PAUSE_REQUEST)
        if (!isHost || currentTeamCode.isBlank()) return
        if (approved) {
            val pkt = buildPacket(
                ControlPacket.TYPE_PAUSE_ALL_DECISION,
                JSONObject()
                    .put("approved", true)
                    .put("paused", true)
                    .put("by_name", verifiedPeers[requesterId]?.deviceName ?: "Friend")
            )
            transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
            mainHandler.post {
                listener?.onGlobalPauseRequested(
                    verifiedPeers[requesterId]?.deviceName ?: "Friend",
                    paused = true
                )
            }
        } else {
            val pkt = buildPacket(
                ControlPacket.TYPE_PAUSE_ALL_DECISION,
                JSONObject().put("approved", false).put("paused", false)
            )
            transport.sendControlPacket(requesterId, pkt.toUtf8Bytes())
        }
    }

    fun stopSession(broadcastEnd: Boolean = true) {
        currentSessionId = -1L
        friendsJoinedViaInvite = 0
        lastInvitedPeerName = ""
        suppressAutoRejoin = true
        awaitingWifiReturn = false
        isReconnecting = false
        reconnectAttempt = 0
        lastReconnectStateMessage = ""
        pendingRejoinRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRejoinRunnable = null
        stabilityCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        stabilityCheckRunnable = null
        recalibrateRunnable?.let { mainHandler.removeCallbacks(it) }
        recalibrateRunnable = null
        pendingAuthTimers.values.forEach { mainHandler.removeCallbacks(it) }
        pendingAuthTimers.clear()
        pendingHostChallenges.clear()
        pendingAdmissions.values.forEach {
            mainHandler.removeCallbacks(it.timeoutRunnable)
            it.sessionKeys.wipe()
        }
        pendingAdmissions.clear()
        pendingDjRequest = null
        pendingJoinRequest = null
        pendingPauseAllRequest = null
        pendingDjSourceChooser = false
        com.syncwave.app.util.SyncWaveNotifier.cancelAllRoomAlerts(context)

        if (broadcastEnd && isHost && verifiedPeers.isNotEmpty()) {
            val packet = buildPacket(
                ControlPacket.TYPE_SESSION_ENDED,
                JSONObject().put("reason", "ANCHOR_CLOSED")
            )
            transport.broadcastControlPacketAndFlush(verifiedPeers.keys.toList(), packet.toUtf8Bytes())
        }

        transport.networkHelper.stopWifiMonitor()
        transport.stopAll()
        transport.setActiveRoomSecret("")

        if (NativeAudioBridge.isLoaded) {
            runCatching {
                NativeAudioBridge.nativeSetAudioKey(null, 0)
                NativeAudioBridge.nativeStopPlayback()
                NativeAudioBridge.nativeStopSocket()
            }
        }
        nativeUdpSocketReady = false
        wipeMemberPendingCrypto()
        roomAudioKey?.fill(0)
        roomAudioKey = null
        roomSecret = ""
        joinQrSecret = ""
        joinPasscode = ""
        savedRejoinRoomCode = ""
        savedRejoinQrPayload = ""
        savedRejoinPasscode = ""
        savedRejoinDeviceName = ""
        savedLastHostIp = ""
        captureBlockedCount = 0
        lastCaptureBlockedDurationMs = 0L
        rejoinAttemptTotal = 0
        rejoinSuccessCount = 0
        val baseJitter = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        activeJitterMs = baseJitter
        stabilityController.reset(baseJitter)
        latestStabilitySnapshot = NetworkStabilitySnapshot(
            baselineJitterMs = baseJitter,
            effectiveJitterMs = baseJitter
        )
        verifiedPeers.clear()
        latestRoomRoster.clear()
        pingSamples.clear()
        activeTrackMeta = null
        activeTrackUri = null
        activeLiveSourceLabel = null
        activeLiveStreamId = 1
        localMemberEndpointId = ""
        hostDisplayName = ""
        activeDjDisplayName = ""
        currentTeamCode = ""
        currentRoomQrPayload = ""
        currentSessionId = -1L
        anchorEndpointId = DjTokenManager.ANCHOR_ID
        isHost = false
        clockSync.reset()
        cacheManager.clearAll()
        notifyPeers()
    }

    private fun wipeMemberPendingCrypto() {
        memberAuthKey?.fill(0)
        memberAuthKey = null
        memberNonceH?.fill(0)
        memberNonceH = null
        memberNonceM?.fill(0)
        memberNonceM = null
        memberSessionKeys?.wipe()
        memberSessionKeys = null
        memberEcdhPair = null
        memberNonceHHex = ""
        memberNonceMHex = ""
        memberPubH = ""
        memberPubM = ""
    }

    fun broadcastLocalTrack(uri: Uri, meta: TrackMetadata) {
        if (!isLocalActiveDj() && !isHost) return
        activeTrackMeta = meta
        activeTrackUri = uri
        activeLiveSourceLabel = null
        val metaPacket = buildTrackMetadataPacket(meta)
        val targets = if (isHost) {
            verifiedPeers.keys.toList()
        } else {
            listOfNotNull(anchorEndpointId.takeIf { verifiedPeers.containsKey(it) })
        }
        transport.broadcastControlPacket(targets, metaPacket.toUtf8Bytes())
        if (targets.isNotEmpty()) {
            transport.sendFile(targets, uri, meta)
        }
        if (isHost) {
            broadcastRoomRoster()
        }

        dbExecutor.execute {
            sessionDao.insertTrackHistory(
                currentSessionId,
                meta.title,
                meta.fileSize,
                (meta.durationMs / 1000L).toInt()
            )
        }
    }

    private fun buildTrackMetadataPacket(meta: TrackMetadata): ControlPacket {
        return buildPacket(
            ControlPacket.TYPE_TRACK_METADATA,
            JSONObject().apply {
                put("track_uuid", meta.trackUuid)
                put("file_name", meta.fileName)
                put("title", meta.title)
                put("artist", meta.artist)
                put("mime_type", meta.mimeType)
                put("file_size", meta.fileSize)
                put("duration_ms", meta.durationMs)
                put("sha256", meta.sha256)
            }
        )
    }

    fun broadcastPlaybackCommand(command: String, targetTimeMs: Long, positionMs: Long) {
        if (!isLocalActiveDj() && !isHost) return
        val pkt = buildPacket(
            ControlPacket.TYPE_PLAYBACK_CMD,
            JSONObject().apply {
                put("command", command)
                put("target_time", targetTimeMs)
                put("position_ms", positionMs)
            }
        )
        if (isHost) {
            transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
        } else if (verifiedPeers.containsKey(anchorEndpointId)) {
            transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
        }
    }

    fun broadcastPositionHeartbeat(hostElapsedMs: Long, positionMs: Long, isPlaying: Boolean) {
        if (!isLocalActiveDj() && !isHost) return
        val pkt = buildPacket(
            ControlPacket.TYPE_POSITION_HEARTBEAT,
            JSONObject().apply {
                put("host_elapsed_ms", hostElapsedMs)
                put("position_ms", positionMs)
                put("is_playing", isPlaying)
            }
        )
        if (isHost) {
            val targets = verifiedPeers.keys.toList()
            if (targets.isEmpty()) return
            transport.broadcastControlPacket(targets, pkt.toUtf8Bytes())
        } else if (verifiedPeers.containsKey(anchorEndpointId)) {
            transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
        }
    }

    fun requestClockSyncBurstNow() {
        if (currentTeamCode.isBlank()) return
        if (isHost) {
            verifiedPeers.keys.forEach { startClockBurst(it) }
        } else if (verifiedPeers.containsKey(anchorEndpointId)) {
            startClockBurst(anchorEndpointId)
        }
    }

    fun nextStreamIdForRestart(): Int {
        val next = djTokenManager.allocateNextStreamId(activeLiveStreamId)
        activeLiveStreamId = next
        if (NativeAudioBridge.isLoaded) {
            if (isHost) {
                NativeAudioBridge.nativeSetRelaySource(0, next)
            }
            NativeAudioBridge.nativeSetExpectedStreamId(next)
        }
        return next
    }

    fun broadcastStreamStart(streamId: Int, jitterMs: Int, sourceApp: String) {
        activeLiveStreamId = maxOf(activeLiveStreamId, streamId)
        djTokenManager.syncObservedStream(activeLiveStreamId)
        activeJitterMs = jitterMs
        activeLiveSourceLabel = sourceApp
        activeTrackMeta = null
        activeTrackUri = null
        if (isHost) {
            val pkt = buildStreamStartPacket(streamId, jitterMs, sourceApp)
            transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
        } else if (verifiedPeers.containsKey(anchorEndpointId)) {
            val pkt = buildStreamStartPacket(streamId, jitterMs, sourceApp)
            transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
        }
    }

    private fun buildStreamStartPacket(streamId: Int, jitterMs: Int, sourceApp: String): ControlPacket {
        return buildPacket(
            ControlPacket.TYPE_STREAM_START,
            JSONObject().apply {
                put("stream_id", streamId)
                put("dj_id", djTokenManager.activeDjId)
                put("sample_rate", Constants.SAMPLE_RATE_HZ)
                put("channels", 2)
                put("codec", if (activeCodecOption == AudioCodecOption.OPUS) "OPUS" else "IMA_ADPCM")
                put("bitrate_bps", activeOpusBitrateBps)
                put("frame_ms", 20)
                put("jitter_ms", jitterMs)
                put("source_app", sourceApp)
            }
        )
    }

    fun broadcastStreamSilence(sourceApp: String) {
        val targets = if (isHost) {
            verifiedPeers.keys.toList()
        } else {
            listOfNotNull(anchorEndpointId.takeIf { verifiedPeers.containsKey(it) })
        }
        if (targets.isEmpty()) return
        val pkt = buildPacket(
            ControlPacket.TYPE_STREAM_SILENCE,
            JSONObject().put("source_app", sourceApp)
        )
        transport.broadcastControlPacket(targets, pkt.toUtf8Bytes())
    }

    fun yieldDjControl() {
        if (isHost) return
        activeLiveSourceLabel = null
        activeTrackMeta = null
        activeTrackUri = null
        if (verifiedPeers.containsKey(anchorEndpointId)) {
            val pkt = buildPacket(
                ControlPacket.TYPE_DJ_REVOKE,
                JSONObject().put("reason", "YIELDED")
            )
            transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
        }
    }

    fun sendOutputUpdate(type: AudioOutputType, label: String) {
        localOutputType = type
        if (isHost || verifiedPeers.isEmpty()) return
        val pkt = buildPacket(
            ControlPacket.TYPE_OUTPUT_UPDATE,
            JSONObject().apply {
                put("output_type", type.name)
                put("device_label", label)
            }
        )
        transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
    }

    fun requestDjRole(mode: ShareMode, deviceName: String = localDisplayName()) {
        if (isHost) return
        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_REQUEST,
            JSONObject().apply {
                put("requester_id", localMemberEndpointId.ifBlank { deviceName })
                put("device_name", deviceName)
                put("mode", mode.name)
            }
        )
        transport.sendControlPacket(anchorEndpointId, pkt.toUtf8Bytes())
    }

    private fun handleEndpointConnected(endpointId: String) {
        if (isHost && verifiedPeers.size >= Constants.MAX_PEERS) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", "ROOM_FULL").put("message", "Room is full (max 8)")
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 150)
            return
        }

        val timeoutMs = if (isHost) Constants.HANDSHAKE_TIMEOUT_MS else Constants.ADMISSION_REQUEST_TIMEOUT_MS + 3_000L
        val timeout = Runnable {
            if (!verifiedPeers.containsKey(endpointId)) {
                transport.disconnectEndpoint(endpointId)
            }
        }
        pendingAuthTimers[endpointId] = timeout
        mainHandler.postDelayed(timeout, timeoutMs)

        if (isHost) {
            val nonceH = RoomCrypto.randomBytes(32)
            val nonceHHex = nonceH.toHex()
            val pair = RoomCrypto.generateEcdhKeyPair()
            val pubH = RoomCrypto.encodePublicKey(pair)
            pendingHostChallenges[endpointId] = HostChallengeState(nonceH, nonceHHex, pair, pubH)

            val challenge = buildPacket(
                ControlPacket.TYPE_HANDSHAKE_CHALLENGE,
                JSONObject().apply {
                    put("room_code", currentTeamCode)
                    put("nonce_h", nonceHHex)
                    put("ecdh_pub_h", pubH)
                    put("admission_mode", admissionMode.name)
                    put("requires_key", admissionMode == RoomAdmissionMode.KEY_LOCKED)
                }
            )
            transport.sendControlPacket(endpointId, challenge.toUtf8Bytes())
        }
    }

    private fun handleEndpointDisconnected(endpointId: String) {
        pendingAuthTimers.remove(endpointId)?.let { mainHandler.removeCallbacks(it) }
        pendingHostChallenges.remove(endpointId)
        pendingAdmissions.remove(endpointId)?.let {
            mainHandler.removeCallbacks(it.timeoutRunnable)
            it.sessionKeys.wipe()
        }
        val wasVerified = verifiedPeers.remove(endpointId) != null
        updateNativePeerTargets()

        if (!isHost && endpointId == anchorEndpointId) {
            if (!wasVerified && currentTeamCode.isNotEmpty()) {
                wipeMemberPendingCrypto()
                transport.resetWrongRoomCandidate(endpointId)
                return
            }
            if (!suppressAutoRejoin && currentTeamCode.isNotEmpty() && savedRejoinRoomCode.isNotEmpty()) {
                beginAutoRejoin()
                return
            }
            StopSessionOnAnchorExit {
                stopSession(broadcastEnd = false)
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Host disconnected",
                    message = "Room session ended because the host disconnected.",
                    targetTab = "HOME"
                )
                mainHandler.post { listener?.onSessionEnded("ANCHOR_DISCONNECTED") }
            }.onAnchorDisconnected()
            return
        }

        if (isHost) {
            djTokenManager.onPeerDisconnected(endpointId, this)
            broadcastRoomRoster()
        }
        notifyPeers()
    }

    private fun handleControlPacket(endpointId: String, jsonBytes: ByteArray) {
        val packet = ControlPacket.parse(String(jsonBytes, Charsets.UTF_8)) ?: return
        val isVerified = verifiedPeers.containsKey(endpointId)
        if (!isVerified) {
            val allowedPreAuth = when (packet.type) {
                ControlPacket.TYPE_HANDSHAKE_AUTH -> isHost
                ControlPacket.TYPE_HANDSHAKE_CHALLENGE,
                ControlPacket.TYPE_HANDSHAKE_OK -> !isHost
                ControlPacket.TYPE_ERROR_REJECT -> true
                else -> false
            }
            if (!allowedPreAuth) {
                transport.disconnectEndpoint(endpointId)
                return
            }
        }
        when (packet.type) {
            ControlPacket.TYPE_HANDSHAKE_CHALLENGE -> handleHandshakeChallenge(endpointId, packet.payload)
            ControlPacket.TYPE_HANDSHAKE_AUTH -> handleHandshakeAuth(endpointId, packet.payload)
            ControlPacket.TYPE_HANDSHAKE_OK -> handleHandshakeOk(endpointId, packet.payload)
            ControlPacket.TYPE_PING -> handlePing(endpointId, packet.payload)
            ControlPacket.TYPE_PONG -> handlePong(endpointId, packet.payload)
            ControlPacket.TYPE_SYNC_RESULT -> {
                val theta = packet.payload.optLong("theta_ms", 0L)
                val rtt = packet.payload.optLong("rtt_ms", 0L)
                val qual = runCatching {
                    com.syncwave.app.model.SyncQuality.valueOf(
                        packet.payload.optString("quality", com.syncwave.app.model.SyncQuality.GOOD.name)
                    )
                }.getOrDefault(com.syncwave.app.model.SyncQuality.GOOD)
                clockSync.applyCalibration(theta, rtt)
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.nativeSetSyncParams(theta, activeJitterMs, userOffsetMs)
                }
                if (!isHost) {
                    verifiedPeers[anchorEndpointId]?.let { existing ->
                        verifiedPeers[anchorEndpointId] = existing.copy(syncRttMs = rtt, syncQuality = qual)
                    }
                    for (i in 0 until latestRoomRoster.size) {
                        val item = latestRoomRoster[i]
                        if (item.isHostDevice) {
                            latestRoomRoster[i] = item.copy(syncRttMs = rtt, syncQuality = qual)
                        }
                    }
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_OUTPUT_UPDATE -> {
                val outType = runCatching {
                    AudioOutputType.valueOf(packet.payload.optString("output_type", "SPEAKER"))
                }.getOrDefault(AudioOutputType.SPEAKER)
                val label = packet.payload.optString("device_label", "Speaker")
                verifiedPeers[endpointId]?.let { existing ->
                    verifiedPeers[endpointId] = existing.copy(outputType = outType, outputLabel = label)
                    if (isHost) broadcastRoomRoster()
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_TRACK_METADATA -> {
                if (isHost && endpointId != djTokenManager.activeDjId) return
                val meta = TrackMetadata(
                    trackUuid = packet.payload.optString("track_uuid"),
                    fileName = packet.payload.optString("file_name"),
                    title = packet.payload.optString("title"),
                    artist = packet.payload.optString("artist", "Unknown Artist"),
                    mimeType = packet.payload.optString("mime_type", "audio/mpeg"),
                    fileSize = packet.payload.optLong("file_size", 0L),
                    durationMs = packet.payload.optLong("duration_ms", 0L),
                    sha256 = packet.payload.optString("sha256")
                )
                activeTrackMeta = meta
                activeLiveSourceLabel = null
                if (isHost) {
                    val others = verifiedPeers.keys.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        transport.broadcastControlPacket(others, buildTrackMetadataPacket(meta).toUtf8Bytes())
                    }
                    broadcastRoomRoster()
                }
                recordLiveSourceHistory(meta.title)
                mainHandler.post { listener?.onTrackMetadataReceived(meta) }
                if (!isHost) {
                    com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                        context = context,
                        title = "New track playing",
                        message = meta.title,
                        targetTab = "STUDIO"
                    )
                }
            }
            ControlPacket.TYPE_BUFFERED_READY -> {
                val ready = packet.payload.optString("status") == "READY"
                verifiedPeers[endpointId]?.let { existing ->
                    verifiedPeers[endpointId] = existing.copy(
                        bufferedReady = ready,
                        bufferProgressPct = if (ready) 100 else 0
                    )
                    if (isHost) broadcastRoomRoster()
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_PLAYBACK_CMD -> {
                if (isHost && endpointId != djTokenManager.activeDjId) return
                val cmd = packet.payload.optString("command")
                val targetTime = packet.payload.optLong("target_time")
                val posMs = packet.payload.optLong("position_ms")
                if (isHost) {
                    val others = verifiedPeers.keys.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        val relayPkt = buildPacket(
                            ControlPacket.TYPE_PLAYBACK_CMD,
                            JSONObject().apply {
                                put("command", cmd)
                                put("target_time", targetTime)
                                put("position_ms", posMs)
                            }
                        )
                        transport.broadcastControlPacket(others, relayPkt.toUtf8Bytes())
                    }
                }
                mainHandler.post { listener?.onPlaybackCommandReceived(cmd, targetTime, posMs) }
            }
            ControlPacket.TYPE_POSITION_HEARTBEAT -> {
                if (isHost && endpointId != djTokenManager.activeDjId) return
                val hostElapsed = packet.payload.optLong("host_elapsed_ms")
                val posMs = packet.payload.optLong("position_ms")
                val isPlaying = packet.payload.optBoolean("is_playing", false)
                if (isHost) {
                    val others = verifiedPeers.keys.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        val relayPkt = buildPacket(
                            ControlPacket.TYPE_POSITION_HEARTBEAT,
                            JSONObject().apply {
                                put("host_elapsed_ms", hostElapsed)
                                put("position_ms", posMs)
                                put("is_playing", isPlaying)
                            }
                        )
                        transport.broadcastControlPacket(others, relayPkt.toUtf8Bytes())
                    }
                }
                mainHandler.post {
                    listener?.onPositionHeartbeatReceived(hostElapsed, posMs, isPlaying)
                }
            }
            ControlPacket.TYPE_STREAM_START -> {
                if (isHost && endpointId != djTokenManager.activeDjId) return
                val streamId = packet.payload.optInt("stream_id", 1)
                val djId = packet.payload.optString("dj_id", DjTokenManager.ANCHOR_ID)
                val jitter = packet.payload.optInt("jitter_ms", Constants.DEFAULT_JITTER_MS)
                val source = packet.payload.optString("source_app", "System Audio")
                activeJitterMs = jitter
                activeLiveStreamId = maxOf(activeLiveStreamId, streamId)
                activeLiveSourceLabel = source
                activeTrackMeta = null
                activeTrackUri = null
                djTokenManager.syncObservedStream(activeLiveStreamId, djId)
                if (NativeAudioBridge.isLoaded) {
                    if (isHost) {
                        val djAddr = transport.getPeerAddresses()[endpointId]
                        val djIpInt = NativeAudioBridge.inetToNetworkInt(djAddr)
                        if (endpointId == djTokenManager.activeDjId && djIpInt != 0) {
                            NativeAudioBridge.nativeSetRelaySource(djIpInt, streamId)
                        }
                    } else {
                        NativeAudioBridge.nativeSetExpectedStreamId(streamId)
                    }
                }
                if (isHost) {
                    val others = verifiedPeers.keys.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        val relayPkt = buildStreamStartPacket(streamId, jitter, source)
                        transport.broadcastControlPacket(others, relayPkt.toUtf8Bytes())
                    }
                    broadcastRoomRoster()
                }
                recordLiveSourceHistory(source)
                mainHandler.post { listener?.onStreamStarted(streamId, djId, jitter, source) }
                if (!isHost) {
                    com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                        context = context,
                        title = "Live sound started",
                        message = "Now playing: $source",
                        targetTab = "STUDIO"
                    )
                }
            }
            ControlPacket.TYPE_STREAM_SILENCE -> {
                if (isHost && endpointId != djTokenManager.activeDjId) return
                val src = packet.payload.optString("source_app", "Standby")
                if (isHost) {
                    val others = verifiedPeers.keys.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        val relay = buildPacket(
                            ControlPacket.TYPE_STREAM_SILENCE,
                            JSONObject().put("source_app", src)
                        )
                        transport.broadcastControlPacket(others, relay.toUtf8Bytes())
                    }
                }
                mainHandler.post { listener?.onStreamSilence(src) }
            }
            ControlPacket.TYPE_DJ_REQUEST -> {
                if (isHost) {
                    djTokenManager.handleDjRequest(
                        requesterId = endpointId,
                        deviceName = packet.payload.optString("device_name", endpointId),
                        mode = packet.payload.optString("mode", ShareMode.LIVE_ANY_APP.name),
                        listener = this
                    )
                }
            }
            ControlPacket.TYPE_DJ_REVOKE -> {
                if (isHost && endpointId == djTokenManager.activeDjId) {
                    djTokenManager.reclaimDjByAnchor(this)
                }
            }
            ControlPacket.TYPE_PAUSE_ALL_REQUEST -> {
                if (isHost) {
                    val reqName = packet.payload.optString("device_name", verifiedPeers[endpointId]?.deviceName ?: "Friend")
                    pendingPauseAllRequest = endpointId to reqName
                    com.syncwave.app.util.SyncWaveNotifier.notifyPauseAllRequest(
                        context = context,
                        requesterId = endpointId,
                        deviceName = reqName,
                        roomCode = currentTeamCode
                    )
                    mainHandler.post {
                        listener?.onPauseAllApprovalPrompt(endpointId, reqName)
                    }
                }
            }
            ControlPacket.TYPE_PAUSE_ALL_DECISION -> {
                val approved = packet.payload.optBoolean("approved", false)
                val paused = packet.payload.optBoolean("paused", false)
                val byName = packet.payload.optString("by_name", "Host")
                if (approved) {
                    com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                        context = context,
                        title = if (paused) "Paused for everyone" else "Resumed for everyone",
                        message = "Requested by $byName",
                        targetTab = "STUDIO"
                    )
                    mainHandler.post { listener?.onGlobalPauseRequested(byName, paused) }
                } else {
                    com.syncwave.app.util.SyncWaveNotifier.notifyDjDecision(
                        context = context,
                        approved = false,
                        reason = "Host kept music playing"
                    )
                    mainHandler.post { listener?.onDjDecisionReceived(false, "Host kept music playing") }
                }
            }
            ControlPacket.TYPE_DJ_DECISION -> {
                val approved = packet.payload.optBoolean("approved", false)
                val reason = packet.payload.optString("reason", "")
                val assignedId = packet.payload.optString("assigned_dj_id", "")
                val streamId = packet.payload.optInt("stream_id", activeLiveStreamId)
                if (approved && !isHost) {
                    if (assignedId.isNotBlank()) {
                        localMemberEndpointId = assignedId
                    }
                    activeLiveStreamId = maxOf(activeLiveStreamId, streamId)
                    activeDjDisplayName = localDisplayName()
                    djTokenManager.syncObservedStream(
                        activeLiveStreamId,
                        localMemberEndpointId.ifBlank { djTokenManager.activeDjId }
                    )
                    if (!com.syncwave.app.util.SyncWaveNotifier.isAppInForeground) {
                        pendingDjSourceChooser = true
                    }
                }
                com.syncwave.app.util.SyncWaveNotifier.notifyDjDecision(
                    context = context,
                    approved = approved,
                    reason = reason
                )
                mainHandler.post { listener?.onDjDecisionReceived(approved, reason) }
            }
            ControlPacket.TYPE_DJ_CHANGED -> {
                val djId = packet.payload.optString("active_dj_id", DjTokenManager.ANCHOR_ID)
                val djName = packet.payload.optString("active_dj_name", "").trim()
                val streamId = packet.payload.optInt("stream_id", 1)
                activeLiveStreamId = maxOf(activeLiveStreamId, streamId)
                if (djName.isNotBlank()) {
                    activeDjDisplayName = djName
                }
                djTokenManager.syncObservedStream(activeLiveStreamId, djId)
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.nativeSetExpectedStreamId(streamId)
                }
                verifiedPeers.replaceAll { _, peer ->
                    val matchHost = peer.isHostDevice && djId == DjTokenManager.ANCHOR_ID
                    val matchPeer = !peer.isHostDevice && peer.endpointId == djId
                    peer.copy(isActiveDj = matchHost || matchPeer)
                }
                for (i in 0 until latestRoomRoster.size) {
                    val item = latestRoomRoster[i]
                    val matchHost = item.isHostDevice && djId == DjTokenManager.ANCHOR_ID
                    val matchPeer = !item.isHostDevice && item.endpointId == djId
                    latestRoomRoster[i] = item.copy(isActiveDj = matchHost || matchPeer)
                }
                notifyPeers()
                mainHandler.post { listener?.onActiveDjUpdated(djId, streamId) }
            }
            ControlPacket.TYPE_ROOM_ROSTER -> handleRoomRoster(packet.payload)
            ControlPacket.TYPE_ZONE_ROLE -> {
                if (!isHost) {
                    val role = SpatialZoneRole.fromNameOrDefault(packet.payload.optString("zone_role"))
                    setLocalZoneRole(role, persist = true)
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_CALIBRATION_CHIRP -> {
                val targetAnchor = packet.payload.optLong("target_anchor_ms", SystemClock.elapsedRealtime() + 450L)
                mainHandler.post {
                    listener?.onCalibrationChirpRequested(targetAnchor, isSelfPlay = false)
                }
            }
            ControlPacket.TYPE_CALIBRATION_PROFILE -> {
                val profile = DeviceAudioProfile(
                    deviceModel = packet.payload.optString("device_model", "Shared Phone"),
                    outputType = DetailedOutputType.fromNameOrDefault(packet.payload.optString("output_type")),
                    offsetMs = packet.payload.optInt("offset_ms", 0),
                    fineTuneMs = packet.payload.optInt("fine_tune_ms", 0),
                    confidence = packet.payload.optDouble("confidence", 0.0).toFloat()
                )
                mainHandler.post { listener?.onSharedDeviceProfileReceived(profile) }
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Audio profile received",
                    message = "From ${profile.deviceModel} (${profile.outputType.label}: ${profile.effectiveOffsetMs} ms)",
                    targetTab = "STUDIO"
                )
            }
            ControlPacket.TYPE_SESSION_ENDED -> {
                val reason = packet.payload.optString("reason", "HOST_CLOSED")
                stopSession(broadcastEnd = false)
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Room ended",
                    message = "Session closed ($reason)",
                    targetTab = "HOME"
                )
                mainHandler.post { listener?.onSessionEnded(reason) }
            }
            ControlPacket.TYPE_ERROR_REJECT -> {
                val errCode = packet.payload.optString("error_code")
                if (errCode == "WRONG_ROOM" && !isHost && verifiedPeers.isEmpty()) {
                    transport.resetWrongRoomCandidate(endpointId)
                    return
                }
                if (errCode == "KEY_REQUIRED" && !isHost && verifiedPeers.isEmpty()) {
                    val code = currentTeamCode
                    stopSession(broadcastEnd = false)
                    com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                        context = context,
                        title = "Passcode needed",
                        message = "Room $code requires a passcode to join.",
                        targetTab = "HOME"
                    )
                    mainHandler.post { listener?.onKeyRequiredForRoom(code) }
                    return
                }
                val msg = packet.payload.optString("message", "Connection rejected")
                stopSession(broadcastEnd = false)
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Connection alert",
                    message = msg,
                    targetTab = "HOME"
                )
                mainHandler.post { listener?.onError(msg) }
            }
        }
    }

    private fun handleHandshakeChallenge(endpointId: String, payload: JSONObject) {
        if (isHost) return
        val roomCode = payload.optString("room_code")
        if (roomCode != currentTeamCode) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", "WRONG_ROOM").put("message", "Room ID mismatch")
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            transport.resetWrongRoomCandidate(endpointId)
            return
        }

        val requiresKey = payload.optBoolean("requires_key", false)
        if (requiresKey && joinQrSecret.isBlank() && joinPasscode.isBlank()) {
            val code = currentTeamCode
            stopSession(broadcastEnd = false)
            mainHandler.post { listener?.onKeyRequiredForRoom(code) }
            return
        }

        val nonceHHex = payload.optString("nonce_h")
        val nonceH = RoomCrypto.hexToBytes(nonceHHex) ?: run {
            transport.resetWrongRoomCandidate(endpointId)
            return
        }
        val pubH = payload.optString("ecdh_pub_h")

        val kind = when {
            joinQrSecret.isNotBlank() -> AuthKind.QR
            joinPasscode.isNotBlank() -> AuthKind.KEY
            else -> AuthKind.CODE
        }

        val pair = RoomCrypto.generateEcdhKeyPair()
        val pubM = RoomCrypto.encodePublicKey(pair)
        val nonceM = RoomCrypto.randomBytes(32)
        val nonceMHex = nonceM.toHex()

        val ecdhSecret = runCatching { RoomCrypto.computeEcdhSharedSecret(pair, pubH) }.getOrNull() ?: run {
            transport.resetWrongRoomCandidate(endpointId)
            return
        }
        val authKey = RoomCrypto.deriveAuthKey(kind, currentTeamCode, joinQrSecret, joinPasscode)
        val macM = RoomCrypto.computeHandshakeProof(authKey, "M", currentTeamCode, nonceHHex, nonceMHex, pubH, pubM)
        val keys = RoomCrypto.deriveControlKeys(ecdhSecret, authKey, nonceH, nonceM, 0)
        ecdhSecret.fill(0)

        wipeMemberPendingCrypto()
        memberEcdhPair = pair
        memberAuthKey = authKey
        memberNonceH = nonceH
        memberNonceM = nonceM
        memberNonceHHex = nonceHHex
        memberNonceMHex = nonceMHex
        memberPubH = pubH
        memberPubM = pubM
        memberSessionKeys = keys

        val viaInviteFlag = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(Constants.PREF_JOINED_VIA_INVITE, false)
        val pendingRef = ReferralManager.getPendingIncomingReferral(context)
        val localRefId = ReferralManager.getOrCreateUserId(context)
        val authPkt = buildPacket(
            ControlPacket.TYPE_HANDSHAKE_AUTH,
            JSONObject().apply {
                put("room_code", currentTeamCode)
                put("device_name", localDisplayName())
                put("avatar_id", localAvatarId())
                put("peer_ref_id", localRefId)
                put("output_type", localOutputType.name)
                put("nonce_m", nonceMHex)
                put("ecdh_pub_m", pubM)
                put("auth_kind", kind.name)
                put("mac_m", macM)
                if (viaInviteFlag || pendingRef != null) {
                    put("via_invite", true)
                    if (pendingRef != null) {
                        if (pendingRef.referrerId.isNotBlank()) put("referrer_id", pendingRef.referrerId)
                        if (pendingRef.token.isNotBlank()) put("referral_token", pendingRef.token)
                    }
                }
            }
        )
        transport.sendControlPacket(endpointId, authPkt.toUtf8Bytes())
    }

    private fun handleHandshakeAuth(endpointId: String, payload: JSONObject) {
        if (!isHost) return
        val challenge = pendingHostChallenges.remove(endpointId) ?: return
        val roomCode = payload.optString("room_code")
        if (roomCode != currentTeamCode) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", "WRONG_ROOM").put("message", "Room ID mismatch")
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 120L)
            return
        }

        val kindStr = payload.optString("auth_kind", AuthKind.CODE.name)
        val kind = runCatching { AuthKind.valueOf(kindStr) }.getOrDefault(AuthKind.CODE)

        if (kind == AuthKind.CODE && admissionMode == RoomAdmissionMode.KEY_LOCKED) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject()
                    .put("error_code", "KEY_REQUIRED")
                    .put("message", "Room is key-locked. Enter Room Key or scan QR.")
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 120L)
            return
        }

        val nonceMHex = payload.optString("nonce_m")
        val nonceM = RoomCrypto.hexToBytes(nonceMHex) ?: return
        val pubM = payload.optString("ecdh_pub_m")
        val macM = payload.optString("mac_m")

        val authKey = RoomCrypto.deriveAuthKey(kind, currentTeamCode, roomSecret, roomPasscode)
        val expectedMacM = RoomCrypto.computeHandshakeProof(
            authKey, "M", currentTeamCode, challenge.nonceHHex, nonceMHex, challenge.pubHBase64, pubM
        )
        if (!RoomCrypto.verifyProofConstantTime(expectedMacM, macM)) {
            authKey.fill(0)
            val errCode = if (kind == AuthKind.KEY) "INVALID_KEY" else "WRONG_ROOM"
            val msg = if (kind == AuthKind.KEY) "Incorrect Room Key" else "Room authentication failed"
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", errCode).put("message", msg)
            )
            transport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ transport.disconnectEndpoint(endpointId) }, 120L)
            return
        }

        val ecdhSecret = runCatching { RoomCrypto.computeEcdhSharedSecret(challenge.ecdhPair, pubM) }.getOrNull()
        if (ecdhSecret == null) {
            authKey.fill(0)
            transport.disconnectEndpoint(endpointId)
            return
        }

        val slot = ((nextMemberSlot.getAndIncrement() - 1) % 250) + 1
        val sessionKeys = RoomCrypto.deriveControlKeys(ecdhSecret, authKey, challenge.nonceH, nonceM, slot)
        ecdhSecret.fill(0)

        val macH = RoomCrypto.computeHandshakeProof(
            authKey, "H", currentTeamCode, challenge.nonceHHex, nonceMHex, challenge.pubHBase64, pubM
        )
        authKey.fill(0)

        val devName = payload.optString("device_name", "Peer")
        val viaInvite = payload.optBoolean("via_invite", false)
        val peerAvatarId = payload.optString("avatar_id", "wavey_coral").ifBlank { "wavey_coral" }
        val peerRefId = payload.optString("peer_ref_id", "").trim()
        val claimedRefId = payload.optString("referrer_id", "").trim()
        val refToken = payload.optString("referral_token", "").trim()
        val outType = runCatching {
            AudioOutputType.valueOf(payload.optString("output_type", "SPEAKER"))
        }.getOrDefault(AudioOutputType.SPEAKER)

        pendingAuthTimers.remove(endpointId)?.let { mainHandler.removeCallbacks(it) }

        if (kind == AuthKind.CODE && admissionMode == RoomAdmissionMode.ASK_HOST) {
            val timeout = Runnable {
                decidePendingJoin(endpointId, approved = false)
            }
            pendingAdmissions[endpointId] = PendingAdmission(
                endpointId = endpointId,
                deviceName = devName,
                outputType = outType,
                sessionKeys = sessionKeys,
                macH = macH,
                timeoutRunnable = timeout,
                viaInvite = viaInvite,
                avatarId = peerAvatarId,
                peerRefId = peerRefId,
                claimedReferrerId = claimedRefId,
                referralToken = refToken
            )
            mainHandler.postDelayed(timeout, Constants.ADMISSION_REQUEST_TIMEOUT_MS)
            val req = PendingJoinRequest(endpointId, devName, System.currentTimeMillis())
            pendingJoinRequest = req
            com.syncwave.app.util.SyncWaveNotifier.notifyJoinRequest(
                context = context,
                request = req,
                roomCode = currentTeamCode
            )
            mainHandler.post {
                listener?.onJoinApprovalPrompt(req)
            }
            return
        }

        completeHostAdmission(
            endpointId = endpointId,
            deviceName = devName,
            outputType = outType,
            sessionKeys = sessionKeys,
            macH = macH,
            viaInvite = viaInvite,
            avatarId = peerAvatarId,
            peerRefId = peerRefId,
            claimedReferrerId = claimedRefId,
            referralToken = refToken
        )
    }

    private fun completeHostAdmission(
        endpointId: String,
        deviceName: String,
        outputType: AudioOutputType,
        sessionKeys: RoomCrypto.PeerSessionKeys,
        macH: String,
        viaInvite: Boolean = false,
        avatarId: String = "wavey_coral",
        peerRefId: String = "",
        claimedReferrerId: String = "",
        referralToken: String = ""
    ) {
        val audioKey = roomAudioKey ?: RoomCrypto.generateRoomAudioKey().also { roomAudioKey = it }
        val encNonce = RoomCrypto.randomBytes(ChaCha20Poly1305.NONCE_BYTES)
        val aad = "SW3_AUDIO_KEY|$currentTeamCode|${sessionKeys.senderSlot}".toByteArray(Charsets.UTF_8)
        val (cipher, tag) = ChaCha20Poly1305.seal(sessionKeys.ctrlHostToMember, encNonce, aad, audioKey)

        val hostRefId = ReferralManager.getOrCreateUserId(context)
        val creditResult = if (viaInvite) {
            val resolvedReceiverId = peerRefId.ifBlank {
                "PEER_${endpointId}_${deviceName.filter { it.isLetterOrDigit() }.take(8).uppercase()}"
            }
            ReferralManager.verifyAndCreditReferrer(
                context = context,
                hostId = hostRefId,
                receiverId = resolvedReceiverId,
                receiverName = deviceName,
                claimedReferrerId = claimedReferrerId,
                inviteToken = referralToken,
                roomCode = currentTeamCode
            )
        } else null

        val rawHostName = localDisplayName()
        val shareModeWire = when {
            activeTrackMeta != null -> ShareMode.LOCAL_FILE.name
            !activeLiveSourceLabel.isNullOrBlank() -> ShareMode.LIVE_ANY_APP.name
            else -> ""
        }
        val ack = buildPacket(
            ControlPacket.TYPE_HANDSHAKE_OK,
            JSONObject().apply {
                put("room_code", currentTeamCode)
                put("device_name", rawHostName)
                put("host_avatar_id", localAvatarId())
                put("host_ref_id", hostRefId)
                put("assigned_endpoint_id", endpointId)
                put("active_dj_id", djTokenManager.activeDjId)
                put("active_dj_name", rawActiveDjName(djTokenManager.activeDjId))
                put("active_stream_id", activeLiveStreamId)
                put("jitter_ms", activeJitterMs)
                put("share_mode", shareModeWire)
                put("track_title", activeTrackMeta?.title.orEmpty())
                put("source_app", activeLiveSourceLabel.orEmpty())
                put("mac_h", macH)
                put("sender_slot", sessionKeys.senderSlot)
                put("enc_audio_nonce", Base64.getEncoder().encodeToString(encNonce))
                put("enc_audio_key", Base64.getEncoder().encodeToString(cipher))
                put("enc_audio_tag", Base64.getEncoder().encodeToString(tag))
                if (creditResult?.verified == true) {
                    put("referral_verified", true)
                    put("referral_points_awarded", creditResult.pointsAwarded)
                    if (referralToken.isNotBlank()) put("referral_token", referralToken)
                }
            }
        )

        val kH2M = sessionKeys.ctrlHostToMember.copyOf()
        val kM2H = sessionKeys.ctrlMemberToHost.copyOf()
        sessionKeys.wipe()

        transport.sendHandshakeOkAndEnableEncryption(
            endpointId = endpointId,
            handshakeOkBytes = ack.toUtf8Bytes(),
            txKey = kH2M,
            rxKey = kM2H
        ) {
            kH2M.fill(0)
            kM2H.fill(0)

            verifiedPeers[endpointId] = PeerDevice(
                endpointId = endpointId,
                deviceName = deviceName,
                outputType = outputType,
                outputLabel = if (outputType == AudioOutputType.HEADSET) "Headset" else "Speaker",
                avatarId = avatarId
            )
            val peerIp = transport.getPeerAddresses()[endpointId]
            transport.networkHelper.bindProcessForSession(isHost = true, peerIp = peerIp)
            updateNativePeerTargets()
            broadcastRoomRoster()
            notifyPeers()
            if (viaInvite) {
                recordInviteReferralAccepted(deviceName)
                if (creditResult?.newlyCredited == true) {
                    val recId = peerRefId.ifBlank { endpointId }
                    com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                        context = context,
                        title = "+${creditResult.pointsAwarded} referral points!",
                        message = "$deviceName ($recId) joined • Total: ${creditResult.totalPoints} pts",
                        targetTab = "PROFILE",
                        notifId = Constants.NOTIF_ID_REFERRAL
                    )
                    mainHandler.post {
                        listener?.onReferralVerified(
                            peerName = deviceName,
                            peerId = recId,
                            role = "REFERRED",
                            pointsAwarded = creditResult.pointsAwarded,
                            totalPoints = creditResult.totalPoints
                        )
                    }
                }
            }

            dbExecutor.execute {
                sessionDao.updatePeakPeerCount(currentSessionId, verifiedPeers.size)
            }
            startClockBurst(endpointId)

            val lateTrack = activeTrackMeta
            val lateUri = activeTrackUri
            val lateSource = activeLiveSourceLabel
            if (lateTrack != null && lateUri != null) {
                transport.sendControlPacket(endpointId, buildTrackMetadataPacket(lateTrack).toUtf8Bytes())
                transport.sendFile(listOf(endpointId), lateUri, lateTrack)
            } else if (lateSource != null) {
                transport.sendControlPacket(
                    endpointId,
                    buildStreamStartPacket(activeLiveStreamId, activeJitterMs, lateSource).toUtf8Bytes()
                )
            }
        }
    }

    private fun handleHandshakeOk(endpointId: String, payload: JSONObject) {
        if (isHost) return
        val authKey = memberAuthKey ?: return
        val keys = memberSessionKeys ?: return

        val macH = payload.optString("mac_h")
        val expectedMacH = RoomCrypto.computeHandshakeProof(
            authKey, "H", currentTeamCode, memberNonceHHex, memberNonceMHex, memberPubH, memberPubM
        )
        if (!RoomCrypto.verifyProofConstantTime(expectedMacH, macH)) {
            stopSession(broadcastEnd = false)
            mainHandler.post { listener?.onError("Host verification failed") }
            return
        }

        val senderSlot = payload.optInt("sender_slot", 1)
        val encNonce = runCatching { Base64.getDecoder().decode(payload.optString("enc_audio_nonce")) }.getOrNull()
        val encCipher = runCatching { Base64.getDecoder().decode(payload.optString("enc_audio_key")) }.getOrNull()
        val encTag = runCatching { Base64.getDecoder().decode(payload.optString("enc_audio_tag")) }.getOrNull()
        if (encNonce == null || encCipher == null || encTag == null) {
            stopSession(broadcastEnd = false)
            mainHandler.post { listener?.onError("Malformed session key packet") }
            return
        }

        val aad = "SW3_AUDIO_KEY|$currentTeamCode|$senderSlot".toByteArray(Charsets.UTF_8)
        val audioKey = ChaCha20Poly1305.open(keys.ctrlHostToMember, encNonce, aad, encCipher, encTag)
        if (audioKey == null || audioKey.size != ChaCha20Poly1305.KEY_BYTES) {
            stopSession(broadcastEnd = false)
            mainHandler.post { listener?.onError("Session decryption failed") }
            return
        }

        // Enable TCP encryption synchronously on readLoop BEFORE next frame arrives
        transport.enableMemberEncryptionImmediately(
            endpointId = endpointId,
            txKey = keys.ctrlMemberToHost,
            rxKey = keys.ctrlHostToMember
        )
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetAudioKey(audioKey, senderSlot) }
        }
        roomAudioKey = audioKey
        wipeMemberPendingCrypto()
        savedLastHostIp = transport.getHostAnchorIp().orEmpty().ifBlank { savedLastHostIp }
        if (savedRejoinRoomCode.isBlank()) {
            savedRejoinRoomCode = currentTeamCode
        }

        pendingAuthTimers.remove(endpointId)?.let { mainHandler.removeCallbacks(it) }
        transport.markHandshakeVerified()

        val wasReconnecting = isReconnecting
        if (wasReconnecting) {
            pendingRejoinRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingRejoinRunnable = null
            isReconnecting = false
            reconnectAttempt = 0
            awaitingWifiReturn = false
            lastReconnectStateMessage = ""
            rejoinSuccessCount += 1
        }

        val devName = payload.optString("device_name", "Host").ifBlank { "Host" }
        val hostAvatar = payload.optString("host_avatar_id", "wavey_coral").ifBlank { "wavey_coral" }
        val hostRefId = payload.optString("host_ref_id", "").trim()
        val referralVerified = payload.optBoolean("referral_verified", false)
        val referralPts = payload.optInt("referral_points_awarded", ReferralManager.POINTS_PER_REFERRAL)
        val referralTok = payload.optString("referral_token", "").trim()
        val assignedId = payload.optString("assigned_endpoint_id", "")

        if (referralVerified && hostRefId.isNotBlank()) {
            val claimed = ReferralManager.claimVerifiedReceivedReferral(
                context = context,
                referrerId = hostRefId,
                referrerName = devName,
                roomCode = currentTeamCode,
                pointsAwarded = referralPts,
                token = referralTok
            )
            if (claimed) {
                val newTotal = ReferralManager.getPoints(context)
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "+$referralPts referral points!",
                    message = "Verified invite from $devName ($hostRefId) • Total: $newTotal pts",
                    targetTab = "PROFILE",
                    notifId = Constants.NOTIF_ID_REFERRAL
                )
                mainHandler.post {
                    listener?.onReferralVerified(
                        peerName = devName,
                        peerId = hostRefId,
                        role = "REFERRED_BY",
                        pointsAwarded = referralPts,
                        totalPoints = newTotal
                    )
                }
            }
        }
        val initDjId = payload.optString("active_dj_id", DjTokenManager.ANCHOR_ID)
        val initDjName = payload.optString("active_dj_name", devName).ifBlank { devName }
        val initStreamId = payload.optInt("active_stream_id", 1)
        val initJitter = payload.optInt("jitter_ms", Constants.DEFAULT_JITTER_MS)
        val initSource = payload.optString("source_app", "")

        localMemberEndpointId = assignedId
        hostDisplayName = devName
        activeDjDisplayName = initDjName
        activeLiveStreamId = maxOf(activeLiveStreamId, initStreamId)
        activeJitterMs = maxOf(initJitter, stabilityController.evaluate(
            baselineJitterMs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS),
            rttMs = clockSync.lastRttMs,
            rxPackets = 0L,
            lostPackets = 0L,
            plcFrames = 0L,
            hardSnaps = 0L
        ).effectiveJitterMs)
        if (initSource.isNotBlank()) {
            activeLiveSourceLabel = initSource
        }
        djTokenManager.syncObservedStream(activeLiveStreamId, initDjId)

        val hostPeer = PeerDevice(
            endpointId = endpointId,
            deviceName = devName,
            outputType = AudioOutputType.SPEAKER,
            outputLabel = "Speaker",
            isActiveDj = (initDjId == DjTokenManager.ANCHOR_ID),
            isHostDevice = true,
            avatarId = hostAvatar
        )
        verifiedPeers[endpointId] = hostPeer
        latestRoomRoster.clear()
        latestRoomRoster.add(hostPeer)
        updateNativePeerTargets()
        notifyPeers()

        if (wasReconnecting) {
            com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                context = context,
                title = "Reconnected to Room $currentTeamCode",
                message = "Sync audio is back online.",
                targetTab = "STUDIO"
            )
            mainHandler.post {
                listener?.onReconnectingStateChanged(
                    isReconnecting = false,
                    attempt = 0,
                    maxAttempts = Constants.AUTO_REJOIN_MAX_ATTEMPTS,
                    message = ""
                )
                listener?.onReconnectedToRoom(currentTeamCode, initSource.isNotBlank(), activeJitterMs)
            }
        }

        dbExecutor.execute {
            currentSessionId = sessionDao.openOrTouchSession(currentTeamCode, "MEMBER")
        }
    }

    private fun startClockBurst(endpointId: String) {
        val burstId = burstCounter.getAndIncrement()
        pingSamples[endpointId] = mutableListOf()
        for (i in 0 until Constants.SYNC_SAMPLES_PER_BURST) {
            mainHandler.postDelayed({
                if (!verifiedPeers.containsKey(endpointId)) return@postDelayed
                val ping = buildPacket(
                    ControlPacket.TYPE_PING,
                    JSONObject()
                        .put("burst_id", burstId)
                        .put("sample_idx", i)
                        .put("t1_ms", SystemClock.elapsedRealtime())
                )
                transport.sendControlPacket(endpointId, ping.toUtf8Bytes())
            }, i * Constants.SYNC_BURST_SPACING_MS)
        }
    }

    private fun handlePing(endpointId: String, payload: JSONObject) {
        val t2 = SystemClock.elapsedRealtime()
        val pong = buildPacket(
            ControlPacket.TYPE_PONG,
            JSONObject().apply {
                put("burst_id", payload.optInt("burst_id"))
                put("sample_idx", payload.optInt("sample_idx"))
                put("t1_ms", payload.optLong("t1_ms"))
                put("t2_ms", t2)
                put("t3_ms", SystemClock.elapsedRealtime())
            }
        )
        transport.sendControlPacket(endpointId, pong.toUtf8Bytes())
    }

    private fun handlePong(endpointId: String, payload: JSONObject) {
        val t4 = SystemClock.elapsedRealtime()
        val sample = ClockSample(
            burstId = payload.optInt("burst_id"),
            sampleIdx = payload.optInt("sample_idx"),
            t1Ms = payload.optLong("t1_ms"),
            t2Ms = payload.optLong("t2_ms"),
            t3Ms = payload.optLong("t3_ms"),
            t4Ms = t4
        )
        val list = pingSamples.getOrPut(endpointId) { mutableListOf() }
        synchronized(list) {
            list.add(sample)
            if (list.size >= Constants.SYNC_SAMPLES_PER_BURST) {
                val res = clockSync.selectBestSample(sample.burstId, list.toList())
                if (res != null) {
                    if (isHost) {
                        val syncPkt = buildPacket(
                            ControlPacket.TYPE_SYNC_RESULT,
                            JSONObject().apply {
                                put("burst_id", res.burstId)
                                put("theta_ms", res.thetaMs)
                                put("rtt_ms", res.rttMs)
                                put("quality", res.quality.name)
                            }
                        )
                        transport.sendControlPacket(endpointId, syncPkt.toUtf8Bytes())
                        verifiedPeers[endpointId]?.let { p ->
                            verifiedPeers[endpointId] = p.copy(syncRttMs = res.rttMs, syncQuality = res.quality)
                            broadcastRoomRoster()
                            notifyPeers()
                        }
                    } else {
                        // Member-initiated Sync Lab RTT probe: flip sign since T1/T4 were peer clock
                        val peerTheta = -res.thetaMs
                        clockSync.applyCalibration(peerTheta, res.rttMs)
                        if (NativeAudioBridge.isLoaded) {
                            NativeAudioBridge.nativeSetSyncParams(peerTheta, activeJitterMs, userOffsetMs)
                        }
                        verifiedPeers[endpointId]?.let { p ->
                            verifiedPeers[endpointId] = p.copy(syncRttMs = res.rttMs, syncQuality = res.quality)
                            broadcastRoomRoster()
                            notifyPeers()
                        }
                    }
                }
            }
        }
    }

    private fun schedulePeriodicRecalibration(intervalMs: Long) {
        recalibrateRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (!isHost) return
                verifiedPeers.keys.forEach { startClockBurst(it) }
                mainHandler.postDelayed(this, intervalMs)
            }
        }
        recalibrateRunnable = r
        mainHandler.postDelayed(r, intervalMs)
    }

    private fun updateNativePeerTargets() {
        if (!NativeAudioBridge.isLoaded) return
        val addrMap = transport.getPeerAddresses()
        val ips = addrMap.values.map { NativeAudioBridge.inetToNetworkInt(it) }.filter { it != 0 }.toIntArray()
        NativeAudioBridge.nativeSetPeerTargets(ips)
    }

    override fun onPendingApprovalPrompt(request: PendingDjRequest) {
        pendingDjRequest = request
        com.syncwave.app.util.SyncWaveNotifier.notifyDjRequest(
            context = context,
            request = request,
            roomCode = currentTeamCode
        )
        mainHandler.post { listener?.onDjApprovalPrompt(request) }
    }

    override fun onPendingApprovalCleared() {
        pendingDjRequest = null
        com.syncwave.app.util.SyncWaveNotifier.cancel(context, Constants.NOTIF_ID_DJ_REQUEST)
        mainHandler.post { listener?.onDjApprovalCleared() }
    }

    override fun onDjDecision(requesterId: String, approved: Boolean, reason: String) {
        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_DECISION,
            JSONObject().apply {
                put("approved", approved)
                put("reason", reason)
                if (approved) {
                    put("assigned_dj_id", requesterId)
                    put("stream_id", djTokenManager.activeStreamId)
                }
            }
        )
        transport.sendControlPacket(requesterId, pkt.toUtf8Bytes())
    }

    override fun onActiveDjChanged(newDjId: String, newStreamId: Int) {
        activeLiveStreamId = newStreamId
        activeLiveSourceLabel = null
        activeTrackMeta = null
        activeTrackUri = null
        if (NativeAudioBridge.isLoaded) {
            val djAddr = transport.getPeerAddresses()[newDjId]
            val djIpInt = if (newDjId == DjTokenManager.ANCHOR_ID) 0 else NativeAudioBridge.inetToNetworkInt(djAddr)
            NativeAudioBridge.nativeSetRelaySource(djIpInt, newStreamId)
        }

        val djName = rawActiveDjName(newDjId)
        activeDjDisplayName = djName

        verifiedPeers.replaceAll { id, peer -> peer.copy(isActiveDj = (id == newDjId)) }
        broadcastRoomRoster()
        notifyPeers()

        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_CHANGED,
            JSONObject()
                .put("active_dj_id", newDjId)
                .put("active_dj_name", djName)
                .put("stream_id", newStreamId)
        )
        transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
        mainHandler.post { listener?.onActiveDjUpdated(newDjId, newStreamId) }
    }

    private fun rawActiveDjName(djId: String): String {
        return if (djId == DjTokenManager.ANCHOR_ID) {
            hostDisplayName.ifBlank { localDisplayName() }
        } else {
            verifiedPeers[djId]?.deviceName ?: activeDjDisplayName.ifBlank { "Friend" }
        }
    }

    private fun broadcastRoomRoster() {
        if (!isHost || currentTeamCode.isBlank() || verifiedPeers.isEmpty()) return
        val membersArr = JSONArray()
        verifiedPeers.values.forEach { peer ->
            membersArr.put(
                JSONObject().apply {
                    put("id", peer.endpointId)
                    put("name", peer.deviceName)
                    put("output_type", peer.outputType.name)
                    put("output_label", peer.outputLabel)
                    put("buffered_ready", peer.bufferedReady)
                    put("buffer_pct", peer.bufferProgressPct)
                    put("rtt_ms", peer.syncRttMs)
                    put("sync_quality", peer.syncQuality.name)
                    put("is_dj", peer.isActiveDj)
                    put("zone_role", peer.zoneRole.name)
                    put("avatar_id", peer.avatarId)
                }
            )
        }
        val pkt = buildPacket(
            ControlPacket.TYPE_ROOM_ROSTER,
            JSONObject().apply {
                put("host_name", hostDisplayName.ifBlank { localDisplayName() })
                put("host_avatar_id", localAvatarId())
                put("host_output_type", localOutputType.name)
                put("host_output_label", if (localOutputType == AudioOutputType.HEADSET) "Headset" else "Speaker")
                put("host_zone_role", localZoneRole.name)
                put("active_dj_id", djTokenManager.activeDjId)
                put("active_dj_name", rawActiveDjName(djTokenManager.activeDjId))
                put("active_stream_id", activeLiveStreamId)
                put("source_app", activeLiveSourceLabel.orEmpty())
                put("members", membersArr)
            }
        )
        transport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
    }

    private fun handleRoomRoster(payload: JSONObject) {
        if (isHost || currentTeamCode.isBlank()) return
        val hName = payload.optString("host_name", hostDisplayName.ifBlank { "Host" }).ifBlank { "Host" }
        val hAvatar = payload.optString("host_avatar_id", "wavey_coral").ifBlank { "wavey_coral" }
        val hOutType = runCatching {
            AudioOutputType.valueOf(payload.optString("host_output_type", "SPEAKER"))
        }.getOrDefault(AudioOutputType.SPEAKER)
        val hOutLabel = payload.optString("host_output_label", "Speaker").ifBlank { "Speaker" }
        val hZoneRole = SpatialZoneRole.fromNameOrDefault(payload.optString("host_zone_role"))
        val djId = payload.optString("active_dj_id", DjTokenManager.ANCHOR_ID)
        val djName = payload.optString("active_dj_name", hName).ifBlank { hName }
        val streamId = payload.optInt("active_stream_id", activeLiveStreamId)
        val sourceApp = payload.optString("source_app", "")

        hostDisplayName = hName
        activeDjDisplayName = djName
        activeLiveStreamId = maxOf(activeLiveStreamId, streamId)
        djTokenManager.syncObservedStream(activeLiveStreamId, djId)
        if (sourceApp.isNotBlank()) {
            activeLiveSourceLabel = sourceApp
        }

        val existingHost = verifiedPeers[anchorEndpointId]
        val hostRtt = existingHost?.syncRttMs?.takeIf { it > 0L } ?: clockSync.lastRttMs
        val hostQual = existingHost?.syncQuality ?: com.syncwave.app.model.SyncQuality.GOOD
        val updatedHost = PeerDevice(
            endpointId = anchorEndpointId,
            deviceName = hName,
            outputType = hOutType,
            outputLabel = hOutLabel,
            syncRttMs = hostRtt,
            syncQuality = hostQual,
            isActiveDj = (djId == DjTokenManager.ANCHOR_ID),
            isHostDevice = true,
            zoneRole = hZoneRole,
            avatarId = hAvatar
        )
        verifiedPeers[anchorEndpointId] = updatedHost

        val roster = mutableListOf(updatedHost)
        val arr = payload.optJSONArray("members")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                if (id.isBlank() || id == localMemberEndpointId) continue
                val pOutType = runCatching {
                    AudioOutputType.valueOf(obj.optString("output_type", "SPEAKER"))
                }.getOrDefault(AudioOutputType.SPEAKER)
                val pQual = runCatching {
                    com.syncwave.app.model.SyncQuality.valueOf(
                        obj.optString("sync_quality", com.syncwave.app.model.SyncQuality.GOOD.name)
                    )
                }.getOrDefault(com.syncwave.app.model.SyncQuality.GOOD)
                roster.add(
                    PeerDevice(
                        endpointId = id,
                        deviceName = obj.optString("name", "Friend").ifBlank { "Friend" },
                        outputType = pOutType,
                        outputLabel = obj.optString("output_label", "Speaker"),
                        bufferedReady = obj.optBoolean("buffered_ready", false),
                        bufferProgressPct = obj.optInt("buffer_pct", 0),
                        syncRttMs = obj.optLong("rtt_ms", 0L),
                        syncQuality = pQual,
                        isActiveDj = obj.optBoolean("is_dj", false) || id == djId,
                        isHostDevice = false,
                        zoneRole = SpatialZoneRole.fromNameOrDefault(obj.optString("zone_role")),
                        avatarId = obj.optString("avatar_id", "wavey_coral").ifBlank { "wavey_coral" }
                    )
                )
            }
        }
        latestRoomRoster.clear()
        latestRoomRoster.addAll(roster)
        notifyPeers()
    }

    private fun notifyPeers() {
        val snapshot = getRoomRosterOrPeers()
        mainHandler.post {
            listener?.onPeersUpdated(snapshot)
            SyncWaveWidgetProvider.refreshAllWidgets(context)
            SyncWaveTileService.requestTileRefresh(context)
        }
    }

    @Synchronized
    private fun beginAutoRejoin() {
        if (isHost || suppressAutoRejoin || currentTeamCode.isBlank()) return
        if (isReconnecting) return

        isReconnecting = true
        reconnectAttempt = 0
        pendingRejoinRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRejoinRunnable = null

        transport.stopAll()
        wipeMemberPendingCrypto()
        roomAudioKey?.fill(0)
        roomAudioKey = null
        if (NativeAudioBridge.isLoaded) {
            runCatching {
                NativeAudioBridge.nativeSetAudioKey(null, 0)
                NativeAudioBridge.nativeStopPlayback()
            }
        }
        verifiedPeers.clear()
        transport.networkHelper.startWifiMonitor(wifiObserver)
        scheduleNextAutoRejoinAttempt(attempt = 1)
    }

    private fun scheduleNextAutoRejoinAttempt(attempt: Int) {
        if (suppressAutoRejoin || isHost || currentTeamCode.isBlank()) return
        reconnectAttempt = attempt
        rejoinAttemptTotal += 1
        val delayIdx = (attempt - 1).coerceIn(0, Constants.AUTO_REJOIN_BACKOFF_MS.lastIndex)
        val delayMs = Constants.AUTO_REJOIN_BACKOFF_MS[delayIdx]
        val msg = "Reconnecting to Room $currentTeamCode ($attempt/${Constants.AUTO_REJOIN_MAX_ATTEMPTS})…"
        lastReconnectStateMessage = msg

        if (attempt == 1) {
            com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                context = context,
                title = "Connection lost",
                message = msg,
                targetTab = "STUDIO"
            )
        }
        mainHandler.post {
            listener?.onReconnectingStateChanged(
                isReconnecting = true,
                attempt = attempt,
                maxAttempts = Constants.AUTO_REJOIN_MAX_ATTEMPTS,
                message = msg
            )
        }
        notifyPeers()

        val task = Runnable {
            pendingRejoinRunnable = null
            executeAutoRejoinAttempt()
        }
        pendingRejoinRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun executeAutoRejoinAttempt() {
        if (!isReconnecting || suppressAutoRejoin || isHost || currentTeamCode.isBlank()) return
        val qr = savedRejoinQrPayload
        joinQrSecret = if (qr.isNotBlank()) RoomQrCodec.parse(qr)?.roomSecret.orEmpty() else ""
        joinPasscode = savedRejoinPasscode
        val devName = savedRejoinDeviceName.ifBlank { localDisplayName() }
        val hints = listOfNotNull(savedLastHostIp.takeIf { it.isNotBlank() })
        transport.startJoiningFastReconnect(
            teamCode = currentTeamCode,
            qrPayload = qr,
            hintIps = hints,
            localDeviceName = devName,
            callback = transportCallback
        )
    }

    private fun handleReconnectAttemptFailed() {
        if (!isReconnecting || suppressAutoRejoin || isHost) return
        if (reconnectAttempt < Constants.AUTO_REJOIN_MAX_ATTEMPTS) {
            scheduleNextAutoRejoinAttempt(reconnectAttempt + 1)
        } else {
            StopSessionOnAnchorExit {
                stopSession(broadcastEnd = false)
                com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
                    context = context,
                    title = "Host disconnected",
                    message = "Could not reconnect — room session ended.",
                    targetTab = "HOME"
                )
                mainHandler.post { listener?.onSessionEnded("ANCHOR_DISCONNECTED") }
            }.onAnchorDisconnected()
        }
    }

    private fun scheduleStabilityMonitoring() {
        stabilityCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        val base = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        stabilityController.reset(base)
        activeJitterMs = base

        val tick = object : Runnable {
            override fun run() {
                if (currentTeamCode.isBlank()) return
                val prefBase = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
                val telemetry = NativeAudioBridge.getSyncTelemetry()
                val rtt = verifiedPeers.values.map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
                    ?: clockSync.lastRttMs
                val snap = stabilityController.evaluate(
                    baselineJitterMs = prefBase,
                    rttMs = rtt,
                    rxPackets = telemetry.rxPackets,
                    lostPackets = telemetry.lostSeqPackets,
                    plcFrames = telemetry.plcFrames,
                    hardSnaps = telemetry.hardSnaps
                )
                latestStabilitySnapshot = snap
                if (!isHost && isRoomConnected && !isReconnecting && activeJitterMs != snap.effectiveJitterMs) {
                    activeJitterMs = snap.effectiveJitterMs
                    if (NativeAudioBridge.isLoaded) {
                        runCatching {
                            NativeAudioBridge.nativeSetSyncParams(clockSync.thetaMs, snap.effectiveJitterMs, userOffsetMs)
                        }
                    }
                }
                mainHandler.post { listener?.onConnectionStabilityUpdated(snap) }
                mainHandler.postDelayed(this, Constants.ADAPTIVE_STABILITY_INTERVAL_MS)
            }
        }
        stabilityCheckRunnable = tick
        mainHandler.postDelayed(tick, Constants.ADAPTIVE_STABILITY_INTERVAL_MS)
    }

    @androidx.annotation.VisibleForTesting
    internal fun setMemberSessionForTest(
        teamCode: String,
        assignedId: String,
        hostName: String,
        anchorId: String = DjTokenManager.ANCHOR_ID
    ) {
        suppressAutoRejoin = false
        isReconnecting = false
        reconnectAttempt = 0
        isHost = false
        currentTeamCode = teamCode
        savedRejoinRoomCode = teamCode
        localMemberEndpointId = assignedId
        hostDisplayName = hostName
        anchorEndpointId = anchorId
        verifiedPeers[anchorId] = PeerDevice(
            endpointId = anchorId,
            deviceName = hostName,
            outputType = AudioOutputType.SPEAKER,
            outputLabel = "Speaker",
            isActiveDj = true,
            isHostDevice = true
        )
    }

    @androidx.annotation.VisibleForTesting
    internal fun simulateAnchorDropForTest() {
        handleEndpointDisconnected(anchorEndpointId)
    }

    @androidx.annotation.VisibleForTesting
    internal fun simulateReconnectTimeoutForTest() {
        handleReconnectAttemptFailed()
    }

    @androidx.annotation.VisibleForTesting
    internal fun simulateWifiReturnForTest(network: Network) {
        awaitingWifiReturn = true
        wifiObserver.onWifiAvailable(network)
    }

    private fun recordInviteReferralAccepted(deviceName: String) {
        val sessionInvites = ++friendsJoinedViaInvite
        lastInvitedPeerName = deviceName
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val totalInvites = prefs.getInt(Constants.PREF_TOTAL_INVITE_JOINS, 0) + 1
        prefs.edit().putInt(Constants.PREF_TOTAL_INVITE_JOINS, totalInvites).apply()
        mainHandler.post {
            listener?.onInviteFriendJoined(deviceName, sessionInvites, totalInvites)
        }
        com.syncwave.app.util.SyncWaveNotifier.notifyRoomEvent(
            context = context,
            title = "Friend joined!",
            message = "$deviceName joined your room via invite.",
            targetTab = "TEAM"
        )
    }

    @androidx.annotation.VisibleForTesting
    internal fun recordInviteJoinForTest(peerName: String) {
        recordInviteReferralAccepted(peerName)
    }

    @androidx.annotation.VisibleForTesting
    internal fun processControlPacketForTest(endpointId: String, packet: ControlPacket) {
        handleControlPacket(endpointId, packet.toUtf8Bytes())
    }

    private fun buildPacket(type: String, payload: JSONObject): ControlPacket {
        return ControlPacket(
            type = type,
            protocolVersion = Constants.PROTOCOL_VERSION,
            seq = seqCounter.getAndIncrement(),
            senderTsMs = SystemClock.elapsedRealtime(),
            payload = payload
        )
    }
}
