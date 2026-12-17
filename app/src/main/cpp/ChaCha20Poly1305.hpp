#pragma once

#include <cstddef>
#include <cstdint>

namespace syncwave {

constexpr size_t kChaChaKeyBytes = 32;
constexpr size_t kChaChaNonceBytes = 12;
constexpr size_t kPoly1305TagBytes = 16;

/**
 * Pure C++17 RFC 8439 ChaCha20-Poly1305 AEAD (zero OpenSSL bloat, 32-bit/64-bit portable).
 */
class ChaCha20Poly1305 {
public:
    static void seal(
        const uint8_t key[kChaChaKeyBytes],
        const uint8_t nonce[kChaChaNonceBytes],
        const uint8_t* aad,
        size_t aadLen,
        const uint8_t* plaintext,
        size_t len,
        uint8_t* ciphertext,
        uint8_t tag[kPoly1305TagBytes]
    ) noexcept;

    static bool open(
        const uint8_t key[kChaChaKeyBytes],
        const uint8_t nonce[kChaChaNonceBytes],
        const uint8_t* aad,
        size_t aadLen,
        const uint8_t* ciphertext,
        size_t len,
        const uint8_t tag[kPoly1305TagBytes],
        uint8_t* plaintext
    ) noexcept;

    static void secureZero(void* ptr, size_t len) noexcept;
};

} // namespace syncwave
