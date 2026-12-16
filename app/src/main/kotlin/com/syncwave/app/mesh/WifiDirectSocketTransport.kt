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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.util.Constants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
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
        private const val BEACON_PREFIX = "SW_ROOM|"
    }

    private val wifiP2pManager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()

    private var callback: MeshCallback? = null
    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private val running = AtomicBoolean(false)
    private val connectingTcp = AtomicBoolean(false)
    private var isHostMode = false
    private var activeTeamCode = ""
    private var hostDeviceName = Build.MODEL
    private val nextEndpointSeq = AtomicLong(1)
    private val nextPayloadId = AtomicLong(100)
    private var lastP2pConnectAttemptMs = 0L

    private val clientSockets = ConcurrentHashMap<String, PeerSocket>()
    private var discoveryTimeoutRunnable: Runnable? = null
    private var peerFallbackRunnable: Runnable? = null
    private var hostBeaconRunnable: Runnable? = null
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
                    val ch = channel ?: return
                    runCatching {
                        wifiP2pManager?.requestConnectionInfo(ch) { info ->
                            handleConnectionInfo(info)
                        }
                        if (isHostMode && running.get()) {
                            wifiP2pManager?.requestGroupInfo(ch) { group ->
                                if (group != null && group.isGroupOwner) {
                                    emitHostQr(group.networkName.orEmpty(), group.passphrase.orEmpty())
                                }
                            }
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (!isHostMode && running.get()) {
                        val ch = channel ?: return
                        runCatching {
                            wifiP2pManager?.requestPeers(ch) { list ->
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
    }

    @SuppressLint("MissingPermission")
    override fun startHosting(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.isHostMode = true
        this.activeTeamCode = teamCode
        this.hostDeviceName = localDeviceName
        running.set(true)

        startTcpServer()
        startHostLanBeacon(teamCode, localDeviceName)
        emitHostQr("", "")

        val mgr = wifiP2pManager ?: return
        val ch = runCatching { mgr.initialize(context, Looper.getMainLooper(), null) }.getOrNull()
        if (ch == null) return
        channel = ch
        registerP2pReceiver()

        // Clear any stale OS P2P group before creating a fresh Autonomous GO group
        runCatching {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = createFreshP2pGroup(mgr, ch, teamCode)
                override fun onFailure(reason: Int) = createFreshP2pGroup(mgr, ch, teamCode)
            })
        }.onFailure {
            createFreshP2pGroup(mgr, ch, teamCode)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createFreshP2pGroup(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        teamCode: String
    ) {
        if (!running.get()) return
        runCatching {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onP2pGroupReady(mgr, ch, teamCode)
                }

                override fun onFailure(reason: Int) {
                    // Do not fail transport when SoftAP Hotspot prevents createGroup;
                    // LAN TCP/UDP beacon remains active and check if a group already existed.
                    runCatching {
                        mgr.requestGroupInfo(ch) { existing ->
                            if (existing != null && existing.isGroupOwner) {
                                onP2pGroupReady(mgr, ch, teamCode)
                            }
                        }
                    }
                }
            })
        }
    }

    @SuppressLint("MissingPermission")
    private fun onP2pGroupReady(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        teamCode: String
    ) {
        if (!running.get()) return
        runCatching { registerDnsSdService(mgr, teamCode) }
        // Activate P2P listen channel so OEM Android devices reply to DNS-SD/Peer probes
        runCatching { mgr.discoverPeers(ch, null) }
        runCatching {
            mgr.requestGroupInfo(ch) { group ->
                if (group != null && group.isGroupOwner) {
                    emitHostQr(group.networkName.orEmpty(), group.passphrase.orEmpty())
                }
            }
        }
    }

    private fun emitHostQr(p2pSsid: String, p2pPass: String) {
        val lanIps = RoomQrCodec.getLocalIpv4Addresses()
        val qr = RoomQrCodec.encode(activeTeamCode, lanIps, p2pSsid, p2pPass)
        mainHandler.post { callback?.onHostInfoUpdated(qr) }
    }

    override fun startJoining(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        startJoiningInternal(
            RoomQrCodec.RoomQrPayload(teamCode, emptyList(), "", ""),
            localDeviceName,
            callback
        )
    }

    override fun startJoiningWithQr(
        qrPayload: String,
        localDeviceName: String,
        callback: MeshCallback
    ) {
        val parsed = RoomQrCodec.parse(qrPayload)
        if (parsed == null) {
            callback.onTransportFailed("Invalid SyncWave Room QR Code")
            return
        }
        startJoiningInternal(parsed, localDeviceName, callback)
    }

    @SuppressLint("MissingPermission")
    private fun startJoiningInternal(
        target: RoomQrCodec.RoomQrPayload,
        localDeviceName: String,
        callback: MeshCallback
    ) {
        stopAll()
        this.callback = callback
        this.isHostMode = false
        this.activeTeamCode = target.roomCode
        this.hostDeviceName = localDeviceName
        this.lastP2pConnectAttemptMs = 0L
        running.set(true)

        // Path 1: Listen for Host's LAN/Hotspot UDP beacon (instant on same Wi-Fi or Hotspot)
        startMemberLanBeaconListener(target.roomCode)

        // Path 2: If launched from QR Code, try all known Host LAN IPs in parallel immediately
        if (target.lanIps.isNotEmpty()) {
            target.lanIps.forEach { ipStr ->
                ioExecutor.execute {
                    tryDirectTcpConnect(ipStr)
                }
            }
        }

        val mgr = wifiP2pManager
        val ch = mgr?.let {
            runCatching { it.initialize(context, Looper.getMainLooper(), null) }.getOrNull()
        }
        if (mgr != null && ch != null) {
            channel = ch
            registerP2pReceiver()

            // Check if already in an existing Wi-Fi Direct group
            runCatching {
                mgr.requestConnectionInfo(ch) { info -> handleConnectionInfo(info) }
            }

            // Path 3A: Direct QR Wi-Fi Direct group credentials (API 29+, bypasses slow discovery)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                target.p2pSsid.isNotBlank() &&
                target.p2pPassphrase.isNotBlank()
            ) {
                mainHandler.postDelayed({
                    if (running.get() && clientSockets.isEmpty()) {
                        connectToDirectP2pGroup(mgr, ch, target.p2pSsid, target.p2pPassphrase)
                    }
                }, 800L)
            }

            // Path 3B: Wi-Fi Direct DNS-SD discovery + peer discovery fallback
            runCatching {
                mgr.setDnsSdResponseListeners(
                    ch,
                    { _, _, _ -> },
                    { _, txtRecordMap, srcDevice ->
                        if (txtRecordMap[Constants.TXT_TEAM_KEY] == target.roomCode) {
                            connectToP2pDevice(srcDevice)
                        }
                    }
                )
                val req = WifiP2pDnsSdServiceRequest.newInstance()
                mgr.clearServiceRequests(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = startDnsSdSearch(mgr, ch, req)
                    override fun onFailure(reason: Int) = startDnsSdSearch(mgr, ch, req)
                })
            }

            val fallback = Runnable {
                if (running.get() && clientSockets.isEmpty()) {
                    runCatching { mgr.discoverPeers(ch, null) }
                }
            }
            peerFallbackRunnable = fallback
            mainHandler.postDelayed(fallback, Constants.DISCOVERY_DNS_SD_MS)
        }

        val timeout = Runnable {
            if (running.get() && clientSockets.isEmpty()) {
                callback.onDiscoveryTimedOut()
            }
        }
        discoveryTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, Constants.DISCOVERY_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun startDnsSdSearch(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        req: WifiP2pDnsSdServiceRequest
    ) {
        if (!running.get()) return
        runCatching {
            mgr.addServiceRequest(ch, req, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    runCatching {
                        mgr.discoverServices(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() = Unit
                            override fun onFailure(reason: Int) {
                                runCatching { mgr.discoverPeers(ch, null) }
                            }
                        })
                    }
                }

                override fun onFailure(reason: Int) {
                    runCatching { mgr.discoverPeers(ch, null) }
                }
            })
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDirectP2pGroup(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        ssid: String,
        passphrase: String
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastP2pConnectAttemptMs < 5_000L) return
        lastP2pConnectAttemptMs = now
        runCatching {
            val cfg = WifiP2pConfig.Builder()
                .setNetworkName(ssid)
                .setPassphrase(passphrase)
                .build()
            mgr.connect(ch, cfg, null)
        }
    }

    private fun startHostLanBeacon(teamCode: String, deviceName: String) {
        val r = object : Runnable {
            override fun run() {
                if (!running.get() || !isHostMode) return
                ioExecutor.execute {
                    runCatching {
                        val payload = "$BEACON_PREFIX$teamCode|${deviceName.replace("|", "")}|${Constants.TCP_CONTROL_PORT}"
                        val bytes = payload.toByteArray(Charsets.UTF_8)
                        DatagramSocket().use { sock ->
                            sock.broadcast = true
                            val targets = getBroadcastAddresses()
                            for (bAddr in targets) {
                                runCatching {
                                    val pkt = DatagramPacket(bytes, bytes.size, bAddr, Constants.UDP_DISCOVERY_PORT)
                                    sock.send(pkt)
                                }
                            }
                        }
                    }
                }
                mainHandler.postDelayed(this, 1_200L)
            }
        }
        hostBeaconRunnable = r
        mainHandler.post(r)
    }

    private fun startMemberLanBeaconListener(targetCode: String) {
        ioExecutor.execute {
            runCatching {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 500
                    bind(InetSocketAddress(Constants.UDP_DISCOVERY_PORT))
                }
                discoverySocket = sock
                val buf = ByteArray(512)
                while (running.get() && clientSockets.isEmpty() && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                    } catch (_: Exception) {
                        continue
                    }
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    if (msg.startsWith(BEACON_PREFIX)) {
                        val parts = msg.split("|")
                        if (parts.size >= 2 && parts[1].trim() == targetCode) {
                            connectTcpClient(pkt.address)
                            break
                        }
                    }
                }
            }
        }
    }

    private fun getBroadcastAddresses(): List<InetAddress> {
        val list = mutableListOf<InetAddress>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                iface.interfaceAddresses.forEach { ia ->
                    if (ia.address is Inet4Address) {
                        ia.broadcast?.let { list.add(it) }
                    }
                }
            }
        }
        runCatching { list.add(InetAddress.getByName("255.255.255.255")) }
        return list.distinct()
    }

    private fun tryDirectTcpConnect(ipStr: String) {
        if (!running.get() || clientSockets.isNotEmpty()) return
        runCatching {
            val addr = InetAddress.getByName(ipStr)
            val sock = Socket()
            sock.connect(InetSocketAddress(addr, Constants.TCP_CONTROL_PORT), 1800)
            sock.tcpNoDelay = true
            if (clientSockets.isEmpty() && running.get()) {
                cancelTimers()
                registerSocket(DjTokenManager.ANCHOR_ID, sock)
            } else {
                sock.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerDnsSdService(mgr: WifiP2pManager, teamCode: String) {
        val ch = channel ?: return
        val record = mapOf(
            Constants.TXT_TEAM_KEY to teamCode,
            Constants.TXT_VERSION_KEY to Constants.PROTOCOL_VERSION.toString()
        )
        val serviceInfo = WifiP2pDnsSdServiceInfo.newInstance(
            "SyncWave",
            Constants.SERVICE_TYPE_DNS_SD,
            record
        )
        mgr.clearLocalServices(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                runCatching { mgr.addLocalService(ch, serviceInfo, null) }
            }

            override fun onFailure(reason: Int) {
                runCatching { mgr.addLocalService(ch, serviceInfo, null) }
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun connectToP2pDevice(device: WifiP2pDevice) {
        val ch = channel ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastP2pConnectAttemptMs < 5_000L) return
        lastP2pConnectAttemptMs = now
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        runCatching { wifiP2pManager?.connect(ch, config, null) }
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
        if (!connectingTcp.compareAndSet(false, true)) return
        ioExecutor.execute {
            try {
                if (clientSockets.isNotEmpty() || !running.get()) return@execute
                val sock = Socket()
                sock.connect(InetSocketAddress(anchorAddress, Constants.TCP_CONTROL_PORT), 4000)
                sock.tcpNoDelay = true
                cancelTimers()
                registerSocket(DjTokenManager.ANCHOR_ID, sock)
            } catch (e: Exception) {
                if (running.get() && clientSockets.isEmpty()) {
                    // Do not cancel remaining discovery paths on single TCP miss; log only if needed
                }
            } finally {
                connectingTcp.set(false)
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
        connectingTcp.set(false)
        cancelTimers()
        unregisterP2pReceiver()

        try {
            discoverySocket?.close()
        } catch (_: Exception) {
        }
        discoverySocket = null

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
        hostBeaconRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryTimeoutRunnable = null
        peerFallbackRunnable = null
        hostBeaconRunnable = null
    }
}
