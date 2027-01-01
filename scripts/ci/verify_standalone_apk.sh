#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
: "${ANDROID_HOME:?Android SDK is required}"
: "${CARTDECK_VERSION_CODE:?Expected version code is required}"
out="${CARTDECK_OUTPUT:-dist/cartdeck}"
evidence="$out/evidence"
mkdir -p "$evidence"
rm -f "$out/CARTDECK_STANDALONE_ARM64_DEBUG.apk"
mapfile -t apks < <(find lemuroid-app/build/outputs/apk -type f -name '*.apk' | sort)
[[ "${#apks[@]}" -eq 1 ]] || { printf 'Expected exactly one APK; found %s\n' "${#apks[@]}" >&2; exit 1; }
case "${apks[0]}" in
  */freeBundle/debug/*.apk) ;;
  *) echo 'Unexpected APK variant.' >&2; exit 1 ;;
esac
source="${apks[0]}"
"$ANDROID_HOME/build-tools/34.0.0/aapt" dump badging "$source" > "$evidence/package.txt"
grep -F "package: name='dev.prestwich.cartdeck.debug'" "$evidence/package.txt"
grep -F "versionCode='$CARTDECK_VERSION_CODE'" "$evidence/package.txt"
grep -Ei 'application-label.*CARTDECK' "$evidence/package.txt"
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify --verbose --print-certs "$source" > "$evidence/signing.txt"
grep -Fi 'Signer #1 certificate SHA-256 digest: ce3ebf1d972c09583470e184d9b86edd20eb4679fedc632d31ac9f58e8741fc8' "$evidence/signing.txt"
python3 scripts/p0_apk_inventory.py "$source" "$evidence"
python3 scripts/ci/cartlink_footprint.py "$source" | tee "$evidence/cartlink-footprint.txt"
if grep -qE 'lib/(x86|x86_64|armeabi-v7a)/' "$evidence/native-libraries.tsv"; then
  echo 'Unexpected non-ARM64 native libraries.' >&2
  exit 1
fi
python3 - "$source" <<'PY'
import os
import sys
import zipfile
from pathlib import Path
apk = Path(sys.argv[1])
# Exact APK_BYTES from canonical run 49082877103, before PC retirement.
baseline = 649335615
print(f"APK_REDUCTION_BYTES: {baseline - apk.stat().st_size}")
with zipfile.ZipFile(apk) as bundle:
    removed = [name for name in bundle.namelist()
               if any(token in name.lower() for token in
                      ("dosbox", "libcartdeckpc", "pc-wine", "libwine", "wine-rootfs", "cartmod"))]
    if removed:
        raise SystemExit(f"Retired content packaged: {removed}")
    print(f"UNCOMPRESSED_APK_CONTENT_BYTES: {sum(item.file_size for item in bundle.infolist())}")
limit = int(os.environ.get("CARTDECK_APK_MAX_MIB", "100"))
assert 1 <= limit <= 512, "Invalid engineering APK size limit"
if os.environ.get("CARTDECK_COMPLETE_ARM64_VITA") == "1":
    # Complete ARM64 delivery only. The connected native and Vita host gates also run before publication.
    assert limit == 288, "Unexpected connected Vita APK budget"
    expected = Path("work/connected/vita/jniLibs/arm64-v8a/libVita3K.so")
    with zipfile.ZipFile(apk) as bundle:
        names = bundle.namelist()
        assert not any(token in name.lower() for name in names for token in
                       ("armsx3", "rpcs3", "cartdeck_ps3", "cartdeckps3", "/ps3/")), "Retired PS3 payload"
        assert {n.split("/")[1] for n in names if n.startswith("lib/") and n.endswith(".so")} == {"arm64-v8a"}
        assert expected.stat().st_size > 0 and bundle.read("lib/arm64-v8a/libVita3K.so") == expected.read_bytes(), \
            "Vita component differs from verified build"
elif limit > 256:
    # Preserve the separate legacy verification policy for other callers.
    import subprocess
    subprocess.run([sys.executable, "scripts/ps3/verify_apk.py", sys.argv[1]], check=True)
assert Path(sys.argv[1]).stat().st_size < limit * 1024 * 1024, f"APK exceeds {limit} MiB"
PY
# Only stage the APK after all identity and signing checks succeed.
cp "$source" "$out/CARTDECK_STANDALONE_ARM64_DEBUG.apk"
(cd "$out" && sha256sum CARTDECK_STANDALONE_ARM64_DEBUG.apk) > "$evidence/sha256.txt"
wc -c "$out/CARTDECK_STANDALONE_ARM64_DEBUG.apk" > "$evidence/size.txt"
