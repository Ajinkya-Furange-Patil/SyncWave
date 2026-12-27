package com.syncwave.app.ui

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.audio.WaveformExtractor
import com.syncwave.app.data.SessionDao
import com.syncwave.app.databinding.ActivityMainShellBinding
import com.syncwave.app.mesh.DjTokenManager
import com.syncwave.app.mesh.PendingDjRequest
import com.syncwave.app.mesh.PendingJoinRequest
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.model.DetailedOutputType
import com.syncwave.app.model.DeviceAudioProfile
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.ShareMode
import com.syncwave.app.model.SpatialZoneRole
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.sync.AcousticCalibrationEngine
import com.syncwave.app.sync.CalibrationOutcome
import com.syncwave.app.sync.NetworkStabilitySnapshot
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.AppUpdateChecker
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import com.syncwave.app.util.OemBatteryHelper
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
    var pendingPauseAllRequest: Pair<String, String>? = null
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
    var isCaptureBlocked: Boolean = false
        private set
    var captureBlockedDurationMs: Long = 0L
        private set
    var isReconnecting: Boolean = false
        private set
    var reconnectingAttempt: Int = 0
        private set
    var reconnectingMaxAttempts: Int = Constants.AUTO_REJOIN_MAX_ATTEMPTS
        private set
    var reconnectingMessage: String = ""
        private set
    var currentBufferPct: Int = 0
        private set

    private val homeFragment = HomeFragment()
    private val teamFragment = TeamFragment()
    private val studioFragment = StudioFragment()
    private val profileFragment = ProfileFragment()
    private var activeTabId = R.id.nav_home
    private var updatingNavSelection = false
    private var djUseAssignedStreamOnNextCapture = false
    private var lastHandledDjKey: String = ""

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
                        isCaptureBlocked = false
                        captureBlockedDurationMs = 0L
                        activeTrackTitle = sourceLabel
                    }
                    refreshVisibleFragment()
                }

                override fun onLiveCaptureBlockedByOsPolicy(durationMs: Long, reason: String) {
                    if (currentShareMode != ShareMode.LIVE_ANY_APP) return
                    isCaptureBlocked = true
                    captureBlockedDurationMs = durationMs
                    activeSourceLabel = reason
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
        val useAssigned = djUseAssignedStreamOnNextCapture
        djUseAssignedStreamOnNextCapture = false
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            val jitter = prefs.getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
            val streamId = if (useAssigned) {
                app.meshManager.djTokenManager.activeStreamId
            } else {
                app.meshManager.nextStreamIdForRestart()
            }
            coreService?.stopLocalPlaybackOnly()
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
                activeDjLabel = app.meshManager.currentDjDisplayLabel()
                activeSourceLabel = "Live App Sound"
                activeTrackTitle = "Playing App Sound"
                app.meshManager.broadcastStreamStart(streamId, jitter, activeSourceLabel)
                switchTab(R.id.nav_studio)
            } else {
                WaveyDialogs.showToast(this, "Could not start app sound sharing")
                if (!app.meshManager.isHost && app.meshManager.isLocalActiveDj()) {
                    yieldDjControlToHost()
                }
            }
        } else {
            WaveyDialogs.showToast(this, "App sound permission cancelled")
            if (!app.meshManager.isHost && app.meshManager.isLocalActiveDj()) {
                yieldDjControlToHost()
            }
        }
    }

    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            handlePickedAudioFile(uri)
        }
    }

    private var micUseAssignedStreamOnGrant = false
    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val assigned = micUseAssignedStreamOnGrant
        micUseAssignedStreamOnGrant = false
        if (granted) {
            startPassTheMicHost(useAssignedStream = assigned)
        } else {
            WaveyDialogs.showToast(this, "Microphone permission is needed for Pass the Mic")
            if (!app.meshManager.isHost && app.meshManager.isLocalActiveDj()) {
                yieldDjControlToHost()
            }
        }
    }

    private var pendingCalibrationTargetAnchorMs: Long? = null
    private var pendingCalibrationSelfPlay: Boolean = true
    private var pendingCalibrationCallback: ((CalibrationOutcome) -> Unit)? = null
    private val calibrationMicLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val cb = pendingCalibrationCallback
        pendingCalibrationCallback = null
        if (granted) {
            runAcousticCalibrationCapture(
                targetAnchorMs = pendingCalibrationTargetAnchorMs,
                selfPlay = pendingCalibrationSelfPlay,
                onOutcome = cb
            )
        } else {
            val blocked = CalibrationOutcome(
                success = false,
                measuredOffsetMs = 0,
                confidenceRatio = 0f,
                waveformEnvelope = FloatArray(48),
                message = "Microphone permission required to hear the calibration pulse"
            )
            cb?.invoke(blocked) ?: WaveyDialogs.showToast(this, blocked.message)
        }
    }

    private val roomHistoryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (data?.getBooleanExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, false) == true) {
            endActiveSessionKeepingTab()
        }
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val teamId = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID).orEmpty()
            val role = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
            if (teamId.isNotBlank()) {
                openSavedRoom(teamId, role)
                return@registerForActivityResult
            }
        }
        refreshVisibleFragment()
    }

    private var profilePhotoCallback: ((Boolean) -> Unit)? = null
    private var activeAvatarCropDialog: android.app.Dialog? = null
    private var activeUpdatePromptDialog: android.app.Dialog? = null
    private var hasShownStartupUpdatePrompt: Boolean = false
    private val profilePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val cb = profilePhotoCallback
        profilePhotoCallback = null
        if (uri == null) return@registerForActivityResult
        bgExecutor.execute {
            val bitmap = ProfileAvatarHelper.decodeGalleryBitmap(this, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
                    return@runOnUiThread
                }
                if (bitmap == null) {
                    cb?.invoke(false)
                    return@runOnUiThread
                }
                activeAvatarCropDialog?.dismiss()
                activeAvatarCropDialog = WaveyDialogs.showAvatarCropDialog(
                    context = this,
                    sourceBitmap = bitmap,
                    onSave = { cropped ->
                        bgExecutor.execute {
                            val saved = ProfileAvatarHelper.saveBitmap(this, cropped)
                            if (!cropped.isRecycled) cropped.recycle()
                            if (!bitmap.isRecycled) bitmap.recycle()
                            runOnUiThread {
                                activeAvatarCropDialog = null
                                cb?.invoke(saved)
                            }
                        }
                    },
                    onCancel = {
                        activeAvatarCropDialog = null
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                )
            }
        }
    }

    fun launchSavedLogs() {
        roomHistoryLauncher.launch(Intent(this, SavedLogsActivity::class.java))
    }

    fun launchSetup() {
        roomHistoryLauncher.launch(Intent(this, SetupActivity::class.java))
    }

    fun launchProfilePhotoPicker(onPicked: (Boolean) -> Unit) {
        profilePhotoCallback = onPicked
        runCatching {
            profilePhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            profilePhotoCallback = null
            WaveyDialogs.showToast(this, "Photo picker unavailable")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainShellBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as SyncWaveApplication
        app.meshManager.listener = this
        syncStateFromMeshManager()

        startAndBindCoreService()

        binding.bottomNav.setOnItemSelectedListener { item ->
            if (!updatingNavSelection) {
                switchTab(item.itemId, updateNav = false)
            }
            true
        }

        val defaultTab = tabIdFromExtra(intent.getStringExtra("tab")) ?: R.id.nav_home
        val initialTab = savedInstanceState?.getInt("active_tab_id", defaultTab) ?: defaultTab
        switchTab(initialTab, updateNav = true)

        when (intent.getStringExtra("action")) {
            "HOST_ROOM" -> startHostSession()
            "LIVE_HOST" -> startLiveAnyAppHost()
            "PICK_TRACK" -> launchAudioPicker()
            "CALIBRATE" -> openCalibrationManager()
            com.syncwave.app.util.SyncWaveNotifier.OPEN_ACTION_DJ_CHOOSER -> showPendingDjChooserIfNeeded(force = true)
        }
        handleOpenSavedRoomIntent(intent)
        hasShownStartupUpdatePrompt = savedInstanceState?.getBoolean("shown_startup_update_prompt", false) ?: false
        refreshUpdateBadge()
        val cachedUpdate = AppUpdateChecker.loadCachedResult(this, com.syncwave.app.BuildConfig.VERSION_NAME)
        if (cachedUpdate?.status == AppUpdateChecker.Status.UPDATE_AVAILABLE && !hasShownStartupUpdatePrompt) {
            binding.root.post {
                maybeShowStartupUpdatePrompt(cachedUpdate)
            }
        }
        if (AppUpdateChecker.shouldAutoCheck(this)) {
            AppUpdateChecker.checkNow(this, bgExecutor) { res ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    refreshUpdateBadge()
                    if (activeTabId == R.id.nav_profile) {
                        refreshVisibleFragment()
                    }
                    if (res.status == AppUpdateChecker.Status.UPDATE_AVAILABLE) {
                        maybeShowStartupUpdatePrompt(res)
                    }
                }
            }
        }
    }

    private fun maybeShowStartupUpdatePrompt(result: AppUpdateChecker.UpdateCheckResult) {
        if (hasShownStartupUpdatePrompt || isFinishing || isDestroyed) return
        if (result.status != AppUpdateChecker.Status.UPDATE_AVAILABLE) return
        hasShownStartupUpdatePrompt = true
        showUpdatePrompt(result)
    }

    private fun showUpdatePrompt(result: AppUpdateChecker.UpdateCheckResult) {
        if (isFinishing || isDestroyed) return
        activeUpdatePromptDialog?.dismiss()
        activeUpdatePromptDialog = WaveyDialogs.showAppUpdateDialog(
            context = this,
            result = result,
            currentVersion = com.syncwave.app.BuildConfig.VERSION_NAME,
            autoCheckEnabled = AppUpdateChecker.isAutoCheckEnabled(this),
            onToggleAutoCheck = { enabled ->
                AppUpdateChecker.setAutoCheckEnabled(this, enabled)
                WaveyDialogs.showToast(
                    this,
                    if (enabled) "Auto update checks enabled" else "Auto update checks disabled"
                )
            },
            onCheckNow = {
                AppUpdateChecker.checkNow(this, bgExecutor) { res ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        refreshUpdateBadge()
                        if (activeTabId == R.id.nav_profile) {
                            refreshVisibleFragment()
                        }
                        showUpdatePrompt(res)
                    }
                }
            },
            onDownloadUrl = { url -> openExternalUrl(url) },
            dismissLabel = getString(R.string.update_later)
        )
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            WaveyDialogs.showToast(this, "Unable to open browser")
        }
    }

    fun refreshUpdateBadge() {
        val hasUpdate = AppUpdateChecker.loadCachedResult(this)?.status ==
            AppUpdateChecker.Status.UPDATE_AVAILABLE
        if (hasUpdate) {
            binding.bottomNav.getOrCreateBadge(R.id.nav_profile).apply {
                isVisible = true
                backgroundColor = ContextCompat.getColor(this@MainShellActivity, R.color.sw_coral_primary)
            }
        } else {
            binding.bottomNav.removeBadge(R.id.nav_profile)
        }
    }

    override fun onResume() {
        super.onResume()
        app.meshManager.listener = this
        if (app.meshManager.currentTeamCode.isBlank() &&
            (hasSelectedAudio || latestPeers.isNotEmpty() || pendingDjRequest != null || pendingJoinRequest != null || pendingPauseAllRequest != null)
        ) {
            clearSessionUiState()
        }
        syncStateFromMeshManager()
        refreshUpdateBadge()
        showPendingDjChooserIfNeeded(force = false)
        refreshVisibleFragment()
    }

    private fun tabIdFromExtra(tab: String?): Int? = when (tab) {
        "TEAM" -> R.id.nav_team
        "STUDIO" -> R.id.nav_studio
        "PROFILE" -> R.id.nav_profile
        "HOME" -> R.id.nav_home
        else -> null
    }

    private fun syncStateFromMeshManager() {
        val mesh = app.meshManager
        isReconnecting = mesh.isReconnecting
        reconnectingAttempt = mesh.reconnectAttempt
        reconnectingMessage = mesh.lastReconnectStateMessage
        val snap = mesh.getRoomRosterOrPeers()
        if (snap.isNotEmpty()) {
            latestPeers = snap
        }
        pendingDjRequest = mesh.pendingDjRequest
        pendingJoinRequest = mesh.pendingJoinRequest
        pendingPauseAllRequest = mesh.pendingPauseAllRequest
        if (mesh.currentTeamCode.isNotBlank()) {
            activeDjLabel = mesh.currentDjDisplayLabel()
            val trackMeta = mesh.activeTrackMeta
            val liveSource = mesh.activeLiveSourceLabel
            if (trackMeta != null) {
                currentShareMode = ShareMode.LOCAL_FILE
                hasSelectedAudio = true
                activeTrackTitle = trackMeta.title
                activeSourceLabel = getString(R.string.local_track)
            } else if (!liveSource.isNullOrBlank()) {
                currentShareMode = ShareMode.LIVE_ANY_APP
                hasSelectedAudio = true
                activeTrackTitle = liveSource
                activeSourceLabel = liveSource
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("active_tab_id", activeTabId)
        outState.putBoolean("shown_startup_update_prompt", hasShownStartupUpdatePrompt)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        app.meshManager.listener = this
        syncStateFromMeshManager()
        tabIdFromExtra(intent.getStringExtra("tab"))?.let { targetTab ->
            switchTab(targetTab, updateNav = true)
        }
        when (intent.getStringExtra("action")) {
            "HOST_ROOM" -> startHostSession()
            "LIVE_HOST" -> startLiveAnyAppHost()
            "PICK_TRACK" -> launchAudioPicker()
            "CALIBRATE" -> openCalibrationManager()
            com.syncwave.app.util.SyncWaveNotifier.OPEN_ACTION_DJ_CHOOSER -> showPendingDjChooserIfNeeded(force = true)
        }
        handleOpenSavedRoomIntent(intent)
        refreshVisibleFragment()
    }

    private fun showPendingDjChooserIfNeeded(force: Boolean) {
        val shouldShow = (force || app.meshManager.pendingDjSourceChooser) && !app.meshManager.isHost
        if (!shouldShow || isFinishing || isDestroyed) return
        if (!app.meshManager.isLocalActiveDj()) {
            app.meshManager.pendingDjSourceChooser = false
            return
        }
        app.meshManager.pendingDjSourceChooser = false
        WaveyDialogs.showDjSourceChooser(
            context = this,
            canCaptureAppSound = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
            onPickAppSound = { startLiveAnyAppHost(useAssignedStream = true) },
            onPickMusicFile = { launchAudioPicker() },
            onPickPassMic = { startPassTheMicHost(useAssignedStream = true) },
            onCancel = { yieldDjControlToHost() }
        )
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
        binding.bottomNav.clearFocus()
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

    private fun restoreHostPoliciesFromPrefs() {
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
    }

    fun startHostSession(): Boolean {
        val radios = RadioCheckHelper.checkRadios(this)
        if (!radios.isLocalMeshReady) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Wi-Fi or Hotspot",
                message = "Turn on Wi-Fi, connect to a router, or enable Mobile Hotspot to host a TaalMesh room.",
                positiveLabel = "Open Settings",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
            return false
        }
        restoreHostPoliciesFromPrefs()

        val code = app.meshManager.generateTeamCode()
        activeDjLabel = "You (Host)"
        app.meshManager.startHosting(code)
        coreService?.syncRoomNotification()
        switchTab(R.id.nav_team)
        WaveyDialogs.showToast(this, "Hosting ROOM-$code")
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
            WaveyDialogs.showToast(this, "Opened active ROOM-$teamId")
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
            WaveyDialogs.showToast(this, "Connecting to ROOM-$teamId…")
        } else {
            restoreHostPoliciesFromPrefs()
            activeDjLabel = "You (Host)"
            app.meshManager.startHosting(teamCode = teamId, reuseExistingSession = true)
            coreService?.syncRoomNotification()
            switchTab(R.id.nav_team)
            WaveyDialogs.showToast(this, "Hosting ROOM-$teamId")
        }
        return true
    }

    fun startLiveAnyAppHost(useAssignedStream: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            WaveyDialogs.showToast(this, "App sound sharing requires Android 10+", android.widget.Toast.LENGTH_LONG)
            return
        }
        if (app.meshManager.currentTeamCode.isEmpty()) {
            if (!startHostSession()) return
        } else if (!app.meshManager.isLocalActiveDj()) {
            WaveyDialogs.showToast(this, "Tap 'Take Turn Playing' first")
            return
        }
        val launchCapture = {
            djUseAssignedStreamOnNextCapture = useAssignedStream
            runCatching {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
            }.onFailure {
                djUseAssignedStreamOnNextCapture = false
                WaveyDialogs.showToast(this, "Unable to open audio capture prompt")
            }
        }
        if (OemBatteryHelper.isPreflightPromptNeeded(this)) {
            promptBatteryExemptionIfNeeded(
                onContinue = { launchCapture() }
            )
        } else {
            launchCapture()
        }
    }

    fun startPassTheMicHost(useAssignedStream: Boolean = false) {
        if (app.meshManager.currentTeamCode.isEmpty()) {
            if (!startHostSession()) return
        } else if (!app.meshManager.isLocalActiveDj()) {
            WaveyDialogs.showToast(this, "Tap 'Take Turn Playing' first")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micUseAssignedStreamOnGrant = useAssignedStream
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        val streamId = if (useAssignedStream) {
            app.meshManager.djTokenManager.activeStreamId
        } else {
            app.meshManager.nextStreamIdForRestart()
        }
        coreService?.stopLocalPlaybackOnly()
        val ok = coreService?.startMicBroadcastAsDj(
            streamId = streamId,
            isAnchor = app.meshManager.isHost,
            jitterMs = jitter
        ) == true
        if (ok) {
            isCaptureBlocked = false
            captureBlockedDurationMs = 0L
            currentShareMode = ShareMode.LIVE_MIC
            hasSelectedAudio = true
            activeDjLabel = app.meshManager.currentDjDisplayLabel()
            activeSourceLabel = getString(R.string.mic_source_label)
            activeTrackTitle = getString(R.string.mic_source_label)
            app.meshManager.broadcastStreamStart(streamId, jitter, activeSourceLabel)
            switchTab(R.id.nav_studio)
        } else {
            WaveyDialogs.showToast(this, "Could not start Microphone sharing")
            if (!app.meshManager.isHost && app.meshManager.isLocalActiveDj()) {
                yieldDjControlToHost()
            }
        }
    }

    fun launchAudioPicker() {
        if (app.meshManager.currentTeamCode.isEmpty()) {
            if (!startHostSession()) return
        } else if (!app.meshManager.isLocalActiveDj()) {
            WaveyDialogs.showToast(this, "Tap 'Take Turn Playing' first")
            return
        }
        runCatching {
            audioPickerLauncher.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/*"))
        }.onFailure {
            WaveyDialogs.showToast(this, "Unable to open music file picker")
        }
    }

    fun triggerLocalPlay() {
        if (!app.meshManager.isLocalActiveDj()) return
        val localTarget = SystemClock.elapsedRealtime() + Constants.PLAY_LEAD_TIME_MS
        val wireTarget = if (app.meshManager.isHost) {
            localTarget
        } else {
            app.meshManager.clockSync.toAnchorCaptureTime(localTarget)
        }
        val pos = coreService?.localPlayer?.currentPositionMs()?.toLong() ?: 0L
        app.meshManager.broadcastPlaybackCommand("PLAY", wireTarget, pos)
        coreService?.localPlayer?.executeSyncedCommand("PLAY", wireTarget, pos, isHost = app.meshManager.isHost)
        coreService?.startLocalHeartbeatLoop()
    }

    fun triggerLocalPause() {
        if (!app.meshManager.isLocalActiveDj()) return
        val localTarget = SystemClock.elapsedRealtime() + Constants.CONTROL_LEAD_TIME_MS
        val wireTarget = if (app.meshManager.isHost) {
            localTarget
        } else {
            app.meshManager.clockSync.toAnchorCaptureTime(localTarget)
        }
        val pos = coreService?.localPlayer?.currentPositionMs()?.toLong() ?: 0L
        app.meshManager.broadcastPlaybackCommand("PAUSE", wireTarget, pos)
        coreService?.localPlayer?.executeSyncedCommand("PAUSE", wireTarget, pos, isHost = app.meshManager.isHost)
        coreService?.stopLocalHeartbeatLoop()
    }

    fun triggerLocalStop() {
        if (!app.meshManager.isLocalActiveDj()) return
        val localTarget = SystemClock.elapsedRealtime() + Constants.CONTROL_LEAD_TIME_MS
        val wireTarget = if (app.meshManager.isHost) {
            localTarget
        } else {
            app.meshManager.clockSync.toAnchorCaptureTime(localTarget)
        }
        app.meshManager.broadcastPlaybackCommand("STOP", wireTarget, 0L)
        coreService?.localPlayer?.stopPlayback()
        coreService?.stopLocalHeartbeatLoop()
    }

    fun stopHostLiveBroadcast() {
        if (!app.meshManager.isLocalActiveDj()) return
        coreService?.stopLiveCaptureOnly()
        coreService?.setLiveBroadcastPaused(false)
        app.meshManager.broadcastStreamSilence(activeSourceLabel)
        hasSelectedAudio = false
        activeTrackTitle = ""
        activeSourceLabel = ""
        studioFragment.clearAudioVisuals()
        refreshVisibleFragment()
    }

    fun pauseListenerLocally() {
        if (currentShareMode == ShareMode.LOCAL_FILE) {
            coreService?.localPlayer?.pauseLocallyOnly()
        } else {
            coreService?.pauseLiveListenerOnly()
        }
    }

    fun resumeListenerLocally() {
        if (currentShareMode == ShareMode.LOCAL_FILE) {
            coreService?.localPlayer?.resumeAndCatchUp(isHost = app.meshManager.isHost)
        } else {
            coreService?.resumeLiveListener()
        }
    }

    fun stopListenerLocally() {
        if (currentShareMode == ShareMode.LOCAL_FILE) {
            coreService?.localPlayer?.pauseLocallyOnly()
            coreService?.localPlayer?.stopPlayback()
        } else {
            coreService?.stopLiveListener()
        }
    }

    fun isListenerPausedLocally(): Boolean {
        return if (currentShareMode == ShareMode.LOCAL_FILE) {
            coreService?.localPlayer?.pausedLocallyOnly == true ||
                coreService?.localPlayer?.isPlaying() != true
        } else {
            coreService?.isLivePausedLocally == true
        }
    }

    fun isAudioCurrentlyPlayingLocally(): Boolean {
        if (!hasSelectedAudio) return false
        return if (currentShareMode == ShareMode.LOCAL_FILE) {
            coreService?.localPlayer?.isPlaying() == true
        } else if (app.meshManager.isLocalActiveDj()) {
            coreService?.isLiveBroadcastPaused() != true
        } else {
            coreService?.isLivePausedLocally != true
        }
    }

    fun triggerLocalSeek(posMs: Long) {
        if (!app.meshManager.isLocalActiveDj()) return
        val localTarget = SystemClock.elapsedRealtime() + Constants.SEEK_LEAD_TIME_MS
        val wireTarget = if (app.meshManager.isHost) {
            localTarget
        } else {
            app.meshManager.clockSync.toAnchorCaptureTime(localTarget)
        }
        app.meshManager.broadcastPlaybackCommand("SEEK", wireTarget, posMs)
        coreService?.localPlayer?.executeSyncedCommand("SEEK", wireTarget, posMs, isHost = app.meshManager.isHost)
    }

    fun yieldDjControlToHost() {
        coreService?.stopLiveCaptureOnly()
        coreService?.stopLocalPlaybackOnly()
        hasSelectedAudio = false
        activeTrackTitle = ""
        activeSourceLabel = ""
        app.meshManager.yieldDjControl()
        val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        coreService?.startMemberLiveListening(jitter)
        refreshVisibleFragment()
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

    fun clearAllSavedRooms(onComplete: (() -> Unit)? = null) {
        coreService?.stopAllAndSelf(notifyUi = false)
            ?: app.meshManager.stopSession(broadcastEnd = true)
        clearSessionUiState()
        app.meshManager.clearAllRoomsHistory {
            refreshVisibleFragment()
            onComplete?.invoke()
        }
    }

    private fun pendingPeersReset() {
        pendingJoinRequest = null
    }

    fun clearPendingJoinRequest() {
        pendingJoinRequest = null
        com.syncwave.app.util.SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_JOIN_REQUEST)
        refreshVisibleFragment()
    }

    fun clearPendingDjRequest() {
        pendingDjRequest = null
        com.syncwave.app.util.SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_DJ_REQUEST)
        refreshVisibleFragment()
    }

    fun clearPendingPauseAllRequest() {
        pendingPauseAllRequest = null
        com.syncwave.app.util.SyncWaveNotifier.cancel(this, Constants.NOTIF_ID_PAUSE_REQUEST)
        refreshVisibleFragment()
    }

    private fun clearSessionUiState() {
        latestPeers = emptyList()
        pendingDjRequest = null
        pendingJoinRequest = null
        pendingPauseAllRequest = null
        activeDjLabel = ""
        activeSourceLabel = ""
        activeTrackTitle = ""
        pendingPeersReset()
        hasSelectedAudio = false
        isCaptureBlocked = false
        captureBlockedDurationMs = 0L
        isReconnecting = false
        reconnectingAttempt = 0
        reconnectingMessage = ""
        currentBufferPct = 0
        djUseAssignedStreamOnNextCapture = false
        lastHandledDjKey = ""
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
                    WaveyDialogs.showToast(this, "Track must be between 1 KB and 100 MB", android.widget.Toast.LENGTH_LONG)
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    coreService?.stopLiveCaptureOnly()
                }
                coreService?.stopListeningBeforeDjBroadcast()
                isCaptureBlocked = false
                captureBlockedDurationMs = 0L
                currentShareMode = ShareMode.LOCAL_FILE
                hasSelectedAudio = true
                activeDjLabel = app.meshManager.currentDjDisplayLabel()
                activeTrackTitle = title
                activeSourceLabel = getString(R.string.local_track)
                currentBufferPct = 100
                coreService?.localPlayer?.prepareFromUri(uri)
                studioFragment.updateStaticWaveform(peaks)
                app.meshManager.broadcastLocalTrack(uri, meta)
                if (fileSize > Constants.ADVISORY_TRACK_BYTES) {
                    WaveyDialogs.showToast(this, "Large song (>25 MB): may take a few seconds to send")
                }
                switchTab(R.id.nav_studio)
                refreshVisibleFragment()
            }
        }
    }

    private fun startAndBindCoreService() {
        val intent = Intent(this, SyncWaveCoreService::class.java)
        runCatching { bindService(intent, serviceConn, Context.BIND_AUTO_CREATE) }
    }

    private fun promptBatteryExemptionIfNeeded(onContinue: (() -> Unit)? = null) {
        val status = OemBatteryHelper.getBatteryOptimizationStatus(this)
        if (!status.isIgnoringBatteryOptimizations || status.requiresManualSetup) {
            WaveyDialogs.showBatterySetupPrompt(
                context = this,
                title = getString(R.string.device_settings),
                message = OemBatteryHelper.getPreflightWarningMessage(this)
                    ?: "Allow unrestricted background battery for TaalMesh in Device settings so Android does not pause Wi-Fi audio when screen turns off.",
                onOpenSettings = {
                    OemBatteryHelper.markSetupAcknowledged(this, true)
                    if (!OemBatteryHelper.openAppBatterySettings(this)) {
                        OemBatteryHelper.requestIgnoreBatteryOptimizations(this)
                    }
                },
                onAlreadyEnabled = {
                    OemBatteryHelper.markSetupAcknowledged(this, true)
                    onContinue?.invoke()
                },
                onLater = { onContinue?.invoke() }
            )
        } else {
            onContinue?.invoke()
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
        pendingDjRequest = null
        val transitionKey = "$djId:$streamId"
        val amNowDj = app.meshManager.isLocalActiveDj()
        activeDjLabel = app.meshManager.currentDjDisplayLabel()

        if (transitionKey != lastHandledDjKey) {
            lastHandledDjKey = transitionKey
            if (!amNowDj) {
                coreService?.stopLiveCaptureOnly()
                coreService?.stopLocalPlaybackOnly()
                hasSelectedAudio = false
                activeTrackTitle = ""
                activeSourceLabel = ""
                studioFragment.clearAudioVisuals()
                val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                    .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
                coreService?.startMemberLiveListening(jitter)
            } else if (app.meshManager.isHost) {
                coreService?.stopListeningBeforeDjBroadcast()
                hasSelectedAudio = false
                activeTrackTitle = ""
                activeSourceLabel = ""
                studioFragment.clearAudioVisuals()
            }
        }
        refreshVisibleFragment()
    }

    override fun onDjApprovalPrompt(request: PendingDjRequest) {
        pendingDjRequest = request
        refreshVisibleFragment()
    }

    override fun onDjApprovalCleared() {
        pendingDjRequest = null
        refreshVisibleFragment()
    }

    override fun onPauseAllApprovalPrompt(requesterId: String, deviceName: String) {
        pendingPauseAllRequest = requesterId to deviceName
        WaveyDialogs.showToast(this, getString(R.string.pause_all_request_fmt, deviceName))
        refreshVisibleFragment()
    }

    override fun onGlobalPauseRequested(byName: String, paused: Boolean) {
        if (currentShareMode == ShareMode.LOCAL_FILE) {
            if (app.meshManager.isLocalActiveDj()) {
                triggerLocalPause()
            } else {
                coreService?.localPlayer?.executeSyncedCommand("PAUSE", SystemClock.elapsedRealtime(), 0L, isHost = false)
            }
        } else {
            if (app.meshManager.isLocalActiveDj()) {
                coreService?.setLiveBroadcastPaused(paused)
            } else if (paused) {
                coreService?.pauseLiveListenerOnly()
            } else {
                coreService?.resumeLiveListener()
            }
        }
        WaveyDialogs.showToast(this, "Paused for everyone ($byName)")
        refreshVisibleFragment()
    }

    override fun onJoinApprovalPrompt(request: PendingJoinRequest) {
        pendingJoinRequest = request
        WaveyDialogs.showToast(this, getString(R.string.join_request_fmt, request.deviceName))
        refreshVisibleFragment()
    }

    override fun onDjDecisionReceived(approved: Boolean, reason: String) {
        if (approved && !app.meshManager.isHost) {
            lastHandledDjKey = "${app.meshManager.djTokenManager.activeDjId}:${app.meshManager.djTokenManager.activeStreamId}"
            activeDjLabel = app.meshManager.currentDjDisplayLabel()
            coreService?.stopListeningBeforeDjBroadcast()
            hasSelectedAudio = false
            activeTrackTitle = ""
            activeSourceLabel = ""
            studioFragment.clearAudioVisuals()
            refreshVisibleFragment()
            if (com.syncwave.app.util.SyncWaveNotifier.isAppInForeground) {
                app.meshManager.pendingDjSourceChooser = false
                WaveyDialogs.showDjSourceChooser(
                    context = this,
                    canCaptureAppSound = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                    onPickAppSound = { startLiveAnyAppHost(useAssignedStream = true) },
                    onPickMusicFile = { launchAudioPicker() },
                    onPickPassMic = { startPassTheMicHost(useAssignedStream = true) },
                    onCancel = { yieldDjControlToHost() }
                )
            } else {
                app.meshManager.pendingDjSourceChooser = true
            }
        } else if (!approved) {
            WaveyDialogs.showToast(this, "Turn request: $reason")
        }
    }

    override fun onTrackMetadataReceived(meta: TrackMetadata) {
        coreService?.stopLiveCaptureOnly()
        coreService?.stopLocalPlaybackOnly()
        if (com.syncwave.app.audio.NativeAudioBridge.isLoaded) {
            runCatching { com.syncwave.app.audio.NativeAudioBridge.nativeStopPlayback() }
        }
        currentShareMode = ShareMode.LOCAL_FILE
        hasSelectedAudio = true
        activeDjLabel = app.meshManager.currentDjDisplayLabel()
        activeTrackTitle = meta.title
        activeSourceLabel = getString(R.string.local_track)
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
        coreService?.localPlayer?.executeSyncedCommand(
            command,
            targetTimeAnchorMs,
            positionMs,
            isHost = app.meshManager.isHost
        )
        switchTab(R.id.nav_studio)
    }

    override fun onPositionHeartbeatReceived(hostElapsedMs: Long, positionMs: Long, isPlaying: Boolean) {
        coreService?.localPlayer?.onHostPositionHeartbeat(hostElapsedMs, positionMs, isPlaying)
    }

    override fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String) {
        coreService?.stopLocalPlaybackOnly()
        currentShareMode = ShareMode.LIVE_ANY_APP
        hasSelectedAudio = true
        activeDjLabel = app.meshManager.currentDjDisplayLabel()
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
        WaveyDialogs.showToast(this, "Session ended ($reason)")
        clearSessionUiState()
        refreshVisibleFragment()
        switchTab(R.id.nav_home)
    }

    override fun onDiscoveryTimedOut() {
        WaveyDialogs.showToast(this, R.string.team_not_found_retry)
    }

    override fun onError(message: String) {
        WaveyDialogs.showToast(this, message)
    }

    override fun onRoomQrUpdated(qrPayload: String) {
        refreshVisibleFragment()
    }

    override fun onReconnectingStateChanged(
        isReconnecting: Boolean,
        attempt: Int,
        maxAttempts: Int,
        message: String
    ) {
        this.isReconnecting = isReconnecting
        reconnectingAttempt = attempt
        reconnectingMaxAttempts = maxAttempts
        reconnectingMessage = message
        if (isReconnecting) {
            coreService?.pauseForReconnect(message)
        }
        refreshVisibleFragment()
    }

    override fun onReconnectedToRoom(roomCode: String, isLiveMode: Boolean, effectiveJitterMs: Int) {
        isReconnecting = false
        reconnectingAttempt = 0
        reconnectingMessage = ""
        WaveyDialogs.showToast(this, "Reconnected to Room $roomCode")
        if (isLiveMode && !app.meshManager.isHost) {
            coreService?.startMemberLiveListening(effectiveJitterMs)
        }
        refreshVisibleFragment()
    }

    override fun onConnectionStabilityUpdated(snapshot: NetworkStabilitySnapshot) {
        val visible = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        if (visible is TeamFragment || visible is StudioFragment) {
            (visible as? RefreshableTab)?.refreshUi()
        }
    }

    override fun onZoneRoleUpdated(role: SpatialZoneRole) {
        coreService?.localPlayer?.setSpatialZoneRole(role)
        WaveyDialogs.showToast(this, "Speaker role set: ${role.label}")
        refreshVisibleFragment()
    }

    override fun onSilentDiscoChanged(enabled: Boolean, privacySpeakerMuted: Boolean) {
        coreService?.enforceSilentDiscoPrivacyGain()
        refreshVisibleFragment()
    }

    override fun onCalibrationChirpRequested(targetAnchorMs: Long, isSelfPlay: Boolean) {
        if (isSelfPlay) {
            runAcousticCalibrationCapture(targetAnchorMs = targetAnchorMs, selfPlay = true) { out ->
                WaveyDialogs.showToast(this, out.message)
            }
        } else if (app.meshManager.autoCalibrateOnJoin) {
            runAcousticCalibrationCapture(targetAnchorMs = targetAnchorMs, selfPlay = false) { out ->
                WaveyDialogs.showToast(this, out.message)
            }
        }
    }

    override fun onSharedDeviceProfileReceived(profile: DeviceAudioProfile) {
        WaveyDialogs.showAction(
            context = this,
            title = "Copy Profile from ${profile.deviceModel}?",
            message = "${profile.outputType.label}: ${profile.effectiveOffsetMs} ms offset",
            positiveLabel = "Apply & Save",
            negativeLabel = "Ignore"
        ) {
            app.meshManager.saveDeviceAudioProfile(
                outputType = profile.outputType,
                offsetMs = profile.offsetMs,
                fineTuneMs = profile.fineTuneMs,
                confidence = profile.confidence
            )
            WaveyDialogs.showToast(this, "Saved ${profile.effectiveOffsetMs} ms profile")
        }
    }

    override fun onDeviceOutputProfileApplied(detailedOutput: DetailedOutputType, offsetMs: Int) {
        coreService?.localPlayer?.setUserOffsetMs(offsetMs)
        refreshVisibleFragment()
    }

    override fun onInviteFriendJoined(peerName: String, sessionInviteCount: Int, totalInviteCount: Int) {
        WaveyDialogs.showToast(this, getString(R.string.invite_celebrate_fmt, peerName))
        teamFragment.onFriendJoinedViaInvite(peerName, sessionInviteCount, totalInviteCount)
        refreshVisibleFragment()
    }

    override fun onReferralVerified(
        peerName: String,
        peerId: String,
        role: String,
        pointsAwarded: Int,
        totalPoints: Int
    ) {
        val msg = if (role == "REFERRED") {
            "Verified referral: $peerName ($peerId) joined! +$pointsAwarded pts (Total: $totalPoints pts)"
        } else {
            "Verified invite from $peerName ($peerId)! +$pointsAwarded pts earned (Total: $totalPoints pts)"
        }
        WaveyDialogs.showToast(this, msg)
        refreshVisibleFragment()
    }

    fun openCalibrationManager() {
        bgExecutor.execute {
            val profiles = app.sessionDao.getAllDeviceProfiles()
            val out = app.meshManager.localDetailedOutput
            val active = profiles.firstOrNull { it.deviceModel == android.os.Build.MODEL && it.outputType == out }
            val initOffset = active?.offsetMs ?: app.meshManager.userOffsetMs
            val initFine = active?.fineTuneMs ?: 0
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                WaveyDialogs.showAcousticCalibrationDialog(
                    context = this,
                    outputType = out,
                    initialOffsetMs = initOffset,
                    initialFineTuneMs = initFine,
                    savedProfiles = profiles,
                    onTriggerChirp = { onOutcome ->
                        runAcousticCalibrationCapture(selfPlay = true, onOutcome = onOutcome)
                    },
                    onSaveProfile = { offMs, fineMs, conf ->
                        app.meshManager.saveDeviceAudioProfile(out, offMs, fineMs, conf) {
                            WaveyDialogs.showToast(this, "Saved ${it.effectiveOffsetMs} ms profile for ${out.label}")
                        }
                    },
                    onExportJson = {
                        val json = SessionDao.exportProfilesJson(profiles.ifEmpty {
                            listOf(
                                DeviceAudioProfile(
                                    deviceModel = android.os.Build.MODEL,
                                    outputType = out,
                                    offsetMs = initOffset,
                                    fineTuneMs = initFine
                                )
                            )
                        })
                        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cb.setPrimaryClip(android.content.ClipData.newPlainText("TaalMesh Profiles", json))
                        WaveyDialogs.showToast(this, "Audio profiles copied to clipboard")
                    },
                    onImportJson = { raw ->
                        val parsed = SessionDao.importProfilesJson(raw, targetModelOverride = android.os.Build.MODEL)
                        if (parsed.isNotEmpty()) {
                            bgExecutor.execute {
                                parsed.forEach { app.sessionDao.upsertDeviceProfile(it) }
                                app.meshManager.setDetailedOutputAndApplyProfile(out)
                            }
                        }
                        parsed.size
                    },
                    onShareProfile = if (app.meshManager.currentTeamCode.isNotBlank()) {
                        { p -> app.meshManager.broadcastDeviceProfileForSharing(p) }
                    } else null
                )
            }
        }
    }

    fun runAcousticCalibrationCapture(
        targetAnchorMs: Long? = null,
        selfPlay: Boolean = true,
        onOutcome: ((CalibrationOutcome) -> Unit)? = null
    ) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingCalibrationTargetAnchorMs = targetAnchorMs
            pendingCalibrationSelfPlay = selfPlay
            pendingCalibrationCallback = onOutcome
            calibrationMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        bgExecutor.execute {
            val outcome = AcousticCalibrationEngine.captureAndAnalyze(
                playSelfChirp = selfPlay,
                targetPlayAnchorElapsedMs = targetAnchorMs,
                clockSync = app.meshManager.clockSync
            )
            if (outcome.success) {
                app.meshManager.saveDeviceAudioProfile(
                    outputType = app.meshManager.localDetailedOutput,
                    offsetMs = outcome.measuredOffsetMs,
                    fineTuneMs = 0,
                    confidence = outcome.confidenceRatio
                )
            }
            runOnUiThread {
                onOutcome?.invoke(outcome)
                refreshVisibleFragment()
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun setLiveCaptureBlockedForTest(blocked: Boolean, durationMs: Long = 2_000L) {
        currentShareMode = ShareMode.LIVE_ANY_APP
        hasSelectedAudio = true
        isCaptureBlocked = blocked
        captureBlockedDurationMs = if (blocked) durationMs else 0L
        if (blocked) {
            app.meshManager.recordCaptureBlocked(durationMs)
            activeSourceLabel = getString(R.string.capture_blocked_os)
        } else {
            activeSourceLabel = "Live App Sound"
        }
        refreshVisibleFragment()
    }

    override fun onDestroy() {
        activeAvatarCropDialog?.dismiss()
        activeAvatarCropDialog = null
        activeUpdatePromptDialog?.dismiss()
        activeUpdatePromptDialog = null
        if (app.meshManager.listener === this) {
            app.meshManager.listener = null
        }
        coreService?.liveUiListener = null
        if (serviceBound) {
            runCatching { unbindService(serviceConn) }
            serviceBound = false
        }
        bgExecutor.shutdownNow()
        super.onDestroy()
    }
}

interface RefreshableTab {
    fun refreshUi()
}
