package com.syncwave.app.security

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class RoomAdmissionMode {
    ASK_HOST,
    OPEN,
    KEY_LOCKED
}

enum class AuthKind {
    QR,
    KEY,
    CODE
}

/**
 * Cryptographic primitives for SyncWave v3 Room authentication and session encryption:
 * - Ephemeral ECDH (P-256 / secp256r1) forward secrecy
 * - HMAC-SHA256 mutual challenge-response
 * - HKDF-SHA256 directional TCP & room audio key derivation
 */
object RoomCrypto {

    private val random = SecureRandom()
    private val PASSCODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray()

    data class PeerSessionKeys(
        val ctrlHostToMember: ByteArray,
        val ctrlMemberToHost: ByteArray,
        val senderSlot: Int
    ) {
        fun wipe() {
            ctrlHostToMember.fill(0)
            ctrlMemberToHost.fill(0)
        }
    }

    fun randomBytes(count: Int): ByteArray {
        val out = ByteArray(count)
        random.nextBytes(out)
        return out
    }

    fun generateRoomSecretBase64(): String {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(16))
    }

    fun generateRoomPasscode(length: Int = 6): String {
        val chars = CharArray(length) {
            PASSCODE_ALPHABET[random.nextInt(PASSCODE_ALPHABET.size)]
        }
        return String(chars)
    }

    fun generateRoomAudioKey(): ByteArray = randomBytes(ChaCha20Poly1305.KEY_BYTES)

    fun generateEcdhKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), random)
        return kpg.generateKeyPair()
    }

    fun encodePublicKey(keyPair: KeyPair): String {
        return Base64.getEncoder().encodeToString(keyPair.public.encoded)
    }

    fun computeEcdhSharedSecret(localPair: KeyPair, remotePublicBase64: String): ByteArray {
        val pubBytes = Base64.getDecoder().decode(remotePublicBase64)
        val kf = KeyFactory.getInstance("EC")
        val remotePub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(localPair.private)
        ka.doPhase(remotePub, true)
        return ka.generateSecret()
    }

    fun deriveAuthKey(
        kind: AuthKind,
        roomCode: String,
        qrSecret: String = "",
        passcode: String = ""
    ): ByteArray {
        val material = when (kind) {
            AuthKind.QR -> "SW3_QR|$roomCode|${qrSecret.trim()}"
            AuthKind.KEY -> "SW3_KEY|$roomCode|${passcode.trim().uppercase()}"
            AuthKind.CODE -> "SW3_CODE|$roomCode"
        }
        return sha256(material.toByteArray(Charsets.UTF_8))
    }

    fun computeHandshakeProof(
        authKey: ByteArray,
        roleTag: String,
        roomCode: String,
        nonceHHex: String,
        nonceMHex: String,
        pubHBase64: String,
        pubMBase64: String
    ): String {
        val msg = "$roleTag|$roomCode|$nonceHHex|$nonceMHex|$pubHBase64|$pubMBase64"
        return hmacSha256(authKey, msg.toByteArray(Charsets.UTF_8)).toHex()
    }

    fun verifyProofConstantTime(expectedHex: String, actualHex: String): Boolean {
        val a = expectedHex.lowercase().toByteArray(Charsets.UTF_8)
        val b = actualHex.lowercase().toByteArray(Charsets.UTF_8)
        return a.size == 64 && MessageDigest.isEqual(a, b)
    }

    fun deriveControlKeys(
        ecdhSharedSecret: ByteArray,
        authKey: ByteArray,
        nonceH: ByteArray,
        nonceM: ByteArray,
        senderSlot: Int
    ): PeerSessionKeys {
        val ikm = ByteArray(ecdhSharedSecret.size + authKey.size)
        System.arraycopy(ecdhSharedSecret, 0, ikm, 0, ecdhSharedSecret.size)
        System.arraycopy(authKey, 0, ikm, ecdhSharedSecret.size, authKey.size)

        val salt = ByteArray(nonceH.size + nonceM.size)
        System.arraycopy(nonceH, 0, salt, 0, nonceH.size)
        System.arraycopy(nonceM, 0, salt, nonceH.size, nonceM.size)

        val kH2M = hkdfSha256(salt, ikm, "SW3_CTRL_H2M".toByteArray(Charsets.UTF_8), ChaCha20Poly1305.KEY_BYTES)
        val kM2H = hkdfSha256(salt, ikm, "SW3_CTRL_M2H".toByteArray(Charsets.UTF_8), ChaCha20Poly1305.KEY_BYTES)
        ikm.fill(0)
        return PeerSessionKeys(kH2M, kM2H, senderSlot)
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    fun hkdfSha256(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(actualSalt, ikm)
        val okm = ByteArray(length)
        var t = ByteArray(0)
        var generated = 0
        var counter = 1
        while (generated < length) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copy = minOf(t.size, length - generated)
            System.arraycopy(t, 0, okm, generated, copy)
            generated += copy
            counter++
        }
        prk.fill(0)
        return okm
    }

    fun sha256(input: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(input)
    }

    fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
