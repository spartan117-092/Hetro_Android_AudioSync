#include <jni.h>
#include "AudioEngine.h"

static AudioEngine* gEngine = nullptr;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeStart(JNIEnv*, jobject) {
    if (gEngine) return JNI_TRUE;
    gEngine = new AudioEngine();
    if (!gEngine->start()) {
        delete gEngine;
        gEngine = nullptr;
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeStop(JNIEnv*, jobject) {
    if (gEngine) { gEngine->stop(); delete gEngine; gEngine = nullptr; }
}

JNIEXPORT jint JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativePushAudio(
        JNIEnv* env, jobject, jbyteArray data, jint offset, jint len) {
    if (!gEngine) return 0;
    jbyte* ptr = env->GetByteArrayElements(data, nullptr);
    int written = (int)gEngine->pushAudio(
            reinterpret_cast<uint8_t*>(ptr + offset), (size_t)len);
    env->ReleaseByteArrayElements(data, ptr, JNI_ABORT);
    return written;
}

JNIEXPORT void JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeSetStartTime(
        JNIEnv*, jobject, jlong masterNs) {
    if (gEngine) gEngine->setStartTime(masterNs);
}

JNIEXPORT void JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeSetMasterOffset(
        JNIEnv*, jobject, jlong offsetNs) {
    if (gEngine) gEngine->setMasterOffset(offsetNs);
}

JNIEXPORT jdouble JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeGetLatencyMs(JNIEnv*, jobject) {
    return gEngine ? gEngine->getLatencyMs() : 0.0;
}

JNIEXPORT jboolean JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeIsTriggered(JNIEnv*, jobject) {
    return (gEngine && gEngine->isTriggered()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_hybrid_120_AudioPlayer_nativeGetBufferFrames(JNIEnv*, jobject) {
    return gEngine ? gEngine->getBufferFrames() : 0;
}

} // extern "C"