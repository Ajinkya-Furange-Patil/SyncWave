package com.syncwave.app.cap

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.os.SystemClock
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.util.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency 48 kHz live microphone streamer for "Pass the Mic" (Phase 10.3)
 * with Push-to-Talk (PTT), hands-free Voice Activity Detection (VAD), and AGC.
 */
class MicCaptureEngine(
    private val clockSync: ClockSyncProtocol
) {
    private val dsp = VoiceDspProcessor()
    private val capturing = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null

    @Volatile
    var isPttPressed: Boolean = false
    @Volatile
    var isHandsFreeVad: Boolean = false
    @Volatile
    var isTransmittingVoice: Boolean = false
        private set
    @Volatile
    var latestPeakRms: Int = 0
        private set
    @Volatile
    var currentAgcGain: Float = 1.0f
        private set

    @SuppressLint("MissingPermission")
    fun start(
        streamId: Int,
        isAnchor: Boolean,
        relayAnchorIpv4NetOrder: Int,
        handsFreeDefault: Boolean = false,
        onVoiceActivityChanged: ((Boolean) -> Unit)? = null
    ): Boolean {
        stop()

        val monoSamples = Constants.FRAME_SAMPLES_PER_CHANNEL
        val minBuf = AudioRecord.getMinBufferSize(
            Constants.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(monoSamples * 4)

        val record = createBestMicRecord(minBuf) ?: return false
        audioRecord = record
        dsp.reset()
        isPttPressed = false
        isHandsFreeVad = handsFreeDefault
        isTransmittingVoice = false
        latestPeakRms = 0

        capturing.set(true)
        record.startRecording()

        val targetIp = if (isAnchor) 0 else relayAnchorIpv4NetOrder
        val directStereo = ByteBuffer.allocateDirect(monoSamples * 4).order(ByteOrder.nativeOrder())
        val monoBuf = ShortArray(monoSamples)

        captureThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var frameSeq = 0
            var wasTransmitting = false

            while (capturing.get()) {
                val readSamples = record.read(monoBuf, 0, monoSamples, AudioRecord.READ_BLOCKING)
                if (readSamples != monoSamples) continue

                val res = dsp.processMonoToStereo(
                    monoIn = monoBuf,
                    sampleCount = monoSamples,
                    stereoOut = directStereo,
                    pttPressed = isPttPressed,
                    handsFreeVadEnabled = isHandsFreeVad
                )
                currentAgcGain = res.agcGain
                latestPeakRms = if (res.isVoiceActive) res.outputPeak else 0
                isTransmittingVoice = res.isVoiceActive

                val nowElapsed = SystemClock.elapsedRealtime()
                val captureAnchorTs = if (isAnchor) nowElapsed else clockSync.toAnchorCaptureTime(nowElapsed)

                if (res.isVoiceActive) {
                    val flags = if (!wasTransmitting) 0x01 else 0x00
                    directStereo.rewind()
                    NativeAudioBridge.nativeSendAudioFrame(
                        directStereo,
                        streamId,
                        frameSeq++,
                        captureAnchorTs,
                        flags,
                        targetIp
                    )
                    if (!wasTransmitting) {
                        wasTransmitting = true
                        onVoiceActivityChanged?.invoke(true)
                    }
                } else if (wasTransmitting) {
                    wasTransmitting = false
                    directStereo.rewind()
                    NativeAudioBridge.nativeSendAudioFrame(
                        directStereo,
                        streamId,
                        frameSeq++,
                        captureAnchorTs,
                        0x02, // kFlagSilence
                        targetIp
                    )
                    onVoiceActivityChanged?.invoke(false)
                }
            }
        }, "SyncWaveMicThread").apply { start() }

        return true
    }

    fun stop() {
        capturing.set(false)
        isTransmittingVoice = false
        latestPeakRms = 0
        captureThread?.join(400)
        captureThread = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
    }

    @SuppressLint("MissingPermission")
    private fun createBestMicRecord(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(src)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(Constants.SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .build()
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }
}
