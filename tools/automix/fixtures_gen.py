#!/usr/bin/env python3
"""Deterministic fixture generator for the automix native regression suite.

Writes raw 44.1 kHz mono float WAVs plus a JSON ground truth per fixture into
tools/automix/fixtures/. The beat fixtures carry authored beat and bar times so
the harness can score the native grid; the silence fixtures carry the silence
the analyzer's own thresholds should measure, computed by a faithful port of
the analyzer's block-level logic on the same decimated signal the device feeds
the core. Run from anywhere; the output directory is resolved from this file.
"""

import json
import math
import struct
import sys
from pathlib import Path

import numpy as np

RATE = 44100
FIXTURES_DIR = Path(__file__).resolve().parent / "fixtures"
DURATION = 24.0


def band_noise(rate, amplitude, low_hz, high_hz, seed):
    n = int(0.25 * rate)
    rng = np.random.default_rng(seed)
    noise = rng.uniform(-1.0, 1.0, n)
    spectrum = np.fft.rfft(noise)
    freqs = np.fft.rfftfreq(n, 1.0 / rate)
    spectrum[(freqs < low_hz) | (freqs > high_hz)] = 0.0
    shaped = np.fft.irfft(spectrum, n)
    peak = float(np.max(np.abs(shaped)))
    if peak > 0.0:
        shaped = shaped / peak * amplitude
    return shaped.astype(np.float32)


def with_attack(burst, rate, attack):
    n = len(burst)
    attack_n = int(attack * rate)
    if attack_n <= 0 or attack_n >= n:
        return burst
    ramp = np.ones(n, dtype=np.float32)
    ramp[:attack_n] = np.linspace(0.0, 1.0, attack_n, dtype=np.float32)
    return (burst * ramp).astype(np.float32)


def kick(rate, amplitude):
    n = int(0.09 * rate)
    t = np.arange(n) / rate
    body = np.sin(2.0 * np.pi * 60.0 * t) * np.exp(-t * 36.0)
    click = band_noise(rate, 1.0, 1000.0, 3000.0, 7)[:n] * np.exp(-t * 300.0) * 0.4
    return with_attack((amplitude * (body + click)).astype(np.float32), rate, 0.012)


def snare(rate, amplitude):
    n = int(0.14 * rate)
    t = np.arange(n) / rate
    body = band_noise(rate, 1.0, 2500.0, 4500.0, 11)[:n] * np.exp(-t * 26.0)
    crack = 0.3 * np.sin(2.0 * np.pi * 3000.0 * t) * np.exp(-t * 90.0)
    return with_attack((amplitude * (body + crack)).astype(np.float32), rate, 0.025)


def hat(rate, amplitude):
    n = int(0.02 * rate)
    t = np.arange(n) / rate
    burst = band_noise(rate, 1.0, 3000.0, 5000.0, 3)[:n] * np.exp(-t * 220.0)
    return with_attack((amplitude * burst).astype(np.float32), rate, 0.005)


def chord(rate, amplitude, hz):
    n = int(0.16 * rate)
    t = np.arange(n) / rate
    wave = sum(0.3 * np.sin(2.0 * np.pi * f * t) for f in (hz, hz * 1.25, hz * 1.5))
    return with_attack((amplitude * wave * np.exp(-t * 22.0)).astype(np.float32), rate, 0.02)


def add_into(pcm, burst, at):
    start = int(at * RATE)
    end = min(len(pcm), start + len(burst))
    if start < len(pcm):
        pcm[start:end] += burst[: end - start]


def bass(rate, amplitude):
    n = int(0.35 * rate)
    t = np.arange(n) / rate
    wave = np.sin(2.0 * np.pi * 41.0 * t) + 0.3 * np.sin(2.0 * np.pi * 82.0 * t)
    return with_attack((amplitude * wave * np.exp(-t * 4.0)).astype(np.float32), rate, 0.02)


def beat_grid(bpm, duration, drift=0.0):
    interval = 60.0 / bpm
    beats = []
    t = 0.0
    while t < duration:
        beats.append(round(t, 6))
        t += interval * (1.0 + drift * t / duration)
    return beats


def build_metronome(spec, duration=DURATION, level=1.0):
    pcm = np.zeros(int(duration * RATE), dtype=np.float32)
    beats = beat_grid(spec["bpm"], duration, spec.get("drift", 0.0))
    for index, t in enumerate(beats):
        if t >= duration:
            break
        beat_at = t
        strong = index % spec["beats_per_bar"] == 0
        if spec["pattern"] == "four":
            kick_amp = spec.get("strong_kick", 0.6)
            add_into(pcm, kick(RATE, kick_amp * level), beat_at)
            if index % spec["beats_per_bar"] in (1, 3):
                add_into(pcm, snare(RATE, 0.35 * level), beat_at)
            add_into(pcm, hat(RATE, 0.16 * level), beat_at)
            if strong:
                add_into(pcm, bass(RATE, 0.8 * level), beat_at)
            eighth = t + 0.5 * (60.0 / spec["bpm"])
            if eighth < duration:
                swing = 0.5 * (60.0 / spec["bpm"]) * (0.33 if spec.get("swing") else 0.0)
                add_into(pcm, hat(RATE, 0.10 * level), min(duration - 0.05, eighth + swing))
        elif spec["pattern"] == "halftime":
            add_into(pcm, hat(RATE, 0.12 * level), beat_at)
            if strong:
                add_into(pcm, kick(RATE, 0.9 * level), beat_at)
                add_into(pcm, bass(RATE, 0.45 * level), beat_at)
            if index % 4 == 2:
                add_into(pcm, snare(RATE, 0.5 * level), beat_at)
        elif spec["pattern"] == "waltz":
            if strong:
                add_into(pcm, kick(RATE, 0.9 * level), beat_at)
                add_into(pcm, bass(RATE, 0.5 * level), beat_at)
            else:
                add_into(pcm, chord(RATE, 0.25 * level, 440.0 if index % 3 == 1 else 554.0), beat_at)
    peak = float(np.max(np.abs(pcm))) if len(pcm) else 1.0
    if peak > 0.95:
        pcm *= 0.95 / peak
    return pcm, beats


def add_noise_floor(pcm, level):
    noise = band_noise(RATE, 1.0, 2000.0, 5000.0, 5)
    while len(noise) < len(pcm):
        noise = np.concatenate([noise, noise])
    pcm += noise[: len(pcm)] * level


def decimate(pcm):
    trimmed = pcm[: len(pcm) - len(pcm) % 4]
    return trimmed.reshape(-1, 4).mean(axis=1).astype(np.float32)


def block_rms(pcm, rate, window):
    count = len(pcm) // window
    values = []
    for i in range(count):
        block = pcm[i * window : (i + 1) * window]
        values.append(math.sqrt(float(np.mean(block.astype(np.float64) ** 2))))
    return values


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[int((len(ordered) - 1) * fraction)]


def measure_head_silence(pcm, rate):
    window = round(0.25 * rate)
    windows = min(len(pcm) // window, 48)
    if windows < 2:
        return 0.0
    levels = block_rms(pcm, rate, window)[:windows]
    noise_floor = percentile(levels, 0.05)
    reference = percentile(levels, 0.85)
    if reference <= 0.0:
        return 0.0
    active = max(0.0025, min(noise_floor * 2.6, reference * 0.28), reference * 0.1)
    threshold = max(0.0015, min(active * 0.25, reference * 0.04))
    quiet = 0
    while quiet < windows and levels[quiet] < threshold:
        quiet += 1
    silence = quiet * 0.25
    if silence < 0.3:
        return 0.0
    return min(silence, 10.0)


def measure_tail_silence(pcm, rate, duration):
    window_sec = len(pcm) / rate
    if window_sec < 2.0:
        return 0.0
    window = round(0.25 * rate)
    windows = min(int(window_sec / 0.25), len(pcm) // window)
    if windows < 4:
        return 0.0
    levels = block_rms(pcm, rate, window)[:windows]
    noise_floor = percentile(levels, 0.05)
    reference = percentile(levels, 0.85)
    if reference <= 0.0:
        return 0.0
    active = max(0.0025, min(noise_floor * 2.6, reference * 0.28), reference * 0.1)
    threshold = max(0.0015, min(active * 0.25, reference * 0.04))
    quiet_start = windows
    while quiet_start > 0 and levels[quiet_start - 1] < threshold:
        quiet_start -= 1
    if quiet_start == 0:
        return 0.0
    silence = duration - (0.0 + quiet_start * 0.25)
    if silence < 0.5:
        return 0.0
    return min(silence, 12.0)


def write_wav(path, pcm):
    data = pcm.astype(np.float32).tobytes()
    header = b"".join(
        [
            struct.pack("<4sI4s", b"RIFF", 36 + len(data), b"WAVE"),
            struct.pack(
                "<4sIHHIIHH",
                b"fmt ",
                16,
                3,
                1,
                RATE,
                RATE * 4,
                4,
                32,
            ),
            struct.pack("<4sI", b"data", len(data)),
        ]
    )
    path.write_bytes(header + data)


BEAT_SPECS = [
    {"name": "beat_120", "bpm": 120.0, "pattern": "four", "beats_per_bar": 4},
    {"name": "beat_098", "bpm": 98.0, "pattern": "four", "beats_per_bar": 4},
    {"name": "beat_140", "bpm": 140.0, "pattern": "four", "beats_per_bar": 4},
    {"name": "beat_174", "bpm": 174.0, "pattern": "four", "beats_per_bar": 4},
    {"name": "beat_drift_128", "bpm": 128.0, "pattern": "four", "beats_per_bar": 4, "drift": 0.02},
    {"name": "beat_swing_112", "bpm": 112.0, "pattern": "four", "beats_per_bar": 4, "swing": True},
    {"name": "beat_halftime_100", "bpm": 100.0, "pattern": "halftime", "beats_per_bar": 4},
    {"name": "beat_waltz_93", "bpm": 93.0, "pattern": "waltz", "beats_per_bar": 3},
    {"name": "beat_quiet_126", "bpm": 126.0, "pattern": "four", "beats_per_bar": 4, "level": 0.3},
    {"name": "beat_accent_152", "bpm": 152.0, "pattern": "four", "beats_per_bar": 4, "strong_kick": 0.95},
]


def beat_fixture(spec):
    pcm, beats = build_metronome(spec)
    if spec.get("level", 1.0) < 1.0:
        add_noise_floor(pcm, 0.001)
    quarter = decimate(pcm)
    downbeats = [b for i, b in enumerate(beats) if i % spec["beats_per_bar"] == 0]
    return pcm, {
        "name": spec["name"],
        "kind": "beat",
        "rate": RATE,
        "quarter_rate": RATE // 4,
        "duration_sec": DURATION,
        "bpm": spec["bpm"],
        "beats": beats,
        "downbeats": downbeats,
        "beats_per_bar": spec["beats_per_bar"],
        "head_silence_sec": measure_head_silence(quarter, RATE // 4),
        "tail_silence_sec": measure_tail_silence(quarter, RATE // 4, DURATION),
    }


def silence_fixture(name, head_silence, tail_silence):
    spec = {"bpm": 120.0, "pattern": "four", "beats_per_bar": 4}
    pcm, beats = build_metronome(spec, duration=DURATION - head_silence - tail_silence)
    if head_silence > 0:
        pcm = np.concatenate([np.zeros(int(head_silence * RATE), dtype=np.float32), pcm])
    if tail_silence > 0:
        pcm = np.concatenate([pcm, np.zeros(int(tail_silence * RATE), dtype=np.float32)])
    pcm = pcm[: int(DURATION * RATE)]
    quarter = decimate(pcm)
    beats = [round(b + head_silence, 6) for b in beats]
    downbeats = [b for i, b in enumerate(beats) if i % 4 == 0]
    return pcm, {
        "name": name,
        "kind": "silence",
        "rate": RATE,
        "quarter_rate": RATE // 4,
        "duration_sec": DURATION,
        "bpm": spec["bpm"],
        "beats": beats,
        "downbeats": downbeats,
        "beats_per_bar": 4,
        "head_silence_sec": measure_head_silence(quarter, RATE // 4),
        "tail_silence_sec": measure_tail_silence(quarter, RATE // 4, DURATION),
    }


def main():
    FIXTURES_DIR.mkdir(parents=True, exist_ok=True)
    manifest = []
    for spec in BEAT_SPECS:
        pcm, truth = beat_fixture(spec)
        write_wav(FIXTURES_DIR / f"{truth['name']}.wav", pcm)
        manifest.append(truth)
        print(f"{truth['name']}: beats={len(truth['beats'])} head={truth['head_silence_sec']:.2f} tail={truth['tail_silence_sec']:.2f}")
    for name, head, tail in (
        ("silence_head_2s", 2.0, 0.0),
        ("silence_tail_3s", 0.0, 3.0),
        ("silence_both", 1.5, 4.0),
    ):
        pcm, truth = silence_fixture(name, head, tail)
        write_wav(FIXTURES_DIR / f"{name}.wav", pcm)
        manifest.append(truth)
        print(f"{name}: head={truth['head_silence_sec']:.2f} tail={truth['tail_silence_sec']:.2f}")
    (FIXTURES_DIR / "manifest.json").write_text(json.dumps(manifest, indent=1))
    print(f"wrote {len(manifest)} fixtures to {FIXTURES_DIR}")


if __name__ == "__main__":
    sys.exit(main())
