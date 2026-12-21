#ifndef SYNCWAVE_OPUS_CODEC_HPP
#define SYNCWAVE_OPUS_CODEC_HPP

#include <cstdint>
#include <memory>

// Forward declarations for Opus types
struct OpusEncoder;
struct OpusDecoder;

namespace syncwave {

/**
 * Opus audio codec wrapper for high-quality audio compression.
 * 
 * Features:
 * - 48 kHz stereo encoding/decoding
 * - 20 ms frame size (960 samples per channel)
 * - Variable bitrate (VBR) mode
 * - Packet Loss Concealment (PLC) for decoder
 * - Configurable bitrate: 64/96/128/160 kbps
 * 
 * Target APK size impact: ~250-350 KB for bundled libopus
 * 
 * References:
 * - RFC 6716: https://tools.ietf.org/html/rfc6716
 * - Opus codec: https://opus-codec.org/
 */
class OpusCodec {
public:
    static constexpr int SAMPLE_RATE = 48000;
    static constexpr int CHANNELS = 2; // Stereo
    static constexpr int FRAME_SIZE = 960; // 20 ms at 48 kHz
    static constexpr int MAX_PACKET_SIZE = 4000; // Conservative max for Opus

    enum class BitrateMode {
        ULTRA_LOW = 64000,   // 64 kbps - lowest quality, smallest packets
        LOW = 96000,         // 96 kbps - good for voice + music
        MEDIUM = 128000,     // 128 kbps - high quality (default)
        HIGH = 160000        // 160 kbps - maximum quality for mobile use
    };

    /**
     * Opus Encoder
     */
    class Encoder {
    public:
        /**
         * Create Opus encoder
         * @param bitrate Target bitrate mode
         * @param complexity Computational complexity 0-10 (default 5 for mobile)
         * @return nullptr on failure, encoder instance on success
         */
        static std::unique_ptr<Encoder> create(
            BitrateMode bitrate = BitrateMode::MEDIUM,
            int complexity = 5
        );

        ~Encoder();

        /**
         * Encode one frame of PCM audio (960 stereo samples = 3840 bytes)
         * @param pcm Input PCM data (interleaved int16 stereo, 3840 bytes)
         * @param output Output buffer for Opus packet
         * @param maxOutputBytes Maximum output buffer size
         * @return Number of bytes written to output, or negative error code
         */
        int encode(const int16_t* pcm, uint8_t* output, int maxOutputBytes);

        /**
         * Change encoder bitrate at runtime
         * @param bitrate New target bitrate
         * @return true on success
         */
        bool setBitrate(BitrateMode bitrate);

        /**
         * Get current encoder bitrate
         * @return Current bitrate in bps
         */
        int getBitrate() const;

    private:
        Encoder() = default;
        OpusEncoder* encoder_ = nullptr;
        int currentBitrate_ = 0;
    };

    /**
     * Opus Decoder with PLC support
     */
    class Decoder {
    public:
        /**
         * Create Opus decoder
         * @return nullptr on failure, decoder instance on success
         */
        static std::unique_ptr<Decoder> create();

        ~Decoder();

        /**
         * Decode one Opus packet to PCM
         * @param packet Input Opus packet data
         * @param packetBytes Size of input packet in bytes
         * @param pcmOut Output buffer for decoded PCM (must be >= 3840 bytes)
         * @param maxSamples Maximum number of samples to decode (typically FRAME_SIZE)
         * @return Number of samples decoded per channel, or negative error code
         */
        int decode(const uint8_t* packet, int packetBytes, int16_t* pcmOut, int maxSamples);

        /**
         * Perform Packet Loss Concealment (PLC) for one missing frame
         * @param pcmOut Output buffer for synthesized PCM (must be >= 3840 bytes)
         * @param frameSize Number of samples per channel to synthesize (typically FRAME_SIZE)
         * @return Number of samples synthesized per channel, or negative error code
         */
        int decodeLost(int16_t* pcmOut, int frameSize);

    private:
        Decoder() = default;
        OpusDecoder* decoder_ = nullptr;
    };

    /**
     * Utility: Estimate average packet size for a given bitrate and frame duration
     * @param bitrate Bitrate in bps
     * @param frameDurationMs Frame duration in milliseconds
     * @return Estimated average packet size in bytes
     */
    static int estimatePacketSize(int bitrate, int frameDurationMs) {
        return (bitrate * frameDurationMs) / 8000;
    }
};

} // namespace syncwave

#endif // SYNCWAVE_OPUS_CODEC_HPP
