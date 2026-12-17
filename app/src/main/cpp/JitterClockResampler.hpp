#pragma once

#include "LockFreeRingBuffer.hpp"
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace syncwave {

class JitterClockResampler {
public:
    // Renders requested stereo frames from ringBuffer aligned to expectedCaptureHostMs (TRD-SYNC-05)
    void renderAlignedFrames(
        LockFreeRingBuffer& ring,
        int16_t* outStereo,
        size_t numFrames,
        int64_t expectedCaptureHostMs
    ) noexcept;

    void reset() noexcept {
        sampleCounter_ = 0;
        lastL_ = 0;
        lastR_ = 0;
        lastErrMs_.store(0, std::memory_order_relaxed);
        lastRingFillMs_.store(0, std::memory_order_relaxed);
        resampleDrops_.store(0, std::memory_order_relaxed);
        resampleInserts_.store(0, std::memory_order_relaxed);
        hardSnaps_.store(0, std::memory_order_relaxed);
        plcFrames_.store(0, std::memory_order_relaxed);
    }

    int64_t lastErrMs() const noexcept { return lastErrMs_.load(std::memory_order_relaxed); }
    int64_t lastRingFillMs() const noexcept { return lastRingFillMs_.load(std::memory_order_relaxed); }
    uint64_t resampleDrops() const noexcept { return resampleDrops_.load(std::memory_order_relaxed); }
    uint64_t resampleInserts() const noexcept { return resampleInserts_.load(std::memory_order_relaxed); }
    uint64_t hardSnaps() const noexcept { return hardSnaps_.load(std::memory_order_relaxed); }
    uint64_t plcFrames() const noexcept { return plcFrames_.load(std::memory_order_relaxed); }

private:
    uint32_t sampleCounter_ = 0;
    int16_t lastL_ = 0;
    int16_t lastR_ = 0;
    std::atomic<int64_t> lastErrMs_{0};
    std::atomic<int64_t> lastRingFillMs_{0};
    std::atomic<uint64_t> resampleDrops_{0};
    std::atomic<uint64_t> resampleInserts_{0};
    std::atomic<uint64_t> hardSnaps_{0};
    std::atomic<uint64_t> plcFrames_{0};
};

} // namespace syncwave
