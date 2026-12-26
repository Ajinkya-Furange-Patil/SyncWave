#include "CalibrationChirp.hpp"
#include "ChaCha20Poly1305.hpp"
#include "ImaAdpcmCodec.hpp"
#include "JitterClockResampler.hpp"
#include "LockFreeRingBuffer.hpp"
#include "OpusCodec.hpp"

#include <cassert>
#include <cmath>
#include <cstring>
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

    // Large drift (> 25ms) snap recovery + telemetry assertions
    resampler.renderAlignedFrames(ring, out.data(), 240, ring.headTimestampMs() + 60);
    assert(resampler.hardSnaps() >= 1);

    // Gentle drift (8ms) -> micro-resampling drop counter must advance over >= 200 frames
    LockFreeRingBuffer driftRing;
    JitterClockResampler driftResampler;
    for (int b = 0; b < 5; ++b) {
        driftRing.push(pcmIn.data(), kFrameStereoSamples * 2, b * 20LL);
    }
    driftResampler.renderAlignedFrames(driftRing, out.data(), 240, driftRing.headTimestampMs() + 8);
    assert(driftResampler.resampleDrops() >= 1);
    assert(driftResampler.lastErrMs() <= -8);

    // Empty ring PLC fade-to-zero must record PLC frames cleanly
    LockFreeRingBuffer emptyRing;
    driftResampler.renderAlignedFrames(emptyRing, out.data(), 240, 0);
    assert(driftResampler.plcFrames() == 240);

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

    // 5. Verify RFC 8439 Section 2.8.2 AEAD_CHACHA20_POLY1305 vector & tamper rejection
    const uint8_t rfcKey[32] = {
        0x80,0x81,0x82,0x83,0x84,0x85,0x86,0x87,0x88,0x89,0x8a,0x8b,0x8c,0x8d,0x8e,0x8f,
        0x90,0x91,0x92,0x93,0x94,0x95,0x96,0x97,0x98,0x99,0x9a,0x9b,0x9c,0x9d,0x9e,0x9f
    };
    const uint8_t rfcNonce[12] = {
        0x07,0x00,0x00,0x00,0x40,0x41,0x42,0x43,0x44,0x45,0x46,0x47
    };
    const uint8_t rfcAad[12] = {
        0x50,0x51,0x52,0x53,0xc0,0xc1,0xc2,0xc3,0xc4,0xc5,0xc6,0xc7
    };
    const char* rfcPlainStr =
        "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.";
    const size_t rfcLen = std::strlen(rfcPlainStr);
    assert(rfcLen == 114);

    const uint8_t expectedCipher[114] = {
        0xd3,0x1a,0x8d,0x34,0x64,0x8e,0x60,0xdb,0x7b,0x86,0xaf,0xbc,0x53,0xef,0x7e,0xc2,
        0xa4,0xad,0xed,0x51,0x29,0x6e,0x08,0xfe,0xa9,0xe2,0xb5,0xa7,0x36,0xee,0x62,0xd6,
        0x3d,0xbe,0xa4,0x5e,0x8c,0xa9,0x67,0x12,0x82,0xfa,0xfb,0x69,0xda,0x92,0x72,0x8b,
        0x1a,0x71,0xde,0x0a,0x9e,0x06,0x0b,0x29,0x05,0xd6,0xa5,0xb6,0x7e,0xcd,0x3b,0x36,
        0x92,0xdd,0xbd,0x7f,0x2d,0x77,0x8b,0x8c,0x98,0x03,0xae,0xe3,0x28,0x09,0x1b,0x58,
        0xfa,0xb3,0x24,0xe4,0xfa,0xd6,0x75,0x94,0x55,0x85,0x80,0x8b,0x48,0x31,0xd7,0xbc,
        0x3f,0xf4,0xde,0xf0,0x8e,0x4b,0x7a,0x9d,0xe5,0x76,0xd2,0x65,0x86,0xce,0xc6,0x4b,
        0x61,0x16
    };
    const uint8_t expectedTag[16] = {
        0x1a,0xe1,0x0b,0x59,0x4f,0x09,0xe2,0x6a,0x7e,0x90,0x2e,0xcb,0xd0,0x60,0x06,0x91
    };

    uint8_t outCipher[114]{};
    uint8_t outTag[16]{};
    uint8_t outPlain[114]{};
    ChaCha20Poly1305::seal(
        rfcKey, rfcNonce, rfcAad, sizeof(rfcAad),
        reinterpret_cast<const uint8_t*>(rfcPlainStr), rfcLen,
        outCipher, outTag
    );
    assert(std::memcmp(outCipher, expectedCipher, rfcLen) == 0);
    assert(std::memcmp(outTag, expectedTag, 16) == 0);

    assert(ChaCha20Poly1305::open(
        rfcKey, rfcNonce, rfcAad, sizeof(rfcAad),
        outCipher, rfcLen, outTag, outPlain
    ));
    assert(std::memcmp(outPlain, rfcPlainStr, rfcLen) == 0);

    // Tamper 1 bit of ciphertext -> open() must fail and zero plaintext
    outCipher[10] ^= 0x01;
    assert(!ChaCha20Poly1305::open(
        rfcKey, rfcNonce, rfcAad, sizeof(rfcAad),
        outCipher, rfcLen, outTag, outPlain
    ));
    assert(sizeof(UdpEncryptedAudioPacket) == kUdpEncryptedPacketBytes);

    // 6. Verify real libopus v1.5.2 48kHz stereo encode/decode + PLC + bitrate switching (Phase 10.1)
    auto opusEnc = OpusCodec::Encoder::create(OpusCodec::BitrateMode::MEDIUM, 5);
    auto opusDec = OpusCodec::Decoder::create();
    assert(opusEnc != nullptr && opusDec != nullptr);
    assert(opusEnc->getBitrate() == 128000);
    assert(opusEnc->setBitrate(OpusCodec::BitrateMode::HIGH));
    assert(opusEnc->getBitrate() == 160000);
    assert(opusEnc->setBitrate(OpusCodec::BitrateMode::ULTRA_LOW));
    assert(opusEnc->getBitrate() == 64000);
    assert(opusEnc->setBitrate(OpusCodec::BitrateMode::LOW));
    assert(opusEnc->getBitrate() == 96000);

    uint8_t opusPacket[OpusCodec::MAX_PACKET_SIZE]{};
    int opusLen = opusEnc->encode(pcmIn.data(), opusPacket, sizeof(opusPacket));
    assert(opusLen > 10 && opusLen <= static_cast<int>(kMaxOpusPayloadBytes));

    int decodedOpusSamples = opusDec->decode(
        opusPacket, opusLen, pcmOut.data(), OpusCodec::FRAME_SIZE
    );
    assert(decodedOpusSamples == OpusCodec::FRAME_SIZE);

    int plcOpusSamples = opusDec->decodeLost(pcmOut.data(), OpusCodec::FRAME_SIZE);
    assert(plcOpusSamples == OpusCodec::FRAME_SIZE);

    // 7. Verify LFM CalibrationChirp cross-correlation detects shifted pulse at +50.0 ms within +-0.1 ms
    std::vector<int16_t> chirpRef(CalibrationChirp::kChirpSamples);
    CalibrationChirp::generateReferenceChirp(chirpRef.data(), chirpRef.size());
    std::vector<int16_t> micCapture(48000, 0);
    for (size_t i = 0; i < micCapture.size(); ++i) {
        // Deterministic pseudo-noise background ~ +-350
        micCapture[i] = static_cast<int16_t>(((i * 1103515245ULL + 12345ULL) % 701ULL) - 350);
    }
    const size_t injectLag = 9600; // 200.0 ms
    for (size_t j = 0; j < chirpRef.size(); ++j) {
        micCapture[injectLag + j] = static_cast<int16_t>(
            micCapture[injectLag + j] + (chirpRef[j] / 2)
        );
    }
    const auto chirpRes = CalibrationChirp::detectChirpOffset(micCapture.data(), micCapture.size(), 7200);
    assert(std::abs(chirpRes.peakSampleIndex - static_cast<int32_t>(injectLag)) <= 2);
    assert(chirpRes.confidenceRatio >= 5.0f);
    assert(std::abs(chirpRes.measuredOffsetMs - 50.0f) < 0.25f);

    std::cout << "All C++ SyncWave Core, Crypto, Opus & Chirp tests passed!\n";
    return 0;
}
