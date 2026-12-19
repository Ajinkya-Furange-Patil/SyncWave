#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace syncwave {

// Fixed 256 KB SPSC lock-free ring buffer (131,072 int16 samples = 65,536 stereo frames ~ 1.36s @ 48kHz)
class LockFreeRingBuffer {
public:
    static constexpr size_t kCapacitySamples = 131072; // 256 KB
    static constexpr size_t kMask = kCapacitySamples - 1;

    LockFreeRingBuffer() noexcept {
        std::memset(buffer_, 0, sizeof(buffer_));
    }

    void reset() noexcept {
        readIdx_.store(0, std::memory_order_release);
        writeIdx_.store(0, std::memory_order_release);
        headTimestampUs_.store(0, std::memory_order_release);
        consumerSubMsMod_ = 0;
        flushRequested_.store(false, std::memory_order_release);
    }

    void requestConsumerFlush() noexcept {
        flushRequested_.store(true, std::memory_order_release);
    }

    // SPSC-safe: only the consumer audio thread advances readIdx_ to writeIdx_.
    bool consumeFlushIfRequested() noexcept {
        if (!flushRequested_.exchange(false, std::memory_order_acq_rel)) {
            return false;
        }
        const size_t w = writeIdx_.load(std::memory_order_acquire);
        readIdx_.store(w, std::memory_order_release);
        headTimestampUs_.store(0, std::memory_order_release);
        consumerSubMsMod_ = 0;
        return true;
    }

    size_t availableToRead() const noexcept {
        const size_t w = writeIdx_.load(std::memory_order_acquire);
        const size_t r = readIdx_.load(std::memory_order_acquire);
        return w - r;
    }

    size_t availableToWrite() const noexcept {
        return kCapacitySamples - availableToRead();
    }

    size_t push(const int16_t* data, size_t sampleCount, int64_t packetStartHostTsMs) noexcept {
        const size_t freeSamples = availableToWrite();
        const size_t toWrite = sampleCount < freeSamples ? sampleCount : freeSamples;
        if (toWrite == 0) return 0;

        const size_t w = writeIdx_.load(std::memory_order_relaxed);
        if (availableToRead() == 0) {
            headTimestampUs_.store(packetStartHostTsMs * 1000LL, std::memory_order_release);
            consumerSubMsMod_ = 0;
        }

        const size_t firstPart = kCapacitySamples - (w & kMask);
        if (toWrite <= firstPart) {
            std::memcpy(&buffer_[w & kMask], data, toWrite * sizeof(int16_t));
        } else {
            std::memcpy(&buffer_[w & kMask], data, firstPart * sizeof(int16_t));
            std::memcpy(&buffer_[0], data + firstPart, (toWrite - firstPart) * sizeof(int16_t));
        }
        writeIdx_.store(w + toWrite, std::memory_order_release);
        return toWrite;
    }

    size_t pop(int16_t* out, size_t sampleCount) noexcept {
        const size_t avail = availableToRead();
        const size_t toRead = sampleCount < avail ? sampleCount : avail;
        if (toRead == 0) return 0;

        const size_t r = readIdx_.load(std::memory_order_relaxed);
        const size_t firstPart = kCapacitySamples - (r & kMask);
        if (toRead <= firstPart) {
            std::memcpy(out, &buffer_[r & kMask], toRead * sizeof(int16_t));
        } else {
            std::memcpy(out, &buffer_[r & kMask], firstPart * sizeof(int16_t));
            std::memcpy(out + firstPart, &buffer_[0], (toRead - firstPart) * sizeof(int16_t));
        }
        readIdx_.store(r + toRead, std::memory_order_release);
        advanceHeadTime(toRead / 2);
        return toRead;
    }

    size_t discard(size_t sampleCount) noexcept {
        const size_t avail = availableToRead();
        const size_t toSkip = sampleCount < avail ? sampleCount : avail;
        readIdx_.fetch_add(toSkip, std::memory_order_release);
        advanceHeadTime(toSkip / 2);
        return toSkip;
    }

    int64_t headTimestampMs() const noexcept {
        return headTimestampUs_.load(std::memory_order_acquire) / 1000LL;
    }

    void setHeadTimestampMs(int64_t tsMs) noexcept {
        headTimestampUs_.store(tsMs * 1000LL, std::memory_order_release);
    }

private:
    // Exact rational microseconds advance: avoids truncation drift on 128/256-frame HAL callbacks
    void advanceHeadTime(size_t stereoFrames) noexcept {
        const int64_t numer = static_cast<int64_t>(stereoFrames) * 1000000LL + consumerSubMsMod_;
        const int64_t usAdvance = numer / 48000LL;
        consumerSubMsMod_ = numer % 48000LL;
        headTimestampUs_.fetch_add(usAdvance, std::memory_order_relaxed);
    }

    int16_t buffer_[kCapacitySamples];
    std::atomic<size_t> readIdx_{0};
    std::atomic<size_t> writeIdx_{0};
    std::atomic<int64_t> headTimestampUs_{0};
    std::atomic<bool> flushRequested_{false};
    int64_t consumerSubMsMod_{0};
};

} // namespace syncwave
