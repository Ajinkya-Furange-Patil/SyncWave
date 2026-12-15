#pragma once

#include "ImaAdpcmCodec.hpp"
#include "LockFreeRingBuffer.hpp"
#include <atomic>
#include <cstdint>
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

private:
    void rxLoop() noexcept;

    LockFreeRingBuffer& ring_;
    ImaAdpcmCodec encoder_;
    int sockFd_ = -1;
    uint16_t port_ = 45454;
    std::atomic<bool> running_{false};
    std::atomic<bool> isAnchor_{false};
    std::atomic<uint32_t> activeDjIpv4_{0};
    std::atomic<uint32_t> activeStreamId_{0};
    std::atomic<uint16_t> latestPeakRms_{0};

    std::mutex peersMutex_;
    std::vector<uint32_t> peerIpv4s_;
    std::thread rxThread_;
};

} // namespace syncwave
