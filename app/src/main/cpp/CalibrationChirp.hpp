#pragma once

#include <cstddef>
#include <cstdint>

namespace syncwave {

struct ChirpDetectionResult {
    int32_t peakSampleIndex = -1;
    float confidenceRatio = 0.0f;
    float measuredOffsetMs = 0.0f;
};

class CalibrationChirp {
public:
    static constexpr int32_t kSampleRate = 48000;
    static constexpr size_t kChirpSamples = 11520; // 240 ms LFM 1kHz -> 4kHz sweep
    static constexpr double kStartFreqHz = 1000.0;
    static constexpr double kEndFreqHz = 4000.0;

    static void generateReferenceChirp(int16_t* outMono, size_t maxSamples) noexcept;

    /**
     * Cross-correlates [recordedMono] against the canonical LFM chirp using coarse-to-fine
     * matched filtering. [expectedStartSample] shifts measuredOffsetMs so 0 means on-time.
     */
    static ChirpDetectionResult detectChirpOffset(
        const int16_t* recordedMono,
        size_t recordedSamples,
        int32_t expectedStartSample = 0
    ) noexcept;
};

} // namespace syncwave
