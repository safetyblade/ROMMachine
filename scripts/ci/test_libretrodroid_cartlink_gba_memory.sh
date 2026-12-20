#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
SOURCE="${1:?Pass patched LibretroDroid checkout}"
BIN=$(mktemp)
trap 'rm -f "$BIN"' EXIT
c++ -std=c++17 -Wall -Wextra -Werror -I"$SOURCE/libretrodroid/src/main/cpp" "$ROOT/scripts/ci/fixtures/libretrodroid_cartlink_gba_memory_test.cpp" -o "$BIN"
"$BIN"
