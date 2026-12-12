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
if grep -qE 'lib/(x86|x86_64|armeabi-v7a)/' "$evidence/native-libraries.tsv"; then
  echo 'Unexpected non-ARM64 native libraries.' >&2
  exit 1
fi
if [[ -n "${CARTDECK_VERIFIED_PC_DIR:-}" ]]; then
  pc="$CARTDECK_VERIFIED_PC_DIR"
  "$ANDROID_HOME/build-tools/34.0.0/aapt" dump xmltree "$source" AndroidManifest.xml > "$evidence/manifest.txt"
  for component in PcIntegratedActivity WineActivity PcRetentionService WineRetentionService \
    Ps3RuntimeActivity Ps3ManagementActivity Armsx2RetentionService CemuRetentionService; do
    grep -Eq "android:name.*\.$component\"" "$evidence/manifest.txt"
  done
  python3 spikes/pc/verify_integrated_apk.py "$source" "$pc/host/PcLibretroHost.aar" \
    "${CARTDECK_CONSOLE_HOST_AAR:?Verified console host is required}" \
    "$pc/host/jniLibs/arm64-v8a/libcartdeckpc_dosbox.so" | tee "$evidence/dosbox-packaging.txt"
  python3 spikes/pc/wine-android/verify_native_apk.py "$source" "$pc/wine" | tee "$evidence/wine-packaging.txt"
  "$ANDROID_HOME/build-tools/35.0.0/zipalign" -c -P 16 -v 4 "$source" > "$evidence/zipalign.txt"
fi
python3 - "$source" <<'PY'
import os
import sys
from pathlib import Path
limit = int(os.environ.get("CARTDECK_APK_MAX_MIB", "100"))
pc_allowance = 448 if os.environ.get("CARTDECK_VERIFIED_PC_DIR") else 0
assert 1 <= limit <= 512 + pc_allowance, "Invalid engineering APK size limit"
if limit > 256 + pc_allowance:
    # A larger bound is valid only for a genuine two-engine PS3 APK, not arbitrary bloat.
    import subprocess
    subprocess.run([sys.executable, "scripts/ps3/verify_apk.py", sys.argv[1]], check=True)
assert Path(sys.argv[1]).stat().st_size < limit * 1024 * 1024, f"APK exceeds {limit} MiB"
PY
# Only stage the APK after all identity and signing checks succeed.
cp "$source" "$out/CARTDECK_STANDALONE_ARM64_DEBUG.apk"
(cd "$out" && sha256sum CARTDECK_STANDALONE_ARM64_DEBUG.apk) > "$evidence/sha256.txt"
wc -c "$out/CARTDECK_STANDALONE_ARM64_DEBUG.apk" > "$evidence/size.txt"
