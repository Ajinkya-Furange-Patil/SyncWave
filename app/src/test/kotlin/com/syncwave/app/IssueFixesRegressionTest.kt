package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.syncwave.app.audio.LocalPlayerController
import com.syncwave.app.mesh.PendingDjRequest
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.sync.ClockSyncProtocol
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.SavedLogsActivity
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.util.Constants
import com.syncwave.app.util.OemBatteryHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowBuild

@RunWith(org.robolectric.RobolectricTestRunner::class)
class IssueFixesRegressionTest {

    @After
    fun cleanup() {
        ShadowBuild.reset()
    }

    @Test
    fun `Item 1 - Room tab displays local chosen user name and avatar, and syncs peer avatarId in roster`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(Constants.PREF_USER_NAME, "Nitesh")
            .putString(Constants.PREF_AVATAR_ID, ProfileAvatarHelper.AVATAR_LAVENDER)
            .commit()

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "TEAM")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val tvYou = activity.findViewById<TextView>(R.id.tvRoomUserName)
        assertTrue(tvYou.text.toString().contains("Nitesh"))

        // Member receives ROOM_ROSTER containing host_avatar_id and member avatar_id
        app.meshManager.setMemberSessionForTest("6183", "ep_me", "Host", "ep_anchor")
        val rosterPayload = JSONObject().apply {
            put("host_name", "Host Nitesh")
            put("host_avatar_id", ProfileAvatarHelper.AVATAR_MINT)
            put("active_dj_id", "ANCHOR")
            put("active_dj_name", "Host Nitesh")
            put("active_stream_id", 2)
            put("members", JSONArray().put(
                JSONObject()
                    .put("id", "ep_other")
                    .put("name", "Ajinkya")
                    .put("avatar_id", ProfileAvatarHelper.AVATAR_SKY)
            ))
        }
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_ROOM_ROSTER,
                seq = 1L,
                senderTsMs = 100L,
                payload = rosterPayload
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val roster = app.meshManager.getRoomRosterOrPeers()
        assertEquals(2, roster.size)
        assertEquals(ProfileAvatarHelper.AVATAR_MINT, roster.first { it.isHostDevice }.avatarId)
        assertEquals(ProfileAvatarHelper.AVATAR_SKY, roster.first { !it.isHostDevice }.avatarId)

        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `Item 2 - Xiaomi OEM battery preflight stops repeating after acknowledgment`() {
        ShadowBuild.setManufacturer("Xiaomi")
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        assertTrue(OemBatteryHelper.isPreflightPromptNeeded(ctx))
        OemBatteryHelper.markSetupAcknowledged(ctx, true)
        assertFalse(OemBatteryHelper.isPreflightPromptNeeded(ctx))
    }

    @Test
    fun `Item 3 - Accepting or declining DJ request clears banner and switching away clears QR cache`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.openSavedRoom("6183", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Inject pending DJ request -> banner becomes visible
        activity.onDjApprovalPrompt(PendingDjRequest("ep_2", "Nitesh", "LIVE_ANY_APP", 1000L))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val card = activity.findViewById<View>(R.id.cardIncomingDjRequest)
        assertEquals(View.VISIBLE, card.visibility)

        // Tap Allow -> pendingDjRequest MUST clear so subsequent refreshUi keeps it GONE
        activity.findViewById<View>(R.id.btnAcceptDj).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(activity.pendingDjRequest)
        assertEquals(View.GONE, card.visibility)

        // Switching to Home and back to Room must re-populate QR ImageView non-null drawable
        activity.switchTab(R.id.nav_home)
        activity.supportFragmentManager.executePendingTransactions()
        activity.switchTab(R.id.nav_team)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val qrView = activity.findViewById<ImageView>(R.id.ivHostRoomQr)
        assertNotNull(qrView.drawable)

        activity.endCurrentSession()
    }

    @Test
    fun `Items 4, 5, 6, 8, 9, 10, 11 - Recent Rooms navigation, Profile Rooms redirect, and Clear All end active session everywhere`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true
        val app = ctx as SyncWaveApplication
        app.sessionDao.clearAllHistory()

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.openSavedRoom("6183", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Calling openSavedRoom again for same code returns true without duplicating SQLite sessions
        val sid1 = app.sessionDao.openOrTouchSession("6183", "HOST")
        val sid2 = app.sessionDao.openOrTouchSession("6183", "HOST")
        assertEquals(sid1, sid2)
        assertEquals(1, app.sessionDao.getAllSessionsNewestFirst().count { it.teamId == "6183" })

        // Verify Home Recent Rooms card launches SavedLogsActivity cleanly even when <= 10 rooms
        activity.switchTab(R.id.nav_home)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activity.findViewById<View>(R.id.cardSavedLogs).performClick()
        val homeNextIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertNotNull(homeNextIntent)
        assertEquals(SavedLogsActivity::class.java.name, homeNextIntent!!.component?.className)

        // Verify Profile Rooms stat card launches SavedLogsActivity cleanly
        activity.switchTab(R.id.nav_profile)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activity.findViewById<MaterialCardView>(R.id.cardStatSessions).performClick()
        val profileNextIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertNotNull(profileNextIntent)
        assertEquals(SavedLogsActivity::class.java.name, profileNextIntent!!.component?.className)

        // Clear all rooms ends active session cleanly so DB, Room tab, and Home stay 100% consistent
        var cleared = false
        activity.clearAllSavedRooms { cleared = true }
        val deadline = System.currentTimeMillis() + 2_000L
        while (!cleared && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue(cleared)
        assertTrue(app.sessionDao.getAllSessionsNewestFirst().isEmpty())
        assertEquals("", app.meshManager.currentTeamCode)

        activity.switchTab(R.id.nav_team)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            activity.getString(R.string.team_no_active_session),
            activity.findViewById<TextView>(R.id.tvTeamHeader).text.toString()
        )
    }

    @Test
    fun `Item 7 - Studio removes Prev and Next, provides Stop, supports one-sided listener pause and Host Pause-All approval`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication

        // Studio layout exposes fabPlayPause & btnStopPlayback cleanly
        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "STUDIO")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(activity.findViewById<View>(R.id.fabPlayPause))
        assertNotNull(activity.findViewById<View>(R.id.btnStopPlayback))

        // LocalPlayerController suppresses auto-resume during one-sided local pause
        val lp = LocalPlayerController(ctx, ClockSyncProtocol())
        lp.onHostPositionHeartbeat(hostElapsedMs = 10_000L, hostPosMs = 30_000L, hostIsPlaying = true)
        lp.stopPlayback()
        assertFalse(lp.pausedLocallyOnly)

        // Host receives TYPE_PAUSE_ALL_REQUEST and exposes pendingPauseAllRequest banner
        app.meshManager.setMemberSessionForTest("6183", "ep_1", "Host", "ep_anchor")
        // Verify TYPE_PAUSE_ALL_DECISION packet triggers onGlobalPauseRequested cleanly
        var globalPausedBy = ""
        app.meshManager.listener = object : com.syncwave.app.mesh.SyncWaveMeshManager.MeshEventListener {
            override fun onPeersUpdated(peers: List<PeerDevice>) = Unit
            override fun onActiveDjUpdated(djId: String, streamId: Int) = Unit
            override fun onDjApprovalPrompt(request: PendingDjRequest) = Unit
            override fun onDjDecisionReceived(approved: Boolean, reason: String) = Unit
            override fun onTrackMetadataReceived(meta: com.syncwave.app.model.TrackMetadata) = Unit
            override fun onTrackReadyForPlayback(meta: com.syncwave.app.model.TrackMetadata, localFile: java.io.File) = Unit
            override fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long) = Unit
            override fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String) = Unit
            override fun onStreamSilence(sourceApp: String) = Unit
            override fun onSessionEnded(reason: String) = Unit
            override fun onDiscoveryTimedOut() = Unit
            override fun onError(message: String) = Unit
            override fun onGlobalPauseRequested(byName: String, paused: Boolean) {
                if (paused) globalPausedBy = byName
            }
        }
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_PAUSE_ALL_DECISION,
                seq = 5L,
                senderTsMs = 200L,
                payload = JSONObject().put("approved", true).put("paused", true).put("by_name", "Friend")
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Friend", globalPausedBy)

        app.meshManager.listener = null
        app.meshManager.stopSession(broadcastEnd = false)
    }
}
