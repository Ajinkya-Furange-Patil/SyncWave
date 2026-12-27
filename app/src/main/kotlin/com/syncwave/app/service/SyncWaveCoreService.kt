package com.syncwave.app.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.audio.HeadsetStateReceiver
import com.syncwave.app.audio.LocalPlayerController
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.cap.AudioSourceMonitor
import com.syncwave.app.cap.MicCaptureEngine
import com.syncwave.app.cap.UniversalCaptureEngine
import com.syncwave.app.mesh.ApkShareManager
import com.syncwave.app.mesh.DjTokenManager
import com.syncwave.app.mesh.HttpAudioSidecarServer
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.util.Constants
import com.syncwave.app.util.SyncWaveNotifier
import java.util.concurrent.Executors

class SyncWaveCoreService : Service() {

    companion object {
        const val ACTION_STOP_SYNC = "com.syncwave.app.ACTION_STOP_SYNC"
    }

    interface LiveCaptureUiListener {
        fun onLiveCaptureStateChanged(isActive: Boolean, sourceLabel: String)
        fun onLiveCaptureBlockedByOsPolicy(durationMs: Long, reason: String) {}
    }

    inner class LocalBinder : Binder() {
        fun getService(): SyncWaveCoreService = this@SyncWaveCoreService
    }

    private val binder = LocalBinder()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var app: SyncWaveApplication
    private lateinit var headsetReceiver: HeadsetStateReceiver
    private lateinit var sourceMonitor: AudioSourceMonitor
    lateinit var localPlayer: LocalPlayerController
        private set

    var liveUiListener: LiveCaptureUiListener? = null
    private var activeLiveStreamId: Int = 1
    private var activeLiveJitterMs: Int = Constants.DEFAULT_JITTER_MS
    private var captureEngine: UniversalCaptureEngine? = null
    private var micEngine: MicCaptureEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val sidecarExecutor = Executors.newSingleThreadExecutor()
    private var httpSidecar: HttpAudioSidecarServer? = null

    @Volatile
    var isHttpSidecarEnabled: Boolean = false
        private set

    @Volatile
    var isInviteServerEnabled: Boolean = false
        private set

    @Volatile
    var isLiveCaptureActive: Boolean = false
        private set

    @Volatile
    var isLivePausedLocally: Boolean = false
        private set

    @Volatile
    var apkProgressListener: ((HttpAudioSidecarServer.ApkDownloadProgress) -> Unit)? = null

    private var currentStatusText = "SyncWave Ready"
    private var isForegroundActive = false

    private val localHeartbeatRunnable = object : Runnable {
        override fun run() {
            if (app.meshManager.isLocalActiveDj() && localPlayer.isPlaying()) {
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                val anchorElapsed = if (app.meshManager.isHost) {
                    nowElapsed
                } else {
                    app.meshManager.clockSync.toAnchorCaptureTime(nowElapsed)
                }
                app.meshManager.broadcastPositionHeartbeat(
                    hostElapsedMs = anchorElapsed,
                    positionMs = localPlayer.currentPositionMs().toLong(),
                    isPlaying = true
                )
                mainHandler.postDelayed(this, Constants.POSITION_HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    fun startLocalHeartbeatLoop() {
        mainHandler.removeCallbacks(localHeartbeatRunnable)
        mainHandler.postDelayed(localHeartbeatRunnable, Constants.POSITION_HEARTBEAT_INTERVAL_MS)
    }

    fun stopLocalHeartbeatLoop() {
        mainHandler.removeCallbacks(localHeartbeatRunnable)
    }

    override fun onCreate() {
        super.onCreate()
        app = application as SyncWaveApplication
        sidecarExecutor.execute {
            runCatching { ApkShareManager.extractBundledApksIfNeeded(applicationContext) }
        }
        localPlayer = LocalPlayerController(this, app.meshManager.clockSync).apply {
            onErrorCallback = { msg ->
                mainHandler.post {
                    android.widget.Toast.makeText(this@SyncWaveCoreService, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }

        headsetReceiver = HeadsetStateReceiver(
            context = this,
            onOutputChanged = { outType, label ->
                app.meshManager.sendOutputUpdate(outType, label)
            },
            onDetailedOutputChanged = { detailed ->
                app.meshManager.setDetailedOutputAndApplyProfile(detailed)
                enforceSilentDiscoPrivacyGain()
            }
        )
        headsetReceiver.register()

        sourceMonitor = AudioSourceMonitor(this, object : AudioSourceMonitor.SourceListener {
            override fun onActiveMediaDetected(active: Boolean) {
                if (!isLiveCaptureActive || app.meshManager.currentTeamCode.isBlank()) return
                if (active) {
                    val label = MediaSessionTrackerService.refreshActiveMediaLabel(this@SyncWaveCoreService)
                    sourceMonitor.currentSourceLabel = label
                    httpSidecar?.sourceLabel = label
                    updateNotification("Syncing: $label")
                    if (captureEngine != null) {
                        app.meshManager.recordLiveSourceHistory(label)
                        app.meshManager.broadcastStreamStart(activeLiveStreamId, activeLiveJitterMs, label)
                        mainHandler.post { liveUiListener?.onLiveCaptureStateChanged(true, label) }
                    }
                }
            }

            override fun onSilenceStandbyEntered() {
                if (!isLiveCaptureActive || app.meshManager.currentTeamCode.isBlank()) return
                updateNotification("Standby • Silence detected")
                app.meshManager.broadcastStreamSilence(sourceMonitor.currentSourceLabel)
                mainHandler.post {
                    liveUiListener?.onLiveCaptureStateChanged(false, "Standby • Silence detected")
                }
            }

            override fun onCaptureBlockedByOsPolicy(durationMs: Long) {
                if (!isLiveCaptureActive || app.meshManager.currentTeamCode.isBlank()) return
                val msg = getString(R.string.capture_blocked_os)
                app.meshManager.recordCaptureBlocked(durationMs)
                updateNotification(msg)
                mainHandler.post {
                    liveUiListener?.onLiveCaptureBlockedByOsPolicy(durationMs, msg)
                    liveUiListener?.onLiveCaptureStateChanged(false, msg)
                }
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine = UniversalCaptureEngine(sourceMonitor, app.meshManager.clockSync)
        }
        micEngine = MicCaptureEngine(app.meshManager.clockSync)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SYNC -> {
                stopAllAndSelf(notifyUi = true)
                return START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_APPROVE_DJ -> {
                app.meshManager.djTokenManager.decidePendingRequest(true, app.meshManager)
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_DJ_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_DECLINE_DJ -> {
                app.meshManager.djTokenManager.decidePendingRequest(false, app.meshManager)
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_DJ_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_APPROVE_PAUSE_ALL -> {
                val reqId = intent.getStringExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID)
                    ?: app.meshManager.pendingPauseAllRequest?.first
                if (!reqId.isNullOrBlank()) {
                    app.meshManager.decidePauseAllRequest(reqId, approved = true)
                }
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_PAUSE_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_DECLINE_PAUSE_ALL -> {
                val reqId = intent.getStringExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID)
                    ?: app.meshManager.pendingPauseAllRequest?.first
                if (!reqId.isNullOrBlank()) {
                    app.meshManager.decidePauseAllRequest(reqId, approved = false)
                }
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_PAUSE_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_APPROVE_JOIN -> {
                val epId = intent.getStringExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID)
                    ?: app.meshManager.pendingJoinRequest?.endpointId
                if (!epId.isNullOrBlank()) {
                    app.meshManager.decidePendingJoin(epId, approved = true)
                }
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_JOIN_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
            SyncWaveNotifier.ACTION_DECLINE_JOIN -> {
                val epId = intent.getStringExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID)
                    ?: app.meshManager.pendingJoinRequest?.endpointId
                if (!epId.isNullOrBlank()) {
                    app.meshManager.decidePendingJoin(epId, approved = false)
                }
                SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_JOIN_REQUEST)
                return if (app.meshManager.currentTeamCode.isNotBlank()) START_STICKY else START_NOT_STICKY
            }
        }
        val code = app.meshManager.currentTeamCode
        if (code.isBlank()) {
            // Do not keep a persistent phantom notification when no room is active
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.cancel(Constants.NOTIF_ID)
            isForegroundActive = false
            return START_NOT_STICKY
        }
        val text = if (currentStatusText.contains("ROOM-$code")) {
            currentStatusText
        } else if (app.meshManager.isHost) {
            "Hosting • ROOM-$code"
        } else {
            "Connected • ROOM-$code"
        }
        promoteForeground(withMediaProjection = false, statusText = text)
        acquireBackgroundLocks()
        return START_STICKY
    }

    fun startMemberLiveListening(jitterMs: Int = Constants.DEFAULT_JITTER_MS) {
        isLivePausedLocally = false
        app.meshManager.activeJitterMs = jitterMs
        promoteForeground(withMediaProjection = false, statusText = "Listening • Room ${app.meshManager.currentTeamCode}")
        acquireBackgroundLocks()
        requestPlaybackAudioFocus()
        app.meshManager.applyCodecToNative()
        NativeAudioBridge.nativeSetZoneRole(app.meshManager.localZoneRole.code)
        NativeAudioBridge.nativeSetSyncParams(
            app.meshManager.clockSync.thetaMs,
            jitterMs,
            app.meshManager.userOffsetMs
        )
        enforceSilentDiscoPrivacyGain()
        NativeAudioBridge.nativeStartPlayback()
    }

    fun pauseLiveListenerOnly() {
        isLivePausedLocally = true
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetGain(0.0f) }
        }
        localPlayer.setVolume(0.0f)
    }

    fun resumeLiveListener() {
        isLivePausedLocally = false
        enforceSilentDiscoPrivacyGain()
    }

    fun stopLiveListener() {
        isLivePausedLocally = true
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetGain(0.0f) }
        }
        localPlayer.setVolume(0.0f)
    }

    fun setLiveBroadcastPaused(paused: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.isBroadcastPaused = paused
        }
        if (paused) {
            micEngine?.isPttPressed = false
        }
    }

    fun isLiveBroadcastPaused(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.isBroadcastPaused == true
        } else false
    }

    fun enforceSilentDiscoPrivacyGain() {
        val muted = isLivePausedLocally || app.meshManager.isPrivacySpeakerMuted()
        val gain = if (muted) 0.0f else 1.0f
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeSetGain(gain) }
        }
        localPlayer.setVolume(gain)
    }

    fun startMicBroadcastAsDj(
        streamId: Int,
        isAnchor: Boolean,
        jitterMs: Int,
        handsFreeDefault: Boolean = false
    ): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val anchorInt = if (isAnchor) {
            0
        } else {
            val anchorAddr = app.meshManager.getAnchorAddress() ?: return false
            val ipInt = NativeAudioBridge.inetToNetworkInt(anchorAddr)
            if (ipInt == 0) return false
            ipInt
        }

        promoteForeground(
            withMediaProjection = false,
            statusText = "Mic Ready • Room ${app.meshManager.currentTeamCode}",
            withMicrophone = true
        )
        acquireBackgroundLocks()
        abandonPlaybackAudioFocus()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.stopCapture()
        }
        sourceMonitor.stop()
        NativeAudioBridge.nativeStopPlayback()
        app.meshManager.applyCodecToNative()

        activeLiveStreamId = streamId
        activeLiveJitterMs = jitterMs
        app.meshManager.activeJitterMs = jitterMs

        val engine = micEngine ?: MicCaptureEngine(app.meshManager.clockSync).also { micEngine = it }
        val ok = engine.start(
            streamId = streamId,
            isAnchor = isAnchor,
            relayAnchorIpv4NetOrder = anchorInt,
            handsFreeDefault = handsFreeDefault,
            onVoiceActivityChanged = { active ->
                val label = if (active) getString(R.string.mic_ptt_active) else getString(R.string.mic_source_label)
                mainHandler.post {
                    updateNotification(label)
                    liveUiListener?.onLiveCaptureStateChanged(active, label)
                }
            }
        )
        if (!ok) {
            rollbackFailedLiveCapture()
        } else {
            isLiveCaptureActive = true
        }
        return ok
    }

    fun setMicPttPressed(pressed: Boolean) {
        micEngine?.isPttPressed = pressed
    }

    fun setMicHandsFree(enabled: Boolean) {
        micEngine?.isHandsFreeVad = enabled
    }

    fun isMicHandsFree(): Boolean = micEngine?.isHandsFreeVad == true
    fun isMicTransmitting(): Boolean = micEngine?.isTransmittingVoice == true

    fun startLiveCaptureAsDj(
        resultCode: Int,
        projectionData: Intent,
        streamId: Int,
        isAnchor: Boolean,
        jitterMs: Int
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false

        // Validate anchor address before promoting MEDIA_PROJECTION foreground type (DEF-14)
        val anchorInt = if (isAnchor) {
            0
        } else {
            val anchorAddr = app.meshManager.getAnchorAddress() ?: return false
            val ipInt = NativeAudioBridge.inetToNetworkInt(anchorAddr)
            if (ipInt == 0) return false
            ipInt
        }

        // Android 14+ mandatory ordering: promote FGS with MEDIA_PROJECTION BEFORE getMediaProjection()
        promoteForeground(
            withMediaProjection = true,
            statusText = "Sharing Audio • Room ${app.meshManager.currentTeamCode}"
        )
        acquireBackgroundLocks()
        micEngine?.stop()
        app.meshManager.applyCodecToNative()

        // Host Live Capture MUST NOT steal AudioFocus (TRD-BG-03); stop local Oboe playback while broadcasting
        abandonPlaybackAudioFocus()
        NativeAudioBridge.nativeStopPlayback()

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(resultCode, projectionData)
        if (projection == null) {
            rollbackFailedLiveCapture()
            return false
        }

        sourceMonitor.start()
        activeLiveStreamId = streamId
        activeLiveJitterMs = jitterMs
        app.meshManager.activeJitterMs = jitterMs

        val started = captureEngine?.startCapture(
            projection = projection,
            streamId = streamId,
            isAnchor = isAnchor,
            relayAnchorIpv4NetOrder = anchorInt,
            onStreamResumed = {
                val srcLabel = MediaSessionTrackerService.refreshActiveMediaLabel(this)
                sourceMonitor.currentSourceLabel = srcLabel
                httpSidecar?.roomCode = app.meshManager.currentTeamCode
                httpSidecar?.sourceLabel = srcLabel
                app.meshManager.broadcastStreamStart(streamId, jitterMs, srcLabel)
                mainHandler.post {
                    updateNotification("Syncing: $srcLabel")
                    liveUiListener?.onLiveCaptureStateChanged(true, srcLabel)
                }
            },
            onStreamSilenced = {
                app.meshManager.broadcastStreamSilence(sourceMonitor.currentSourceLabel)
                mainHandler.post {
                    updateNotification("Standby • Silence detected")
                    liveUiListener?.onLiveCaptureStateChanged(false, "Standby • Silence detected")
                }
            },
            onPcmFrame = { pcmBytes, len ->
                httpSidecar?.pushPcmFrame(pcmBytes, len)
            }
        ) == true

        if (!started) {
            runCatching { projection.stop() }
            rollbackFailedLiveCapture()
        } else {
            isLiveCaptureActive = true
        }
        return started
    }

    private fun rollbackFailedLiveCapture() {
        sourceMonitor.stop()
        val code = app.meshManager.currentTeamCode
        val fallbackLabel = if (code.isNotBlank()) "Hosting • ROOM-$code" else "SyncWave Ready"
        promoteForeground(withMediaProjection = false, statusText = fallbackLabel)
    }

    fun setHttpSidecarEnabled(enabled: Boolean, onResult: ((Boolean) -> Unit)? = null) {
        isHttpSidecarEnabled = enabled
        syncHttpServerState {
            onResult?.invoke(isHttpSidecarEnabled)
        }
    }

    fun setInviteReferralMetadata(referrerId: String, referrerName: String, token: String) {
        httpSidecar?.apply {
            this.referrerId = referrerId
            this.referrerName = referrerName
            this.referralToken = token
        }
    }

    fun setInviteApkServerEnabled(
        enabled: Boolean,
        referrerId: String = "",
        referrerName: String = "",
        referralToken: String = "",
        onResult: ((Boolean) -> Unit)? = null
    ) {
        isInviteServerEnabled = enabled
        syncHttpServerState(referrerId, referrerName, referralToken) {
            onResult?.invoke(isInviteServerEnabled)
        }
    }

    private fun syncHttpServerState(
        referrerId: String = "",
        referrerName: String = "",
        referralToken: String = "",
        onDone: (() -> Unit)? = null
    ) {
        val wantAudio = isHttpSidecarEnabled
        val wantInvite = isInviteServerEnabled
        sidecarExecutor.execute {
            if (!wantAudio && !wantInvite) {
                httpSidecar?.stop()
                mainHandler.post { onDone?.invoke() }
                return@execute
            }
            val server = httpSidecar ?: HttpAudioSidecarServer(Constants.HTTP_SIDECAR_PORT).also {
                httpSidecar = it
            }
            server.roomCode = app.meshManager.currentTeamCode
            server.sourceLabel = sourceMonitor.currentSourceLabel
            server.hostJoinIp = RoomQrCodec.getLocalIpv4Addresses().firstOrNull().orEmpty()
            if (referrerId.isNotBlank()) server.referrerId = referrerId
            if (referrerName.isNotBlank()) server.referrerName = referrerName
            if (referralToken.isNotBlank()) server.referralToken = referralToken
            server.audioStreamEnabled = wantAudio
            server.apkShareEnabled = true
            server.apkProvider = { abi, ua ->
                ApkShareManager.resolveApkCandidate(applicationContext, abi, ua)
            }
            server.onApkDownloadProgress = { prog ->
                mainHandler.post { apkProgressListener?.invoke(prog) }
            }
            // Pre-warm APK SHA-256 digest on background executor so opening the dialog is instant
            runCatching { ApkShareManager.resolveApkCandidate(applicationContext) }
            val started = server.start()
            if (!started) {
                isHttpSidecarEnabled = false
                isInviteServerEnabled = false
            }
            mainHandler.post { onDone?.invoke() }
        }
    }

    fun httpSidecarBrowserUrl(): String? {
        if (!isHttpSidecarEnabled) return null
        val ip = RoomQrCodec.getLocalIpv4Addresses().firstOrNull() ?: return null
        val port = httpSidecar?.boundPort?.takeIf { it > 0 } ?: Constants.HTTP_SIDECAR_PORT
        return "http://$ip:$port/"
    }

    fun inviteFriendUrl(): String? {
        if (!isInviteServerEnabled && !isHttpSidecarEnabled) return null
        val ip = RoomQrCodec.getLocalIpv4Addresses().firstOrNull() ?: return null
        val port = httpSidecar?.boundPort?.takeIf { it > 0 } ?: Constants.HTTP_SIDECAR_PORT
        return RoomQrCodec.encodeInviteUrl(ip, port)
    }

    fun latestApkDownloadProgress(): HttpAudioSidecarServer.ApkDownloadProgress? {
        return httpSidecar?.snapshotDownloadProgress()
    }

    fun latestLivePeakRms(): Int {
        val captured = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.latestCapturedPeakRms ?: 0
        } else 0
        val micPeak = micEngine?.latestPeakRms ?: 0
        val socketPeak = runCatching { NativeAudioBridge.nativeGetLatestPeakRms() }.getOrDefault(0)
        return maxOf(captured, micPeak, socketPeak)
    }

    fun stopLocalPlaybackOnly() {
        stopLocalHeartbeatLoop()
        localPlayer.releasePlayer()
    }

    fun stopListeningBeforeDjBroadcast() {
        stopLocalPlaybackOnly()
        abandonPlaybackAudioFocus()
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeStopPlayback() }
        }
        syncRoomNotification()
    }

    fun pauseForReconnect(statusText: String) {
        stopLocalHeartbeatLoop()
        localPlayer.releasePlayer()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.stopCapture()
        }
        micEngine?.stop()
        sourceMonitor.stop()
        abandonPlaybackAudioFocus()
        if (NativeAudioBridge.isLoaded) {
            runCatching { NativeAudioBridge.nativeStopPlayback() }
        }
        updateNotification(statusText)
    }

    fun stopLiveCaptureOnly() {
        isLiveCaptureActive = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.stopCapture()
        }
        micEngine?.stop()
        sourceMonitor.stop()
        if (app.meshManager.currentTeamCode.isNotBlank()) {
            promoteForeground(withMediaProjection = false, statusText = "Listening • ROOM-${app.meshManager.currentTeamCode}")
        } else {
            syncRoomNotification()
        }
    }

    fun syncRoomNotification() {
        val code = app.meshManager.currentTeamCode
        if (code.isBlank()) {
            currentStatusText = "SyncWave Ready"
            sourceMonitor.currentSourceLabel = "Standby"
            if (isForegroundActive) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                isForegroundActive = false
            }
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.cancel(Constants.NOTIF_ID)
            return
        }
        val label = if (app.meshManager.isHost) {
            "Hosting • Room $code"
        } else {
            "Listening • Room $code"
        }
        if (isForegroundActive) {
            updateNotification(label)
        } else {
            promoteForeground(withMediaProjection = false, statusText = label)
        }
    }

    fun stopAllAndSelf(notifyUi: Boolean = false) {
        isLiveCaptureActive = false
        isLivePausedLocally = false
        stopLocalHeartbeatLoop()
        isInviteServerEnabled = false
        setHttpSidecarEnabled(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            captureEngine?.stopCapture()
        }
        micEngine?.stop()
        sourceMonitor.stop()
        sourceMonitor.currentSourceLabel = "Standby"
        localPlayer.releasePlayer()
        abandonPlaybackAudioFocus()
        releaseBackgroundLocks()
        app.meshManager.stopSession(broadcastEnd = true)
        currentStatusText = "SyncWave Ready"
        isForegroundActive = false
        mainHandler.removeCallbacksAndMessages(null)
        if (notifyUi) {
            mainHandler.post { app.meshManager.listener?.onSessionEnded("USER_STOPPED") }
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.cancel(Constants.NOTIF_ID)
        stopSelf()
    }

    private fun promoteForeground(
        withMediaProjection: Boolean,
        statusText: String,
        withMicrophone: Boolean = false
    ) {
        currentStatusText = statusText
        val notif = buildNotification(statusText)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (withMediaProjection) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                }
                if (withMicrophone &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                ) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(Constants.NOTIF_ID, notif, fgsType)
            } else {
                startForeground(Constants.NOTIF_ID, notif)
            }
            isForegroundActive = true
        }
    }

    private fun updateNotification(statusText: String) {
        currentStatusText = statusText
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.notify(Constants.NOTIF_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainShellActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, SyncWaveCoreService::class.java).apply { action = ACTION_STOP_SYNC },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val code = app.meshManager.currentTeamCode
        val title = if (code.isNotBlank()) {
            "${getString(R.string.app_name)} • ROOM-$code"
        } else {
            getString(R.string.app_name)
        }
        return NotificationCompat.Builder(this, Constants.NOTIF_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_nav_studio)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop Sync", stopIntent)
            .build()
    }

    private fun acquireBackgroundLocks() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SyncWave::CoreWakeLock").apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L) // 2h safety cap
            }
        }
        if (wifiLock?.isHeld != true) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(mode, "SyncWave::WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseBackgroundLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    private fun requestPlaybackAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        NativeAudioBridge.nativeSetGain(0.2f)
                        localPlayer.setVolume(0.2f)
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        val g = if (app.meshManager.isPrivacySpeakerMuted()) 0.0f else 1.0f
                        NativeAudioBridge.nativeSetGain(g)
                        localPlayer.setVolume(g)
                    }
                }
            }
            .build()
        audioFocusRequest = req
        am.requestAudioFocus(req)
    }

    private fun abandonPlaybackAudioFocus() {
        val req = audioFocusRequest ?: return
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.abandonAudioFocusRequest(req)
        audioFocusRequest = null
    }

    override fun onDestroy() {
        stopLocalHeartbeatLoop()
        httpSidecar?.stop()
        sidecarExecutor.shutdownNow()
        headsetReceiver.unregister()
        sourceMonitor.stop()
        localPlayer.destroy()
        releaseBackgroundLocks()
        super.onDestroy()
    }
}
