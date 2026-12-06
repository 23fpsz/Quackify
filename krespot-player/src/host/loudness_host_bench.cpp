#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

#include "loudness/loudness_native.h"

/*
 * Host-side harness for the volume normalizer's native core: the golden
 * fixtures the BS.1770-4 measurement is judged against (the EBU's own
 * alignment answer among them), the chunked stream checked against the
 * same signal fed in one piece, and a timed full-track window. The same
 * sources the device builds compile here under a plain g++ toolchain.
 *
 * Build: tools/loudness/host_build.sh -- run from the repo root.
 */

namespace {

using Clock = std::chrono::steady_clock;

double elapsed_ms(Clock::time_point from, Clock::time_point to) {
    return std::chrono::duration<double, std::milli>(to - from).count();
}

int failures = 0;

void expect(const char* name, bool condition) {
    std::printf("  [%s] %s\n", condition ? "PASS" : "FAIL", name);
    if (!condition) ++failures;
}

std::vector<float> sine(double hz, double rate, double seconds, double amplitude) {
    std::vector<float> pcm(static_cast<size_t>(rate * seconds), 0.0f);
    for (size_t i = 0; i < pcm.size(); ++i) {
        pcm[i] = static_cast<float>(amplitude * std::sin(2.0 * 3.141592653589793 * hz * i / rate));
    }
    return pcm;
}

struct LoudnessMeasure measure_streamed(const std::vector<float>& pcm, double rate, int* status) {
    void* state = loudness_begin(static_cast<int>(rate));
    char log_buffer[256] = {0};
    *status = LDW_ERR_STATE;
    struct LoudnessMeasure out;
    if (state == nullptr) return out;
    for (size_t from = 0; from < pcm.size(); from += 4800) {
        const size_t take = std::min<size_t>(4800, pcm.size() - from);
        *status = loudness_chunk(state, pcm.data() + from, static_cast<long>(take));
        if (*status != LDW_OK) {
            loudness_discard(state);
            return out;
        }
    }
    *status = loudness_end(state, &out, log_buffer, sizeof(log_buffer));
    if (*status != LDW_OK && *status != LDW_SILENT) {
        std::printf("  core says: %s\n", log_buffer);
    }
    return out;
}

void golden_fixtures() {
    std::printf("fixture: 1 kHz sine at -20 dBFS RMS for 10 s, chunked at 100 ms\n");
    const double rate = 48000.0;
    std::vector<float> pcm = sine(1000.0, rate, 10.0, 0.1414213562373095);
    int status = 0;
    struct LoudnessMeasure out = measure_streamed(pcm, rate, &status);
    expect("the measurement answers ok", status == LDW_OK);
    expect("the loudness sits within half a unit of -20 LUFS",
        out.lufs > -20.5 && out.lufs < -19.5);
    expect("the true peak decodes near -17 dBTP", std::abs(out.true_peak_db + 17.0) < 0.3);

    std::printf("fixture: the same sine at 44.1 kHz\n");
    std::vector<float> pcm44 = sine(1000.0, 44100.0, 10.0, 0.1414213562373095);
    struct LoudnessMeasure out44 = measure_streamed(pcm44, 44100.0, &status);
    expect("the 44.1 kHz answer agrees within 0.1 LU",
        status == LDW_OK && std::abs(out44.lufs - out.lufs) < 0.1);

    std::printf("fixture: a crest that lands between the samples\n");
    {
        std::vector<float> between(static_cast<size_t>(rate * 5.0));
        const double hz = 0.125 * rate;
        const double step = 2.0 * 3.141592653589793 * hz / rate;
        const double phase = 3.141592653589793 / 2.0 - step / 2.0;
        for (size_t i = 0; i < between.size(); ++i) {
            between[i] = static_cast<float>(0.5 * std::sin(step * i + phase));
        }
        float sample_peak = 0.0f;
        for (float value : between) {
            const float magnitude = value < 0.0f ? -value : value;
            if (magnitude > sample_peak) sample_peak = magnitude;
        }
        struct LoudnessMeasure outBetween = measure_streamed(between, rate, &status);
        expect("the interpolated crest rises well above the sample peak",
            status == LDW_OK && outBetween.true_peak_db > 20.0 * std::log10(static_cast<double>(sample_peak)) + 0.5);
        expect("the interpolated crest stays within 0.3 dB of the 0.5 amplitude",
            status == LDW_OK && std::abs(outBetween.true_peak_db + 6.0206) < 0.3);
    }

    std::printf("fixture: silence\n");
    std::vector<float> quiet(480000, 0.0f);
    measure_streamed(quiet, 48000.0, &status);
    expect("a silent window answers with the silence status", status == LDW_SILENT);

    std::printf("fixture: guard rails\n");
    struct LoudnessMeasure scratch;
    char log_buffer[256] = {0};
    expect("a null state is refused",
        loudness_chunk(nullptr, pcm.data(), 480) == LDW_ERR_NULL);
    expect("a dead rate opens no state", loudness_begin(0) == nullptr);
    void* tiny = loudness_begin(48000);
    expect("a state that never fills a block answers short",
        tiny != nullptr && loudness_end(tiny, &scratch, log_buffer, sizeof(log_buffer)) == LDW_ERR_FRAMES);
}

void bench_track() {
    const double rate = 48000.0;
    const double seconds = 180.0;
    std::vector<float> pcm(static_cast<size_t>(rate * seconds));
    for (size_t i = 0; i < pcm.size(); ++i) {
        const double t = i / rate;
        const double beat = std::fmod(t, 0.5) < 0.25 ? 1.0 : 0.0;
        pcm[i] = static_cast<float>(
            0.18 * beat * std::sin(2.0 * 3.141592653589793 * 60.0 * t) +
            0.12 * std::sin(2.0 * 3.141592653589793 * 440.0 * t));
    }
    int status = 0;
    const auto begin = Clock::now();
    struct LoudnessMeasure out = measure_streamed(pcm, rate, &status);
    const auto end = Clock::now();
    std::printf("bench: 180 s window (%zu frames, 100 ms chunks)\n", pcm.size());
    std::printf("  status=%d lufs=%.2f true_peak=%.2f dBTP blocks=%ld\n",
        status, out.lufs, out.true_peak_db, out.blocks);
    std::printf("  total: %.1f ms\n", elapsed_ms(begin, end));
    expect("the bench window answers ok", status == LDW_OK);
}

}  // namespace

int main() {
    std::printf("loudness host harness\n");
    golden_fixtures();
    bench_track();
    std::printf("\n%d failure(s)\n", failures);
    return failures == 0 ? 0 : 1;
}
