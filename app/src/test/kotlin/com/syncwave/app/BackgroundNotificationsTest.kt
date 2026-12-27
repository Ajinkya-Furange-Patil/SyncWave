package com.syncwave.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import com.syncwave.app.mesh.PendingDjRequest
import com.syncwave.app.mesh.PendingJoinRequest
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.util.Constants
import com.syncwave.app.util.SyncWaveNotifier
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class BackgroundNotificationsTest {

    private lateinit var app: SyncWaveApplication
    private lateinit var nm: NotificationManager

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as SyncWaveApplication
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        nm = app.getSystemService(NotificationManager::class.java)
        nm.cancelAll()
        SyncWaveNotifier.setForegroundForTest(false)
    }

    @After
    fun tearDown() {
        nm.cancelAll()
        SyncWaveNotifier.setForegroundForTest(false)
        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `alert notification channel uses IMPORTANCE_HIGH`() {
        SyncWaveNotifier.ensureAlertChannel(app)
        val ch = nm.getNotificationChannel(Constants.NOTIF_ALERT_CHANNEL_ID)
        assertNotNull(ch)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, ch.importance)
    }

    @Test
    fun `notifications are suppressed when app is in foreground`() {
        SyncWaveNotifier.setForegroundForTest(true)
        assertFalse(
            SyncWaveNotifier.notifyDjRequest(
                app,
                PendingDjRequest("peer-1", "Pixel", "LIVE", System.currentTimeMillis()),
                roomCode = "1234"
            )
        )
        assertFalse(
            SyncWaveNotifier.notifyPauseAllRequest(app, "peer-1", "Pixel", roomCode = "1234")
        )
        assertFalse(
            SyncWaveNotifier.notifyJoinRequest(
                app,
                PendingJoinRequest("peer-1", "Pixel", System.currentTimeMillis()),
                roomCode = "1234"
            )
        )
        assertFalse(SyncWaveNotifier.notifyDjDecision(app, approved = true, reason = "APPROVED"))
        assertFalse(SyncWaveNotifier.notifyRoomEvent(app, "Title", "Message"))
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)
    }

    @Test
    fun `host receives actionable DJ, Pause-All, and Join notifications in background and actions clear them`() {
        val djReq = PendingDjRequest("peer-1", "Redmi Note", "LIVE", System.currentTimeMillis())
        assertTrue(SyncWaveNotifier.notifyDjRequest(app, djReq, roomCode = "6183"))
        val djNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_DJ_REQUEST)
        assertNotNull(djNotif)
        assertEquals(2, djNotif.actions.size)
        assertEquals("Allow", djNotif.actions[0].title.toString())
        assertEquals("No", djNotif.actions[1].title.toString())

        assertTrue(SyncWaveNotifier.notifyPauseAllRequest(app, "peer-1", "Redmi Note", roomCode = "6183"))
        val pauseNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_PAUSE_REQUEST)
        assertNotNull(pauseNotif)
        assertEquals("Pause All", pauseNotif.actions[0].title.toString())
        assertEquals("Keep Playing", pauseNotif.actions[1].title.toString())

        val joinReq = PendingJoinRequest("peer-2", "OnePlus", System.currentTimeMillis())
        assertTrue(SyncWaveNotifier.notifyJoinRequest(app, joinReq, roomCode = "6183"))
        val joinNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_JOIN_REQUEST)
        assertNotNull(joinNotif)
        assertEquals("Allow", joinNotif.actions[0].title.toString())
        assertEquals("Decline", joinNotif.actions[1].title.toString())

        val service = Robolectric.setupService(SyncWaveCoreService::class.java)
        service.onStartCommand(Intent(app, SyncWaveCoreService::class.java).apply {
            action = SyncWaveNotifier.ACTION_DECLINE_DJ
        }, 0, 1)
        service.onStartCommand(Intent(app, SyncWaveCoreService::class.java).apply {
            action = SyncWaveNotifier.ACTION_DECLINE_PAUSE_ALL
            putExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID, "peer-1")
        }, 0, 2)
        service.onStartCommand(Intent(app, SyncWaveCoreService::class.java).apply {
            action = SyncWaveNotifier.ACTION_DECLINE_JOIN
            putExtra(SyncWaveNotifier.EXTRA_ENDPOINT_ID, "peer-2")
        }, 0, 3)

        assertNull(Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_DJ_REQUEST))
        assertNull(Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_PAUSE_REQUEST))
        assertNull(Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_JOIN_REQUEST))
    }

    @Test
    fun `peer receives background notifications for approved DJ turn, pause decision, and room end`() {
        app.meshManager.setMemberSessionForTest("6183", "peer-me", "Host", "ep_anchor")

        val approvedPkt = ControlPacket(
            type = ControlPacket.TYPE_DJ_DECISION,
            seq = 1L,
            senderTsMs = System.currentTimeMillis(),
            payload = JSONObject()
                .put("approved", true)
                .put("reason", "APPROVED")
                .put("assigned_dj_id", "peer-me")
                .put("stream_id", 2)
        )
        app.meshManager.processControlPacketForTest("ep_anchor", approvedPkt)
        assertTrue(app.meshManager.pendingDjSourceChooser)
        val djDecNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_DJ_DECISION)
        assertNotNull(djDecNotif)
        assertEquals("It's your turn to play!", djDecNotif.extras.getString("android.title"))

        val pausePkt = ControlPacket(
            type = ControlPacket.TYPE_PAUSE_ALL_DECISION,
            seq = 2L,
            senderTsMs = System.currentTimeMillis(),
            payload = JSONObject()
                .put("approved", true)
                .put("paused", true)
                .put("by_name", "Ajinkya")
        )
        app.meshManager.processControlPacketForTest("ep_anchor", pausePkt)
        val eventNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_ROOM_EVENT)
        assertNotNull(eventNotif)
        assertEquals("Paused for everyone", eventNotif.extras.getString("android.title"))

        val endPkt = ControlPacket(
            type = ControlPacket.TYPE_SESSION_ENDED,
            seq = 3L,
            senderTsMs = System.currentTimeMillis(),
            payload = JSONObject().put("reason", "ANCHOR_CLOSED")
        )
        app.meshManager.processControlPacketForTest("ep_anchor", endPkt)
        val endNotif = Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_ROOM_EVENT)
        assertNotNull(endNotif)
        assertEquals("Room ended", endNotif.extras.getString("android.title"))
        assertNull(Shadows.shadowOf(nm).getNotification(Constants.NOTIF_ID_DJ_DECISION))
        assertFalse(app.meshManager.pendingDjSourceChooser)
    }
}
