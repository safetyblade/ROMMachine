#!/usr/bin/env bash
# Format only the pinned checkout. The connected build checks all modules again.
set -euo pipefail
host="$PWD/work/connected/vita-host"
src=android/app/src/main/java
find "$host/$src" -name '*.kt' -exec sed -i 's/\r$//' {} +
git -C "$host" apply "$PWD/vita-host/host-lint.patch"
# Include renamed Kotlin files and generated controller art in the source receipt.
git -C "$host" add --intent-to-add -- "$src"

# A cached lint report cannot rewrite a fresh upstream checkout.
format_host() {
  bash scripts/ci/retry_gradle_transport.sh "$GRADLE_BIN" :vita-host:ktlintMainSourceSetFormat \
    "-PcartdeckVitaHostDir=$host" --no-build-cache --no-daemon --no-configuration-cache --max-workers=2
}

# ktlint 1.0.1 can report line lengths from before it wrapped nested calls.
# Require a successful second pass if the first pass rewrote the checkout.
before=$(git -C "$host" diff -- "$src" | sha256sum)
if ! format_host; then
  after=$(git -C "$host" diff -- "$src" | sha256sum)
  [[ "$before" != "$after" ]] || exit 1
  format_host
fi
