package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.syncwave.app.mesh.ApkShareManager
import com.syncwave.app.mesh.HttpAudioSidecarServer
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.SplashActivity
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import com.syncwave.app.util.ReferralManager
import java.io.File
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase12OfflineViralityTest {

    private fun createDummyApkZip(dest: File, abis: List<String>, payloadSeed: Int = 11): File {
        dest.parentFile?.mkdirs()
        ZipOutputStream(dest.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest-$payloadSeed".toByteArray())
            zos.closeEntry()
            abis.forEach { abi ->
                zos.putNextEntry(ZipEntry("lib/$abi/libsyncwave_core.so"))
                val fakeElf = ByteArray(1024) { idx -> ((idx * 17 + payloadSeed) and 0xFF).toByte() }
                zos.write(fakeElf)
                zos.closeEntry()
            }
        }
        return dest
    }

    @Test
    fun `ApkShareManager resolves ABI-specific vs universal APKs with SHA-256 verification`() {
        val ctx = RuntimeEnvironment.getApplication()
        val cacheDir = File(ctx.filesDir, ApkShareManager.LOCAL_APK_CACHE_DIR).apply {
            deleteRecursively()
            mkdirs()
        }
        val arm32Apk = createDummyApkZip(File(cacheDir, "syncwave-armeabi-v7a.apk"), listOf("armeabi-v7a"), 23)
        val universalApk = createDummyApkZip(
            File(cacheDir, "syncwave-universal.apk"),
            listOf("arm64-v8a", "armeabi-v7a", "x86_64"),
            41
        )

        assertEquals(setOf("armeabi-v7a"), ApkShareManager.inspectApkAbis(arm32Apk))
        assertEquals(setOf("arm64-v8a", "armeabi-v7a", "x86_64"), ApkShareManager.inspectApkAbis(universalApk))

        val pickedArm32 = ApkShareManager.resolveApkCandidate(
            ctx,
            userAgent = "Mozilla/5.0 (Linux; Android 11; armv7l) AppleWebKit/537.36"
        )
        assertNotNull(pickedArm32)
        assertEquals("armeabi-v7a", pickedArm32!!.abiLabel)
        assertEquals(HashUtils.sha256Hex(arm32Apk), pickedArm32.sha256)

        val pickedArm64 = ApkShareManager.resolveApkCandidate(
            ctx,
            userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8; aarch64)"
        )
        assertNotNull(pickedArm64)
        assertTrue(pickedArm64!!.isUniversal)
        assertEquals(HashUtils.sha256Hex(universalApk), pickedArm64.sha256)

        cacheDir.deleteRecursively()
    }

    @Test
    fun `HttpAudioSidecarServer serves offline get invite page, APK binary with SHA-256 and Range, and blocks stream when invite-only`() {
        val ctx = RuntimeEnvironment.getApplication()
        val sampleApk = createDummyApkZip(
            File(ctx.cacheDir, "phase12_test_universal.apk"),
            listOf("arm64-v8a", "armeabi-v7a"),
            77
        )
        val expectedBytes = sampleApk.readBytes()
        val expectedSha = HashUtils.sha256Hex(sampleApk)
        val events = CopyOnWriteArrayList<HttpAudioSidecarServer.ApkDownloadProgress>()

        val server = HttpAudioSidecarServer(requestedPort = 0).apply {
            roomCode = "4092"
            hostJoinIp = "192.168.43.1"
            audioStreamEnabled = false
            apkShareEnabled = true
            apkProvider = { _, _ -> ApkShareManager.resolveApkFromFile(sampleApk, "TEST_UNIVERSAL") }
            onApkDownloadProgress = { prog -> events.add(prog) }
        }
        assertTrue(server.start())
        val port = server.boundPort

        try {
            // 1. Invite-only mode refuses /stream.wav so audio never leaks
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write("GET /stream.wav HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val resp = sock.getInputStream().bufferedReader().readText()
                assertTrue(resp.contains("403 Forbidden"))
            }

            // 2. /get?src=qr embeds src=qr into the APK link so only QR-initiated downloads count as QR shares
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write(
                    "GET /get?src=qr HTTP/1.1\r\nHost: localhost\r\nUser-Agent: Android aarch64\r\n\r\n".toByteArray()
                )
                val html = sock.getInputStream().bufferedReader().readText()
                assertTrue(html.contains("200 OK"))
                assertTrue(html.contains("ROOM-4092"))
                assertTrue(html.contains("Download SyncWave APK"))
                assertTrue(html.contains("/get/apk?abi=arm64-v8a&amp;src=qr") || html.contains("/get/apk?src=qr") || html.contains("src=qr"))
                assertTrue(html.contains("Downloaded? Open SyncWave"))
                assertTrue(html.contains("syncwave://join?code=4092&amp;host=192.168.43.1&amp;port=45455&amp;ref=qr_invite"))
                assertTrue(html.contains(expectedSha))
                assertTrue(html.contains(Constants.GITHUB_LATEST_RELEASE_URL))
            }

            // 3. /get/sha256 returns exact checksum JSON
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write("GET /get/sha256 HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val raw = sock.getInputStream().bufferedReader().readText()
                val jsonBody = raw.substringAfter("\r\n\r\n")
                val obj = JSONObject(jsonBody)
                assertEquals(expectedSha, obj.getString("sha256"))
                assertEquals(expectedBytes.size.toLong(), obj.getLong("size_bytes"))
            }

            // 4. Mid-file Range probe does NOT increment completedDownloads or qrDownloadsCompleted
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write(
                    "GET /get/apk?src=qr HTTP/1.1\r\nHost: localhost\r\nRange: bytes=4-19\r\n\r\n".toByteArray()
                )
                val input = sock.getInputStream()
                val hdr = StringBuilder()
                while (!hdr.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    assertTrue(b >= 0)
                    hdr.append(b.toChar())
                }
                val hdrStr = hdr.toString()
                assertTrue(hdrStr.contains("206 Partial Content"))
                assertTrue(hdrStr.contains("Content-Range: bytes 4-19/${expectedBytes.size}"))
                val slice = input.readBytes()
                assertArrayEquals(expectedBytes.copyOfRange(4, 20), slice)
            }
            assertEquals(0, server.snapshotDownloadProgress().completedDownloads)
            assertEquals(0, server.snapshotDownloadProgress().qrDownloadsCompleted)

            // 5. Full non-QR web download increments completedDownloads but NOT qrDownloadsCompleted
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 4000
                sock.getOutputStream().write("GET /get/apk?src=web HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val input = sock.getInputStream()
                val hdr = StringBuilder()
                while (!hdr.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    assertTrue(b >= 0)
                    hdr.append(b.toChar())
                }
                val body = input.readBytes()
                assertArrayEquals(expectedBytes, body)
            }
            assertEquals(1, server.snapshotDownloadProgress().completedDownloads)
            assertEquals(0, server.snapshotDownloadProgress().qrDownloadsCompleted)

            // 6. Full QR download (/get/apk?src=qr) streams valid binary and increments qrDownloadsCompleted
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 4000
                sock.getOutputStream().write("GET /get/apk?src=qr HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val input = sock.getInputStream()
                val hdr = StringBuilder()
                while (!hdr.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    assertTrue(b >= 0)
                    hdr.append(b.toChar())
                }
                val hdrStr = hdr.toString()
                assertTrue(hdrStr.contains("200 OK"))
                assertTrue(hdrStr.contains("application/vnd.android.package-archive"))
                assertTrue(hdrStr.contains("X-SyncWave-Sha256: $expectedSha"))

                val body = input.readBytes()
                assertArrayEquals(expectedBytes, body)
            }
            assertTrue(events.any { it.completedDownloads == 2 && it.qrDownloadsCompleted == 1 && it.percent == 100 })

            // 7. /get/status.json reflects completed & verified QR transfers
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3000
                sock.getOutputStream().write("GET /get/status.json HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                val jsonBody = sock.getInputStream().bufferedReader().readText().substringAfter("\r\n\r\n")
                val statusObj = JSONObject(jsonBody)
                assertEquals(2, statusObj.getInt("completed"))
                assertEquals(1, statusObj.getInt("qr_completed"))
            }
        } finally {
            server.stop()
            sampleApk.delete()
        }
    }

    @Test
    fun `RoomQrCodec invite URL, distinct coral QR bitmap and syncwave join deep-link round-trip cleanly`() {
        val inviteUrl = RoomQrCodec.encodeInviteUrl("192.168.43.1")
        assertEquals("http://192.168.43.1:45457/get", inviteUrl)

        val deepLink = RoomQrCodec.encodeJoinDeepLink("5128", "192.168.43.1")
        val parsed = RoomQrCodec.parseJoinDeepLink(Uri.parse(deepLink))
        assertNotNull(parsed)
        assertEquals("5128", parsed!!.roomCode)
        assertEquals("192.168.43.1", parsed.hostIp)
        assertEquals(Constants.TCP_CONTROL_PORT, parsed.port)
        assertEquals("qr_invite", parsed.ref)

        val roomQr = RoomQrCodec.generateQrBitmap("SW3|5128|192.168.43.1|||", 64)
        val inviteQr = RoomQrCodec.generateInviteQrBitmap(inviteUrl, 64)
        assertNotNull(roomQr)
        assertNotNull(inviteQr)
        val roomPx = IntArray(64 * 64)
        val invitePx = IntArray(64 * 64)
        roomQr!!.getPixels(roomPx, 0, 64, 0, 0, 64, 64)
        inviteQr!!.getPixels(invitePx, 0, 64, 0, 0, 64, 64)
        assertNotEquals(roomPx.toList(), invitePx.toList())
    }

    @Test
    fun `Deep link marks privacy-safe invite flag, Host Room renders Invite button & celebration counter updates`() {
        val ctx = RuntimeEnvironment.getApplication()
        val app = ctx as SyncWaveApplication
        val prefs = ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val wifiMgr = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiMgr.isWifiEnabled = true

        // Launching SplashActivity via syncwave://join sets local privacy-safe via-invite flag
        val deepIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("syncwave://join?code=5128&host=192.168.43.1&ref=qr_invite")
        )
        Robolectric.buildActivity(SplashActivity::class.java, deepIntent).setup()
        assertTrue(prefs.getBoolean(Constants.PREF_JOINED_VIA_INVITE, false))

        // Host room shows Invite Friend button and celebrates invite-assisted joins
        val shellController = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = shellController.get()
        assertTrue(activity.openSavedRoom("5128", "HOST"))
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val btnInvite = activity.findViewById<MaterialButton>(R.id.btnInviteFriends)
        val tvBadge = activity.findViewById<TextView>(R.id.tvInviteBadge)
        assertEquals(View.VISIBLE, btnInvite.visibility)
        assertEquals(View.GONE, tvBadge.visibility)

        app.meshManager.recordInviteJoinForTest("Priya")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, app.meshManager.friendsJoinedViaInvite)
        assertTrue(app.meshManager.totalFriendsJoinedViaInvite() >= 1)
        assertEquals(View.VISIBLE, tvBadge.visibility)
        assertTrue(tvBadge.text.toString().contains("Priya"))

        app.meshManager.listener = null
        app.meshManager.stopSession(broadcastEnd = false)
    }

    @Test
    fun `Verified two-way referral awards +10 points to both Referrer and Receiver with attribution and duplicate protection`() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        val hostId = "SW-HOST01"
        val friendId = "SW-FRND01"
        val token = ReferralManager.issueInviteToken(ctx)

        // 1. Website & QR invite links round-trip referrer identity + token cleanly
        val qrUrl = RoomQrCodec.encodeQrInviteUrl(
            hostIp = "192.168.43.1",
            referrerId = hostId,
            referrerName = "Ajinkya",
            referralToken = token
        )
        assertTrue(qrUrl.contains("src=qr"))
        assertTrue(qrUrl.contains("ref=$hostId"))
        assertTrue(qrUrl.contains("rtok=$token"))

        val siteUrl = RoomQrCodec.encodeWebsiteInviteUrl(
            roomCode = "5128",
            referrerId = hostId,
            referrerName = "Ajinkya",
            referralToken = token
        )
        assertTrue(siteUrl.startsWith(Constants.DOWNLOAD_WEBSITE_URL))
        assertTrue(siteUrl.contains("ref=$hostId"))

        val deepLink = RoomQrCodec.encodeJoinDeepLink(
            roomCode = "5128",
            hostIp = "192.168.43.1",
            referrerId = hostId,
            referrerName = "Ajinkya",
            referralToken = token
        )
        val parsed = RoomQrCodec.parseJoinDeepLink(Uri.parse(deepLink))
        assertNotNull(parsed)
        assertEquals(hostId, parsed!!.referrerId)
        assertEquals("Ajinkya", parsed.referrerName)
        assertEquals(token, parsed.referralToken)

        // 2. Host verifies referral -> self-referral or wrong referrer/token blocked; valid referral gives +10 pts
        val selfAttempt = ReferralManager.verifyAndCreditReferrer(
            context = ctx,
            hostId = hostId,
            receiverId = hostId,
            receiverName = "Self",
            claimedReferrerId = hostId,
            inviteToken = token,
            roomCode = "5128"
        )
        assertFalse(selfAttempt.verified)
        assertEquals(0, ReferralManager.getPoints(ctx))

        val badToken = ReferralManager.verifyAndCreditReferrer(
            context = ctx,
            hostId = hostId,
            receiverId = friendId,
            receiverName = "Nitesh",
            claimedReferrerId = hostId,
            inviteToken = "FAKE9999",
            roomCode = "5128"
        )
        assertFalse(badToken.verified)

        val hostCredit = ReferralManager.verifyAndCreditReferrer(
            context = ctx,
            hostId = hostId,
            receiverId = friendId,
            receiverName = "Nitesh",
            claimedReferrerId = hostId,
            inviteToken = token,
            roomCode = "5128"
        )
        assertTrue(hostCredit.verified)
        assertTrue(hostCredit.newlyCredited)
        assertEquals(10, hostCredit.pointsAwarded)
        assertEquals(10, ReferralManager.getPoints(ctx))
        assertEquals(friendId, ReferralManager.getReferredFriends(ctx).first().peerId)
        assertEquals("Nitesh", ReferralManager.getReferredFriends(ctx).first().peerName)

        // Duplicate connection by same receiver does NOT double-credit Host
        val dupCredit = ReferralManager.verifyAndCreditReferrer(
            context = ctx,
            hostId = hostId,
            receiverId = friendId,
            receiverName = "Nitesh",
            claimedReferrerId = hostId,
            inviteToken = token,
            roomCode = "5128"
        )
        assertFalse(dupCredit.newlyCredited)
        assertEquals(10, ReferralManager.getPoints(ctx))

        // 3. Receiver phone (fresh prefs) claims verified referral from Host -> gets +10 pts & records referrer
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(Constants.PREF_LOCAL_REFERRAL_ID, friendId)
            .commit()

        assertTrue(
            ReferralManager.claimVerifiedReceivedReferral(
                context = ctx,
                referrerId = hostId,
                referrerName = "Ajinkya",
                roomCode = "5128",
                pointsAwarded = 10,
                token = token
            )
        )
        // Second claim attempt blocked cleanly
        assertFalse(
            ReferralManager.claimVerifiedReceivedReferral(
                context = ctx,
                referrerId = "SW-OTHER2",
                referrerName = "SomeoneElse",
                roomCode = "5128",
                pointsAwarded = 10,
                token = token
            )
        )
        assertEquals(10, ReferralManager.getPoints(ctx))
        val verifiedBy = ReferralManager.getVerifiedReferrer(ctx)
        assertNotNull(verifiedBy)
        assertEquals(hostId, verifiedBy!!.peerId)
        assertEquals("Ajinkya", verifiedBy.peerName)

        // Profile UI displays verified points & referrer attribution cleanly
        val profileController = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = profileController.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("10 pts", activity.findViewById<TextView>(R.id.tvReferralPointsBadge).text.toString())
        assertTrue(
            activity.findViewById<TextView>(R.id.tvReferralRewardsSub).text.toString()
                .contains("Ajinkya")
        )

        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
