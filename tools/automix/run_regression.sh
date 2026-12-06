#!/bin/bash
# Regenerates the deterministic fixtures, compiles the host regression harness
# on a plain g++ toolchain and runs it against the same core the device
# builds. Failures exit non-zero so the suite can gate a change.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CORE="$ROOT/krespot-player/src/main/cpp/automix"
HOST="$ROOT/krespot-player/src/host"
FIXTURES="$ROOT/tools/automix/fixtures"
BIN="$ROOT/tools/automix/host_regression"

python3 "$ROOT/tools/automix/fixtures_gen.py"

g++ -std=c++17 -O2 -Wall -Wextra -Wno-unused-parameter \
    -I"$CORE" -I"$ROOT/krespot-player/src/main/cpp" \
    "$HOST/automix_host_regression.cpp" \
    "$CORE/automix_native.cpp" \
    "$CORE/beat_engine.cpp" \
    "$CORE/arena.cpp" \
    "$CORE/neon_kernels_scalar.cpp" \
    "$CORE/kissfft/kiss_fft.c" \
    "$CORE/kissfft/kiss_fftr.c" \
    -lm -o "$BIN"

"$BIN" "$FIXTURES"
