package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.os.Build
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.materialswitch.MaterialSwitch
import com.syncwave.app.audio.HeadsetStateReceiver
import com.syncwave.app.data.SessionDao
import com.syncwave.app.data.TeamDbHelper
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.DetailedOutputType
import com.syncwave.app.model.DeviceAudioProfile
import com.syncwave.app.sync.AcousticCalibrationEngine
import com.syncwave.app.sync.AcousticGrade
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.SyncBenchmarkActivity
import com.syncwave.app.ui.widget.CalibrationScopeView
import com.syncwave.app.util.Constants
import java.util.concurrent.atomic.AtomicReference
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
class Phase11AcousticAndSilentDiscoTest {

    @Test
    fun `TeamDbHelper v2 DeviceAudioProfile CRUD and JSON import-export work without dropping sessions`() {
        val ctx = RuntimeEnvironment.getApplication()
        val helper = TeamDbHelper(ctx)
        val dao = SessionDao(helper)
        try {
            val sid = dao.insertSession("4192", "HOST")
            val twsProfile = DeviceAudioProfile(
                deviceModel = "Pixel Test",
                outputType = DetailedOutputType.TWS_EARBUDS,
                offsetMs = -110,
                fineTuneMs = -4,
                confidence = 9.2f
            )
            val wiredProfile = DeviceAudioProfile(
                deviceModel = "Pixel Test",
                outputType = DetailedOutputType.WIRED_HEADSET,
                offsetMs = 2,
                fineTuneMs = 1,
                confidence = 14.5f
            )
            dao.upsertDeviceProfile(twsProfile)
            dao.upsertDeviceProfile(wiredProfile)

            val loadedTws = dao.getDeviceProfile("Pixel Test", DetailedOutputType.TWS_EARBUDS)
            assertNotNull(loadedTws)
            assertEquals(-114, loadedTws!!.effectiveOffsetMs)

            val all = dao.getAllDeviceProfiles()
            assertEquals(2, all.size)

            // JSON export & import onto another device model
            val json = SessionDao.exportProfilesJson(all)
            val imported = SessionDao.importProfilesJson(json, targetModelOverride = "Galaxy Target")
            assertEquals(2, imported.size)
            assertEquals("Galaxy Target", imported[0].deviceModel)
            assertEquals(-114, imported.first { it.outputType == DetailedOutputType.TWS_EARBUDS }.effectiveOffsetMs)

            // Session table remains preserved alongside profile storage
            assertEquals(1, dao.getAllSessionsNewestFirst().count { it.sessionId == sid })
        } finally {
            helper.close()
        }
    }

    @Test
    fun `DetailedOutputType distinguishes Wired, Bluetooth A2DP, BLE and TWS Earbuds accurately`() {
        assertEquals(
            DetailedOutputType.WIRED_HEADSET,
            HeadsetStateReceiver.classifyDeviceTypeAndName(AudioDeviceInfo.TYPE_WIRED_HEADSET, "Headset")
        )
        assertEquals(
            DetailedOutputType.WIRED_HEADSET,
            HeadsetStateReceiver.classifyDeviceTypeAndName(AudioDeviceInfo.TYPE_USB_HEADSET, "USB-C DAC")
        )
        assertEquals(
            DetailedOutputType.TWS_EARBUDS,
            HeadsetStateReceiver.classifyDeviceTypeAndName(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Galaxy Buds2 Pro")
        )
        assertEquals(
            DetailedOutputType.BLUETOOTH_A2DP,
            HeadsetStateReceiver.classifyDeviceTypeAndName(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL Flip 6")
        )
        assertEquals(
            DetailedOutputType.TWS_EARBUDS,
            HeadsetStateReceiver.classifyDeviceTypeAndName(26, "LE Audio")
        )
    }

    @Test
    fun `AcousticCalibrationEngine rejects noisy captures, inverts late delay cleanly & scores Grades A-F`() {
        val noisy = AcousticCalibrationEngine.evaluateOffsetResult(confidence = 2.8f, rawOffsetMs = 42f)
        assertFalse(noisy.success)

        val valid = AcousticCalibrationEngine.evaluateOffsetResult(confidence = 11.4f, rawOffsetMs = 82.6f)
        assertTrue(valid.success)
        assertEquals(-83, valid.measuredOffsetMs)

        assertEquals(AcousticGrade.A, AcousticGrade.fromAbsSkewMs(4L))
        assertEquals(AcousticGrade.B, AcousticGrade.fromAbsSkewMs(12L))
        assertEquals(AcousticGrade.C, AcousticGrade.fromAbsSkewMs(20L))
        assertEquals(AcousticGrade.D, AcousticGrade.fromAbsSkewMs(35L))
        assertEquals(AcousticGrade.F, AcousticGrade.fromAbsSkewMs(72L))

        val env = AcousticCalibrationEngine.computeNormalizedEnvelope(ShortArray(960) { idx ->
            if (idx in 400..440) 15000 else 300
        })
        assertEquals(48, env.size)
        val scope = CalibrationScopeView(RuntimeEnvironment.getApplication())
        scope.measure(
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(220, View.MeasureSpec.EXACTLY)
        )
        scope.layout(0, 0, 800, 220)
        scope.setEnvelope(env)
    }

    @Test
    fun `Silent Disco privacy mutes speaker UI and auto-applies per-output profile offset`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        // Toggle Silent Disco in ProfileFragment
        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)
        val silentSwitch = activity.findViewById<MaterialSwitch>(R.id.switchSilentDisco)
        assertFalse(silentSwitch.isChecked)
        silentSwitch.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(app.meshManager.silentDiscoEnabled)
        assertTrue(app.meshManager.isPrivacySpeakerMuted())

        // StudioFragment displays Silent Disco privacy banner while on Speaker
        activity.switchTab(R.id.nav_studio)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
        assertEquals(
            activity.getString(R.string.silent_disco_muted_banner),
            activity.findViewById<TextView>(R.id.tvStudioDelayBanner).text.toString()
        )

        // Switching output to TWS Earbuds unmutes & applies baseline/saved TWS offset (-110ms)
        app.meshManager.setDetailedOutputAndApplyProfile(DetailedOutputType.TWS_EARBUDS)
        Thread.sleep(100)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(app.meshManager.isPrivacySpeakerMuted())
        assertEquals(-110, app.meshManager.userOffsetMs)

        // SyncBenchmarkActivity surfaces Acoustic Grade & Silent Disco marker
        val bench = Robolectric.buildActivity(SyncBenchmarkActivity::class.java).setup().get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val benchText = bench.findViewById<TextView>(R.id.tvBenchClockSummary).text.toString()
        assertTrue(benchText.contains("Grade A"))
        assertTrue(benchText.contains("Silent Disco"))

        // Clean up back to defaults
        app.meshManager.setSilentDiscoMode(false)
        app.meshManager.setDetailedOutputAndApplyProfile(DetailedOutputType.SPEAKER)
        Thread.sleep(60)
    }

    @Test
    fun `TYPE_CALIBRATION_PROFILE wire packet delivers shared peer audio profile`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        val received = AtomicReference<DeviceAudioProfile?>(null)
        app.meshManager.setMemberSessionForTest("4092", "ep_1", "Host", "ep_anchor")
        app.meshManager.listener = object : com.syncwave.app.mesh.SyncWaveMeshManager.MeshEventListener {
            override fun onPeersUpdated(peers: List<com.syncwave.app.model.PeerDevice>) = Unit
            override fun onActiveDjUpdated(djId: String, streamId: Int) = Unit
            override fun onDjApprovalPrompt(request: com.syncwave.app.mesh.PendingDjRequest) = Unit
            override fun onDjDecisionReceived(approved: Boolean, reason: String) = Unit
            override fun onTrackMetadataReceived(meta: com.syncwave.app.model.TrackMetadata) = Unit
            override fun onTrackReadyForPlayback(meta: com.syncwave.app.model.TrackMetadata, localFile: java.io.File) = Unit
            override fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long) = Unit
            override fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String) = Unit
            override fun onStreamSilence(sourceApp: String) = Unit
            override fun onSessionEnded(reason: String) = Unit
            override fun onDiscoveryTimedOut() = Unit
            override fun onError(message: String) = Unit
            override fun onSharedDeviceProfileReceived(profile: DeviceAudioProfile) {
                received.set(profile)
            }
        }

        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_CALIBRATION_PROFILE,
                seq = 21L,
                senderTsMs = 300L,
                payload = JSONObject()
                    .put("device_model", Build.MODEL)
                    .put("output_type", DetailedOutputType.BLUETOOTH_A2DP.name)
                    .put("offset_ms", -62)
                    .put("fine_tune_ms", -2)
                    .put("confidence", 8.5)
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val got = received.get()
        assertNotNull(got)
        assertEquals(DetailedOutputType.BLUETOOTH_A2DP, got!!.outputType)
        assertEquals(-64, got.effectiveOffsetMs)

        app.meshManager.listener = null
        app.meshManager.stopSession(broadcastEnd = false)
    }
}
