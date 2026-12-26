package com.syncwave.app.cap

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.util.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

@RequiresApi(Build.VERSION_CODES.Q)
class UniversalCaptureEngine(
    private val sourceMonitor: AudioSourceMonitor,
    private val clockSync: ClockSyncProtocol
) {
    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private val capturing = AtomicBoolean(false)
    private var captureThread: Thread? = null

    private var activeStreamId = 1
    private var targetIpv4NetOrder = 0
    private var isAnchorBroadcaster = true

    @Volatile
    var latestCapturedPeakRms: Int = 0
        private set

    @Volatile
    var isBroadcastPaused: Boolean = false

    @SuppressLint("MissingPermission")
    fun startCapture(
        projection: MediaProjection,
        streamId: Int,
        isAnchor: Boolean,
        relayAnchorIpv4NetOrder: Int,
        onStreamResumed: () -> Unit,
        onStreamSilenced: () -> Unit,
        onPcmFrame: ((ByteArray, Int) -> Unit)? = null
    ): Boolean {
        stopCapture()

        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .excludeUid(Process.myUid()) // Prevent self-capture echo loop (TRD-CAP-01)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(Constants.SAMPLE_RATE_HZ)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()

        val frameBytes = Constants.FRAME_SAMPLES_PER_CHANNEL * 4 // 960 * 2ch * 2B = 3840 bytes
        val minBuf = AudioRecord.getMinBufferSize(
            Constants.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        val record = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuf, frameBytes * 4))
            .setAudioPlaybackCaptureConfig(config)
            .build()

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }

        mediaProjection = projection
        audioRecord = record
        activeStreamId = streamId
        isAnchorBroadcaster = isAnchor
        targetIpv4NetOrder = if (isAnchor) 0 else relayAnchorIpv4NetOrder
        latestCapturedPeakRms = 0

        sourceMonitor.resetCounters()
        isBroadcastPaused = false
        capturing.set(true)
        record.startRecording()

        captureThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val directBuf = ByteBuffer.allocateDirect(frameBytes).order(ByteOrder.nativeOrder())
            val scratchBytes = ByteArray(frameBytes)
            var frameSeq = 0
            var announcedInitialActive = false

            while (capturing.get()) {
                directBuf.clear()
                val read = record.read(directBuf, frameBytes, AudioRecord.READ_BLOCKING)
                if (read != frameBytes) continue

                directBuf.rewind()
                directBuf.get(scratchBytes, 0, frameBytes)

                val framePeak = if (isBroadcastPaused) 0 else computePeakSample(scratchBytes, frameBytes)
                if (isBroadcastPaused) {
                    latestCapturedPeakRms = 0
                    continue
                }
                val decision = sourceMonitor.inspectFrame(scratchBytes, frameBytes)
                if (decision == AudioSourceMonitor.FrameDecision.STANDBY_SKIP) {
                    latestCapturedPeakRms = 0
                    continue
                }
                if (decision == AudioSourceMonitor.FrameDecision.EMIT_SILENCE_MARKER) {
                    latestCapturedPeakRms = 0
                } else {
                    latestCapturedPeakRms = framePeak
                }

                val isFirstActiveFrame = !announcedInitialActive &&
                    framePeak > Constants.SILENCE_THRESHOLD_PCM &&
                    decision != AudioSourceMonitor.FrameDecision.EMIT_SILENCE_MARKER

                if (decision == AudioSourceMonitor.FrameDecision.RESUMED_ACTIVE || isFirstActiveFrame) {
                    announcedInitialActive = true
                    onStreamResumed()
                }

                val flags = when (decision) {
                    AudioSourceMonitor.FrameDecision.EMIT_SILENCE_MARKER -> {
                        onStreamSilenced()
                        0x02 // kFlagSilence
                    }
                    AudioSourceMonitor.FrameDecision.RESUMED_ACTIVE -> 0x01 // kFlagStreamStart
                    else -> if (isFirstActiveFrame) 0x01 else 0x00
                }

                val nowElapsed = SystemClock.elapsedRealtime()
                val captureAnchorTs = if (isAnchorBroadcaster) {
                    nowElapsed
                } else {
                    // TRD-DJ-03: Member DJ converts local capture timestamp to Anchor clock
                    clockSync.toAnchorCaptureTime(nowElapsed)
                }

                onPcmFrame?.invoke(scratchBytes, frameBytes)

                directBuf.rewind()
                NativeAudioBridge.nativeSendAudioFrame(
                    directBuf,
                    activeStreamId,
                    frameSeq++,
                    captureAnchorTs,
                    flags,
                    targetIpv4NetOrder
                )
            }
        }, "SyncWaveCaptureThread").apply { start() }

        return true
    }

    fun stopCapture() {
        capturing.set(false)
        isBroadcastPaused = false
        latestCapturedPeakRms = 0
        captureThread?.join(500)
        captureThread = null

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        // TRD-DJ-04: Always stop MediaProjection cleanly on yield/end (single-use on API 34+)
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun computePeakSample(pcmBytes: ByteArray, lengthBytes: Int): Int {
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
        return maxSample
    }
}
