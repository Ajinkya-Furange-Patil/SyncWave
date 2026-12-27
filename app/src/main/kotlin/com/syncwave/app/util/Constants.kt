package com.syncwave.app.util

object Constants {
    const val PROTOCOL_VERSION = 3
    const val HANDSHAKE_SALT = "SYNCWAVE_V1_"

    val TEAM_CODE_REGEX = Regex("^[0-9]{4}$")
    const val TEAM_CODE_MIN = 1000
    const val TEAM_CODE_MAX = 9999

    const val SERVICE_TYPE_NSD = "_syncwave._tcp."
    const val NSD_SERVICE_PREFIX = "TaalMesh-"
    const val TXT_TEAM_KEY = "sw_team"
    const val TXT_VERSION_KEY = "v"

    const val TCP_CONTROL_PORT = 45455
    const val UDP_AUDIO_PORT = 45454
    const val UDP_DISCOVERY_PORT = 45456
    const val HTTP_SIDECAR_PORT = 45457
    const val QR_PREFIX = "SW2|"
    const val QR_PREFIX_V3 = "SW3|"

    const val MAX_PEERS = 8
    const val DISCOVERY_DNS_SD_MS = 6_000L
    const val DISCOVERY_TIMEOUT_MS = 20_000L
    const val HANDSHAKE_TIMEOUT_MS = 3_000L
    const val ADMISSION_REQUEST_TIMEOUT_MS = 15_000L
    const val DJ_REQUEST_TIMEOUT_MS = 10_000L

    // Clock sync & Audio scheduling (TRD-SYNC, TRD-AUDIO)
    const val SYNC_SAMPLES_PER_BURST = 5
    const val SYNC_BURST_SPACING_MS = 40L
    const val SYNC_MAX_VALID_RTT_MS = 500L
    const val SYNC_DEGRADED_RTT_MS = 80L
    const val SYNC_RECALIBRATE_LIVE_MS = 30_000L
    const val SYNC_RECALIBRATE_LOCAL_MS = 60_000L

    const val PLAY_LEAD_TIME_MS = 1_200L
    const val CONTROL_LEAD_TIME_MS = 150L
    const val SEEK_LEAD_TIME_MS = 300L
    const val POSITION_HEARTBEAT_INTERVAL_MS = 5_000L
    const val SYNC_DRIFT_DEADBAND_MS = 5L
    const val SYNC_DRIFT_HARD_SEEK_MS = 18L

    const val MAX_USER_OFFSET_MS = 10
    const val MAX_EXTENDED_OFFSET_MS = 200
    const val DEFAULT_JITTER_MS = 50

    // Live Universal Capture (TRD-CAP)
    const val SAMPLE_RATE_HZ = 48_000
    const val FRAME_SAMPLES_PER_CHANNEL = 960 // 20ms @ 48kHz
    const val SILENCE_THRESHOLD_PCM = 16
    const val SILENCE_STANDBY_MS = 1_500L
    const val CAPTURE_BLOCKED_ZERO_MS = 2_000L

    // Local Track Constraints
    const val MIN_TRACK_BYTES = 1_024L
    const val ADVISORY_TRACK_BYTES = 25L * 1024L * 1024L
    const val MAX_TRACK_BYTES = 100L * 1024L * 1024L
    const val TRACK_CACHE_SUBDIR = "syncwave_tracks"
    const val MAX_HISTORY_ROWS = 200

    // Foreground Notification
    const val NOTIF_CHANNEL_ID = "syncwave_playback"
    const val NOTIF_ID = 4092
    const val NOTIF_ALERT_CHANNEL_ID = "syncwave_alerts"
    const val NOTIF_ID_DJ_REQUEST = 4101
    const val NOTIF_ID_PAUSE_REQUEST = 4102
    const val NOTIF_ID_JOIN_REQUEST = 4103
    const val NOTIF_ID_DJ_DECISION = 4104
    const val NOTIF_ID_ROOM_EVENT = 4105
    const val NOTIF_ID_REFERRAL = 4106

    // Preferences
    const val PREFS_NAME = "syncwave_prefs"
    const val PREF_USER_NAME = "user_name"
    const val PREF_AVATAR_ID = "profile_avatar_id"
    const val PREF_ONBOARDED = "onboarded"
    const val PREF_TOUR_COMPLETED = "tour_completed"
    const val PREF_REQUIRE_DJ_APPROVAL = "require_dj_approval"
    const val PREF_ROOM_ADMISSION_MODE = "room_admission_mode"
    const val PREF_JITTER_MS = "jitter_ms"

    // Phase 9: Walk-Out Auto-Rejoin & Adaptive Connection Stability
    const val AUTO_REJOIN_MAX_ATTEMPTS = 3
    const val AUTO_REJOIN_DISCOVERY_TIMEOUT_MS = 6_000L
    val AUTO_REJOIN_BACKOFF_MS = longArrayOf(1_000L, 3_000L, 7_000L)
    const val ADAPTIVE_JITTER_MIN_MS = 35
    const val ADAPTIVE_JITTER_MAX_MS = 120
    const val ADAPTIVE_JITTER_STEP_UP_MS = 15
    const val ADAPTIVE_JITTER_STEP_DOWN_MS = 5
    const val ADAPTIVE_STABILITY_INTERVAL_MS = 2_000L

    // Phase 10: Opus Codec, Spatial Zone Roles & Pass-the-Mic
    const val PREF_AUDIO_CODEC = "audio_codec"
    const val PREF_OPUS_BITRATE_BPS = "opus_bitrate_bps"
    const val PREF_SPATIAL_ROLE = "spatial_zone_role"
    const val DEFAULT_OPUS_BITRATE_BPS = 128_000
    val OPUS_BITRATE_OPTIONS = intArrayOf(64_000, 96_000, 128_000, 160_000)

    // Phase 11: Acoustic Auto-Calibration, Device Profiles & Silent-Disco Mode
    const val PREF_SILENT_DISCO = "silent_disco_mode"
    const val PREF_AUTO_CALIBRATE_JOIN = "auto_calibrate_first_join"
    const val CALIBRATION_MIN_CONFIDENCE = 4.5f

    // Phase 12: Offline Virality (/get APK Self-Hosting & Invite Deep-Linking)
    const val PREF_APKS_EXTRACTED_VERSION = "apks_extracted_version"
    const val PREF_JOINED_VIA_INVITE = "joined_via_invite"
    const val PREF_TOTAL_INVITE_JOINS = "total_invite_joins"
    const val PREF_LOCAL_REFERRAL_ID = "local_referral_id"
    const val PREF_ISSUED_INVITE_TOKENS = "issued_invite_tokens"
    const val PREF_CREDITED_RECEIVER_IDS = "credited_receiver_ids"
    const val PREF_CLAIMED_REFERRER_ID = "claimed_referrer_id"
    const val PREF_CLAIMED_REFERRER_NAME = "claimed_referrer_name"
    const val PREF_PENDING_REFERRER_ID = "pending_referrer_id"
    const val PREF_PENDING_REFERRER_NAME = "pending_referrer_name"
    const val PREF_PENDING_REFERRAL_TOKEN = "pending_referral_token"
    const val PREF_PENDING_REFERRAL_ROOM = "pending_referral_room"
    const val PREF_REFERRAL_POINTS = "referral_points"
    const val PREF_REFERRAL_LEDGER_JSON = "referral_ledger_json"
    const val PREF_OEM_BATTERY_ACKNOWLEDGED = "oem_battery_acknowledged"
    const val PREF_AUTO_CHECK_UPDATES = "auto_check_updates"
    const val PREF_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
    const val PREF_LATEST_KNOWN_VERSION = "latest_known_version"
    const val PREF_LATEST_KNOWN_APK_URL = "latest_known_apk_url"
    const val PREF_LATEST_KNOWN_RELEASE_URL = "latest_known_release_url"
    const val PREF_LATEST_KNOWN_NOTES = "latest_known_notes"
    const val DOWNLOAD_WEBSITE_URL =
        "https://ajinkya-furange-patil.github.io/TaalMesh/"
    const val GITHUB_LATEST_RELEASE_URL =
        "https://github.com/Ajinkya-Furange-Patil/TaalMesh/releases/latest"
    const val GITHUB_LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/Ajinkya-Furange-Patil/TaalMesh/releases/latest"
}
