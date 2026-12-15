package com.syncwave.app.audio

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.syncwave.app.model.AudioOutputType

class HeadsetStateReceiver(
    private val context: Context,
    private val onOutputChanged: (AudioOutputType, String) -> Unit
) : BroadcastReceiver() {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = evaluateAndNotify()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = evaluateAndNotify()
    }

    fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        // TRD-PERM-04: Mandatory RECEIVER_EXPORTED for system broadcasts on API 33/34
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_EXPORTED)
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        registered = true
        evaluateAndNotify()
    }

    fun unregister() {
        if (!registered) return
        try {
            context.unregisterReceiver(this)
        } catch (_: Exception) {
        }
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        registered = false
    }

    override fun onReceive(ctx: Context?, intent: Intent?) {
        evaluateAndNotify()
    }

    fun evaluateAndNotify() {
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull() ?: emptyArray()
        val headset = outputs.firstOrNull { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> dev.type == 26 || dev.type == 27 // BLE Headset / Speaker API 31+
            }
        }
        if (headset != null) {
            onOutputChanged(AudioOutputType.HEADSET, "Headset")
        } else {
            onOutputChanged(AudioOutputType.SPEAKER, "Speaker")
        }
    }
}
