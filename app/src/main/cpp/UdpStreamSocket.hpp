#pragma once

#include "ChaCha20Poly1305.hpp"
#include "ImaAdpcmCodec.hpp"
#include "LockFreeRingBuffer.hpp"
#include "OpusCodec.hpp"
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>

namespace syncwave {

class UdpStreamSocket {
public:
    explicit UdpStreamSocket(LockFreeRingBuffer& ring) noexcept;
    ~UdpStreamSocket();

    bool start(uint16_t bindPort, bool isAnchor) noexcept;
    void stop() noexcept;

    void setPeerTargets(const std::vector<uint32_t>& ipv4NetworkOrder) noexcept;
    void setRelaySource(uint32_t activeDjIpv4NetOrder, uint32_t activeStreamId) noexcept;
    void setExpectedStreamId(uint32_t streamId) noexcept;
    void setAudioKey(const uint8_t* keyBytes, size_t keyLen, uint8_t senderSlot) noexcept;
    void setAudioCodec(bool useOpus, int32_t bitrateBps) noexcept;

    bool sendAudioFrame(
        const int16_t* pcmStereo,
        uint32_t streamId,
        uint32_t frameSeq,
        int64_t captureTsAnchorMs,
        uint8_t flags,
        uint32_t targetIpv4NetOrder = 0
    ) noexcept;

    uint16_t latestPeakRms() const noexcept {
        return latestPeakRms_.load(std::memory_order_acquire);
    }

    uint64_t rxPackets() const noexcept {
        return rxPackets_.load(std::memory_order_relaxed);
    }

    uint64_t lostSeqPackets() const noexcept {
        return lostSeqPackets_.load(std::memory_order_relaxed);
    }

    uint64_t authRejectPackets() const noexcept {
        return authRejectPackets_.load(std::memory_order_relaxed);
    }

    uint8_t activeCodecMode() const noexcept {
        return activeCodecMode_.load(std::memory_order_relaxed);
    }

    int32_t activeBitrateBps() const noexcept {
        return activeBitrateBps_.load(std::memory_order_relaxed);
    }

    int32_t estimatedSnrTenthsDb() const noexcept {
        return estimatedSnrTenthsDb_.load(std::memory_order_relaxed);
    }

private:
    void rxLoop() noexcept;
    bool acceptReplayWindow(uint32_t streamId, uint8_t senderSlot, uint32_t seq) noexcept;
    static OpusCodec::BitrateMode toOpusBitrateMode(int32_t bitrateBps) noexcept;

    LockFreeRingBuffer& ring_;
    ImaAdpcmCodec encoder_;
    std::mutex codecMutex_;
    std::unique_ptr<OpusCodec::Encoder> opusEncoder_;
    std::unique_ptr<OpusCodec::Decoder> opusProbeDecoder_;
    std::unique_ptr<OpusCodec::Decoder> opusRxDecoder_;
    std::atomic<bool> useOpus_{false};
    std::atomic<int32_t> opusBitrateBps_{128000};
    std::atomic<uint8_t> activeCodecMode_{kCodecImaAdpcm};
    std::atomic<int32_t> activeBitrateBps_{384000};
    std::atomic<int32_t> estimatedSnrTenthsDb_{380};

    int sockFd_ = -1;
    uint16_t port_ = 45454;
    std::atomic<bool> running_{false};
    std::atomic<bool> isAnchor_{false};
    std::atomic<uint32_t> activeDjIpv4_{0};
    std::atomic<uint32_t> activeStreamId_{0};
    std::atomic<uint16_t> latestPeakRms_{0};

    std::mutex keyMutex_;
    bool hasAudioKey_ = false;
    uint8_t audioKey_[kChaChaKeyBytes]{};
    uint8_t localSenderSlot_ = 0;

    // Sliding 64-frame replay detector per active (streamId, senderSlot)
    uint32_t replayStreamId_ = 0;
    uint8_t replaySenderSlot_ = 255;
    uint32_t replayMinSeq_ = 0;
    uint32_t replayMaxSeq_ = 0;
    uint64_t replayMask_ = 0;
    uint64_t streamRxCount_ = 0;
    uint64_t accumulatedLost_ = 0;

    uint32_t lastOpusStreamId_ = 0;
    uint32_t lastOpusSeq_ = 0;
    int64_t lastOpusTsMs_ = 0;

    std::atomic<uint64_t> rxPackets_{0};
    std::atomic<uint64_t> lostSeqPackets_{0};
    std::atomic<uint64_t> authRejectPackets_{0};

    std::mutex peersMutex_;
    std::vector<uint32_t> peerIpv4s_;
    std::thread rxThread_;
};

} // namespace syncwave
