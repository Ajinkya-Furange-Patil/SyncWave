package com.syncwave.app.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.fragment.app.Fragment
import com.syncwave.app.R
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.databinding.FragmentStudioBinding
import com.syncwave.app.model.ShareMode
import com.syncwave.app.util.Constants

class StudioFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentStudioBinding? = null
    private val binding get() = _binding!!
    private val uiHandler = Handler(Looper.getMainLooper())
    private var maxOffsetMs = Constants.MAX_USER_OFFSET_MS
    private var pendingStaticPeaks: FloatArray? = null

    private val ticker = object : Runnable {
        override fun run() {
            val b = _binding ?: return
            val shell = activity as? MainShellActivity ?: return
            if (!shell.hasSelectedAudio) {
                b.waveformView.clearSignal()
                b.seekTrackProgress.progress = 0
                b.seekTrackProgress.max = 100
            } else if (shell.currentShareMode == ShareMode.LIVE_ANY_APP) {
                val peak = shell.coreService?.latestLivePeakRms()
                    ?: if (NativeAudioBridge.isLoaded) NativeAudioBridge.nativeGetLatestPeakRms() else 0
                b.waveformView.pushLivePeakRms(peak)
            } else {
                val player = shell.coreService?.localPlayer
                val dur = player?.durationMs() ?: 0
                val pos = player?.currentPositionMs() ?: 0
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
        pendingStaticPeaks?.let { binding.waveformView.setStaticPeaks(it) }

        val openSyncLab = View.OnClickListener {
            startActivity(android.content.Intent(requireContext(), SyncBenchmarkActivity::class.java))
        }
        binding.tvStudioDelayBanner.setOnClickListener(openSyncLab)
        binding.btnOpenSyncLab.setOnClickListener(openSyncLab)

        binding.fabPlayPause.setOnClickListener {
            if (!shell.app.meshManager.isHost) return@setOnClickListener
            val playing = shell.coreService?.localPlayer?.isPlaying() == true
            if (playing) {
                shell.triggerLocalPause()
                binding.fabPlayPause.setImageResource(R.drawable.ic_play)
            } else {
                shell.triggerLocalPlay()
                binding.fabPlayPause.setImageResource(R.drawable.ic_pause)
            }
        }

        binding.btnPrevTrack.setOnClickListener {
            if (shell.app.meshManager.isHost) {
                shell.triggerLocalSeek(0L)
            }
        }
        binding.btnNextTrack.setOnClickListener {
            shell.launchAudioPicker()
        }

        binding.seekTrackProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = Unit
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (shell.app.meshManager.isHost) {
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
                binding.tvSyncSliderHeader.text = "Sync Slider: ${if (offset >= 0) "+$offset" else "$offset"}ms"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val offset = (seekBar?.progress ?: maxOffsetMs) - maxOffsetMs
                applyUserOffset(offset)
            }
        })

        binding.btnDjAction.setOnClickListener {
            if (shell.app.meshManager.isHost) {
                shell.app.meshManager.djTokenManager.reclaimDjByAnchor(shell.app.meshManager)
            } else {
                shell.app.meshManager.requestDjRole(shell.currentShareMode)
            }
        }

        refreshUi()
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
        val peerCount = shell.latestPeers.size
        val inSession = teamCode.isNotBlank()

        // Honest banner with ZERO fake device counts or fake 3ms delay
        b.tvStudioDelayBanner.text = when {
            !inSession -> getString(R.string.studio_no_session)
            peerCount == 0 -> getString(R.string.studio_waiting_peers_fmt, teamCode)
            else -> {
                val measuredRtt = shell.latestPeers.map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
                    ?: shell.app.meshManager.clockSync.lastRttMs
                if (measuredRtt > 0L) {
                    getString(R.string.studio_status_fmt, peerCount + 1, measuredRtt)
                } else {
                    getString(R.string.studio_measuring_fmt, peerCount + 1)
                }
            }
        }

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
        val canControlLocal = isHost && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LOCAL_FILE
        b.fabPlayPause.isEnabled = canControlLocal
        b.fabPlayPause.alpha = if (canControlLocal) 1.0f else 0.45f
        b.seekTrackProgress.isEnabled = canControlLocal
        b.btnDjAction.visibility = if (inSession) View.VISIBLE else View.GONE
        b.btnDjAction.setText(if (isHost) R.string.reclaim_dj else R.string.request_dj)
        b.tvSilentRelayTip.visibility =
            if (isHost && shell.hasSelectedAudio && shell.currentShareMode == ShareMode.LIVE_ANY_APP) {
                View.VISIBLE
            } else {
                View.GONE
            }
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
        _binding = null
        super.onDestroyView()
    }
}
