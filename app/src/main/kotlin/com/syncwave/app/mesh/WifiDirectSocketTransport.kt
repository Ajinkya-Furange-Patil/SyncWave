package com.syncwave.app.mesh

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.util.Constants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class WifiDirectSocketTransport(
    private val context: Context,
    private val cacheManager: TrackCacheManager
) : MeshTransport {

    companion object {
        private const val FRAME_JSON: Byte = 1
        private const val FRAME_FILE: Byte = 2
    }

    private val wifiP2pManager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()

    private var callback: MeshCallback? = null
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private var isHostMode = false
    private var activeTeamCode = ""
    private val nextEndpointSeq = AtomicLong(1)
    private val nextPayloadId = AtomicLong(100)

    private val clientSockets = ConcurrentHashMap<String, PeerSocket>()
    private var discoveryTimeoutRunnable: Runnable? = null
    private var peerFallbackRunnable: Runnable? = null
    private var receiverRegistered = false

    private data class PeerSocket(
        val endpointId: String,
        val socket: Socket,
        val out: DataOutputStream,
        val address: InetAddress
    )

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    wifiP2pManager?.requestConnectionInfo(channel) { info ->
                        handleConnectionInfo(info)
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (!isHostMode && running.get()) {
                        wifiP2pManager?.requestPeers(channel) { list ->
                            val targetPrefix = "${Constants.PEER_NAME_PREFIX}${activeTeamCode}_"
                            val match = list.deviceList.firstOrNull {
                                it.deviceName.startsWith(targetPrefix)
                            }
                            if (match != null) {
                                connectToP2pDevice(match)
                            }
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun startHosting(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.isHostMode = true
        this.activeTeamCode = teamCode
        running.set(true)

        val mgr = wifiP2pManager ?: run {
            callback.onTransportFailed("Wi-Fi Direct not supported")
            return
        }
        channel = mgr.initialize(context, Looper.getMainLooper(), null)
        registerP2pReceiver()
        startTcpServer()

        mgr.createGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                runCatching { registerDnsSdService(mgr, teamCode) }
            }

            override fun onFailure(reason: Int) {
                callback.onTransportFailed("WifiP2p createGroup failed: $reason")
            }
        })
    }

    @SuppressLint("MissingPermission")
    override fun startJoining(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.isHostMode = false
        this.activeTeamCode = teamCode
        running.set(true)

        val mgr = wifiP2pManager ?: run {
            callback.onTransportFailed("Wi-Fi Direct not supported")
            return
        }
        channel = mgr.initialize(context, Looper.getMainLooper(), null)
        registerP2pReceiver()

        // Stage 1: Wi-Fi Direct DNS-SD (0-6s)
        mgr.setDnsSdResponseListeners(
            channel,
            { _, _, _ -> },
            { _, txtRecordMap, srcDevice ->
                if (txtRecordMap[Constants.TXT_TEAM_KEY] == teamCode) {
                    connectToP2pDevice(srcDevice)
                }
            }
        )
        val req = WifiP2pDnsSdServiceRequest.newInstance()
        mgr.addServiceRequest(channel, req, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mgr.discoverServices(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = Unit
                    override fun onFailure(reason: Int) {
                        mgr.discoverPeers(channel, null)
                    }
                })
            }

            override fun onFailure(reason: Int) {
                mgr.discoverPeers(channel, null)
            }
        })

        // Stage 2: Automatic discoverPeers() fallback at 6s (TRD-MESH-01)
        val fallback = Runnable {
            if (running.get() && clientSockets.isEmpty()) {
                mgr.discoverPeers(channel, null)
            }
        }
        peerFallbackRunnable = fallback
        mainHandler.postDelayed(fallback, Constants.DISCOVERY_DNS_SD_MS)

        // Hard 15s discovery timeout
        val timeout = Runnable {
            if (running.get() && clientSockets.isEmpty()) {
                callback.onDiscoveryTimedOut()
            }
        }
        discoveryTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, Constants.DISCOVERY_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun registerDnsSdService(mgr: WifiP2pManager, teamCode: String) {
        val record = mapOf(
            Constants.TXT_TEAM_KEY to teamCode,
            Constants.TXT_VERSION_KEY to Constants.PROTOCOL_VERSION.toString()
        )
        val serviceInfo = WifiP2pDnsSdServiceInfo.newInstance(
            "SyncWave",
            Constants.SERVICE_TYPE_DNS_SD,
            record
        )
        mgr.clearLocalServices(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mgr.addLocalService(channel, serviceInfo, null)
            }

            override fun onFailure(reason: Int) {
                mgr.addLocalService(channel, serviceInfo, null)
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun connectToP2pDevice(device: WifiP2pDevice) {
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        wifiP2pManager?.connect(channel, config, null)
    }

    private fun handleConnectionInfo(info: WifiP2pInfo?) {
        if (info == null || !info.groupFormed) return
        if (!isHostMode && !info.isGroupOwner && clientSockets.isEmpty()) {
            val goIp = info.groupOwnerAddress ?: InetAddress.getByName(Constants.ANCHOR_GO_IP)
            connectTcpClient(goIp)
        }
    }

    private fun startTcpServer() {
        ioExecutor.execute {
            try {
                val srv = ServerSocket(Constants.TCP_CONTROL_PORT)
                serverSocket = srv
                while (running.get() && !srv.isClosed) {
                    val sock = srv.accept()
                    sock.tcpNoDelay = true
                    val epId = "ep_${nextEndpointSeq.getAndIncrement()}"
                    registerSocket(epId, sock)
                }
            } catch (_: Exception) {
                // Closed on teardown
            }
        }
    }

    private fun connectTcpClient(anchorAddress: InetAddress) {
        ioExecutor.execute {
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress(anchorAddress, Constants.TCP_CONTROL_PORT), 4000)
                sock.tcpNoDelay = true
                cancelTimers()
                registerSocket(DjTokenManager.ANCHOR_ID, sock)
            } catch (e: Exception) {
                if (running.get()) {
                    callback?.onTransportFailed("TCP connect failed: ${e.message}")
                }
            }
        }
    }

    private fun registerSocket(endpointId: String, socket: Socket) {
        val peer = PeerSocket(
            endpointId = endpointId,
            socket = socket,
            out = DataOutputStream(BufferedOutputStream(socket.getOutputStream())),
            address = socket.inetAddress
        )
        clientSockets[endpointId] = peer
        callback?.onEndpointConnected(endpointId, peer.address)

        ioExecutor.execute {
            readLoop(peer)
        }
    }

    private fun readLoop(peer: PeerSocket) {
        try {
            val input = DataInputStream(BufferedInputStream(peer.socket.getInputStream()))
            while (running.get() && !peer.socket.isClosed) {
                val frameType = input.readByte()
                when (frameType) {
                    FRAME_JSON -> {
                        val len = input.readInt()
                        if (len <= 0 || len > 1_048_576) break
                        val bytes = ByteArray(len)
                        input.readFully(bytes)
                        callback?.onControlPacketReceived(peer.endpointId, bytes)
                    }
                    FRAME_FILE -> {
                        val trackUuid = input.readUTF()
                        val title = input.readUTF()
                        val fileName = input.readUTF()
                        val mimeType = input.readUTF()
                        val sha256 = input.readUTF()
                        val durationMs = input.readLong()
                        val size = input.readLong()
                        if (size <= 0 || size > Constants.MAX_TRACK_BYTES) break

                        val target = cacheManager.resolveSafeCacheFile(trackUuid, mimeType)
                        var received = 0L
                        val buf = ByteArray(16384)
                        target.outputStream().use { fos ->
                            while (received < size) {
                                val toRead = minOf(buf.size.toLong(), size - received).toInt()
                                val n = input.read(buf, 0, toRead)
                                if (n < 0) throw EOFException("Stream ended early")
                                fos.write(buf, 0, n)
                                received += n
                                val pct = ((received * 100L) / size).toInt()
                                callback?.onFileTransferProgress(peer.endpointId, trackUuid, pct)
                            }
                        }
                        val meta = TrackMetadata(
                            trackUuid = trackUuid,
                            fileName = fileName,
                            title = title,
                            artist = "Unknown Artist",
                            mimeType = mimeType,
                            fileSize = size,
                            durationMs = durationMs,
                            sha256 = sha256
                        )
                        callback?.onFileReceived(peer.endpointId, meta, target)
                    }
                    else -> break
                }
            }
        } catch (_: Exception) {
            // Peer disconnected or stream closed
        } finally {
            disconnectEndpoint(peer.endpointId)
        }
    }

    override fun sendControlPacket(endpointId: String, jsonBytes: ByteArray) {
        val peer = clientSockets[endpointId] ?: return
        ioExecutor.execute {
            try {
                synchronized(peer.out) {
                    peer.out.writeByte(FRAME_JSON.toInt())
                    peer.out.writeInt(jsonBytes.size)
                    peer.out.write(jsonBytes)
                    peer.out.flush()
                }
            } catch (_: Exception) {
                disconnectEndpoint(endpointId)
            }
        }
    }

    override fun broadcastControlPacket(endpointIds: List<String>, jsonBytes: ByteArray) {
        endpointIds.forEach { sendControlPacket(it, jsonBytes) }
    }

    override fun sendFile(endpointIds: List<String>, audioFileUri: Uri, meta: TrackMetadata): Long {
        val payloadId = nextPayloadId.getAndIncrement()
        ioExecutor.execute {
            endpointIds.forEach { epId ->
                val peer = clientSockets[epId] ?: return@forEach
                try {
                    context.contentResolver.openInputStream(audioFileUri)?.use { stream ->
                        synchronized(peer.out) {
                            peer.out.writeByte(FRAME_FILE.toInt())
                            peer.out.writeUTF(meta.trackUuid)
                            peer.out.writeUTF(meta.title)
                            peer.out.writeUTF(meta.fileName)
                            peer.out.writeUTF(meta.mimeType)
                            peer.out.writeUTF(meta.sha256)
                            peer.out.writeLong(meta.durationMs)
                            peer.out.writeLong(meta.fileSize)

                            val buf = ByteArray(16384)
                            var sent = 0L
                            var read = stream.read(buf)
                            while (read > 0) {
                                peer.out.write(buf, 0, read)
                                sent += read
                                val pct = if (meta.fileSize > 0) ((sent * 100L) / meta.fileSize).toInt() else 100
                                callback?.onFileTransferProgress(epId, meta.trackUuid, pct)
                                read = stream.read(buf)
                            }
                            peer.out.flush()
                        }
                    }
                } catch (_: Exception) {
                    disconnectEndpoint(epId)
                }
            }
        }
        return payloadId
    }

    override fun getPeerAddresses(): Map<String, InetAddress> {
        return clientSockets.mapValues { it.value.address }
    }

    override fun disconnectEndpoint(endpointId: String) {
        val peer = clientSockets.remove(endpointId) ?: return
        try {
            peer.socket.close()
        } catch (_: Exception) {
        }
        callback?.onEndpointDisconnected(endpointId)
    }

    @SuppressLint("MissingPermission")
    override fun stopAll() {
        running.set(false)
        cancelTimers()
        unregisterP2pReceiver()

        clientSockets.keys.toList().forEach { id ->
            clientSockets.remove(id)?.let {
                try {
                    it.socket.close()
                } catch (_: Exception) {
                }
            }
        }
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null

        channel?.let { ch ->
            runCatching { wifiP2pManager?.stopPeerDiscovery(ch, null) }
            runCatching { wifiP2pManager?.clearServiceRequests(ch, null) }
            runCatching { wifiP2pManager?.clearLocalServices(ch, null) }
            runCatching { wifiP2pManager?.removeGroup(ch, null) }
        }
        channel = null
    }

    private fun registerP2pReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        }
        // TRD-PERM-04: Mandatory RECEIVER_EXPORTED for OS Wi-Fi P2P broadcasts on API 33/34
        ContextCompat.registerReceiver(context, p2pReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    private fun unregisterP2pReceiver() {
        if (!receiverRegistered) return
        try {
            context.unregisterReceiver(p2pReceiver)
        } catch (_: Exception) {
        }
        receiverRegistered = false
    }

    private fun cancelTimers() {
        discoveryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        peerFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryTimeoutRunnable = null
        peerFallbackRunnable = null
    }
}
