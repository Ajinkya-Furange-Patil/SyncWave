package com.syncwave.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.syncwave.app.BuildConfig
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentProfileBinding
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.AppUpdateChecker
import com.syncwave.app.util.Constants
import com.syncwave.app.util.OemBatteryHelper
import com.syncwave.app.util.ReferralManager
import java.util.concurrent.Executors

class ProfileFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private var activeEditorSession: WaveyDialogs.ProfileEditorSession? = null
    private var suppressSilentDiscoSwitch = false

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
                    shell.launchProfilePhotoPicker { saved ->
                        val ctx = context ?: return@launchProfilePhotoPicker
                        if (saved) {
                            activeEditorSession?.selectAvatar(ProfileAvatarHelper.AVATAR_GALLERY, ctx)
                        } else {
                            Toast.makeText(ctx, "Unable to load selected photo", Toast.LENGTH_SHORT).show()
                        }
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
            shell.launchSavedLogs()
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

        binding.rowReferralRewards.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            val localId = ReferralManager.getOrCreateUserId(ctx)
            val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            val localName = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
                ?: getString(R.string.default_user_name)
            val token = ReferralManager.issueInviteToken(ctx)
            val siteUrl = com.syncwave.app.mesh.RoomQrCodec.encodeWebsiteInviteUrl(
                roomCode = shell.app.meshManager.currentTeamCode,
                referrerId = localId,
                referrerName = localName,
                referralToken = token
            )
            WaveyDialogs.showReferralRewardsDialog(
                context = ctx,
                localUserId = localId,
                localName = localName,
                points = ReferralManager.getPoints(ctx),
                referredBy = ReferralManager.getVerifiedReferrer(ctx),
                referredFriends = ReferralManager.getReferredFriends(ctx),
                websiteInviteUrl = siteUrl,
                onOpenWebsite = { url ->
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { Toast.makeText(ctx, "Unable to open browser", Toast.LENGTH_SHORT).show() }
                }
            )
        }

        binding.rowAppUpdates.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            val cached = AppUpdateChecker.loadCachedResult(ctx, BuildConfig.VERSION_NAME)
            val openUpdateUrl: (String) -> Unit = { url ->
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }.onFailure {
                    Toast.makeText(ctx, "Unable to open browser", Toast.LENGTH_SHORT).show()
                }
            }
            val triggerLiveCheck: () -> Unit = {
                if (isAdded && !dbExecutor.isShutdown) {
                    _binding?.tvAppUpdatesSub?.text = "Checking GitHub Releases…"
                    AppUpdateChecker.checkNow(ctx, dbExecutor) { res ->
                        activity?.runOnUiThread {
                            if (_binding == null || !isAdded) return@runOnUiThread
                            refreshUi()
                            WaveyDialogs.showAppUpdateDialog(
                                context = requireContext(),
                                result = res,
                                currentVersion = BuildConfig.VERSION_NAME,
                                autoCheckEnabled = AppUpdateChecker.isAutoCheckEnabled(requireContext()),
                                onToggleAutoCheck = { enabled ->
                                    AppUpdateChecker.setAutoCheckEnabled(requireContext(), enabled)
                                    WaveyDialogs.showToast(
                                        requireContext(),
                                        if (enabled) "Auto update checks enabled" else "Auto update checks disabled"
                                    )
                                },
                                onCheckNow = {
                                    binding.rowAppUpdates.performClick()
                                },
                                onDownloadUrl = openUpdateUrl
                            )
                        }
                    }
                }
            }
            if (cached?.status == AppUpdateChecker.Status.UPDATE_AVAILABLE) {
                WaveyDialogs.showAppUpdateDialog(
                    context = ctx,
                    result = cached,
                    currentVersion = BuildConfig.VERSION_NAME,
                    autoCheckEnabled = AppUpdateChecker.isAutoCheckEnabled(ctx),
                    onToggleAutoCheck = { enabled ->
                        AppUpdateChecker.setAutoCheckEnabled(ctx, enabled)
                    },
                    onCheckNow = triggerLiveCheck,
                    onDownloadUrl = openUpdateUrl
                )
            } else {
                triggerLiveCheck()
            }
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

        val localRefId = ReferralManager.getOrCreateUserId(requireContext())
        val refPoints = ReferralManager.getPoints(requireContext())
        b.tvReferralPointsBadge.text = getString(R.string.referral_pts_fmt, refPoints)
        val refBy = ReferralManager.getVerifiedReferrer(requireContext())
        val refCount = ReferralManager.getReferredFriends(requireContext()).size
        b.tvReferralRewardsSub.text = when {
            refBy != null && refCount > 0 ->
                "ID: $localRefId • Referred by ${refBy.peerName} • $refCount friend(s) referred"
            refBy != null ->
                "ID: $localRefId • Verified by ${refBy.peerName} (${refBy.peerId})"
            refCount > 0 ->
                "ID: $localRefId • $refCount verified friend(s) referred (+10 pts each)"
            else ->
                getString(R.string.referrals_sub_fmt, localRefId)
        }

        val updateRes = AppUpdateChecker.loadCachedResult(requireContext(), BuildConfig.VERSION_NAME)
        val hasUpdate = updateRes?.status == AppUpdateChecker.Status.UPDATE_AVAILABLE
        b.cardAppUpdateBadge.visibility = if (hasUpdate) View.VISIBLE else View.GONE
        b.rowAppUpdates.setCardBackgroundColor(
            ContextCompat.getColor(
                requireContext(),
                if (hasUpdate) R.color.sw_pastel_amber else R.color.sw_surface_white
            )
        )
        b.rowAppUpdates.strokeColor = ContextCompat.getColor(
            requireContext(),
            if (hasUpdate) R.color.sw_coral_primary else R.color.sw_border_subtle
        )
        b.tvAppUpdatesSub.text = when (updateRes?.status) {
            AppUpdateChecker.Status.UPDATE_AVAILABLE ->
                getString(R.string.app_updates_sub_available_fmt, updateRes.latestVersion)
            AppUpdateChecker.Status.UP_TO_DATE ->
                getString(R.string.app_updates_sub_uptodate_fmt, BuildConfig.VERSION_NAME)
            else ->
                getString(R.string.app_updates_sub_default_fmt, BuildConfig.VERSION_NAME)
        }
        shell.refreshUpdateBadge()

        if (AppUpdateChecker.shouldAutoCheck(requireContext()) && !dbExecutor.isShutdown) {
            AppUpdateChecker.checkNow(requireContext(), dbExecutor) {
                activity?.runOnUiThread {
                    if (_binding != null && isAdded) refreshUi()
                }
            }
        }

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
