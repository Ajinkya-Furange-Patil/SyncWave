package com.syncwave.app.security

import java.security.MessageDigest

/**
 * Pure-Kotlin RFC 8439 ChaCha20-Poly1305 AEAD matching C++ ChaCha20Poly1305 byte-for-byte
 * across Android API 26-34+ and JVM unit tests.
 */
object ChaCha20Poly1305 {

    const val KEY_BYTES = 32
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16

    fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray
    ): Pair<ByteArray, ByteArray> {
        require(key.size == KEY_BYTES) { "ChaCha20 key must be 32 bytes" }
        require(nonce.size == NONCE_BYTES) { "ChaCha20 nonce must be 12 bytes" }
        val ciphertext = chacha20Xor(key, 1, nonce, plaintext)
        val tag = computeAeadTag(key, nonce, aad, ciphertext)
        return ciphertext to tag
    }

    fun open(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        ciphertext: ByteArray,
        tag: ByteArray
    ): ByteArray? {
        if (key.size != KEY_BYTES || nonce.size != NONCE_BYTES || tag.size != TAG_BYTES) return null
        val expected = computeAeadTag(key, nonce, aad, ciphertext)
        if (!MessageDigest.isEqual(expected, tag)) {
            expected.fill(0)
            return null
        }
        expected.fill(0)
        return chacha20Xor(key, 1, nonce, ciphertext)
    }

    fun buildTcpNonce(directionTag: Byte, seq: Long): ByteArray {
        val n = ByteArray(NONCE_BYTES)
        n[0] = directionTag
        for (i in 0 until 8) {
            n[4 + i] = ((seq ushr (8 * i)) and 0xFFL).toByte()
        }
        return n
    }

    private fun load32Le(b: ByteArray, off: Int): Int {
        return (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
    }

    private fun store32Le(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte()
        b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun rotl32(v: Int, n: Int): Int = (v shl n) or (v ushr (32 - n))

    private fun qr(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = rotl32(x[d] xor x[a], 16)
        x[c] += x[d]; x[b] = rotl32(x[b] xor x[c], 12)
        x[a] += x[b]; x[d] = rotl32(x[d] xor x[a], 8)
        x[c] += x[d]; x[b] = rotl32(x[b] xor x[c], 7)
    }

    private fun chacha20Block(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val state = IntArray(16)
        state[0] = 0x61707865
        state[1] = 0x3320646e
        state[2] = 0x79622d32
        state[3] = 0x6b206574
        for (i in 0 until 8) state[4 + i] = load32Le(key, i * 4)
        state[12] = counter
        for (i in 0 until 3) state[13 + i] = load32Le(nonce, i * 4)

        val x = state.copyOf()
        for (i in 0 until 10) {
            qr(x, 0, 4, 8, 12); qr(x, 1, 5, 9, 13); qr(x, 2, 6, 10, 14); qr(x, 3, 7, 11, 15)
            qr(x, 0, 5, 10, 15); qr(x, 1, 6, 11, 12); qr(x, 2, 7, 8, 13); qr(x, 3, 4, 9, 14)
        }
        val out = ByteArray(64)
        for (i in 0 until 16) {
            store32Le(out, i * 4, x[i] + state[i])
        }
        return out
    }

    private fun chacha20Xor(key: ByteArray, initialCounter: Int, nonce: ByteArray, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        var ctr = initialCounter
        var off = 0
        while (off < input.size) {
            val ks = chacha20Block(key, ctr++, nonce)
            val chunk = minOf(64, input.size - off)
            for (i in 0 until chunk) {
                out[off + i] = (input[off + i].toInt() xor ks[i].toInt()).toByte()
            }
            ks.fill(0)
            off += chunk
        }
        return out
    }

    private class Poly1305(otk: ByteArray) {
        private val r0 = load32Le(otk, 0) and 0x3ffffff
        private val r1 = (load32Le(otk, 3) ushr 2) and 0x3ffff03
        private val r2 = (load32Le(otk, 6) ushr 4) and 0x3ffc0ff
        private val r3 = (load32Le(otk, 9) ushr 6) and 0x3f03fff
        private val r4 = (load32Le(otk, 12) ushr 8) and 0x00fffff

        private val s1 = r1 * 5L
        private val s2 = r2 * 5L
        private val s3 = r3 * 5L
        private val s4 = r4 * 5L

        private val pad0 = load32Le(otk, 16).toLong() and 0xFFFFFFFFL
        private val pad1 = load32Le(otk, 20).toLong() and 0xFFFFFFFFL
        private val pad2 = load32Le(otk, 24).toLong() and 0xFFFFFFFFL
        private val pad3 = load32Le(otk, 28).toLong() and 0xFFFFFFFFL

        private var h0 = 0
        private var h1 = 0
        private var h2 = 0
        private var h3 = 0
        private var h4 = 0
        private val buffer = ByteArray(16)
        private var leftover = 0

        fun update(m: ByteArray) {
            var pos = 0
            var rem = m.size
            if (rem == 0) return
            if (leftover > 0) {
                val want = minOf(16 - leftover, rem)
                System.arraycopy(m, 0, buffer, leftover, want)
                pos += want
                rem -= want
                leftover += want
                if (leftover < 16) return
                blocks(buffer, 0, 16, finalPad = false)
                leftover = 0
            }
            if (rem >= 16) {
                val full = rem and 15.inv()
                blocks(m, pos, full, finalPad = false)
                pos += full
                rem -= full
            }
            if (rem > 0) {
                System.arraycopy(m, pos, buffer, 0, rem)
                leftover = rem
            }
        }

        fun pad16Zero(len: Int) {
            val rem = len and 15
            if (rem != 0) {
                update(ByteArray(16 - rem))
            }
        }

        fun finish(): ByteArray {
            if (leftover > 0) {
                buffer[leftover++] = 1
                while (leftover < 16) buffer[leftover++] = 0
                blocks(buffer, 0, 16, finalPad = true)
            }

            var c = h1 ushr 26; h1 = h1 and 0x3ffffff
            h2 += c; c = h2 ushr 26; h2 = h2 and 0x3ffffff
            h3 += c; c = h3 ushr 26; h3 = h3 and 0x3ffffff
            h4 += c; c = h4 ushr 26; h4 = h4 and 0x3ffffff
            h0 += c * 5; c = h0 ushr 26; h0 = h0 and 0x3ffffff
            h1 += c

            var g0 = h0 + 5; c = g0 ushr 26; g0 = g0 and 0x3ffffff
            var g1 = h1 + c; c = g1 ushr 26; g1 = g1 and 0x3ffffff
            var g2 = h2 + c; c = g2 ushr 26; g2 = g2 and 0x3ffffff
            var g3 = h3 + c; c = g3 ushr 26; g3 = g3 and 0x3ffffff
            var g4 = h4 + c - (1 shl 26)

            val mask = (g4 ushr 31) - 1
            g0 = g0 and mask; g1 = g1 and mask; g2 = g2 and mask; g3 = g3 and mask; g4 = g4 and mask
            val nmask = mask.inv()
            h0 = (h0 and nmask) or g0
            h1 = (h1 and nmask) or g1
            h2 = (h2 and nmask) or g2
            h3 = (h3 and nmask) or g3
            h4 = (h4 and nmask) or g4

            val f0 = (h0 or (h1 shl 26)).toLong() and 0xFFFFFFFFL
            val f1 = ((h1 ushr 6) or (h2 shl 20)).toLong() and 0xFFFFFFFFL
            val f2 = ((h2 ushr 12) or (h3 shl 14)).toLong() and 0xFFFFFFFFL
            val f3 = ((h3 ushr 18) or (h4 shl 8)).toLong() and 0xFFFFFFFFL

            var f = f0 + pad0
            val out0 = f.toInt()
            f = f1 + pad1 + (f ushr 32)
            val out1 = f.toInt()
            f = f2 + pad2 + (f ushr 32)
            val out2 = f.toInt()
            f = f3 + pad3 + (f ushr 32)
            val out3 = f.toInt()

            val mac = ByteArray(16)
            store32Le(mac, 0, out0)
            store32Le(mac, 4, out1)
            store32Le(mac, 8, out2)
            store32Le(mac, 12, out3)
            return mac
        }

        private fun blocks(m: ByteArray, start: Int, bytesInput: Int, finalPad: Boolean) {
            val hibit = if (finalPad) 0 else (1 shl 24)
            var pos = start
            var rem = bytesInput
            val r0L = r0.toLong(); val r1L = r1.toLong(); val r2L = r2.toLong(); val r3L = r3.toLong(); val r4L = r4.toLong()
            while (rem >= 16) {
                h0 += load32Le(m, pos) and 0x3ffffff
                h1 += (load32Le(m, pos + 3) ushr 2) and 0x3ffffff
                h2 += (load32Le(m, pos + 6) ushr 4) and 0x3ffffff
                h3 += (load32Le(m, pos + 9) ushr 6) and 0x3ffffff
                h4 += (load32Le(m, pos + 12) ushr 8) or hibit

                val h0L = h0.toLong(); val h1L = h1.toLong(); val h2L = h2.toLong(); val h3L = h3.toLong(); val h4L = h4.toLong()
                val d0 = h0L * r0L + h1L * s4 + h2L * s3 + h3L * s2 + h4L * s1
                val d1 = h0L * r1L + h1L * r0L + h2L * s4 + h3L * s3 + h4L * s2
                val d2 = h0L * r2L + h1L * r1L + h2L * r0L + h3L * s4 + h4L * s3
                val d3 = h0L * r3L + h1L * r2L + h2L * r1L + h3L * r0L + h4L * s4
                val d4 = h0L * r4L + h1L * r3L + h2L * r2L + h3L * r1L + h4L * r0L

                var c = d0 ushr 26
                h0 = d0.toInt() and 0x3ffffff
                val t1 = d1 + c; c = t1 ushr 26; h1 = t1.toInt() and 0x3ffffff
                val t2 = d2 + c; c = t2 ushr 26; h2 = t2.toInt() and 0x3ffffff
                val t3 = d3 + c; c = t3 ushr 26; h3 = t3.toInt() and 0x3ffffff
                val t4 = d4 + c; c = t4 ushr 26; h4 = t4.toInt() and 0x3ffffff
                h0 += c.toInt() * 5
                val hc = h0 ushr 26
                h0 = h0 and 0x3ffffff
                h1 += hc

                pos += 16
                rem -= 16
            }
        }
    }

    private fun computeAeadTag(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray {
        val otk = chacha20Block(key, 0, nonce)
        val poly = Poly1305(otk)
        otk.fill(0)
        if (aad.isNotEmpty()) {
            poly.update(aad)
            poly.pad16Zero(aad.size)
        }
        if (ciphertext.isNotEmpty()) {
            poly.update(ciphertext)
            poly.pad16Zero(ciphertext.size)
        }
        val lens = ByteArray(16)
        val aadLen = aad.size.toLong()
        val ctLen = ciphertext.size.toLong()
        for (i in 0 until 8) {
            lens[i] = ((aadLen ushr (8 * i)) and 0xFFL).toByte()
            lens[8 + i] = ((ctLen ushr (8 * i)) and 0xFFL).toByte()
        }
        poly.update(lens)
        return poly.finish()
    }
}
