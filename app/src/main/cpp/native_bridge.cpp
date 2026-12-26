#include "CalibrationChirp.hpp"
#include "OboePlaybackEngine.hpp"
#include "UdpStreamSocket.hpp"
#include <cmath>
#include <jni.h>
#include <memory>
#include <vector>

namespace {

syncwave::LockFreeRingBuffer gRing;
std::unique_ptr<syncwave::OboePlaybackEngine> gOboe;
std::unique_ptr<syncwave::UdpStreamSocket> gSocket;

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeStartSocket(
    JNIEnv* /*env*/, jobject /*thiz*/, jint port, jboolean isAnchor
) {
    if (!gSocket) {
        gSocket = std::make_unique<syncwave::UdpStreamSocket>(gRing);
    }
    return gSocket->start(static_cast<uint16_t>(port), isAnchor == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeStopSocket(JNIEnv* /*env*/, jobject /*thiz*/) {
    if (gSocket) {
        gSocket->stop();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeStartPlayback(JNIEnv* /*env*/, jobject /*thiz*/) {
    gRing.reset();
    if (!gOboe) {
        gOboe = std::make_unique<syncwave::OboePlaybackEngine>(gRing);
    }
    return gOboe->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeStopPlayback(JNIEnv* /*env*/, jobject /*thiz*/) {
    if (gOboe) {
        gOboe->stop();
    }
    gRing.reset();
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetSyncParams(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong thetaMs, jint jitterMs, jint userOffsetMs
) {
    if (gOboe) {
        gOboe->setSyncParams(thetaMs, jitterMs, userOffsetMs);
    }
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetGain(
    JNIEnv* /*env*/, jobject /*thiz*/, jfloat gain
) {
    if (gOboe) {
        gOboe->setGain(gain);
    }
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetZoneRole(
    JNIEnv* /*env*/, jobject /*thiz*/, jint roleCode
) {
    if (!gOboe) {
        gOboe = std::make_unique<syncwave::OboePlaybackEngine>(gRing);
    }
    gOboe->setZoneRole(static_cast<int32_t>(roleCode));
}

JNIEXPORT jboolean JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativePlayStereoTestTone(
    JNIEnv* /*env*/, jobject /*thiz*/, jint roleCode
) {
    if (!gOboe) {
        gOboe = std::make_unique<syncwave::OboePlaybackEngine>(gRing);
    }
    gOboe->setZoneRole(static_cast<int32_t>(roleCode));
    gRing.reset();
    if (!gOboe->isRunning()) {
        if (!gOboe->start()) {
            return JNI_FALSE;
        }
    }

    const int64_t theta = gOboe->lastThetaMs();
    const int64_t jitter = gOboe->lastJitterMs();
    const int64_t userOffset = gOboe->lastUserOffsetMs();
    const int64_t baseTs = syncwave::OboePlaybackEngine::bootTimeMs() - theta - jitter - userOffset;

    std::vector<int16_t> pcm(syncwave::kFrameStereoSamples * 2);
    // 70 x 20ms = 1.4s sweep: first 0.7s Left 440Hz, next 0.7s Right 880Hz
    for (int block = 0; block < 70; ++block) {
        const bool isLeftHalf = block < 35;
        const double freq = isLeftHalf ? 440.0 : 880.0;
        for (size_t i = 0; i < syncwave::kFrameStereoSamples; ++i) {
            const double t = (block * syncwave::kFrameStereoSamples + i) / 48000.0;
            const auto sample = static_cast<int16_t>(11000.0 * std::sin(2.0 * 3.14159265 * freq * t));
            pcm[2 * i] = isLeftHalf ? sample : 0;
            pcm[2 * i + 1] = isLeftHalf ? 0 : sample;
        }
        gRing.push(pcm.data(), pcm.size(), baseTs + static_cast<int64_t>(block) * 20LL);
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetAudioCodec(
    JNIEnv* /*env*/, jobject /*thiz*/, jboolean useOpus, jint bitrateBps
) {
    if (gSocket) {
        gSocket->setAudioCodec(useOpus == JNI_TRUE, static_cast<int32_t>(bitrateBps));
    }
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetPeerTargets(
    JNIEnv* env, jobject /*thiz*/, jintArray ipv4Array
) {
    if (!gSocket) return;
    jsize len = env->GetArrayLength(ipv4Array);
    std::vector<uint32_t> ips(static_cast<size_t>(len));
    if (len > 0) {
        env->GetIntArrayRegion(ipv4Array, 0, len, reinterpret_cast<jint*>(ips.data()));
    }
    gSocket->setPeerTargets(ips);
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetRelaySource(
    JNIEnv* /*env*/, jobject /*thiz*/, jint activeDjIpv4NetOrder, jint streamId
) {
    if (gSocket) {
        gSocket->setRelaySource(static_cast<uint32_t>(activeDjIpv4NetOrder), static_cast<uint32_t>(streamId));
    }
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetExpectedStreamId(
    JNIEnv* /*env*/, jobject /*thiz*/, jint streamId
) {
    if (gSocket) {
        gSocket->setExpectedStreamId(static_cast<uint32_t>(streamId));
    }
}

JNIEXPORT jboolean JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSendAudioFrame(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject directPcmBuffer,
    jint streamId,
    jint frameSeq,
    jlong captureTsAnchorMs,
    jint flags,
    jint targetIpv4NetOrder
) {
    if (!gSocket) return JNI_FALSE;
    auto* pcm = static_cast<const int16_t*>(env->GetDirectBufferAddress(directPcmBuffer));
    if (!pcm) return JNI_FALSE;

    const bool ok = gSocket->sendAudioFrame(
        pcm,
        static_cast<uint32_t>(streamId),
        static_cast<uint32_t>(frameSeq),
        captureTsAnchorMs,
        static_cast<uint8_t>(flags),
        static_cast<uint32_t>(targetIpv4NetOrder)
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeGetLatestPeakRms(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    return gSocket ? static_cast<jint>(gSocket->latestPeakRms()) : 0;
}

JNIEXPORT void JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeSetAudioKey(
    JNIEnv* env, jobject /*thiz*/, jbyteArray keyBytes, jint senderSlot
) {
    if (!gSocket) return;
    if (!keyBytes) {
        gSocket->setAudioKey(nullptr, 0, 0);
        return;
    }
    const jsize len = env->GetArrayLength(keyBytes);
    if (len != static_cast<jsize>(syncwave::kChaChaKeyBytes)) {
        gSocket->setAudioKey(nullptr, 0, 0);
        return;
    }
    uint8_t buf[syncwave::kChaChaKeyBytes]{};
    env->GetByteArrayRegion(keyBytes, 0, len, reinterpret_cast<jbyte*>(buf));
    gSocket->setAudioKey(buf, sizeof(buf), static_cast<uint8_t>(senderSlot));
    syncwave::ChaCha20Poly1305::secureZero(buf, sizeof(buf));
}

JNIEXPORT jlongArray JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeGetSyncTelemetry(
    JNIEnv* env, jobject /*thiz*/
) {
    // [errMs, ringFillMs, resampleDrops, resampleInserts, hardSnaps, plcFrames, rxPackets, lostSeqPackets, authRejectPackets, codecMode, bitrateBps, snrTenthsDb, zoneRole]
    jlong out[13]{};
    const int64_t fillMs = static_cast<int64_t>((gRing.availableToRead() / 2) * 1000ULL / 48000ULL);
    out[1] = fillMs;
    out[9] = 1;
    out[10] = 384000;
    out[11] = 380;
    if (gOboe) {
        const auto& r = gOboe->resampler();
        out[0] = r.lastErrMs();
        if (r.lastRingFillMs() > 0) out[1] = r.lastRingFillMs();
        out[2] = static_cast<jlong>(r.resampleDrops());
        out[3] = static_cast<jlong>(r.resampleInserts());
        out[4] = static_cast<jlong>(r.hardSnaps());
        out[5] = static_cast<jlong>(r.plcFrames());
        out[12] = static_cast<jlong>(gOboe->zoneRole());
    }
    if (gSocket) {
        out[6] = static_cast<jlong>(gSocket->rxPackets());
        out[7] = static_cast<jlong>(gSocket->lostSeqPackets());
        out[8] = static_cast<jlong>(gSocket->authRejectPackets());
        out[9] = static_cast<jlong>(gSocket->activeCodecMode());
        out[10] = static_cast<jlong>(gSocket->activeBitrateBps());
        out[11] = static_cast<jlong>(gSocket->estimatedSnrTenthsDb());
    }
    jlongArray arr = env->NewLongArray(13);
    if (arr) {
        env->SetLongArrayRegion(arr, 0, 13, out);
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativePlayCalibrationChirp(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    if (!gOboe) {
        gOboe = std::make_unique<syncwave::OboePlaybackEngine>(gRing);
    }
    gRing.reset();
    if (!gOboe->isRunning()) {
        if (!gOboe->start()) {
            return JNI_FALSE;
        }
    }

    std::vector<int16_t> mono(syncwave::CalibrationChirp::kChirpSamples);
    syncwave::CalibrationChirp::generateReferenceChirp(mono.data(), mono.size());

    const int64_t theta = gOboe->lastThetaMs();
    const int64_t jitter = gOboe->lastJitterMs();
    const int64_t userOffset = gOboe->lastUserOffsetMs();
    const int64_t baseTs = syncwave::OboePlaybackEngine::bootTimeMs() - theta - jitter - userOffset + 20;

    std::vector<int16_t> stereoBlock(syncwave::kFrameStereoSamples * 2);
    const size_t blocks = syncwave::CalibrationChirp::kChirpSamples / syncwave::kFrameStereoSamples;
    for (size_t b = 0; b < blocks; ++b) {
        for (size_t i = 0; i < syncwave::kFrameStereoSamples; ++i) {
            const int16_t s = mono[b * syncwave::kFrameStereoSamples + i];
            stereoBlock[2 * i] = s;
            stereoBlock[2 * i + 1] = s;
        }
        gRing.push(stereoBlock.data(), stereoBlock.size(), baseTs + static_cast<int64_t>(b) * 20LL);
    }
    return JNI_TRUE;
}

JNIEXPORT jfloatArray JNICALL
Java_com_syncwave_app_audio_NativeAudioBridge_nativeAnalyzeCalibrationRecording(
    JNIEnv* env, jobject /*thiz*/, jshortArray recordedMono, jint expectedStartSample
) {
    jfloat out[3]{-1.0f, 0.0f, 0.0f};
    if (recordedMono) {
        const jsize len = env->GetArrayLength(recordedMono);
        if (len > 0) {
            std::vector<int16_t> buf(static_cast<size_t>(len));
            env->GetShortArrayRegion(recordedMono, 0, len, buf.data());
            const auto res = syncwave::CalibrationChirp::detectChirpOffset(
                buf.data(), buf.size(), static_cast<int32_t>(expectedStartSample)
            );
            out[0] = static_cast<jfloat>(res.peakSampleIndex);
            out[1] = res.confidenceRatio;
            out[2] = res.measuredOffsetMs;
        }
    }
    jfloatArray arr = env->NewFloatArray(3);
    if (arr) {
        env->SetFloatArrayRegion(arr, 0, 3, out);
    }
    return arr;
}

} // extern "C"
