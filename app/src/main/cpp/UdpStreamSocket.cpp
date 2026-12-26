#include "UdpStreamSocket.hpp"
#include "OboePlaybackEngine.hpp"

#include <algorithm>
#include <arpa/inet.h>
#include <cmath>
#include <cstring>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

namespace syncwave {
namespace {

inline void buildUdpV3Nonce(
    uint8_t senderSlot,
    uint8_t verCodec,
    uint32_t streamId,
    uint32_t frameSeq,
    uint8_t nonce[kChaChaNonceBytes]
) noexcept {
    nonce[0] = senderSlot;
    nonce[1] = verCodec;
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

inline uint16_t computePeakAbs(const int16_t* pcmStereo) noexcept {
    uint16_t peak = 0;
    for (size_t i = 0; i < kFrameStereoSamples * 2; ++i) {
        const int32_t v = pcmStereo[i];
        const uint16_t mag = static_cast<uint16_t>(v < 0 ? -v : v);
        if (mag > peak) peak = mag;
    }
    return peak;
}

inline int32_t measureSnrTenthsDb(const int16_t* refPcm, const int16_t* decPcm) noexcept {
    double sigSq = 0.0;
    double errSq = 0.0;
    for (size_t i = 0; i < kFrameStereoSamples * 2; ++i) {
        const double s = static_cast<double>(refPcm[i]);
        const double e = s - static_cast<double>(decPcm[i]);
        sigSq += s * s;
        errSq += e * e;
    }
    if (sigSq < 1e6) return 400;
    const double snrDb = 10.0 * std::log10(sigSq / std::max(1.0, errSq));
    const int32_t tenths = static_cast<int32_t>(std::round(snrDb * 10.0));
    return std::max(180, std::min(750, tenths));
}

} // namespace

UdpStreamSocket::UdpStreamSocket(LockFreeRingBuffer& ring) noexcept
    : ring_(ring) {}

UdpStreamSocket::~UdpStreamSocket() {
    stop();
    ChaCha20Poly1305::secureZero(audioKey_, sizeof(audioKey_));
}

OpusCodec::BitrateMode UdpStreamSocket::toOpusBitrateMode(int32_t bitrateBps) noexcept {
    if (bitrateBps <= 64000) return OpusCodec::BitrateMode::ULTRA_LOW;
    if (bitrateBps <= 96000) return OpusCodec::BitrateMode::LOW;
    if (bitrateBps >= 160000) return OpusCodec::BitrateMode::HIGH;
    return OpusCodec::BitrateMode::MEDIUM;
}

void UdpStreamSocket::setAudioCodec(bool useOpus, int32_t bitrateBps) noexcept {
    const auto mode = toOpusBitrateMode(bitrateBps);
    const int32_t clampedBps = static_cast<int32_t>(mode);
    useOpus_.store(useOpus, std::memory_order_release);
    opusBitrateBps_.store(clampedBps, std::memory_order_release);

    std::lock_guard<std::mutex> lock(codecMutex_);
    if (useOpus) {
        if (!opusEncoder_) {
            opusEncoder_ = OpusCodec::Encoder::create(mode, 5);
        } else {
            opusEncoder_->setBitrate(mode);
        }
        if (!opusProbeDecoder_) {
            opusProbeDecoder_ = OpusCodec::Decoder::create();
        }
        if (opusEncoder_) {
            activeCodecMode_.store(kCodecOpus, std::memory_order_relaxed);
            activeBitrateBps_.store(clampedBps, std::memory_order_relaxed);
        }
    } else {
        activeCodecMode_.store(kCodecImaAdpcm, std::memory_order_relaxed);
        activeBitrateBps_.store(384000, std::memory_order_relaxed);
    }
}

bool UdpStreamSocket::start(uint16_t bindPort, bool isAnchor) noexcept {
    stop();
    port_ = bindPort;
    isAnchor_.store(isAnchor, std::memory_order_release);
    encoder_.reset();
    {
        std::lock_guard<std::mutex> lock(codecMutex_);
        if (useOpus_.load(std::memory_order_acquire)) {
            const auto mode = toOpusBitrateMode(opusBitrateBps_.load(std::memory_order_acquire));
            if (!opusEncoder_) opusEncoder_ = OpusCodec::Encoder::create(mode, 5);
            if (!opusProbeDecoder_) opusProbeDecoder_ = OpusCodec::Decoder::create();
        }
        if (!opusRxDecoder_) {
            opusRxDecoder_ = OpusCodec::Decoder::create();
        }
    }
    replayStreamId_ = 0;
    replaySenderSlot_ = 255;
    replayMinSeq_ = 0;
    replayMaxSeq_ = 0;
    replayMask_ = 0;
    streamRxCount_ = 0;
    accumulatedLost_ = 0;
    lastOpusStreamId_ = 0;
    lastOpusSeq_ = 0;
    lastOpusTsMs_ = 0;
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
    tv.tv_usec = 200000;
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
        return false;
    }
    const uint64_t bit = 1ULL << diff;
    if ((replayMask_ & bit) != 0ULL) {
        return false;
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
    if (sockFd_ < 0 || !pcmStereo) return false;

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

    // Encrypted High-Quality Opus Path (Phase 10.1)
    if (useEncryption && useOpus_.load(std::memory_order_acquire)) {
        uint8_t opusBuf[kMaxOpusPayloadBytes]{};
        int opusBytes = -1;
        uint16_t peakRms = computePeakAbs(pcmStereo);
        latestPeakRms_.store(peakRms, std::memory_order_release);

        {
            std::lock_guard<std::mutex> lock(codecMutex_);
            if (!opusEncoder_) {
                opusEncoder_ = OpusCodec::Encoder::create(
                    toOpusBitrateMode(opusBitrateBps_.load(std::memory_order_acquire)),
                    5
                );
            }
            if (opusEncoder_) {
                opusBytes = opusEncoder_->encode(pcmStereo, opusBuf, static_cast<int>(sizeof(opusBuf)));
                if (opusBytes > 0 && (frameSeq % 25U) == 0U && peakRms > 150) {
                    if (!opusProbeDecoder_) {
                        opusProbeDecoder_ = OpusCodec::Decoder::create();
                    }
                    if (opusProbeDecoder_) {
                        int16_t probePcm[kFrameStereoSamples * 2];
                        if (opusProbeDecoder_->decode(opusBuf, opusBytes, probePcm, kFrameStereoSamples) == static_cast<int>(kFrameStereoSamples)) {
                            estimatedSnrTenthsDb_.store(measureSnrTenthsDb(pcmStereo, probePcm), std::memory_order_relaxed);
                        }
                    }
                }
            }
        }

        if (opusBytes > 0 && opusBytes <= static_cast<int>(kMaxOpusPayloadBytes)) {
            activeCodecMode_.store(kCodecOpus, std::memory_order_relaxed);
            activeBitrateBps_.store(opusBitrateBps_.load(std::memory_order_acquire), std::memory_order_relaxed);

            uint8_t wireBuf[sizeof(UdpEncryptedHeader) + kOpusPlainHeaderBytes + kMaxOpusPayloadBytes + kUdpV3TagBytes]{};
            auto* hdr = reinterpret_cast<UdpEncryptedHeader*>(wireBuf);
            hdr->magic = kMagicSw;
            hdr->verCodec = kVerCodecV3Opus;
            hdr->flags = flags;
            hdr->senderSlot = slot;
            hdr->reserved0 = 0;
            hdr->reserved1 = 0;
            hdr->streamId = streamId;
            hdr->frameSeq = frameSeq;

            uint8_t plainBuf[kOpusPlainHeaderBytes + kMaxOpusPayloadBytes]{};
            auto* pHdr = reinterpret_cast<UdpOpusPayloadHeader*>(plainBuf);
            pHdr->captureTsHostMs = captureTsAnchorMs;
            pHdr->peakRms = peakRms;
            pHdr->opusPayloadBytes = static_cast<uint16_t>(opusBytes);
            std::memcpy(plainBuf + kOpusPlainHeaderBytes, opusBuf, static_cast<size_t>(opusBytes));
            const size_t plainLen = kOpusPlainHeaderBytes + static_cast<size_t>(opusBytes);

            uint8_t nonce[kChaChaNonceBytes];
            buildUdpV3Nonce(slot, kVerCodecV3Opus, streamId, frameSeq, nonce);
            ChaCha20Poly1305::seal(
                keyCopy,
                nonce,
                wireBuf,
                sizeof(UdpEncryptedHeader),
                plainBuf,
                plainLen,
                wireBuf + sizeof(UdpEncryptedHeader),
                wireBuf + sizeof(UdpEncryptedHeader) + plainLen
            );
            ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
            ChaCha20Poly1305::secureZero(plainBuf, plainLen);

            const size_t wireLen = sizeof(UdpEncryptedHeader) + plainLen + kUdpV3TagBytes;
            sockaddr_in dst{};
            dst.sin_family = AF_INET;
            dst.sin_port = htons(port_);
            if (targetIpv4NetOrder != 0) {
                dst.sin_addr.s_addr = targetIpv4NetOrder;
                return ::sendto(sockFd_, wireBuf, wireLen, 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) > 0;
            }
            std::lock_guard<std::mutex> lock(peersMutex_);
            bool ok = true;
            for (uint32_t ip : peerIpv4s_) {
                dst.sin_addr.s_addr = ip;
                if (::sendto(sockFd_, wireBuf, wireLen, 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) < 0) {
                    ok = false;
                }
            }
            return ok;
        }
    }

    // Default Ultra-Low CPU IMA ADPCM Path
    UdpAudioPacket rawPkt{};
    encoder_.encodePacket(pcmStereo, streamId, frameSeq, captureTsAnchorMs, flags, rawPkt);
    latestPeakRms_.store(rawPkt.peakRms, std::memory_order_release);
    activeCodecMode_.store(kCodecImaAdpcm, std::memory_order_relaxed);
    activeBitrateBps_.store(384000, std::memory_order_relaxed);

    if ((frameSeq % 25U) == 0U && rawPkt.peakRms > 150) {
        int16_t probePcm[kFrameStereoSamples * 2];
        if (ImaAdpcmCodec::decodePacket(rawPkt, probePcm) == kFrameStereoSamples) {
            estimatedSnrTenthsDb_.store(measureSnrTenthsDb(pcmStereo, probePcm), std::memory_order_relaxed);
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
        buildUdpV3Nonce(slot, kVerCodecV3Adpcm, streamId, frameSeq, nonce);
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
    } else {
        ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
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

        // Check v3 encrypted header packets (ADPCM 1010 B OR variable Opus v3)
        if (n >= static_cast<ssize_t>(sizeof(UdpEncryptedHeader) + kUdpV3TagBytes)) {
            const auto* hdr = reinterpret_cast<const UdpEncryptedHeader*>(rxBuf);
            if (hdr->magic == kMagicSw &&
                (hdr->verCodec == kVerCodecV3Opus ||
                 (hdr->verCodec == kVerCodecV3Adpcm && n == static_cast<ssize_t>(sizeof(UdpEncryptedAudioPacket))))
            ) {
                const uint32_t expectedStream = activeStreamId_.load(std::memory_order_acquire);
                if (expectedStream != 0 && hdr->streamId != expectedStream) {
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

                const size_t cipherLen = static_cast<size_t>(n) - sizeof(UdpEncryptedHeader) - kUdpV3TagBytes;
                uint8_t nonce[kChaChaNonceBytes];
                buildUdpV3Nonce(hdr->senderSlot, hdr->verCodec, hdr->streamId, hdr->frameSeq, nonce);

                if (hdr->verCodec == kVerCodecV3Opus) {
                    if (cipherLen <= kOpusPlainHeaderBytes ||
                        cipherLen > kOpusPlainHeaderBytes + kMaxOpusPayloadBytes) {
                        ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
                        authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                        continue;
                    }
                    uint8_t plainBuf[kOpusPlainHeaderBytes + kMaxOpusPayloadBytes]{};
                    const bool authOk = ChaCha20Poly1305::open(
                        keyCopy,
                        nonce,
                        rxBuf,
                        sizeof(UdpEncryptedHeader),
                        rxBuf + sizeof(UdpEncryptedHeader),
                        cipherLen,
                        rxBuf + sizeof(UdpEncryptedHeader) + cipherLen,
                        plainBuf
                    );
                    ChaCha20Poly1305::secureZero(keyCopy, sizeof(keyCopy));
                    if (!authOk) {
                        authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                        continue;
                    }

                    const auto* pHdr = reinterpret_cast<const UdpOpusPayloadHeader*>(plainBuf);
                    if (pHdr->opusPayloadBytes == 0 ||
                        kOpusPlainHeaderBytes + static_cast<size_t>(pHdr->opusPayloadBytes) != cipherLen) {
                        ChaCha20Poly1305::secureZero(plainBuf, cipherLen);
                        authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                        continue;
                    }
                    if (!acceptReplayWindow(hdr->streamId, hdr->senderSlot, hdr->frameSeq)) {
                        ChaCha20Poly1305::secureZero(plainBuf, cipherLen);
                        authRejectPackets_.fetch_add(1, std::memory_order_relaxed);
                        continue;
                    }

                    rxPackets_.fetch_add(1, std::memory_order_relaxed);
                    activeCodecMode_.store(kCodecOpus, std::memory_order_relaxed);
                    const int32_t approxBps = static_cast<int32_t>(pHdr->opusPayloadBytes) * 400; // bytes * 8 * 50fps
                    activeBitrateBps_.store(approxBps, std::memory_order_relaxed);

                    if (isAnchor_.load(std::memory_order_acquire)) {
                        const uint32_t djIp = activeDjIpv4_.load(std::memory_order_acquire);
                        std::lock_guard<std::mutex> lock(peersMutex_);
                        sockaddr_in dst{};
                        dst.sin_family = AF_INET;
                        dst.sin_port = htons(port_);
                        for (uint32_t peerIp : peerIpv4s_) {
                            if (peerIp != djIp) {
                                dst.sin_addr.s_addr = peerIp;
                                ::sendto(sockFd_, rxBuf, static_cast<size_t>(n), 0,
                                         reinterpret_cast<sockaddr*>(&dst), sizeof(dst));
                            }
                        }
                    }

                    latestPeakRms_.store(pHdr->peakRms, std::memory_order_release);
                    if ((hdr->flags & kFlagSilence) == 0) {
                        std::lock_guard<std::mutex> lock(codecMutex_);
                        if (!opusRxDecoder_) {
                            opusRxDecoder_ = OpusCodec::Decoder::create();
                        }
                        if (opusRxDecoder_) {
                            if (hdr->streamId == lastOpusStreamId_ && hdr->frameSeq == lastOpusSeq_ + 2U) {
                                const int plcSamples = opusRxDecoder_->decodeLost(decodedPcm, kFrameStereoSamples);
                                if (plcSamples > 0) {
                                    ring_.push(decodedPcm, static_cast<size_t>(plcSamples) * 2, lastOpusTsMs_ + 20);
                                }
                            }
                            const int frames = opusRxDecoder_->decode(
                                plainBuf + kOpusPlainHeaderBytes,
                                static_cast<int>(pHdr->opusPayloadBytes),
                                decodedPcm,
                                kFrameStereoSamples
                            );
                            if (frames > 0) {
                                ring_.push(decodedPcm, static_cast<size_t>(frames) * 2, pHdr->captureTsHostMs);
                            }
                            lastOpusStreamId_ = hdr->streamId;
                            lastOpusSeq_ = hdr->frameSeq;
                            lastOpusTsMs_ = pHdr->captureTsHostMs;
                        }
                    }
                    ChaCha20Poly1305::secureZero(plainBuf, cipherLen);
                    continue;
                }

                // Encrypted IMA ADPCM v3
                const auto* encPkt = reinterpret_cast<const UdpEncryptedAudioPacket*>(rxBuf);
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
                activeCodecMode_.store(kCodecImaAdpcm, std::memory_order_relaxed);
                activeBitrateBps_.store(384000, std::memory_order_relaxed);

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
        }

        // Legacy plaintext v2 fallback only if no v3 room audio key is configured
        if (n == sizeof(UdpAudioPacket)) {
            {
                std::lock_guard<std::mutex> lock(keyMutex_);
                if (hasAudioKey_) continue;
            }
            const auto* pkt = reinterpret_cast<const UdpAudioPacket*>(rxBuf);
            if (pkt->magic != kMagicSw) continue;

            const uint32_t expectedStream = activeStreamId_.load(std::memory_order_acquire);
            if (expectedStream != 0 && pkt->streamId != expectedStream) {
                continue;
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
            activeCodecMode_.store(kCodecImaAdpcm, std::memory_order_relaxed);
            activeBitrateBps_.store(384000, std::memory_order_relaxed);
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
