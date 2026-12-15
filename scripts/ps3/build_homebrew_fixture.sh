#!/usr/bin/env bash
# Build a lawful PS3 graphics/input fixture using an already installed PSL1GHT SDK.
set -euo pipefail
: "${PS3DEV:?Install the PS3DEV toolchain first}"
: "${PSL1GHT:?Set PSL1GHT to the installed SDK prefix}"
test -f "$PSL1GHT/ppu_rules"
out="$(realpath -m "${1:-ps3-homebrew-fixture}")"
mkdir -p "$out"
test ! -e "$out/rsxtest_flip.pkg" || { echo "Use a new output directory"; exit 1; }
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
revision=045c225d176f381cae4484b867ce1f21907c2e86
git clone --quiet --no-checkout https://github.com/ps3dev/PSL1GHT.git "$work/source"
git -C "$work/source" checkout --quiet --detach "$revision"
test "$(git -C "$work/source" rev-parse HEAD)" = "$revision"
sample="$work/source/samples/graphics/rsxtest_flip"
# Upstream sample APPID has eight characters. Use a distinct valid nine-character test identity.
make -C "$sample" pkg APPID=CDHB00001 CONTENTID=UP0001-CDHB00001_00-0000000000000000 TITLE="CARTDECK RSX Flip Fixture"
test -s "$sample/rsxtest_flip.pkg"
test -s "$sample/rsxtest_flip.elf"
test -s "$sample/build/pkg/PARAM.SFO"
cp "$sample/rsxtest_flip.pkg" "$sample/rsxtest_flip.elf" "$out/"
cp "$sample/build/pkg/PARAM.SFO" "$out/PARAM.SFO"
cp "$work/source/LICENSE" "$out/PSL1GHT-LICENSE.txt"
{
    printf 'source=https://github.com/ps3dev/PSL1GHT\nrevision=%s\nfixture=rsxtest_flip\ntitle_id=CDHB00001\n' "$revision"
    printf 'PS3DEV=%s\nPSL1GHT=%s\n' "$PS3DEV" "$PSL1GHT"
    "$PS3DEV/ppu/bin/ppu-gcc" --version 2>/dev/null || true
    sha256sum "$PSL1GHT/ppu_rules"
} > "$out/build-provenance.txt"
(cd "$out" && sha256sum rsxtest_flip.pkg rsxtest_flip.elf PARAM.SFO PSL1GHT-LICENSE.txt build-provenance.txt > SHA256SUMS)
echo "Fixture staged in $out; actual guest execution remains UNVERIFIED."
