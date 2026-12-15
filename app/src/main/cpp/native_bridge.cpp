#include "OboePlaybackEngine.hpp"
#include "UdpStreamSocket.hpp"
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

} // extern "C"
