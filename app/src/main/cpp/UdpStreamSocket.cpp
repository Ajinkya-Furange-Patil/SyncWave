#include "UdpStreamSocket.hpp"
#include "OboePlaybackEngine.hpp"

#include <arpa/inet.h>
#include <cstring>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

namespace syncwave {
namespace {

inline void buildUdpV3Nonce(
    uint8_t senderSlot,
    uint32_t streamId,
    uint32_t frameSeq,
    uint8_t nonce[kChaChaNonceBytes]
) noexcept {
    nonce[0] = senderSlot;
    nonce[1] = kVerCodecV3Adpcm;
    nonce[2] = 0;
    nonce[3] = 0;
    nonce[4] = static_cast<uint8_t>(streamId & 0xFF);
    nonce[5] = static_cast<uint8_t>((streamId >> 8) & 0xFF);
    nonce[6] = static_cast<uint8_t>((streamId >> 16) & 0xFF);
    nonce[7] = static_cast<uint8_t>((streamId >> 24) & 0xFF);
    nonce[8] = static_cast<uint8_t>(frameSeq & 0xFF);
    nonce[9] = static_cast<uint8_t>((frameSeq >> 8) & 0xFF);
    nonce[10] = static_cast<uint8_t>((frameSeq >> 16) & 0xFF);
    nonce[11] = static_cast<uint8_t>((frameSeq >> 24) & 0xFF);
}

} // namespace

UdpStreamSocket::UdpStreamSocket(LockFreeRingBuffer& ring) noexcept
    : ring_(ring) {}

UdpStreamSocket::~UdpStreamSocket() {
    stop();
    ChaCha20Poly1305::secureZero(audioKey_, sizeof(audioKey_));
}

bool UdpStreamSocket::start(uint16_t bindPort, bool isAnchor) noexcept {
    stop();
    port_ = bindPort;
    isAnchor_.store(isAnchor, std::memory_order_release);
    encoder_.reset();
    replayStreamId_ = 0;
    replaySenderSlot_ = 255;
    replayMinSeq_ = 0;
    replayMaxSeq_ = 0;
    replayMask_ = 0;
    streamRxCount_ = 0;
    accumulatedLost_ = 0;
    rxPackets_.store(0, std::memory_order_relaxed);
    lostSeqPackets_.store(0, std::memory_order_relaxed);
    authRejectPackets_.store(0, std::memory_order_relaxed);

    sockFd_ = ::socket(AF_INET, SOCK_DGRAM, 0);
    if (sockFd_ < 0) {
        return false;
    }

    int reuse = 1;
    ::setsockopt(sockFd_, SOL_SOCKET, SO_REUSEADDR, &reuse, sizeof(reuse));

    int rcvBuf = 131072;
    ::setsockopt(sockFd_, SOL_SOCKET, SO_RCVBUF, &rcvBuf, sizeof(rcvBuf));

    struct timeval tv{};
    tv.tv_sec = 0;
    tv.tv_usec = 200000; // 200ms poll timeout for clean thread exit
    ::setsockopt(sockFd_, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = INADDR_ANY;
    addr.sin_port = htons(bindPort);

    if (::bind(sockFd_, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) < 0) {
        ::close(sockFd_);
        sockFd_ = -1;
        return false;
    }

    running_.store(true, std::memory_order_release);
    rxThread_ = std::thread(&UdpStreamSocket::rxLoop, this);
    return true;
}

void UdpStreamSocket::stop() noexcept {
    running_.store(false, std::memory_order_release);
    if (sockFd_ >= 0) {
        ::shutdown(sockFd_, SHUT_RDWR);
        ::close(sockFd_);
        sockFd_ = -1;
    }
    if (rxThread_.joinable()) {
        rxThread_.join();
    }
}

void UdpStreamSocket::setPeerTargets(const std::vector<uint32_t>& ipv4NetworkOrder) noexcept {
    std::lock_guard<std::mutex> lock(peersMutex_);
    peerIpv4s_ = ipv4NetworkOrder;
}

void UdpStreamSocket::setRelaySource(uint32_t activeDjIpv4NetOrder, uint32_t activeStreamId) noexcept {
    activeDjIpv4_.store(activeDjIpv4NetOrder, std::memory_order_release);
    const uint32_t prev = activeStreamId_.exchange(activeStreamId, std::memory_order_acq_rel);
    if (prev != activeStreamId) {
        ring_.requestConsumerFlush();
    }
}

void UdpStreamSocket::setExpectedStreamId(uint32_t streamId) noexcept {
    const uint32_t prev = activeStreamId_.exchange(streamId, std::memory_order_acq_rel);
    if (prev != streamId) {
        ring_.requestConsumerFlush();
    }
}

void UdpStreamSocket::setAudioKey(const uint8_t* keyBytes, size_t keyLen, uint8_t senderSlot) noexcept {
    std::lock_guard<std::mutex> lock(keyMutex_);
    if (keyBytes && keyLen == kChaChaKeyBytes) {
        std::memcpy(audioKey_, keyBytes, kChaChaKeyBytes);
        localSenderSlot_ = senderSlot;
        hasAudioKey_ = true;
    } else {
        ChaCha20Poly1305::secureZero(audioKey_, sizeof(audioKey_));
        localSenderSlot_ = 0;
        hasAudioKey_ = false;
    }
}

bool UdpStreamSocket::acceptReplayWindow(uint32_t streamId, uint8_t senderSlot, uint32_t seq) noexcept {
    if (streamId != replayStreamId_ || senderSlot != replaySenderSlot_) {
        const uint64_t prevSpan = (streamRxCount_ > 0 && replayMaxSeq_ >= replayMinSeq_)
            ? static_cast<uint64_t>(replayMaxSeq_ - replayMinSeq_) + 1ULL
            : 0ULL;
        if (prevSpan > streamRxCount_) {
            accumulatedLost_ += (prevSpan - streamRxCount_);
        }
        replayStreamId_ = streamId;
        replaySenderSlot_ = senderSlot;
        replayMinSeq_ = seq;
        replayMaxSeq_ = seq;
        replayMask_ = 1ULL;
        streamRxCount_ = 1;
        lostSeqPackets_.store(accumulatedLost_, std::memory_order_relaxed);
        return true;
    }
    if (seq > replayMaxSeq_) {
        const uint32_t shift = seq - replayMaxSeq_;
        if (shift > 2000U) {
            const uint64_t prevSpan = static_cast<uint64_t>(replayMaxSeq_ - replayMinSeq_) + 1ULL;
            if (prevSpan > streamRxCount_) {
                accumulatedLost_ += (prevSpan - streamRxCount_);
            }
            replayMinSeq_ = seq;
            streamRxCount_ = 1;
        } else {
            streamRxCount_ += 1;
        }
        replayMask_ = (shift >= 64U) ? 1ULL : ((replayMask_ << shift) | 1ULL);
        replayMaxSeq_ = seq;
        const uint64_t span = static_cast<uint64_t>(replayMaxSeq_ - replayMinSeq_) + 1ULL;
        const uint64_t curLost = (span > streamRxCount_) ? (span - streamRxCount_) : 0ULL;
        lostSeqPackets_.store(accumulatedLost_ + curLost, std::memory_order_relaxed);
        return true;
    }
    const uint32_t diff = replayMaxSeq_ - seq;
    if (diff >= 64U) {
        return false; // Too old / replayed outside 1.28s window
    }
    const uint64_t bit = 1ULL << diff;
    if ((replayMask_ & bit) != 0ULL) {
        return false; // Duplicate / replayed sequence
    }
    replayMask_ |= bit;
    streamRxCount_ += 1;
    const uint64_t span = static_cast<uint64_t>(replayMaxSeq_ - replayMinSeq_) + 1ULL;
    const uint64_t curLost = (span > streamRxCount_) ? (span - streamRxCount_) : 0ULL;
    lostSeqPackets_.store(accumulatedLost_ + curLost, std::memory_order_relaxed);
    return true;
}

bool UdpStreamSocket::sendAudioFrame(
    const int16_t* pcmStereo,
    uint32_t streamId,
    uint32_t frameSeq,
    int64_t captureTsAnchorMs,
    uint8_t flags,
    uint32_t targetIpv4NetOrder
) noexcept {
    if (sockFd_ < 0) return false;

    UdpAudioPacket rawPkt{};
    encoder_.encodePacket(pcmStereo, streamId, frameSeq, captureTsAnchorMs, flags, rawPkt);
    latestPeakRms_.store(rawPkt.peakRms, std::memory_order_release);

    uint8_t keyCopy[kChaChaKeyBytes]{};
    uint8_t slot = 0;
    bool useEncryption = false;
    {
        std::lock_guard<std::mutex> lock(keyMutex_);
        if (hasAudioKey_) {
            std::memcpy(keyCopy, audioKey_, kChaChaKeyBytes);
            slot = localSenderSlot_;
            useEncryption = true;
        }
    }

    const void* wirePtr = &rawPkt;
    size_t wireLen = sizeof(rawPkt);
    UdpEncryptedAudioPacket encPkt{};

    if (useEncryption) {
        encPkt.header.magic = kMagicSw;
        encPkt.header.verCodec = kVerCodecV3Adpcm;
        encPkt.header.flags = flags;
        encPkt.header.senderSlot = slot;
        encPkt.header.reserved0 = 0;
        encPkt.header.reserved1 = 0;
        encPkt.header.streamId = streamId;
        encPkt.header.frameSeq = frameSeq;

        UdpEncryptedPayloadPlain plain{};
        plain.captureTsHostMs = rawPkt.captureTsHostMs;
        plain.sampleCount = rawPkt.sampleCount;
        plain.adpcmPredL = rawPkt.adpcmPredL;
        plain.adpcmIdxL = rawPkt.adpcmIdxL;
        plain.adpcmPredR = rawPkt.adpcmPredR;
        plain.adpcmIdxR = rawPkt.adpcmIdxR;
        plain.peakRms = rawPkt.peakRms;
        std::memcpy(plain.payload, rawPkt.payload, kAdpcmPayloadBytes);

        uint8_t nonce[kChaChaNonceBytes];
        buildUdpV3Nonce(slot, streamId, frameSeq, nonce);
        ChaCha20Poly1305::seal(
            keyCopy,
            nonce,
            reinterpret_cast<const uint8_t*>(&encPkt.header),
            sizeof(encPkt.header),
            reinterpret_cast<const uint8_t*>(&plain),
            sizeof(plain),
            encPkt.ciphertext,
            encPkt.tag
        );
        ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
        ChaCha20Poly1305::secureZero(&plain, sizeof(plain));

        wirePtr = &encPkt;
        wireLen = sizeof(encPkt);
    }

    sockaddr_in dst{};
    dst.sin_family = AF_INET;
    dst.sin_port = htons(port_);

    if (targetIpv4NetOrder != 0) {
        dst.sin_addr.s_addr = targetIpv4NetOrder;
        return ::sendto(sockFd_, wirePtr, wireLen, 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) > 0;
    }

    std::lock_guard<std::mutex> lock(peersMutex_);
    bool ok = true;
    for (uint32_t ip : peerIpv4s_) {
        dst.sin_addr.s_addr = ip;
        if (::sendto(sockFd_, wirePtr, wireLen, 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) < 0) {
            ok = false;
        }
    }
    return ok;
}

void UdpStreamSocket::rxLoop() noexcept {
    uint8_t rxBuf[1200];
    int16_t decodedPcm[kFrameStereoSamples * 2];

    while (running_.load(std::memory_order_acquire)) {
        sockaddr_in src{};
        socklen_t srcLen = sizeof(src);
        const ssize_t n = ::recvfrom(
            sockFd_, rxBuf, sizeof(rxBuf), 0,
            reinterpret_cast<sockaddr*>(&src), &srcLen
        );
        if (n <= 0) continue;

        if (n == sizeof(UdpPingPacket)) {
            auto* ping = reinterpret_cast<UdpPingPacket*>(rxBuf);
            if (ping->magic == kMagicSw && (ping->verCodec & 0x0F) == kCodecPingPong && ping->flags == 0x10) {
                ping->flags = 0x11;
                ping->t2Ms = OboePlaybackEngine::bootTimeMs();
                ping->t3Ms = OboePlaybackEngine::bootTimeMs();
                ::sendto(sockFd_, ping, sizeof(UdpPingPacket), 0, reinterpret_cast<sockaddr*>(&src), srcLen);
            }
            continue;
        }

        if (n == sizeof(UdpEncryptedAudioPacket)) {
            const auto* encPkt = reinterpret_cast<const UdpEncryptedAudioPacket*>(rxBuf);
            if (encPkt->header.magic != kMagicSw || encPkt->header.verCodec != kVerCodecV3Adpcm) continue;

            const uint32_t expectedStream = activeStreamId_.load(std::memory_order_acquire);
            if (expectedStream != 0 && encPkt->header.streamId != expectedStream) {
                continue;
            }
            if (isAnchor_.load(std::memory_order_acquire)) {
                const uint32_t djIp = activeDjIpv4_.load(std::memory_order_acquire);
                if (djIp == 0 || src.sin_addr.s_addr != djIp) {
                    continue;
                }
            }

            uint8_t keyCopy[kChaChaKeyBytes]{};
            bool keyPresent = false;
            {
                std::lock_guard<std::mutex> lock(keyMutex_);
                if (hasAudioKey_) {
                    std::memcpy(keyCopy, audioKey_, kChaChaKeyBytes);
                    keyPresent = true;
                }
            }
            if (!keyPresent) continue;

            uint8_t nonce[kChaChaNonceBytes];
            buildUdpV3Nonce(
                encPkt->header.senderSlot,
                encPkt->header.streamId,
                encPkt->header.frameSeq,
                nonce
            );
            UdpEncryptedPayloadPlain plain{};
            const bool authOk = ChaCha20Poly1305::open(
                keyCopy,
                nonce,
                reinterpret_cast<const uint8_t*>(&encPkt->header),
                sizeof(encPkt->header),
                encPkt->ciphertext,
                sizeof(encPkt->ciphertext),
                encPkt->tag,
                reinterpret_cast<uint8_t*>(&plain)
            );
            ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
            if (!authOk) {
                authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                continue;
            }
            if (!acceptReplayWindow(encPkt->header.streamId, encPkt->header.senderSlot, encPkt->header.frameSeq)) {
                authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                continue;
            }
            rxPackets_.fetch_add(1, std::memory_order_relaxed);

            if (isAnchor_.load(std::memory_order_acquire)) {
                const uint32_t djIp = activeDjIpv4_.load(std::memory_order_acquire);
                std::lock_guard<std::mutex> lock(peersMutex_);
                sockaddr_in dst{};
                dst.sin_family = AF_INET;
                dst.sin_port = htons(port_);
                for (uint32_t peerIp : peerIpv4s_) {
                    if (peerIp != djIp) {
                        dst.sin_addr.s_addr = peerIp;
                        ::sendto(sockFd_, rxBuf, sizeof(UdpEncryptedAudioPacket), 0,
                                 reinterpret_cast<sockaddr*>(&dst), sizeof(dst));
                    }
                }
            }

            latestPeakRms_.store(plain.peakRms, std::memory_order_release);
            if ((encPkt->header.flags & kFlagSilence) == 0) {
                UdpAudioPacket compatPkt{};
                compatPkt.magic = kMagicSw;
                compatPkt.verCodec = (2U << 4) | kCodecImaAdpcm;
                compatPkt.flags = encPkt->header.flags;
                compatPkt.streamId = encPkt->header.streamId;
                compatPkt.frameSeq = encPkt->header.frameSeq;
                compatPkt.captureTsHostMs = plain.captureTsHostMs;
                compatPkt.sampleCount = plain.sampleCount;
                compatPkt.adpcmPredL = plain.adpcmPredL;
                compatPkt.adpcmIdxL = plain.adpcmIdxL;
                compatPkt.adpcmPredR = plain.adpcmPredR;
                compatPkt.adpcmIdxR = plain.adpcmIdxR;
                compatPkt.peakRms = plain.peakRms;
                std::memcpy(compatPkt.payload, plain.payload, kAdpcmPayloadBytes);
                const size_t frames = ImaAdpcmCodec::decodePacket(compatPkt, decodedPcm);
                if (frames > 0) {
                    ring_.push(decodedPcm, frames * 2, plain.captureTsHostMs);
                }
            }
            ChaCha20Poly1305::secureZero(&plain, sizeof(plain));
            continue;
        }

        // Legacy plaintext v2 fallback only if no v3 room audio key is configured
        if (n == sizeof(UdpAudioPacket)) {
            {
                std::lock_guard<std::mutex> lock(keyMutex_);
                if (hasAudioKey_) continue; // Enforce AEAD when room audio key is active
            }
            const auto* pkt = reinterpret_cast<const UdpAudioPacket*>(rxBuf);
            if (pkt->magic != kMagicSw) continue;

            const uint32_t expectedStream = activeStreamId_.load(std::memory_order_acquire);
            if (expectedStream != 0 && pkt->streamId != expectedStream) {
                continue; // Drop stale-DJ packet during transition (TRD-DJ-02)
            }

            if (isAnchor_.load(std::memory_order_acquire)) {
                const uint32_t djIp = activeDjIpv4_.load(std::memory_order_acquire);
                if (djIp == 0 || src.sin_addr.s_addr != djIp) {
                    continue;
                }
                std::lock_guard<std::mutex> lock(peersMutex_);
                sockaddr_in dst{};
                dst.sin_family = AF_INET;
                dst.sin_port = htons(port_);
                for (uint32_t peerIp : peerIpv4s_) {
                    if (peerIp != djIp) {
                        dst.sin_addr.s_addr = peerIp;
                        ::sendto(sockFd_, rxBuf, sizeof(UdpAudioPacket), 0,
                                 reinterpret_cast<sockaddr*>(&dst), sizeof(dst));
                    }
                }
            }

            rxPackets_.fetch_add(1, std::memory_order_relaxed);
            latestPeakRms_.store(pkt->peakRms, std::memory_order_release);
            if ((pkt->flags & kFlagSilence) == 0) {
                const size_t frames = ImaAdpcmCodec::decodePacket(*pkt, decodedPcm);
                if (frames > 0) {
                    ring_.push(decodedPcm, frames * 2, pkt->captureTsHostMs);
                }
            }
        }
    }
}

} // namespace syncwave
