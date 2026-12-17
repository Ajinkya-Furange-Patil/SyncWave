package com.syncwave.app

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import com.syncwave.app.data.SessionDao
import com.syncwave.app.data.TeamDbHelper
import com.syncwave.app.data.TrackCacheManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class TeamDbAndCacheTest {

    private lateinit var context: Context
    private lateinit var dbHelper: TeamDbHelper
    private lateinit var dao: SessionDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbHelper = TeamDbHelper(context)
        dao = SessionDao(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

    @Test
    fun `TC-DB-01 inserts valid session and tracks while enforcing CHECK constraints`() {
        val sessionId = dao.insertSession("4092", "HOST")
        dao.updatePeakPeerCount(sessionId, 3)
        dao.insertTrackHistory(sessionId, "Aura_Beats.mp3", 4_194_304L, 195)

        val rows = dao.getAllSessionsNewestFirst()
        assertEquals(1, rows.size)
        assertEquals("4092", rows[0].teamId)
        assertEquals(3, rows[0].peerCount)
        assertEquals(1, rows[0].tracks.size)
        assertEquals("Aura_Beats.mp3", rows[0].tracks[0].trackName)

        var rejectedAlpha = false
        try {
            dao.insertSession("ABCD", "HOST")
        } catch (_: SQLiteConstraintException) {
            rejectedAlpha = true
        }
        assertTrue(rejectedAlpha)

        var rejectedShort = false
        try {
            dao.insertSession("12", "MEMBER")
        } catch (_: SQLiteConstraintException) {
            rejectedShort = true
        }
        assertTrue(rejectedShort)
    }

    @Test
    fun `TC-DB-02 cascade delete removes session and child track_history rows`() {
        val sessionId = dao.insertSession("4092", "MEMBER")
        dao.insertTrackHistory(sessionId, "Track1.mp3", 1024L, 60)
        dao.insertTrackHistory(sessionId, "Track2.wav", 2048L, 90)

        assertEquals(1, dao.deleteSession(sessionId))
        assertTrue(dao.getAllSessionsNewestFirst().isEmpty())

        val countCursor = dbHelper.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${TeamDbHelper.TABLE_TRACK_HISTORY}",
            null
        )
        countCursor.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun `openOrTouchSession reuses saved room without duplicating and deduplicates live source entries`() {
        val id1 = dao.openOrTouchSession("2777", "HOST")
        val id2 = dao.openOrTouchSession("2777", "HOST")
        assertEquals(id1, id2)

        dao.insertLiveSourceIfMissing(id1, "YouTube")
        dao.insertLiveSourceIfMissing(id1, "YouTube")
        dao.insertLiveSourceIfMissing(id1, "Standby • Silence detected")

        val rows = dao.getAllSessionsNewestFirst()
        assertEquals(1, rows.size)
        assertEquals(1, rows[0].tracks.size)
        assertEquals("YouTube", rows[0].tracks[0].trackName)
    }

    @Test
    fun `TC-SEC-03 sanitizes path traversal filenames inside private cacheDir`() {
        val cache = TrackCacheManager(context)
        val file = cache.resolveSafeCacheFile("../../etc/passwd", "audio/mpeg")
        assertTrue(file.canonicalPath.startsWith(context.cacheDir.canonicalPath))
        assertTrue(file.name.endsWith(".mp3"))

        val badHash = cache.writeAndVerify(
            "abc123",
            "audio/mpeg",
            "0000",
            ByteArrayInputStream("audio-bytes".toByteArray())
        )
        assertEquals(null, badHash)
    }
}
