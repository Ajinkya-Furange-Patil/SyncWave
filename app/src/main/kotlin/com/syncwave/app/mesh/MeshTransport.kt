package com.syncwave.app.mesh

import android.net.Uri
import com.syncwave.app.model.TrackMetadata
import java.io.File
import java.net.InetAddress

interface MeshCallback {
    fun onEndpointConnected(endpointId: String, remoteIp: InetAddress?)
    fun onEndpointDisconnected(endpointId: String)
    fun onControlPacketReceived(endpointId: String, jsonBytes: ByteArray)
    fun onFileTransferProgress(endpointId: String, trackUuid: String, percent: Int)
    fun onFileReceived(endpointId: String, meta: TrackMetadata, file: File)
    fun onDiscoveryTimedOut()
    fun onTransportFailed(reason: String)
    fun onHostInfoUpdated(qrPayload: String) {}
}

interface MeshTransport {
    fun startHosting(teamCode: String, localDeviceName: String, callback: MeshCallback)
    fun startJoining(teamCode: String, localDeviceName: String, callback: MeshCallback)
    fun startJoiningWithQr(
        qrPayload: String,
        localDeviceName: String,
        callback: MeshCallback
    ) {
        val parsed = RoomQrCodec.parse(qrPayload) ?: return
        startJoining(parsed.roomCode, localDeviceName, callback)
    }
    fun sendControlPacket(endpointId: String, jsonBytes: ByteArray)
    fun broadcastControlPacket(endpointIds: List<String>, jsonBytes: ByteArray)
    fun sendFile(endpointIds: List<String>, audioFileUri: Uri, meta: TrackMetadata): Long
    fun getPeerAddresses(): Map<String, InetAddress>
    fun refreshHostAdvertisement() {}
    fun disconnectEndpoint(endpointId: String)
    fun stopAll()
}
