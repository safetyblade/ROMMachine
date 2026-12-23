#!/usr/bin/env bash
# Run in an isolated scratch copy of the existing Wii QA environment after check.sh.
set -euo pipefail
ulimit -c 0
src=$(cd "$(dirname "$0")" && pwd)
cpp="${LIBRETRODROID_SOURCE_DIR:?patched host checkout}/libretrodroid/src/main/cpp"
export ZIG_GLOBAL_CACHE_DIR="$PWD/cache" ZIG_LOCAL_CACHE_DIR="$PWD/local"
export SYS="$PWD/system" SAVE="$PWD/ports-save"
mkdir -p "$SAVE"
sha256sum dolphin_libretro_android.so "$cpp/input.cpp"
c++ -std=c++17 -I"${HOST_INPUT_TEST_DIR:?test_libretrodroid_input.sh output}/include" \
    -I"$cpp" -I"$cpp/libretro/libretro-common/include" "$src/ports.cpp" "$cpp/input.cpp" -o ports
./ports >samples.h
PYTHONPATH="$src" python3 -B - <<'PY'
from fixture import disc, Path
import json
Path('ports.iso').write_bytes(disc(ports=True))
config = json.loads(Path('proof/stage/launch.json').read_text())
config["base-file"] = str(Path('ports.iso').resolve())
Path('ports.json').write_text(json.dumps(config))
PY
zig cc -target aarch64-linux-android -ffreestanding -fPIC -fno-stack-protector \
    -I. -DPORT_TEST -c "$src/probe.c" -o ports.o
zig ld.lld -pie -dynamic-linker /system/bin/linker64 -L android/system/lib64 \
    -o port-probe ports.o dolphin_libretro_android.so -lc -ldl --allow-shlib-undefined
unset OLD
for mode in legacy ordinary modified; do
    export GAME="$PWD/ports.json"
    if [[ $mode == ordinary ]]; then export GAME="$PWD/ports.iso"; fi
    if [[ $mode == legacy ]]; then export OLD=1; else unset OLD; fi
    log="ports-$mode.log"
    timeout 50 qemu-aarch64 -L "$PWD/android" -E "LD_PRELOAD=$PWD/mem.so" \
        -E "LD_LIBRARY_PATH=$PWD:/system/lib64" ./port-probe >"$log" 2>&1
    echo "$mode"
    if [[ $mode == ordinary ]]; then grep -qx 'race: BASE' "$log"; else grep -qx 'race: MOD!' "$log"; fi
    if [[ $mode == legacy ]]; then
        grep -q 'c0000000:00000000 .*phase=0 valid=1' "$log"
    else
        for phase in 0 1 2 3; do grep -q "phase=$phase valid=1" "$log"; done
    fi
    grep ' SI phase=.*valid=1' "$log"
done
