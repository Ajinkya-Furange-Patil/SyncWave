#pragma once

#include "JitterClockResampler.hpp"
#include "LockFreeRingBuffer.hpp"
#include <atomic>
#include <cstdint>
#include <memory>
#include <oboe/Oboe.h>

namespace syncwave {

class OboePlaybackEngine : public oboe::AudioStreamDataCallback,
                           public oboe::AudioStreamErrorCallback {
public:
    explicit OboePlaybackEngine(LockFreeRingBuffer& ring) noexcept;
    ~OboePlaybackEngine() override;

    bool start() noexcept;
    void stop() noexcept;

    void setSyncParams(int64_t thetaMs, int32_t jitterMs, int32_t userOffsetMs) noexcept;
    void setGain(float gain) noexcept;

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* oboeStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* oboeStream, oboe::Result error) override;

    static int64_t bootTimeMs() noexcept;

    const JitterClockResampler& resampler() const noexcept { return resampler_; }
    bool isRunning() const noexcept { return running_.load(std::memory_order_acquire); }

private:
    LockFreeRingBuffer& ring_;
    JitterClockResampler resampler_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<int64_t> thetaMs_{0};
    std::atomic<int32_t> jitterMs_{50};
    std::atomic<int32_t> userOffsetMs_{0};
    std::atomic<float> gain_{1.0f};
    std::atomic<bool> running_{false};
};

} // namespace syncwave
