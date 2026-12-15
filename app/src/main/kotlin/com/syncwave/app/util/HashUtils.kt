package com.syncwave.app.util

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object HashUtils {

    fun handshakeToken(teamCode: String): String {
        return sha256Hex("${Constants.HANDSHAKE_SALT}$teamCode")
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input.toByteArray(Charsets.UTF_8)).toHexString()
    }

    fun sha256Hex(file: File): String {
        file.inputStream().use { return sha256Hex(it) }
    }

    fun sha256Hex(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var read = stream.read(buffer)
        while (read > 0) {
            digest.update(buffer, 0, read)
            read = stream.read(buffer)
        }
        return digest.digest().toHexString()
    }

    private fun ByteArray.toHexString(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
