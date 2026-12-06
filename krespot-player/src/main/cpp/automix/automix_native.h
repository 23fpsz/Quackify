#ifndef AUTOMIX_NATIVE_H
#define AUTOMIX_NATIVE_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Status codes every native entry answers with. Native code never throws
 * and never crashes the process on bad input: the caller reads the code
 * and the message the core wrote into the log buffer.
 */
enum AutomixStatus {
    AMX_OK = 0,
    AMX_ERR_NULL = 1,
    AMX_ERR_RATE = 2,
    AMX_ERR_FRAMES = 3,
    AMX_ERR_OOM = 4,
    AMX_ERR_FFT = 5,
    AMX_ERR_ARGUMENT = 6,
};

/*
 * One window's probe. This is the foundation skeleton: the numbers the
 * cheap stages can already stand behind (level, peak, the dominant
 * frequency a 1024-point real FFT hears in the opening stretch, and the
 * 0.25s energy block mean). The later stages hang off the same window
 * entry, one call per window, with this struct growing at its tail.
 */
struct AutomixWindowProbe {
    int status;
    long frames;
    int sample_rate;
    double start_offset_seconds;
    double rms;
    double peak;
    double peak_db;
    double dominant_hz;
    long energy_blocks;
    double energy_mean;
    double arena_bytes;
};

/*
 * The single window entry. pcm must hold frames mono samples at
 * sample_rate; the core copies nothing in beyond the caller's buffer and
 * allocates every intermediate out of one arena it frees before
 * returning. log_buffer receives the failure reason, if any, truncated
 * to log_capacity.
 */
int automix_analyze_window(
    const float* pcm,
    long frames,
    int sample_rate,
    double start_offset_seconds,
    unsigned int flags,
    struct AutomixWindowProbe* out,
    char* log_buffer,
    size_t log_capacity);

const char* automix_status_name(int status);

#ifdef __cplusplus
}  // extern "C"
#endif

#endif
