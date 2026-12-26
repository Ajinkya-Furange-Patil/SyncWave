package com.syncwave.app.sync

import com.syncwave.app.util.Constants
import java.util.Locale

enum class QualityTier {
    STRONG,
    GOOD,
    WEAK
}

data class NetworkStabilitySnapshot(
    val baselineJitterMs: Int = Constants.DEFAULT_JITTER_MS,
    val effectiveJitterMs: Int = Constants.DEFAULT_JITTER_MS,
    val rttMs: Long = 0L,
    val packetLossPct: Double = 0.0,
    val plcRecoveryFrames: Long = 0L,
    val qualityTier: QualityTier = QualityTier.STRONG
) {
    fun formatSummaryLabel(): String {
        return when (qualityTier) {
            QualityTier.STRONG -> "Strong Signal"
            QualityTier.GOOD -> "Good Signal"
            QualityTier.WEAK -> String.format(
                Locale.US,
                "Weak Signal (%.1f%% loss) • Buffer %dms",
                packetLossPct,
                effectiveJitterMs
            )
        }
    }
}

/**
 * Pure-Kotlin connection health evaluator & dynamic jitter buffer controller (Phase 9).
 *
 * Watches packet loss windows, hard resync spikes, and measured RTT to automatically bump
 * the playback jitter cushion up to [Constants.ADAPTIVE_JITTER_MAX_MS] during RF congestion
 * and gradually settle back down to the user's baseline preference once clear.
 */
class AdaptiveJitterController {

    private var lastRxPackets: Long = 0L
    private var lastLostPackets: Long = 0L
    private var lastHardSnaps: Long = 0L
    private var stableIntervals: Int = 0
    private var effectiveJitterMs: Int = Constants.DEFAULT_JITTER_MS

    fun reset(baselineJitterMs: Int = Constants.DEFAULT_JITTER_MS) {
        lastRxPackets = 0L
        lastLostPackets = 0L
        lastHardSnaps = 0L
        stableIntervals = 0
        effectiveJitterMs = baselineJitterMs.coerceIn(
            Constants.ADAPTIVE_JITTER_MIN_MS,
            Constants.ADAPTIVE_JITTER_MAX_MS
        )
    }

    fun evaluate(
        baselineJitterMs: Int,
        rttMs: Long,
        rxPackets: Long,
        lostPackets: Long,
        plcFrames: Long,
        hardSnaps: Long
    ): NetworkStabilitySnapshot {
        val base = baselineJitterMs.coerceIn(
            Constants.ADAPTIVE_JITTER_MIN_MS,
            Constants.ADAPTIVE_JITTER_MAX_MS
        )
        if (effectiveJitterMs < base) {
            effectiveJitterMs = base
        }

        val deltaRx = if (rxPackets >= lastRxPackets) rxPackets - lastRxPackets else rxPackets
        val deltaLost = if (lostPackets >= lastLostPackets) lostPackets - lastLostPackets else lostPackets
        val deltaSnaps = if (hardSnaps >= lastHardSnaps) hardSnaps - lastHardSnaps else hardSnaps

        lastRxPackets = rxPackets
        lastLostPackets = lostPackets
        lastHardSnaps = hardSnaps

        val windowTotal = deltaRx + deltaLost
        val windowLossPct = if (windowTotal > 0L) {
            (deltaLost.toDouble() * 100.0) / windowTotal.toDouble()
        } else {
            val total = rxPackets + lostPackets
            if (total > 0L) (lostPackets.toDouble() * 100.0) / total.toDouble() else 0.0
        }

        val congested = windowLossPct > 3.0 || deltaSnaps > 0L || rttMs > Constants.SYNC_DEGRADED_RTT_MS
        if (congested) {
            stableIntervals = 0
            effectiveJitterMs = (effectiveJitterMs + Constants.ADAPTIVE_JITTER_STEP_UP_MS)
                .coerceIn(base, Constants.ADAPTIVE_JITTER_MAX_MS)
        } else if (deltaRx > 0L || rttMs in 1L..Constants.SYNC_DEGRADED_RTT_MS) {
            stableIntervals += 1
            if (stableIntervals >= 3 && effectiveJitterMs > base) {
                effectiveJitterMs = (effectiveJitterMs - Constants.ADAPTIVE_JITTER_STEP_DOWN_MS)
                    .coerceAtLeast(base)
                stableIntervals = 0
            }
        }

        val tier = when {
            windowLossPct > 3.0 || rttMs > Constants.SYNC_DEGRADED_RTT_MS -> QualityTier.WEAK
            windowLossPct > 0.5 || rttMs in 36L..Constants.SYNC_DEGRADED_RTT_MS -> QualityTier.GOOD
            else -> QualityTier.STRONG
        }

        return NetworkStabilitySnapshot(
            baselineJitterMs = base,
            effectiveJitterMs = effectiveJitterMs,
            rttMs = rttMs,
            packetLossPct = windowLossPct,
            plcRecoveryFrames = plcFrames,
            qualityTier = tier
        )
    }
}
