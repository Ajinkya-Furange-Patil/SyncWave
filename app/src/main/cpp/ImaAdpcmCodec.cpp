#include "ImaAdpcmCodec.hpp"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace syncwave {

namespace {

constexpr int kIndexTable[16] = {
    -1, -1, -1, -1, 2, 4, 6, 8,
    -1, -1, -1, -1, 2, 4, 6, 8
};

constexpr int kStepTable[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
    19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
    130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
    337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
    876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
    5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
    15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
};

inline int32_t clampPcm(int32_t v) noexcept {
    return std::max(-32768, std::min(32767, v));
}

inline int32_t clampIndex(int32_t idx) noexcept {
    return std::max(0, std::min(88, idx));
}

} // namespace

void ImaAdpcmCodec::reset() noexcept {
    encL_ = {};
    encR_ = {};
}

uint8_t ImaAdpcmCodec::encodeSample(int16_t sample, AdpcmChannelState& state) noexcept {
    const int32_t step = kStepTable[state.index];
    int32_t diff = static_cast<int32_t>(sample) - state.predictor;

    uint8_t nibble = 0;
    if (diff < 0) {
        nibble = 8;
        diff = -diff;
    }

    int32_t delta = step >> 3;
    if (diff >= step) {
        nibble |= 4;
        diff -= step;
        delta += step;
    }
    if (diff >= (step >> 1)) {
        nibble |= 2;
        diff -= (step >> 1);
        delta += (step >> 1);
    }
    if (diff >= (step >> 2)) {
        nibble |= 1;
        delta += (step >> 2);
    }

    if (nibble & 8) {
        state.predictor = clampPcm(state.predictor - delta);
    } else {
        state.predictor = clampPcm(state.predictor + delta);
    }
    state.index = clampIndex(state.index + kIndexTable[nibble]);
    return nibble;
}

int16_t ImaAdpcmCodec::decodeNibble(uint8_t nibble, AdpcmChannelState& state) noexcept {
    const int32_t step = kStepTable[state.index];
    int32_t delta = step >> 3;
    if (nibble & 4) delta += step;
    if (nibble & 2) delta += (step >> 1);
    if (nibble & 1) delta += (step >> 2);

    if (nibble & 8) {
        state.predictor = clampPcm(state.predictor - delta);
    } else {
        state.predictor = clampPcm(state.predictor + delta);
    }
    state.index = clampIndex(state.index + kIndexTable[nibble & 0x0F]);
    return static_cast<int16_t>(state.predictor);
}

void ImaAdpcmCodec::encodePacket(
    const int16_t* pcmStereo,
    uint32_t streamId,
    uint32_t frameSeq,
    int64_t captureTsHostMs,
    uint8_t flags,
    UdpAudioPacket& outPacket
) noexcept {
    std::memset(&outPacket, 0, sizeof(outPacket));
    outPacket.magic = kMagicSw;
    outPacket.verCodec = static_cast<uint8_t>((2 << 4) | kCodecImaAdpcm);
    outPacket.flags = flags;
    outPacket.streamId = streamId;
    outPacket.frameSeq = frameSeq;
    outPacket.captureTsHostMs = captureTsHostMs;
    outPacket.sampleCount = static_cast<uint16_t>(kFrameStereoSamples);

    // Store initial stereo frame directly in packet header for packet-loss independence
    encL_.predictor = pcmStereo[0];
    encR_.predictor = pcmStereo[1];
    outPacket.adpcmPredL = pcmStereo[0];
    outPacket.adpcmIdxL = static_cast<uint8_t>(encL_.index);
    outPacket.adpcmPredR = pcmStereo[1];
    outPacket.adpcmIdxR = static_cast<uint8_t>(encR_.index);

    int32_t peak = 0;
    for (size_t s = 0; s < kFrameStereoSamples * 2; ++s) {
        int32_t absVal = std::abs(static_cast<int32_t>(pcmStereo[s]));
        if (absVal > peak) peak = absVal;
    }
    outPacket.peakRms = static_cast<uint16_t>(std::min(32767, peak));

    for (size_t i = 1; i < kFrameStereoSamples; ++i) {
        const uint8_t nL = encodeSample(pcmStereo[2 * i], encL_);
        const uint8_t nR = encodeSample(pcmStereo[2 * i + 1], encR_);
        outPacket.payload[i - 1] = static_cast<uint8_t>((nL & 0x0F) | ((nR & 0x0F) << 4));
    }
}

size_t ImaAdpcmCodec::decodePacket(const UdpAudioPacket& packet, int16_t* outPcmStereo) noexcept {
    if (packet.magic != kMagicSw || (packet.verCodec & 0x0F) != kCodecImaAdpcm) {
        return 0;
    }
    const size_t count = std::min<size_t>(packet.sampleCount, kFrameStereoSamples);
    if (count == 0) return 0;

    AdpcmChannelState decL{packet.adpcmPredL, clampIndex(packet.adpcmIdxL)};
    AdpcmChannelState decR{packet.adpcmPredR, clampIndex(packet.adpcmIdxR)};

    outPcmStereo[0] = packet.adpcmPredL;
    outPcmStereo[1] = packet.adpcmPredR;

    for (size_t i = 1; i < count; ++i) {
        const uint8_t packed = packet.payload[i - 1];
        outPcmStereo[2 * i] = decodeNibble(packed & 0x0F, decL);
        outPcmStereo[2 * i + 1] = decodeNibble((packed >> 4) & 0x0F, decR);
    }
    return count;
}

} // namespace syncwave
