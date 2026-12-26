package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.sync.AdaptiveJitterController
import com.syncwave.app.sync.BenchmarkSample
import com.syncwave.app.sync.QualityTier
import com.syncwave.app.sync.SyncBenchmarkRecorder
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.UserManualActivity
import com.syncwave.app.ui.widget.ReliabilityBannerManager
import com.syncwave.app.util.Constants
import com.syncwave.app.util.RadioCheckHelper
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowBuild

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase9ReliabilityTest {

    @After
    fun resetBuildShadow() {
        ShadowBuild.reset()
    }

    @Test
    fun `AdaptiveJitterController scales buffer up under loss and steps down after 3 clean windows`() {
        val controller = AdaptiveJitterController()
        controller.reset(baselineJitterMs = 50)

        // Window 1: 10% packet loss -> WEAK, buffer bumps 50 -> 65ms
        val s1 = controller.evaluate(
            baselineJitterMs = 50,
            rttMs = 18L,
            rxPackets = 90L,
            lostPackets = 10L,
            plcFrames = 4L,
            hardSnaps = 0L
        )
        assertEquals(QualityTier.WEAK, s1.qualityTier)
        assertEquals(65, s1.effectiveJitterMs)

        // Window 2: high RTT (> 80ms) -> WEAK, buffer bumps 65 -> 80ms
        val s2 = controller.evaluate(
            baselineJitterMs = 50,
            rttMs = 110L,
            rxPackets = 190L,
            lostPackets = 10L,
            plcFrames = 4L,
            hardSnaps = 0L
        )
        assertEquals(QualityTier.WEAK, s2.qualityTier)
        assertEquals(80, s2.effectiveJitterMs)

        // Repeated spike caps at ADAPTIVE_JITTER_MAX_MS (120ms)
        var latest = s2
        for (i in 0 until 5) {
            latest = controller.evaluate(50, 120L, 250L + i * 50L, 20L + i * 10L, 8L, 1L)
        }
        assertEquals(Constants.ADAPTIVE_JITTER_MAX_MS, latest.effectiveJitterMs)

        // 2 clean windows hold current buffer (hysteresis); 3rd clean window steps down -5ms
        val c1 = controller.evaluate(50, 12L, 600L, 60L, 8L, 1L)
        val c2 = controller.evaluate(50, 12L, 700L, 60L, 8L, 1L)
        assertEquals(QualityTier.STRONG, c2.qualityTier)
        assertEquals(Constants.ADAPTIVE_JITTER_MAX_MS, c1.effectiveJitterMs)
        assertEquals(Constants.ADAPTIVE_JITTER_MAX_MS, c2.effectiveJitterMs)

        val c3 = controller.evaluate(50, 12L, 800L, 60L, 8L, 1L)
        assertEquals(Constants.ADAPTIVE_JITTER_MAX_MS - Constants.ADAPTIVE_JITTER_STEP_DOWN_MS, c3.effectiveJitterMs)
    }

    @Test
    fun `HomeFragment displays dismissible OEM battery banner on aggressive OEM devices`() {
        ShadowBuild.setManufacturer("Xiaomi")
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("reliability_banners", Context.MODE_PRIVATE).edit().clear().commit()

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val container = activity.findViewById<View>(R.id.bannerContainerHome)
        val oemCard = activity.findViewById<View>(R.id.card_oem_warning)
        val dismissBtn = activity.findViewById<View>(R.id.btn_dismiss_oem_warning)

        assertEquals(View.VISIBLE, container.visibility)
        assertEquals(View.VISIBLE, oemCard.visibility)

        dismissBtn.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(View.GONE, container.visibility)
        assertTrue(ReliabilityBannerManager(ctx, activity.findViewById(R.id.bannerContainerHome)).wasOemWarningDismissed())
    }

    @Test
    fun `StudioFragment shows blocked-capture banner and increments telemetry when Android blocks app audio`() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("reliability_banners", Context.MODE_PRIVATE).edit().clear().commit()

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "STUDIO")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
        val container = activity.findViewById<View>(R.id.bannerContainerStudio)
        assertEquals(View.GONE, container.visibility)

        activity.setLiveCaptureBlockedForTest(blocked = true, durationMs = 2_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, activity.app.meshManager.captureBlockedCount)
        assertEquals(2_000L, activity.app.meshManager.lastCaptureBlockedDurationMs)
        assertEquals(View.VISIBLE, container.visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.card_capture_blocked).visibility)

        activity.setLiveCaptureBlockedForTest(blocked = false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, container.visibility)
    }

    @Test
    fun `Member disconnect enters Reconnecting UI with 3-attempt cap while explicit Host close stops cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true
        val app = ctx as SyncWaveApplication

        // 1. Unexpected disconnect enters auto-rejoin attempt 1/3
        app.meshManager.setMemberSessionForTest(
            teamCode = "4092",
            assignedId = "ep_1",
            hostName = "Pixel Host",
            anchorId = "ep_anchor"
        )
        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "TEAM")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        app.meshManager.simulateAnchorDropForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(app.meshManager.isReconnecting)
        assertEquals(1, app.meshManager.reconnectAttempt)
        assertFalse(app.meshManager.isRoomConnected)

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
        assertEquals(
            activity.getString(R.string.member_reconnecting_badge),
            activity.findViewById<TextView>(R.id.tvMemberStatusBadge).text.toString()
        )
        assertTrue(activity.findViewById<TextView>(R.id.tvMemberHostInfo).text.toString().contains("1/3"))

        // Switch to Studio and verify Reconnecting banner text
        activity.switchTab(R.id.nav_studio)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.findViewById<TextView>(R.id.tvStudioDelayBanner).text.toString().contains("Reconnecting"))

        // Wi-Fi return immediately executes pending reconnect attempt
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val dummyNet: Network? = @Suppress("DEPRECATION") cm.allNetworks.firstOrNull()
        if (dummyNet != null) {
            app.meshManager.simulateWifiReturnForTest(dummyNet)
        }

        // Attempts 2 and 3 advance on discovery timeout, and failing 3rd cleanly closes session
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1_100L, TimeUnit.MILLISECONDS)
        app.meshManager.simulateReconnectTimeoutForTest()
        assertEquals(2, app.meshManager.reconnectAttempt)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(3_100L, TimeUnit.MILLISECONDS)
        app.meshManager.simulateReconnectTimeoutForTest()
        assertEquals(3, app.meshManager.reconnectAttempt)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(7_100L, TimeUnit.MILLISECONDS)
        app.meshManager.simulateReconnectTimeoutForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertFalse(app.meshManager.isReconnecting)
        assertEquals("", app.meshManager.currentTeamCode)

        // 2. Explicit TYPE_SESSION_ENDED from Host must NOT start auto-rejoin
        app.meshManager.setMemberSessionForTest("4095", "ep_2", "Host", "ep_anchor")
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_SESSION_ENDED,
                seq = 50L,
                senderTsMs = 500L,
                payload = org.json.JSONObject().put("reason", "ANCHOR_CLOSED")
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(app.meshManager.isReconnecting)
        assertEquals("", app.meshManager.currentTeamCode)
    }

    @Test
    fun `Phase 8-9 Wi-Fi band classification, OEM manual section, CSV jitter column & diagnostics work cleanly`() {
        val fiveGhz = RadioCheckHelper.classifyFrequencyMhz(5180)
        assertTrue(fiveGhz.is5GhzOrHigher)
        assertEquals("5 GHz Wi-Fi", fiveGhz.bandLabel)

        val twoFourGhz = RadioCheckHelper.classifyFrequencyMhz(2437)
        assertFalse(twoFourGhz.is5GhzOrHigher)
        assertEquals("2.4 GHz Wi-Fi", twoFourGhz.bandLabel)

        val manual = Robolectric.buildActivity(UserManualActivity::class.java).setup().get()
        assertTrue(manual.findViewById<LinearLayout>(R.id.manualSectionsContainer).childCount >= 7)

        val csv = SyncBenchmarkRecorder.buildCsv(
            listOf(
                BenchmarkSample(
                    elapsedSec = 1.0,
                    rttMs = 5L,
                    thetaMs = 0L,
                    liveErrMs = 2L,
                    ringFillMs = 50L,
                    rxPackets = 100L,
                    lostPackets = 0L,
                    authRejectPackets = 0L,
                    plcFrames = 0L,
                    resampleDrops = 0L,
                    resampleInserts = 0L,
                    hardSnaps = 0L,
                    localDriftMs = 0L,
                    localScheduleErrMs = 0L,
                    pssMb = 40.0,
                    effectiveJitterMs = 80
                )
            )
        )
        assertTrue(csv.lines().first().endsWith(",effective_jitter_ms"))
        assertTrue(csv.lines()[1].endsWith(",80"))

        val app = RuntimeEnvironment.getApplication() as SyncWaveApplication
        val report = app.meshManager.getDiagnosticsReport()
        assertTrue(report.contains("Wi-Fi Band:"))
        assertTrue(report.contains("Network Signal:"))
    }
}
