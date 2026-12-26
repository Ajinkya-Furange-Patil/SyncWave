package com.syncwave.app.model

enum class AudioOutputType {
    SPEAKER,
    HEADSET
}

enum class DetailedOutputType(
    val coarseType: AudioOutputType,
    val label: String,
    val suggestedBaselineOffsetMs: Int
) {
    SPEAKER(AudioOutputType.SPEAKER, "Phone Speaker", 0),
    WIRED_HEADSET(AudioOutputType.HEADSET, "Wired 3.5mm / USB-C", 0),
    BLUETOOTH_A2DP(AudioOutputType.HEADSET, "Bluetooth A2DP", -60),
    TWS_EARBUDS(AudioOutputType.HEADSET, "TWS Wireless Earbuds", -110);

    companion object {
        fun fromNameOrDefault(raw: String?): DetailedOutputType =
            runCatching { valueOf(raw.orEmpty()) }.getOrDefault(SPEAKER)
    }
}

data class DeviceAudioProfile(
    val deviceModel: String,
    val outputType: DetailedOutputType,
    val offsetMs: Int = 0,
    val fineTuneMs: Int = 0,
    val confidence: Float = 0f,
    val updatedAt: String = ""
) {
    val profileKey: String get() = "${deviceModel.trim()}|${outputType.name}"
    val effectiveOffsetMs: Int get() = (offsetMs + fineTuneMs).coerceIn(-200, 200)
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
    val zoneRole: SpatialZoneRole = SpatialZoneRole.BOOST,
    val avatarId: String = "wavey_coral"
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
