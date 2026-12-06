#include <jni.h>

#include "loudness_native.h"

namespace {

const size_t MEASURE_DOUBLES = 4;

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_quackify_backend_player_loudness_LoudnessNative_beginMeasurement(
    JNIEnv* env,
    jobject thiz,
    jint sample_rate) {
    if (sample_rate <= 0) return 0;
    return reinterpret_cast<jlong>(loudness_begin(sample_rate));
}

extern "C" JNIEXPORT void JNICALL
Java_com_quackify_backend_player_loudness_LoudnessNative_discard(
    JNIEnv* env,
    jobject thiz,
    jlong handle) {
    if (handle == 0) return;
    loudness_discard(reinterpret_cast<void*>(handle));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_quackify_backend_player_loudness_LoudnessNative_chunkMeasurement(
    JNIEnv* env,
    jobject thiz,
    jlong handle,
    jfloatArray pcm) {
    if (handle == 0 || pcm == nullptr) return LDW_ERR_NULL;
    const jsize frames = env->GetArrayLength(pcm);
    if (frames <= 0) return LDW_OK;
    jfloat* source = env->GetFloatArrayElements(pcm, nullptr);
    if (source == nullptr) return LDW_ERR_NULL;
    const int status = loudness_chunk(reinterpret_cast<void*>(handle), source, frames);
    env->ReleaseFloatArrayElements(pcm, source, JNI_ABORT);
    return status;
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_quackify_backend_player_loudness_LoudnessNative_finishMeasurement(
    JNIEnv* env,
    jobject thiz,
    jlong handle) {
    if (handle == 0) return nullptr;
    struct LoudnessMeasure measure;
    char log_buffer[256] = {0};
    const int status = loudness_end(
        reinterpret_cast<void*>(handle), &measure, log_buffer, sizeof(log_buffer));

    const jdouble packed[MEASURE_DOUBLES] = {
        static_cast<jdouble>(status),
        measure.lufs,
        measure.true_peak_db,
        static_cast<jdouble>(measure.blocks),
    };
    jdoubleArray answer = env->NewDoubleArray(MEASURE_DOUBLES);
    if (answer == nullptr) return nullptr;
    env->SetDoubleArrayRegion(answer, 0, MEASURE_DOUBLES, packed);
    return answer;
}
