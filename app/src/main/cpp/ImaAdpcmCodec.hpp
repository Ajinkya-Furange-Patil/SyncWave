#pragma once

#include <cstddef>
#include <cstdint>

namespace syncwave {

constexpr uint16_t kMagicSw = 0x5357;
constexpr uint8_t kCodecPingPong = 0;
constexpr uint8_t kCodecImaAdpcm = 1;
constexpr uint8_t kCodecPcm16 = 2;

constexpr uint8_t kFlagStreamStart = 0x01;
constexpr uint8_t kFlagSilence = 0x02;

constexpr size_t kFrameStereoSamples = 960;      // 20 ms @ 48 kHz
constexpr size_t kAudioHeaderBytes = 32;
constexpr size_t kAdpcmPayloadBytes = 960;
constexpr size_t kUdpAudioPacketBytes = kAudioHeaderBytes + kAdpcmPayloadBytes; // 992 bytes

#pragma pack(push, 1)
struct UdpAudioPacket {
    uint16_t magic;             // 0..1
    uint8_t verCodec;           // 2: (ver << 4) | codec
    uint8_t flags;              // 3
    uint32_t streamId;          // 4..7
    uint32_t frameSeq;          // 8..11
    int64_t captureTsHostMs;    // 12..19
    uint16_t sampleCount;       // 20..21 (960)
    int16_t adpcmPredL;         // 22..23
    uint8_t adpcmIdxL;          // 24
    int16_t adpcmPredR;         // 25..26
    uint8_t adpcmIdxR;          // 27
    uint16_t peakRms;           // 28..29
    uint16_t reserved;          // 30..31
    uint8_t payload[kAdpcmPayloadBytes]; // 32..991
};

struct UdpPingPacket {
    uint16_t magic;             // 0x5357
    uint8_t verCodec;           // (2 << 4) | 0
    uint8_t flags;              // 0x10 = PING, 0x11 = PONG
    uint16_t burstId;
    uint16_t sampleIdx;
    int64_t t1Ms;
    int64_t t2Ms;
    int64_t t3Ms;
};
#pragma pack(pop)

static_assert(sizeof(UdpAudioPacket) == kUdpAudioPacketBytes, "UdpAudioPacket must be 992 bytes");
static_assert(sizeof(UdpPingPacket) == 32, "UdpPingPacket must be 32 bytes");

struct AdpcmChannelState {
    int32_t predictor = 0;
    int32_t index = 0;
};

class ImaAdpcmCodec {
public:
    void reset() noexcept;

    // Encodes 960 stereo int16 samples (1920 shorts) into self-contained 992-byte UdpAudioPacket
    void encodePacket(
        const int16_t* pcmStereo,
        uint32_t streamId,
        uint32_t frameSeq,
        int64_t captureTsHostMs,
        uint8_t flags,
        UdpAudioPacket& outPacket
    ) noexcept;

    // Decodes a 992-byte UdpAudioPacket into up to 960 stereo samples (1920 shorts); returns decoded stereo frames
    static size_t decodePacket(const UdpAudioPacket& packet, int16_t* outPcmStereo) noexcept;

private:
    static uint8_t encodeSample(int16_t sample, AdpcmChannelState& state) noexcept;
    static int16_t decodeNibble(uint8_t nibble, AdpcmChannelState& state) noexcept;

    AdpcmChannelState encL_{};
    AdpcmChannelState encR_{};
};

} // namespace syncwave
