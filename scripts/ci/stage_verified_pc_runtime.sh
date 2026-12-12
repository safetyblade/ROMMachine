#!/usr/bin/env bash
set -euo pipefail

work="$1"
repo="$2"
mkdir -p "$work"

fetch() {
  local id="$1" checksum="$2" destination="$3" archive="$work/$1.zip"
  gh api "/repos/$repo/actions/artifacts/$id/zip" > "$archive"
  printf '%s  %s\n' "$checksum" "$archive" | sha256sum --check
  unzip -q "$archive" -d "$destination"
  unlink "$archive"
}

# Wine run 48912043719 reuses the source-matched producer from 48747154290.
tree_sha="$(git ls-files spikes/pc/wine-android | LC_ALL=C sort | xargs sha256sum | sha256sum | awk '{print $1}')"
test "$tree_sha" = 97b43514e1ec7a485b7dc98ddf68bd297a2b7a8e31212229d3124013a8b7989c
fetch 16588249828 4a2cb185db48f50ff4edb5135e1ed5c5d4e9a048b3f61743ca08b17c11b4baa6 "$work/wine"
# DOSBox host and core from the independently verified producer 44454773122.
fetch 14496643310 b458661ecdcb6e83fb90ff2b80907bb7008a865b7f3482ff9f5bf1392c2d92cc "$work/host"
fetch 14496739099 f546e3505038e865b594f5adf65d4b94e8794e5eacfc2dae5dfc1b705f7262da "$work/core"
mkdir -p "$work/host/jniLibs/arm64-v8a"
cp "$work/core/libdosbox_pure_libretro_android.so" "$work/host/jniLibs/arm64-v8a/libcartdeckpc_dosbox.so"

# Carry the corresponding source and notices with the engineering delivery.
mkdir -p "$work/source"
gh api "/repos/$repo/actions/artifacts/16501653177/zip" > "$work/source/wine-corresponding-source.zip"
printf '%s  %s\n' 98bccd241e145c8b3573d372b6ae2a90936232ceb2dcc6878a39475a490bea95 \
  "$work/source/wine-corresponding-source.zip" | sha256sum --check
cp "$work/host/"{applied-host.patch,host-base-source.tar.gz,provenance.txt} "$work/source/"
cp "$work/core/"{DOSBox-Pure-LICENSE,dosbox-pure-source.tar.gz} "$work/source/"
