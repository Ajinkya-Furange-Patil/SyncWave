package com.syncwave.app.sync

import com.syncwave.app.model.SyncQuality
import com.syncwave.app.util.Constants
import kotlin.math.abs

data class ClockSample(
    val burstId: Int,
    val sampleIdx: Int,
    val t1Ms: Long,
    val t2Ms: Long,
    val t3Ms: Long,
    val t4Ms: Long
) {
    val rttMs: Long get() = (t4Ms - t1Ms) - (t3Ms - t2Ms)

    // theta = T_peer - T_host (TRD-SYNC-01, AMB-04)
    val thetaMs: Long get() = ((t2Ms - t1Ms) + (t3Ms - t4Ms)) / 2L

    val isValid: Boolean get() = rttMs in 0L..Constants.SYNC_MAX_VALID_RTT_MS
}

data class SyncCalibrationResult(
    val burstId: Int,
    val thetaMs: Long,
    val rttMs: Long,
    val quality: SyncQuality
)

enum class DriftAction {
    NONE,
    SMOOTH_NUDGE,
    HARD_SEEK
}

class ClockSyncProtocol {

    @Volatile
    var thetaMs: Long = 0L
        private set

    @Volatile
    var lastRttMs: Long = 0L
        private set

    fun selectBestSample(burstId: Int, samples: List<ClockSample>): SyncCalibrationResult? {
        val valid = samples.filter { it.isValid }
        if (valid.size < 3) {
            return null
        }
        val best = valid.minByOrNull { it.rttMs } ?: return null
        val quality = if (best.rttMs > Constants.SYNC_DEGRADED_RTT_MS) {
            SyncQuality.DEGRADED
        } else {
            SyncQuality.GOOD
        }
        return SyncCalibrationResult(
            burstId = burstId,
            thetaMs = best.thetaMs,
            rttMs = best.rttMs,
            quality = quality
        )
    }

    fun applyCalibration(newThetaMs: Long, rttMs: Long): DriftAction {
        val delta = newThetaMs - thetaMs
        val hadPrior = lastRttMs > 0L
        thetaMs = newThetaMs
        lastRttMs = rttMs

        if (!hadPrior) return DriftAction.NONE
        val absDelta = abs(delta)
        return when {
            absDelta <= 5L -> DriftAction.NONE
            absDelta <= 15L -> DriftAction.SMOOTH_NUDGE
            else -> DriftAction.HARD_SEEK
        }
    }

    // AMB-04 fixed sign: T_virtual = elapsedRealtime() - theta
    fun hostAlignedVirtualTime(localElapsedMs: Long): Long = localElapsedMs - thetaMs

    // T_peer_target = T_host_target + theta + userOffsetMs
    fun toPeerTargetElapsed(hostTargetMs: Long, userOffsetMs: Int = 0): Long {
        return hostTargetMs + thetaMs + userOffsetMs
    }

    // DJ normalization: T_capture_anchor = elapsedRealtime_DJ() - theta_DJ
    fun toAnchorCaptureTime(djLocalElapsedMs: Long): Long = djLocalElapsedMs - thetaMs

    fun reset() {
        thetaMs = 0L
        lastRttMs = 0L
    }
}
