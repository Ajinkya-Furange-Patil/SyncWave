#include "ImaAdpcmCodec.hpp"
#include "JitterClockResampler.hpp"
#include "LockFreeRingBuffer.hpp"

#include <cassert>
#include <cmath>
#include <iostream>
#include <vector>

using namespace syncwave;

int main() {
    // 1. Packet size invariant (992 bytes, < 1472 MTU)
    assert(sizeof(UdpAudioPacket) == 992);

    // 2. Encode & decode 1000 stereo 960-frame blocks (TC-ADPCM-01)
    ImaAdpcmCodec encoder;
    std::vector<int16_t> pcmIn(kFrameStereoSamples * 2);
    std::vector<int16_t> pcmOut(kFrameStereoSamples * 2);
    double sumSignalSq = 0.0;
    double sumNoiseSq = 0.0;

    for (int block = 0; block < 1000; ++block) {
        for (size_t i = 0; i < kFrameStereoSamples; ++i) {
            const double t = (block * kFrameStereoSamples + i) / 48000.0;
            pcmIn[2 * i] = static_cast<int16_t>(16000.0 * std::sin(2.0 * 3.14159265 * 440.0 * t));
            pcmIn[2 * i + 1] = static_cast<int16_t>(14000.0 * std::sin(2.0 * 3.14159265 * 880.0 * t));
        }

        UdpAudioPacket pkt{};
        encoder.encodePacket(pcmIn.data(), 7, static_cast<uint32_t>(block), block * 20LL, 0, pkt);
        assert(pkt.magic == kMagicSw);
        assert(pkt.streamId == 7);
        assert(pkt.peakRms >= 15000);

        // Simulate 5% dropped UDP packets cleanly without corrupting subsequent blocks
        if (block % 20 == 5) {
            continue;
        }

        const size_t decoded = ImaAdpcmCodec::decodePacket(pkt, pcmOut.data());
        assert(decoded == kFrameStereoSamples);

        for (size_t s = 0; s < kFrameStereoSamples * 2; ++s) {
            const double sig = pcmIn[s];
            const double err = sig - pcmOut[s];
            sumSignalSq += sig * sig;
            sumNoiseSq += err * err;
        }
    }

    const double snrDb = 10.0 * std::log10(sumSignalSq / std::max(1.0, sumNoiseSq));
    std::cout << "TC-ADPCM-01 SNR: " << snrDb << " dB\n";
    assert(snrDb > 36.0);

    // 3. RingBuffer prefill (2x 20ms) + steady-state 4x 5ms (240 frames) Oboe callback per 20ms push
    LockFreeRingBuffer ring;
    JitterClockResampler resampler;
    std::vector<int16_t> out(240 * 2);

    ring.push(pcmIn.data(), kFrameStereoSamples * 2, 0);
    ring.push(pcmIn.data(), kFrameStereoSamples * 2, 20);
    for (int f = 0; f < 100; ++f) {
        ring.push(pcmIn.data(), kFrameStereoSamples * 2, (f + 2) * 20LL);
        for (int sub = 0; sub < 4; ++sub) {
            const int64_t expectedTs = f * 20LL + sub * 5LL;
            resampler.renderAlignedFrames(ring, out.data(), 240, expectedTs);
        }
    }
    assert(ring.availableToRead() > 0);

    // Large drift (> 25ms) snap recovery
    resampler.renderAlignedFrames(ring, out.data(), 240, ring.headTimestampMs() + 60);

    // 4. Verify zero truncation drift on odd 128-frame HAL burst sizes (128 * 375 = 48,000 = 1,000 ms)
    LockFreeRingBuffer oddRing;
    std::vector<int16_t> oddOut(128 * 2);
    for (int b = 0; b < 50; ++b) {
        oddRing.push(pcmIn.data(), kFrameStereoSamples * 2, b * 20LL);
    }
    for (int c = 0; c < 375; ++c) {
        oddRing.pop(oddOut.data(), 128 * 2);
    }
    assert(oddRing.headTimestampMs() == 1000);

    std::cout << "All C++ SyncWave Core tests passed!\n";
    return 0;
}
