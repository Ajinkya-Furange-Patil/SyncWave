package com.syncwave.app.sync

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class BenchmarkSample(
    val elapsedSec: Double,
    val rttMs: Long,
    val thetaMs: Long,
    val liveErrMs: Long,
    val ringFillMs: Long,
    val rxPackets: Long,
    val lostPackets: Long,
    val authRejectPackets: Long,
    val plcFrames: Long,
    val resampleDrops: Long,
    val resampleInserts: Long,
    val hardSnaps: Long,
    val localDriftMs: Long,
    val localScheduleErrMs: Long,
    val pssMb: Double
)

data class MetricDistribution(
    val count: Int,
    val min: Long,
    val p50: Long,
    val p95: Long,
    val max: Long
) {
    fun formatCompact(unit: String = "ms"): String {
        if (count <= 0) return "--"
        return "$min / $p50 / $p95 / $max $unit"
    }
}

data class BenchmarkSummary(
    val sampleCount: Int,
    val durationSec: Double,
    val rttStats: MetricDistribution,
    val liveSkewAbsStats: MetricDistribution,
    val localDriftAbsStats: MetricDistribution,
    val localStartDeltaMs: Long,
    val avgRingFillMs: Double,
    val deltaRxPackets: Long,
    val deltaLostPackets: Long,
    val packetLossPct: Double,
    val deltaPlcFrames: Long,
    val deltaResampleOps: Long,
    val deltaHardSnaps: Long,
    val deltaAuthRejects: Long,
    val avgPssMb: Double,
    val peakPssMb: Double
) {
    fun toMarkdownReport(
        devicePair: String,
        transportLabel: String,
        audioModeLabel: String,
        peerCount: Int,
        jitterMs: Int
    ): String {
        val safePair = sanitizeMarkdownCell(devicePair, "Two-Phone LAN Pair")
        val safeTransport = sanitizeMarkdownCell(transportLabel, "Wi-Fi")
        val safeAudioMode = sanitizeMarkdownCell(audioModeLabel, "Idle")
        val lossStr = String.format(Locale.US, "%.2f%%", packetLossPct)
        val memStr = String.format(Locale.US, "%.1f / %.1f MB", avgPssMb, peakPssMb)
        val activeSkew = if (liveSkewAbsStats.count > 0 && deltaRxPackets > 0) {
            "Live Ring |err| p50=${liveSkewAbsStats.p50}ms, p95=${liveSkewAbsStats.p95}ms, max=${liveSkewAbsStats.max}ms"
        } else if (localDriftAbsStats.count > 0) {
            "Local Drift |d| p50=${localDriftAbsStats.p50}ms, p95=${localDriftAbsStats.p95}ms, startDelta=${localStartDeltaMs}ms"
        } else {
            "Idle / No Active Stream"
        }

        val rttCol = if (rttStats.count > 0) "${rttStats.p50} / ${rttStats.p95} ms" else "N/A"
        val liveCol = if (liveSkewAbsStats.count > 0 && deltaRxPackets > 0) {
            "${liveSkewAbsStats.p50} / ${liveSkewAbsStats.p95} ms"
        } else {
            "N/A"
        }
        val localCol = if (localStartDeltaMs != 0L || localDriftAbsStats.max > 0L) {
            "${localStartDeltaMs} ms (max |d|=${localDriftAbsStats.max} ms)"
        } else {
            "N/A"
        }
        val mdRow = "| $safePair | $safeTransport | $safeAudioMode (${jitterMs}ms) | ${peerCount + 1} | $rttCol | $liveCol | $localCol | $lossStr | $memStr |"

        return buildString {
            appendLine("### SyncWave Empirical Benchmark Report")
            appendLine("- **Device Pair:** $safePair ($safeTransport, ${peerCount + 1} nodes, Jitter ${jitterMs}ms)")
            appendLine("- **Duration:** ${String.format(Locale.US, "%.1f", durationSec)}s ($sampleCount samples)")
            appendLine("- **RTT (min / p50 / p95 / max):** ${rttStats.formatCompact("ms")}")
            appendLine("- **Skew Summary:** $activeSkew")
            appendLine("- **Packet Health:** RX=$deltaRxPackets, Lost=$deltaLostPackets ($lossStr), PLC=$deltaPlcFrames frames, AuthReject=$deltaAuthRejects")
            appendLine("- **Resampler Ops:** Drops+Inserts=$deltaResampleOps, HardSnaps=$deltaHardSnaps, AvgRingFill=${String.format(Locale.US, "%.1f", avgRingFillMs)}ms")
            appendLine("- **Memory (PSS Avg / Peak):** $memStr")
            appendLine()
            appendLine("**Markdown Row (`docs/BENCHMARKS.md`):**")
            append(mdRow)
        }
    }

    private fun sanitizeMarkdownCell(raw: String, fallback: String): String {
        val cleaned = raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace("\t", " ")
            .replace("|", "/")
            .replace("`", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifEmpty { fallback }.take(96)
    }
}

class SyncBenchmarkRecorder(val targetDurationSec: Int) {

    private val samples = mutableListOf<BenchmarkSample>()
    var isRecording: Boolean = false
        private set
    private var startElapsedMs: Long = 0L

    fun start(nowElapsedMs: Long) {
        samples.clear()
        startElapsedMs = nowElapsedMs
        isRecording = true
    }

    fun stop(): List<BenchmarkSample> {
        isRecording = false
        return samples.toList()
    }

    fun elapsedSec(nowElapsedMs: Long): Double {
        if (!isRecording) return samples.lastOrNull()?.elapsedSec ?: 0.0
        return max(0.0, (nowElapsedMs - startElapsedMs) / 1000.0)
    }

    fun progressPercent(nowElapsedMs: Long): Int {
        if (targetDurationSec <= 0) return 0
        val pct = (elapsedSec(nowElapsedMs) / targetDurationSec.toDouble()) * 100.0
        return min(100, max(0, pct.toInt()))
    }

    fun recordSample(nowElapsedMs: Long, sample: BenchmarkSample): Boolean {
        if (!isRecording) return false
        val elapsed = max(0.0, (nowElapsedMs - startElapsedMs) / 1000.0)
        samples.add(sample.copy(elapsedSec = elapsed))
        if (elapsed >= targetDurationSec.toDouble()) {
            isRecording = false
            return true
        }
        return false
    }

    fun snapshotSamples(): List<BenchmarkSample> = samples.toList()

    fun summarize(): BenchmarkSummary = summarizeSamples(samples)

    fun toCsv(): String = buildCsv(samples)

    companion object {
        fun sanitizeMarkdownCell(raw: String, fallback: String): String {
            val cleaned = raw
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replace('\t', ' ')
                .replace("|", "/")
                .replace("`", "'")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(64)
            return cleaned.ifBlank { fallback }
        }

        fun percentileSorted(sorted: List<Long>, percentile: Int): Long {
            if (sorted.isEmpty()) return 0L
            if (percentile <= 0) return sorted.first()
            if (percentile >= 100) return sorted.last()
            val idx = (ceil((percentile / 100.0) * sorted.size).toInt() - 1)
                .coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }

        fun computeDistribution(values: List<Long>): MetricDistribution {
            if (values.isEmpty()) return MetricDistribution(0, 0L, 0L, 0L, 0L)
            val sorted = values.sorted()
            return MetricDistribution(
                count = sorted.size,
                min = sorted.first(),
                p50 = percentileSorted(sorted, 50),
                p95 = percentileSorted(sorted, 95),
                max = sorted.last()
            )
        }

        fun summarizeSamples(samples: List<BenchmarkSample>): BenchmarkSummary {
            if (samples.isEmpty()) {
                return BenchmarkSummary(
                    sampleCount = 0,
                    durationSec = 0.0,
                    rttStats = MetricDistribution(0, 0L, 0L, 0L, 0L),
                    liveSkewAbsStats = MetricDistribution(0, 0L, 0L, 0L, 0L),
                    localDriftAbsStats = MetricDistribution(0, 0L, 0L, 0L, 0L),
                    localStartDeltaMs = 0L,
                    avgRingFillMs = 0.0,
                    deltaRxPackets = 0L,
                    deltaLostPackets = 0L,
                    packetLossPct = 0.0,
                    deltaPlcFrames = 0L,
                    deltaResampleOps = 0L,
                    deltaHardSnaps = 0L,
                    deltaAuthRejects = 0L,
                    avgPssMb = 0.0,
                    peakPssMb = 0.0
                )
            }
            val first = samples.first()
            val last = samples.last()
            val rttDist = computeDistribution(samples.map { it.rttMs }.filter { it > 0L })
            val liveAbs = computeDistribution(
                samples.filter { it.rxPackets > 0L || it.ringFillMs > 0L }
                    .map { kotlin.math.abs(it.liveErrMs) }
            )
            val localAbs = computeDistribution(
                samples.map { kotlin.math.abs(it.localDriftMs) }
            )

            val deltaRx = max(0L, last.rxPackets - first.rxPackets)
            val deltaLost = max(0L, last.lostPackets - first.lostPackets)
            val totalPkts = deltaRx + deltaLost
            val lossPct = if (totalPkts > 0L) (deltaLost * 100.0) / totalPkts.toDouble() else 0.0

            val deltaPlc = max(0L, last.plcFrames - first.plcFrames)
            val deltaResample = max(0L, (last.resampleDrops + last.resampleInserts) - (first.resampleDrops + first.resampleInserts))
            val deltaSnaps = max(0L, last.hardSnaps - first.hardSnaps)
            val deltaRejects = max(0L, last.authRejectPackets - first.authRejectPackets)
            val nonZeroSchedErr = samples.lastOrNull { it.localScheduleErrMs != 0L }?.localScheduleErrMs ?: 0L

            return BenchmarkSummary(
                sampleCount = samples.size,
                durationSec = max(0.0, last.elapsedSec - first.elapsedSec),
                rttStats = rttDist,
                liveSkewAbsStats = liveAbs,
                localDriftAbsStats = localAbs,
                localStartDeltaMs = nonZeroSchedErr,
                avgRingFillMs = samples.map { it.ringFillMs.toDouble() }.average(),
                deltaRxPackets = deltaRx,
                deltaLostPackets = deltaLost,
                packetLossPct = lossPct,
                deltaPlcFrames = deltaPlc,
                deltaResampleOps = deltaResample,
                deltaHardSnaps = deltaSnaps,
                deltaAuthRejects = deltaRejects,
                avgPssMb = samples.map { it.pssMb }.average(),
                peakPssMb = samples.maxOf { it.pssMb }
            )
        }

        fun buildCsv(samples: List<BenchmarkSample>): String {
            val sb = StringBuilder()
            sb.appendLine(
                "elapsed_s,rtt_ms,theta_ms,live_err_ms,ring_fill_ms,rx_packets,lost_packets," +
                    "auth_rejects,plc_frames,resample_drops,resample_inserts,hard_snaps," +
                    "local_drift_ms,local_start_delta_ms,pss_mb"
            )
            samples.forEach { s ->
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "%.2f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.2f",
                        s.elapsedSec, s.rttMs, s.thetaMs, s.liveErrMs, s.ringFillMs,
                        s.rxPackets, s.lostPackets, s.authRejectPackets, s.plcFrames,
                        s.resampleDrops, s.resampleInserts, s.hardSnaps,
                        s.localDriftMs, s.localScheduleErrMs, s.pssMb
                    )
                )
            }
            return sb.toString()
        }
    }
}
