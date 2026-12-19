#include "JitterClockResampler.hpp"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace syncwave {

void JitterClockResampler::renderAlignedFrames(
    LockFreeRingBuffer& ring,
    int16_t* outStereo,
    size_t numFrames,
    int64_t expectedCaptureHostMs
) noexcept {
    if (ring.consumeFlushIfRequested()) {
        lastL_ = 0;
        lastR_ = 0;
        lastErrMs_.store(0, std::memory_order_relaxed);
    }
    const size_t availFrames = ring.availableToRead() / 2;
    lastRingFillMs_.store(static_cast<int64_t>((availFrames * 1000ULL) / 48000ULL), std::memory_order_relaxed);
    if (availFrames == 0) {
        lastErrMs_.store(0, std::memory_order_relaxed);
        // Comfort fade-to-zero packet loss concealment
        for (size_t i = 0; i < numFrames; ++i) {
            lastL_ = static_cast<int16_t>((lastL_ * 15) >> 4);
            lastR_ = static_cast<int16_t>((lastR_ * 15) >> 4);
            outStereo[2 * i] = lastL_;
            outStereo[2 * i + 1] = lastR_;
        }
        plcFrames_.fetch_add(numFrames, std::memory_order_relaxed);
        return;
    }

    const int64_t headTs = ring.headTimestampMs();
    const int64_t errMs = headTs - expectedCaptureHostMs;
    lastErrMs_.store(errMs, std::memory_order_relaxed);

    // Large negative error (ring behind expected host clock by > 25ms): discard stale frames to catch up
    if (errMs < -25) {
        hardSnaps_.fetch_add(1, std::memory_order_relaxed);
        const size_t skipFrames = static_cast<size_t>(((-errMs) * 48000LL) / 1000LL);
        const size_t maxSkip = availFrames > numFrames ? availFrames - numFrames : 0;
        ring.discard(std::min(skipFrames, maxSkip) * 2);
    } else if (errMs > 25) {
        // Ring is ahead of target playout time (> 25ms early): hold silence briefly
        hardSnaps_.fetch_add(1, std::memory_order_relaxed);
        std::memset(outStereo, 0, numFrames * 2 * sizeof(int16_t));
        lastL_ = 0;
        lastR_ = 0;
        return;
    }

    size_t outIdx = 0;
    while (outIdx < numFrames) {
        int16_t frame[2]{0, 0};
        if (ring.pop(frame, 2) < 2) {
            lastL_ = static_cast<int16_t>((lastL_ * 15) >> 4);
            lastR_ = static_cast<int16_t>((lastR_ * 15) >> 4);
            outStereo[2 * outIdx] = lastL_;
            outStereo[2 * outIdx + 1] = lastR_;
            plcFrames_.fetch_add(1, std::memory_order_relaxed);
            ++outIdx;
            continue;
        }

        ++sampleCounter_;

        // Gentle +-0.5% micro-resampling when drift is 4..25 ms
        if (errMs < -3 && (sampleCounter_ % 200 == 0)) {
            // Ring slightly behind: drop 1 frame per 200 to advance clock smoothly
            resampleDrops_.fetch_add(1, std::memory_order_relaxed);
            continue;
        }
        if (errMs > 3 && (sampleCounter_ % 200 == 0) && outIdx + 1 < numFrames) {
            // Ring slightly early: interpolate 1 extra sample per 200
            outStereo[2 * outIdx] = static_cast<int16_t>((static_cast<int32_t>(lastL_) + frame[0]) >> 1);
            outStereo[2 * outIdx + 1] = static_cast<int16_t>((static_cast<int32_t>(lastR_) + frame[1]) >> 1);
            resampleInserts_.fetch_add(1, std::memory_order_relaxed);
            ++outIdx;
        }

        outStereo[2 * outIdx] = frame[0];
        outStereo[2 * outIdx + 1] = frame[1];
        lastL_ = frame[0];
        lastR_ = frame[1];
        ++outIdx;
    }
}

} // namespace syncwave
