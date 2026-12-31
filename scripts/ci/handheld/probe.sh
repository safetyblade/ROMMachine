#!/usr/bin/env bash
# Run from a clean checkout of the release and an already built host libretro DSO.
set -euo pipefail
ulimit -c 0
src=$(realpath "$1")
lib=$(realpath "$2")
test "$(git -C "$src" rev-parse HEAD)" = d93e4449b8b2ed334e70bd1eb629d3a4484851cb
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cc -O2 -I"$src/src/platform/libretro" "$(dirname "$0")/fixture.c" "$lib" -Wl,-rpath,"$(dirname "$lib")" -o "$work/test"
sha256sum "$lib"
timeout 15 "$work/test" write "$work/state"
timeout 15 "$work/test" read "$work/state"
if [[ -n "${3:-}" ]]; then
    timeout 15 "$work/test" read "$3"
fi
