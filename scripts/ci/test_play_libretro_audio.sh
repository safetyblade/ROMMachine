#!/usr/bin/env bash
# Exercise the actual patched Play! audio translation unit with only the
# upstream interface types stubbed. No emulator or Android runtime claim.
set -euo pipefail
src="${1:?Usage: test_play_libretro_audio.sh PLAY_SOURCE}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/sound" "$tmp/ext"
cat > "$tmp/sound/SoundHandler.h" <<'EOF'
#pragma once
#include <cstdint>
using int16 = int16_t;
class CSoundHandler {
public:
    virtual ~CSoundHandler() = default;
    virtual void Reset() = 0;
    virtual void Write(int16*, unsigned int, unsigned int) = 0;
    virtual bool HasFreeBuffers() = 0;
    virtual void RecycleBuffers() = 0;
};
EOF
cat > "$tmp/ext/libretro.h" <<'EOF'
#pragma once
#include <cstddef>
#include <cstdint>
using retro_audio_sample_batch_t = size_t (*)(const int16_t*, size_t);
EOF
cat > "$tmp/test.cpp" <<'EOF'
#include "SH_LibreAudio.h"
#include "ext/libretro.h"
#include <cassert>
#include <vector>

static CSH_LibreAudio core;
static std::vector<int16> received;
static bool reenter;
static size_t receive(const int16* samples, size_t frames) {
    received.insert(received.end(), samples, samples + frames * 2);
    if(reenter) {
        reenter = false;
        int16 next[] = {9, 10};
        core.Write(next, 2, 44100); // Would deadlock if callback held the lock.
    }
    return frames;
}
retro_audio_sample_batch_t g_set_audio_sample_batch_cb = receive;
int main() {
    int16 a[] = {1, 2, 3, 4};
    int16 b[] = {5, 6, 7, 8};
    core.Write(a, 4, 44100);
    core.Write(b, 4, 44100);
    reenter = true;
    core.ProcessBuffer();
    assert((received == std::vector<int16>{1,2,3,4,5,6,7,8}));
    core.ProcessBuffer();
    assert((received == std::vector<int16>{1,2,3,4,5,6,7,8,9,10}));
    core.ProcessBuffer();
    assert(received.size() == 10);
    core.Write(a, 4, 44100);
    core.Reset();
    core.ProcessBuffer();
    assert(received.size() == 10);
    received.clear();
    std::vector<int16> oversized(50000, 12);
    core.Write(oversized.data(), oversized.size(), 44100);
    core.ProcessBuffer();
    assert(received.size() == 44100);
    received.clear();
    core.Write(oversized.data(), oversized.size(), 44100);
    core.Write(b, 4, 44100);
    core.ProcessBuffer();
    assert((received == std::vector<int16>{5,6,7,8}));
}
EOF
c++ -std=c++17 -pthread -I "$tmp" -I "$src/Source/ui_libretro" \
    "$src/Source/ui_libretro/SH_LibreAudio.cpp" "$tmp/test.cpp" -o "$tmp/test"
timeout 15 "$tmp/test"
echo "Play! audio queue fixture PASS"
