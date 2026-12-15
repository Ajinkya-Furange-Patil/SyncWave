package com.syncwave.app.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import kotlin.math.abs

object WaveformExtractor {

    fun extractPeaks(context: Context, uri: Uri, bucketCount: Int = 128): FloatArray {
        val peaks = FloatArray(bucketCount) { 0f }
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var durationUs = 0L
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        fmt.getLong(MediaFormat.KEY_DURATION)
                    } else 0L
                    break
                }
            }
            if (audioTrack < 0 || durationUs <= 0L) return FloatArray(0)
            extractor.selectTrack(audioTrack)

            val buf = ByteBuffer.allocate(8192)
            val bucketSums = FloatArray(bucketCount)
            val bucketCounts = IntArray(bucketCount)

            val stepUs = maxOf(1L, durationUs / bucketCount)
            for (b in 0 until bucketCount) {
                extractor.seekTo(b * stepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val size = extractor.readSampleData(buf, 0)
                if (size > 0) {
                    var maxSample = 0f
                    var idx = 0
                    while (idx < minOf(size, 512)) {
                        val v = abs(buf.get(idx).toInt()) / 128f
                        if (v > maxSample) maxSample = v
                        idx += 2
                    }
                    bucketSums[b] += maxSample
                    bucketCounts[b]++
                }
                buf.clear()
            }
            for (b in 0 until bucketCount) {
                peaks[b] = if (bucketCounts[b] > 0) {
                    (bucketSums[b] / bucketCounts[b]).coerceIn(0.12f, 1.0f)
                } else {
                    0.2f
                }
            }
            peaks
        } catch (_: Exception) {
            peaks
        } finally {
            extractor.release()
        }
    }
}
