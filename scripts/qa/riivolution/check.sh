#!/usr/bin/env bash
# Standalone diagnostic. Run from an isolated work directory, never the product build.
set -euo pipefail
ulimit -c 0
src=$(cd "$(dirname "$0")" && pwd)
export ZIG_GLOBAL_CACHE_DIR="$PWD/cache" ZIG_LOCAL_CACHE_DIR="$PWD/local"
export SYS="$PWD/system" SAVE="$PWD/qa-save"
mkdir -p "$SAVE"
sha256sum dolphin_libretro_android.so proof/proof.iso proof/stage/launch.json
for name in mem control probe; do
    zig cc -target aarch64-linux-android -ffreestanding -fPIC -fno-stack-protector -I. \
        -c "$src/$name.c" -o "$name.o"
    if [[ $name == probe ]]; then
        zig ld.lld -pie -dynamic-linker /system/bin/linker64 -L android/system/lib64 \
            -o probe probe.o dolphin_libretro_android.so -lc -ldl --allow-shlib-undefined
    else
        zig ld.lld -shared -L android/system/lib64 -o "$name.so" "$name.o" -lc -ldl
    fi
done

run_probe() {
    local name=$1
    export GAME="$PWD/$2"
    timeout 50 qemu-aarch64 -L "$PWD/android" -E "LD_PRELOAD=$PWD/mem.so${3:-}" \
        -E "LD_LIBRARY_PATH=$PWD:/system/lib64" ./probe >"$name.log" 2>&1
    echo "$name"
    grep -E 'SCM Git revision|Starting core|Iconv initialization|ASCII-only|fst:|exec 2a|race:' "$name.log"
}

run_probe original proof/proof.iso
run_probe selected proof/stage/launch.json
# Character conversion control only for this known all-ASCII synthetic image.
run_probe ascii proof/stage/launch.json ":$PWD/control.so"
grep -qx 'mem 00000000 exec 2a' original.log
grep -qx 'race: BASE' original.log
grep -qx 'fst: 726163652e62696e' original.log
grep -qx 'mem 52494921 exec 2a' selected.log
grep -qx 'race: MOD!' ascii.log
if ! grep -qx 'race: MOD!' selected.log || ! grep -qx 'fst: 726163652e62696e' selected.log; then
    echo 'FAIL: native folder replacement did not reach Wii RAM.' >&2
    exit 1
fi
if [[ -d sjis ]]; then
    run_probe japanese sjis/stage/launch.json
    # 車.bin and its zero padding in Shift-JIS.
    grep -qx 'fst: 8ed42e62696e0000' japanese.log
    grep -qx 'mem 52494921 exec 2a' japanese.log
    grep -qx 'race: MOD!' japanese.log
fi
