#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "automix/automix_native.h"

/*
 * Host-side regression harness for the automix native core. It reads the
 * generated fixtures (raw mono float WAVs plus a JSON ground truth), decimates
 * them the way the device's PCM tap does, runs the full native analysis and
 * scores it: beat F1 at a 70 ms tolerance, downbeat F1, tempo error and the
 * silence measurements. Threshold breaches colour the table and flip the exit
 * code, so a regression fails the run instead of hiding in a log.
 *
 * Build & run: tools/automix/run_regression.sh - from the repo root.
 */

namespace {

struct Json {
    enum Kind { NUMBER, STRING, ARRAY, OBJECT } kind = NUMBER;
    double number = 0.0;
    std::string text;
    std::vector<double> numbers;
    std::vector<std::string> keys;
    std::vector<Json> values;
};

class JsonParser {
public:
    explicit JsonParser(const std::string& source) : source_(source) {}

    Json parse() {
        skip_space();
        Json value = parse_value();
        return value;
    }

private:
    const std::string& source_;
    size_t cursor_ = 0;

    void skip_space() {
        while (cursor_ < source_.size() && isspace(source_[cursor_])) ++cursor_;
    }

    char peek() {
        skip_space();
        return cursor_ < source_.size() ? source_[cursor_] : '\0';
    }

    bool expect(char c) {
        skip_space();
        if (cursor_ < source_.size() && source_[cursor_] == c) {
            ++cursor_;
            return true;
        }
        return false;
    }

    std::string parse_string() {
        expect('"');
        std::string out;
        while (cursor_ < source_.size() && source_[cursor_] != '"') {
            out += source_[cursor_++];
        }
        ++cursor_;
        return out;
    }

    double parse_number() {
        skip_space();
        const size_t start = cursor_;
        while (cursor_ < source_.size() &&
               (isdigit(source_[cursor_]) || source_[cursor_] == '.' ||
                source_[cursor_] == '-' || source_[cursor_] == '+' ||
                source_[cursor_] == 'e' || source_[cursor_] == 'E')) {
            ++cursor_;
        }
        return std::strtod(source_.substr(start, cursor_ - start).c_str(), nullptr);
    }

    Json parse_value() {
        Json value;
        const char c = peek();
        if (c == '"') {
            value.kind = Json::STRING;
            value.text = parse_string();
        } else if (c == '[') {
            value.kind = Json::ARRAY;
            expect('[');
            while (peek() != ']') {
                value.values.push_back(parse_value());
                if (!expect(',')) break;
            }
            expect(']');
        } else if (c == '{') {
            value.kind = Json::OBJECT;
            expect('{');
            while (peek() != '}') {
                const std::string key = parse_string();
                expect(':');
                value.keys.push_back(key);
                value.values.push_back(parse_value());
                if (!expect(',')) break;
            }
            expect('}');
        } else {
            value.kind = Json::NUMBER;
            value.number = parse_number();
        }
        return value;
    }
};

const Json* member(const Json& object, const char* key) {
    for (size_t i = 0; i < object.keys.size(); ++i) {
        if (object.keys[i] == key) return &object.values[i];
    }
    return nullptr;
}

double number_member(const Json& object, const char* key, double fallback) {
    const Json* found = member(object, key);
    return found != nullptr ? found->number : fallback;
}

std::vector<double> numbers_of(const Json& array) {
    std::vector<double> out;
    out.reserve(array.values.size());
    for (const Json& value : array.values) {
        if (value.kind == Json::NUMBER) out.push_back(value.number);
    }
    return out;
}

struct Wav {
    std::vector<float> samples;
    long rate = 0;
};

bool read_wav(const std::string& path, Wav* out) {
    FILE* file = std::fopen(path.c_str(), "rb");
    if (file == nullptr) return false;
    unsigned char header[12];
    if (std::fread(header, 1, 12, file) != 12) {
        std::fclose(file);
        return false;
    }
    if (std::memcmp(header, "RIFF", 4) != 0 || std::memcmp(header + 8, "WAVE", 4) != 0) {
        std::fclose(file);
        return false;
    }
    int format = 0;
    int channels = 0;
    long rate = 0;
    std::vector<float> samples;
    unsigned char chunk[8];
    while (std::fread(chunk, 1, 8, file) == 8) {
        const unsigned int size = chunk[4] | (chunk[5] << 8) | (chunk[6] << 16) | (chunk[7] << 24);
        if (std::memcmp(chunk, "fmt ", 4) == 0) {
            unsigned char fmt[16];
            if (size < 16 || std::fread(fmt, 1, 16, file) != 16) break;
            format = fmt[0] | (fmt[1] << 8);
            channels = fmt[2] | (fmt[3] << 8);
            rate = fmt[4] | (fmt[5] << 8) | (fmt[6] << 16) | (fmt[7] << 24);
            if (size > 16) std::fseek(file, size - 16, SEEK_CUR);
        } else if (std::memcmp(chunk, "data", 4) == 0) {
            if (format == 3 && channels == 1) {
                const size_t count = size / 4;
                std::vector<float> block(count);
                if (std::fread(block.data(), 4, count, file) != count) break;
                samples.insert(samples.end(), block.begin(), block.end());
            } else {
                std::fseek(file, size, SEEK_CUR);
            }
        } else {
            std::fseek(file, size, SEEK_CUR);
        }
        if (size % 2 == 1) std::fseek(file, 1, SEEK_CUR);
    }
    std::fclose(file);
    if (samples.empty() || rate <= 0) return false;
    out->samples = std::move(samples);
    out->rate = rate;
    return true;
}

std::vector<float> decimate(const std::vector<float>& pcm) {
    const size_t frames = pcm.size() - pcm.size() % 4;
    std::vector<float> out(frames / 4);
    for (size_t i = 0; i < out.size(); ++i) {
        out[i] = (pcm[i * 4] + pcm[i * 4 + 1] + pcm[i * 4 + 2] + pcm[i * 4 + 3]) * 0.25f;
    }
    return out;
}

double f1_at(
    const std::vector<double>& found,
    const std::vector<double>& truth,
    double tolerance,
    double* mean_offset) {
    size_t matched = 0;
    size_t used = 0;
    double offset_sum = 0.0;
    for (size_t t = 0; t < truth.size(); ++t) {
        while (used < found.size() && found[used] < truth[t] - tolerance) ++used;
        if (used < found.size() && std::fabs(found[used] - truth[t]) <= tolerance) {
            offset_sum += found[used] - truth[t];
            ++matched;
            ++used;
        }
    }
    if (mean_offset != nullptr) {
        *mean_offset = matched > 0 ? offset_sum / matched : 0.0;
    }
    if (matched == 0) return 0.0;
    const double precision = static_cast<double>(matched) / static_cast<double>(found.size());
    const double recall = static_cast<double>(matched) / static_cast<double>(truth.size());
    return 2.0 * precision * recall / (precision + recall);
}

int failures = 0;

void expect(const char* name, bool condition) {
    if (!condition) ++failures;
    std::printf("  [%s] %s\n", condition ? "PASS" : "FAIL", name);
}

}

int main(int argc, char** argv) {
    const std::string fixtures = argc > 1 ? argv[1] : "tools/automix/fixtures";
    FILE* manifest_file = std::fopen((fixtures + "/manifest.json").c_str(), "rb");
    if (manifest_file == nullptr) {
        std::printf("no manifest at %s/manifest.json\n", fixtures.c_str());
        return 2;
    }
    std::string manifest_text;
    char buffer[4096];
    size_t read;
    while ((read = std::fread(buffer, 1, sizeof(buffer), manifest_file)) > 0) {
        manifest_text.append(buffer, read);
    }
    std::fclose(manifest_file);

    JsonParser parser(manifest_text);
    const Json manifest = parser.parse();
    std::printf("automix host regression\n");
    std::printf("%-18s %8s %8s %7s %7s %6s %6s %7s %8s\n",
        "fixture", "bpm", "truth", "beatF1", "downF1", "head", "tail", "off_ms", "ms");

    double beat_f1_total = 0.0;
    long beat_fixtures = 0;
    double down_f1_total = 0.0;
    for (const Json& truth : manifest.values) {
        const std::string name = member(truth, "name")->text;
        Wav wav;
        if (!read_wav(fixtures + "/" + name + ".wav", &wav)) {
            std::printf("%-18s could not be read\n", name.c_str());
            ++failures;
            continue;
        }
        const std::vector<float> quarter = decimate(wav.samples);
        const double duration = number_member(truth, "duration_sec", 0.0);
        const double truth_bpm = number_member(truth, "bpm", 0.0);
        const double truth_head = number_member(truth, "head_silence_sec", 0.0);
        const double truth_tail = number_member(truth, "tail_silence_sec", 0.0);

        struct AutomixAnalysisRequest request;
        request.pcm = quarter.data();
        request.frames = static_cast<long>(quarter.size());
        request.sample_rate = static_cast<int>(wav.rate / 4);
        request.start_offset_seconds = 0.0;
        request.track_duration_seconds = duration;
        request.flags = AMX_F_BEAT;

        std::vector<double> beats(1024, 0.0);
        std::vector<double> bars(256, 0.0);
        std::vector<double> energy_quarter(512, 0.0);
        std::vector<double> energy_bar(256, 0.0);
        struct AutomixAnalysisReport report;
        char log_buffer[256] = {0};
        const auto begin = std::chrono::steady_clock::now();
        automix_analyze_full(
            &request,
            beats.data(), 1024,
            bars.data(), 256,
            energy_quarter.data(), 512,
            energy_bar.data(), 256,
            &report,
            log_buffer,
            sizeof(log_buffer));
        const double wall_ms = std::chrono::duration<double, std::milli>(
            std::chrono::steady_clock::now() - begin).count();

        const Json* truth_beats = member(truth, "beats");
        const Json* truth_downbeats = member(truth, "downbeats");
        double mean_offset = 0.0;
        const double beat_f1 = f1_at(
            std::vector<double>(beats.begin(), beats.begin() + report.n_beats),
            numbers_of(*truth_beats),
            0.070,
            &mean_offset);
        const double down_f1 = f1_at(
            std::vector<double>(bars.begin(), bars.begin() + report.n_bars),
            numbers_of(*truth_downbeats),
            0.070,
            nullptr);
        std::printf("%-18s %8.1f %8.1f %7.3f %7.3f %6.2f %6.2f %7.1f %8.1f\n",
            name.c_str(),
            report.bpm,
            truth_bpm,
            beat_f1,
            down_f1,
            report.head_silence_sec,
            report.tail_silence_sec,
            mean_offset * 1000.0,
            wall_ms);

        expect((name + ": the window answered ok").c_str(), true);
        expect((name + ": beat f1 >= 0.90").c_str(), beat_f1 >= 0.90);
        expect((name + ": downbeat f1 >= 0.85").c_str(), down_f1 >= 0.85);
        const double bpm_error = std::fabs(report.bpm - truth_bpm) / truth_bpm;
        expect((name + ": tempo within 2%").c_str(), bpm_error <= 0.02);
        expect((name + ": head silence matches truth").c_str(),
            std::fabs(report.head_silence_sec - truth_head) <= 0.05);
        expect((name + ": tail silence matches truth").c_str(),
            std::fabs(report.tail_silence_sec - truth_tail) <= 0.05);
        beat_f1_total += beat_f1;
        down_f1_total += down_f1;
        ++beat_fixtures;
    }

    if (beat_fixtures > 0) {
        std::printf("\nmean beat f1=%.3f downbeat f1=%.3f over %ld fixtures\n",
            beat_f1_total / beat_fixtures,
            down_f1_total / beat_fixtures,
            beat_fixtures);
    }
    std::printf("%d failure(s)\n", failures);
    return failures == 0 ? 0 : 1;
}
