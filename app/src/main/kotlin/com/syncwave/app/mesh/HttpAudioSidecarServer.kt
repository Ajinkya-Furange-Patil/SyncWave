package com.syncwave.app.mesh

import com.syncwave.app.util.Constants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()

    @Volatile
    var roomCode: String = ""

    @Volatile
    var sourceLabel: String = "System Audio"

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

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 4_000
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val out = BufferedOutputStream(socket.getOutputStream(), 8192)
            val requestLine = readHttpRequestLine(input)
            val parts = requestLine.trim().split(' ')
            val method = parts.getOrNull(0).orEmpty().uppercase()
            val rawPath = parts.getOrNull(1).orEmpty().substringBefore('?')

            if (method != "GET" && method != "HEAD") {
                writeTextResponse(out, "405 Method Not Allowed", "text/plain", "Method Not Allowed")
                socket.close()
                return
            }

            when (rawPath) {
                "/", "/index.html" -> {
                    val html = buildHtmlPage(roomCode, sourceLabel)
                    writeTextResponse(out, "200 OK", "text/html; charset=utf-8", html)
                    socket.close()
                }
                "/stream.wav" -> {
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
                else -> {
                    writeTextResponse(out, "404 Not Found", "text/plain", "Not Found")
                    socket.close()
                }
            }
        } catch (_: Exception) {
            runCatching { socket.close() }
        }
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

    private fun readHttpRequestLine(input: BufferedInputStream): String {
        val buf = ByteArrayOutputStream(256)
        while (buf.size() < 2048) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        // Drain rest of request headers up to empty line
        var prevCrLf = 0
        var scanned = 0
        while (scanned < 8192) {
            val b = input.read()
            if (b == -1) break
            scanned++
            if (b == '\n'.code) {
                if (prevCrLf == 0) break
                prevCrLf = 0
            } else if (b != '\r'.code) {
                prevCrLf++
            }
        }
        return buf.toString(Charsets.UTF_8.name())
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
