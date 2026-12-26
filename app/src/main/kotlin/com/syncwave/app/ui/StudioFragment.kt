package com.syncwave.app.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.syncwave.app.R
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.databinding.FragmentStudioBinding
import com.syncwave.app.model.ShareMode
import com.syncwave.app.sync.QualityTier
import com.syncwave.app.ui.widget.ReliabilityBannerManager
import com.syncwave.app.util.Constants

class StudioFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentStudioBinding? = null
    private val binding get() = _binding!!
    private val uiHandler = Handler(Looper.getMainLooper())
    private var bannerManager: ReliabilityBannerManager? = null
    private var maxOffsetMs = Constants.MAX_USER_OFFSET_MS
    private var pendingStaticPeaks: FloatArray? = null
    private var timingDrawerExpanded = false
    private var suppressSilentDiscoChip = false

    private val ticker = object : Runnable {
        override fun run() {
            val b = _binding ?: return
            val shell = activity as? MainShellActivity ?: return
            if (!shell.hasSelectedAudio) {
                b.waveformView.clearSignal()
                b.seekTrackProgress.progress = 0
                b.seekTrackProgress.max = 100
                b.fabPlayPause.setImageResource(R.drawable.ic_play)
            } else if (shell.currentShareMode == ShareMode.LIVE_ANY_APP ||
                shell.currentShareMode == ShareMode.LIVE_MIC
            ) {
                val peak = shell.coreService?.latestLivePeakRms()
                    ?: if (NativeAudioBridge.isLoaded) NativeAudioBridge.nativeGetLatestPeakRms() else 0
                b.waveformView.pushLivePeakRms(peak)
                val playing = shell.isAudioCurrentlyPlayingLocally()
                b.fabPlayPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
            } else {
                val player = shell.coreService?.localPlayer
                val dur = player?.durationMs() ?: 0
                val pos = player?.currentPositionMs() ?: 0
                val playing = shell.isAudioCurrentlyPlayingLocally()
                b.fabPlayPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                if (dur > 0) {
                    b.seekTrackProgress.max = dur
                    b.seekTrackProgress.progress = pos
                    b.waveformView.setProgressRatio(pos.toFloat() / dur.toFloat())
                }
            }
            uiHandler.postDelayed(this, 33L) // ~30 FPS (TRD-AUDIO-08)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStudioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = requireActivity() as MainShellActivity
        bannerManager = ReliabilityBannerManager(requireContext(), binding.bannerContainerStudio)
        pendingStaticPeaks?.let { binding.waveformView.setStaticPeaks(it) }

        val openSyncLab = View.OnClickListener {
            startActivity(android.content.Intent(requireContext(), SyncBenchmarkActivity::class.java))
        }
        binding.tvStudioDelayBanner.setOnClickListener(openSyncLab)
        binding.btnOpenSyncLab.setOnClickListener(openSyncLab)
        binding.tvToggleTimingDrawer.setOnClickListener {
            timingDrawerExpanded = !timingDrawerExpanded
            refreshUi()
        }

        binding.fabPlayPause.setOnClickListener {
            if (!shell.hasSelectedAudio) return@setOnClickListener
            val mesh = shell.app.meshManager
            if (mesh.isLocalActiveDj()) {
                if (shell.currentShareMode == ShareMode.LOCAL_FILE) {
                    if (shell.isAudioCurrentlyPlayingLocally()) {
                        shell.triggerLocalPause()
                    } else {
                        shell.triggerLocalPlay()
                    }
                } else {
                    val currentlyPaused = shell.coreService?.isLiveBroadcastPaused() == true
                    shell.coreService?.setLiveBroadcastPaused(!currentlyPaused)
                    com.syncwave.app.ui.widget.WaveyDialogs.showToast(
                        requireContext(),
                        if (!currentlyPaused) "Paused room broadcast" else "Resumed room broadcast"
                    )
                }
            } else {
                if (shell.isListenerPausedLocally()) {
                    shell.resumeListenerLocally()
                    com.syncwave.app.ui.widget.WaveyDialogs.showToast(requireContext(), "Resumed in sync")
                } else {
                    com.syncwave.app.ui.widget.WaveyDialogs.showPauseScopeDialog(
                        context = requireContext(),
                        onPauseOnlyForMe = {
                            shell.pauseListenerLocally()
                            com.syncwave.app.ui.widget.WaveyDialogs.showToast(
                                requireContext(),
                                "Paused on this phone only"
                            )
                            refreshUi()
                        },
                        onAskHostPauseAll = {
                            mesh.requestPauseAllFromHost()
                            com.syncwave.app.ui.widget.WaveyDialogs.showToast(
                                requireContext(),
                                "Pause-all request sent to Host"
                            )
                        }
                    )
                }
            }
            refreshUi()
        }

        binding.btnStopPlayback.setOnClickListener {
            if (!shell.hasSelectedAudio) return@setOnClickListener
            if (shell.app.meshManager.isLocalActiveDj()) {
                if (shell.currentShareMode == ShareMode.LOCAL_FILE) {
                    shell.triggerLocalStop()
                } else {
                    shell.stopHostLiveBroadcast()
                }
            } else {
                shell.stopListenerLocally()
            }
            refreshUi()
        }

        binding.seekTrackProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = Unit
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (shell.app.meshManager.isLocalActiveDj()) {
                    shell.triggerLocalSeek((seekBar?.progress ?: 0).toLong())
                }
            }
        })

        binding.chipExtendedBtOffset.setOnCheckedChangeListener { _, checked ->
            maxOffsetMs = if (checked) Constants.MAX_EXTENDED_OFFSET_MS else Constants.MAX_USER_OFFSET_MS
            binding.seekSyncOffset.max = maxOffsetMs * 2
            binding.seekSyncOffset.progress = maxOffsetMs
            binding.tvSyncMin.text = "-${maxOffsetMs}ms"
            binding.tvSyncMax.text = "+${maxOffsetMs}ms"
            applyUserOffset(0)
        }

        binding.seekSyncOffset.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val offset = progress - maxOffsetMs
                binding.tvSyncSliderHeader.text = "Timing Adjust: ${if (offset >= 0) "+$offset" else "$offset"}ms"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val offset = (seekBar?.progress ?: maxOffsetMs) - maxOffsetMs
                applyUserOffset(offset)
            }
        })

        binding.btnDjAction.setOnClickListener {
            val mesh = shell.app.meshManager
            when {
                mesh.isHost && !mesh.isLocalActiveDj() -> {
                    mesh.djTokenManager.reclaimDjByAnchor(mesh)
                }
                mesh.isHost && mesh.isLocalActiveDj() -> {
                    com.syncwave.app.ui.widget.WaveyDialogs.showDjSourceChooser(
                        context = requireContext(),
                        canCaptureAppSound = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q,
                        onPickAppSound = { shell.startLiveAnyAppHost() },
                        onPickMusicFile = { shell.launchAudioPicker() },
                        onPickPassMic = { shell.startPassTheMicHost() },
                        onCancel = {}
                    )
                }
                mesh.isLocalActiveDj() -> {
                    shell.yieldDjControlToHost()
                }
                else -> {
                    mesh.requestDjRole(shell.currentShareMode)
                    com.syncwave.app.ui.widget.WaveyDialogs.showToast(
                        requireContext(),
                        "Request sent to Host"
                    )
                }
            }
        }

        setupMicPttControls(shell)

        refreshUi()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun setupMicPttControls(shell: MainShellActivity) {
        binding.btnMicPtt.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    shell.coreService?.setMicPttPressed(true)
                    binding.btnMicPtt.setText(R.string.mic_ptt_active)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    shell.coreService?.setMicPttPressed(false)
                    if (shell.coreService?.isMicHandsFree() != true) {
                        binding.btnMicPtt.setText(R.string.mic_ptt_hold)
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                    true
                }
                else -> false
            }
        }
        binding.chipMicHandsFree.setOnCheckedChangeListener { _, isChecked ->
            shell.coreService?.setMicHandsFree(isChecked)
            binding.btnMicPtt.setText(
                if (isChecked) R.string.mic_ptt_active else R.string.mic_ptt_hold
            )
        }
        binding.btnRunAcousticCal.setOnClickListener {
            shell.openCalibrationManager()
        }
        binding.chipSilentDisco.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSilentDiscoChip) return@setOnCheckedChangeListener
            shell.app.meshManager.setSilentDiscoMode(isChecked)
            shell.coreService?.enforceSilentDiscoPrivacyGain()
            refreshUi()
        }
    }

    fun updateStaticWaveform(peaks: FloatArray) {
        pendingStaticPeaks = if (peaks.isEmpty()) null else peaks
        if (peaks.isEmpty()) {
            _binding?.waveformView?.clearSignal()
        } else {
            _binding?.waveformView?.setStaticPeaks(peaks)
        }
    }

    fun clearAudioVisuals() {
        pendingStaticPeaks = null
        _binding?.waveformView?.clearSignal()
        _binding?.seekTrackProgress?.progress = 0
    }

    private fun applyUserOffset(offsetMs: Int) {
        val shell = activity as? MainShellActivity ?: return
        shell.app.meshManager.userOffsetMs = offsetMs
        val theta = shell.app.meshManager.clockSync.thetaMs
        val jitter = shell.getSharedPreferences(Constants.PREFS_NAME, 0)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        shell.app.meshManager.activeJitterMs = jitter
        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.nativeSetSyncParams(theta, jitter, offsetMs)
        }
        shell.coreService?.localPlayer?.setUserOffsetMs(offsetMs)
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val teamCode = shell.app.meshManager.currentTeamCode
        val peers = if (shell.latestPeers.isNotEmpty()) shell.latestPeers else shell.app.meshManager.getRoomRosterOrPeers()
        val peerCount = peers.size
        val inSession = teamCode.isNotBlank()

        if (shell.isReconnecting && inSession) {
            b.tvStudioDelayBanner.setBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.sw_status_warning)
            )
            b.tvStudioDelayBanner.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.sw_surface_white)
            )
            b.tvStudioDelayBanner.text = getString(
                R.string.studio_reconnecting_fmt,
                teamCode,
                shell.reconnectingAttempt.coerceAtLeast(1),
                shell.reconnectingMaxAttempts
            )
        } else if (shell.app.meshManager.isPrivacySpeakerMuted()) {
            b.tvStudioDelayBanner.setBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.sw_pastel_lavender)
            )
            b.tvStudioDelayBanner.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.sw_text_primary)
            )
            b.tvStudioDelayBanner.text = getString(R.string.silent_disco_muted_banner)
        } else {
            b.tvStudioDelayBanner.setBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.sw_coral_primary)
            )
            b.tvStudioDelayBanner.setTextColor(
                ContextCompat.getColor(context ?: return, R.color.sw_surface_white)
            )
            b.tvStudioDelayBanner.text = when {
                !inSession -> getString(R.string.studio_no_session)
                peerCount == 0 -> getString(R.string.studio_waiting_peers_fmt, teamCode)
                else -> {
                    val measuredRtt = peers.map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
                        ?: shell.app.meshManager.clockSync.lastRttMs
                    val baseStatus = if (measuredRtt > 0L) {
                        getString(R.string.studio_status_fmt, peerCount + 1, measuredRtt)
                    } else {
                        getString(R.string.studio_measuring_fmt, peerCount + 1)
                    }
                    val stability = shell.app.meshManager.latestStabilitySnapshot
                    if (stability.qualityTier == QualityTier.WEAK) {
                        "$baseStatus • ${stability.formatSummaryLabel()}"
                    } else {
                        baseStatus
                    }
                }
            }
        }

        if (shell.isCaptureBlocked && shell.currentShareMode == ShareMode.LIVE_ANY_APP) {
            bannerManager?.showCaptureBlockedBanner()
        } else {
            bannerManager?.hideCaptureBlockedBanner(permanent = false)
        }
        b.bannerContainerStudio.visibility =
            if (b.bannerContainerStudio.childCount > 0) View.VISIBLE else View.GONE

        b.tvActiveDjSource.text = when {
            !inSession && !shell.hasSelectedAudio -> getString(R.string.studio_idle_source)
            !shell.hasSelectedAudio -> getString(
                R.string.studio_waiting_audio_fmt,
                shell.activeDjLabel.ifBlank { "Host" }
            )
            else -> getString(
                R.string.active_dj_fmt,
                shell.activeDjLabel.ifBlank { "Host" },
                shell.activeSourceLabel.ifBlank { "Live Audio" }
            )
        }

        b.tvStudioTrackTitle.text = if (shell.hasSelectedAudio && shell.activeTrackTitle.isNotBlank()) {
            shell.activeTrackTitle
        } else {
            getString(R.string.studio_no_audio_title)
        }

        if (!shell.hasSelectedAudio) {
            b.waveformView.clearSignal()
        }

        val isHost = shell.app.meshManager.isHost
        val iAmDj = shell.app.meshManager.isLocalActiveDj()
        val hasAudio = shell.hasSelectedAudio
        val canSeekLocal = iAmDj && hasAudio && shell.currentShareMode == ShareMode.LOCAL_FILE
        b.fabPlayPause.isEnabled = hasAudio
        b.fabPlayPause.alpha = if (hasAudio) 1.0f else 0.45f
        b.fabPlayPause.setImageResource(
            if (hasAudio && shell.isAudioCurrentlyPlayingLocally()) R.drawable.ic_pause else R.drawable.ic_play
        )
        b.btnStopPlayback.isEnabled = hasAudio
        b.btnStopPlayback.alpha = if (hasAudio) 1.0f else 0.45f
        b.seekTrackProgress.isEnabled = canSeekLocal
        b.btnDjAction.visibility = if (inSession) View.VISIBLE else View.GONE
        b.btnDjAction.setText(
            when {
                isHost && !iAmDj -> R.string.reclaim_dj
                isHost && iAmDj -> R.string.switch_sound_source
                iAmDj -> R.string.member_give_back_turn
                else -> R.string.request_dj
            }
        )
        b.tvToggleTimingDrawer.text = if (timingDrawerExpanded) {
            "${getString(R.string.sync_timing_drawer_toggle)} ▲"
        } else {
            "${getString(R.string.sync_timing_drawer_toggle)} ▾"
        }
        b.cardSyncTimingDrawer.visibility = if (timingDrawerExpanded) View.VISIBLE else View.GONE
        b.tvSilentRelayTip.visibility =
            if (iAmDj && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LIVE_ANY_APP) {
                View.VISIBLE
            } else {
                View.GONE
            }
        b.llMicControls.visibility =
            if (iAmDj && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LIVE_MIC) {
                View.VISIBLE
            } else {
                View.GONE
            }
        b.chipMicHandsFree.isChecked = shell.coreService?.isMicHandsFree() == true
        suppressSilentDiscoChip = true
        b.chipSilentDisco.isChecked = shell.app.meshManager.silentDiscoEnabled
        suppressSilentDiscoChip = false
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(ticker)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroyView() {
        bannerManager?.cleanup()
        bannerManager = null
        _binding = null
        super.onDestroyView()
    }
}
