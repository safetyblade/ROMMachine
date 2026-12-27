#!/usr/bin/env bash
# Private Android ARM64 build; does not activate or publicly distribute Dolphin.
set -euo pipefail
readonly source_url=https://github.com/libretro/dolphin.git
readonly source_sha=32c61f9d0e933331bb7087ba57e96883241b4960
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r29}"
out="${1:?Output directory required}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
workspace="${DOLPHIN_BUILD_WORKSPACE:-$(mktemp -d)}"
mkdir -p "$workspace"
workspace="$(cd "$workspace" && pwd)"
if [[ -z "${DOLPHIN_BUILD_WORKSPACE:-}" ]]; then trap 'rm -rf "$workspace"' EXIT; fi
source_dir="$workspace/source"
if [[ ! -d "$source_dir/.git" ]]; then
    git clone --filter=blob:none --no-checkout "$source_url" "$source_dir"
fi
git -C "$source_dir" checkout --detach "$source_sha"
test "$(git -C "$source_dir" rev-parse HEAD)" = "$source_sha"
# Never silently build a locally patched engine under upstream provenance.
test -z "$(git -C "$source_dir" status --porcelain --untracked-files=no --ignore-submodules=all)"
git -C "$source_dir" submodule update --init --recursive --depth 1 --jobs 2
! git -C "$source_dir" submodule status --recursive | grep -Eq '^[-+U]'
# Native maintenance entry point, isolated from gameplay and restricted by the Kotlin host.
# The upstream source is pinned; restore the patched file on exit so cached sources stay clean.
boot="$source_dir/Source/Core/DolphinLibretro/Boot.cpp"
cp "$boot" "$workspace/cartdeck-boot-original.cpp"
trap 'cp "$workspace/cartdeck-boot-original.cpp" "$boot"; if [[ -z "${DOLPHIN_BUILD_WORKSPACE:-}" ]]; then rm -rf "$workspace"; fi' EXIT
trilogy_patch="$(realpath "$(dirname "$0")/patches/dolphin-trilogy.patch")"
git -C "$source_dir" apply --check "$trilogy_patch"
git -C "$source_dir" apply "$trilogy_patch"
restore_sources() {
    cp "$workspace/cartdeck-boot-original.cpp" "$boot"
    git -C "$source_dir" apply -R "$trilogy_patch"
    if [[ -z "${DOLPHIN_BUILD_WORKSPACE:-}" ]]; then rm -rf "$workspace"; fi
}
trap restore_sources EXIT
cat >> "$boot" <<'CARTDECK_WAD'

#ifdef ANDROID
#include <jni.h>
#include "Core/WiiUtils.h"
#include "Common/FileUtil.h"
#include "UICommon/UICommon.h"

// One call per isolated maintenance process. No live User directory is supplied.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_swordfish_lemuroid_app_shared_cartvault_DolphinWadNative_apply(
    JNIEnv* env, jobject, jstring user, jstring sys, jstring wad, jlong title, jboolean remove)
{
  if (!user || !sys || (!remove && !wad) ||
      (static_cast<u64>(title) >> 32) != 0x00010001u)
    return JNI_FALSE;
  const auto string_from_java = [env](jstring value) {
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return std::string{};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
  };
  const std::string user_dir = string_from_java(user);
  const std::string sys_dir = string_from_java(sys);
  if (user_dir.empty() || sys_dir.empty()) return JNI_FALSE;
  File::SetSysDirectory(sys_dir);
  UICommon::SetUserDirectory(user_dir);
  UICommon::CreateDirectories();
  UICommon::Init();
  // Config initialization may override the default path. Never allow it to
  // select another NAND for this maintenance operation.
  File::SetUserPath(D_WIIROOT_IDX, user_dir + "/Wii/");
  bool ok = false;
  if (remove)
    ok = WiiUtils::UninstallTitle(static_cast<u64>(title));
  else
    ok = WiiUtils::InstallWAD(string_from_java(wad));
  const bool installed = WiiUtils::IsTitleInstalled(static_cast<u64>(title));
  UICommon::Shutdown();
  return ok && (remove ? !installed : installed) ? JNI_TRUE : JNI_FALSE;
}
#endif
CARTDECK_WAD
# DolphinLibraryTools uppercases Iconv. Android libc lacks Shift-JIS for Wii disc filenames.
cmake -S "$source_dir" -B "$workspace/build" -G Ninja \
    -DLIBRETRO=ON -DUSE_SYSTEM_ICONV=OFF -DCMAKE_BUILD_TYPE=Release \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 \
    -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"
cmake --build "$workspace/build" --parallel "${NATIVE_BUILD_JOBS:-2}"
mapfile -t candidates < <(find "$workspace/build" -type f -name '*dolphin*libretro*.so')
[[ ${#candidates[@]} == 1 ]] || { echo 'Expected exactly one Dolphin core' >&2; exit 1; }
core="${candidates[0]}"
toolbin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
python3 "$(dirname "$0")/verify_gamecube_core.py" "$core" "$toolbin/llvm-readelf"
# Stage only after verification; caller decides whether/where to package privately.
cp "$core" "$out/libdolphin_modern_libretro_android.so"
"$toolbin/llvm-strip" --strip-unneeded "$out/libdolphin_modern_libretro_android.so"
python3 "$(dirname "$0")/verify_gamecube_core.py" "$out/libdolphin_modern_libretro_android.so" "$toolbin/llvm-readelf"
"$toolbin/llvm-readelf" --dyn-syms -W "$out/libdolphin_modern_libretro_android.so" > "$out/wad-maintenance-exports.txt"
grep -q "Java_com_swordfish_lemuroid_app_shared_cartvault_DolphinWadNative_apply" "$out/wad-maintenance-exports.txt"
mkdir -p "$out/system/dolphin-emu/Sys"
cp -a "$source_dir/Data/Sys/." "$out/system/dolphin-emu/Sys/"
cp "$source_dir/COPYING" "$out/DOLPHIN_COPYING"
{
    echo "upstream=$source_url"
    echo "commit=$source_sha"
    echo 'abi=arm64-v8a'
    echo 'android_api=28'
    echo 'USE_SYSTEM_ICONV=OFF'
    echo 'system_resource_path=dolphin-emu/Sys'
    echo 'save_directory_contract=<system-specific persistent saves>/User'
    echo 'cartdeck.wad_maintenance=1'
    cat "$ANDROID_NDK_HOME/source.properties"
    sha256sum "$trilogy_patch"
    git -C "$source_dir" submodule status --recursive
} > "$out/provenance.txt"
(cd "$out" && find system -type f -print0 | sort -z | xargs -0 sha256sum > assets-sha256.txt)
(cd "$out" && sha256sum libdolphin_modern_libretro_android.so > sha256.txt)
"$toolbin/llvm-readelf" -dW "$core" > "$out/elf-dependencies.txt"
python3 - "$out" "$source_sha" <<'PYZIP'
import hashlib, pathlib, sys, zipfile
out = pathlib.Path(sys.argv[1])
archive = out / 'dolphin-modern-assets.zip'
root = out / 'system/dolphin-emu/Sys'
with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED) as z:
    for path in sorted(root.rglob('*')):
        if path.is_file():
            info = zipfile.ZipInfo(path.relative_to(root).as_posix(), (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, path.read_bytes())
sha = lambda path: hashlib.sha256(path.read_bytes()).hexdigest()
(out / 'dolphin-modern.properties').write_text(
    f'upstream.revision={sys.argv[2]}\n'
    f'core.sha256={sha(out / "libdolphin_modern_libretro_android.so")}\n'
    f'assets.sha256={sha(archive)}\n')
PYZIP
echo "NATIVE BUILD PASS: $out; Android runtime/gameplay remain unverified"
