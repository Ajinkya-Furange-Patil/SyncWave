package com.syncwave.app.mesh

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.WifiManager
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
import java.util.concurrent.ExecutorService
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
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var p2pWifiLock: WifiManager.WifiLock? = null

    private var channel: WifiP2pManager.Channel? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()
    private val probeExecutor: ExecutorService = Executors.newFixedThreadPool(16)

    private var callback: MeshCallback? = null
    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private val running = AtomicBoolean(false)
    private val anchorClaimed = AtomicBoolean(false)
    private var isHostMode = false
    private var activeTeamCode = ""
    private var hostDeviceName = Build.MODEL
    private val nextEndpointSeq = AtomicLong(1)
    private val nextPayloadId = AtomicLong(100)
    private var lastP2pConnectAttemptMs = 0L

    private val clientSockets = ConcurrentHashMap<String, PeerSocket>()
    private var discoveryTimeoutRunnable: Runnable? = null
    private var peerFallbackRunnable: Runnable? = null
    private var directQrRetryRunnable: Runnable? = null
    private var hostBeaconRunnable: Runnable? = null
    private var hostP2pRefreshRunnable: Runnable? = null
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
                    if (!isHostMode && running.get() && !anchorClaimed.get()) {
                        val ch = channel ?: return
                        runCatching {
                            wifiP2pManager?.requestPeers(ch) { list ->
                                val targetPrefix = "${Constants.PEER_NAME_PREFIX}${activeTeamCode}_"
                                val match = list.deviceList.firstOrNull {
                                    it.deviceName.startsWith(targetPrefix)
                                } ?: list.deviceList.firstOrNull { it.isGroupOwner }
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

        acquireWifiLocks()
        startTcpServer()
        startHostLanBeacon(teamCode, localDeviceName)
        emitHostQr("", "")

        val mgr = wifiP2pManager ?: return
        val ch = runCatching { mgr.initialize(context, Looper.getMainLooper(), null) }.getOrNull() ?: return
        channel = ch
        registerP2pReceiver()

        // Clear stale P2P group cleanly before creating fresh Autonomous GO group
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
    override fun refreshHostAdvertisement() {
        if (!running.get() || !isHostMode || activeTeamCode.isBlank()) return
        if (serverSocket == null || serverSocket?.isClosed == true) {
            startTcpServer()
        }
        hostBeaconRunnable?.let {
            mainHandler.removeCallbacks(it)
            mainHandler.post(it)
        } ?: startHostLanBeacon(activeTeamCode, hostDeviceName)

        val mgr = wifiP2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            emitHostQr("", "")
            return
        }
        runCatching {
            mgr.requestGroupInfo(ch) { group ->
                if (!running.get()) return@requestGroupInfo
                if (group != null && group.isGroupOwner) {
                    onP2pGroupReady(mgr, ch, activeTeamCode)
                    emitHostQr(group.networkName.orEmpty(), group.passphrase.orEmpty())
                } else {
                    runCatching {
                        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() = createFreshP2pGroup(mgr, ch, activeTeamCode)
                            override fun onFailure(reason: Int) = createFreshP2pGroup(mgr, ch, activeTeamCode)
                        })
                    }.onFailure {
                        createFreshP2pGroup(mgr, ch, activeTeamCode)
                    }
                    emitHostQr("", "")
                }
            }
        }.onFailure {
            emitHostQr("", "")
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
                    // Preserve LAN/Hotspot TCP & UDP even if SoftAP Hotspot prevents createGroup;
                    // reuse active group if present.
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
        runCatching {
            mgr.requestGroupInfo(ch) { group ->
                if (group != null && group.isGroupOwner) {
                    emitHostQr(group.networkName.orEmpty(), group.passphrase.orEmpty())
                }
            }
        }
        // Register DNS-SD first, and ONLY start peer probe responder after addLocalService succeeds
        registerDnsSdService(mgr, ch, teamCode) {
            if (!running.get() || !isHostMode) return@registerDnsSdService
            runCatching { mgr.discoverPeers(ch, null) }
            scheduleHostP2pKeepAlive(mgr, ch)
        }
    }

    @SuppressLint("MissingPermission")
    private fun scheduleHostP2pKeepAlive(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        hostP2pRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (!running.get() || !isHostMode) return
                if (clientSockets.isEmpty()) {
                    runCatching { mgr.discoverPeers(ch, null) }
                }
                mainHandler.postDelayed(this, 6_500L)
            }
        }
        hostP2pRefreshRunnable = r
        mainHandler.postDelayed(r, 6_500L)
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
        anchorClaimed.set(false)
        running.set(true)

        acquireWifiLocks()

        // Path 1A: Listen for Host UDP 45456 beacons (with MulticastLock + bind retry)
        startMemberLanBeaconListener(target.roomCode)

        // Path 1B: Active Gateway + Local /24 Subnet Unicast TCP 45455 Scan (beats AP Isolation & OEM UDP drop)
        startMemberLanSubnetProbe(target.lanIps)

        val mgr = wifiP2pManager
        val ch = mgr?.let {
            runCatching { it.initialize(context, Looper.getMainLooper(), null) }.getOrNull()
        }
        if (mgr != null && ch != null) {
            channel = ch
            registerP2pReceiver()

            // Probe existing Wi-Fi Direct group if already formed
            runCatching {
                mgr.requestConnectionInfo(ch) { info -> handleConnectionInfo(info) }
            }

            // Path 2: QR Direct Wi-Fi P2P group credentials (API 29+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                target.p2pSsid.isNotBlank() &&
                target.p2pPassphrase.isNotBlank()
            ) {
                mainHandler.postDelayed({
                    if (running.get() && !anchorClaimed.get()) {
                        connectToDirectP2pGroup(mgr, ch, target.p2pSsid, target.p2pPassphrase)
                    }
                }, 400L)

                val retryDirect = Runnable {
                    if (running.get() && !anchorClaimed.get()) {
                        lastP2pConnectAttemptMs = 0L
                        connectToDirectP2pGroup(mgr, ch, target.p2pSsid, target.p2pPassphrase)
                    }
                }
                directQrRetryRunnable = retryDirect
                mainHandler.postDelayed(retryDirect, 6_000L)
            }

            // Path 3: Pure Offline Wi-Fi Direct DNS-SD + Stage 2 isGroupOwner Peer fallback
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
                if (running.get() && !anchorClaimed.get()) {
                    runCatching { mgr.discoverPeers(ch, null) }
                }
            }
            peerFallbackRunnable = fallback
            mainHandler.postDelayed(fallback, 4_500L)
        }

        val timeout = Runnable {
            if (running.get() && !anchorClaimed.get()) {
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
        val doConnect = {
            if (running.get() && !anchorClaimed.get()) {
                runCatching {
                    val cfg = WifiP2pConfig.Builder()
                        .setNetworkName(ssid)
                        .setPassphrase(passphrase)
                        .build()
                    mgr.connect(ch, cfg, null)
                }
            }
        }
        // Clear stale lingering P2P group only if no group currently exists cleanly
        runCatching {
            mgr.requestGroupInfo(ch) { group ->
                if (group != null && !group.isGroupOwner && group.networkName == ssid) {
                    runCatching { mgr.requestConnectionInfo(ch) { handleConnectionInfo(it) } }
                } else if (group != null) {
                    mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() { doConnect() }
                        override fun onFailure(reason: Int) { doConnect() }
                    })
                } else {
                    doConnect()
                }
            }
        }.onFailure { doConnect() }
    }

    private fun startHostLanBeacon(teamCode: String, deviceName: String) {
        hostBeaconRunnable?.let { mainHandler.removeCallbacks(it) }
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
                mainHandler.postDelayed(this, 900L)
            }
        }
        hostBeaconRunnable = r
        mainHandler.post(r)
    }

    private fun startMemberLanBeaconListener(targetCode: String) {
        ioExecutor.execute {
            var sock: DatagramSocket? = null
            for (attempt in 0 until 3) {
                if (!running.get()) return@execute
                val bound = runCatching {
                    DatagramSocket(null).apply {
                        reuseAddress = true
                        soTimeout = 450
                        bind(InetSocketAddress(Constants.UDP_DISCOVERY_PORT))
                    }
                }.getOrNull()
                if (bound != null) {
                    sock = bound
                    break
                }
                Thread.sleep(120L)
            }
            if (sock == null) return@execute
            discoverySocket = sock
            val buf = ByteArray(512)
            while (running.get() && !anchorClaimed.get() && !sock.isClosed) {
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
                        tryConnectAndRegisterAnchor(pkt.address, 2500)
                        if (anchorClaimed.get()) break
                    }
                }
            }
        }
    }

    private fun startMemberLanSubnetProbe(qrLanIps: List<String>) {
        ioExecutor.execute {
            val priorityIps = LinkedHashSet<String>()
            priorityIps.addAll(qrLanIps.filter { it.isNotBlank() })

            // Wi-Fi / Hotspot AP gateway is the #1 Host IP when joined to Host Hotspot
            @Suppress("DEPRECATION")
            val gwInt = wifiManager?.dhcpInfo?.gateway ?: 0
            if (gwInt != 0) {
                val gwIp = "${gwInt and 0xff}.${(gwInt shr 8) and 0xff}.${(gwInt shr 16) and 0xff}.${(gwInt shr 24) and 0xff}"
                if (gwIp != "0.0.0.0") priorityIps.add(gwIp)
            }
            priorityIps.add(Constants.ANCHOR_GO_IP)
            priorityIps.add("192.168.43.1")
            priorityIps.add("192.168.137.1")

            for (ipStr in priorityIps) {
                if (!running.get() || anchorClaimed.get()) return@execute
                probeExecutor.execute {
                    if (!running.get() || anchorClaimed.get()) return@execute
                    runCatching {
                        tryConnectAndRegisterAnchor(InetAddress.getByName(ipStr), 1200)
                    }
                }
            }

            // Active /24 unicast TCP sweep over local interfaces (bypasses UDP broadcast blocking)
            val localIps = RoomQrCodec.getLocalIpv4Addresses().toSet()
            val candidateIps = mutableListOf<String>()
            for (localIp in localIps) {
                val parts = localIp.split(".")
                if (parts.size == 4) {
                    val prefix = "${parts[0]}.${parts[1]}.${parts[2]}."
                    for (host in 1..254) {
                        val ip = "$prefix$host"
                        if (ip !in localIps && ip !in priorityIps) {
                            candidateIps.add(ip)
                        }
                    }
                }
            }

            for (ip in candidateIps) {
                if (!running.get() || anchorClaimed.get()) break
                probeExecutor.execute {
                    if (!running.get() || anchorClaimed.get()) return@execute
                    runCatching {
                        tryConnectAndRegisterAnchor(InetAddress.getByName(ip), 260)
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
                    val v4 = ia.address as? Inet4Address
                    if (v4 != null && !v4.isLoopbackAddress) {
                        ia.broadcast?.let { list.add(it) }
                        // Fallback for Android Hotspot SoftAP interfaces where ia.broadcast is null
                        val addrBytes = v4.address
                        val prefix = ia.networkPrefixLength.toInt().coerceIn(8, 30)
                        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
                        val ipInt = ((addrBytes[0].toInt() and 0xFF) shl 24) or
                            ((addrBytes[1].toInt() and 0xFF) shl 16) or
                            ((addrBytes[2].toInt() and 0xFF) shl 8) or
                            (addrBytes[3].toInt() and 0xFF)
                        val bcast = ipInt or mask.inv()
                        val bBytes = byteArrayOf(
                            ((bcast shr 24) and 0xFF).toByte(),
                            ((bcast shr 16) and 0xFF).toByte(),
                            ((bcast shr 8) and 0xFF).toByte(),
                            (bcast and 0xFF).toByte()
                        )
                        runCatching { list.add(InetAddress.getByAddress(bBytes)) }
                    }
                }
            }
        }
        listOf("192.168.43.255", "192.168.49.255", "192.168.137.255", "255.255.255.255").forEach {
            runCatching { list.add(InetAddress.getByName(it)) }
        }
        return list.distinct()
    }

    private fun tryConnectAndRegisterAnchor(addr: InetAddress, timeoutMs: Int) {
        if (!running.get() || anchorClaimed.get()) return
        val sock = Socket()
        try {
            sock.connect(InetSocketAddress(addr, Constants.TCP_CONTROL_PORT), timeoutMs)
            sock.tcpNoDelay = true
            if (running.get() && anchorClaimed.compareAndSet(false, true)) {
                cancelDiscoveryTimers()
                registerSocket(DjTokenManager.ANCHOR_ID, sock)
            } else {
                sock.close()
            }
        } catch (_: Exception) {
            runCatching { sock.close() }
        }
    }

    /**
     * Allows continuing discovery if an active LAN/P2P probe hit a different SyncWave room.
     */
    fun resetWrongRoomCandidate(endpointId: String) {
        val peer = clientSockets.remove(endpointId)
        runCatching { peer?.socket?.close() }
        if (!isHostMode && running.get()) {
            anchorClaimed.set(false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerDnsSdService(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        teamCode: String,
        onComplete: () -> Unit
    ) {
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
                runCatching {
                    mgr.addLocalService(ch, serviceInfo, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = onComplete()
                        override fun onFailure(reason: Int) = onComplete()
                    })
                }.onFailure { onComplete() }
            }

            override fun onFailure(reason: Int) {
                runCatching {
                    mgr.addLocalService(ch, serviceInfo, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = onComplete()
                        override fun onFailure(reason: Int) = onComplete()
                    })
                }.onFailure { onComplete() }
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun connectToP2pDevice(device: WifiP2pDevice) {
        val ch = channel ?: return
        if (anchorClaimed.get()) return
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
        if (!isHostMode && !info.isGroupOwner && !anchorClaimed.get()) {
            val goIp = info.groupOwnerAddress ?: InetAddress.getByName(Constants.ANCHOR_GO_IP)
            ioExecutor.execute { tryConnectAndRegisterAnchor(goIp, 3500) }
        }
    }

    private fun startTcpServer() {
        ioExecutor.execute {
            try {
                val srv = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(Constants.TCP_CONTROL_PORT))
                }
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
        anchorClaimed.set(false)
        cancelTimers()
        unregisterP2pReceiver()
        releaseWifiLocks()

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

    private fun acquireWifiLocks() {
        runCatching {
            if (multicastLock?.isHeld != true) {
                multicastLock = wifiManager?.createMulticastLock("SyncWave::DiscoveryMulticast")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            if (p2pWifiLock?.isHeld != true) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                p2pWifiLock = wifiManager?.createWifiLock(mode, "SyncWave::DiscoveryWifi")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseWifiLocks() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
        runCatching {
            if (p2pWifiLock?.isHeld == true) p2pWifiLock?.release()
        }
        p2pWifiLock = null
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

    private fun cancelDiscoveryTimers() {
        discoveryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        peerFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        directQrRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryTimeoutRunnable = null
        peerFallbackRunnable = null
        directQrRetryRunnable = null
    }

    private fun cancelTimers() {
        cancelDiscoveryTimers()
        hostBeaconRunnable?.let { mainHandler.removeCallbacks(it) }
        hostP2pRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        hostBeaconRunnable = null
        hostP2pRefreshRunnable = null
    }
}
