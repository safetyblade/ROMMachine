#!/bin/bash
set -euo pipefail
out=qa-evidence
apk=lemuroid-app/build/outputs/apk
find "$apk" -name '*.apk'
adb install -r -t "$(find "$apk" -name '*.apk' ! -path '*/androidTest/*' | head -1)"
adb install -r -t "$(find "$apk" -name '*.apk' -path '*/androidTest/*' | head -1)"
adb shell dumpsys webviewupdate > "$out/webview.txt"
adb shell pm list instrumentation
pkg=dev.prestwich.cartdeck.debug
function collect_evidence() {
    adb logcat -d -t 1500 | grep -E 'AndroidRuntime|chromium|TestRunner|Instrumentation|NetworkSecurityConfig|artcartdeck' > "$out/logcat.txt" || true
    for f in $(adb shell run-as "$pkg" ls files | tr -d '\r' | grep -E '^qa-[a-z]+.png$'); do
        adb exec-out run-as "$pkg" cat "files/$f" > "$out/$f"
    done
}
trap collect_evidence EXIT
adb shell am instrument -w -e class com.swordfish.lemuroid.app.mobile.feature.main.CartlinkDeviceTest \
   "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/results.txt"
grep -q 'OK (2 tests)' "$out/results.txt"
