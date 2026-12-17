#include "ChaCha20Poly1305.hpp"

#include <algorithm>
#include <cstring>

namespace syncwave {
namespace {

inline uint32_t load32Le(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) |
        (static_cast<uint32_t>(p[1]) << 8) |
        (static_cast<uint32_t>(p[2]) << 16) |
        (static_cast<uint32_t>(p[3]) << 24);
}

inline void store32Le(uint8_t* p, uint32_t v) noexcept {
    p[0] = static_cast<uint8_t>(v & 0xFF);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
    p[2] = static_cast<uint8_t>((v >> 16) & 0xFF);
    p[3] = static_cast<uint8_t>((v >> 24) & 0xFF);
}

inline void store64Le(uint8_t* p, uint64_t v) noexcept {
    for (int i = 0; i < 8; ++i) {
        p[i] = static_cast<uint8_t>((v >> (8 * i)) & 0xFF);
    }
}

inline uint32_t rotl32(uint32_t v, int n) noexcept {
    return (v << n) | (v >> (32 - n));
}

inline void quarterRound(uint32_t& a, uint32_t& b, uint32_t& c, uint32_t& d) noexcept {
    a += b; d ^= a; d = rotl32(d, 16);
    c += d; b ^= c; b = rotl32(b, 12);
    a += b; d ^= a; d = rotl32(d, 8);
    c += d; b ^= c; b = rotl32(b, 7);
}

void chacha20Block(
    const uint8_t key[32],
    uint32_t counter,
    const uint8_t nonce[12],
    uint8_t out[64]
) noexcept {
    uint32_t state[16] = {
        0x61707865U, 0x3320646eU, 0x79622d32U, 0x6b206574U,
        load32Le(key + 0), load32Le(key + 4), load32Le(key + 8), load32Le(key + 12),
        load32Le(key + 16), load32Le(key + 20), load32Le(key + 24), load32Le(key + 28),
        counter,
        load32Le(nonce + 0), load32Le(nonce + 4), load32Le(nonce + 8)
    };
    uint32_t x[16];
    std::memcpy(x, state, sizeof(x));

    for (int i = 0; i < 10; ++i) {
        quarterRound(x[0], x[4], x[8], x[12]);
        quarterRound(x[1], x[5], x[9], x[13]);
        quarterRound(x[2], x[6], x[10], x[14]);
        quarterRound(x[3], x[7], x[11], x[15]);
        quarterRound(x[0], x[5], x[10], x[15]);
        quarterRound(x[1], x[6], x[11], x[12]);
        quarterRound(x[2], x[7], x[8], x[13]);
        quarterRound(x[3], x[4], x[9], x[14]);
    }

    for (int i = 0; i < 16; ++i) {
        store32Le(out + i * 4, x[i] + state[i]);
    }
}

void chacha20Xor(
    const uint8_t key[32],
    uint32_t initialCounter,
    const uint8_t nonce[12],
    const uint8_t* in,
    uint8_t* out,
    size_t len
) noexcept {
    uint8_t keystream[64];
    uint32_t ctr = initialCounter;
    size_t offset = 0;
    while (offset < len) {
        chacha20Block(key, ctr++, nonce, keystream);
        const size_t chunk = std::min<size_t>(64, len - offset);
        for (size_t i = 0; i < chunk; ++i) {
            out[offset + i] = in[offset + i] ^ keystream[i];
        }
        offset += chunk;
    }
    ChaCha20Poly1305::secureZero(keystream, sizeof(keystream));
}

struct Poly1305State {
    uint32_t r[5]{};
    uint32_t h[5]{};
    uint32_t pad[4]{};
    uint8_t buffer[16]{};
    size_t leftover = 0;

    void init(const uint8_t otk[32]) noexcept {
        r[0] = (load32Le(otk + 0)) & 0x3ffffffU;
        r[1] = (load32Le(otk + 3) >> 2) & 0x3ffff03U;
        r[2] = (load32Le(otk + 6) >> 4) & 0x3ffc0ffU;
        r[3] = (load32Le(otk + 9) >> 6) & 0x3f03fffU;
        r[4] = (load32Le(otk + 12) >> 8) & 0x00fffffU;
        std::memset(h, 0, sizeof(h));
        for (int i = 0; i < 4; ++i) {
            pad[i] = load32Le(otk + 16 + i * 4);
        }
        leftover = 0;
    }

    void blocks(const uint8_t* m, size_t bytes, bool finalPad) noexcept {
        const uint32_t hibit = finalPad ? 0U : (1U << 24);
        const uint32_t r0 = r[0], r1 = r[1], r2 = r[2], r3 = r[3], r4 = r[4];
        const uint32_t s1 = r1 * 5U, s2 = r2 * 5U, s3 = r3 * 5U, s4 = r4 * 5U;
        uint32_t h0 = h[0], h1 = h[1], h2 = h[2], h3 = h[3], h4 = h[4];

        while (bytes >= 16) {
            h0 += (load32Le(m + 0)) & 0x3ffffffU;
            h1 += (load32Le(m + 3) >> 2) & 0x3ffffffU;
            h2 += (load32Le(m + 6) >> 4) & 0x3ffffffU;
            h3 += (load32Le(m + 9) >> 6) & 0x3ffffffU;
            h4 += (load32Le(m + 12) >> 8) | hibit;

            const uint64_t d0 = uint64_t(h0) * r0 + uint64_t(h1) * s4 + uint64_t(h2) * s3 + uint64_t(h3) * s2 + uint64_t(h4) * s1;
            const uint64_t d1 = uint64_t(h0) * r1 + uint64_t(h1) * r0 + uint64_t(h2) * s4 + uint64_t(h3) * s3 + uint64_t(h4) * s2;
            const uint64_t d2 = uint64_t(h0) * r2 + uint64_t(h1) * r1 + uint64_t(h2) * r0 + uint64_t(h3) * s4 + uint64_t(h4) * s3;
            const uint64_t d3 = uint64_t(h0) * r3 + uint64_t(h1) * r2 + uint64_t(h2) * r1 + uint64_t(h3) * r0 + uint64_t(h4) * s4;
            const uint64_t d4 = uint64_t(h0) * r4 + uint64_t(h1) * r3 + uint64_t(h2) * r2 + uint64_t(h3) * r1 + uint64_t(h4) * r0;

            uint64_t c = d0 >> 26;
            h0 = static_cast<uint32_t>(d0) & 0x3ffffffU;
            const uint64_t t1 = d1 + c; c = t1 >> 26; h1 = static_cast<uint32_t>(t1) & 0x3ffffffU;
            const uint64_t t2 = d2 + c; c = t2 >> 26; h2 = static_cast<uint32_t>(t2) & 0x3ffffffU;
            const uint64_t t3 = d3 + c; c = t3 >> 26; h3 = static_cast<uint32_t>(t3) & 0x3ffffffU;
            const uint64_t t4 = d4 + c; c = t4 >> 26; h4 = static_cast<uint32_t>(t4) & 0x3ffffffU;
            h0 += static_cast<uint32_t>(c) * 5U;
            c = h0 >> 26; h0 &= 0x3ffffffU; h1 += static_cast<uint32_t>(c);

            m += 16;
            bytes -= 16;
        }
        h[0] = h0; h[1] = h1; h[2] = h2; h[3] = h3; h[4] = h4;
    }

    void update(const uint8_t* m, size_t bytes) noexcept {
        if (bytes == 0) return;
        if (leftover > 0) {
            const size_t want = std::min<size_t>(16 - leftover, bytes);
            std::memcpy(buffer + leftover, m, want);
            m += want;
            bytes -= want;
            leftover += want;
            if (leftover < 16) return;
            blocks(buffer, 16, false);
            leftover = 0;
        }
        if (bytes >= 16) {
            const size_t full = bytes & ~size_t(15);
            blocks(m, full, false);
            m += full;
            bytes -= full;
        }
        if (bytes > 0) {
            std::memcpy(buffer, m, bytes);
            leftover = bytes;
        }
    }

    void pad16Zero(size_t dataLen) noexcept {
        static const uint8_t zeros[16]{};
        const size_t rem = dataLen & 15U;
        if (rem != 0) {
            update(zeros, 16U - rem);
        }
    }

    void finish(uint8_t mac[16]) noexcept {
        if (leftover > 0) {
            buffer[leftover++] = 1;
            while (leftover < 16) buffer[leftover++] = 0;
            blocks(buffer, 16, true);
        }

        uint32_t h0 = h[0], h1 = h[1], h2 = h[2], h3 = h[3], h4 = h[4];
        uint32_t c = h1 >> 26; h1 &= 0x3ffffffU;
        h2 += c; c = h2 >> 26; h2 &= 0x3ffffffU;
        h3 += c; c = h3 >> 26; h3 &= 0x3ffffffU;
        h4 += c; c = h4 >> 26; h4 &= 0x3ffffffU;
        h0 += c * 5U; c = h0 >> 26; h0 &= 0x3ffffffU;
        h1 += c;

        uint32_t g0 = h0 + 5U; c = g0 >> 26; g0 &= 0x3ffffffU;
        uint32_t g1 = h1 + c; c = g1 >> 26; g1 &= 0x3ffffffU;
        uint32_t g2 = h2 + c; c = g2 >> 26; g2 &= 0x3ffffffU;
        uint32_t g3 = h3 + c; c = g3 >> 26; g3 &= 0x3ffffffU;
        uint32_t g4 = h4 + c - (1U << 26);

        const uint32_t mask = (g4 >> 31) - 1U;
        g0 &= mask; g1 &= mask; g2 &= mask; g3 &= mask; g4 &= mask;
        const uint32_t nmask = ~mask;
        h0 = (h0 & nmask) | g0;
        h1 = (h1 & nmask) | g1;
        h2 = (h2 & nmask) | g2;
        h3 = (h3 & nmask) | g3;
        h4 = (h4 & nmask) | g4;

        h0 = ((h0) | (h1 << 26)) & 0xffffffffU;
        h1 = ((h1 >> 6) | (h2 << 20)) & 0xffffffffU;
        h2 = ((h2 >> 12) | (h3 << 14)) & 0xffffffffU;
        h3 = ((h3 >> 18) | (h4 << 8)) & 0xffffffffU;

        uint64_t f = uint64_t(h0) + pad[0]; h0 = static_cast<uint32_t>(f);
        f = uint64_t(h1) + pad[1] + (f >> 32); h1 = static_cast<uint32_t>(f);
        f = uint64_t(h2) + pad[2] + (f >> 32); h2 = static_cast<uint32_t>(f);
        f = uint64_t(h3) + pad[3] + (f >> 32); h3 = static_cast<uint32_t>(f);

        store32Le(mac + 0, h0);
        store32Le(mac + 4, h1);
        store32Le(mac + 8, h2);
        store32Le(mac + 12, h3);
    }
};

void computeAeadTag(
    const uint8_t key[32],
    const uint8_t nonce[12],
    const uint8_t* aad,
    size_t aadLen,
    const uint8_t* ciphertext,
    size_t len,
    uint8_t tag[16]
) noexcept {
    uint8_t otkBlock[64];
    chacha20Block(key, 0, nonce, otkBlock);

    Poly1305State poly;
    poly.init(otkBlock);
    if (aad && aadLen > 0) {
        poly.update(aad, aadLen);
        poly.pad16Zero(aadLen);
    }
    if (ciphertext && len > 0) {
        poly.update(ciphertext, len);
        poly.pad16Zero(len);
    }
    uint8_t lens[16];
    store64Le(lens + 0, static_cast<uint64_t>(aadLen));
    store64Le(lens + 8, static_cast<uint64_t>(len));
    poly.update(lens, 16);
    poly.finish(tag);

    ChaCha20Poly1305::secureZero(otkBlock, sizeof(otkBlock));
    ChaCha20Poly1305::secureZero(&poly, sizeof(poly));
}

} // namespace

void ChaCha20Poly1305::secureZero(void* ptr, size_t len) noexcept {
    volatile uint8_t* p = static_cast<volatile uint8_t*>(ptr);
    while (len--) {
        *p++ = 0;
    }
}

void ChaCha20Poly1305::seal(
    const uint8_t key[kChaChaKeyBytes],
    const uint8_t nonce[kChaChaNonceBytes],
    const uint8_t* aad,
    size_t aadLen,
    const uint8_t* plaintext,
    size_t len,
    uint8_t* ciphertext,
    uint8_t tag[kPoly1305TagBytes]
) noexcept {
    if (len > 0 && plaintext && ciphertext) {
        chacha20Xor(key, 1U, nonce, plaintext, ciphertext, len);
    }
    computeAeadTag(key, nonce, aad, aadLen, ciphertext, len, tag);
}

bool ChaCha20Poly1305::open(
    const uint8_t key[kChaChaKeyBytes],
    const uint8_t nonce[kChaChaNonceBytes],
    const uint8_t* aad,
    size_t aadLen,
    const uint8_t* ciphertext,
    size_t len,
    const uint8_t tag[kPoly1305TagBytes],
    uint8_t* plaintext
) noexcept {
    uint8_t expectedTag[kPoly1305TagBytes];
    computeAeadTag(key, nonce, aad, aadLen, ciphertext, len, expectedTag);

    uint8_t diff = 0;
    for (size_t i = 0; i < kPoly1305TagBytes; ++i) {
        diff |= expectedTag[i] ^ tag[i];
    }
    secureZero(expectedTag, sizeof(expectedTag));
    if (diff != 0) {
        if (plaintext && len > 0) {
            secureZero(plaintext, len);
        }
        return false;
    }
    if (len > 0 && ciphertext && plaintext) {
        chacha20Xor(key, 1U, nonce, ciphertext, plaintext, len);
    }
    return true;
}

} // namespace syncwave
