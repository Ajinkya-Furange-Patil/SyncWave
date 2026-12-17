package com.syncwave.app.mesh

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.syncwave.app.data.TrackCacheManager
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.security.ChaCha20Poly1305
import com.syncwave.app.util.Constants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Unified Local IP Mesh Transport (`TCP 45455` + `UDP 45456` beacon + `NsdManager` mDNS `_syncwave._tcp.`
 * + Direct QR IP + Instant Local-Only Hotspot `LocalOnlyHotspot` / `WifiNetworkSpecifier`)
 * with ChaCha20-Poly1305 authenticated TCP control & file framing.
 */
class LanMeshTransport(
    private val context: Context,
    private val cacheManager: TrackCacheManager
) : MeshTransport {

    companion object {
        private const val FRAME_JSON: Byte = 1
        private const val FRAME_FILE: Byte = 2
        private const val FRAME_ENC: Byte = 3

        private const val INNER_JSON: Byte = 1
        private const val INNER_FILE_START: Byte = 2
        private const val INNER_FILE_CHUNK: Byte = 3
        private const val INNER_FILE_END: Byte = 4

        private const val BEACON_PREFIX = "SW_ROOM|"
        private const val DIR_HOST_TO_MEMBER: Byte = 0x48 // 'H'
        private const val DIR_MEMBER_TO_HOST: Byte = 0x4D // 'M'
    }

    val networkHelper = LocalNetworkHelper(context)
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool()
    private var probeExecutor: ExecutorService? = null

    private var callback: MeshCallback? = null
    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private val running = AtomicBoolean(false)
    private val anchorClaimed = AtomicBoolean(false)
    private val handshakeVerified = AtomicBoolean(false)
    private var isHostMode = false
    private var activeTeamCode = ""
    private var activeRoomSecret = ""
    private var hostDeviceName = Build.MODEL
    private val nextEndpointSeq = AtomicLong(1)
    private val nextPayloadId = AtomicLong(100)

    private val clientSockets = ConcurrentHashMap<String, PeerSocket>()
    private var discoveryTimeoutRunnable: Runnable? = null
    private var hotspotJoinFallbackRunnable: Runnable? = null
    private var subnetFallbackRunnable: Runnable? = null
    private var hostBeaconRunnable: Runnable? = null

    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolvingService = AtomicBoolean(false)

    @Volatile
    var tcpServerListening: Boolean = false
        private set
    @Volatile
    var nsdStatus: String = "Idle"
        private set
    @Volatile
    var udpDiscoveryActive: Boolean = false
        private set
    @Volatile
    var lastTransportNote: String = "Idle"
        private set

    data class TransportDiagnostics(
        val isHost: Boolean,
        val teamCode: String,
        val running: Boolean,
        val tcpServerListening: Boolean,
        val connectedSocketCount: Int,
        val nsdStatus: String,
        val udpDiscoveryActive: Boolean,
        val wifiBound: Boolean,
        val localInterfaces: List<RoomQrCodec.LocalInterfaceIp>,
        val gateways: List<String>,
        val instantHotspotSsid: String,
        val lastNote: String
    )

    private class PeerSocket(
        val endpointId: String,
        val socket: Socket,
        val out: DataOutputStream,
        val address: InetAddress
    ) {
        @Volatile var txKey: ByteArray? = null
        @Volatile var rxKey: ByteArray? = null
        @Volatile var txDir: Byte = DIR_HOST_TO_MEMBER
        @Volatile var rxDir: Byte = DIR_MEMBER_TO_HOST
        val txSeq = AtomicLong(1L)
        var lastRxSeq: Long = 0L

        fun wipeKeys() {
            txKey?.fill(0)
            rxKey?.fill(0)
            txKey = null
            rxKey = null
        }
    }

    fun getDiagnosticsSnapshot(): TransportDiagnostics {
        return TransportDiagnostics(
            isHost = isHostMode,
            teamCode = activeTeamCode,
            running = running.get(),
            tcpServerListening = tcpServerListening,
            connectedSocketCount = clientSockets.size,
            nsdStatus = nsdStatus,
            udpDiscoveryActive = udpDiscoveryActive,
            wifiBound = networkHelper.boundWifiNetwork != null,
            localInterfaces = RoomQrCodec.getLocalInterfaceIps(),
            gateways = networkHelper.getGatewayCandidates(),
            instantHotspotSsid = networkHelper.instantHotspotSsid,
            lastNote = lastTransportNote
        )
    }

    fun setActiveRoomSecret(secret: String) {
        activeRoomSecret = secret
    }

    override fun startHosting(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        stopAll()
        this.callback = callback
        this.isHostMode = true
        this.activeTeamCode = teamCode
        this.hostDeviceName = localDeviceName
        running.set(true)

        acquireWifiLocks()
        networkHelper.bindProcessForSession(isHost = true)
        lastTransportNote = "Hosting ROOM-$teamCode (TCP ${Constants.TCP_CONTROL_PORT})"
        startTcpServer()
        registerNsdService(teamCode)
        startHostLanBeacon(teamCode, localDeviceName)
        emitHostQr()
    }

    override fun refreshHostAdvertisement() {
        if (!running.get() || !isHostMode || activeTeamCode.isBlank()) return
        networkHelper.bindProcessForSession(isHost = true)
        if (serverSocket == null || serverSocket?.isClosed == true) {
            startTcpServer()
        }
        unregisterNsdService()
        registerNsdService(activeTeamCode)
        hostBeaconRunnable?.let {
            mainHandler.removeCallbacks(it)
            mainHandler.post(it)
        } ?: startHostLanBeacon(activeTeamCode, hostDeviceName)
        emitHostQr()
    }

    fun startInstantHotspot(onResult: (Boolean, String?) -> Unit) {
        if (!running.get() || !isHostMode) {
            onResult(false, "Start or open a Room first")
            return
        }
        networkHelper.startLocalOnlyHotspot(
            onStarted = { ssid, _ ->
                if (!running.get()) return@startLocalOnlyHotspot
                refreshHostAdvertisement()
                onResult(true, ssid)
            },
            onFailed = { reason ->
                onResult(false, reason)
            }
        )
    }

    fun stopInstantHotspot() {
        networkHelper.stopLocalOnlyHotspot()
        if (running.get() && isHostMode) {
            refreshHostAdvertisement()
        }
    }

    private fun emitHostQr() {
        val lanIps = RoomQrCodec.getLocalIpv4Addresses()
        val qr = RoomQrCodec.encode(
            roomCode = activeTeamCode,
            lanIps = lanIps,
            p2pSsid = networkHelper.instantHotspotSsid,
            p2pPassphrase = networkHelper.instantHotspotPassphrase,
            roomSecret = activeRoomSecret
        )
        mainHandler.post { callback?.onHostInfoUpdated(qr) }
    }

    override fun startJoining(teamCode: String, localDeviceName: String, callback: MeshCallback) {
        startJoiningInternal(
            RoomQrCodec.RoomQrPayload(teamCode, emptyList(), "", "", ""),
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
        anchorClaimed.set(false)
        handshakeVerified.set(false)
        running.set(true)

        acquireWifiLocks()
        networkHelper.bindProcessForSession(isHost = false)
        probeExecutor = Executors.newFixedThreadPool(16)
        lastTransportNote = if (target.lanIps.isNotEmpty()) {
            "Connecting to QR IPs: ${target.lanIps.joinToString(", ")}"
        } else {
            "Searching local network via mDNS & gateway"
        }

        probePriorityTargets(target.lanIps, networkHelper.getGatewayCandidates())
        startNsdDiscovery(target.roomCode)
        startMemberLanBeaconListener(target.roomCode)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            target.p2pSsid.isNotBlank() &&
            target.p2pPassphrase.isNotBlank()
        ) {
            val hotspotJoin = Runnable {
                if (!running.get() || handshakeVerified.get() || anchorClaimed.get()) return@Runnable
                networkHelper.requestHotspotNetwork(
                    ssid = target.p2pSsid,
                    passphrase = target.p2pPassphrase,
                    onConnected = { _, gateways ->
                        if (!running.get() || handshakeVerified.get()) return@requestHotspotNetwork
                        probePriorityTargets(target.lanIps, gateways)
                        restartNsdDiscovery(target.roomCode)
                    },
                    onUnavailable = {}
                )
            }
            hotspotJoinFallbackRunnable = hotspotJoin
            mainHandler.postDelayed(hotspotJoin, 1_200L)
        }

        val subnetFallback = Runnable {
            if (running.get() && !handshakeVerified.get() && !anchorClaimed.get()) {
                startLocalSubnetSweep(target.lanIps)
            }
        }
        subnetFallbackRunnable = subnetFallback
        mainHandler.postDelayed(subnetFallback, 3_500L)

        val timeout = Runnable {
            if (running.get() && !handshakeVerified.get()) {
                lastTransportNote = "Discovery timed out after ${Constants.DISCOVERY_TIMEOUT_MS / 1000}s"
                callback.onDiscoveryTimedOut()
            }
        }
        discoveryTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, Constants.DISCOVERY_TIMEOUT_MS)
    }

    private fun probePriorityTargets(qrIps: List<String>, gatewayIps: List<String>) {
        val exec = probeExecutor ?: return
        val targets = LinkedHashSet<String>()
        qrIps.filter { it.isNotBlank() }.forEach { targets.add(it) }
        gatewayIps.filter { it.isNotBlank() }.forEach { targets.add(it) }
        for (ipStr in targets) {
            if (!running.get() || anchorClaimed.get()) return
            runCatching {
                exec.execute {
                    if (!running.get() || anchorClaimed.get()) return@execute
                    val addr = runCatching { InetAddress.getByName(ipStr) }.getOrNull() ?: return@execute
                    if (addr is Inet4Address) {
                        tryConnectAndRegisterAnchor(addr, 1_500)
                    }
                }
            }
        }
    }

    private fun startLocalSubnetSweep(alreadyProbed: List<String>) {
        val exec = probeExecutor ?: return
        ioExecutor.execute {
            val skip = HashSet<String>(alreadyProbed)
            skip.addAll(networkHelper.getGatewayCandidates())
            val localIfaces = RoomQrCodec.getLocalInterfaceIps()
            localIfaces.forEach { skip.add(it.ip) }

            for (iface in localIfaces) {
                val parts = iface.ip.split(".")
                if (parts.size != 4) continue
                val prefix = "${parts[0]}.${parts[1]}.${parts[2]}."
                for (host in 1..254) {
                    if (!running.get() || anchorClaimed.get() || handshakeVerified.get()) return@execute
                    val candidate = "$prefix$host"
                    if (candidate in skip) continue
                    runCatching {
                        exec.execute {
                            if (!running.get() || anchorClaimed.get() || handshakeVerified.get()) return@execute
                            val addr = runCatching { InetAddress.getByName(candidate) }.getOrNull() ?: return@execute
                            tryConnectAndRegisterAnchor(addr, 240)
                        }
                    }
                }
            }
        }
    }

    private fun registerNsdService(teamCode: String) {
        val mgr = nsdManager ?: return
        val primaryIp = RoomQrCodec.getLocalIpv4Addresses().firstOrNull()
        val info = NsdServiceInfo().apply {
            serviceName = "${Constants.NSD_SERVICE_PREFIX}$teamCode"
            serviceType = Constants.SERVICE_TYPE_NSD
            port = Constants.TCP_CONTROL_PORT
            runCatching {
                setAttribute(Constants.TXT_TEAM_KEY, teamCode)
                setAttribute(Constants.TXT_VERSION_KEY, Constants.PROTOCOL_VERSION.toString())
                if (!primaryIp.isNullOrBlank()) {
                    setAttribute("sw_ip", primaryIp)
                }
            }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                nsdStatus = "Registered (${serviceInfo.serviceName})"
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                nsdStatus = "Registration failed (code $errorCode)"
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                nsdStatus = "Idle"
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdRegistrationListener = listener
        nsdStatus = "Registering ${Constants.SERVICE_TYPE_NSD}"
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            nsdRegistrationListener = null
            nsdStatus = "Unavailable (${err.javaClass.simpleName})"
        }
    }

    private fun unregisterNsdService() {
        val listener = nsdRegistrationListener ?: return
        nsdRegistrationListener = null
        runCatching { nsdManager?.unregisterService(listener) }
    }

    private fun restartNsdDiscovery(targetCode: String) {
        stopNsdDiscovery()
        startNsdDiscovery(targetCode)
    }

    private fun startNsdDiscovery(targetCode: String) {
        val mgr = nsdManager ?: return
        resolveQueue.clear()
        resolvingService.set(false)

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                nsdStatus = "Searching ${Constants.SERVICE_TYPE_NSD}"
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!running.get() || anchorClaimed.get()) return
                if (!serviceInfo.serviceType.contains("syncwave")) return
                if (serviceInfo.serviceName == "${Constants.NSD_SERVICE_PREFIX}$targetCode" ||
                    serviceInfo.serviceName.startsWith(Constants.NSD_SERVICE_PREFIX)
                ) {
                    nsdStatus = "Found ${serviceInfo.serviceName}, resolving…"
                    resolveQueue.offer(serviceInfo)
                    drainNextNsdResolve(targetCode)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) {
                if (!handshakeVerified.get()) nsdStatus = "Stopped"
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                nsdStatus = "Discovery failed (code $errorCode)"
                stopNsdDiscovery()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        nsdDiscoveryListener = listener
        nsdStatus = "Starting mDNS discovery"
        runCatching {
            mgr.discoverServices(Constants.SERVICE_TYPE_NSD, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            nsdDiscoveryListener = null
            nsdStatus = "mDNS error (${err.javaClass.simpleName})"
        }
    }

    private fun drainNextNsdResolve(targetCode: String) {
        val mgr = nsdManager ?: return
        if (!running.get() || anchorClaimed.get()) {
            resolveQueue.clear()
            return
        }
        val next = resolveQueue.peek() ?: return
        if (!resolvingService.compareAndSet(false, true)) return
        resolveQueue.poll() ?: run {
            resolvingService.set(false)
            return
        }

        @Suppress("DEPRECATION")
        runCatching {
            mgr.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    resolvingService.set(false)
                    drainNextNsdResolve(targetCode)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    resolvingService.set(false)
                    if (!running.get() || anchorClaimed.get()) return

                    val txtRoom = serviceInfo.attributes?.get(Constants.TXT_TEAM_KEY)
                        ?.let { String(it, Charsets.UTF_8) }
                    val prefix = "${Constants.NSD_SERVICE_PREFIX}$targetCode"
                    val nameMatches = serviceInfo.serviceName == prefix ||
                        serviceInfo.serviceName.startsWith("$prefix ")
                    if (txtRoom != null && txtRoom != targetCode) {
                        drainNextNsdResolve(targetCode)
                        return
                    }
                    if (!nameMatches && txtRoom != targetCode) {
                        drainNextNsdResolve(targetCode)
                        return
                    }

                    val txtIp = serviceInfo.attributes?.get("sw_ip")
                        ?.let { String(it, Charsets.UTF_8) }
                    @Suppress("DEPRECATION")
                    val resolvedHost = serviceInfo.host
                    val ipv4 = (resolvedHost as? Inet4Address)
                        ?: txtIp?.let { runCatching { InetAddress.getByName(it) as? Inet4Address }.getOrNull() }

                    @Suppress("DEPRECATION")
                    val port = if (serviceInfo.port > 0) serviceInfo.port else Constants.TCP_CONTROL_PORT
                    if (ipv4 != null) {
                        nsdStatus = "Resolved ${ipv4.hostAddress}:$port"
                        lastTransportNote = "mDNS resolved ${ipv4.hostAddress}:$port"
                        ioExecutor.execute {
                            tryConnectAndRegisterAnchor(ipv4, 2_500, port)
                        }
                    }
                    drainNextNsdResolve(targetCode)
                }
            })
        }.onFailure {
            resolvingService.set(false)
        }
    }

    private fun stopNsdDiscovery() {
        resolveQueue.clear()
        resolvingService.set(false)
        val listener = nsdDiscoveryListener ?: return
        nsdDiscoveryListener = null
        runCatching { nsdManager?.stopServiceDiscovery(listener) }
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
                            val targets = RoomQrCodec.getLocalInterfaceIps().mapNotNull { it.broadcast }.distinct()
                            for (bAddr in targets) {
                                runCatching {
                                    val pkt = DatagramPacket(bytes, bytes.size, bAddr, Constants.UDP_DISCOVERY_PORT)
                                    sock.send(pkt)
                                }
                            }
                        }
                    }
                }
                mainHandler.postDelayed(this, 1_000L)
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
                        bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0)), Constants.UDP_DISCOVERY_PORT))
                    }
                }.getOrNull()
                if (bound != null) {
                    sock = bound
                    break
                }
                Thread.sleep(120L)
            }
            if (sock == null) {
                udpDiscoveryActive = false
                return@execute
            }
            discoverySocket = sock
            udpDiscoveryActive = true
            val buf = ByteArray(512)
            while (running.get() && !handshakeVerified.get() && !sock.isClosed) {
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
                        val addr = pkt.address as? Inet4Address
                        if (addr != null) {
                            ioExecutor.execute { tryConnectAndRegisterAnchor(addr, 2_500) }
                        }
                    }
                }
            }
        }
    }

    private fun tryConnectAndRegisterAnchor(
        addr: InetAddress,
        timeoutMs: Int,
        port: Int = Constants.TCP_CONTROL_PORT
    ) {
        if (!running.get() || anchorClaimed.get() || handshakeVerified.get()) return
        val sock = networkHelper.createWifiBoundSocket()
        try {
            sock.connect(InetSocketAddress(addr, port), timeoutMs)
            sock.tcpNoDelay = true
            if (running.get() && !handshakeVerified.get() && anchorClaimed.compareAndSet(false, true)) {
                registerSocket(DjTokenManager.ANCHOR_ID, sock)
            } else {
                runCatching { sock.close() }
            }
        } catch (_: Exception) {
            runCatching { sock.close() }
        }
    }

    /**
     * Host sends HANDSHAKE_OK in plaintext JSON frame, then atomically enables ChaCha20-Poly1305
     * on the same serialized socket stream before invoking [onEncryptedReady].
     */
    fun sendHandshakeOkAndEnableEncryption(
        endpointId: String,
        handshakeOkBytes: ByteArray,
        txKey: ByteArray,
        rxKey: ByteArray,
        onEncryptedReady: () -> Unit
    ) {
        val peer = clientSockets[endpointId] ?: return
        ioExecutor.execute {
            try {
                synchronized(peer.out) {
                    peer.rxKey = rxKey.copyOf()
                    peer.rxDir = DIR_MEMBER_TO_HOST
                    peer.txDir = DIR_HOST_TO_MEMBER
                    peer.out.writeByte(FRAME_JSON.toInt())
                    peer.out.writeInt(handshakeOkBytes.size)
                    peer.out.write(handshakeOkBytes)
                    peer.out.flush()
                    peer.txKey = txKey.copyOf()
                }
                onEncryptedReady()
            } catch (_: Exception) {
                disconnectEndpoint(endpointId)
            }
        }
    }

    /**
     * Member enables ChaCha20-Poly1305 synchronously on readLoop immediately upon verifying HANDSHAKE_OK.
     */
    fun enableMemberEncryptionImmediately(endpointId: String, txKey: ByteArray, rxKey: ByteArray) {
        val peer = clientSockets[endpointId] ?: return
        synchronized(peer.out) {
            peer.txDir = DIR_MEMBER_TO_HOST
            peer.rxDir = DIR_HOST_TO_MEMBER
            peer.txKey = txKey.copyOf()
            peer.rxKey = rxKey.copyOf()
        }
    }

    fun markHandshakeVerified() {
        handshakeVerified.set(true)
        lastTransportNote = if (isHostMode) {
            "Hosting • ${clientSockets.size} connected (Encrypted)"
        } else {
            "Connected to ${clientSockets[DjTokenManager.ANCHOR_ID]?.address?.hostAddress ?: "Host"} (Encrypted)"
        }
        cancelDiscoveryTimers()
        stopNsdDiscovery()
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        udpDiscoveryActive = false
        probeExecutor?.shutdownNow()
        probeExecutor = null
        if (!isHostMode) {
            val anchorAddr = clientSockets[DjTokenManager.ANCHOR_ID]?.address
            networkHelper.bindProcessForSession(isHost = false, peerIp = anchorAddr)
        }
    }

    fun resetWrongRoomCandidate(endpointId: String) {
        val peer = clientSockets.remove(endpointId)
        peer?.wipeKeys()
        runCatching { peer?.socket?.close() }
        if (!isHostMode && running.get() && !handshakeVerified.get()) {
            anchorClaimed.set(false)
        }
    }

    fun cancelTimeoutWithoutStopping() {
        cancelDiscoveryTimers()
    }

    private fun startTcpServer() {
        ioExecutor.execute {
            var srv: ServerSocket? = null
            var lastErr: Exception? = null
            for (attempt in 0 until 4) {
                if (!running.get()) return@execute
                try {
                    srv = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0)), Constants.TCP_CONTROL_PORT))
                    }
                    break
                } catch (e: Exception) {
                    lastErr = e
                    Thread.sleep(150L)
                }
            }
            if (srv == null) {
                tcpServerListening = false
                lastTransportNote = "TCP ${Constants.TCP_CONTROL_PORT} bind failed: ${lastErr?.message}"
                if (running.get()) {
                    mainHandler.post {
                        callback?.onTransportFailed(
                            "Unable to open local host socket on port ${Constants.TCP_CONTROL_PORT}: ${lastErr?.message ?: "Permission/port error"}"
                        )
                    }
                }
                return@execute
            }
            serverSocket = srv
            tcpServerListening = true
            try {
                while (running.get() && !srv.isClosed) {
                    val sock = srv.accept()
                    sock.tcpNoDelay = true
                    val epId = "ep_${nextEndpointSeq.getAndIncrement()}"
                    registerSocket(epId, sock)
                }
            } catch (_: Exception) {
                // Closed on teardown
            } finally {
                tcpServerListening = false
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

    private fun writeEncryptedInnerFrame(peer: PeerSocket, innerBytes: ByteArray) {
        val key = peer.txKey ?: return
        val seq = peer.txSeq.getAndIncrement()
        val nonce = ChaCha20Poly1305.buildTcpNonce(peer.txDir, seq)
        val aad = buildTcpAad(seq)
        val (cipher, tag) = ChaCha20Poly1305.seal(key, nonce, aad, innerBytes)
        peer.out.writeByte(FRAME_ENC.toInt())
        peer.out.writeLong(seq)
        peer.out.writeInt(cipher.size)
        peer.out.write(cipher)
        peer.out.write(tag)
    }

    private fun buildTcpAad(seq: Long): ByteArray {
        val aad = ByteArray(9)
        aad[0] = FRAME_ENC
        for (i in 0 until 8) {
            aad[1 + i] = ((seq ushr (56 - 8 * i)) and 0xFFL).toByte()
        }
        return aad
    }

    private fun readLoop(peer: PeerSocket) {
        var activeFileOut: FileOutputStream? = null
        var activeFileTarget: File? = null
        var activeFileMeta: TrackMetadata? = null
        var activeFileReceived = 0L

        try {
            val input = DataInputStream(BufferedInputStream(peer.socket.getInputStream()))
            while (running.get() && !peer.socket.isClosed) {
                val frameType = input.readByte()
                when (frameType) {
                    FRAME_JSON -> {
                        // Disallow unencrypted JSON frames once authenticated session encryption is active
                        if (peer.rxKey != null) break
                        val len = input.readInt()
                        if (len <= 0 || len > 1_048_576) break
                        val bytes = ByteArray(len)
                        input.readFully(bytes)
                        callback?.onControlPacketReceived(peer.endpointId, bytes)
                    }
                    FRAME_ENC -> {
                        val key = peer.rxKey ?: break
                        val seq = input.readLong()
                        if (seq <= peer.lastRxSeq) break
                        val cipherLen = input.readInt()
                        if (cipherLen <= 0 || cipherLen > 1_048_576) break
                        val cipher = ByteArray(cipherLen)
                        input.readFully(cipher)
                        val tag = ByteArray(ChaCha20Poly1305.TAG_BYTES)
                        input.readFully(tag)

                        val nonce = ChaCha20Poly1305.buildTcpNonce(peer.rxDir, seq)
                        val plain = ChaCha20Poly1305.open(key, nonce, buildTcpAad(seq), cipher, tag)
                            ?: break
                        peer.lastRxSeq = seq

                        val inner = DataInputStream(ByteArrayInputStream(plain))
                        when (inner.readByte()) {
                            INNER_JSON -> {
                                val jLen = inner.readInt()
                                if (jLen <= 0 || jLen > plain.size) break
                                val jsonBytes = ByteArray(jLen)
                                inner.readFully(jsonBytes)
                                callback?.onControlPacketReceived(peer.endpointId, jsonBytes)
                            }
                            INNER_FILE_START -> {
                                runCatching { activeFileOut?.close() }
                                val trackUuid = inner.readUTF()
                                val title = inner.readUTF()
                                val fileName = inner.readUTF()
                                val mimeType = inner.readUTF()
                                val sha256 = inner.readUTF()
                                val durationMs = inner.readLong()
                                val size = inner.readLong()
                                if (size <= 0 || size > Constants.MAX_TRACK_BYTES) break

                                val target = cacheManager.resolveSafeCacheFile(trackUuid, mimeType)
                                activeFileTarget = target
                                activeFileOut = target.outputStream()
                                activeFileReceived = 0L
                                activeFileMeta = TrackMetadata(
                                    trackUuid = trackUuid,
                                    fileName = fileName,
                                    title = title,
                                    artist = "Unknown Artist",
                                    mimeType = mimeType,
                                    fileSize = size,
                                    durationMs = durationMs,
                                    sha256 = sha256
                                )
                            }
                            INNER_FILE_CHUNK -> {
                                val meta = activeFileMeta ?: break
                                val fos = activeFileOut ?: break
                                val chunkLen = inner.readInt()
                                if (chunkLen <= 0 || chunkLen > 65_536) break
                                val chunk = ByteArray(chunkLen)
                                inner.readFully(chunk)
                                activeFileReceived += chunkLen
                                if (activeFileReceived > meta.fileSize) break
                                fos.write(chunk)
                                val pct = ((activeFileReceived * 100L) / meta.fileSize).toInt().coerceIn(0, 100)
                                callback?.onFileTransferProgress(peer.endpointId, meta.trackUuid, pct)
                            }
                            INNER_FILE_END -> {
                                val meta = activeFileMeta ?: break
                                val target = activeFileTarget ?: break
                                runCatching { activeFileOut?.close() }
                                activeFileOut = null
                                if (activeFileReceived == meta.fileSize) {
                                    callback?.onFileReceived(peer.endpointId, meta, target)
                                }
                                activeFileMeta = null
                                activeFileTarget = null
                            }
                            else -> break
                        }
                    }
                    FRAME_FILE -> {
                        // Legacy plaintext file frame only if unencrypted
                        if (peer.rxKey != null) break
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
            runCatching { activeFileOut?.close() }
            disconnectEndpoint(peer.endpointId)
        }
    }

    override fun sendControlPacket(endpointId: String, jsonBytes: ByteArray) {
        val peer = clientSockets[endpointId] ?: return
        ioExecutor.execute {
            try {
                synchronized(peer.out) {
                    if (peer.txKey != null) {
                        val baos = ByteArrayOutputStream(5 + jsonBytes.size)
                        DataOutputStream(baos).apply {
                            writeByte(INNER_JSON.toInt())
                            writeInt(jsonBytes.size)
                            write(jsonBytes)
                        }
                        writeEncryptedInnerFrame(peer, baos.toByteArray())
                    } else {
                        peer.out.writeByte(FRAME_JSON.toInt())
                        peer.out.writeInt(jsonBytes.size)
                        peer.out.write(jsonBytes)
                    }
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
                            if (peer.txKey != null) {
                                val startBaos = ByteArrayOutputStream()
                                DataOutputStream(startBaos).apply {
                                    writeByte(INNER_FILE_START.toInt())
                                    writeUTF(meta.trackUuid)
                                    writeUTF(meta.title)
                                    writeUTF(meta.fileName)
                                    writeUTF(meta.mimeType)
                                    writeUTF(meta.sha256)
                                    writeLong(meta.durationMs)
                                    writeLong(meta.fileSize)
                                }
                                writeEncryptedInnerFrame(peer, startBaos.toByteArray())

                                val buf = ByteArray(16384)
                                var sent = 0L
                                var read = stream.read(buf)
                                while (read > 0) {
                                    val chunkBaos = ByteArrayOutputStream(5 + read)
                                    DataOutputStream(chunkBaos).apply {
                                        writeByte(INNER_FILE_CHUNK.toInt())
                                        writeInt(read)
                                        write(buf, 0, read)
                                    }
                                    writeEncryptedInnerFrame(peer, chunkBaos.toByteArray())
                                    sent += read
                                    val pct = if (meta.fileSize > 0) ((sent * 100L) / meta.fileSize).toInt() else 100
                                    callback?.onFileTransferProgress(epId, meta.trackUuid, pct)
                                    read = stream.read(buf)
                                }

                                writeEncryptedInnerFrame(peer, byteArrayOf(INNER_FILE_END))
                            } else {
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
        peer.wipeKeys()
        runCatching { peer.socket.close() }
        callback?.onEndpointDisconnected(endpointId)
    }

    override fun stopAll() {
        running.set(false)
        anchorClaimed.set(false)
        handshakeVerified.set(false)
        tcpServerListening = false
        udpDiscoveryActive = false
        nsdStatus = "Idle"
        cancelTimers()
        unregisterNsdService()
        stopNsdDiscovery()
        releaseWifiLocks()

        probeExecutor?.shutdownNow()
        probeExecutor = null

        runCatching { discoverySocket?.close() }
        discoverySocket = null

        clientSockets.keys.toList().forEach { id ->
            clientSockets.remove(id)?.let {
                it.wipeKeys()
                runCatching { it.socket.close() }
            }
        }
        runCatching { serverSocket?.close() }
        serverSocket = null

        networkHelper.stopLocalOnlyHotspot()
        networkHelper.releaseHotspotNetwork()
        networkHelper.unbindProcessNetwork()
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
            if (wifiLock?.isHeld != true) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager?.createWifiLock(mode, "SyncWave::MeshWifi")?.apply {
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
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun cancelDiscoveryTimers() {
        discoveryTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        hotspotJoinFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        subnetFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        discoveryTimeoutRunnable = null
        hotspotJoinFallbackRunnable = null
        subnetFallbackRunnable = null
    }

    private fun cancelTimers() {
        cancelDiscoveryTimers()
        hostBeaconRunnable?.let { mainHandler.removeCallbacks(it) }
        hostBeaconRunnable = null
    }
}
