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

## Preparing a disc

Select the cartridge or a device file as usual. The content header selects preparation.
CISO and GCZ stream into a private ISO. RVZ uses a temporary seekable copy as well.
A full GameCube disc takes 1,459,978,240 bytes. Budget for the output, patch and staging too.
An installed edition uses the existing independent receipt and storage. Cancelling preparation
discards the incomplete copy and keeps the previous validated selection available.

The reader follows [Dolphin DiscIO at 32c61f9d](https://github.com/libretro/dolphin/tree/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DiscIO).
The integrated libretro entry points do not export DolphinTool. The Wii identity reader
only locates disc headers. Neither provides a host ISO stream. The bounded GameCube path
uses CISOBlob's presence map, CompressedBlob's block offsets and Adler-32, and WIABlob's
single raw extent, header hashes, run records and lagged Fibonacci padding. RVZ supports
uncompressed, Bzip2 and Zstandard groups up to 4 MiB. Wii partitions, PSP CSO, RVZ LZMA
and LZMA2 are outside this conversion path. Profile, emulator and save routing are unchanged.

[Akaneia Builder 1.0.1](https://github.com/akaneia/akaneia-build/releases/tag/1.0.1)
has 7z SHA-256 7d46ce47b27272a369150cb105f4cb3b046b2e7790d233595ff4537ef442919f.
Select that package or its Akaneia Builder/patch.xdelta. Desktop scripts and tools are unnecessary.
The 244,145,669-byte patch has SHA-256 005d5667dffa345bfba5f08e6849a4ff2965633584e8a3da74ceba7556204608.
Inspection found 175 windows and the decoder-only check consumed all 293 LZMA sections.
The source contract uses the patch digest and [Redump metadata](https://github.com/libretro/libretro-database/blob/master/metadat/redump/Nintendo%20-%20GameCube.dat)
for GALE01 revision 2, full size, CRC32 5365C84B and SHA-1 D4E70C064CC714BA8400A849CF299DBD1AA326FC.
CISO zero-fill cannot reconstruct discarded nonzero data. Failed checks require a complete
matching dump. Unknown patch variants retain the existing unverified revision warning.

DiscPreparationTest exercises a full logical CISO stream using a counting sink, GCZ,
uncompressed RVZ, header and block corruption, identity checks and space limits.
The ART fixture tests synthetic Bzip2 and Zstandard RVZ, 7z discovery and LZMA Xdelta.
Real Melee installation, launch and independent save progress require owner acceptance.
