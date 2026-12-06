#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "automix/automix_native.h"

/*
 * Host-side harness for the automix native core: it stands up the same
 * code the device builds (minus the JNI skin), runs the golden fixtures
 * the analysis pipeline will be judged against, and times the stages of
 * one 96-second window so regressions show up in milliseconds before
 * they ever reach a phone.
 *
 * Build: tools/automix/host_build.sh -- run from the repo root.
 */

namespace {

using Clock = std::chrono::steady_clock;

double elapsed_ms(Clock::time_point from, Clock::time_point to) {
    return std::chrono::duration<double, std::milli>(to - from).count();
}

double sine(double hz, double seconds, double rate) {
    return 0.5 * std::sin(2.0 * 3.141592653589793 * hz * seconds / rate);
}

std::vector<float> metronome(double bpm, double rate, double seconds) {
    std::vector<float> pcm(static_cast<size_t>(rate * seconds), 0.0f);
    const double beat = 60.0 / bpm;
    for (double t = 0.0; t < seconds; t += beat) {
        const size_t center = static_cast<size_t>(t * rate);
        for (int offset = -40; offset <= 40; ++offset) {
            const size_t at = center + offset;
            if (at >= pcm.size()) break;
            const double decay = std::exp(-0.18 * std::abs(offset));
            pcm[at] += static_cast<float>(0.9 * decay * std::sin(0.9 * offset));
        }
    }
    return pcm;
}

int failures = 0;

void expect(const char* name, bool condition) {
    std::printf("  [%s] %s\n", condition ? "PASS" : "FAIL", name);
    if (!condition) ++failures;
}

void probe_fixtures() {
    std::printf("fixture: one second of 1 kHz at half amplitude\n");
    const double rate = 11025.0;
    std::vector<float> pcm(static_cast<size_t>(rate), 0.0f);
    for (size_t i = 0; i < pcm.size(); ++i) {
        pcm[i] = static_cast<float>(sine(1000.0, static_cast<double>(i), rate));
    }
    struct AutomixWindowProbe probe;
    char log_buffer[256] = {0};
    const int status = automix_analyze_window(
        pcm.data(), static_cast<long>(pcm.size()), static_cast<int>(rate), 0.0, 0u, &probe,
        log_buffer, sizeof(log_buffer));
    expect("the window answers ok", status == AMX_OK);
    expect("the rms sits near 0.3536", std::abs(probe.rms - 0.35355) < 0.002);
    expect("the dominant frequency hears 1 kHz",
        std::abs(probe.dominant_hz - 1000.0) < 30.0);
    expect("the peak decodes near -6.02 dBFS", std::abs(probe.peak_db + 6.0206) < 0.05);

    std::printf("fixture: guard rails\n");
    expect("a null window is refused",
        automix_analyze_window(nullptr, 44100, 44100, 0.0, 0u, &probe, log_buffer, sizeof(log_buffer))
            == AMX_ERR_NULL);
    expect("a dead sample rate is refused",
        automix_analyze_window(pcm.data(), 44100, 0, 0.0, 0u, &probe, log_buffer, sizeof(log_buffer))
            == AMX_ERR_RATE);
    expect("a short window is refused",
        automix_analyze_window(pcm.data(), 100, 44100, 0.0, 0u, &probe, log_buffer, sizeof(log_buffer))
            == AMX_ERR_FRAMES);
}

void bench_window() {
    const double rate = 11025.0;
    const double seconds = 96.0;
    std::vector<float> pcm = metronome(120.0, rate, seconds);
    for (size_t i = 0; i < pcm.size(); ++i) {
        pcm[i] = 0.7f * pcm[i] + 0.05f * std::sin(2.0 * 3.141592653589793 * 220.0 * i / rate);
    }
    struct AutomixWindowProbe probe;
    char log_buffer[256] = {0};

    const auto begin = Clock::now();
    const int status = automix_analyze_window(
        pcm.data(), static_cast<long>(pcm.size()), static_cast<int>(rate), 96.0, 0u, &probe,
        log_buffer, sizeof(log_buffer));
    const auto end = Clock::now();

    std::printf("bench: 96 s window (%zu frames)\n", pcm.size());
    std::printf("  status=%s (%d)\n", automix_status_name(status), status);
    std::printf("  total: %.3f ms\n", elapsed_ms(begin, end));
    std::printf("  rms=%.5f peak=%.3f peak_db=%.2f dominant=%.1f Hz\n",
        probe.rms, probe.peak, probe.peak_db, probe.dominant_hz);
    std::printf("  energy blocks=%ld mean=%.5f arena=%.0f bytes\n",
        probe.energy_blocks, probe.energy_mean, probe.arena_bytes);
    expect("the bench window answers ok", status == AMX_OK);
    expect("the metronome's kick is the loudest voice",
        probe.dominant_hz > 40.0 && probe.dominant_hz < 260.0);
}

}  // namespace

int main() {
    std::printf("automix host harness\n");
    probe_fixtures();
    bench_window();
    std::printf("\n%d failure(s)\n", failures);
    return failures == 0 ? 0 : 1;
}
