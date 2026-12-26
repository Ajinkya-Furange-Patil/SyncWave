package com.syncwave.app.cap

import java.nio.ByteBuffer
import kotlin.math.sqrt

data class VoiceFrameAnalysis(
    val inputRms: Int,
    val outputPeak: Int,
    val agcGain: Float,
    val isVoiceActive: Boolean
)

/**
 * Pure-Kotlin real-time Microphone DSP processor (Phase 10.3 Pass the Mic):
 * - Voice Activity Detection (VAD) with noise threshold + hangover holdover frames
 * - Smooth Automatic Gain Control (AGC) normalizing soft voices up cleanly with soft clipping
 */
class VoiceDspProcessor(
    private val vadThresholdRms: Int = 420,
    private val hangoverLimitFrames: Int = 15, // 300 ms @ 20 ms/frame
    private val targetRms: Float = 5_500f,
    private val minGain: Float = 1.0f,
    private val maxGain: Float = 4.0f
) {
    private var currentGain: Float = 1.5f
    private var hangoverCounter: Int = 0
    private var gateOpen: Boolean = false

    fun reset() {
        currentGain = 1.5f
        hangoverCounter = 0
        gateOpen = false
    }

    /**
     * Analyzes [sampleCount] mono PCM16 samples from [monoIn], applies AGC, writes stereo PCM16
     * frames into [stereoOut] (2 * [sampleCount] shorts), and evaluates VAD or PTT override.
     */
    fun processMonoToStereo(
        monoIn: ShortArray,
        sampleCount: Int,
        stereoOut: ByteBuffer,
        pttPressed: Boolean,
        handsFreeVadEnabled: Boolean
    ): VoiceFrameAnalysis {
        if (sampleCount <= 0) {
            return VoiceFrameAnalysis(0, 0, currentGain, false)
        }
        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            val s = monoIn[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / sampleCount.toDouble()).toInt()

        val activeVoice = when {
            pttPressed -> {
                gateOpen = true
                hangoverCounter = hangoverLimitFrames
                true
            }
            handsFreeVadEnabled -> {
                if (rms >= vadThresholdRms) {
                    gateOpen = true
                    hangoverCounter = hangoverLimitFrames
                } else if (hangoverCounter > 0) {
                    hangoverCounter -= 1
                } else {
                    gateOpen = false
                }
                gateOpen
            }
            else -> {
                gateOpen = false
                hangoverCounter = 0
                false
            }
        }

        // Smooth AGC adaptation only when speech is active above noise floor
        if (activeVoice && rms > 120) {
            val desired = (targetRms / rms.toFloat()).coerceIn(minGain, maxGain)
            val rate = if (desired < currentGain) 0.25f else 0.08f // fast attack, gentle release
            currentGain = currentGain + (desired - currentGain) * rate
        }

        stereoOut.clear()
        var outPeak = 0
        if (!activeVoice) {
            for (i in 0 until sampleCount) {
                stereoOut.putShort(0)
                stereoOut.putShort(0)
            }
        } else {
            for (i in 0 until sampleCount) {
                val scaled = (monoIn[i].toFloat() * currentGain)
                val clamped = softClipPcm16(scaled)
                val absV = kotlin.math.abs(clamped.toInt())
                if (absV > outPeak) outPeak = absV
                stereoOut.putShort(clamped)
                stereoOut.putShort(clamped)
            }
        }
        stereoOut.flip()
        return VoiceFrameAnalysis(
            inputRms = rms,
            outputPeak = outPeak,
            agcGain = currentGain,
            isVoiceActive = activeVoice
        )
    }

    private fun softClipPcm16(sample: Float): Short {
        val limited = when {
            sample > 28_000f -> 28_000f + (sample - 28_000f) * 0.2f
            sample < -28_000f -> -28_000f + (sample + 28_000f) * 0.2f
            else -> sample
        }
        return limited.coerceIn(-32_767f, 32_767f).toInt().toShort()
    }
}
