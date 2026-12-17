package com.syncwave.app.mesh

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.data.SessionDao
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.AudioOutputType
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.model.SyncQuality
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.sync.ClockSample
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class SyncWaveMeshManager(
    private val context: Context,
    private val sessionDao: SessionDao,
    private val cacheManager: TrackCacheManager
) : MeshCallback, DjTokenManager.Listener {

    interface MeshEventListener {
        fun onPeersUpdated(peers: List<PeerDevice>)
        fun onActiveDjUpdated(djId: String, streamId: Int)
        fun onDjApprovalPrompt(request: PendingDjRequest)
        fun onDjDecisionReceived(approved: Boolean, reason: String)
        fun onTrackMetadataReceived(meta: TrackMetadata)
        fun onTrackReadyForPlayback(meta: TrackMetadata, localFile: File)
        fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long)
        fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String)
        fun onStreamSilence(sourceApp: String)
        fun onSessionEnded(reason: String)
        fun onDiscoveryTimedOut()
        fun onError(message: String)
        fun onRoomQrUpdated(qrPayload: String) {}
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private val seqCounter = AtomicLong(1)
    private val burstCounter = AtomicInteger(1)
    private val secureRandom = SecureRandom()

    private val primaryTransport: MeshTransport = WifiDirectSocketTransport(context, cacheManager)
    private val fallbackTransport: MeshTransport = NearbyConnectionsTransport(context, cacheManager)
    private var activeTransport: MeshTransport = primaryTransport

    val clockSync = ClockSyncProtocol()
    val djTokenManager = DjTokenManager(mainHandler)

    private val verifiedPeers = ConcurrentHashMap<String, PeerDevice>()
    private val pendingAuthTimers = ConcurrentHashMap<String, Runnable>()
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
    var localOutputType: AudioOutputType = AudioOutputType.SPEAKER

    private var recalibrateRunnable: Runnable? = null

    fun generateTeamCode(): String {
        val code = Constants.TEAM_CODE_MIN + secureRandom.nextInt(
            Constants.TEAM_CODE_MAX - Constants.TEAM_CODE_MIN + 1
        )
        return code.toString()
    }

    fun startHosting(
        teamCode: String = generateTeamCode(),
        deviceName: String = Build.MODEL,
        reuseExistingSession: Boolean = false
    ) {
        stopSession(broadcastEnd = false)
        isHost = true
        currentTeamCode = teamCode
        clockSync.reset()
        activeTransport = primaryTransport

        dbExecutor.execute {
            currentSessionId = if (reuseExistingSession) {
                sessionDao.openOrTouchSession(teamCode, "HOST")
            } else {
                sessionDao.insertSession(teamCode, "HOST")
            }
        }
        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.nativeStartSocket(Constants.UDP_AUDIO_PORT, isAnchor = true)
        }
        activeTransport.startHosting(teamCode, deviceName, this)
        schedulePeriodicRecalibration(Constants.SYNC_RECALIBRATE_LIVE_MS)
    }

    fun recordLiveSourceHistory(sourceLabel: String) {
        val sid = currentSessionId
        if (sid <= 0L) return
        dbExecutor.execute {
            sessionDao.insertLiveSourceIfMissing(sid, sourceLabel)
        }
    }

    fun startJoining(teamCode: String, deviceName: String = Build.MODEL) {
        require(Constants.TEAM_CODE_REGEX.matches(teamCode)) { "Room ID must be 4 digits" }
        stopSession(broadcastEnd = false)
        isHost = false
        currentTeamCode = teamCode
        clockSync.reset()
        activeTransport = primaryTransport

        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.nativeStartSocket(Constants.UDP_AUDIO_PORT, isAnchor = false)
        }
        activeTransport.startJoining(teamCode, deviceName, this)
    }

    fun startJoiningFromQr(qrPayload: String, deviceName: String = Build.MODEL): String? {
        val parsed = RoomQrCodec.parse(qrPayload) ?: return null
        stopSession(broadcastEnd = false)
        isHost = false
        currentTeamCode = parsed.roomCode
        clockSync.reset()
        activeTransport = primaryTransport

        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.nativeStartSocket(Constants.UDP_AUDIO_PORT, isAnchor = false)
        }
        activeTransport.startJoiningWithQr(qrPayload, deviceName, this)
        return parsed.roomCode
    }

    fun stopSession(broadcastEnd: Boolean = true) {
        recalibrateRunnable?.let { mainHandler.removeCallbacks(it) }
        recalibrateRunnable = null
        pendingAuthTimers.values.forEach { mainHandler.removeCallbacks(it) }
        pendingAuthTimers.clear()

        if (broadcastEnd && isHost && verifiedPeers.isNotEmpty()) {
            val packet = buildPacket(
                ControlPacket.TYPE_SESSION_ENDED,
                JSONObject().put("reason", "ANCHOR_CLOSED")
            )
            activeTransport.broadcastControlPacket(verifiedPeers.keys.toList(), packet.toUtf8Bytes())
        }

        activeTransport.stopAll()
        if (NativeAudioBridge.isLoaded) {
            runCatching {
                NativeAudioBridge.nativeStopPlayback()
                NativeAudioBridge.nativeStopSocket()
            }
        }
        verifiedPeers.clear()
        pingSamples.clear()
        activeTrackMeta = null
        currentTeamCode = ""
        currentRoomQrPayload = ""
        currentSessionId = -1L
        isHost = false
        clockSync.reset()
        cacheManager.clearAll()
        notifyPeers()
    }

    fun broadcastLocalTrack(uri: Uri, meta: TrackMetadata) {
        activeTrackMeta = meta
        val metaPacket = buildPacket(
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
        val targets = verifiedPeers.keys.toList()
        activeTransport.broadcastControlPacket(targets, metaPacket.toUtf8Bytes())
        activeTransport.sendFile(targets, uri, meta)

        dbExecutor.execute {
            sessionDao.insertTrackHistory(
                currentSessionId,
                meta.title,
                meta.fileSize,
                (meta.durationMs / 1000L).toInt()
            )
        }
    }

    fun broadcastPlaybackCommand(command: String, targetTimeMs: Long, positionMs: Long) {
        val pkt = buildPacket(
            ControlPacket.TYPE_PLAYBACK_CMD,
            JSONObject().apply {
                put("command", command)
                put("target_time", targetTimeMs)
                put("position_ms", positionMs)
            }
        )
        activeTransport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
    }

    fun broadcastStreamStart(streamId: Int, jitterMs: Int, sourceApp: String) {
        val pkt = buildPacket(
            ControlPacket.TYPE_STREAM_START,
            JSONObject().apply {
                put("stream_id", streamId)
                put("dj_id", djTokenManager.activeDjId)
                put("sample_rate", Constants.SAMPLE_RATE_HZ)
                put("channels", 2)
                put("codec", "IMA_ADPCM")
                put("frame_ms", 20)
                put("jitter_ms", jitterMs)
                put("source_app", sourceApp)
            }
        )
        activeTransport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
    }

    fun broadcastStreamSilence(sourceApp: String) {
        val targets = verifiedPeers.keys.toList()
        if (targets.isEmpty()) return
        val pkt = buildPacket(
            ControlPacket.TYPE_STREAM_SILENCE,
            JSONObject().put("source_app", sourceApp)
        )
        activeTransport.broadcastControlPacket(targets, pkt.toUtf8Bytes())
    }

    fun sendOutputUpdate(type: AudioOutputType, label: String) {
        localOutputType = type
        if (isHost) return
        val pkt = buildPacket(
            ControlPacket.TYPE_OUTPUT_UPDATE,
            JSONObject().apply {
                put("output_type", type.name)
                put("device_label", label)
            }
        )
        activeTransport.sendControlPacket(DjTokenManager.ANCHOR_ID, pkt.toUtf8Bytes())
    }

    fun requestDjRole(mode: ShareMode, deviceName: String = Build.MODEL) {
        if (isHost) return
        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_REQUEST,
            JSONObject().apply {
                put("requester_id", deviceName)
                put("device_name", deviceName)
                put("mode", mode.name)
            }
        )
        activeTransport.sendControlPacket(DjTokenManager.ANCHOR_ID, pkt.toUtf8Bytes())
    }

    override fun onEndpointConnected(endpointId: String, remoteIp: InetAddress?) {
        if (isHost && verifiedPeers.size >= Constants.MAX_PEERS) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", "ROOM_FULL").put("message", "Team is full (max 8)")
            )
            activeTransport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            mainHandler.postDelayed({ activeTransport.disconnectEndpoint(endpointId) }, 150)
            return
        }

        // Enforce 3,000ms handshake timeout (TRD-MESH-04)
        val timeout = Runnable {
            if (!verifiedPeers.containsKey(endpointId)) {
                activeTransport.disconnectEndpoint(endpointId)
            }
        }
        pendingAuthTimers[endpointId] = timeout
        mainHandler.postDelayed(timeout, Constants.HANDSHAKE_TIMEOUT_MS)

        if (!isHost) {
            val hs = buildPacket(
                ControlPacket.TYPE_HANDSHAKE,
                JSONObject().apply {
                    put("team_code", currentTeamCode)
                    put("device_name", Build.MODEL)
                    put("role", "MEMBER")
                    put("udp_port", Constants.UDP_AUDIO_PORT)
                    put("output_type", localOutputType.name)
                    put("token", HashUtils.handshakeToken(currentTeamCode))
                }
            )
            activeTransport.sendControlPacket(endpointId, hs.toUtf8Bytes())
        }
    }

    override fun onEndpointDisconnected(endpointId: String) {
        pendingAuthTimers.remove(endpointId)?.let { mainHandler.removeCallbacks(it) }
        verifiedPeers.remove(endpointId)
        updateNativePeerTargets()

        if (!isHost && endpointId == DjTokenManager.ANCHOR_ID) {
            // PARKED-01: Stop cleanly when Anchor disconnects
            StopSessionOnAnchorExit {
                stopSession(broadcastEnd = false)
                mainHandler.post { listener?.onSessionEnded("ANCHOR_DISCONNECTED") }
            }.onAnchorDisconnected()
            return
        }

        if (isHost) {
            djTokenManager.onPeerDisconnected(endpointId, this)
        }
        notifyPeers()
    }

    override fun onControlPacketReceived(endpointId: String, jsonBytes: ByteArray) {
        val packet = ControlPacket.parse(String(jsonBytes, Charsets.UTF_8)) ?: return
        when (packet.type) {
            ControlPacket.TYPE_HANDSHAKE -> handleHandshake(endpointId, packet.payload)
            ControlPacket.TYPE_PING -> handlePing(endpointId, packet.payload)
            ControlPacket.TYPE_PONG -> handlePong(endpointId, packet.payload)
            ControlPacket.TYPE_SYNC_RESULT -> {
                val theta = packet.payload.optLong("theta_ms", 0L)
                val rtt = packet.payload.optLong("rtt_ms", 0L)
                clockSync.applyCalibration(theta, rtt)
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.nativeSetSyncParams(theta, Constants.DEFAULT_JITTER_MS, 0)
                }
            }
            ControlPacket.TYPE_OUTPUT_UPDATE -> {
                val outType = runCatching {
                    AudioOutputType.valueOf(packet.payload.optString("output_type", "SPEAKER"))
                }.getOrDefault(AudioOutputType.SPEAKER)
                val label = packet.payload.optString("device_label", "Speaker")
                verifiedPeers[endpointId]?.let { existing ->
                    verifiedPeers[endpointId] = existing.copy(outputType = outType, outputLabel = label)
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_TRACK_METADATA -> {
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
                recordLiveSourceHistory(meta.title)
                mainHandler.post { listener?.onTrackMetadataReceived(meta) }
            }
            ControlPacket.TYPE_BUFFERED_READY -> {
                val ready = packet.payload.optString("status") == "READY"
                verifiedPeers[endpointId]?.let { existing ->
                    verifiedPeers[endpointId] = existing.copy(
                        bufferedReady = ready,
                        bufferProgressPct = if (ready) 100 else 0
                    )
                    notifyPeers()
                }
            }
            ControlPacket.TYPE_PLAYBACK_CMD -> {
                val cmd = packet.payload.optString("command")
                val targetTime = packet.payload.optLong("target_time")
                val posMs = packet.payload.optLong("position_ms")
                mainHandler.post { listener?.onPlaybackCommandReceived(cmd, targetTime, posMs) }
            }
            ControlPacket.TYPE_STREAM_START -> {
                val streamId = packet.payload.optInt("stream_id", 1)
                val djId = packet.payload.optString("dj_id", DjTokenManager.ANCHOR_ID)
                val jitter = packet.payload.optInt("jitter_ms", Constants.DEFAULT_JITTER_MS)
                val source = packet.payload.optString("source_app", "System Audio")
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.nativeSetExpectedStreamId(streamId)
                }
                recordLiveSourceHistory(source)
                mainHandler.post { listener?.onStreamStarted(streamId, djId, jitter, source) }
            }
            ControlPacket.TYPE_STREAM_SILENCE -> {
                val src = packet.payload.optString("source_app", "Standby")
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
            ControlPacket.TYPE_DJ_DECISION -> {
                val approved = packet.payload.optBoolean("approved", false)
                val reason = packet.payload.optString("reason", "")
                mainHandler.post { listener?.onDjDecisionReceived(approved, reason) }
            }
            ControlPacket.TYPE_DJ_CHANGED -> {
                val djId = packet.payload.optString("active_dj_id", DjTokenManager.ANCHOR_ID)
                val streamId = packet.payload.optInt("stream_id", 1)
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.nativeSetExpectedStreamId(streamId)
                }
                mainHandler.post { listener?.onActiveDjUpdated(djId, streamId) }
            }
            ControlPacket.TYPE_SESSION_ENDED -> {
                val reason = packet.payload.optString("reason", "HOST_CLOSED")
                stopSession(broadcastEnd = false)
                mainHandler.post { listener?.onSessionEnded(reason) }
            }
            ControlPacket.TYPE_ERROR_REJECT -> {
                val msg = packet.payload.optString("message", "Connection rejected")
                stopSession(broadcastEnd = false)
                mainHandler.post { listener?.onError(msg) }
            }
        }
    }

    private fun handleHandshake(endpointId: String, payload: JSONObject) {
        val code = payload.optString("team_code")
        val token = payload.optString("token")
        val expected = HashUtils.handshakeToken(currentTeamCode)
        if (code != currentTeamCode || token != expected) {
            val reject = buildPacket(
                ControlPacket.TYPE_ERROR_REJECT,
                JSONObject().put("error_code", "INVALID_TOKEN").put("message", "Invalid Team ID")
            )
            activeTransport.sendControlPacket(endpointId, reject.toUtf8Bytes())
            activeTransport.disconnectEndpoint(endpointId)
            return
        }

        pendingAuthTimers.remove(endpointId)?.let { mainHandler.removeCallbacks(it) }
        val devName = payload.optString("device_name", "Peer")
        val outType = runCatching {
            AudioOutputType.valueOf(payload.optString("output_type", "SPEAKER"))
        }.getOrDefault(AudioOutputType.SPEAKER)

        verifiedPeers[endpointId] = PeerDevice(
            endpointId = endpointId,
            deviceName = devName,
            outputType = outType,
            outputLabel = if (outType == AudioOutputType.HEADSET) "Headset" else "Speaker"
        )
        updateNativePeerTargets()
        notifyPeers()

        if (isHost) {
            dbExecutor.execute {
                sessionDao.updatePeakPeerCount(currentSessionId, verifiedPeers.size)
            }
            val ack = buildPacket(
                ControlPacket.TYPE_HANDSHAKE,
                JSONObject().apply {
                    put("team_code", currentTeamCode)
                    put("device_name", Build.MODEL)
                    put("role", "HOST")
                    put("token", expected)
                }
            )
            activeTransport.sendControlPacket(endpointId, ack.toUtf8Bytes())
            startClockBurst(endpointId)
        } else {
            dbExecutor.execute {
                currentSessionId = sessionDao.openOrTouchSession(currentTeamCode, "MEMBER")
            }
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
                activeTransport.sendControlPacket(endpointId, ping.toUtf8Bytes())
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
        activeTransport.sendControlPacket(endpointId, pong.toUtf8Bytes())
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
                    val syncPkt = buildPacket(
                        ControlPacket.TYPE_SYNC_RESULT,
                        JSONObject().apply {
                            put("burst_id", res.burstId)
                            put("theta_ms", res.thetaMs)
                            put("rtt_ms", res.rttMs)
                            put("quality", res.quality.name)
                        }
                    )
                    activeTransport.sendControlPacket(endpointId, syncPkt.toUtf8Bytes())
                    verifiedPeers[endpointId]?.let { p ->
                        verifiedPeers[endpointId] = p.copy(syncRttMs = res.rttMs, syncQuality = res.quality)
                        notifyPeers()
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
        val addrMap = activeTransport.getPeerAddresses()
        val ips = addrMap.values.map { NativeAudioBridge.inetToNetworkInt(it) }.filter { it != 0 }.toIntArray()
        NativeAudioBridge.nativeSetPeerTargets(ips)
    }

    override fun onFileTransferProgress(endpointId: String, trackUuid: String, percent: Int) {
        verifiedPeers[endpointId]?.let {
            verifiedPeers[endpointId] = it.copy(bufferProgressPct = percent)
            notifyPeers()
        }
    }

    override fun onFileReceived(endpointId: String, meta: TrackMetadata, file: File) {
        val ack = buildPacket(
            ControlPacket.TYPE_BUFFERED_READY,
            JSONObject()
                .put("track_uuid", meta.trackUuid)
                .put("verified_sha256", HashUtils.sha256Hex(file))
                .put("status", "READY")
        )
        activeTransport.sendControlPacket(endpointId, ack.toUtf8Bytes())
        mainHandler.post { listener?.onTrackReadyForPlayback(meta, file) }
    }

    override fun onDiscoveryTimedOut() {
        mainHandler.post { listener?.onDiscoveryTimedOut() }
    }

    override fun onHostInfoUpdated(qrPayload: String) {
        currentRoomQrPayload = qrPayload
        mainHandler.post { listener?.onRoomQrUpdated(qrPayload) }
    }

    override fun onTransportFailed(reason: String) {
        // Automatic fallback to Nearby Connections if Wi-Fi Direct group creation fails and GMS available
        val gmsOk = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        if (activeTransport === primaryTransport && gmsOk) {
            activeTransport = fallbackTransport
            if (isHost) {
                activeTransport.startHosting(currentTeamCode, Build.MODEL, this)
            } else {
                activeTransport.startJoining(currentTeamCode, Build.MODEL, this)
            }
        } else {
            mainHandler.post { listener?.onError(reason) }
        }
    }

    override fun onPendingApprovalPrompt(request: PendingDjRequest) {
        mainHandler.post { listener?.onDjApprovalPrompt(request) }
    }

    override fun onDjDecision(requesterId: String, approved: Boolean, reason: String) {
        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_DECISION,
            JSONObject().put("approved", approved).put("reason", reason)
        )
        activeTransport.sendControlPacket(requesterId, pkt.toUtf8Bytes())
    }

    override fun onActiveDjChanged(newDjId: String, newStreamId: Int) {
        if (NativeAudioBridge.isLoaded) {
            val djAddr = activeTransport.getPeerAddresses()[newDjId]
            val djIpInt = if (newDjId == DjTokenManager.ANCHOR_ID) 0 else NativeAudioBridge.inetToNetworkInt(djAddr)
            NativeAudioBridge.nativeSetRelaySource(djIpInt, newStreamId)
        }

        verifiedPeers.replaceAll { id, peer -> peer.copy(isActiveDj = (id == newDjId)) }
        notifyPeers()

        val pkt = buildPacket(
            ControlPacket.TYPE_DJ_CHANGED,
            JSONObject().put("active_dj_id", newDjId).put("stream_id", newStreamId)
        )
        activeTransport.broadcastControlPacket(verifiedPeers.keys.toList(), pkt.toUtf8Bytes())
        mainHandler.post { listener?.onActiveDjUpdated(newDjId, newStreamId) }
    }

    private fun notifyPeers() {
        mainHandler.post {
            listener?.onPeersUpdated(verifiedPeers.values.toList())
        }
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
