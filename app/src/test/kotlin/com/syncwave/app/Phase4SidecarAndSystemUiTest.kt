package com.syncwave.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.materialswitch.MaterialSwitch
import com.syncwave.app.mesh.HttpAudioSidecarServer
import com.syncwave.app.service.SyncWaveTileService
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.widget.SyncWaveWidgetProvider
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase4SidecarAndSystemUiTest {

    @Test
    fun `HttpAudioSidecarServer serves HTML5 player, 48kHz WAV header, and live PCM frames over loopback`() {
        val server = HttpAudioSidecarServer(requestedPort = 0)
        server.roomCode = "4092"
        server.sourceLabel = "YouTube Live"
        assertTrue(server.start())
        val port = server.boundPort
        assertTrue(port > 0)

        try {
            // 1. HTML landing page shows Room code, source label & unencrypted warning
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val html = sock.getInputStream().bufferedReader().readText()
                assertTrue(html.contains("200 OK"))
                assertTrue(html.contains("ROOM-4092"))
                assertTrue(html.contains("YouTube Live"))
                assertTrue(html.contains("Unencrypted LAN stream"))
                assertTrue(html.contains("/stream.wav"))
            }

            // 2. Unknown route returns 404
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write("GET /unknown HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val resp = sock.getInputStream().bufferedReader().readText()
                assertTrue(resp.contains("404 Not Found"))
            }

            // 3. /stream.wav delivers HTTP headers + valid 44-byte WAV header + pushed PCM payload
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 4000
                sock.getOutputStream().write("GET /stream.wav HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val input = sock.getInputStream()

                // Read HTTP headers byte-by-byte cleanly up to \r\n\r\n without buffered over-read
                val hdrBuf = StringBuilder()
                while (!hdrBuf.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    assertTrue(b >= 0)
                    hdrBuf.append(b.toChar())
                }
                val hdrStr = hdrBuf.toString()
                assertTrue(hdrStr.contains("200 OK"))
                assertTrue(hdrStr.contains("audio/wav"))

                val wavHdr = ByteArray(44)
                var readTotal = 0
                while (readTotal < 44) {
                    val r = input.read(wavHdr, readTotal, 44 - readTotal)
                    assertTrue(r > 0)
                    readTotal += r
                }
                assertEquals("RIFF", String(wavHdr, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(wavHdr, 8, 4, Charsets.US_ASCII))
                val bb = ByteBuffer.wrap(wavHdr).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals(2.toShort(), bb.getShort(22))
                assertEquals(48_000, bb.getInt(24))
                assertEquals(16.toShort(), bb.getShort(34))

                // Push distinctive PCM frame and verify client receives it verbatim
                val marker = ByteArray(128) { idx -> (idx + 17).toByte() }
                // Wait briefly until ClientSession registers in clients list
                var waited = 0
                while (server.clientCount == 0 && waited < 40) {
                    Thread.sleep(25)
                    waited++
                }
                assertTrue(server.clientCount >= 1)
                server.pushPcmFrame(marker, marker.size)

                val rx = ByteArray(marker.size)
                var got = 0
                while (got < marker.size) {
                    val r = input.read(rx, got, marker.size - got)
                    assertTrue(r > 0)
                    got += r
                }
                assertEquals(marker.toList(), rx.toList())
            }
        } finally {
            server.stop()
            assertFalse(server.isRunning)
        }
    }

    @Test
    fun `Manifest declares Quick Settings tile and Home widget, and Widget RemoteViews bind idle state`() {
        val ctx = RuntimeEnvironment.getApplication()
        val pm = ctx.packageManager
        val tileInfo = pm.getServiceInfo(ComponentName(ctx, SyncWaveTileService::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tileInfo.permission)

        val receivers = pm.getPackageInfo(ctx.packageName, PackageManager.GET_RECEIVERS).receivers.orEmpty()
        assertTrue(receivers.any { it.name == SyncWaveWidgetProvider::class.java.name })

        val rv = SyncWaveWidgetProvider.buildRemoteViews(ctx)
        val inflated = rv.apply(ctx, android.widget.FrameLayout(ctx))
        val title = inflated.findViewById<TextView>(R.id.tvWidgetTitle)
        val stopBtn = inflated.findViewById<View>(R.id.btnWidgetStop)
        assertEquals("SyncWave", title.text.toString())
        assertEquals(View.GONE, stopBtn.visibility)
    }

    @Test
    fun `TeamFragment exposes Browser Audio Stream sidecar toggle for Host`() {
        val ctx = RuntimeEnvironment.getApplication()
        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity.openSavedRoom("4092", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val sidecarSwitch = activity.findViewById<MaterialSwitch>(R.id.switchHttpSidecar)
        val urlText = activity.findViewById<TextView>(R.id.tvHttpSidecarUrl)
        assertEquals(View.VISIBLE, sidecarSwitch.visibility)
        assertFalse(sidecarSwitch.isChecked)
        assertEquals(View.GONE, urlText.visibility)
    }
}
