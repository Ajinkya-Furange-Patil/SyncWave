#include "OpusCodec.hpp"
#include <opus.h>

#ifdef __ANDROID__
#include <android/log.h>
#define LOG_TAG "OpusCodec"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGE(...) ((void)0)
#endif

namespace syncwave {

std::unique_ptr<OpusCodec::Encoder> OpusCodec::Encoder::create(
    BitrateMode bitrate,
    int complexity
) {
    int error = OPUS_OK;
    OpusEncoder* enc = opus_encoder_create(
        SAMPLE_RATE,
        CHANNELS,
        OPUS_APPLICATION_AUDIO,
        &error
    );
    if (error != OPUS_OK || !enc) {
        LOGE("Failed to create Opus encoder: error=%d", error);
        if (enc) opus_encoder_destroy(enc);
        return nullptr;
    }

    const int bps = static_cast<int>(bitrate);
    opus_encoder_ctl(enc, OPUS_SET_BITRATE(bps));
    opus_encoder_ctl(enc, OPUS_SET_VBR(1));
    opus_encoder_ctl(enc, OPUS_SET_COMPLEXITY(complexity));
    opus_encoder_ctl(enc, OPUS_SET_SIGNAL(OPUS_SIGNAL_MUSIC));

    auto encoder = std::unique_ptr<Encoder>(new Encoder());
    encoder->encoder_ = enc;
    encoder->currentBitrate_ = bps;
    return encoder;
}

OpusCodec::Encoder::~Encoder() {
    if (encoder_) {
        opus_encoder_destroy(encoder_);
        encoder_ = nullptr;
    }
}

int OpusCodec::Encoder::encode(
    const int16_t* pcm,
    uint8_t* output,
    int maxOutputBytes
) {
    if (!encoder_ || !pcm || !output || maxOutputBytes <= 0) {
        return -1;
    }
    const int packetBytes = opus_encode(
        encoder_,
        pcm,
        FRAME_SIZE,
        output,
        maxOutputBytes
    );
    if (packetBytes < 0) {
        LOGE("Opus encode failed: error=%d", packetBytes);
    }
    return packetBytes;
}

bool OpusCodec::Encoder::setBitrate(BitrateMode bitrate) {
    if (!encoder_) {
        return false;
    }
    const int bps = static_cast<int>(bitrate);
    const int err = opus_encoder_ctl(encoder_, OPUS_SET_BITRATE(bps));
    if (err != OPUS_OK) {
        LOGE("Failed to set Opus bitrate: error=%d", err);
        return false;
    }
    currentBitrate_ = bps;
    return true;
}

int OpusCodec::Encoder::getBitrate() const {
    return currentBitrate_;
}

std::unique_ptr<OpusCodec::Decoder> OpusCodec::Decoder::create() {
    int error = OPUS_OK;
    OpusDecoder* dec = opus_decoder_create(
        SAMPLE_RATE,
        CHANNELS,
        &error
    );
    if (error != OPUS_OK || !dec) {
        LOGE("Failed to create Opus decoder: error=%d", error);
        if (dec) opus_decoder_destroy(dec);
        return nullptr;
    }
    auto decoder = std::unique_ptr<Decoder>(new Decoder());
    decoder->decoder_ = dec;
    return decoder;
}

OpusCodec::Decoder::~Decoder() {
    if (decoder_) {
        opus_decoder_destroy(decoder_);
        decoder_ = nullptr;
    }
}

int OpusCodec::Decoder::decode(
    const uint8_t* packet,
    int packetBytes,
    int16_t* pcmOut,
    int maxSamples
) {
    if (!decoder_ || !packet || packetBytes <= 0 || !pcmOut || maxSamples <= 0) {
        return -1;
    }
    const int samplesDecoded = opus_decode(
        decoder_,
        packet,
        packetBytes,
        pcmOut,
        maxSamples,
        0
    );
    if (samplesDecoded < 0) {
        LOGE("Opus decode failed: error=%d", samplesDecoded);
    }
    return samplesDecoded;
}

int OpusCodec::Decoder::decodeLost(int16_t* pcmOut, int frameSize) {
    if (!decoder_ || !pcmOut || frameSize <= 0) {
        return -1;
    }
    const int samplesDecoded = opus_decode(
        decoder_,
        nullptr,
        0,
        pcmOut,
        frameSize,
        0
    );
    if (samplesDecoded < 0) {
        LOGE("Opus PLC failed: error=%d", samplesDecoded);
    }
    return samplesDecoded;
}

} // namespace syncwave
