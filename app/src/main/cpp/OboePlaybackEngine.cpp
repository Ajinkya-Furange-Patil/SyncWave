#include "OboePlaybackEngine.hpp"

#include <algorithm>
#include <time.h>

namespace syncwave {

OboePlaybackEngine::OboePlaybackEngine(LockFreeRingBuffer& ring) noexcept
    : ring_(ring) {}

OboePlaybackEngine::~OboePlaybackEngine() {
    stop();
}

int64_t OboePlaybackEngine::bootTimeMs() noexcept {
    struct timespec ts{};
    clock_gettime(CLOCK_BOOTTIME, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000LL + static_cast<int64_t>(ts.tv_nsec) / 1000000LL;
}

bool OboePlaybackEngine::start() noexcept {
    if (running_.load(std::memory_order_acquire)) {
        return true;
    }

    resampler_.reset();
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setSampleRate(48000)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium) // TRD-AUDIO-10
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setFormat(oboe::AudioFormat::I16)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    const oboe::Result openRes = builder.openStream(stream_);
    if (openRes != oboe::Result::OK || !stream_) {
        return false;
    }

    const oboe::Result startRes = stream_->requestStart();
    if (startRes != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }

    running_.store(true, std::memory_order_release);
    return true;
}

void OboePlaybackEngine::stop() noexcept {
    running_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
}

void OboePlaybackEngine::setSyncParams(
    int64_t thetaMs,
    int32_t jitterMs,
    int32_t userOffsetMs
) noexcept {
    thetaMs_.store(thetaMs, std::memory_order_release);
    jitterMs_.store(jitterMs, std::memory_order_release);
    userOffsetMs_.store(userOffsetMs, std::memory_order_release);
}

void OboePlaybackEngine::setGain(float gain) noexcept {
    gain_.store(std::max(0.0f, std::min(1.0f, gain)), std::memory_order_release);
}

void OboePlaybackEngine::setZoneRole(int32_t roleCode) noexcept {
    const int32_t clamped = std::max(0, std::min(3, roleCode));
    zoneRole_.store(clamped, std::memory_order_release);
}

oboe::DataCallbackResult OboePlaybackEngine::onAudioReady(
    oboe::AudioStream* /*oboeStream*/,
    void* audioData,
    int32_t numFrames
) {
    auto* out = static_cast<int16_t*>(audioData);
    const int64_t nowLocalMs = bootTimeMs();
    const int64_t theta = thetaMs_.load(std::memory_order_acquire);
    const int64_t jitter = jitterMs_.load(std::memory_order_acquire);
    const int64_t userOffset = userOffsetMs_.load(std::memory_order_acquire);

    const int64_t expectedCaptureHostMs = nowLocalMs - theta - jitter - userOffset;
    resampler_.renderAlignedFrames(ring_, out, static_cast<size_t>(numFrames), expectedCaptureHostMs);

    const int32_t role = zoneRole_.load(std::memory_order_acquire);
    if (role == 1) { // LEFT speaker zone
        for (int32_t i = 0; i < numFrames; ++i) {
            out[2 * i + 1] = out[2 * i];
        }
    } else if (role == 2) { // RIGHT speaker zone
        for (int32_t i = 0; i < numFrames; ++i) {
            out[2 * i] = out[2 * i + 1];
        }
    } else if (role == 3) { // MONO sum
        for (int32_t i = 0; i < numFrames; ++i) {
            const int16_t mid = static_cast<int16_t>(
                (static_cast<int32_t>(out[2 * i]) + static_cast<int32_t>(out[2 * i + 1])) / 2
            );
            out[2 * i] = mid;
            out[2 * i + 1] = mid;
        }
    }

    const float g = gain_.load(std::memory_order_acquire);
    if (g < 0.999f) {
        const int32_t total = numFrames * 2;
        for (int32_t i = 0; i < total; ++i) {
            out[i] = static_cast<int16_t>(static_cast<float>(out[i]) * g);
        }
    }
    return oboe::DataCallbackResult::Continue;
}

void OboePlaybackEngine::onErrorAfterClose(
    oboe::AudioStream* /*oboeStream*/,
    oboe::Result error
) {
    if (error == oboe::Result::ErrorDisconnected && running_.load(std::memory_order_acquire)) {
        running_.store(false, std::memory_order_release);
        start();
    }
}

} // namespace syncwave
