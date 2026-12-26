package com.syncwave.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.syncwave.app.BuildConfig
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentProfileBinding
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.OemBatteryHelper
import java.util.concurrent.Executors

class ProfileFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private var activeEditorSession: WaveyDialogs.ProfileEditorSession? = null
    private var suppressSilentDiscoSwitch = false

    private val savedLogsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val shell = activity as? MainShellActivity ?: return@registerForActivityResult
        val data = result.data
        if (data?.getBooleanExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, false) == true) {
            shell.endActiveSessionKeepingTab()
        }
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val teamId = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID).orEmpty()
            val role = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
            if (teamId.isNotBlank()) {
                shell.openSavedRoom(teamId, role)
                return@registerForActivityResult
            }
        }
        refreshUi()
    }

    private val pickGalleryPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        dbExecutor.execute {
            val saved = ProfileAvatarHelper.saveGalleryPhoto(ctx, uri)
            activity?.runOnUiThread {
                if (saved) {
                    activeEditorSession?.selectAvatar(ProfileAvatarHelper.AVATAR_GALLERY, ctx)
                } else {
                    Toast.makeText(ctx, "Unable to load selected photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = requireActivity() as MainShellActivity
        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)

        val openProfileEditor = {
            val currentName = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
                ?: getString(R.string.default_user_name)
            val currentAvatar = ProfileAvatarHelper.getSelectedAvatarId(requireContext())
            activeEditorSession = WaveyDialogs.showProfileEditor(
                context = requireContext(),
                currentName = currentName,
                currentAvatarId = currentAvatar,
                onPickGalleryClicked = { session ->
                    activeEditorSession = session
                    runCatching {
                        pickGalleryPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }.onFailure {
                        Toast.makeText(requireContext(), "Photo picker unavailable", Toast.LENGTH_SHORT).show()
                    }
                },
                onSave = { newName, newAvatarId ->
                    prefs.edit().putString(Constants.PREF_USER_NAME, newName).apply()
                    ProfileAvatarHelper.setSelectedAvatarId(requireContext(), newAvatarId)
                    activeEditorSession = null
                    refreshUi()
                }
            )
        }

        binding.cardProfileAvatar.setOnClickListener { openProfileEditor() }
        binding.rowEditProfile.setOnClickListener { openProfileEditor() }
        binding.cardStatSessions.setOnClickListener {
            savedLogsLauncher.launch(Intent(requireContext(), SavedLogsActivity::class.java))
        }

        binding.rowMeshSettings.setOnClickListener {
            val current = prefs.getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
            WaveyDialogs.showJitterSelector(requireContext(), current) { chosenMs ->
                prefs.edit().putInt(Constants.PREF_JITTER_MS, chosenMs).apply()
                val label = when (chosenMs) {
                    35 -> "Fast Response"
                    80 -> "Extra Smooth"
                    else -> "Balanced"
                }
                Toast.makeText(requireContext(), "Audio smoothness set to $label", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rowAudioQuality.setOnClickListener {
            val mesh = shell.app.meshManager
            WaveyDialogs.showAudioQualitySelector(
                context = requireContext(),
                currentCodec = mesh.activeCodecOption,
                currentBitrateBps = mesh.activeOpusBitrateBps
            ) { codec, bps ->
                mesh.setAudioQualityConfig(codec, bps)
                refreshUi()
                val desc = if (codec == com.syncwave.app.model.AudioCodecOption.OPUS) {
                    "Opus ${bps / 1000} kbps"
                } else {
                    "Standard (Low Battery)"
                }
                Toast.makeText(requireContext(), "Sound quality: $desc", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rowSpatialRole.setOnClickListener {
            val mesh = shell.app.meshManager
            WaveyDialogs.showSpatialRoleSelector(
                context = requireContext(),
                currentRole = mesh.localZoneRole,
                targetName = "This Phone",
                onTestStereo = { selected ->
                    if (com.syncwave.app.audio.NativeAudioBridge.isLoaded) {
                        com.syncwave.app.audio.NativeAudioBridge.nativePlayStereoTestTone(selected.code)
                    } else {
                        Toast.makeText(requireContext(), "Testing ${selected.label}", Toast.LENGTH_SHORT).show()
                    }
                }
            ) { chosen ->
                mesh.setLocalZoneRole(chosen)
                refreshUi()
            }
        }

        binding.rowSyncLab.setOnClickListener {
            startActivity(Intent(requireContext(), SyncBenchmarkActivity::class.java))
        }

        binding.switchSilentDisco.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSilentDiscoSwitch) return@setOnCheckedChangeListener
            shell.app.meshManager.setSilentDiscoMode(isChecked)
            shell.coreService?.enforceSilentDiscoPrivacyGain()
            refreshUi()
        }

        binding.rowDeviceProfiles.setOnClickListener {
            shell.openCalibrationManager()
        }

        binding.rowDeviceSettings.setOnClickListener {
            val ctx = requireContext()
            val status = OemBatteryHelper.getBatteryOptimizationStatus(ctx)
            if (status.requiresManualSetup) {
                WaveyDialogs.showBatterySetupPrompt(
                    context = ctx,
                    title = getString(R.string.device_settings),
                    message = OemBatteryHelper.getPreflightWarningMessage(ctx)
                        ?: "Allow unrestricted background battery for SyncWave so Android does not pause audio with screen off.",
                    onOpenSettings = {
                        OemBatteryHelper.markSetupAcknowledged(ctx, true)
                        if (!OemBatteryHelper.openAppBatterySettings(ctx)) {
                            OemBatteryHelper.requestIgnoreBatteryOptimizations(ctx)
                        }
                    },
                    onAlreadyEnabled = {
                        OemBatteryHelper.markSetupAcknowledged(ctx, true)
                        WaveyDialogs.showToast(ctx, "Background settings saved")
                    }
                )
            } else if (!OemBatteryHelper.openAppBatterySettings(ctx)) {
                Toast.makeText(ctx, "Battery settings unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rowNotifications.setOnClickListener {
            runCatching {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
                }
                startActivity(intent)
            }.onFailure {
                Toast.makeText(requireContext(), "Notification settings unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rowUserManual.setOnClickListener {
            startActivity(Intent(requireContext(), UserManualActivity::class.java))
        }

        binding.rowPrivacyPolicy.setOnClickListener {
            startActivity(
                Intent(requireContext(), InfoPageActivity::class.java)
                    .putExtra(InfoPageActivity.EXTRA_PAGE_TYPE, InfoPageActivity.PAGE_PRIVACY)
            )
        }

        binding.rowContactUs.setOnClickListener {
            startActivity(
                Intent(requireContext(), InfoPageActivity::class.java)
                    .putExtra(InfoPageActivity.EXTRA_PAGE_TYPE, InfoPageActivity.PAGE_CONTACT)
            )
        }

        binding.tvProfileFooterVersion.text =
            "SyncWave v${BuildConfig.VERSION_NAME}"

        refreshUi()
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
            ?: getString(R.string.default_user_name)

        // Strictly display ONLY the user's real name (removed hardcoded "Anchor Host")
        b.tvProfileNameRole.text = name

        val code = shell.app.meshManager.currentTeamCode
        b.tvProfileSessionState.text = if (code.isNotBlank()) {
            getString(R.string.profile_active_team_fmt, code)
        } else {
            getString(R.string.profile_offline_status)
        }

        ProfileAvatarHelper.bindAvatar(requireContext(), b.ivProfileAvatar)

        val peers = if (shell.latestPeers.isNotEmpty()) shell.latestPeers else shell.app.meshManager.getRoomRosterOrPeers()
        val peerCount = peers.size
        b.tvStatPeers.text = peerCount.toString()

        val measuredRtt = peers.map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
            ?: shell.app.meshManager.clockSync.lastRttMs
        b.tvStatSyncMs.text = if (peerCount > 0 && measuredRtt > 0L) "${measuredRtt}ms" else "--"

        val mesh = shell.app.meshManager
        b.tvAudioQualitySub.text = if (mesh.activeCodecOption == com.syncwave.app.model.AudioCodecOption.OPUS) {
            "High Quality • Opus ${mesh.activeOpusBitrateBps / 1000} kbps"
        } else {
            "Standard (Ultra-Low CPU)"
        }
        b.tvSpatialRoleSub.text = "Active role: ${mesh.localZoneRole.label}"
        suppressSilentDiscoSwitch = true
        b.switchSilentDisco.isChecked = mesh.silentDiscoEnabled
        suppressSilentDiscoSwitch = false
        b.tvSilentDiscoSub.text = when {
            mesh.isPrivacySpeakerMuted() -> getString(R.string.silent_disco_muted_banner)
            mesh.silentDiscoEnabled -> "Headphones detected • Silent Disco active"
            else -> getString(R.string.silent_disco_sub)
        }
        b.tvDeviceProfilesSub.text = "${mesh.localDetailedOutput.label} • Offset ${mesh.userOffsetMs} ms"

        if (!dbExecutor.isShutdown) {
            dbExecutor.execute {
                val count = shell.app.sessionDao.getAllSessionsNewestFirst().size
                shell.runOnUiThread {
                    _binding?.tvStatSessions?.text = count.toString()
                }
            }
        }
    }

    override fun onDestroyView() {
        activeEditorSession?.dialog?.dismiss()
        activeEditorSession = null
        _binding = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        dbExecutor.shutdownNow()
        super.onDestroy()
    }
}
