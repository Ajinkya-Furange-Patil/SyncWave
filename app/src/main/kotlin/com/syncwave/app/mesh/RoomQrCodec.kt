package com.syncwave.app.mesh

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.syncwave.app.util.Constants
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Encodes, parses, and renders TaalMesh Room QR payloads and Offline Invite links:
 * - v3 Room Join: `SW3|<4-digit-roomCode>|<lanIpsCsv>|<hotspotSsid>|<hotspotPassphrase>|<128bitSecretB64>`
 * - v2 Room Join: `SW2|<4-digit-roomCode>|<lanIpsCsv>|<hotspotSsid>|<hotspotPassphrase>`
 * - Invite Friend HTTP: `http://<host-ip>:45457/get`
 * - Post-Install Deep Link: `syncwave://join?code=XXXX&host=<host-ip>&port=45455&ref=qr_invite`
 */
object RoomQrCodec {

    data class InviteJoinLink(
        val roomCode: String,
        val hostIp: String,
        val port: Int,
        val ref: String,
        val referrerId: String = "",
        val referrerName: String = "",
        val referralToken: String = ""
    )

    data class RoomQrPayload(
        val roomCode: String,
        val lanIps: List<String>,
        val p2pSsid: String,
        val p2pPassphrase: String,
        val roomSecret: String = ""
    )

    data class LocalInterfaceIp(
        val ifaceName: String,
        val ip: String,
        val address: Inet4Address,
        val prefixLength: Int,
        val broadcast: InetAddress?,
        val priority: Int
    )

    fun encode(
        roomCode: String,
        lanIps: List<String>,
        p2pSsid: String = "",
        p2pPassphrase: String = "",
        roomSecret: String = ""
    ): String {
        val cleanIps = lanIps.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
        val cleanSsid = p2pSsid.replace("|", "")
        val cleanPass = p2pPassphrase.replace("|", "")
        val cleanSecret = roomSecret.replace("|", "").trim()
        return if (cleanSecret.isNotEmpty()) {
            "${Constants.QR_PREFIX_V3}$roomCode|$cleanIps|$cleanSsid|$cleanPass|$cleanSecret"
        } else {
            "${Constants.QR_PREFIX}$roomCode|$cleanIps|$cleanSsid|$cleanPass"
        }
    }

    fun parse(raw: String?): RoomQrPayload? {
        val trimmed = raw?.trim().orEmpty()
        if (Constants.TEAM_CODE_REGEX.matches(trimmed)) {
            return RoomQrPayload(trimmed, emptyList(), "", "", "")
        }
        val isV3 = trimmed.startsWith(Constants.QR_PREFIX_V3)
        val isV2 = trimmed.startsWith(Constants.QR_PREFIX)
        if (!isV3 && !isV2) return null
        val parts = trimmed.split("|", limit = 6)
        if (parts.size < 2) return null
        val code = parts[1].trim()
        if (!Constants.TEAM_CODE_REGEX.matches(code)) return null
        val ips = parts.getOrNull(2).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val ssid = parts.getOrNull(3).orEmpty().trim()
        val pass = parts.getOrNull(4).orEmpty().trim()
        val secret = if (isV3) parts.getOrNull(5).orEmpty().trim() else ""
        return RoomQrPayload(code, ips, ssid, pass, secret)
    }

    fun isHotspotInterfaceName(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("ap") ||
            n.startsWith("swlan") ||
            n.startsWith("softap") ||
            n.startsWith("sap")
    }

    fun isExcludedInterfaceName(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("rmnet") ||
            n.startsWith("ccmni") ||
            n.startsWith("pdp") ||
            n.startsWith("wwan") ||
            n.startsWith("clat") ||
            n.startsWith("v4-") ||
            n.startsWith("tun") ||
            n.startsWith("tap") ||
            n.startsWith("ppp") ||
            n.startsWith("ipsec") ||
            n.startsWith("wg") ||
            n.startsWith("dummy")
    }

    fun isLocalLanIpv4(addr: Inet4Address): Boolean {
        if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isMulticastAddress) return false
        val b = addr.address
        val first = b[0].toInt() and 0xFF
        val second = b[1].toInt() and 0xFF
        // Exclude Carrier-Grade NAT (100.64.0.0/10) commonly used by mobile cellular links
        if (first == 100 && second in 64..127) return false
        return addr.isSiteLocalAddress
    }

    fun getLocalInterfaceIps(): List<LocalInterfaceIp> {
        val items = mutableListOf<LocalInterfaceIp>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val ifaceName = iface.name.orEmpty()
                if (isExcludedInterfaceName(ifaceName)) continue

                val lower = ifaceName.lowercase()
                val prio = when {
                    isHotspotInterfaceName(lower) -> 0
                    lower.startsWith("wlan") || lower.startsWith("wifi") -> 1
                    lower.startsWith("p2p") -> 2
                    lower.startsWith("eth") || lower.startsWith("rndis") -> 3
                    else -> 4
                }

                iface.interfaceAddresses.forEach { ia ->
                    val v4 = ia.address as? Inet4Address ?: return@forEach
                    if (!isLocalLanIpv4(v4)) return@forEach
                    val host = v4.hostAddress ?: return@forEach
                    val prefix = ia.networkPrefixLength.toInt().coerceIn(8, 30)
                    val bcast = ia.broadcast ?: computeBroadcast(v4, prefix)
                    items.add(LocalInterfaceIp(ifaceName, host, v4, prefix, bcast, prio))
                }
            }
        }
        return items.sortedBy { it.priority }.distinctBy { it.ip }
    }

    fun getLocalIpv4Addresses(): List<String> {
        return getLocalInterfaceIps().map { it.ip }
    }

    private fun computeBroadcast(addr: Inet4Address, prefixLength: Int): InetAddress? {
        val bytes = addr.address
        val mask = if (prefixLength == 0) 0 else (-1 shl (32 - prefixLength))
        val ipInt = ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
        val bcast = ipInt or mask.inv()
        val bBytes = byteArrayOf(
            ((bcast shr 24) and 0xFF).toByte(),
            ((bcast shr 16) and 0xFF).toByte(),
            ((bcast shr 8) and 0xFF).toByte(),
            (bcast and 0xFF).toByte()
        )
        return runCatching { InetAddress.getByAddress(bBytes) }.getOrNull()
    }

    fun encodeInviteUrl(hostIp: String, port: Int = Constants.HTTP_SIDECAR_PORT): String {
        val cleanIp = hostIp.trim()
        return "http://$cleanIp:$port/get"
    }

    fun encodeQrInviteUrl(
        hostIp: String,
        port: Int = Constants.HTTP_SIDECAR_PORT,
        referrerId: String = "",
        referrerName: String = "",
        referralToken: String = ""
    ): String {
        val builder = Uri.Builder()
            .scheme("http")
            .encodedAuthority("${hostIp.trim()}:$port")
            .appendPath("get")
            .appendQueryParameter("src", "qr")
        if (referrerId.isNotBlank()) builder.appendQueryParameter("ref", referrerId.trim())
        if (referrerName.isNotBlank()) builder.appendQueryParameter("rname", referrerName.trim())
        if (referralToken.isNotBlank()) builder.appendQueryParameter("rtok", referralToken.trim())
        return builder.build().toString()
    }

    fun encodeWebsiteInviteUrl(
        roomCode: String = "",
        referrerId: String = "",
        referrerName: String = "",
        referralToken: String = ""
    ): String {
        val builder = Uri.parse(Constants.DOWNLOAD_WEBSITE_URL).buildUpon()
            .appendQueryParameter("src", "qr")
        if (roomCode.isNotBlank()) builder.appendQueryParameter("code", roomCode.trim())
        if (referrerId.isNotBlank()) builder.appendQueryParameter("ref", referrerId.trim())
        if (referrerName.isNotBlank()) builder.appendQueryParameter("rname", referrerName.trim())
        if (referralToken.isNotBlank()) builder.appendQueryParameter("rtok", referralToken.trim())
        return builder.build().toString()
    }

    fun encodeJoinDeepLink(
        roomCode: String,
        hostIp: String = "",
        port: Int = Constants.TCP_CONTROL_PORT,
        ref: String = "qr_invite",
        referrerId: String = "",
        referrerName: String = "",
        referralToken: String = ""
    ): String {
        val builder = Uri.Builder()
            .scheme("syncwave")
            .authority("join")
            .appendQueryParameter("code", roomCode.trim())
        if (hostIp.isNotBlank()) {
            builder.appendQueryParameter("host", hostIp.trim())
            builder.appendQueryParameter("port", port.toString())
        }
        if (ref.isNotBlank()) {
            builder.appendQueryParameter("ref", ref.trim())
        }
        if (referrerId.isNotBlank()) {
            builder.appendQueryParameter("ref_id", referrerId.trim())
        }
        if (referrerName.isNotBlank()) {
            builder.appendQueryParameter("ref_name", referrerName.trim())
        }
        if (referralToken.isNotBlank()) {
            builder.appendQueryParameter("ref_tok", referralToken.trim())
        }
        return builder.build().toString()
    }

    fun parseJoinDeepLink(uri: Uri?): InviteJoinLink? {
        if (uri == null || (uri.scheme != "syncwave" && uri.scheme != "taalmesh") || uri.host != "join") return null
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        if (!Constants.TEAM_CODE_REGEX.matches(code)) return null
        val host = uri.getQueryParameter("host")?.trim().orEmpty()
        val port = uri.getQueryParameter("port")?.toIntOrNull() ?: Constants.TCP_CONTROL_PORT
        val ref = uri.getQueryParameter("ref")?.trim().orEmpty()
        val refId = uri.getQueryParameter("ref_id")?.trim().orEmpty()
        val refName = uri.getQueryParameter("ref_name")?.trim().orEmpty()
        val refTok = uri.getQueryParameter("ref_tok")?.trim().orEmpty()
        return InviteJoinLink(
            roomCode = code,
            hostIp = host,
            port = port,
            ref = ref,
            referrerId = refId,
            referrerName = refName,
            referralToken = refTok
        )
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 512): Bitmap? {
        return renderQrBitmap(payload, sizePx, Color.parseColor("#1F1F1F"))
    }

    fun generateInviteQrBitmap(inviteUrl: String, sizePx: Int = 512): Bitmap? {
        return renderQrBitmap(inviteUrl, sizePx, Color.parseColor("#D94836"))
    }

    private fun renderQrBitmap(payload: String, sizePx: Int, darkInk: Int): Bitmap? {
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            val bg = Color.parseColor("#FFFFFF")
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) darkInk else bg
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
    }
}
