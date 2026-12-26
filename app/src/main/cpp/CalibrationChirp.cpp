#include "CalibrationChirp.hpp"

#include <algorithm>
#include <cmath>
#include <vector>

namespace syncwave {
namespace {

constexpr double kPi = 3.14159265358979323846;

void buildUnitRef(std::vector<float>& refOut) noexcept {
    refOut.resize(CalibrationChirp::kChirpSamples);
    const double durationSec = static_cast<double>(CalibrationChirp::kChirpSamples) /
        static_cast<double>(CalibrationChirp::kSampleRate);
    const double sweepRate =
        (CalibrationChirp::kEndFreqHz - CalibrationChirp::kStartFreqHz) / durationSec;
    const double denom = static_cast<double>(CalibrationChirp::kChirpSamples - 1);

    for (size_t i = 0; i < CalibrationChirp::kChirpSamples; ++i) {
        const double t = static_cast<double>(i) / static_cast<double>(CalibrationChirp::kSampleRate);
        const double phase = 2.0 * kPi * (CalibrationChirp::kStartFreqHz * t + 0.5 * sweepRate * t * t);
        const double hann = 0.5 * (1.0 - std::cos((2.0 * kPi * static_cast<double>(i)) / denom));
        refOut[i] = static_cast<float>(hann * std::sin(phase));
    }
}

} // namespace

void CalibrationChirp::generateReferenceChirp(int16_t* outMono, size_t maxSamples) noexcept {
    if (!outMono || maxSamples == 0) return;
    std::vector<float> unit;
    buildUnitRef(unit);
    const size_t count = std::min(maxSamples, unit.size());
    for (size_t i = 0; i < count; ++i) {
        outMono[i] = static_cast<int16_t>(unit[i] * 14000.0f);
    }
}

ChirpDetectionResult CalibrationChirp::detectChirpOffset(
    const int16_t* recordedMono,
    size_t recordedSamples,
    int32_t expectedStartSample
) noexcept {
    ChirpDetectionResult res{};
    if (!recordedMono || recordedSamples < kChirpSamples + 16) {
        return res;
    }

    std::vector<float> unit;
    buildUnitRef(unit);

    const size_t searchMax = recordedSamples - kChirpSamples;
    constexpr size_t kCoarseStep = 8;

    size_t bestCoarseIdx = 0;
    double bestCoarseScore = -1.0;
    double scoreAccum = 0.0;
    size_t binCount = 0;

    for (size_t lag = 0; lag <= searchMax; lag += kCoarseStep) {
        double corr = 0.0;
        for (size_t j = 0; j < kChirpSamples; j += 4) {
            corr += static_cast<double>(recordedMono[lag + j]) * static_cast<double>(unit[j]);
        }
        const double absCorr = std::abs(corr);
        scoreAccum += absCorr;
        binCount += 1;
        if (absCorr > bestCoarseScore) {
            bestCoarseScore = absCorr;
            bestCoarseIdx = lag;
        }
    }

    if (binCount == 0 || bestCoarseScore <= 1.0) {
        return res;
    }

    // Fine single-sample refinement around coarse matched peak
    const size_t fineStart = (bestCoarseIdx > 24) ? (bestCoarseIdx - 24) : 0;
    const size_t fineEnd = std::min(searchMax, bestCoarseIdx + 24);
    size_t bestFineIdx = bestCoarseIdx;
    double bestFineScore = -1.0;
    double fineMeanAccum = 0.0;
    size_t fineCount = 0;

    for (size_t lag = fineStart; lag <= fineEnd; ++lag) {
        double corr = 0.0;
        for (size_t j = 0; j < kChirpSamples; j += 2) {
            corr += static_cast<double>(recordedMono[lag + j]) * static_cast<double>(unit[j]);
        }
        const double absCorr = std::abs(corr);
        fineMeanAccum += absCorr;
        fineCount += 1;
        if (absCorr > bestFineScore) {
            bestFineScore = absCorr;
            bestFineIdx = lag;
        }
    }

    // Compare fine peak normalized per tap against coarse background floor
    const double normalizedCoarseFloor = (scoreAccum / static_cast<double>(binCount)) /
        static_cast<double>(kChirpSamples / 4);
    const double normalizedFinePeak = bestFineScore / static_cast<double>(kChirpSamples / 2);
    const float confidence = static_cast<float>(
        normalizedFinePeak / std::max(1.0, normalizedCoarseFloor)
    );
    (void)fineMeanAccum;
    (void)fineCount;

    res.peakSampleIndex = static_cast<int32_t>(bestFineIdx);
    res.confidenceRatio = confidence;
    res.measuredOffsetMs = static_cast<float>(res.peakSampleIndex - expectedStartSample) *
        (1000.0f / static_cast<float>(kSampleRate));
    return res;
}

} // namespace syncwave
