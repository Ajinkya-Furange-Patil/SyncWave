package com.syncwave.app

import com.syncwave.app.sync.ClockSample
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.sync.DriftAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ClockSyncProtocolTest {

    @Test
    fun `TC-SYNC-01 selects min RTT sample and resolves AMB-04 virtual time sign accurately`() {
        val protocol = ClockSyncProtocol()
        // Peer clock is +32,400,000 ms ahead of Host; symmetric network delay = 4 ms (RTT = 8 ms)
        val trueOffset = 32_400_000L
        val samples = listOf(
            ClockSample(1, 0, 1000L, 1000L + trueOffset + 15L, 1000L + trueOffset + 17L, 1032L), // RTT=30
            ClockSample(1, 1, 1040L, 1040L + trueOffset + 180L, 1040L + trueOffset + 182L, 1402L), // RTT=360 spike
            ClockSample(1, 2, 1080L, 1080L + trueOffset + 4L, 1080L + trueOffset + 6L, 1090L), // RTT=8 (min)
            ClockSample(1, 3, 1120L, 1120L + trueOffset + 12L, 1120L + trueOffset + 14L, 1146L), // RTT=24
            ClockSample(1, 4, 1160L, 1160L + trueOffset + 20L, 1160L + trueOffset + 22L, 1202L)  // RTT=40
        )

        val result = protocol.selectBestSample(1, samples)
        assertNotNull(result)
        assertEquals(8L, result!!.rttMs)
        assertEquals(trueOffset, result.thetaMs)

        protocol.applyCalibration(result.thetaMs, result.rttMs)

        // Verify AMB-04: T_virtual = elapsedRealtime_peer - theta == Host elapsedRealtime
        val hostNow = 2000L
        val peerNow = hostNow + trueOffset
        assertEquals(hostNow, protocol.hostAlignedVirtualTime(peerNow))
        assertEquals(peerNow + 1200L, protocol.toPeerTargetElapsed(hostNow + 1200L))
    }

    @Test
    fun `TC-SYNC-01 handles negative boot-time offset and rejects insufficient valid samples`() {
        val protocol = ClockSyncProtocol()
        val negativeOffset = -5_000_000L
        val valid = (0..4).map { i ->
            val t1 = 10_000_000L + i * 40L
            ClockSample(2, i, t1, t1 + negativeOffset + 5L, t1 + negativeOffset + 7L, t1 + 12L)
        }
        val res = protocol.selectBestSample(2, valid)
        assertNotNull(res)
        assertEquals(negativeOffset, res!!.thetaMs)

        val bad = listOf(
            ClockSample(3, 0, 100L, 150L, 151L, 700L), // RTT > 500
            ClockSample(3, 1, 200L, 250L, 251L, 850L)  // only 0 valid (<3)
        )
        assertNull(protocol.selectBestSample(3, bad))
    }

    @Test
    fun `TC-SYNC-03 enforces 5ms deadband and 15ms seek threshold`() {
        val protocol = ClockSyncProtocol()
        assertEquals(DriftAction.NONE, protocol.applyCalibration(1000L, 6L))
        assertEquals(DriftAction.NONE, protocol.applyCalibration(1003L, 6L))
        assertEquals(DriftAction.SMOOTH_NUDGE, protocol.applyCalibration(1013L, 6L))
        assertEquals(DriftAction.HARD_SEEK, protocol.applyCalibration(1035L, 6L))
    }
}
