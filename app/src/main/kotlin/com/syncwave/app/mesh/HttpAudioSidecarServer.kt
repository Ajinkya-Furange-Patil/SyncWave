package com.syncwave.app.mesh

import com.syncwave.app.util.Constants
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Opt-in unencrypted HTTP LAN Audio Sidecar (:45457).
 * Allows any laptop, TV, or mobile browser on the same Wi-Fi/Hotspot to listen to Host live
 * capture audio over HTML5 <audio src="/stream.wav"> (48 kHz 16-bit Stereo PCM).
 * Intentionally plain HTTP because browsers cannot trust ephemeral local self-signed certs
 * without prompts; users must explicitly enable it and accept the LAN visibility trade-off.
 */
class HttpAudioSidecarServer(
    private val requestedPort: Int = Constants.HTTP_SIDECAR_PORT
) {
    data class ApkDownloadProgress(
        val activeDownloads: Int,
        val completedDownloads: Int,
        val bytesSent: Long,
        val totalBytes: Long,
        val percent: Int,
        val abiLabel: String,
        val remoteHost: String,
        val qrDownloadsCompleted: Int = 0
    )

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val userAgent: String,
        val rangeHeader: String
    )

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()
    private val apkDownloadsActive = AtomicInteger(0)
    private val apkDownloadsCompleted = AtomicInteger(0)
    private val qrDownloadsCompleted = AtomicInteger(0)
    private val recentCompletedTransfers = ConcurrentHashMap<String, Long>()
    private val apkBytesServed = AtomicLong(0L)
    private val apkLastTotalBytes = AtomicLong(0L)
    private val apkLastPercent = AtomicInteger(0)
    @Volatile
    private var apkLastAbiLabel: String = ""

    @Volatile
    var roomCode: String = ""

    @Volatile
    var sourceLabel: String = "System Audio"

    @Volatile
    var hostJoinIp: String = ""

    @Volatile
    var referrerId: String = ""

    @Volatile
    var referrerName: String = ""

    @Volatile
    var referralToken: String = ""

    @Volatile
    var audioStreamEnabled: Boolean = true

    @Volatile
    var apkShareEnabled: Boolean = true

    @Volatile
    var apkProvider: ((abiHint: String?, userAgent: String?) -> ApkShareManager.ApkCandidate?)? = null

    @Volatile
    var onApkDownloadProgress: ((ApkDownloadProgress) -> Unit)? = null

    var boundPort: Int = 0
        private set

    val isRunning: Boolean
        get() = running.get()

    val clientCount: Int
        get() = clients.size

    private class ClientSession(
        val socket: Socket,
        val queue: ArrayBlockingQueue<ByteArray> = ArrayBlockingQueue(25)
    )

    @Synchronized
    fun start(): Boolean {
        if (running.get()) return true
        return try {
            val srv = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", requestedPort))
            }
            serverSocket = srv
            boundPort = srv.localPort
            if (clientExecutor == null || clientExecutor?.isShutdown == true) {
                clientExecutor = Executors.newCachedThreadPool()
            }
            val exec = clientExecutor!!
            running.set(true)
            acceptThread = Thread({
                while (running.get()) {
                    val sock = try {
                        srv.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (_: IOException) {
                        break
                    }
                    if (!running.get()) {
                        runCatching { sock.close() }
                        break
                    }
                    if (clients.size >= MAX_BROWSER_CLIENTS) {
                        exec.execute { sendBusyAndClose(sock) }
                    } else {
                        exec.execute { handleClient(sock) }
                    }
                }
            }, "SyncWaveHttpSidecarAccept").apply {
                isDaemon = true
                start()
            }
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = 0
        clients.forEach { session ->
            runCatching { session.socket.close() }
        }
        clients.clear()
        acceptThread?.interrupt()
        acceptThread = null
        clientExecutor?.shutdownNow()
        clientExecutor = null
    }

    fun pushPcmFrame(pcmBytes: ByteArray, length: Int) {
        if (!running.get() || clients.isEmpty() || length <= 0) return
        val copy = pcmBytes.copyOf(length)
        clients.forEach { client ->
            if (!client.queue.offer(copy)) {
                // Bounded 500 ms queue: drop oldest chunk if browser stalls
                client.queue.poll()
                client.queue.offer(copy)
            }
        }
    }

    fun snapshotDownloadProgress(): ApkDownloadProgress {
        return ApkDownloadProgress(
            activeDownloads = apkDownloadsActive.get(),
            completedDownloads = apkDownloadsCompleted.get(),
            bytesSent = apkBytesServed.get(),
            totalBytes = apkLastTotalBytes.get(),
            percent = apkLastPercent.get(),
            abiLabel = apkLastAbiLabel,
            remoteHost = "",
            qrDownloadsCompleted = qrDownloadsCompleted.get()
        )
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 6_000
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val out = BufferedOutputStream(socket.getOutputStream(), 16 * 1024)
            val req = readHttpRequest(input)
            val method = req.method

            if (method != "GET" && method != "HEAD") {
                writeTextResponse(out, "405 Method Not Allowed", "text/plain", "Method Not Allowed")
                socket.close()
                return
            }

            when (req.path) {
                "/", "/index.html" -> {
                    if (!audioStreamEnabled) {
                        if (apkShareEnabled) {
                            val html = buildInviteHtmlPage(
                                roomCode = roomCode,
                                hostJoinIp = hostJoinIp,
                                candidate = resolveApk(req),
                                requestedAbi = ApkShareManager.detectRequestedAbi(
                                    req.queryParams["abi"],
                                    req.userAgent
                                ),
                                sourceTag = req.queryParams["src"].orEmpty(),
                                refId = req.queryParams["ref"]?.ifBlank { null } ?: referrerId,
                                refName = req.queryParams["rname"]?.ifBlank { null } ?: referrerName,
                                refToken = req.queryParams["rtok"]?.ifBlank { null } ?: referralToken
                            )
                            writeTextResponse(out, "200 OK", "text/html; charset=utf-8", html)
                        } else {
                            writeTextResponse(out, "403 Forbidden", "text/plain", "Browser Audio Stream is disabled")
                        }
                        socket.close()
                        return
                    }
                    val html = buildHtmlPage(roomCode, sourceLabel)
                    writeTextResponse(out, "200 OK", "text/html; charset=utf-8", html)
                    socket.close()
                }
                "/stream.wav" -> {
                    if (!audioStreamEnabled) {
                        writeTextResponse(out, "403 Forbidden", "text/plain", "Browser Audio Stream is disabled")
                        socket.close()
                        return
                    }
                    if (method == "HEAD") {
                        val hdr = ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: audio/wav\r\n" +
                            "Cache-Control: no-store\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                        out.write(hdr)
                        out.flush()
                        socket.close()
                        return
                    }
                    streamWavToClient(socket, out)
                }
                "/get", "/get/" -> {
                    if (!apkShareEnabled) {
                        writeTextResponse(out, "403 Forbidden", "text/plain", "Offline APK invite server is disabled")
                        socket.close()
                        return
                    }
                    val html = buildInviteHtmlPage(
                        roomCode = roomCode,
                        hostJoinIp = hostJoinIp,
                        candidate = resolveApk(req),
                        requestedAbi = ApkShareManager.detectRequestedAbi(
                            req.queryParams["abi"],
                            req.userAgent
                        ),
                        sourceTag = req.queryParams["src"].orEmpty(),
                        refId = req.queryParams["ref"]?.ifBlank { null } ?: referrerId,
                        refName = req.queryParams["rname"]?.ifBlank { null } ?: referrerName,
                        refToken = req.queryParams["rtok"]?.ifBlank { null } ?: referralToken
                    )
                    writeTextResponse(out, "200 OK", "text/html; charset=utf-8", html)
                    socket.close()
                }
                "/get/sha256" -> {
                    if (!apkShareEnabled) {
                        writeTextResponse(out, "403 Forbidden", "text/plain", "Offline APK invite server is disabled")
                        socket.close()
                        return
                    }
                    val cand = resolveApk(req)
                    if (cand == null) {
                        writeTextResponse(out, "404 Not Found", "application/json", """{"error":"apk_unavailable"}""")
                    } else {
                        val json = JSONObject().apply {
                            put("sha256", cand.sha256)
                            put("abi", cand.abiLabel)
                            put("size_bytes", cand.sizeBytes)
                            put("room_code", roomCode)
                            put("source_kind", cand.sourceKind)
                            put("supported_abis", JSONArray(cand.supportedAbis.toList()))
                        }.toString()
                        writeTextResponse(out, "200 OK", "application/json; charset=utf-8", json)
                    }
                    socket.close()
                }
                "/get/status.json" -> {
                    val snap = snapshotDownloadProgress()
                    val json = JSONObject().apply {
                        put("active", snap.activeDownloads)
                        put("completed", snap.completedDownloads)
                        put("qr_completed", snap.qrDownloadsCompleted)
                        put("bytes_sent", snap.bytesSent)
                        put("total_bytes", snap.totalBytes)
                        put("percent", snap.percent)
                        put("abi", snap.abiLabel)
                    }.toString()
                    writeTextResponse(out, "200 OK", "application/json; charset=utf-8", json)
                    socket.close()
                }
                "/get/apk" -> {
                    if (!apkShareEnabled) {
                        writeTextResponse(out, "403 Forbidden", "text/plain", "Offline APK invite server is disabled")
                        socket.close()
                        return
                    }
                    serveApkToClient(socket, out, req)
                }
                else -> {
                    writeTextResponse(out, "404 Not Found", "text/plain", "Not Found")
                    socket.close()
                }
            }
        } catch (_: Exception) {
            runCatching { socket.close() }
        }
    }

    private fun resolveApk(req: ParsedHttpRequest): ApkShareManager.ApkCandidate? {
        return runCatching {
            apkProvider?.invoke(req.queryParams["abi"], req.userAgent)
        }.getOrNull()
    }

    private fun serveApkToClient(
        socket: Socket,
        out: BufferedOutputStream,
        req: ParsedHttpRequest
    ) {
        val cand = resolveApk(req)
        if (cand == null || !cand.file.isFile || !cand.file.canRead()) {
            writeTextResponse(
                out,
                "503 Service Unavailable",
                "text/plain; charset=utf-8",
                "APK unavailable offline. Try GitHub Releases: ${Constants.GITHUB_LATEST_RELEASE_URL}"
            )
            socket.close()
            return
        }

        val totalLen = cand.sizeBytes
        val safeAbi = cand.abiLabel.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = "SyncWave-$safeAbi.apk"
        var startByte = 0L
        var endByte = (totalLen - 1L).coerceAtLeast(0L)
        var isRange = false

        val rawRange = req.rangeHeader.trim()
        if (rawRange.startsWith("bytes=", ignoreCase = true) && totalLen > 0L) {
            val spec = rawRange.substringAfter("=", "").substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sPart = spec.substring(0, dash).trim().toLongOrNull()
                val ePart = spec.substring(dash + 1).trim().toLongOrNull()
                if (sPart != null && sPart in 0 until totalLen) {
                    startByte = sPart
                    endByte = (ePart ?: (totalLen - 1L)).coerceIn(startByte, totalLen - 1L)
                    isRange = true
                }
            }
        }

        val contentLen = if (totalLen == 0L) 0L else (endByte - startByte + 1L)
        val statusLine = if (isRange) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
        val headerBuilder = StringBuilder().apply {
            append(statusLine).append("\r\n")
            append("Content-Type: application/vnd.android.package-archive\r\n")
            append("Content-Disposition: attachment; filename=\"").append(fileName).append("\"\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: ").append(contentLen).append("\r\n")
            if (isRange) {
                append("Content-Range: bytes ").append(startByte).append("-").append(endByte)
                    .append("/").append(totalLen).append("\r\n")
            }
            append("ETag: \"").append(cand.sha256).append("\"\r\n")
            append("X-SyncWave-Sha256: ").append(cand.sha256).append("\r\n")
            append("X-SyncWave-Abi: ").append(cand.abiLabel).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
        out.flush()

        if (req.method == "HEAD") {
            socket.close()
            return
        }

        val isQrDownload = req.queryParams["src"].equals("qr", ignoreCase = true)
        val reachedFileEnd = !isRange || endByte >= totalLen - 1L
        val remoteHost = socket.inetAddress?.hostAddress.orEmpty()
        apkLastTotalBytes.set(totalLen)
        apkLastAbiLabel = cand.abiLabel
        apkLastPercent.set(0)
        val activeNow = apkDownloadsActive.incrementAndGet()
        notifyApkProgress(
            activeNow,
            apkDownloadsCompleted.get(),
            0L,
            totalLen,
            0,
            cand.abiLabel,
            remoteHost,
            qrDownloadsCompleted.get()
        )

        var sentThisRequest = 0L
        var completedCleanly = false
        try {
            socket.soTimeout = 30_000
            RandomAccessFile(cand.file, "r").use { raf ->
                if (startByte > 0L) raf.seek(startByte)
                val buf = ByteArray(32 * 1024)
                var remaining = contentLen
                var lastReportedPct = -1
                while (running.get() && remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    remaining -= n
                    sentThisRequest += n
                    apkBytesServed.addAndGet(n.toLong())
                    val pct = if (contentLen > 0L) {
                        ((sentThisRequest * 100L) / contentLen).toInt().coerceIn(0, 100)
                    } else 100
                    apkLastPercent.set(pct)
                    if (pct >= lastReportedPct + 5 || pct == 100) {
                        lastReportedPct = pct
                        notifyApkProgress(
                            activeDownloads = apkDownloadsActive.get(),
                            completedDownloads = apkDownloadsCompleted.get(),
                            bytesSent = sentThisRequest,
                            totalBytes = contentLen,
                            percent = pct,
                            abiLabel = cand.abiLabel,
                            remoteHost = remoteHost,
                            qrDownloadsCompleted = qrDownloadsCompleted.get()
                        )
                    }
                }
                out.flush()
                completedCleanly = (remaining == 0L)
            }
        } catch (_: Exception) {
            // Client aborted transfer cleanly
        } finally {
            val activeAfter = apkDownloadsActive.decrementAndGet().coerceAtLeast(0)
            val fullDownloadFinished = completedCleanly && reachedFileEnd
            val dedupKey = "$remoteHost|${cand.sha256}|${if (isQrDownload) "qr" else "web"}"
            val nowMs = System.currentTimeMillis()
            val prevMs = if (fullDownloadFinished) recentCompletedTransfers.get(dedupKey) else null
            val shouldCount = fullDownloadFinished && (!isRange || prevMs == null || (nowMs - prevMs) > 10_000L)
            if (shouldCount) {
                recentCompletedTransfers[dedupKey] = nowMs
            }
            val completedNow = if (shouldCount) {
                apkLastPercent.set(100)
                apkDownloadsCompleted.incrementAndGet()
            } else {
                apkDownloadsCompleted.get()
            }
            val qrCompletedNow = if (shouldCount && isQrDownload) {
                qrDownloadsCompleted.incrementAndGet()
            } else {
                qrDownloadsCompleted.get()
            }
            notifyApkProgress(
                activeDownloads = activeAfter,
                completedDownloads = completedNow,
                bytesSent = sentThisRequest,
                totalBytes = contentLen,
                percent = if (fullDownloadFinished) 100 else apkLastPercent.get(),
                abiLabel = cand.abiLabel,
                remoteHost = remoteHost,
                qrDownloadsCompleted = qrCompletedNow
            )
            runCatching { socket.close() }
        }
    }

    private fun notifyApkProgress(
        activeDownloads: Int,
        completedDownloads: Int,
        bytesSent: Long,
        totalBytes: Long,
        percent: Int,
        abiLabel: String,
        remoteHost: String,
        qrDownloadsCompleted: Int
    ) {
        onApkDownloadProgress?.invoke(
            ApkDownloadProgress(
                activeDownloads = activeDownloads,
                completedDownloads = completedDownloads,
                bytesSent = bytesSent,
                totalBytes = totalBytes,
                percent = percent,
                abiLabel = abiLabel,
                remoteHost = remoteHost,
                qrDownloadsCompleted = qrDownloadsCompleted
            )
        )
    }

    private fun streamWavToClient(socket: Socket, out: BufferedOutputStream) {
        val httpHeaders = (
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: audio/wav\r\n" +
                "Cache-Control: no-store, no-cache\r\n" +
                "Connection: close\r\n\r\n"
            ).toByteArray(Charsets.US_ASCII)
        out.write(httpHeaders)
        out.write(buildStreamingWavHeader())
        out.flush()

        socket.soTimeout = 0
        val session = ClientSession(socket)
        clients.add(session)
        var idleTicks = 0
        val silenceFrame = ByteArray(Constants.FRAME_SAMPLES_PER_CHANNEL * 4)

        try {
            while (running.get() && !socket.isClosed) {
                val frame = session.queue.poll(250L, TimeUnit.MILLISECONDS)
                if (frame != null) {
                    idleTicks = 0
                    out.write(frame)
                    out.flush()
                } else {
                    idleTicks++
                    if (idleTicks >= 4) {
                        // Send 20 ms silence keepalive once per second to keep HTML5 <audio> alive
                        idleTicks = 0
                        out.write(silenceFrame)
                        out.flush()
                    }
                }
            }
        } catch (_: Exception) {
            // Browser client disconnected cleanly
        } finally {
            clients.remove(session)
            runCatching { socket.close() }
        }
    }

    private fun sendBusyAndClose(socket: Socket) {
        runCatching {
            val out = BufferedOutputStream(socket.getOutputStream())
            writeTextResponse(out, "503 Service Unavailable", "text/plain", "Too many browser listeners")
            socket.close()
        }
    }

    private fun writeTextResponse(out: BufferedOutputStream, status: String, contentType: String, body: String) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = (
            "HTTP/1.1 $status\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${bodyBytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            ).toByteArray(Charsets.US_ASCII)
        out.write(headers)
        out.write(bodyBytes)
        out.flush()
    }

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest {
        val lineBuf = ByteArrayOutputStream(256)
        while (lineBuf.size() < 2048) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) lineBuf.write(b)
        }
        val requestLine = lineBuf.toString(Charsets.UTF_8.name())
        val parts = requestLine.trim().split(' ')
        val method = parts.getOrNull(0).orEmpty().uppercase()
        val rawTarget = parts.getOrNull(1).orEmpty()
        val path = rawTarget.substringBefore('?').ifBlank { "/" }
        val query = rawTarget.substringAfter('?', "")
        val queryParams = linkedMapOf<String, String>()
        if (query.isNotBlank()) {
            query.split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = pair.substring(0, eq)
                    val v = pair.substring(eq + 1)
                    queryParams[k] = v
                }
            }
        }

        var userAgent = ""
        var rangeHeader = ""
        var headerCount = 0
        while (headerCount < 48) {
            val hdrBuf = ByteArrayOutputStream(256)
            while (hdrBuf.size() < 2048) {
                val b = input.read()
                if (b == -1 || b == '\n'.code) break
                if (b != '\r'.code) hdrBuf.write(b)
            }
            val line = hdrBuf.toString(Charsets.UTF_8.name())
            if (line.isBlank()) break
            headerCount++
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                when (key) {
                    "user-agent" -> userAgent = value
                    "range" -> rangeHeader = value
                }
            }
        }
        return ParsedHttpRequest(method, path, queryParams, userAgent, rangeHeader)
    }

    companion object {
        private const val MAX_BROWSER_CLIENTS = 6

        fun buildHtmlPage(roomCode: String, sourceLabel: String): String {
            val escapedRoom = escapeHtml(roomCode.ifBlank { "Idle" })
            val escapedSource = escapeHtml(sourceLabel.ifBlank { "System Audio" })
            return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1" />
                  <title>SyncWave LAN Audio • ROOM-$escapedRoom</title>
                  <style>
                    body{font-family:system-ui,-apple-system,sans-serif;background:#FAF5EC;color:#1D1A18;margin:0;padding:24px;display:flex;justify-content:center}
                    .card{max-width:480px;width:100%;background:#FFFFFF;border-radius:20px;padding:24px;box-shadow:0 6px 24px rgba(0,0,0,0.06);border:1px solid #EDE3D5}
                    .badge{display:inline-block;background:#EB5A47;color:#FFF;border-radius:999px;padding:4px 12px;font-size:12px;font-weight:700}
                    h1{margin:12px 0 4px;font-size:22px}
                    p{color:#6E6259;font-size:14px;line-height:1.5}
                    .warn{background:#FBE29D;border-radius:12px;padding:10px 12px;font-size:12.5px;color:#4B3900;margin:14px 0}
                    audio{width:100%;margin-top:8px}
                    a{color:#C83F2D;font-weight:600;text-decoration:none}
                  </style>
                </head>
                <body>
                  <div class="card">
                    <span class="badge">SyncWave HTTP Sidecar</span>
                    <h1>ROOM-$escapedRoom</h1>
                    <p>Source: <strong>$escapedSource</strong> • 48 kHz Stereo PCM WAV</p>
                    <div class="warn">
                      Unencrypted LAN stream (<code>HTTP</code>). Enable only on trusted home Wi-Fi or personal hotspots. Android app-to-app peers use ChaCha20-Poly1305 encrypted sockets instead.
                    </div>
                    <audio controls autoplay preload="none" src="/stream.wav"></audio>
                    <p style="margin-top:14px;font-size:12.5px">Direct VLC / player URL: <a href="/stream.wav">/stream.wav</a></p>
                  </div>
                </body>
                </html>
            """.trimIndent()
        }

        fun buildInviteHtmlPage(
            roomCode: String,
            hostJoinIp: String,
            candidate: ApkShareManager.ApkCandidate?,
            requestedAbi: String,
            sourceTag: String = "",
            refId: String = "",
            refName: String = "",
            refToken: String = ""
        ): String {
            val cleanCode = roomCode.ifBlank { "" }
            val escapedRoom = escapeHtml(cleanCode.ifBlank { "Party" })
            val cleanRefId = refId.trim()
            val cleanRefName = refName.trim()
            val cleanRefTok = refToken.trim()
            val sizeLabel = candidate?.sizeMbLabel ?: "Unavailable offline"
            val abiLabel = escapeHtml(candidate?.abiLabel ?: requestedAbi)
            val fullSha = escapeHtml(candidate?.sha256 ?: "Not available")
            val shortSha = escapeHtml(candidate?.shortSha256 ?: "--")
            val abiCompatible = candidate == null || ApkShareManager.isAbiCompatible(candidate, requestedAbi)
            val abiNotice = if (abiCompatible) {
                "Verified package ready for this Android phone ($abiLabel)."
            } else {
                "Note: Host is sharing $abiLabel while your browser reported $requestedAbi. Install should still prompt if compatible, or use the SyncWave website below."
            }
            val rawDeepLink = if (cleanCode.isNotBlank()) {
                val sb = StringBuilder("syncwave://join?code=$cleanCode")
                if (hostJoinIp.isNotBlank()) sb.append("&host=$hostJoinIp&port=${Constants.TCP_CONTROL_PORT}")
                sb.append("&ref=qr_invite")
                if (cleanRefId.isNotBlank()) sb.append("&ref_id=").append(java.net.URLEncoder.encode(cleanRefId, "UTF-8"))
                if (cleanRefName.isNotBlank()) sb.append("&ref_name=").append(java.net.URLEncoder.encode(cleanRefName, "UTF-8"))
                if (cleanRefTok.isNotBlank()) sb.append("&ref_tok=").append(java.net.URLEncoder.encode(cleanRefTok, "UTF-8"))
                sb.toString()
            } else {
                "syncwave://join"
            }
            val deepLinkUrl = escapeHtml(rawDeepLink)
            val srcQuery = if (sourceTag.equals("qr", ignoreCase = true)) "src=qr" else "src=web"
            val downloadHref = if (requestedAbi != "universal") {
                "/get/apk?abi=${escapeHtml(requestedAbi)}&$srcQuery"
            } else {
                "/get/apk?$srcQuery"
            }
            val rawWebsiteUrl = if (cleanRefId.isNotBlank()) {
                val wb = StringBuilder("${Constants.DOWNLOAD_WEBSITE_URL}?src=qr")
                if (cleanCode.isNotBlank()) wb.append("&code=$cleanCode")
                wb.append("&ref=").append(java.net.URLEncoder.encode(cleanRefId, "UTF-8"))
                if (cleanRefName.isNotBlank()) wb.append("&rname=").append(java.net.URLEncoder.encode(cleanRefName, "UTF-8"))
                if (cleanRefTok.isNotBlank()) wb.append("&rtok=").append(java.net.URLEncoder.encode(cleanRefTok, "UTF-8"))
                wb.toString()
            } else {
                Constants.DOWNLOAD_WEBSITE_URL
            }
            val websiteUrl = escapeHtml(rawWebsiteUrl)
            val referrerBanner = if (cleanRefId.isNotBlank() || cleanRefName.isNotBlank()) {
                val inviter = escapeHtml(cleanRefName.ifBlank { cleanRefId })
                val idTag = if (cleanRefId.isNotBlank()) " (${escapeHtml(cleanRefId)})" else ""
                """<div class="ref-box">🎁 Invited by <strong>$inviter$idTag</strong> • Both of you earn <strong>+10 referral points</strong> when you install &amp; join!</div>"""
            } else {
                ""
            }

            return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1" />
                  <title>Join SyncWave Room $escapedRoom</title>
                  <style>
                    body{font-family:system-ui,-apple-system,sans-serif;background:#FAF5EC;color:#1F1F1F;margin:0;padding:20px;display:flex;justify-content:center}
                    .card{max-width:460px;width:100%;background:#FFFFFF;border-radius:22px;padding:22px;box-shadow:0 8px 26px rgba(0,0,0,0.07);border:1px solid #EDE3D5}
                    .badge{display:inline-block;background:#EB5A47;color:#FFF;border-radius:999px;padding:4px 12px;font-size:12px;font-weight:700}
                    h1{margin:12px 0 6px;font-size:22px}
                    .meta{color:#6B6660;font-size:13.5px;line-height:1.45;margin:0 0 14px}
                    .btn{display:block;width:100%;box-sizing:border-box;text-align:center;padding:14px 16px;border-radius:999px;font-weight:700;font-size:15px;text-decoration:none;margin-top:10px}
                    .btn-primary{background:#EB5A47;color:#FFFFFF}
                    .btn-open{background:#BBE5C8;color:#175C34}
                    .btn-alt{background:#FAF5EC;color:#1F1F1F;border:1px solid #E6DFD3;font-size:13px}
                    .steps{background:#FAF5EC;border-radius:14px;padding:12px 14px;margin-top:14px;font-size:13px;line-height:1.5}
                    .steps ol{margin:6px 0 0 18px;padding:0}
                    .prog-wrap{display:none;margin-top:10px;background:#EDE3D5;border-radius:999px;height:8px;overflow:hidden}
                    .prog-bar{height:100%;width:0%;background:#2E9E5B;transition:width .25s ease}
                    .status-txt{font-size:12px;color:#2E9E5B;font-weight:600;margin-top:6px}
                    .sha{margin-top:12px;font-size:11.5px;color:#6B6660;word-break:break-all;background:#F6F1E9;padding:8px 10px;border-radius:10px}
                    .ref-box{background:#E4F5E9;border:1px solid #2E9E5B;color:#16472A;border-radius:12px;padding:9px 12px;font-size:12.5px;margin-bottom:12px}
                  </style>
                </head>
                <body>
                  <div class="card">
                    <span class="badge">Zero-Internet Offline Invite • ROOM-$escapedRoom</span>
                    <h1>Get SyncWave on This Phone</h1>
                    <p class="meta">Size: <strong>$sizeLabel</strong> • Build: <strong>$abiLabel</strong><br/>$abiNotice</p>
                    $referrerBanner
                    <a id="dlBtn" class="btn btn-primary" href="$downloadHref" download="SyncWave.apk" onclick="startPoll()">Download SyncWave APK ($sizeLabel)</a>
                    <div id="progWrap" class="prog-wrap"><div id="progBar" class="prog-bar"></div></div>
                    <div id="statusTxt" class="status-txt"></div>
                    <a class="btn btn-open" href="$deepLinkUrl">Downloaded? Open SyncWave</a>
                    <div class="steps">
                      <strong>Quick 3-Step Offline Install:</strong>
                      <ol>
                        <li>Tap <strong>Download SyncWave APK</strong> above.</li>
                        <li>Open the downloaded file (if Android asks, allow <em>Install unknown apps</em> for this browser once).</li>
                        <li>Tap <strong>Install</strong>, then tap <strong>Downloaded? Open SyncWave</strong> above to join Room $escapedRoom automatically.</li>
                      </ol>
                    </div>
                    <div class="sha">
                      <strong>SHA-256 ($shortSha):</strong><br/><code>$fullSha</code>
                    </div>
                    <a class="btn btn-alt" href="$websiteUrl">Have mobile data? Open SyncWave Download Website</a>
                  </div>
                  <script>
                    var pollTimer = null;
                    function startPoll() {
                      document.getElementById('progWrap').style.display = 'block';
                      document.getElementById('statusTxt').textContent = 'Starting transfer over Wi-Fi/Hotspot...';
                      if (pollTimer) clearInterval(pollTimer);
                      pollTimer = setInterval(function() {
                        fetch('/get/status.json').then(function(r){ return r.json(); }).then(function(d){
                          var pct = d.percent || 0;
                          document.getElementById('progBar').style.width = pct + '%';
                          if (d.completed > 0 && d.active === 0 && pct >= 99) {
                            document.getElementById('statusTxt').textContent = 'Download complete! Open SyncWave.apk to install, then tap Open SyncWave.';
                            clearInterval(pollTimer);
                          } else if (d.active > 0) {
                            document.getElementById('statusTxt').textContent = 'Receiving APK: ' + pct + '%';
                          }
                        }).catch(function(){});
                      }, 350);
                    }
                  </script>
                </body>
                </html>
            """.trimIndent()
        }

        private fun escapeHtml(raw: String): String {
            return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
        }

        /**
         * Generates a standard 44-byte RIFF/WAVE header for live indeterminate 48 kHz stereo 16-bit PCM.
         */
        fun buildStreamingWavHeader(
            sampleRate: Int = Constants.SAMPLE_RATE_HZ,
            channels: Int = 2,
            bitsPerSample: Int = 16
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = (channels * (bitsPerSample / 8)).toShort()
            val dataSize = 0x7FFFF000
            val riffSize = dataSize + 36
            val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt(riffSize)
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16) // PCM fmt subchunk size
            buf.putShort(1.toShort()) // AudioFormat = 1 (PCM)
            buf.putShort(channels.toShort())
            buf.putInt(sampleRate)
            buf.putInt(byteRate)
            buf.putShort(blockAlign)
            buf.putShort(bitsPerSample.toShort())
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(dataSize)
            return buf.array()
        }
    }
}
