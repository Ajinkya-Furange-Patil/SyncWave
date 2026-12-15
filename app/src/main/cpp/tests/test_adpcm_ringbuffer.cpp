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

    // 3. RingBuffer wraparound & JitterClockResampler alignment test (TC-SYNC-03)
    LockFreeRingBuffer ring;
    JitterClockResampler resampler;
    std::vector<int16_t> out(240 * 2);

    for (int f = 0; f < 100; ++f) {
        ring.push(pcmIn.data(), kFrameStereoSamples * 2, f * 20LL);
        resampler.renderAlignedFrames(ring, out.data(), 240, f * 20LL);
    }
    assert(ring.availableToRead() > 0);

    // Large drift (> 25ms) snap recovery
    resampler.renderAlignedFrames(ring, out.data(), 240, ring.headTimestampMs() + 60);
    std::cout << "All C++ SyncWave Core tests passed!\n";
    return 0;
}
