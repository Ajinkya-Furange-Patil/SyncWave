package com.syncwave.app.model

enum class AudioOutputType {
    SPEAKER,
    HEADSET
}

enum class ShareMode {
    LIVE_ANY_APP,
    LOCAL_FILE,
    LIVE_MIC
}

enum class SyncQuality {
    GOOD,
    DEGRADED
}

enum class SpatialZoneRole(val code: Int, val shortBadge: String, val label: String) {
    BOOST(0, "STEREO", "Full Stereo"),
    LEFT(1, "L", "Left Speaker"),
    RIGHT(2, "R", "Right Speaker"),
    MONO(3, "M", "Center Mono");

    companion object {
        fun fromCode(code: Int): SpatialZoneRole = entries.firstOrNull { it.code == code } ?: BOOST
        fun fromNameOrDefault(raw: String?): SpatialZoneRole =
            runCatching { valueOf(raw.orEmpty()) }.getOrDefault(BOOST)
    }
}

enum class AudioCodecOption(val code: Int, val shortLabel: String, val displayName: String) {
    ADPCM(1, "ADPCM", "Standard (Ultra-Low CPU)"),
    OPUS(3, "Opus", "High Quality (Opus)");

    companion object {
        fun fromCode(code: Int): AudioCodecOption = entries.firstOrNull { it.code == code } ?: ADPCM
        fun fromNameOrDefault(raw: String?): AudioCodecOption =
            runCatching { valueOf(raw.orEmpty()) }.getOrDefault(ADPCM)
    }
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
    val isSelf: Boolean = false,
    val zoneRole: SpatialZoneRole = SpatialZoneRole.BOOST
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
