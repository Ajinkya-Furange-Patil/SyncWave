package com.syncwave.app.data

import android.content.ContentValues
import com.syncwave.app.model.DetailedOutputType
import com.syncwave.app.model.DeviceAudioProfile
import com.syncwave.app.util.Constants
import org.json.JSONArray
import org.json.JSONObject

data class TrackHistoryRow(
    val trackId: Long,
    val sessionId: Long,
    val trackName: String,
    val fileSize: Long,
    val durationSec: Int
)

data class SessionWithTracks(
    val sessionId: Long,
    val teamId: String,
    val role: String,
    val timestamp: String,
    val peerCount: Int,
    val tracks: List<TrackHistoryRow>
)

class SessionDao(private val dbHelper: TeamDbHelper) {

    fun insertSession(teamId: String, role: String): Long {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        return try {
            val values = ContentValues().apply {
                put(TeamDbHelper.COL_TEAM_ID, teamId)
                put(TeamDbHelper.COL_ROLE, role)
                put(TeamDbHelper.COL_PEER_COUNT, 0)
            }
            val rowId = db.insertOrThrow(TeamDbHelper.TABLE_SESSIONS, null, values)
            pruneOldSessions(db)
            db.setTransactionSuccessful()
            rowId
        } finally {
            db.endTransaction()
        }
    }

    fun openOrTouchSession(teamId: String, role: String): Long {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        return try {
            val existingId = db.query(
                TeamDbHelper.TABLE_SESSIONS,
                arrayOf(TeamDbHelper.COL_SESSION_ID),
                "${TeamDbHelper.COL_TEAM_ID} = ? AND ${TeamDbHelper.COL_ROLE} = ?",
                arrayOf(teamId, role),
                null,
                null,
                "${TeamDbHelper.COL_SESSION_ID} DESC",
                "1"
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else -1L
            }
            val rowId = if (existingId > 0L) {
                db.execSQL(
                    "UPDATE ${TeamDbHelper.TABLE_SESSIONS} SET ${TeamDbHelper.COL_TIMESTAMP} = CURRENT_TIMESTAMP WHERE ${TeamDbHelper.COL_SESSION_ID} = ?",
                    arrayOf(existingId)
                )
                existingId
            } else {
                val values = ContentValues().apply {
                    put(TeamDbHelper.COL_TEAM_ID, teamId)
                    put(TeamDbHelper.COL_ROLE, role)
                    put(TeamDbHelper.COL_PEER_COUNT, 0)
                }
                val id = db.insertOrThrow(TeamDbHelper.TABLE_SESSIONS, null, values)
                pruneOldSessions(db)
                id
            }
            db.setTransactionSuccessful()
            rowId
        } finally {
            db.endTransaction()
        }
    }

    fun insertLiveSourceIfMissing(sessionId: Long, sourceLabel: String) {
        val clean = sourceLabel.trim()
        if (sessionId <= 0L || clean.isBlank() || clean.startsWith("Standby", ignoreCase = true)) return
        val db = dbHelper.writableDatabase
        val exists = db.query(
            TeamDbHelper.TABLE_TRACK_HISTORY,
            arrayOf(TeamDbHelper.COL_TRACK_ID),
            "${TeamDbHelper.COL_SESSION_ID} = ? AND ${TeamDbHelper.COL_TRACK_NAME} = ?",
            arrayOf(sessionId.toString(), clean),
            null,
            null,
            null,
            "1"
        ).use { it.moveToFirst() }
        if (!exists) {
            insertTrackHistory(sessionId, clean, 0L, 0)
        }
    }

    fun updatePeakPeerCount(sessionId: Long, currentPeerCount: Int) {
        if (sessionId <= 0L) return
        val db = dbHelper.writableDatabase
        db.execSQL(
            """
            UPDATE ${TeamDbHelper.TABLE_SESSIONS}
            SET ${TeamDbHelper.COL_PEER_COUNT} = MAX(${TeamDbHelper.COL_PEER_COUNT}, ?)
            WHERE ${TeamDbHelper.COL_SESSION_ID} = ?
            """.trimIndent(),
            arrayOf(currentPeerCount, sessionId)
        )
    }

    fun insertTrackHistory(
        sessionId: Long,
        trackName: String,
        fileSizeBytes: Long,
        durationSec: Int
    ): Long {
        if (sessionId <= 0L) return -1L
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(TeamDbHelper.COL_SESSION_ID, sessionId)
            put(TeamDbHelper.COL_TRACK_NAME, trackName)
            put(TeamDbHelper.COL_FILE_SIZE, fileSizeBytes.coerceAtLeast(0L))
            put(TeamDbHelper.COL_DURATION_SEC, durationSec.coerceAtLeast(0))
        }
        return db.insertOrThrow(TeamDbHelper.TABLE_TRACK_HISTORY, null, values)
    }

    fun getAllSessionsNewestFirst(): List<SessionWithTracks> {
        val db = dbHelper.readableDatabase
        val sessions = mutableListOf<SessionWithTracks>()
        db.query(
            TeamDbHelper.TABLE_SESSIONS,
            null,
            null,
            null,
            null,
            null,
            "${TeamDbHelper.COL_TIMESTAMP} DESC, ${TeamDbHelper.COL_SESSION_ID} DESC"
        ).use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_SESSION_ID)
            val idxTeam = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_TEAM_ID)
            val idxRole = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_ROLE)
            val idxTs = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_TIMESTAMP)
            val idxPeers = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_PEER_COUNT)

            while (cursor.moveToNext()) {
                val sessionId = cursor.getLong(idxId)
                val tracks = getTracksForSession(sessionId)
                sessions += SessionWithTracks(
                    sessionId = sessionId,
                    teamId = cursor.getString(idxTeam),
                    role = cursor.getString(idxRole),
                    timestamp = cursor.getString(idxTs),
                    peerCount = cursor.getInt(idxPeers),
                    tracks = tracks
                )
            }
        }
        return sessions
    }

    private fun getTracksForSession(sessionId: Long): List<TrackHistoryRow> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<TrackHistoryRow>()
        db.query(
            TeamDbHelper.TABLE_TRACK_HISTORY,
            null,
            "${TeamDbHelper.COL_SESSION_ID} = ?",
            arrayOf(sessionId.toString()),
            null,
            null,
            "${TeamDbHelper.COL_TRACK_ID} ASC"
        ).use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_TRACK_ID)
            val idxName = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_TRACK_NAME)
            val idxSize = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_FILE_SIZE)
            val idxDur = cursor.getColumnIndexOrThrow(TeamDbHelper.COL_DURATION_SEC)

            while (cursor.moveToNext()) {
                list += TrackHistoryRow(
                    trackId = cursor.getLong(idxId),
                    sessionId = sessionId,
                    trackName = cursor.getString(idxName),
                    fileSize = cursor.getLong(idxSize),
                    durationSec = cursor.getInt(idxDur)
                )
            }
        }
        return list
    }

    fun deleteSession(sessionId: Long): Int {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        return try {
            db.delete(
                TeamDbHelper.TABLE_TRACK_HISTORY,
                "${TeamDbHelper.COL_SESSION_ID} = ?",
                arrayOf(sessionId.toString())
            )
            val count = db.delete(
                TeamDbHelper.TABLE_SESSIONS,
                "${TeamDbHelper.COL_SESSION_ID} = ?",
                arrayOf(sessionId.toString())
            )
            db.setTransactionSuccessful()
            count
        } finally {
            db.endTransaction()
        }
    }

    fun clearAllHistory(): Int {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        return try {
            db.delete(TeamDbHelper.TABLE_TRACK_HISTORY, null, null)
            val count = db.delete(TeamDbHelper.TABLE_SESSIONS, null, null)
            db.setTransactionSuccessful()
            count
        } finally {
            db.endTransaction()
        }
    }

    private fun pruneOldSessions(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM ${TeamDbHelper.TABLE_SESSIONS}
            WHERE ${TeamDbHelper.COL_SESSION_ID} NOT IN (
                SELECT ${TeamDbHelper.COL_SESSION_ID}
                FROM ${TeamDbHelper.TABLE_SESSIONS}
                ORDER BY ${TeamDbHelper.COL_SESSION_ID} DESC
                LIMIT ${Constants.MAX_HISTORY_ROWS}
            )
            """.trimIndent()
        )
    }

    fun upsertDeviceProfile(profile: DeviceAudioProfile) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(TeamDbHelper.COL_PROFILE_KEY, profile.profileKey)
            put(TeamDbHelper.COL_DEVICE_MODEL, profile.deviceModel.trim())
            put(TeamDbHelper.COL_OUTPUT_TYPE, profile.outputType.name)
            put(TeamDbHelper.COL_OFFSET_MS, profile.offsetMs.coerceIn(-200, 200))
            put(TeamDbHelper.COL_FINE_TUNE_MS, profile.fineTuneMs.coerceIn(-5, 5))
            put(TeamDbHelper.COL_CONFIDENCE, profile.confidence)
        }
        db.insertWithOnConflict(
            TeamDbHelper.TABLE_DEVICE_PROFILES,
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getDeviceProfile(deviceModel: String, outputType: DetailedOutputType): DeviceAudioProfile? {
        val key = "${deviceModel.trim()}|${outputType.name}"
        val db = dbHelper.readableDatabase
        db.query(
            TeamDbHelper.TABLE_DEVICE_PROFILES,
            null,
            "${TeamDbHelper.COL_PROFILE_KEY} = ?",
            arrayOf(key),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return readProfileRow(cursor)
        }
    }

    fun getAllDeviceProfiles(): List<DeviceAudioProfile> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<DeviceAudioProfile>()
        db.query(
            TeamDbHelper.TABLE_DEVICE_PROFILES,
            null,
            null,
            null,
            null,
            null,
            "${TeamDbHelper.COL_DEVICE_MODEL} ASC, ${TeamDbHelper.COL_OUTPUT_TYPE} ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list += readProfileRow(cursor)
            }
        }
        return list
    }

    fun deleteDeviceProfile(deviceModel: String, outputType: DetailedOutputType): Int {
        val key = "${deviceModel.trim()}|${outputType.name}"
        return dbHelper.writableDatabase.delete(
            TeamDbHelper.TABLE_DEVICE_PROFILES,
            "${TeamDbHelper.COL_PROFILE_KEY} = ?",
            arrayOf(key)
        )
    }

    private fun readProfileRow(cursor: android.database.Cursor): DeviceAudioProfile {
        val model = cursor.getString(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_DEVICE_MODEL))
        val outRaw = cursor.getString(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_OUTPUT_TYPE))
        val offset = cursor.getInt(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_OFFSET_MS))
        val fine = cursor.getInt(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_FINE_TUNE_MS))
        val conf = cursor.getFloat(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_CONFIDENCE))
        val updated = cursor.getString(cursor.getColumnIndexOrThrow(TeamDbHelper.COL_PROFILE_UPDATED))
        return DeviceAudioProfile(
            deviceModel = model,
            outputType = DetailedOutputType.fromNameOrDefault(outRaw),
            offsetMs = offset,
            fineTuneMs = fine,
            confidence = conf,
            updatedAt = updated.orEmpty()
        )
    }

    companion object {
        fun exportProfilesJson(profiles: List<DeviceAudioProfile>): String {
            val arr = JSONArray()
            profiles.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("device_model", p.deviceModel)
                        put("output_type", p.outputType.name)
                        put("offset_ms", p.offsetMs)
                        put("fine_tune_ms", p.fineTuneMs)
                        put("confidence", p.confidence.toDouble())
                    }
                )
            }
            return arr.toString(2)
        }

        fun importProfilesJson(
            rawJson: String,
            targetModelOverride: String? = null
        ): List<DeviceAudioProfile> {
            val list = mutableListOf<DeviceAudioProfile>()
            val arr = runCatching { JSONArray(rawJson.trim()) }.getOrNull() ?: return emptyList()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val model = (targetModelOverride?.takeIf { it.isNotBlank() }
                    ?: obj.optString("device_model")).trim()
                if (model.isBlank()) continue
                val out = DetailedOutputType.fromNameOrDefault(obj.optString("output_type"))
                val offset = obj.optInt("offset_ms", 0).coerceIn(-200, 200)
                val fine = obj.optInt("fine_tune_ms", 0).coerceIn(-5, 5)
                val conf = obj.optDouble("confidence", 0.0).toFloat()
                list += DeviceAudioProfile(
                    deviceModel = model,
                    outputType = out,
                    offsetMs = offset,
                    fineTuneMs = fine,
                    confidence = conf
                )
            }
            return list
        }
    }
}
