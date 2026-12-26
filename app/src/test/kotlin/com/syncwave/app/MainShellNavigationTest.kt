package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.syncwave.app.mesh.PendingJoinRequest
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.model.AudioOutputType
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.ShareMode
import com.syncwave.app.security.RoomAdmissionMode
import com.syncwave.app.ui.AppTourActivity
import com.syncwave.app.ui.HomeFragment
import com.syncwave.app.ui.InfoPageActivity
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.MemberJoinActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.QrScannerActivity
import com.syncwave.app.ui.SavedLogsActivity
import com.syncwave.app.ui.SetupActivity
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.UserManualActivity
import com.syncwave.app.util.Constants
import com.syncwave.app.ui.widget.AnimatedCoralWaveView
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.WaveformView
import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class MainShellNavigationTest {

    @Test
    fun `BottomNavigationView switches tabs cleanly and shows zero fake idle state`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Dispatch via MenuBuilder BEFORE checked state changes (exact trigger of old StackOverflowError)
        nav.menu.performIdentifierAction(R.id.nav_team, 0)
        activity.supportFragmentManager.executePendingTransactions()
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
        assertEquals(
            activity.getString(R.string.team_no_active_session),
            activity.findViewById<TextView>(R.id.tvTeamHeader).text.toString()
        )

        // Studio tab must show real empty/no-session text (never "1 Devices Synced • 3ms Delay" or "Aura_Beats.mp3")
        nav.selectedItemId = R.id.nav_studio
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_studio, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
        assertEquals(
            activity.getString(R.string.studio_no_session),
            activity.findViewById<TextView>(R.id.tvStudioDelayBanner).text.toString()
        )
        assertEquals(
            activity.getString(R.string.studio_no_audio_title),
            activity.findViewById<TextView>(R.id.tvStudioTrackTitle).text.toString()
        )

        // Profile tab must NOT include "Anchor Host" or hardcoded "2ms"
        nav.selectedItemId = R.id.nav_profile
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_profile, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)
        val profileName = activity.findViewById<TextView>(R.id.tvProfileNameRole).text.toString()
        assertFalse(profileName.contains("Anchor Host"))
        assertEquals("--", activity.findViewById<TextView>(R.id.tvStatSyncMs).text.toString())
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rowUserManual).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rowPrivacyPolicy).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rowContactUs).visibility)

        nav.selectedItemId = R.id.nav_home
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_home, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Programmatic switchTab must also sync nav selection without recursion
        activity.switchTab(R.id.nav_team)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_team, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
    }

    @Test
    fun `ProfileAvatarHelper persists selected Wavey preset`() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(6, ProfileAvatarHelper.presets.size)
        ProfileAvatarHelper.setSelectedAvatarId(ctx, ProfileAvatarHelper.AVATAR_LAVENDER)
        assertEquals(ProfileAvatarHelper.AVATAR_LAVENDER, ProfileAvatarHelper.getSelectedAvatarId(ctx))
    }

    @Test
    fun `Ending active session clears team code across all fragments`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        activity.endActiveSessionKeepingTab()
        assertEquals("", activity.app.meshManager.currentTeamCode)
        assertEquals(-1L, activity.app.meshManager.currentSessionId)
        assertFalse(activity.app.meshManager.isHost)
        assertFalse(activity.hasSelectedAudio)
    }

    @Test
    fun `SetupActivity, MemberJoinActivity, and QrScannerActivity inflate cleanly`() {
        Robolectric.buildActivity(SetupActivity::class.java).setup()
        Robolectric.buildActivity(MemberJoinActivity::class.java).setup()
        Robolectric.buildActivity(QrScannerActivity::class.java).setup()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `AppTourActivity steps through all 4 slides and persists tour_completed`() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(Constants.PREFS_NAME, 0).edit().clear().commit()

        val tour = Robolectric.buildActivity(AppTourActivity::class.java).setup().get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Tour 1 of 4", tour.findViewById<TextView>(R.id.tvTourStepBadge).text.toString())
        val nextBtn = tour.findViewById<MaterialButton>(R.id.btnTourNext)
        nextBtn.performClick()
        assertEquals("Tour 2 of 4", tour.findViewById<TextView>(R.id.tvTourStepBadge).text.toString())
        nextBtn.performClick()
        assertEquals("Tour 3 of 4", tour.findViewById<TextView>(R.id.tvTourStepBadge).text.toString())
        nextBtn.performClick()
        assertEquals("Tour 4 of 4", tour.findViewById<TextView>(R.id.tvTourStepBadge).text.toString())

        nextBtn.performClick()
        assertTrue(ctx.getSharedPreferences(Constants.PREFS_NAME, 0).getBoolean(Constants.PREF_TOUR_COMPLETED, false))
    }

    @Test
    fun `UserManualActivity and InfoPageActivity render guide, privacy, and developer contact details`() {
        val manual = Robolectric.buildActivity(UserManualActivity::class.java).setup().get()
        assertTrue(manual.findViewById<LinearLayout>(R.id.manualSectionsContainer).childCount >= 6)

        val privacyIntent = Intent(RuntimeEnvironment.getApplication(), InfoPageActivity::class.java)
            .putExtra(InfoPageActivity.EXTRA_PAGE_TYPE, InfoPageActivity.PAGE_PRIVACY)
        val privacy = Robolectric.buildActivity(InfoPageActivity::class.java, privacyIntent).setup().get()
        assertEquals(privacy.getString(R.string.privacy_title), privacy.findViewById<TextView>(R.id.tvInfoTitle).text.toString())

        val contactIntent = Intent(RuntimeEnvironment.getApplication(), InfoPageActivity::class.java)
            .putExtra(InfoPageActivity.EXTRA_PAGE_TYPE, InfoPageActivity.PAGE_CONTACT)
        val contact = Robolectric.buildActivity(InfoPageActivity::class.java, contactIntent).setup().get()
        assertEquals(contact.getString(R.string.contact_title), contact.findViewById<TextView>(R.id.tvInfoTitle).text.toString())

        val contactContainer = contact.findViewById<LinearLayout>(R.id.infoCardsContainer)
        val allText = collectTexts(contactContainer)
        assertTrue(allText.contains("Mst. Ajinkya Nitesh Furange"))
        assertTrue(allText.contains("Computer Engineering Department"))
        assertTrue(allText.contains("Vidyavardhini's Bhausaheb Vartak Polytechnic"))
        assertTrue(allText.contains("+91 8108171769"))
        assertTrue(allText.contains("furange.ajinkya@gmail.com"))
    }

    private fun collectTexts(view: View): String {
        if (view is TextView) return view.text.toString()
        if (view !is android.view.ViewGroup) return ""
        val sb = StringBuilder()
        for (i in 0 until view.childCount) {
            sb.append(collectTexts(view.getChildAt(i))).append('\n')
        }
        return sb.toString()
    }

    @Test
    fun `RoomQrCodec round-trips full QR payload and rejects malformed inputs`() {
        val raw = RoomQrCodec.encode(
            roomCode = "4092",
            lanIps = listOf("192.168.1.25", "192.168.43.1"),
            p2pSsid = "DIRECT-ab-SyncWave",
            p2pPassphrase = "pass1234"
        )
        val parsed = RoomQrCodec.parse(raw)!!
        assertEquals("4092", parsed.roomCode)
        assertEquals(listOf("192.168.1.25", "192.168.43.1"), parsed.lanIps)
        assertEquals("DIRECT-ab-SyncWave", parsed.p2pSsid)
        assertEquals("pass1234", parsed.p2pPassphrase)

        // Pure 4-digit Room ID parses cleanly too
        assertEquals("2777", RoomQrCodec.parse("2777")?.roomCode)
        assertEquals(null, RoomQrCodec.parse("https://example.com"))
        assertEquals(null, RoomQrCodec.parse("SW2|ABCD"))

        val bmp = RoomQrCodec.generateQrBitmap(raw, 128)
        assertTrue(bmp != null && bmp.width == 128 && bmp.height == 128)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `Home Saved Logs paginates at 10+ items and tapping opens that exact Room in Room section`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        activity.app.sessionDao.clearAllHistory()
        for (i in 0 until 12) {
            val code = (2000 + i).toString()
            activity.app.sessionDao.insertSession(code, "HOST")
        }

        val home = activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) as HomeFragment
        home.refreshUi()
        Thread.sleep(150)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val rv = activity.findViewById<RecyclerView>(R.id.rvSessionHistory)
        val pager = activity.findViewById<View>(R.id.llHistoryPagination)
        val status = activity.findViewById<TextView>(R.id.tvHistoryPageStatus)

        assertEquals(10, rv.adapter?.itemCount)
        assertEquals(View.VISIBLE, pager.visibility)
        assertEquals("Page 1 of 2", status.text.toString())

        activity.findViewById<MaterialButton>(R.id.btnHistoryNext).performClick()
        assertEquals(2, rv.adapter?.itemCount)
        assertEquals("Page 2 of 2", status.text.toString())

        // Opening specific saved room switches to Room section and opens THAT exact room ID
        assertTrue(activity.openSavedRoom("2005", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("2005", activity.app.meshManager.currentTeamCode)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
        assertEquals("Room: ROOM-2005", activity.findViewById<TextView>(R.id.tvTeamHeader).text.toString())

        // Host QR card, Refresh QR & Instant Hotspot controls must be visible
        val regenBtn = activity.findViewById<MaterialButton>(R.id.btnRegenerateQr)
        val hotspotBtn = activity.findViewById<MaterialButton>(R.id.btnInstantHotspot)
        val hostNetInfo = activity.findViewById<TextView>(R.id.tvHostNetworkInfo)
        assertEquals(View.VISIBLE, regenBtn.visibility)
        assertEquals(View.VISIBLE, hotspotBtn.visibility)
        assertEquals(View.VISIBLE, hostNetInfo.visibility)
        regenBtn.performClick()
        assertEquals("2005", activity.app.meshManager.currentTeamCode)

        // Switching to a fresh room after ending session replaces previous room cleanly
        activity.endActiveSessionKeepingTab()
        assertEquals("", activity.app.meshManager.currentTeamCode)
        assertTrue(activity.openSavedRoom("2009", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("2009", activity.app.meshManager.currentTeamCode)
        assertEquals("Room: ROOM-2009", activity.findViewById<TextView>(R.id.tvTeamHeader).text.toString())
    }

    @Test
    fun `TeamFragment Room Access Security chips, key visibility, and join approval banner work cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.openSavedRoom("2015", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val chipGroup = activity.findViewById<ChipGroup>(R.id.chipGroupAdmission)
        val passcodeRow = activity.findViewById<View>(R.id.llHostRoomPasscode)
        val passcodeText = activity.findViewById<TextView>(R.id.tvHostRoomPasscode)
        val joinCard = activity.findViewById<View>(R.id.cardIncomingJoinRequest)

        assertEquals(View.GONE, passcodeRow.visibility)
        assertEquals(View.GONE, joinCard.visibility)

        chipGroup.check(R.id.chipAdmissionKey)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(RoomAdmissionMode.KEY_LOCKED, activity.app.meshManager.admissionMode)
        assertEquals(View.VISIBLE, passcodeRow.visibility)
        val firstKey = passcodeText.text.toString()
        assertTrue(firstKey.startsWith("Room Key:"))

        activity.findViewById<MaterialButton>(R.id.btnRegenPasscode).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(passcodeText.text.toString().startsWith("Room Key:"))

        activity.onJoinApprovalPrompt(PendingJoinRequest("peer_demo", "Pixel Demo", System.currentTimeMillis()))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, joinCard.visibility)
        assertTrue(
            activity.findViewById<TextView>(R.id.tvIncomingJoinName).text.toString().contains("Pixel Demo")
        )
        activity.findViewById<MaterialButton>(R.id.btnAcceptJoin).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, joinCard.visibility)

        chipGroup.check(R.id.chipAdmissionOpen)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(RoomAdmissionMode.OPEN, activity.app.meshManager.admissionMode)
        assertEquals(View.GONE, passcodeRow.visibility)
    }

    @Test
    fun `SavedLogsActivity paginates 12 sessions across 2 pages cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as com.syncwave.app.SyncWaveApplication
        app.sessionDao.clearAllHistory()
        for (i in 0 until 12) {
            app.sessionDao.insertSession((3000 + i).toString(), "MEMBER")
        }

        val logs = Robolectric.buildActivity(SavedLogsActivity::class.java).setup().get()
        Thread.sleep(150)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val rv = logs.findViewById<RecyclerView>(R.id.rvSavedLogsFull)
        val pager = logs.findViewById<View>(R.id.llLogsPagination)
        assertEquals(10, rv.adapter?.itemCount)
        assertEquals(View.VISIBLE, pager.visibility)

        logs.findViewById<MaterialButton>(R.id.btnLogsNext).performClick()
        assertEquals(2, rv.adapter?.itemCount)
    }

    @Test
    fun `WaveformView and AnimatedCoralWaveView measure and push live RMS peaks cleanly`() {
        val appCtx = RuntimeEnvironment.getApplication()
        val wave = AnimatedCoralWaveView(appCtx)
        wave.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY)
        )
        wave.layout(0, 0, 1080, 420)
        assertEquals(1080, wave.measuredWidth)
        assertEquals(420, wave.measuredHeight)

        val studioWave = WaveformView(appCtx)
        studioWave.measure(
            View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(520, View.MeasureSpec.EXACTLY)
        )
        studioWave.layout(0, 0, 960, 520)
        studioWave.pushLivePeakRms(6000)
        studioWave.clearSignal()
    }

    @Test
    @Suppress("DEPRECATION")
    fun `Manifest declares INTERNET, multicast, and network change permissions for local IP mesh`() {
        val ctx = RuntimeEnvironment.getApplication()
        val pkgInfo = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(perms.contains(android.Manifest.permission.INTERNET))
        assertTrue(perms.contains(android.Manifest.permission.CHANGE_WIFI_MULTICAST_STATE))
        assertTrue(perms.contains(android.Manifest.permission.CHANGE_NETWORK_STATE))
        assertEquals("_syncwave._tcp.", Constants.SERVICE_TYPE_NSD)
    }

    @Test
    fun `RoomQrCodec filters cellular and CGNAT interfaces while preserving LAN and Hotspot IPv4s`() {
        assertTrue(RoomQrCodec.isExcludedInterfaceName("rmnet_data0"))
        assertTrue(RoomQrCodec.isExcludedInterfaceName("ccmni0"))
        assertTrue(RoomQrCodec.isExcludedInterfaceName("tun0"))
        assertFalse(RoomQrCodec.isExcludedInterfaceName("wlan0"))
        assertFalse(RoomQrCodec.isExcludedInterfaceName("ap0"))
        assertFalse(RoomQrCodec.isExcludedInterfaceName("swlan0"))
        assertTrue(RoomQrCodec.isHotspotInterfaceName("ap0"))
        assertTrue(RoomQrCodec.isHotspotInterfaceName("swlan0"))

        assertTrue(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("192.168.43.1") as Inet4Address))
        assertTrue(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("192.168.1.25") as Inet4Address))
        assertTrue(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("10.0.0.5") as Inet4Address))
        assertFalse(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("100.64.10.2") as Inet4Address))
        assertFalse(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("127.0.0.1") as Inet4Address))
        assertFalse(RoomQrCodec.isLocalLanIpv4(InetAddress.getByName("169.254.10.2") as Inet4Address))
    }

    @Test
    fun `Phase 1 diagnostics report and MemberJoinActivity diagnostics trigger render cleanly`() {
        val ctx = RuntimeEnvironment.getApplication() as com.syncwave.app.SyncWaveApplication
        val report = ctx.meshManager.getDiagnosticsReport()
        assertTrue(report.contains("Role:"))
        assertTrue(report.contains("TCP Control (45455):"))
        assertTrue(report.contains("mDNS (NsdManager):"))
        assertTrue(report.contains("UDP Audio (45454):"))

        val join = Robolectric.buildActivity(MemberJoinActivity::class.java).setup().get()
        val diagBtn = join.findViewById<TextView>(R.id.tvJoinDiagnostics)
        assertEquals(View.VISIBLE, diagBtn.visibility)
        diagBtn.performClick()
    }

    @Test
    fun `DEF-04 Wi-Fi OFF readiness check blocks cellular-only hosting and updates Home status cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = false

        val radios = com.syncwave.app.util.RadioCheckHelper.checkRadios(ctx)
        assertFalse(radios.wifiEnabled)
        assertFalse(radios.isLocalMeshReady)

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val label = activity.findViewById<TextView>(R.id.tvReadinessLabel).text.toString()
        assertFalse(label.contains("100% Network Ready"))
        assertTrue(label.contains("Enable Wi-Fi or Hotspot"))
        assertFalse(activity.startHostSession())
    }

    @Test
    fun `DEF-06 openSavedRoom restores persisted KEY_LOCKED admission mode and DEF-05_07 preserve tab on recreate`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true
        ctx.getSharedPreferences(Constants.PREFS_NAME, 0)
            .edit()
            .putString(Constants.PREF_ROOM_ADMISSION_MODE, RoomAdmissionMode.KEY_LOCKED.name)
            .commit()

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.openSavedRoom("2025", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(RoomAdmissionMode.KEY_LOCKED, activity.app.meshManager.admissionMode)

        // Single checked item invariant on BottomNavigationView (DEF-05)
        activity.switchTab(R.id.nav_studio)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        val checkedIds = (0 until nav.menu.size())
            .map { nav.menu.getItem(it) }
            .filter { it.isChecked }
            .map { it.itemId }
        assertEquals(listOf(R.id.nav_studio), checkedIds)

        // Recreation preserves active Studio tab instead of reverting to Home (DEF-07)
        controller.recreate()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val recreated = controller.get()
        recreated.supportFragmentManager.executePendingTransactions()
        assertTrue(recreated.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
    }

    @Test
    fun `DEF-09 AppTourActivity fromOnboarding marks both tour and onboarded flags complete`() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(Constants.PREFS_NAME, 0).edit().clear().commit()

        val intent = Intent(ctx, AppTourActivity::class.java)
            .putExtra(AppTourActivity.EXTRA_FROM_ONBOARDING, true)
        val tour = Robolectric.buildActivity(AppTourActivity::class.java, intent).setup().get()
        tour.findViewById<View>(R.id.tvTourSkip).performClick()

        val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, 0)
        assertTrue(prefs.getBoolean(Constants.PREF_TOUR_COMPLETED, false))
        assertTrue(prefs.getBoolean(Constants.PREF_ONBOARDED, false))
    }

    @Test
    fun `Receiver Room tab shows Connected card, full roster, Open Player and Leave Room without Connecting bug`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val app = ctx as com.syncwave.app.SyncWaveApplication
        app.meshManager.setMemberSessionForTest(
            teamCode = "4092",
            assignedId = "ep_1",
            hostName = "Pixel Host",
            anchorId = "ep_anchor"
        )
        val members = org.json.JSONArray().apply {
            put(
                org.json.JSONObject()
                    .put("id", "ep_1")
                    .put("name", "Receiver Phone")
                    .put("output_type", "SPEAKER")
                    .put("output_label", "Speaker")
                    .put("rtt_ms", 6L)
                    .put("sync_quality", "GOOD")
                    .put("is_dj", false)
            )
            put(
                org.json.JSONObject()
                    .put("id", "ep_2")
                    .put("name", "Galaxy Friend")
                    .put("output_type", "HEADSET")
                    .put("output_label", "Headset")
                    .put("rtt_ms", 9L)
                    .put("sync_quality", "GOOD")
                    .put("is_dj", false)
            )
        }
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_ROOM_ROSTER,
                seq = 1L,
                senderTsMs = 100L,
                payload = org.json.JSONObject()
                    .put("host_name", "Pixel Host")
                    .put("active_dj_id", "ANCHOR")
                    .put("active_dj_name", "Pixel Host")
                    .put("active_stream_id", 1)
                    .put("source_app", "Spotify")
                    .put("members", members)
            )
        )
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_SYNC_RESULT,
                seq = 2L,
                senderTsMs = 105L,
                payload = org.json.JSONObject()
                    .put("theta_ms", 2L)
                    .put("rtt_ms", 6L)
                    .put("quality", "GOOD")
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "TEAM")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.cardMemberRoomStatus).visibility)
        assertEquals("Connected", activity.findViewById<TextView>(R.id.tvMemberStatusBadge).text.toString())
        assertTrue(activity.findViewById<TextView>(R.id.tvMemberHostInfo).text.toString().contains("Pixel Host"))
        assertTrue(activity.findViewById<TextView>(R.id.tvMemberHostInfo).text.toString().contains("3 phones in room"))
        assertTrue(activity.findViewById<TextView>(R.id.tvMemberSyncSpeed).text.toString().contains("6 ms"))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.tvTeamEmptyHint).visibility)
        assertEquals("Leave Room", activity.findViewById<MaterialButton>(R.id.btnEndSession).text.toString())

        val peerRv = activity.findViewById<RecyclerView>(R.id.rvPeerGrid)
        // Own device excluded so roster lists Host + Galaxy Friend = 2 other phones
        assertEquals(2, peerRv.adapter?.itemCount)

        activity.findViewById<MaterialButton>(R.id.btnMemberOpenPlayer).performClick()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)

        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `DJ token handoff updates Receiver control state and reverts cleanly when Host reclaims`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val app = ctx as com.syncwave.app.SyncWaveApplication
        app.meshManager.setMemberSessionForTest(
            teamCode = "4099",
            assignedId = "ep_1",
            hostName = "Host Pixel",
            anchorId = "ep_anchor"
        )

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "STUDIO")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val djBtn = activity.findViewById<MaterialButton>(R.id.btnDjAction)
        val stopBtn = activity.findViewById<View>(R.id.btnStopPlayback)
        val playPauseBtn = activity.findViewById<View>(R.id.fabPlayPause)
        assertEquals(activity.getString(R.string.request_dj), djBtn.text.toString())
        assertFalse(stopBtn.isEnabled)
        assertFalse(playPauseBtn.isEnabled)

        // Simulate Host approving Member B as DJ -> TYPE_DJ_CHANGED
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_DJ_CHANGED,
                seq = 10L,
                senderTsMs = 200L,
                payload = org.json.JSONObject()
                    .put("active_dj_id", "ep_1")
                    .put("active_dj_name", "Receiver Phone")
                    .put("stream_id", 2)
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(app.meshManager.isLocalActiveDj())
        assertEquals(activity.getString(R.string.member_give_back_turn), djBtn.text.toString())

        // Simulate Host reclaiming DJ control -> Receiver stops DJ mode and returns to listener UI
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_DJ_CHANGED,
                seq = 11L,
                senderTsMs = 250L,
                payload = org.json.JSONObject()
                    .put("active_dj_id", "ANCHOR")
                    .put("active_dj_name", "Host Pixel")
                    .put("stream_id", 3)
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertFalse(app.meshManager.isLocalActiveDj())
        assertEquals(activity.getString(R.string.request_dj), djBtn.text.toString())
        assertFalse(stopBtn.isEnabled)

        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `WaveformView adaptive auto-gain avoids clipping loud peaks to 1_0 wall`() {
        val wave = WaveformView(RuntimeEnvironment.getApplication())
        wave.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        )
        wave.layout(0, 0, 1000, 400)

        for (step in 0 until 8) {
            wave.pushLivePeakRms(32_000)
            Thread.sleep(100)
        }
        val levels = wave.snapshotLiveLevels()
        val nonZero = levels.filter { it > 0f }
        assertTrue(nonZero.isNotEmpty())
        assertTrue("Loud audio peaks must scale naturally (< 0.88) instead of clipping at 1.0", nonZero.all { it <= 0.87f })
    }
}
