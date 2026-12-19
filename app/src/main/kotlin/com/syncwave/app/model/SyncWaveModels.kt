package com.syncwave.app.model

enum class AudioOutputType {
    SPEAKER,
    HEADSET
}

enum class ShareMode {
    LIVE_ANY_APP,
    LOCAL_FILE
}

enum class SyncQuality {
    GOOD,
    DEGRADED
}

data class PeerDevice(
    val endpointId: String,
    val deviceName: String,
    val outputType: AudioOutputType = AudioOutputType.SPEAKER,
    val outputLabel: String = "Speaker",
    val bufferedReady: Boolean = false,
    val bufferProgressPct: Int = 0,
    val syncRttMs: Long = 0L,
    val syncQuality: SyncQuality = SyncQuality.GOOD,
    val isActiveDj: Boolean = false,
    val isHostDevice: Boolean = false,
    val isSelf: Boolean = false
)

data class TrackMetadata(
    val trackUuid: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val mimeType: String,
    val fileSize: Long,
    val durationMs: Long,
    val sha256: String,
    val filePayloadId: Long = 0L
)
