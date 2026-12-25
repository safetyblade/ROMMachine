# CARTPATCH verification

Run `bash scripts/cartpatch/test.sh` with a JDK 17 JAVA_HOME and LP64 compiler on Linux.
The fixture is an original VCDIFF source COPY followed by an ADD. The three input
bytes ABC must become ABZ. It also exercises cancellation, a two-byte output
budget and a missing final address byte. The Android production decoder is
built only in the connected ARM64 configuration.

For an independent Android binary probe, compile arm64_probe.c as a freestanding
ARM64 executable with the JDK JNI table layout and Bionic libc and libdl, entry
_start. Run in a fresh private directory containing the APK's arm64-v8a
libcartpatch.so, file base containing ABC without a newline, file delta containing
hex d6c3c400000103000a03000103015a13020200 and file bad containing the same
bytes except the last byte. The JNI test double only implements methods the
decoder invokes. Expect exit 0, valid=1, other results 0 and ok containing ABZ.
This fixture does not exercise ART, SAF, gameplay or any commercial game.

## CARTPATCH-02 full-size decoder comparison

Use the official JSsixtyfour/smashremix release 2.0.1 ZIP with SHA-256
`30ae9e8557c5214d1f3c3df719f0329f8fd012f24839edd9e91c62f831c69e3a`.
Never run its bundled programs. Inspect the ZIP as data, then select each
of the two Xdelta entries under patches in turn. For each entry use
a fresh directory and compile the probe with `-DTARGET_BYTES=65536000`.
Write the selected bytes to delta and remove the last 120 bytes for bad.
Generate base using Python 3.11 `random.Random(221).randbytes(16777216)`.
Compare ok byte for byte with the result of `xdelta3 -f -d -s base delta expected`
from the pinned upstream CLI. The output limit test is one byte short.
Both deltas lack source verification, so the direct decoder accepts synthetic data.
The installer must reject this same source before decoding. Never commit the ZIP,
extracted patches, game data or decoded output.

For owner acceptance, upgrade in place and choose the USA v1.0 Z64 cartridge
(CRC32 EB97929E), then the unmodified ZIP and standard edition. Verify the
source check and 8 MB Expansion Pak, install, play a modified match, save,
restart and check both Shelf entries and independent progress. Repeat with
device storage and a controller. Confirm a wrong revision and cancelled
installation leave both entries unchanged. Also exercise a compatible raw
GameCube ISO on the connected build.
