package com.syncwave.app.audio

import java.net.Inet4Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class NativeSyncTelemetry(
    val errMs: Long = 0L,
    val ringFillMs: Long = 0L,
    val resampleDrops: Long = 0L,
    val resampleInserts: Long = 0L,
    val hardSnaps: Long = 0L,
    val plcFrames: Long = 0L,
    val rxPackets: Long = 0L,
    val lostSeqPackets: Long = 0L,
    val authRejectPackets: Long = 0L
)

object NativeAudioBridge {

    var isLoaded: Boolean = false
        private set

    init {
        isLoaded = try {
            System.loadLibrary("syncwave_core")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun nativeStartSocket(port: Int, isAnchor: Boolean): Boolean
    external fun nativeStopSocket()
    external fun nativeStartPlayback(): Boolean
    external fun nativeStopPlayback()
    external fun nativeSetSyncParams(thetaMs: Long, jitterMs: Int, userOffsetMs: Int)
    external fun nativeSetGain(gain: Float)
    external fun nativeSetPeerTargets(ipv4NetOrderArray: IntArray)
    external fun nativeSetRelaySource(activeDjIpv4NetOrder: Int, streamId: Int)
    external fun nativeSetExpectedStreamId(streamId: Int)
    external fun nativeSendAudioFrame(
        directPcmBuffer: ByteBuffer,
        streamId: Int,
        frameSeq: Int,
        captureTsAnchorMs: Long,
        flags: Int,
        targetIpv4NetOrder: Int
    ): Boolean
    external fun nativeGetLatestPeakRms(): Int
    external fun nativeSetAudioKey(keyBytes: ByteArray?, senderSlot: Int)
    external fun nativeGetSyncTelemetry(): LongArray?

    fun getSyncTelemetry(): NativeSyncTelemetry {
        if (!isLoaded) return NativeSyncTelemetry()
        val arr = runCatching { nativeGetSyncTelemetry() }.getOrNull() ?: return NativeSyncTelemetry()
        if (arr.size < 9) return NativeSyncTelemetry()
        return NativeSyncTelemetry(
            errMs = arr[0],
            ringFillMs = arr[1],
            resampleDrops = arr[2],
            resampleInserts = arr[3],
            hardSnaps = arr[4],
            plcFrames = arr[5],
            rxPackets = arr[6],
            lostSeqPackets = arr[7],
            authRejectPackets = arr[8]
        )
    }

    fun inetToNetworkInt(address: InetAddress?): Int {
        val v4 = address as? Inet4Address ?: return 0
        val bytes = v4.address
        // Network byte order stored in little-endian jint matching sin_addr.s_addr on arm64/x86
        return ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).int
    }
}
