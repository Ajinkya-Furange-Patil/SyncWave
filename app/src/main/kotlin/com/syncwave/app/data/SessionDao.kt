package com.syncwave.app.data

import android.content.ContentValues
import com.syncwave.app.util.Constants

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
        return db.delete(
            TeamDbHelper.TABLE_SESSIONS,
            "${TeamDbHelper.COL_SESSION_ID} = ?",
            arrayOf(sessionId.toString())
        )
    }

    fun clearAllHistory(): Int {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        return try {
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
}
