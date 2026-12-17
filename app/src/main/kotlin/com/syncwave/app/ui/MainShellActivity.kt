package com.syncwave.app.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.MediaMetadataRetriever
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.audio.WaveformExtractor
import com.syncwave.app.databinding.ActivityMainShellBinding
import com.syncwave.app.mesh.DjTokenManager
import com.syncwave.app.mesh.PendingDjRequest
import com.syncwave.app.mesh.PendingJoinRequest
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import com.syncwave.app.util.RadioCheckHelper
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

class MainShellActivity : AppCompatActivity(), SyncWaveMeshManager.MeshEventListener {

    private lateinit var binding: ActivityMainShellBinding
    lateinit var app: SyncWaveApplication
        private set

    var coreService: SyncWaveCoreService? = null
        private set
    private var serviceBound = false
    private val bgExecutor = Executors.newFixedThreadPool(2)

    // Shared reactive UI state observed by active fragments (strictly real state, zero fake placeholders)
    var latestPeers: List<PeerDevice> = emptyList()
        private set
    var pendingDjRequest: PendingDjRequest? = null
        private set
    var pendingJoinRequest: PendingJoinRequest? = null
        private set
    var activeDjLabel: String = ""
        private set
    var activeSourceLabel: String = ""
        private set
    var activeTrackTitle: String = ""
        private set
    var hasSelectedAudio: Boolean = false
        private set
    var currentShareMode: ShareMode = ShareMode.LOCAL_FILE
        private set
    var currentBufferPct: Int = 0
        private set

    private val homeFragment = HomeFragment()
    private val teamFragment = TeamFragment()
    private val studioFragment = StudioFragment()
    private val profileFragment = ProfileFragment()
    private var activeTabId = R.id.nav_home
    private var updatingNavSelection = false

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val localBinder = service as? SyncWaveCoreService.LocalBinder ?: return
            val bound = localBinder.getService()
            coreService = bound
            serviceBound = true
            bound.liveUiListener = object : SyncWaveCoreService.LiveCaptureUiListener {
                override fun onLiveCaptureStateChanged(isActive: Boolean, sourceLabel: String) {
                    if (currentShareMode != ShareMode.LIVE_ANY_APP) return
                    activeSourceLabel = sourceLabel
                    if (isActive) {
                        activeTrackTitle = sourceLabel
                    }
                    refreshVisibleFragment()
                }
            }
            if (app.meshManager.currentTeamCode.isNotEmpty()) {
                bound.syncRoomNotification()
            }
            if (!app.meshManager.isHost && app.meshManager.currentTeamCode.isNotEmpty()) {
                val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                    .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
                bound.startMemberLiveListening(jitter)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            coreService?.liveUiListener = null
            serviceBound = false
            coreService = null
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            val jitter = prefs.getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
            val streamId = app.meshManager.djTokenManager.activeStreamId
            val ok = coreService?.startLiveCaptureAsDj(
                resultCode = res.resultCode,
                projectionData = res.data!!,
                streamId = streamId,
                isAnchor = app.meshManager.isHost,
                jitterMs = jitter
            ) == true
            if (ok) {
                currentShareMode = ShareMode.LIVE_ANY_APP
                hasSelectedAudio = true
                activeDjLabel = if (app.meshManager.isHost) "You (Host)" else getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE).getString(Constants.PREF_USER_NAME, "DJ").orEmpty()
                activeSourceLabel = "Live Any-App Audio"
                activeTrackTitle = "System Audio (Live)"
                app.meshManager.broadcastStreamStart(streamId, jitter, activeSourceLabel)
                switchTab(R.id.nav_studio)
            } else {
                Toast.makeText(this, "Failed to start Live Audio Capture", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Screen/Audio capture consent cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            handlePickedAudioFile(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainShellBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as SyncWaveApplication
        app.meshManager.listener = this

        startAndBindCoreService()

        binding.bottomNav.setOnItemSelectedListener { item ->
            if (!updatingNavSelection) {
                switchTab(item.itemId, updateNav = false)
            }
            true
        }

        val initialTab = when (intent.getStringExtra("tab")) {
            "TEAM" -> R.id.nav_team
            "STUDIO" -> R.id.nav_studio
            "PROFILE" -> R.id.nav_profile
            else -> R.id.nav_home
        }
        switchTab(initialTab, updateNav = true)

        when (intent.getStringExtra("action")) {
            "HOST_ROOM" -> startHostSession()
            "LIVE_HOST" -> startLiveAnyAppHost()
            "PICK_TRACK" -> launchAudioPicker()
        }
        handleOpenSavedRoomIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenSavedRoomIntent(intent)
    }

    private fun handleOpenSavedRoomIntent(intent: Intent?) {
        val roomId = intent?.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID) ?: return
        val role = intent.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
        intent.removeExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID)
        openSavedRoom(roomId, role)
    }

    fun switchTab(menuItemId: Int, updateNav: Boolean = true) {
        activeTabId = menuItemId
        if (updateNav && binding.bottomNav.selectedItemId != menuItemId) {
            updatingNavSelection = true
            binding.bottomNav.selectedItemId = menuItemId
            updatingNavSelection = false
        }
        val target: Fragment = when (menuItemId) {
            R.id.nav_team -> teamFragment
            R.id.nav_studio -> studioFragment
            R.id.nav_profile -> profileFragment
            else -> homeFragment
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, target)
            .commitAllowingStateLoss()
    }

    fun startHostSession(): Boolean {
        val radios = RadioCheckHelper.checkRadios(this)
        if (!radios.isLocalMeshReady) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Wi-Fi or Hotspot",
                message = "Turn on Wi-Fi, connect to a router, or enable Mobile Hotspot to host a SyncWave room.",
                positiveLabel = "Open Settings",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
            return false
        }
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        app.meshManager.djTokenManager.requireHostApproval =
            prefs.getBoolean(Constants.PREF_REQUIRE_DJ_APPROVAL, true)
        val savedMode = runCatching {
            RoomAdmissionMode.valueOf(
                prefs.getString(Constants.PREF_ROOM_ADMISSION_MODE, RoomAdmissionMode.ASK_HOST.name)
                    ?: RoomAdmissionMode.ASK_HOST.name
            )
        }.getOrDefault(RoomAdmissionMode.ASK_HOST)
        app.meshManager.updateAdmissionMode(savedMode)

        val code = app.meshManager.generateTeamCode()
        activeDjLabel = "You (Host)"
        app.meshManager.startHosting(code)
        coreService?.syncRoomNotification()
        switchTab(R.id.nav_team)
        Toast.makeText(this, "Hosting ROOM-$code", Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * Opens a saved log entry directly inside the Room section and connects/hosts that exact room ID.
     */
    fun openSavedRoom(teamId: String, role: String): Boolean {
        if (!Constants.TEAM_CODE_REGEX.matches(teamId)) return false
        val currentCode = app.meshManager.currentTeamCode
        if (currentCode == teamId) {
            switchTab(R.id.nav_team)
            Toast.makeText(this, "Opened active ROOM-$teamId", Toast.LENGTH_SHORT).show()
            return true
        }

        val radios = RadioCheckHelper.checkRadios(this)
        if (!radios.isLocalMeshReady) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Wi-Fi or Hotspot",
                message = "Turn on Wi-Fi or Mobile Hotspot to connect to ROOM-$teamId.",
                positiveLabel = "Open Settings",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
            return false
        }

        if (currentCode.isNotBlank() || hasSelectedAudio) {
            coreService?.stopAllAndSelf(notifyUi = false)
                ?: app.meshManager.stopSession(broadcastEnd = true)
            clearSessionUiState()
        }

        if (role.equals("MEMBER", ignoreCase = true)) {
            app.meshManager.startJoining(teamId)
            coreService?.syncRoomNotification()
            switchTab(R.id.nav_team)
            Toast.makeText(this, "Connecting to ROOM-$teamId…", Toast.LENGTH_SHORT).show()
        } else {
            val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            app.meshManager.djTokenManager.requireHostApproval =
                prefs.getBoolean(Constants.PREF_REQUIRE_DJ_APPROVAL, true)
            activeDjLabel = "You (Host)"
            app.meshManager.startHosting(teamCode = teamId, reuseExistingSession = true)
            coreService?.syncRoomNotification()
            switchTab(R.id.nav_team)
            Toast.makeText(this, "Hosting ROOM-$teamId", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    fun startLiveAnyAppHost() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Universal Live Capture requires Android 10+", Toast.LENGTH_LONG).show()
            return
        }
        if (!app.meshManager.isHost && app.meshManager.currentTeamCode.isEmpty()) {
            if (!startHostSession()) return
        }
        promptBatteryExemptionIfNeeded()
        runCatching {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
        }.onFailure {
            Toast.makeText(this, "Unable to open audio capture prompt", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchAudioPicker() {
        if (!app.meshManager.isHost && app.meshManager.currentTeamCode.isEmpty()) {
            if (!startHostSession()) return
        }
        runCatching {
            audioPickerLauncher.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/*"))
        }.onFailure {
            Toast.makeText(this, "Unable to open audio file picker", Toast.LENGTH_SHORT).show()
        }
    }

    fun triggerLocalPlay() {
        if (app.meshManager.isHost) {
            val targetTime = SystemClock.elapsedRealtime() + Constants.PLAY_LEAD_TIME_MS
            val pos = coreService?.localPlayer?.currentPositionMs()?.toLong() ?: 0L
            app.meshManager.broadcastPlaybackCommand("PLAY", targetTime, pos)
            coreService?.localPlayer?.executeSyncedCommand("PLAY", targetTime, pos, isHost = true)
            coreService?.startLocalHeartbeatLoop()
        }
    }

    fun triggerLocalPause() {
        if (app.meshManager.isHost) {
            val targetTime = SystemClock.elapsedRealtime() + Constants.CONTROL_LEAD_TIME_MS
            val pos = coreService?.localPlayer?.currentPositionMs()?.toLong() ?: 0L
            app.meshManager.broadcastPlaybackCommand("PAUSE", targetTime, pos)
            coreService?.localPlayer?.executeSyncedCommand("PAUSE", targetTime, pos, isHost = true)
            coreService?.stopLocalHeartbeatLoop()
        }
    }

    fun triggerLocalSeek(posMs: Long) {
        if (app.meshManager.isHost) {
            val targetTime = SystemClock.elapsedRealtime() + Constants.SEEK_LEAD_TIME_MS
            app.meshManager.broadcastPlaybackCommand("SEEK", targetTime, posMs)
            coreService?.localPlayer?.executeSyncedCommand("SEEK", targetTime, posMs, isHost = true)
        }
    }

    fun endCurrentSession() {
        coreService?.stopAllAndSelf(notifyUi = false)
            ?: app.meshManager.stopSession(broadcastEnd = true)
        clearSessionUiState()
        refreshVisibleFragment()
        switchTab(R.id.nav_home)
    }

    fun endActiveSessionKeepingTab() {
        coreService?.stopAllAndSelf(notifyUi = false)
            ?: app.meshManager.stopSession(broadcastEnd = true)
        clearSessionUiState()
        refreshVisibleFragment()
    }

    private fun pendingPeersReset() {
        pendingJoinRequest = null
    }

    fun clearPendingJoinRequest() {
        pendingJoinRequest = null
        refreshVisibleFragment()
    }

    private fun clearSessionUiState() {
        latestPeers = emptyList()
        pendingDjRequest = null
        pendingJoinRequest = null
        activeDjLabel = ""
        activeSourceLabel = ""
        activeTrackTitle = ""
        pendingPeersReset()
        hasSelectedAudio = false
        currentBufferPct = 0
        app.meshManager.userOffsetMs = 0
        studioFragment.clearAudioVisuals()
        runCatching {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm?.cancel(Constants.NOTIF_ID)
        }
    }

    private fun handlePickedAudioFile(uri: Uri) {
        bgExecutor.execute {
            var displayName = "Track.mp3"
            var fileSize = 0L
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (nameIdx >= 0) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0) fileSize = c.getLong(sizeIdx)
                }
            }
            if (fileSize < Constants.MIN_TRACK_BYTES || fileSize > Constants.MAX_TRACK_BYTES) {
                runOnUiThread {
                    Toast.makeText(this, "Track must be between 1 KB and 100 MB", Toast.LENGTH_LONG).show()
                }
                return@execute
            }

            val mmr = MediaMetadataRetriever()
            var title = displayName
            var artist = "Unknown Artist"
            var durationMs = 0L
            try {
                mmr.setDataSource(this, uri)
                title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: displayName
                artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown Artist"
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
            } finally {
                mmr.release()
            }

            val sha = contentResolver.openInputStream(uri)?.use { HashUtils.sha256Hex(it) }.orEmpty()
            val mime = contentResolver.getType(uri) ?: "audio/mpeg"
            val meta = TrackMetadata(
                trackUuid = UUID.randomUUID().toString(),
                fileName = displayName,
                title = title,
                artist = artist,
                mimeType = mime,
                fileSize = fileSize,
                durationMs = durationMs,
                sha256 = sha
            )

            val peaks = WaveformExtractor.extractPeaks(this, uri)
            runOnUiThread {
                currentShareMode = ShareMode.LOCAL_FILE
                hasSelectedAudio = true
                activeDjLabel = if (app.meshManager.isHost) "You (Host)" else activeDjLabel
                activeTrackTitle = title
                activeSourceLabel = "Local Track"
                currentBufferPct = 100
                coreService?.localPlayer?.prepareFromUri(uri)
                studioFragment.updateStaticWaveform(peaks)
                app.meshManager.broadcastLocalTrack(uri, meta)
                if (fileSize > Constants.ADVISORY_TRACK_BYTES) {
                    Toast.makeText(this, "Large file (>25 MB): transfer may take longer", Toast.LENGTH_SHORT).show()
                }
                refreshVisibleFragment()
            }
        }
    }

    private fun startAndBindCoreService() {
        val intent = Intent(this, SyncWaveCoreService::class.java)
        runCatching { ContextCompat.startForegroundService(this, intent) }
        runCatching { bindService(intent, serviceConn, Context.BIND_AUTO_CREATE) }
    }

    private fun promptBatteryExemptionIfNeeded() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            WaveyDialogs.showAction(
                context = this,
                title = "Background Streaming Reliability",
                message = "Allow unrestricted background battery so Android does not pause Wi-Fi audio when screen turns off.",
                positiveLabel = "Allow",
                negativeLabel = "Later"
            ) {
                runCatching {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:$packageName")
                        }
                    )
                }
            }
        }
    }

    private fun refreshVisibleFragment() {
        (supportFragmentManager.findFragmentById(R.id.fragmentContainer) as? RefreshableTab)?.refreshUi()
    }

    override fun onPeersUpdated(peers: List<PeerDevice>) {
        latestPeers = peers
        refreshVisibleFragment()
    }

    override fun onActiveDjUpdated(djId: String, streamId: Int) {
        activeDjLabel = if (djId == DjTokenManager.ANCHOR_ID) "Host" else djId
        if (app.meshManager.isHost && djId != DjTokenManager.ANCHOR_ID) {
            coreService?.stopLiveCaptureOnly()
            val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
            coreService?.startMemberLiveListening(jitter)
        }
        refreshVisibleFragment()
    }

    override fun onDjApprovalPrompt(request: PendingDjRequest) {
        pendingDjRequest = request
        refreshVisibleFragment()
    }

    override fun onJoinApprovalPrompt(request: PendingJoinRequest) {
        pendingJoinRequest = request
        Toast.makeText(this, getString(R.string.join_request_fmt, request.deviceName), Toast.LENGTH_SHORT).show()
        refreshVisibleFragment()
    }

    override fun onDjDecisionReceived(approved: Boolean, reason: String) {
        if (approved && !app.meshManager.isHost) {
            Toast.makeText(this, "DJ Approved! Select Live Capture or Track", Toast.LENGTH_SHORT).show()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
            }
        } else if (!approved) {
            Toast.makeText(this, "DJ Request $reason", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onTrackMetadataReceived(meta: TrackMetadata) {
        currentShareMode = ShareMode.LOCAL_FILE
        hasSelectedAudio = true
        activeTrackTitle = meta.title
        activeSourceLabel = "Local Track"
        refreshVisibleFragment()
    }

    override fun onTrackReadyForPlayback(meta: TrackMetadata, localFile: File) {
        currentBufferPct = 100
        hasSelectedAudio = true
        coreService?.localPlayer?.prepareFromFile(localFile)
        val peaks = WaveformExtractor.extractPeaks(this, Uri.fromFile(localFile))
        studioFragment.updateStaticWaveform(peaks)
        refreshVisibleFragment()
    }

    override fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long) {
        coreService?.localPlayer?.executeSyncedCommand(command, targetTimeAnchorMs, positionMs, isHost = false)
        switchTab(R.id.nav_studio)
    }

    override fun onPositionHeartbeatReceived(hostElapsedMs: Long, positionMs: Long, isPlaying: Boolean) {
        coreService?.localPlayer?.onHostPositionHeartbeat(hostElapsedMs, positionMs, isPlaying)
    }

    override fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String) {
        currentShareMode = ShareMode.LIVE_ANY_APP
        hasSelectedAudio = true
        activeDjLabel = if (djId == DjTokenManager.ANCHOR_ID) "Host" else djId
        activeSourceLabel = sourceApp
        activeTrackTitle = sourceApp
        coreService?.startMemberLiveListening(jitterMs)
        refreshVisibleFragment()
    }

    override fun onStreamSilence(sourceApp: String) {
        activeSourceLabel = "Standby ($sourceApp)"
        refreshVisibleFragment()
    }

    override fun onSessionEnded(reason: String) {
        Toast.makeText(this, "Session ended ($reason)", Toast.LENGTH_SHORT).show()
        clearSessionUiState()
        refreshVisibleFragment()
        switchTab(R.id.nav_home)
    }

    override fun onDiscoveryTimedOut() {
        Toast.makeText(this, getString(R.string.team_not_found_retry), Toast.LENGTH_SHORT).show()
    }

    override fun onError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onRoomQrUpdated(qrPayload: String) {
        refreshVisibleFragment()
    }

    override fun onDestroy() {
        if (serviceBound) {
            unbindService(serviceConn)
            serviceBound = false
        }
        bgExecutor.shutdownNow()
        super.onDestroy()
    }
}

interface RefreshableTab {
    fun refreshUi()
}
