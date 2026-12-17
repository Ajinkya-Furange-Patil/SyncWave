package com.syncwave.app.mesh

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.util.Constants
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

class NearbyConnectionsTransport(
    private val context: Context,
    private val cacheManager: TrackCacheManager
) : MeshTransport {

    private val client: ConnectionsClient by lazy { Nearby.getConnectionsClient(context) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectedEndpoints = ConcurrentHashMap.newKeySet<String>()
    private val pendingFilePayloads = ConcurrentHashMap<Long, Payload>()
    private var pendingMeta: TrackMetadata? = null
    private var callback: MeshCallback? = null
    private var localEndpointName: String = "SW|Android"
    private var discoveryTimeoutRunnable: Runnable? = null

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    payload.asBytes()?.let { callback?.onControlPacketReceived(endpointId, it) }
                }
                Payload.Type.FILE -> {
                    pendingFilePayloads[payload.id] = payload
                }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val meta = pendingMeta ?: return
            if (update.totalBytes > 0) {
                val pct = ((update.bytesTransferred * 100L) / update.totalBytes).toInt()
                callback?.onFileTransferProgress(endpointId, meta.trackUuid, pct)
            }
            if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                val payload = pendingFilePayloads.remove(update.payloadId) ?: return
                val stream = payload.asFile()?.asUri()?.let { context.contentResolver.openInputStream(it) }
                    ?: payload.asFile()?.asParcelFileDescriptor()?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
                stream?.use { input ->
                    val cached = cacheManager.writeAndVerify(meta.trackUuid, meta.mimeType, meta.sha256, input)
                    if (cached != null) {
                        callback?.onFileReceived(endpointId, meta, cached)
                    }
                }
            }
        }
    }

    private val connectionLifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                discoveryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                connectedEndpoints.add(endpointId)
                callback?.onEndpointConnected(endpointId, null)
            }
        }

        override fun onDisconnected(endpointId: String) {
            connectedEndpoints.remove(endpointId)
            callback?.onEndpointDisconnected(endpointId)
        }
    }

    override fun startHosting(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.localEndpointName = "SW|$localDeviceName"
        val serviceId = "${Constants.NEARBY_SERVICE_PREFIX}$teamCode"
        val opts = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
        runCatching {
            client.startAdvertising(localEndpointName, serviceId, connectionLifecycle, opts)
                .addOnFailureListener { callback.onTransportFailed("Nearby advertise failed: ${it.message}") }
        }.onFailure {
            callback.onTransportFailed("Nearby advertise unavailable: ${it.message}")
        }
    }

    override fun startJoining(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.localEndpointName = "SW|$localDeviceName"
        val serviceId = "${Constants.NEARBY_SERVICE_PREFIX}$teamCode"
        val opts = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()

        val discoveryCb = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                runCatching {
                    client.requestConnection(localEndpointName, endpointId, connectionLifecycle)
                }
            }

            override fun onEndpointLost(endpointId: String) = Unit
        }
        runCatching {
            client.startDiscovery(serviceId, discoveryCb, opts)
                .addOnFailureListener { callback.onTransportFailed("Nearby discovery failed: ${it.message}") }
        }.onFailure {
            callback.onTransportFailed("Nearby discovery unavailable: ${it.message}")
        }

        val timeout = Runnable {
            if (connectedEndpoints.isEmpty()) {
                callback.onDiscoveryTimedOut()
            }
        }
        discoveryTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, Constants.DISCOVERY_TIMEOUT_MS)
    }

    override fun sendControlPacket(endpointId: String, jsonBytes: ByteArray) {
        client.sendPayload(endpointId, Payload.fromBytes(jsonBytes))
    }

    override fun broadcastControlPacket(endpointIds: List<String>, jsonBytes: ByteArray) {
        if (endpointIds.isNotEmpty()) {
            client.sendPayload(endpointIds, Payload.fromBytes(jsonBytes))
        }
    }

    override fun sendFile(endpointIds: List<String>, audioFileUri: Uri, meta: TrackMetadata): Long {
        pendingMeta = meta
        val pfd = context.contentResolver.openFileDescriptor(audioFileUri, "r") ?: return -1L
        val payload = Payload.fromFile(pfd)
        if (endpointIds.isNotEmpty()) {
            client.sendPayload(endpointIds, payload)
        }
        return payload.id
    }

    override fun getPeerAddresses(): Map<String, InetAddress> = emptyMap()

    override fun disconnectEndpoint(endpointId: String) {
        connectedEndpoints.remove(endpointId)
        client.disconnectFromEndpoint(endpointId)
    }

    override fun stopAll() {
        discoveryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryTimeoutRunnable = null
        connectedEndpoints.clear()
        pendingFilePayloads.clear()
        runCatching { client.stopAdvertising() }
        runCatching { client.stopDiscovery() }
        runCatching { client.stopAllEndpoints() }
    }
}
