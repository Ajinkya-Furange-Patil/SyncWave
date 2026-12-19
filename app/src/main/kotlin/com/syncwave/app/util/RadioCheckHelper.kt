package com.syncwave.app.util

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import com.syncwave.app.mesh.RoomQrCodec

data class RadioStatus(
    val wifiEnabled: Boolean,
    val hasLocalNetwork: Boolean,
    val locationReady: Boolean,
    val bluetoothEnabled: Boolean
) {
    val isLocalMeshReady: Boolean get() = wifiEnabled || hasLocalNetwork
    val isWifiDirectReady: Boolean get() = isLocalMeshReady && locationReady
}

object RadioCheckHelper {

    fun isWifiApEnabledSafe(wifiMgr: WifiManager?): Boolean {
        if (wifiMgr == null) return false
        return runCatching {
            val m = wifiMgr.javaClass.getMethod("isWifiApEnabled")
            (m.invoke(wifiMgr) as? Boolean) == true
        }.getOrDefault(false)
    }

    fun hasActiveWifiOrHotspotNetwork(context: Context): Boolean {
        val appCtx = context.applicationContext
        val wifiMgr = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (isWifiApEnabledSafe(wifiMgr)) return true

        val wifiEnabled = wifiMgr?.isWifiEnabled == true
        if (wifiEnabled) {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                @Suppress("DEPRECATION")
                val hasWifiTransport = runCatching {
                    cm.allNetworks.any { net ->
                        cm.getNetworkCapabilities(net)
                            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                    }
                }.getOrDefault(false)
                if (hasWifiTransport) return true
            }
        }

        val ifaces = runCatching { RoomQrCodec.getLocalInterfaceIps() }.getOrDefault(emptyList())
        return ifaces.any { info ->
            val name = info.ifaceName.lowercase()
            RoomQrCodec.isHotspotInterfaceName(name) ||
                name.startsWith("wlan") ||
                name.startsWith("wifi") ||
                name.startsWith("p2p")
        }
    }

    fun checkRadios(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): RadioStatus {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOk = wifiMgr?.isWifiEnabled == true
        val hasLocalIp = hasActiveWifiOrHotspotNetwork(context)

        val locMgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val osLocationOn = locMgr != null && LocationManagerCompat.isLocationEnabled(locMgr)
        val locationOk = if (sdkInt <= Build.VERSION_CODES.S_V2) osLocationOn else true

        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btOk = runCatching { btMgr?.adapter?.isEnabled == true }.getOrDefault(false)

        return RadioStatus(
            wifiEnabled = wifiOk,
            hasLocalNetwork = hasLocalIp,
            locationReady = locationOk,
            bluetoothEnabled = btOk
        )
    }

    fun isOsLocationEnabled(context: Context): Boolean {
        val locMgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return locMgr != null && LocationManagerCompat.isLocationEnabled(locMgr)
    }
}
