package com.syncwave.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

object PermissionHelper {

    fun getMandatoryPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        val perms = mutableListOf<String>()

        if (sdkInt <= Build.VERSION_CODES.S_V2) {
            perms += Manifest.permission.ACCESS_FINE_LOCATION
            perms += Manifest.permission.ACCESS_COARSE_LOCATION
            perms += Manifest.permission.READ_EXTERNAL_STORAGE
        } else {
            perms += Manifest.permission.NEARBY_WIFI_DEVICES
            perms += Manifest.permission.READ_MEDIA_AUDIO
            perms += Manifest.permission.POST_NOTIFICATIONS
        }

        if (sdkInt >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_ADVERTISE
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }

        return perms.toTypedArray()
    }

    fun getMissingPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Array<String> {
        return getMandatoryPermissions(sdkInt)
            .filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            .toTypedArray()
    }

    fun hasAllMandatoryPermissions(context: Context): Boolean {
        return getMissingPermissions(context).isEmpty()
    }
}
