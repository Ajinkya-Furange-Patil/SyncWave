package com.syncwave.app.mesh

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.syncwave.app.util.Constants
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Encodes, parses, and renders SyncWave Room QR payloads:
 * `SW2|<4-digit-roomCode>|<lanIpsCsv>|<p2pSsid>|<p2pPassphrase>`
 */
object RoomQrCodec {

    data class RoomQrPayload(
        val roomCode: String,
        val lanIps: List<String>,
        val p2pSsid: String,
        val p2pPassphrase: String
    )

    fun encode(
        roomCode: String,
        lanIps: List<String>,
        p2pSsid: String = "",
        p2pPassphrase: String = ""
    ): String {
        val cleanIps = lanIps.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
        return "${Constants.QR_PREFIX}$roomCode|$cleanIps|${p2pSsid.replace("|", "")}|${p2pPassphrase.replace("|", "")}"
    }

    fun parse(raw: String?): RoomQrPayload? {
        val trimmed = raw?.trim().orEmpty()
        if (Constants.TEAM_CODE_REGEX.matches(trimmed)) {
            return RoomQrPayload(trimmed, emptyList(), "", "")
        }
        if (!trimmed.startsWith(Constants.QR_PREFIX)) return null
        val parts = trimmed.split("|", limit = 5)
        if (parts.size < 2) return null
        val code = parts[1].trim()
        if (!Constants.TEAM_CODE_REGEX.matches(code)) return null
        val ips = parts.getOrNull(2).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val ssid = parts.getOrNull(3).orEmpty().trim()
        val pass = parts.getOrNull(4).orEmpty().trim()
        return RoomQrPayload(code, ips, ssid, pass)
    }

    fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        }
        return result.distinct()
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            val darkInk = Color.parseColor("#1F1F1F")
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
