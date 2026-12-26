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
import com.syncwave.app.model.DetailedOutputType

class HeadsetStateReceiver(
    private val context: Context,
    private val onOutputChanged: (AudioOutputType, String) -> Unit,
    private val onDetailedOutputChanged: ((DetailedOutputType) -> Unit)? = null
) : BroadcastReceiver() {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false

    @Volatile
    var currentDetailedOutput: DetailedOutputType = DetailedOutputType.SPEAKER
        private set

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
        val detailed = resolveDetailedOutput(outputs)
        currentDetailedOutput = detailed
        onOutputChanged(detailed.coarseType, detailed.label)
        onDetailedOutputChanged?.invoke(detailed)
    }

    companion object {
        private val TWS_KEYWORDS = listOf("buds", "pods", "tws", "earbud", "dots", "freebuds", "airpods")

        fun classifyDeviceTypeAndName(deviceType: Int, productName: String?): DetailedOutputType? {
            return when (deviceType) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET -> DetailedOutputType.WIRED_HEADSET
                26, 27 -> DetailedOutputType.TWS_EARBUDS // BLE Audio Headset / Speaker (API 31+)
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                    val lower = productName.orEmpty().lowercase()
                    if (TWS_KEYWORDS.any { it in lower }) {
                        DetailedOutputType.TWS_EARBUDS
                    } else {
                        DetailedOutputType.BLUETOOTH_A2DP
                    }
                }
                else -> null
            }
        }

        fun resolveDetailedOutput(outputs: Array<AudioDeviceInfo>): DetailedOutputType {
            for (dev in outputs) {
                val mapped = classifyDeviceTypeAndName(dev.type, dev.productName?.toString())
                if (mapped != null) return mapped
            }
            return DetailedOutputType.SPEAKER
        }
    }
}
