package com.syncwave.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

object WaveformExtractor {

    private const val SAMPLE_SLOTS = 64

    fun extractPeaks(context: Context, uri: Uri, bucketCount: Int = 96): FloatArray {
        val count = bucketCount.coerceAtLeast(24)
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var audioFormat: MediaFormat? = null
            var durationUs = 0L
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    audioFormat = fmt
                    durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        fmt.getLong(MediaFormat.KEY_DURATION)
                    } else 0L
                    break
                }
            }
            if (audioTrack < 0 || audioFormat == null || durationUs <= 0L) {
                return FloatArray(0)
            }
            extractor.selectTrack(audioTrack)

            val raw = decodeSampledRms(extractor, audioFormat, durationUs, count)
            normalizeAndSmooth(raw, count)
        } catch (_: Exception) {
            FloatArray(0)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun decodeSampledRms(
        extractor: MediaExtractor,
        format: MediaFormat,
        durationUs: Long,
        bucketCount: Int
    ): FloatArray {
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime == "audio/raw") {
            return readRawPcmRms(extractor, durationUs, bucketCount)
        }

        val slots = minOf(bucketCount, SAMPLE_SLOTS)
        val slotRms = FloatArray(slots)
        var codec: MediaCodec? = null
        try {
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var encodingBits = 16
            var sawAnyPcm = false
            val stepUs = maxOf(1L, durationUs / slots)

            for (s in 0 until slots) {
                extractor.seekTo(s * stepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var fedFrames = 0
                var sumSq = 0.0
                var sampleCount = 0

                for (attempt in 0 until 8) {
                    if (fedFrames < 2) {
                        val inIdx = codec.dequeueInputBuffer(4_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val readSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (readSize > 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    readSize,
                                    extractor.sampleTime.coerceAtLeast(0L),
                                    0
                                )
                                extractor.advance()
                                fedFrames++
                            } else {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 6_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFmt = codec.outputFormat
                        val enc = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else AudioFormat.ENCODING_PCM_16BIT
                        encodingBits = if (enc == AudioFormat.ENCODING_PCM_8BIT) 8 else 16
                    } else if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            if (encodingBits == 16) {
                                val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val n = minOf(shorts.remaining(), 2048)
                                for (k in 0 until n) {
                                    val v = shorts.get() / 32768.0
                                    sumSq += v * v
                                    sampleCount++
                                }
                            } else {
                                val n = minOf(outBuf.remaining(), 2048)
                                for (k in 0 until n) {
                                    val v = ((outBuf.get().toInt() and 0xFF) - 128) / 128.0
                                    sumSq += v * v
                                    sampleCount++
                                }
                            }
                            sawAnyPcm = true
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (sampleCount >= 1024) break
                    }
                }

                slotRms[s] = if (sampleCount > 0) sqrt(sumSq / sampleCount).toFloat() else 0f
            }

            if (!sawAnyPcm) return FloatArray(0)
        } catch (_: Throwable) {
            return FloatArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
        }

        if (slots == bucketCount) return slotRms
        return FloatArray(bucketCount) { i ->
            val pos = (i.toFloat() * (slots - 1)) / (bucketCount - 1).coerceAtLeast(1)
            val lo = pos.toInt().coerceIn(0, slots - 1)
            val hi = (lo + 1).coerceIn(0, slots - 1)
            val frac = pos - lo
            slotRms[lo] * (1f - frac) + slotRms[hi] * frac
        }
    }

    private fun readRawPcmRms(
        extractor: MediaExtractor,
        durationUs: Long,
        bucketCount: Int
    ): FloatArray {
        val raw = FloatArray(bucketCount)
        val buf = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
        val stepUs = maxOf(1L, durationUs / bucketCount)
        for (b in 0 until bucketCount) {
            extractor.seekTo(b * stepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            buf.clear()
            val size = extractor.readSampleData(buf, 0)
            if (size >= 2) {
                buf.rewind()
                var sumSq = 0.0
                val n = minOf(size / 2, 1024)
                for (k in 0 until n) {
                    val v = buf.short / 32768.0
                    sumSq += v * v
                }
                raw[b] = if (n > 0) sqrt(sumSq / n).toFloat() else 0f
            }
        }
        return raw
    }

    private fun normalizeAndSmooth(raw: FloatArray, bucketCount: Int): FloatArray {
        if (raw.isEmpty()) return FloatArray(0)
        val sorted = raw.filter { it > 0.002f }.sorted()
        if (sorted.isEmpty()) {
            // Subtle calm wave fallback if metadata had silent gaps only
            return FloatArray(bucketCount) { idx ->
                val phase = (idx.toFloat() / bucketCount) * 6.283f * 3f
                (0.24f + 0.14f * abs(kotlin.math.sin(phase)))
            }
        }
        val p95 = sorted[(sorted.size * 95 / 100).coerceIn(0, sorted.lastIndex)].coerceAtLeast(0.05f)
        val scaled = FloatArray(raw.size) { i ->
            val ratio = (raw[i] / p95).coerceIn(0f, 1.35f)
            // Soft perceptual knee keeps loudness variations natural in [0.10..0.88]
            val curved = kotlin.math.tanh(ratio.toDouble() * 1.15).toFloat()
            (0.08f + 0.80f * curved).coerceIn(0.08f, 0.88f)
        }
        return FloatArray(scaled.size) { i ->
            val left = scaled[(i - 1).coerceAtLeast(0)]
            val mid = scaled[i]
            val right = scaled[(i + 1).coerceAtMost(scaled.lastIndex)]
            (0.22f * left + 0.56f * mid + 0.22f * right).coerceIn(0.08f, 0.88f)
        }
    }
}
