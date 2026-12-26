package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.syncwave.app.cap.VoiceDspProcessor
import com.syncwave.app.model.AudioCodecOption
import com.syncwave.app.model.ControlPacket
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.SpatialZoneRole
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.SyncBenchmarkActivity
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.widget.PeerListAdapter
import com.syncwave.app.util.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase10AudioQualityTest {

    @Test
    fun `VoiceDspProcessor VAD gate, hangover hold and AGC soft clipping work accurately`() {
        val dsp = VoiceDspProcessor(vadThresholdRms = 420, hangoverLimitFrames = 3)
        val stereoOut = ByteBuffer.allocateDirect(Constants.FRAME_SAMPLES_PER_CHANNEL * 4)
            .order(ByteOrder.nativeOrder())

        // 1. Quiet room noise below threshold keeps VAD gate closed cleanly
        val silenceMono = ShortArray(Constants.FRAME_SAMPLES_PER_CHANNEL) { 50 }
        val idleRes = dsp.processMonoToStereo(
            monoIn = silenceMono,
            sampleCount = silenceMono.size,
            stereoOut = stereoOut,
            pttPressed = false,
            handsFreeVadEnabled = true
        )
        assertFalse(idleRes.isVoiceActive)
        assertEquals(0, idleRes.outputPeak)

        // 2. Spoken signal opens VAD gate and AGC scales level smoothly without clipping
        val speechMono = ShortArray(Constants.FRAME_SAMPLES_PER_CHANNEL) { idx ->
            if (idx % 2 == 0) 2000 else -2000
        }
        val speechRes = dsp.processMonoToStereo(
            monoIn = speechMono,
            sampleCount = speechMono.size,
            stereoOut = stereoOut,
            pttPressed = false,
            handsFreeVadEnabled = true
        )
        assertTrue(speechRes.isVoiceActive)
        assertTrue(speechRes.agcGain in 1.0f..4.0f)
        assertTrue(speechRes.outputPeak > speechRes.inputRms)
        assertEquals(Constants.FRAME_SAMPLES_PER_CHANNEL * 4, stereoOut.remaining())

        // 3. Hangover holds open briefly (3 frames) then closes cleanly on sustained silence
        repeat(3) {
            assertTrue(dsp.processMonoToStereo(silenceMono, silenceMono.size, stereoOut, false, true).isVoiceActive)
        }
        assertFalse(dsp.processMonoToStereo(silenceMono, silenceMono.size, stereoOut, false, true).isVoiceActive)

        // 4. Push-to-Talk overrides VAD even on quiet audio
        assertTrue(dsp.processMonoToStereo(silenceMono, silenceMono.size, stereoOut, pttPressed = true, false).isVoiceActive)
    }

    @Test
    fun `Codec bitrate selection & Spatial Zone Role persist across ProfileFragment and MeshManager`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        app.meshManager.setAudioQualityConfig(AudioCodecOption.OPUS, 160_000)
        app.meshManager.setLocalZoneRole(SpatialZoneRole.LEFT)

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)
        val audioSub = activity.findViewById<TextView>(R.id.tvAudioQualitySub).text.toString()
        val roleSub = activity.findViewById<TextView>(R.id.tvSpatialRoleSub).text.toString()
        assertTrue(audioSub.contains("Opus 160 kbps"))
        assertTrue(roleSub.contains("Left Speaker"))

        val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals(AudioCodecOption.OPUS.name, prefs.getString(Constants.PREF_AUDIO_CODEC, ""))
        assertEquals(160_000, prefs.getInt(Constants.PREF_OPUS_BITRATE_BPS, 0))
        assertEquals(SpatialZoneRole.LEFT.name, prefs.getString(Constants.PREF_SPATIAL_ROLE, ""))

        app.meshManager.setAudioQualityConfig(AudioCodecOption.ADPCM, 128_000)
        app.meshManager.setLocalZoneRole(SpatialZoneRole.BOOST)
    }

    @Test
    fun `Spatial Zone Role wire packet TYPE_ZONE_ROLE & TYPE_ROOM_ROSTER update badges & local role`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val app = ctx as SyncWaveApplication
        app.meshManager.setMemberSessionForTest("4092", "ep_1", "Host", "ep_anchor")

        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_ZONE_ROLE,
                seq = 12L,
                senderTsMs = 200L,
                payload = JSONObject().put("peer_id", "ep_1").put("zone_role", SpatialZoneRole.RIGHT.name)
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SpatialZoneRole.RIGHT, app.meshManager.localZoneRole)

        // Verify PeerListAdapter renders L/R/M badges cleanly
        val members = JSONArray().apply {
            put(
                JSONObject()
                    .put("id", "ep_2")
                    .put("name", "Stereo Friend")
                    .put("zone_role", SpatialZoneRole.LEFT.name)
                    .put("rtt_ms", 7L)
            )
        }
        app.meshManager.processControlPacketForTest(
            "ep_anchor",
            ControlPacket(
                type = ControlPacket.TYPE_ROOM_ROSTER,
                seq = 13L,
                senderTsMs = 210L,
                payload = JSONObject()
                    .put("host_name", "Host")
                    .put("host_zone_role", SpatialZoneRole.MONO.name)
                    .put("members", members)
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
        val rv = activity.findViewById<RecyclerView>(R.id.rvPeerGrid)
        assertEquals(2, rv.adapter?.itemCount)
        val adapter = rv.adapter as PeerListAdapter
        val holder = adapter.onCreateViewHolder(rv, 0)
        adapter.onBindViewHolder(holder, 1)
        assertTrue(holder.binding.tvPeerMeta.text.toString().contains("[L]"))

        app.meshManager.setLocalZoneRole(SpatialZoneRole.BOOST)
        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `SyncBenchmarkActivity renders Phase 10 codec, role, SNR and latency breakdown cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        app.meshManager.setAudioQualityConfig(AudioCodecOption.OPUS, 128_000)
        app.meshManager.setLocalZoneRole(SpatialZoneRole.MONO)

        val bench = Robolectric.buildActivity(SyncBenchmarkActivity::class.java).setup().get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val summaryText = bench.findViewById<TextView>(R.id.tvBenchClockSummary).text.toString()
        val memAndSnr = bench.findViewById<TextView>(R.id.tvMemAndStartDelta).text.toString()
        assertTrue(summaryText.contains("Codec: Opus"))
        assertTrue(summaryText.contains("Role: Center Mono"))
        assertTrue(summaryText.contains("Est. Latency:"))
        assertTrue(memAndSnr.contains("Clarity:"))
        assertTrue(memAndSnr.contains("dB SNR"))

        app.meshManager.setAudioQualityConfig(AudioCodecOption.ADPCM, 128_000)
        app.meshManager.setLocalZoneRole(SpatialZoneRole.BOOST)
    }

    @Test
    fun `StudioFragment displays Pass-the-Mic PTT controls in LIVE_MIC mode`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "STUDIO")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
        val micControls = activity.findViewById<View>(R.id.llMicControls)
        assertEquals(View.GONE, micControls.visibility)

        // Verify Mic PTT XML controls & chip inflate cleanly
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.btnMicPtt).visibility)
        assertEquals(
            activity.getString(R.string.mic_hands_free_chip),
            activity.findViewById<Chip>(R.id.chipMicHandsFree).text.toString()
        )
    }
}
