#!/usr/bin/env bash
# Isolated native CIA installer candidate. Never substitutes the legacy gameplay core.
set -euo pipefail
readonly pin=a0483e9abe8134ae6b290cdca7d49cb77689f05b
: "${ANDROID_NDK_HOME:?Android NDK r29 required}"
out="${1:?Output directory required}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
workspace="$(mktemp -d)"
trap 'rm -rf "$workspace"' EXIT
git clone --no-checkout https://github.com/libretro/citra.git "$workspace/source"
git -C "$workspace/source" checkout --detach "$pin"
test "$(git -C "$workspace/source" rev-parse HEAD)" = "$pin"
git -C "$workspace/source" submodule update --init --recursive --depth 1 --jobs 2
! git -C "$workspace/source" submodule status --recursive | grep -Eq '^[-+U]'
src="$workspace/source"
# Prevent a truncated input from getting stuck in the upstream install loop.
python3 - "$src/src/core/hle/service/am/am.cpp" "$src/src/common/error.cpp" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
text = p.read_text()
old = '            std::size_t bytes_read = file.ReadBytes(buffer.data(), buffer.size());'
assert text.count(old) == 1
text = text.replace(old, old + '\n            if (!bytes_read || bytes_read > file_size - total_bytes_read) return InstallStatus::ErrorAborted;')
p.write_text(text)

# Bionic's GNU strerror_r is available from API 23 and returns char*, like glibc.
p = Path(sys.argv[2])
text = p.read_text()
old = '#if defined(__GLIBC__) && (_GNU_SOURCE || (_POSIX_C_SOURCE < 200112L && _XOPEN_SOURCE < 600))'
assert text.count(old) == 1
p.write_text(text.replace(
    old,
    old + ' || (defined(__BIONIC__) && defined(__USE_GNU) && __ANDROID_API__ >= 23)',
))
PY
cat >> "$src/src/citra_libretro/citra_libretro.cpp" <<'CPP'

#ifdef ANDROID
#include <jni.h>
#include "core/hle/service/am/am.h"
#include "core/hle/service/fs/archive.h"
#include "core/file_sys/cia_container.h"
#include "core/hw/aes/key.h"
#include "common/file_util.h"
#include "common/logging/backend.h"

// Maintenance process only. User directory is a fresh private workspace, not
// the existing Citra NAND. No guest execution or library replacement.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_swordfish_lemuroid_app_shared_cartvault_CitraCiaNative_apply(
    JNIEnv* env, jobject, jstring root, jstring package, jlong expected)
{
    if (!root || !package) return JNI_FALSE;
    const auto from_java = [env](jstring value) {
        const char* chars = env->GetStringUTFChars(value, nullptr);
        if (!chars) return std::string{};
        std::string result(chars);
        env->ReleaseStringUTFChars(value, chars);
        return result;
    };
    const std::string user = from_java(root);
    const std::string cia = from_java(package);
    if (user.empty() || cia.empty() || user.back() != '/') return JNI_FALSE;
    FileUtil::SetUserPath(user);
    if (FileUtil::GetUserPath(FileUtil::UserPath::UserDir) != user) return JNI_FALSE;
    Common::Log::Initialize();
    Common::Log::Start();
    FileSys::CIAContainer container;
    if (container.Load(cia) != Loader::ResultStatus::Success) return JNI_FALSE;
    const auto title = container.GetTitleMetadata().GetTitleID();
    const auto high = title >> 32;
    if (title != static_cast<u64>(expected) ||
        (high != 0x00040000 && high != 0x0004000e && high != 0x0004008c) ||
        Service::AM::GetTitleMediaType(title) != Service::FS::MediaType::SDMC)
        return JNI_FALSE;
    HW::AES::InitKeys();
    return Service::AM::InstallCIA(cia) == Service::AM::InstallStatus::Success ? JNI_TRUE : JNI_FALSE;
}
#endif
CPP
# This isolated JNI installer never starts graphics. glslang does not need
# an external SPIR-V optimizer for the CIA maintenance build.
# Android logging in the pinned frontend requires liblog on the final shared target.
printf "\ntarget_link_libraries(citra_libretro PRIVATE log)\n" >> "$src/src/citra_libretro/CMakeLists.txt"
cmake -S "$src" -B "$workspace/build" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 \
  -DENABLE_LIBRETRO=ON -DENABLE_QT=OFF -DENABLE_SDL2=OFF -DENABLE_TESTS=OFF \
  -DENABLE_WEB_SERVICE=OFF -DENABLE_SCRIPTING=OFF -DENABLE_OPENAL=OFF \
  -DENABLE_CUBEB=OFF -DENABLE_LIBUSB=OFF -DENABLE_OPT=OFF -DCITRA_WARNINGS_AS_ERRORS=OFF
cmake --build "$workspace/build" --target citra_libretro --parallel "${NATIVE_BUILD_JOBS:-2}"
mapfile -t cores < <(find "$workspace/build" -type f -name '*citra_libretro_android.so')
test "${#cores[@]}" = 1
core="$out/libcartdeck_cia_installer.so"
cp "${cores[0]}" "$core"
readelf="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
"$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$core"
"$readelf" --dyn-syms -W "$core" > "$out/exports.txt"
grep -q 'Java_com_swordfish_lemuroid_app_shared_cartvault_CitraCiaNative_apply' "$out/exports.txt"
"$readelf" -dW "$core" > "$out/dependencies.txt"
grep -Fq "[liblog.so]" "$out/dependencies.txt"
python3 - "$core" "$readelf" <<'PY'
import pathlib, subprocess, sys
sys.path.insert(0, "scripts/ci")
from verify_gamecube_core import verify_android_elf
core = pathlib.Path(sys.argv[1])
verify_android_elf(core.read_bytes(), subprocess.check_output([sys.argv[2], "-dW", core], text=True))
PY
printf 'revision=%s\ncore.sha256=%s\n' "$pin" "$(sha256sum "$core" | cut -d ' ' -f1)" > "$out/citra-maintenance.properties"
cp "$src/license.txt" "$out/CITRA_LICENSE"
git -C "$src" diff > "$out/source.patch"
git -C "$src" submodule status --recursive > "$out/submodule-revisions.txt"
echo 'Citra CIA candidate built; device install, storage compatibility and guest recognition remain unverified.'
