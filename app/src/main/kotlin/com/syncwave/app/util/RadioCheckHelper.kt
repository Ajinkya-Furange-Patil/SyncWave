package com.syncwave.app.util

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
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

    fun checkRadios(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): RadioStatus {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOk = wifiMgr?.isWifiEnabled == true
        val hasLocalIp = runCatching { RoomQrCodec.getLocalIpv4Addresses().isNotEmpty() }.getOrDefault(false)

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
