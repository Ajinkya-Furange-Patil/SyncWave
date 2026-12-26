#pragma once

#include <cstddef>
#include <cstdint>

namespace syncwave {

constexpr uint16_t kMagicSw = 0x5357;
constexpr uint8_t kCodecPingPong = 0;
constexpr uint8_t kCodecImaAdpcm = 1;
constexpr uint8_t kCodecPcm16 = 2;
constexpr uint8_t kCodecOpus = 3;
constexpr uint8_t kVerCodecV3Adpcm = (3U << 4) | kCodecImaAdpcm;
constexpr uint8_t kVerCodecV3Opus = (3U << 4) | kCodecOpus;
constexpr size_t kOpusPlainHeaderBytes = 12;
constexpr size_t kMaxOpusPayloadBytes = 512;

#pragma pack(push, 1)
struct UdpOpusPayloadHeader {
    int64_t captureTsHostMs;    // 0..7
    uint16_t peakRms;           // 8..9
    uint16_t opusPayloadBytes;  // 10..11
};
#pragma pack(pop)

static_assert(sizeof(UdpOpusPayloadHeader) == kOpusPlainHeaderBytes, "UdpOpusPayloadHeader must be 12 bytes");

constexpr uint8_t kFlagStreamStart = 0x01;
constexpr uint8_t kFlagSilence = 0x02;

constexpr size_t kFrameStereoSamples = 960;      // 20 ms @ 48 kHz
constexpr size_t kAudioHeaderBytes = 32;
constexpr size_t kAdpcmPayloadBytes = 960;
constexpr size_t kUdpAudioPacketBytes = kAudioHeaderBytes + kAdpcmPayloadBytes; // 992 bytes
constexpr size_t kUdpV3PlainBytes = 18 + kAdpcmPayloadBytes; // 978 bytes
constexpr size_t kUdpV3AadBytes = 16;
constexpr size_t kUdpV3TagBytes = 16;
constexpr size_t kUdpEncryptedPacketBytes = kUdpV3AadBytes + kUdpV3PlainBytes + kUdpV3TagBytes; // 1010 bytes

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

#pragma pack(push, 1)
struct UdpEncryptedHeader {
    uint16_t magic;       // 0..1 (0x5357)
    uint8_t verCodec;     // 2 (0x31 = v3 + IMA_ADPCM)
    uint8_t flags;        // 3
    uint8_t senderSlot;   // 4 (0 = Anchor, 1..8 = Member slot)
    uint8_t reserved0;    // 5
    uint16_t reserved1;   // 6..7
    uint32_t streamId;    // 8..11
    uint32_t frameSeq;    // 12..15
};

struct UdpEncryptedPayloadPlain {
    int64_t captureTsHostMs;              // 0..7
    uint16_t sampleCount;                 // 8..9
    int16_t adpcmPredL;                   // 10..11
    uint8_t adpcmIdxL;                    // 12
    int16_t adpcmPredR;                   // 13..14
    uint8_t adpcmIdxR;                    // 15
    uint16_t peakRms;                     // 16..17
    uint8_t payload[kAdpcmPayloadBytes];  // 18..977
};

struct UdpEncryptedAudioPacket {
    UdpEncryptedHeader header;
    uint8_t ciphertext[kUdpV3PlainBytes];
    uint8_t tag[kUdpV3TagBytes];
};
#pragma pack(pop)

static_assert(sizeof(UdpEncryptedHeader) == kUdpV3AadBytes, "UdpEncryptedHeader must be 16 bytes");
static_assert(sizeof(UdpEncryptedPayloadPlain) == kUdpV3PlainBytes, "UdpEncryptedPayloadPlain must be 978 bytes");
static_assert(sizeof(UdpEncryptedAudioPacket) == kUdpEncryptedPacketBytes, "UdpEncryptedAudioPacket must be 1010 bytes");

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
