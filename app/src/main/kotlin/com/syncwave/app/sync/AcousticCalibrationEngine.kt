package com.syncwave.app.sync

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.util.Constants
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AcousticGrade(val letter: String, val label: String) {
    A("A", "Excellent (< 5 ms)"),
    B("B", "Very Good (<= 15 ms)"),
    C("C", "Good (<= 25 ms)"),
    D("D", "Fair (Calibrate)"),
    F("F", "Needs Calibration");

    companion object {
        fun fromAbsSkewMs(skewMs: Long): AcousticGrade {
            val mag = abs(skewMs)
            return when {
                mag <= 5L -> A
                mag <= 15L -> B
                mag <= 25L -> C
                mag <= 45L -> D
                else -> F
            }
        }
    }
}

data class CalibrationOutcome(
    val success: Boolean,
    val measuredOffsetMs: Int,
    val confidenceRatio: Float,
    val waveformEnvelope: FloatArray,
    val message: String
)

/**
 * Coordinates acoustic LFM chirp recording (1-4 kHz) and C++ cross-correlation analysis
 * to measure hardware DAC / Speaker / Bluetooth acoustic skew (Phase 11.1 / 11.5).
 */
object AcousticCalibrationEngine {

    private const val SAMPLE_RATE = 48_000
    private const val RECORD_DURATION_MS = 1_100
    private const val RECORD_SAMPLES = (SAMPLE_RATE * RECORD_DURATION_MS) / 1000 // 52,800 samples
    private const val EXPECTED_TRIGGER_OFFSET_SAMPLES = (SAMPLE_RATE * 200) / 1000 // 200 ms anchor pre-roll

    @SuppressLint("MissingPermission")
    fun captureAndAnalyze(
        playSelfChirp: Boolean,
        targetPlayAnchorElapsedMs: Long? = null,
        clockSync: ClockSyncProtocol? = null
    ): CalibrationOutcome {
        if (!NativeAudioBridge.isLoaded) {
            return CalibrationOutcome(
                success = false,
                measuredOffsetMs = 0,
                confidenceRatio = 0f,
                waveformEnvelope = FloatArray(48),
                message = "Native audio engine unavailable"
            )
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(RECORD_SAMPLES * 2)

        val recorder = runCatching {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .build()
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            ?: runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .build()
            }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }

        if (recorder == null) {
            return CalibrationOutcome(
                success = false,
                measuredOffsetMs = 0,
                confidenceRatio = 0f,
                waveformEnvelope = FloatArray(48),
                message = "Microphone unavailable — grant Mic permission cleanly"
            )
        }

        val captured = ShortArray(RECORD_SAMPLES)
        var chirpTriggered = false
        try {
            recorder.startRecording()
            val startElapsed = SystemClock.elapsedRealtime()
            val targetLocalPlay = when {
                targetPlayAnchorElapsedMs != null && clockSync != null ->
                    clockSync.toPeerTargetElapsed(targetPlayAnchorElapsedMs)
                else -> startElapsed + 200L
            }

            var written = 0
            while (written < RECORD_SAMPLES) {
                if (playSelfChirp && !chirpTriggered && SystemClock.elapsedRealtime() >= targetLocalPlay) {
                    chirpTriggered = true
                    NativeAudioBridge.nativePlayCalibrationChirp()
                }
                val toRead = minOf(960, RECORD_SAMPLES - written)
                val r = recorder.read(captured, written, toRead, AudioRecord.READ_BLOCKING)
                if (r > 0) written += r else break
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val raw = NativeAudioBridge.nativeAnalyzeCalibrationRecording(
            captured,
            EXPECTED_TRIGGER_OFFSET_SAMPLES
        ) ?: return CalibrationOutcome(
            success = false,
            measuredOffsetMs = 0,
            confidenceRatio = 0f,
            waveformEnvelope = computeNormalizedEnvelope(captured),
            message = "Calibration analysis failed"
        )

        val confidence = raw.getOrElse(1) { 0f }
        val offsetMs = raw.getOrElse(2) { 0f }
        return evaluateOffsetResult(
            confidence = confidence,
            rawOffsetMs = offsetMs,
            envelope = computeNormalizedEnvelope(captured)
        )
    }

    fun evaluateOffsetResult(
        confidence: Float,
        rawOffsetMs: Float,
        envelope: FloatArray = FloatArray(48)
    ): CalibrationOutcome {
        if (confidence < Constants.CALIBRATION_MIN_CONFIDENCE) {
            return CalibrationOutcome(
                success = false,
                measuredOffsetMs = 0,
                confidenceRatio = confidence,
                waveformEnvelope = envelope,
                message = "Too much background noise — place phones close in a quiet spot and retry"
            )
        }
        // Negative offset shifts future scheduled playback earlier to align late speakers/BT
        val clamped = (-rawOffsetMs).roundToInt().coerceIn(-Constants.MAX_EXTENDED_OFFSET_MS, Constants.MAX_EXTENDED_OFFSET_MS)
        return CalibrationOutcome(
            success = true,
            measuredOffsetMs = clamped,
            confidenceRatio = confidence,
            waveformEnvelope = envelope,
            message = "Calibrated ${if (clamped >= 0) "+$clamped" else "$clamped"} ms (Signal %.1fx)".format(confidence)
        )
    }

    fun computeNormalizedEnvelope(samples: ShortArray, buckets: Int = 48): FloatArray {
        if (samples.isEmpty() || buckets <= 0) return FloatArray(buckets.coerceAtLeast(1))
        val out = FloatArray(buckets)
        val stride = (samples.size / buckets).coerceAtLeast(1)
        var maxVal = 1f
        for (b in 0 until buckets) {
            val start = b * stride
            val end = minOf(samples.size, start + stride)
            var peak = 0
            for (i in start until end) {
                val a = abs(samples[i].toInt())
                if (a > peak) peak = a
            }
            out[b] = peak.toFloat()
            if (out[b] > maxVal) maxVal = out[b]
        }
        for (b in 0 until buckets) {
            out[b] = (out[b] / maxVal).coerceIn(0.05f, 1.0f)
        }
        return out
    }
}
