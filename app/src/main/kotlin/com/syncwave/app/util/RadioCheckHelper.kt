package com.syncwave.app.util

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.location.LocationManagerCompat

data class RadioStatus(
    val wifiEnabled: Boolean,
    val locationReady: Boolean,
    val bluetoothEnabled: Boolean
) {
    val isWifiDirectReady: Boolean get() = wifiEnabled && locationReady
}

object RadioCheckHelper {

    fun checkRadios(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): RadioStatus {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOk = wifiMgr?.isWifiEnabled == true

        // Android 8-12 requires OS Location; Android 13-15 OEMs (ColorOS/HyperOS/OneUI) still commonly gate Wi-Fi Direct peer scans on Location
        val locMgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val osLocationOn = locMgr != null && LocationManagerCompat.isLocationEnabled(locMgr)
        val locationOk = if (sdkInt <= Build.VERSION_CODES.S_V2) osLocationOn else true

        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btOk = runCatching { btMgr?.adapter?.isEnabled == true }.getOrDefault(false)

        return RadioStatus(
            wifiEnabled = wifiOk,
            locationReady = locationOk,
            bluetoothEnabled = btOk
        )
    }

    fun isOsLocationEnabled(context: Context): Boolean {
        val locMgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return locMgr != null && LocationManagerCompat.isLocationEnabled(locMgr)
    }
}
