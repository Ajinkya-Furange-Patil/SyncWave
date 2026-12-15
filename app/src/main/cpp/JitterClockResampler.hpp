#pragma once

#include "LockFreeRingBuffer.hpp"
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
    }

private:
    uint32_t sampleCounter_ = 0;
    int16_t lastL_ = 0;
    int16_t lastR_ = 0;
};

} // namespace syncwave
