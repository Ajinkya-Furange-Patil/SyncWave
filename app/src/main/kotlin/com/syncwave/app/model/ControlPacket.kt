package com.syncwave.app.model

import com.syncwave.app.util.Constants
import org.json.JSONException
import org.json.JSONObject

data class ControlPacket(
    val type: String,
    val protocolVersion: Int = Constants.PROTOCOL_VERSION,
    val seq: Long,
    val senderTsMs: Long,
    val payload: JSONObject
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("type", type)
            put("protocol_version", protocolVersion)
            put("seq", seq)
            put("sender_ts_ms", senderTsMs)
            put("payload", payload)
        }.toString()
    }

    fun toUtf8Bytes(): ByteArray = toJsonString().toByteArray(Charsets.UTF_8)

    companion object {
        const val TYPE_HANDSHAKE = "HANDSHAKE"
        const val TYPE_HANDSHAKE_CHALLENGE = "HANDSHAKE_CHALLENGE"
        const val TYPE_HANDSHAKE_AUTH = "HANDSHAKE_AUTH"
        const val TYPE_HANDSHAKE_OK = "HANDSHAKE_OK"
        const val TYPE_PING = "PING"
        const val TYPE_PONG = "PONG"
        const val TYPE_SYNC_RESULT = "SYNC_RESULT"
        const val TYPE_TRACK_METADATA = "TRACK_METADATA"
        const val TYPE_BUFFERED_READY = "BUFFERED_READY"
        const val TYPE_ENTER_STUDIO = "ENTER_STUDIO"
        const val TYPE_PLAYBACK_CMD = "PLAYBACK_CMD"
        const val TYPE_POSITION_HEARTBEAT = "POSITION_HEARTBEAT"
        const val TYPE_OUTPUT_UPDATE = "OUTPUT_UPDATE"
        const val TYPE_STREAM_START = "STREAM_START"
        const val TYPE_STREAM_SILENCE = "STREAM_SILENCE"
        const val TYPE_SOURCE_APP_UPDATE = "SOURCE_APP_UPDATE"
        const val TYPE_DJ_REQUEST = "DJ_REQUEST"
        const val TYPE_DJ_DECISION = "DJ_DECISION"
        const val TYPE_DJ_CHANGED = "DJ_CHANGED"
        const val TYPE_DJ_REVOKE = "DJ_REVOKE"
        const val TYPE_PAUSE_ALL_REQUEST = "PAUSE_ALL_REQUEST"
        const val TYPE_PAUSE_ALL_DECISION = "PAUSE_ALL_DECISION"
        const val TYPE_ROOM_ROSTER = "ROOM_ROSTER"
        const val TYPE_ZONE_ROLE = "ZONE_ROLE"
        const val TYPE_CALIBRATION_CHIRP = "CALIBRATION_CHIRP"
        const val TYPE_CALIBRATION_PROFILE = "CALIBRATION_PROFILE"
        const val TYPE_SESSION_ENDED = "SESSION_ENDED"
        const val TYPE_ERROR_REJECT = "ERROR_REJECT"

        fun parse(raw: String): ControlPacket? {
            return try {
                val obj = JSONObject(raw)
                val type = obj.optString("type", "")
                if (type.isBlank()) return null
                val ver = obj.optInt("protocol_version", -1)
                if (ver !in 1..Constants.PROTOCOL_VERSION) return null
                ControlPacket(
                    type = type,
                    protocolVersion = ver,
                    seq = obj.optLong("seq", 0L),
                    senderTsMs = obj.optLong("sender_ts_ms", 0L),
                    payload = obj.optJSONObject("payload") ?: JSONObject()
                )
            } catch (_: JSONException) {
                null
            }
        }
    }
}
