#include <jni.h>

#include "automix_native.h"
#include "arena.h"

namespace {

/*
 * The packed shape of the probe as it crosses into Kotlin: one float per
 * field, in the order AutomixNative.kt reads them back, with the status
 * code riding first so a null return can stay reserved for the two
 * argument shapes that never reach the core at all.
 */
const size_t PROBE_FLOATS = 11;

}  // namespace

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_quackify_backend_player_AutomixNative_automixProbe(
    JNIEnv* env,
    jobject thiz,
    jfloatArray pcm,
    jint sample_rate,
    jdouble start_offset_seconds,
    jint flags) {
    if (pcm == nullptr) return nullptr;
    const jsize frames = env->GetArrayLength(pcm);
    if (frames <= 0 || sample_rate <= 0) return nullptr;
    if (static_cast<long>(frames) < static_cast<long>(sample_rate)) return nullptr;

    jfloat* source = env->GetFloatArrayElements(pcm, nullptr);
    if (source == nullptr) return nullptr;

    struct AutomixWindowProbe probe;
    char log_buffer[256];
    const int status = automix_analyze_window(
        source,
        frames,
        sample_rate,
        start_offset_seconds,
        static_cast<unsigned int>(flags),
        &probe,
        log_buffer,
        sizeof(log_buffer));

    env->ReleaseFloatArrayElements(pcm, source, JNI_ABORT);

    const float packed[PROBE_FLOATS] = {
        static_cast<float>(status),
        static_cast<float>(probe.frames),
        static_cast<float>(probe.sample_rate),
        static_cast<float>(probe.start_offset_seconds),
        static_cast<float>(probe.rms),
        static_cast<float>(probe.peak),
        static_cast<float>(probe.peak_db),
        static_cast<float>(probe.dominant_hz),
        static_cast<float>(probe.energy_blocks),
        static_cast<float>(probe.energy_mean),
        static_cast<float>(probe.arena_bytes),
    };
    jfloatArray answer = env->NewFloatArray(PROBE_FLOATS);
    if (answer == nullptr) return nullptr;
    env->SetFloatArrayRegion(answer, 0, PROBE_FLOATS, packed);
    return answer;
}
