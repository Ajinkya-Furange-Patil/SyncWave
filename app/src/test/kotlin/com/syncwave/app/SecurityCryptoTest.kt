package com.syncwave.app

import com.syncwave.app.mesh.DjTokenManager
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.security.AuthKind
import com.syncwave.app.security.ChaCha20Poly1305
import com.syncwave.app.security.RoomCrypto
import com.syncwave.app.security.RoomCrypto.toHex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityCryptoTest {

    @Test
    fun `ChaCha20Poly1305 matches RFC 8439 section 2_8_2 vector and rejects tampered ciphertext or AAD`() {
        val key = byteArrayOf(
            0x80.toByte(), 0x81.toByte(), 0x82.toByte(), 0x83.toByte(),
            0x84.toByte(), 0x85.toByte(), 0x86.toByte(), 0x87.toByte(),
            0x88.toByte(), 0x89.toByte(), 0x8a.toByte(), 0x8b.toByte(),
            0x8c.toByte(), 0x8d.toByte(), 0x8e.toByte(), 0x8f.toByte(),
            0x90.toByte(), 0x91.toByte(), 0x92.toByte(), 0x93.toByte(),
            0x94.toByte(), 0x95.toByte(), 0x96.toByte(), 0x97.toByte(),
            0x98.toByte(), 0x99.toByte(), 0x9a.toByte(), 0x9b.toByte(),
            0x9c.toByte(), 0x9d.toByte(), 0x9e.toByte(), 0x9f.toByte()
        )
        val nonce = byteArrayOf(
            0x07, 0x00, 0x00, 0x00,
            0x40, 0x41, 0x42, 0x43,
            0x44, 0x45, 0x46, 0x47
        )
        val aad = byteArrayOf(
            0x50, 0x51, 0x52, 0x53,
            0xc0.toByte(), 0xc1.toByte(), 0xc2.toByte(), 0xc3.toByte(),
            0xc4.toByte(), 0xc5.toByte(), 0xc6.toByte(), 0xc7.toByte()
        )
        val plain = "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it."
            .toByteArray(Charsets.US_ASCII)

        val (cipher, tag) = ChaCha20Poly1305.seal(key, nonce, aad, plain)
        assertEquals(
            "1ae10b594f09e26a7e902ecbd0600691",
            tag.toHex()
        )
        assertEquals(
            "d31a8d34648e60db7b86afbc53ef7ec2",
            cipher.copyOfRange(0, 16).toHex()
        )

        val decrypted = ChaCha20Poly1305.open(key, nonce, aad, cipher, tag)
        assertNotNull(decrypted)
        assertArrayEquals(plain, decrypted)

        val badCipher = cipher.copyOf()
        badCipher[5] = (badCipher[5].toInt() xor 0x01).toByte()
        assertNull(ChaCha20Poly1305.open(key, nonce, aad, badCipher, tag))

        val badAad = aad.copyOf()
        badAad[0] = (badAad[0].toInt() xor 0x01).toByte()
        assertNull(ChaCha20Poly1305.open(key, nonce, badAad, cipher, tag))
    }

    @Test
    fun `ECDH P-256 + HKDF-SHA256 + HMAC handshake proofs agree across Host and Member`() {
        val hostPair = RoomCrypto.generateEcdhKeyPair()
        val memberPair = RoomCrypto.generateEcdhKeyPair()
        val pubH = RoomCrypto.encodePublicKey(hostPair)
        val pubM = RoomCrypto.encodePublicKey(memberPair)

        val sharedH = RoomCrypto.computeEcdhSharedSecret(hostPair, pubM)
        val sharedM = RoomCrypto.computeEcdhSharedSecret(memberPair, pubH)
        assertArrayEquals(sharedH, sharedM)

        val nonceH = RoomCrypto.randomBytes(32)
        val nonceM = RoomCrypto.randomBytes(32)
        val secret = RoomCrypto.generateRoomSecretBase64()

        val authKeyH = RoomCrypto.deriveAuthKey(AuthKind.QR, "4092", qrSecret = secret)
        val authKeyM = RoomCrypto.deriveAuthKey(AuthKind.QR, "4092", qrSecret = secret)
        val macM = RoomCrypto.computeHandshakeProof(
            authKeyM, "M", "4092", nonceH.toHex(), nonceM.toHex(), pubH, pubM
        )
        assertTrue(
            RoomCrypto.verifyProofConstantTime(
                RoomCrypto.computeHandshakeProof(authKeyH, "M", "4092", nonceH.toHex(), nonceM.toHex(), pubH, pubM),
                macM
            )
        )

        val wrongKey = RoomCrypto.deriveAuthKey(AuthKind.KEY, "4092", passcode = "WRONG1")
        assertFalse(
            RoomCrypto.verifyProofConstantTime(
                RoomCrypto.computeHandshakeProof(wrongKey, "M", "4092", nonceH.toHex(), nonceM.toHex(), pubH, pubM),
                macM
            )
        )

        val keysH = RoomCrypto.deriveControlKeys(sharedH, authKeyH, nonceH, nonceM, senderSlot = 1)
        val keysM = RoomCrypto.deriveControlKeys(sharedM, authKeyM, nonceH, nonceM, senderSlot = 1)
        assertArrayEquals(keysH.ctrlHostToMember, keysM.ctrlHostToMember)
        assertArrayEquals(keysH.ctrlMemberToHost, keysM.ctrlMemberToHost)
        assertFalse(keysH.ctrlHostToMember.contentEquals(keysH.ctrlMemberToHost))
    }

    @Test
    fun `RoomQrCodec v3 encodes and parses 128-bit roomSecret while staying compatible with v2`() {
        val secret = RoomCrypto.generateRoomSecretBase64()
        val qrV3 = RoomQrCodec.encode("4092", listOf("192.168.43.1"), "AndroidShare_12", "pass9999", secret)
        assertTrue(qrV3.startsWith("SW3|"))
        val parsed = RoomQrCodec.parse(qrV3)
        assertNotNull(parsed)
        assertEquals("4092", parsed!!.roomCode)
        assertEquals(secret, parsed.roomSecret)
        assertEquals("AndroidShare_12", parsed.p2pSsid)

        val qrV2 = RoomQrCodec.encode("4092", listOf("192.168.1.5"))
        assertTrue(qrV2.startsWith("SW2|"))
        assertEquals("", RoomQrCodec.parse(qrV2)?.roomSecret)
    }

    @Test
    fun `DjTokenManager monotonically increments streamId across restarts to prevent AEAD nonce reuse`() {
        val tokens = DjTokenManager()
        assertEquals(1, tokens.activeStreamId)
        val next1 = tokens.allocateNextStreamId()
        val next2 = tokens.allocateNextStreamId()
        assertTrue(next1 > 1)
        assertTrue(next2 > next1)

        tokens.syncObservedStream(streamId = 10, djId = "peer_9")
        assertEquals(10, tokens.activeStreamId)
        assertEquals("peer_9", tokens.activeDjId)
        assertEquals(11, tokens.allocateNextStreamId())
    }
}
