package com.syncwave.app.audio

import java.net.Inet4Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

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

    fun inetToNetworkInt(address: InetAddress?): Int {
        val v4 = address as? Inet4Address ?: return 0
        val bytes = v4.address
        // Network byte order stored in little-endian jint matching sin_addr.s_addr on arm64/x86
        return ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).int
    }
}
