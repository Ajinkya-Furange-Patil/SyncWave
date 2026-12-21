package com.syncwave.app.cap

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import com.syncwave.app.util.Constants
import kotlin.math.abs

class AudioSourceMonitor(
    context: Context,
    private val listener: SourceListener
) {
    interface SourceListener {
        fun onActiveMediaDetected(active: Boolean)
        fun onSilenceStandbyEntered()
        fun onCaptureBlockedByOsPolicy(durationMs: Long)
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false

    @Volatile
    var isSystemMediaActive: Boolean = false
        private set

    @Volatile
    var currentSourceLabel: String = "System Audio (Live)"

    private var consecutiveSilentFrames = 0
    private var consecutiveZeroActiveFrames = 0
    private var inSilenceStandby = false
    private var blockedReported = false
    private var blockDetectionStartMs = 0L

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val active = configs?.any { cfg ->
                val usage = cfg.audioAttributes.usage
                usage == AudioAttributes.USAGE_MEDIA ||
                    usage == AudioAttributes.USAGE_GAME ||
                    usage == AudioAttributes.USAGE_UNKNOWN
            } == true
            isSystemMediaActive = active
            if (!active) {
                blockedReported = false
                consecutiveZeroActiveFrames = 0
            }
            listener.onActiveMediaDetected(active)
        }
    }

    fun start() {
        if (registered) return
        audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
        registered = true
    }

    fun stop() {
        if (!registered) return
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        registered = false
        resetCounters()
    }

    // Returns true if frame should be transmitted (or silence marker emitted), false to skip in standby
    fun inspectFrame(pcmBytes: ByteArray, lengthBytes: Int): FrameDecision {
        var maxSample = 0
        var idx = 0
        while (idx + 1 < lengthBytes) {
            val lo = pcmBytes[idx].toInt() and 0xFF
            val hi = pcmBytes[idx + 1].toInt()
            val sample = (hi shl 8) or lo
            val a = abs(sample)
            if (a > maxSample) maxSample = a
            idx += 2
        }

        // AMB-10 / TRD-CAP-04: Detect OS-enforced DRM / VoIP call silence (>= 2,000ms = 100 frames)
        if (isSystemMediaActive && maxSample == 0) {
            if (consecutiveZeroActiveFrames == 0) {
                blockDetectionStartMs = System.currentTimeMillis()
            }
            consecutiveZeroActiveFrames++
            if (consecutiveZeroActiveFrames >= 100 && !blockedReported) {
                blockedReported = true
                val blockDurationMs = System.currentTimeMillis() - blockDetectionStartMs
                listener.onCaptureBlockedByOsPolicy(blockDurationMs)
            }
        } else if (maxSample > 0) {
            consecutiveZeroActiveFrames = 0
            blockedReported = false
            blockDetectionStartMs = 0L
        }

        if (maxSample <= Constants.SILENCE_THRESHOLD_PCM && !isSystemMediaActive) {
            consecutiveSilentFrames++
            if (consecutiveSilentFrames == 75 && !inSilenceStandby) { // 1,500ms
                inSilenceStandby = true
                listener.onSilenceStandbyEntered()
                return FrameDecision.EMIT_SILENCE_MARKER
            }
            if (inSilenceStandby) {
                return FrameDecision.STANDBY_SKIP
            }
        } else {
            consecutiveSilentFrames = 0
            if (inSilenceStandby) {
                inSilenceStandby = false
                return FrameDecision.RESUMED_ACTIVE
            }
        }
        return FrameDecision.ACTIVE
    }

    fun resetCounters() {
        consecutiveSilentFrames = 0
        consecutiveZeroActiveFrames = 0
        inSilenceStandby = false
        blockedReported = false
        blockDetectionStartMs = 0L
    }

    enum class FrameDecision {
        ACTIVE,
        RESUMED_ACTIVE,
        EMIT_SILENCE_MARKER,
        STANDBY_SKIP
    }
}
