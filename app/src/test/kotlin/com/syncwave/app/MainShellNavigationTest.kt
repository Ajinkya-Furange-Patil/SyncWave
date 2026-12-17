package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.syncwave.app.mesh.RoomQrCodec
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

        // Host QR card & Regenerate QR button must be visible and responsive
        val regenBtn = activity.findViewById<MaterialButton>(R.id.btnRegenerateQr)
        assertEquals(View.VISIBLE, regenBtn.visibility)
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
}
