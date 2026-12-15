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
            if (shell.currentShareMode == ShareMode.LIVE_ANY_APP) {
                b.waveformView.pushLivePeakRms(NativeAudioBridge.nativeGetLatestPeakRms())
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
        pendingStaticPeaks = peaks
        _binding?.waveformView?.setStaticPeaks(peaks)
    }

    private fun applyUserOffset(offsetMs: Int) {
        val shell = activity as? MainShellActivity ?: return
        val theta = shell.app.meshManager.clockSync.thetaMs
        val jitter = shell.getSharedPreferences(Constants.PREFS_NAME, 0)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        NativeAudioBridge.nativeSetSyncParams(theta, jitter, offsetMs)
        shell.coreService?.localPlayer?.setUserOffsetMs(offsetMs)
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val totalDevices = shell.latestPeers.size + 1
        val avgRtt = shell.latestPeers.maxOfOrNull { it.syncRttMs } ?: 3L
        b.tvStudioDelayBanner.text = getString(R.string.studio_status_fmt, totalDevices, avgRtt)
        b.tvActiveDjSource.text = getString(R.string.active_dj_fmt, shell.activeDjLabel, shell.activeSourceLabel)
        b.tvStudioTrackTitle.text = shell.activeTrackTitle

        val isHost = shell.app.meshManager.isHost
        b.fabPlayPause.isEnabled = isHost
        b.seekTrackProgress.isEnabled = isHost
        b.btnDjAction.setText(if (isHost) R.string.reclaim_dj else R.string.request_dj)
        b.tvSilentRelayTip.visibility =
            if (isHost && shell.currentShareMode == ShareMode.LIVE_ANY_APP) View.VISIBLE else View.GONE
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
