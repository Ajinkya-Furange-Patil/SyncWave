package com.syncwave.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TeamDbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SESSIONS (
                $COL_SESSION_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TEAM_ID TEXT NOT NULL CHECK (length($COL_TEAM_ID) = 4 AND $COL_TEAM_ID GLOB '[0-9][0-9][0-9][0-9]'),
                $COL_ROLE TEXT NOT NULL CHECK ($COL_ROLE IN ('HOST', 'MEMBER')),
                $COL_TIMESTAMP TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                $COL_PEER_COUNT INTEGER NOT NULL DEFAULT 0 CHECK ($COL_PEER_COUNT >= 0)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_TRACK_HISTORY (
                $COL_TRACK_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_SESSION_ID INTEGER NOT NULL,
                $COL_TRACK_NAME TEXT NOT NULL,
                $COL_FILE_SIZE INTEGER NOT NULL CHECK ($COL_FILE_SIZE >= 0),
                $COL_DURATION_SEC INTEGER NOT NULL CHECK ($COL_DURATION_SEC >= 0),
                FOREIGN KEY ($COL_SESSION_ID) REFERENCES $TABLE_SESSIONS($COL_SESSION_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_sessions_timestamp ON $TABLE_SESSIONS($COL_TIMESTAMP DESC)")
        db.execSQL("CREATE INDEX idx_track_history_session ON $TABLE_TRACK_HISTORY($COL_SESSION_ID)")
        createDeviceProfilesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive migration hook preserving session & track history (Phase 11.2)
        if (oldVersion < 2) {
            createDeviceProfilesTable(db)
        }
    }

    private fun createDeviceProfilesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DEVICE_PROFILES (
                $COL_PROFILE_KEY TEXT PRIMARY KEY,
                $COL_DEVICE_MODEL TEXT NOT NULL,
                $COL_OUTPUT_TYPE TEXT NOT NULL,
                $COL_OFFSET_MS INTEGER NOT NULL DEFAULT 0,
                $COL_FINE_TUNE_MS INTEGER NOT NULL DEFAULT 0,
                $COL_CONFIDENCE REAL NOT NULL DEFAULT 0.0,
                $COL_PROFILE_UPDATED TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """.trimIndent()
        )
    }

    companion object {
        const val DATABASE_NAME = "syncwave.db"
        const val DATABASE_VERSION = 2

        const val TABLE_SESSIONS = "sessions"
        const val TABLE_TRACK_HISTORY = "track_history"
        const val TABLE_DEVICE_PROFILES = "device_audio_profiles"

        const val COL_SESSION_ID = "session_id"
        const val COL_TEAM_ID = "team_id"
        const val COL_ROLE = "role"
        const val COL_TIMESTAMP = "timestamp"
        const val COL_PEER_COUNT = "peer_count"

        const val COL_TRACK_ID = "track_id"
        const val COL_TRACK_NAME = "track_name"
        const val COL_FILE_SIZE = "file_size"
        const val COL_DURATION_SEC = "duration_sec"

        const val COL_PROFILE_KEY = "profile_key"
        const val COL_DEVICE_MODEL = "device_model"
        const val COL_OUTPUT_TYPE = "output_type"
        const val COL_OFFSET_MS = "offset_ms"
        const val COL_FINE_TUNE_MS = "fine_tune_ms"
        const val COL_CONFIDENCE = "confidence"
        const val COL_PROFILE_UPDATED = "updated_at"
    }
}
