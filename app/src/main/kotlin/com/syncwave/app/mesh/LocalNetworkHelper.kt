package com.syncwave.app.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.syncwave.app.util.RadioCheckHelper
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages Wi-Fi / Hotspot network binding, gateway resolution, Instant Local-Only Hotspot
 * (`WifiManager.startLocalOnlyHotspot`), and Android 10+ `WifiNetworkSpecifier` auto-join.
 */
class LocalNetworkHelper(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    interface WifiStateObserver {
        fun onWifiAvailable(network: Network)
        fun onWifiLost()
    }

    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var requestedNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiMonitorCallback: ConnectivityManager.NetworkCallback? = null
    private val trackedWifiNetworks = java.util.Collections.synchronizedSet(HashSet<Network>())

    @Volatile
    var boundWifiNetwork: Network? = null
        private set

    @Volatile
    var instantHotspotSsid: String = ""
        private set

    @Volatile
    var instantHotspotPassphrase: String = ""
        private set

    val isInstantHotspotActive: Boolean
        get() = hotspotReservation != null && instantHotspotSsid.isNotBlank()

    fun isLocalNetworkReady(): Boolean {
        return wifiManager?.isWifiEnabled == true ||
            isInstantHotspotActive ||
            RadioCheckHelper.hasActiveWifiOrHotspotNetwork(appContext)
    }

    fun hasHotspotInterfaceActive(): Boolean {
        if (RadioCheckHelper.isWifiApEnabledSafe(wifiManager)) return true
        val ifaces = RoomQrCodec.getLocalInterfaceIps()
        return ifaces.any { RoomQrCodec.isHotspotInterfaceName(it.ifaceName) }
    }

    fun findActiveWifiNetwork(matchingIp: InetAddress? = null): Network? {
        val cm = connectivityManager ?: return null
        @Suppress("DEPRECATION")
        val networks = runCatching { cm.allNetworks }.getOrNull().orEmpty()
        val wifiNets = networks.filter { net ->
            val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull()
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (wifiNets.isEmpty()) return null
        if (matchingIp is Inet4Address) {
            val matched = wifiNets.firstOrNull { net ->
                val lp = runCatching { cm.getLinkProperties(net) }.getOrNull()
                lp?.linkAddresses?.any { la ->
                    val localV4 = la.address as? Inet4Address ?: return@any false
                    sameIpv4Prefix(localV4, matchingIp, la.prefixLength)
                } == true
            }
            if (matched != null) return matched
        }
        return wifiNets.first()
    }

    /**
     * Binds process sockets (including native C++ `UdpStreamSocket`) to the active Wi-Fi Network
     * when on a router/hotspot client so mobile data never hijacks local no-internet traffic.
     * Avoids overriding Dual-STA/AP Hotspot routing on Host when a SoftAP interface is serving peers.
     */
    fun bindProcessForSession(isHost: Boolean, peerIp: InetAddress? = null): Network? {
        val cm = connectivityManager ?: return null
        if (isHost && (isInstantHotspotActive || hasHotspotInterfaceActive())) {
            val matchingWifi = if (peerIp != null) findActiveWifiNetwork(peerIp) else null
            if (matchingWifi == null) {
                runCatching { cm.bindProcessToNetwork(null) }
                boundWifiNetwork = null
                return null
            }
        }
        val target = findActiveWifiNetwork(peerIp) ?: return null
        runCatching { cm.bindProcessToNetwork(target) }
        boundWifiNetwork = target
        return target
    }

    fun unbindProcessNetwork() {
        boundWifiNetwork = null
        runCatching { connectivityManager?.bindProcessToNetwork(null) }
    }

    fun createWifiBoundSocket(): Socket {
        val net = boundWifiNetwork ?: findActiveWifiNetwork()
        if (net != null) {
            val sock = runCatching { net.socketFactory.createSocket() }.getOrNull()
            if (sock != null) return sock
        }
        return Socket()
    }

    fun getGatewayCandidates(network: Network? = boundWifiNetwork ?: findActiveWifiNetwork()): List<String> {
        val candidates = LinkedHashSet<String>()
        val cm = connectivityManager
        if (cm != null && network != null) {
            val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
            extractGateways(lp).forEach { candidates.add(it) }
        }
        @Suppress("DEPRECATION")
        val gwInt = runCatching { wifiManager?.dhcpInfo?.gateway ?: 0 }.getOrDefault(0)
        if (gwInt != 0) {
            val gwIp = "${gwInt and 0xff}.${(gwInt shr 8) and 0xff}.${(gwInt shr 16) and 0xff}.${(gwInt shr 24) and 0xff}"
            if (gwIp != "0.0.0.0") candidates.add(gwIp)
        }
        candidates.add("192.168.43.1")
        candidates.add("192.168.137.1")
        candidates.add("192.168.49.1")
        return candidates.toList()
    }

    private fun extractGateways(lp: LinkProperties?): List<String> {
        if (lp == null) return emptyList()
        return lp.routes
            .mapNotNull { route -> (route.gateway as? Inet4Address)?.hostAddress }
            .filter { it != "0.0.0.0" }
            .distinct()
    }

    @SuppressLint("MissingPermission")
    fun startLocalOnlyHotspot(
        onStarted: (ssid: String, passphrase: String) -> Unit,
        onFailed: (reason: String) -> Unit
    ) {
        val wm = wifiManager
        if (wm == null) {
            onFailed("Wi-Fi hardware unavailable on this device")
            return
        }
        if (!wm.isWifiEnabled) {
            onFailed("Turn ON Wi-Fi first so Android can start Instant Hotspot")
            return
        }
        val requiredPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(appContext, requiredPerm) != PackageManager.PERMISSION_GRANTED) {
            onFailed("Grant Nearby Wi-Fi / Location permission in App Settings to start Instant Hotspot")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !RadioCheckHelper.isOsLocationEnabled(appContext)) {
            onFailed("Enable OS Location toggle for Instant Hotspot on Android 8–12")
            return
        }

        if (isInstantHotspotActive) {
            onStarted(instantHotspotSsid, instantHotspotPassphrase)
            return
        }
        stopLocalOnlyHotspot()

        runCatching {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    if (reservation == null) {
                        onFailed("Instant Hotspot returned no configuration")
                        return
                    }
                    hotspotReservation = reservation
                    val (ssid, pass) = extractCredentials(reservation)
                    if (ssid.isBlank() || pass.isBlank()) {
                        stopLocalOnlyHotspot()
                        onFailed("Device did not expose Instant Hotspot credentials; use Mobile Hotspot instead")
                        return
                    }
                    instantHotspotSsid = ssid
                    instantHotspotPassphrase = pass
                    // SoftAP interface may take ~300ms to receive its IPv4 address
                    mainHandler.postDelayed({ onStarted(ssid, pass) }, 350L)
                }

                override fun onStopped() {
                    hotspotReservation = null
                    instantHotspotSsid = ""
                    instantHotspotPassphrase = ""
                }

                override fun onFailed(reason: Int) {
                    hotspotReservation = null
                    instantHotspotSsid = ""
                    instantHotspotPassphrase = ""
                    val detail = when (reason) {
                        ERROR_INCOMPATIBLE_MODE -> "Turn off Mobile Hotspot/Tethering first, then retry Instant Hotspot"
                        ERROR_TETHERING_DISALLOWED -> "Instant Hotspot is blocked by device policy; use Mobile Hotspot or Wi-Fi"
                        else -> "Unable to start Instant Hotspot (code $reason); use Mobile Hotspot or shared Wi-Fi"
                    }
                    onFailed(detail)
                }
            }, mainHandler)
        }.onFailure { err ->
            onFailed("Instant Hotspot unavailable: ${err.message ?: "use Mobile Hotspot or Wi-Fi"}")
        }
    }

    fun stopLocalOnlyHotspot() {
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null
        instantHotspotSsid = ""
        instantHotspotPassphrase = ""
    }

    private fun extractCredentials(reservation: WifiManager.LocalOnlyHotspotReservation): Pair<String, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cfg = reservation.softApConfiguration
            val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cfg.wifiSsid?.bytes?.let { String(it, Charsets.UTF_8) }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                cfg.ssid.orEmpty()
            }.removeSurrounding("\"")
            val pass = cfg.passphrase.orEmpty()
            return ssid to pass
        }
        @Suppress("DEPRECATION")
        val legacy = reservation.wifiConfiguration
        @Suppress("DEPRECATION")
        val ssid = legacy?.SSID.orEmpty().removeSurrounding("\"")
        @Suppress("DEPRECATION")
        val pass = legacy?.preSharedKey.orEmpty().removeSurrounding("\"")
        return ssid to pass
    }

    fun requestHotspotNetwork(
        ssid: String,
        passphrase: String,
        onConnected: (Network, List<String>) -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ssid.isBlank() || passphrase.isBlank()) {
            onUnavailable()
            return
        }
        val cm = connectivityManager
        if (cm == null) {
            onUnavailable()
            return
        }
        releaseHotspotNetwork()

        val deliveredForNetwork = AtomicBoolean(false)
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .setWpa2Passphrase(passphrase)
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching { cm.bindProcessToNetwork(network) }
                boundWifiNetwork = network
                val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
                val hasV4 = lp?.linkAddresses?.any { it.address is Inet4Address } == true
                if (hasV4 && deliveredForNetwork.compareAndSet(false, true)) {
                    onConnected(network, getGatewayCandidates(network))
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                val hasV4 = linkProperties.linkAddresses.any { it.address is Inet4Address }
                if (hasV4 && deliveredForNetwork.compareAndSet(false, true)) {
                    runCatching { cm.bindProcessToNetwork(network) }
                    boundWifiNetwork = network
                    onConnected(network, extractGateways(linkProperties) + getGatewayCandidates(network))
                }
            }

            override fun onUnavailable() {
                onUnavailable()
            }

            override fun onLost(network: Network) {
                if (boundWifiNetwork == network) {
                    boundWifiNetwork = null
                    runCatching { cm.bindProcessToNetwork(null) }
                }
            }
        }
        requestedNetworkCallback = cb
        runCatching {
            cm.requestNetwork(request, cb)
        }.onFailure {
            requestedNetworkCallback = null
            onUnavailable()
        }
    }

    fun releaseHotspotNetwork() {
        val cb = requestedNetworkCallback ?: return
        requestedNetworkCallback = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    fun startWifiMonitor(observer: WifiStateObserver) {
        val cm = connectivityManager ?: return
        stopWifiMonitor()
        trackedWifiNetworks.clear()
        findActiveWifiNetwork()?.let { trackedWifiNetworks.add(it) }
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trackedWifiNetworks.add(network)
                mainHandler.post { observer.onWifiAvailable(network) }
            }

            override fun onLost(network: Network) {
                trackedWifiNetworks.remove(network)
                if (trackedWifiNetworks.isEmpty()) {
                    mainHandler.post { observer.onWifiLost() }
                }
            }
        }
        wifiMonitorCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }.onFailure {
            wifiMonitorCallback = null
        }
    }

    fun stopWifiMonitor() {
        val cb = wifiMonitorCallback ?: return
        wifiMonitorCallback = null
        trackedWifiNetworks.clear()
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    private fun sameIpv4Prefix(a: Inet4Address, b: Inet4Address, prefixLength: Int): Boolean {
        val p = prefixLength.coerceIn(1, 32)
        val mask = -1 shl (32 - p)
        val ai = ipv4ToInt(a)
        val bi = ipv4ToInt(b)
        return (ai and mask) == (bi and mask)
    }

    private fun ipv4ToInt(addr: Inet4Address): Int {
        val bytes = addr.address
        return ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
    }
}
