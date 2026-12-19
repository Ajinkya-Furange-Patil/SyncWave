package com.syncwave.app

import android.content.ClipboardManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.syncwave.app.audio.LocalSyncDriftMath
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.sync.BenchmarkSample
import com.syncwave.app.sync.DriftAction
import com.syncwave.app.sync.SyncBenchmarkRecorder
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.SyncBenchmarkActivity
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase3TelemetryAndBenchmarkTest {

    @Test
    fun `LocalSyncDriftMath deadband, PlaybackParams nudge, and hard seek thresholds are accurate`() {
        val zero = LocalSyncDriftMath.evaluate(0L)
        assertEquals(DriftAction.NONE, zero.action)
        assertEquals(1.0f, zero.speed, 0.0001f)

        val edgeDeadbandNeg = LocalSyncDriftMath.evaluate(-5L)
        val edgeDeadbandPos = LocalSyncDriftMath.evaluate(5L)
        assertEquals(DriftAction.NONE, edgeDeadbandNeg.action)
        assertEquals(DriftAction.NONE, edgeDeadbandPos.action)

        // Member behind by 12ms -> speed up 1.02x
        val behind = LocalSyncDriftMath.evaluate(-12L)
        assertEquals(DriftAction.SMOOTH_NUDGE, behind.action)
        assertEquals(1.02f, behind.speed, 0.0001f)
        assertTrue(behind.holdDurationMs in 150L..1100L)

        // Member ahead by 18ms -> slow down 0.98x
        val ahead = LocalSyncDriftMath.evaluate(18L)
        assertEquals(DriftAction.SMOOTH_NUDGE, ahead.action)
        assertEquals(0.98f, ahead.speed, 0.0001f)

        // Drift > 18ms -> hard SEEK_CLOSEST catch-up
        val seekNeg = LocalSyncDriftMath.evaluate(-19L)
        val seekPos = LocalSyncDriftMath.evaluate(32L)
        assertEquals(DriftAction.HARD_SEEK, seekNeg.action)
        assertEquals(DriftAction.HARD_SEEK, seekPos.action)
    }

    @Test
    fun `ControlPacket TYPE_POSITION_HEARTBEAT round-trips JSON cleanly under v3`() {
        val pkt = ControlPacket(
            type = ControlPacket.TYPE_POSITION_HEARTBEAT,
            seq = 42L,
            senderTsMs = 123_456L,
            payload = JSONObject()
                .put("host_elapsed_ms", 123_456L)
                .put("position_ms", 45_200L)
                .put("is_playing", true)
        )
        val parsed = ControlPacket.parse(pkt.toJsonString())
        assertNotNull(parsed)
        assertEquals(ControlPacket.TYPE_POSITION_HEARTBEAT, parsed!!.type)
        assertEquals(45_200L, parsed.payload.getLong("position_ms"))
        assertTrue(parsed.payload.getBoolean("is_playing"))
    }

    @Test
    fun `SyncBenchmarkRecorder computes exact distributions, delta loss, markdown, and CSV`() {
        val recorder = SyncBenchmarkRecorder(targetDurationSec = 15)
        recorder.start(nowElapsedMs = 1_000L)
        assertTrue(recorder.isRecording)

        val rtts = listOf(4L, 6L, 8L, 10L, 12L, 14L, 18L, 20L, 22L, 40L)
        val errs = listOf(-2L, 4L, -6L, 3L, -8L, 5L, -4L, 2L, -10L, 7L)
        for (i in rtts.indices) {
            val tMs = 1_000L + (i + 1) * 250L
            val done = recorder.recordSample(
                tMs,
                BenchmarkSample(
                    elapsedSec = 0.0,
                    rttMs = rtts[i],
                    thetaMs = 1500L,
                    liveErrMs = errs[i],
                    ringFillMs = 48L,
                    rxPackets = 100L + i * 50L,
                    lostPackets = if (i < 5) 2L else 7L, // delta RX = 450, delta Lost = 5 -> 5/455 = 1.10%
                    authRejectPackets = 0L,
                    plcFrames = i.toLong() * 2L,
                    resampleDrops = i.toLong(),
                    resampleInserts = 1L,
                    hardSnaps = 0L,
                    localDriftMs = if (i % 2 == 0) 4L else -6L,
                    localScheduleErrMs = 3L,
                    pssMb = 62.0 + i
                )
            )
            assertFalse(done)
        }

        val summary = recorder.summarize()
        assertEquals(10, summary.sampleCount)
        assertEquals(4L, summary.rttStats.min)
        assertEquals(12L, summary.rttStats.p50)
        assertEquals(40L, summary.rttStats.max)
        assertEquals(450L, summary.deltaRxPackets)
        assertEquals(5L, summary.deltaLostPackets)
        assertTrue(summary.packetLossPct in 1.0..1.2)
        assertEquals(3L, summary.localStartDeltaMs)
        assertEquals(71.0, summary.peakPssMb, 0.01)

        val md = summary.toMarkdownReport(
            devicePair = "Pixel 7 | Line\n`Injected`",
            transportLabel = "Wi-Fi 5GHz",
            audioModeLabel = "Live AEAD",
            peerCount = 1,
            jitterMs = 50
        )
        assertTrue(md.contains("| Pixel 7 / Line 'Injected' | Wi-Fi 5GHz | Live AEAD (50ms) | 2 |"))

        val csv = recorder.toCsv()
        val lines = csv.trim().lines()
        assertEquals(11, lines.size) // header + 10 rows
        assertTrue(lines.first().startsWith("elapsed_s,rtt_ms,theta_ms,live_err_ms"))
    }

    @Test
    fun `SyncBenchmarkActivity records telemetry, copies markdown, and exports CSV`() {
        val controller = Robolectric.buildActivity(SyncBenchmarkActivity::class.java).setup()
        val activity = controller.get()

        val progress = activity.findViewById<ProgressBar>(R.id.progressBench)
        val stopBtn = activity.findViewById<MaterialButton>(R.id.btnBenchStop)
        val start15Btn = activity.findViewById<MaterialButton>(R.id.btnBenchStart15)
        val reportOut = activity.findViewById<TextView>(R.id.tvBenchReportOutput)

        assertEquals(View.GONE, stopBtn.visibility)
        start15Btn.performClick()
        assertEquals(View.VISIBLE, stopBtn.visibility)
        assertTrue(reportOut.text.toString().contains("RUNNING"))

        stopBtn.performClick()
        assertEquals(View.GONE, stopBtn.visibility)
        assertTrue(progress.progress >= 0)

        activity.findViewById<MaterialButton>(R.id.btnCopyMarkdown).performClick()
        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("### SyncWave Empirical Benchmark Report"))

        val benchDir = File(activity.cacheDir, "benchmarks")
        benchDir.deleteRecursively()
        activity.findViewById<MaterialButton>(R.id.btnExportCsv).performClick()
        val csvFiles = benchDir.listFiles().orEmpty()
        assertTrue(csvFiles.isNotEmpty())
        assertTrue(csvFiles.first().readText().contains("elapsed_s,rtt_ms"))
    }

    @Test
    fun `Studio and Profile tabs expose working Sync Lab triggers`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()

        activity.switchTab(R.id.nav_studio)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val studioSyncLab = activity.findViewById<View>(R.id.btnOpenSyncLab)
        assertEquals(View.VISIBLE, studioSyncLab.visibility)
        studioSyncLab.performClick()
        val studioIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(SyncBenchmarkActivity::class.java.name, studioIntent?.component?.className)

        activity.switchTab(R.id.nav_profile)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val profileSyncLab = activity.findViewById<View>(R.id.rowSyncLab)
        assertEquals(View.VISIBLE, profileSyncLab.visibility)
        profileSyncLab.performClick()
        val profileIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(SyncBenchmarkActivity::class.java.name, profileIntent?.component?.className)
    }

    @Test
    fun `BenchmarkSummary toMarkdownReport sanitizes injected markdown delimiters`() {
        val summary = SyncBenchmarkRecorder.summarizeSamples(
            listOf(
                BenchmarkSample(
                    elapsedSec = 1.0,
                    rttMs = 4L,
                    thetaMs = 0L,
                    liveErrMs = 3L,
                    ringFillMs = 60L,
                    rxPackets = 50L,
                    lostPackets = 0L,
                    authRejectPackets = 0L,
                    plcFrames = 0L,
                    resampleDrops = 0L,
                    resampleInserts = 0L,
                    hardSnaps = 0L,
                    localDriftMs = 1L,
                    localScheduleErrMs = 2L,
                    pssMb = 42.0
                )
            )
        )
        val md = summary.toMarkdownReport(
            devicePair = "Pixel|9\n# Forged\t`code`",
            transportLabel = "   ",
            audioModeLabel = "Live|PCM\r\nStream",
            peerCount = 1,
            jitterMs = 60
        )
        assertTrue(md.contains("Pixel/9 # Forged 'code'"))
        assertTrue(md.contains("Wi-Fi"))
        assertTrue(md.contains("Live/PCM Stream (60ms)"))
        val mdRow = md.lines().last()
        assertFalse(mdRow.contains("Pixel|9"))
        assertFalse(mdRow.contains("Live|PCM"))
        assertEquals(10, mdRow.replace("|d|", "abs_d").count { it == '|' })
        assertFalse(md.lines().any { it.trimStart().startsWith("# Forged") })
    }
}
