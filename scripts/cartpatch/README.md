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
