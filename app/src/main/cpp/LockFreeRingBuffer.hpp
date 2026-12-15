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
        headTimestampMs_.store(0, std::memory_order_release);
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
            headTimestampMs_.store(packetStartHostTsMs, std::memory_order_release);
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

        // Advance estimated head timestamp (2 samples = 1 stereo frame @ 48 kHz)
        const int64_t framesPopped = static_cast<int64_t>(toRead / 2);
        const int64_t msAdvance = (framesPopped * 1000LL) / 48000LL;
        headTimestampMs_.fetch_add(msAdvance, std::memory_order_relaxed);
        return toRead;
    }

    size_t discard(size_t sampleCount) noexcept {
        const size_t avail = availableToRead();
        const size_t toSkip = sampleCount < avail ? sampleCount : avail;
        readIdx_.fetch_add(toSkip, std::memory_order_release);
        const int64_t msAdvance = (static_cast<int64_t>(toSkip / 2) * 1000LL) / 48000LL;
        headTimestampMs_.fetch_add(msAdvance, std::memory_order_relaxed);
        return toSkip;
    }

    int64_t headTimestampMs() const noexcept {
        return headTimestampMs_.load(std::memory_order_acquire);
    }

    void setHeadTimestampMs(int64_t tsMs) noexcept {
        headTimestampMs_.store(tsMs, std::memory_order_release);
    }

private:
    int16_t buffer_[kCapacitySamples];
    std::atomic<size_t> readIdx_{0};
    std::atomic<size_t> writeIdx_{0};
    std::atomic<int64_t> headTimestampMs_{0};
};

} // namespace syncwave
