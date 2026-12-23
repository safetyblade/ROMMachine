# Wii native file replacement check

This host-side diagnostic runs the APK's ARM64 library against Android Bionic
under QEMU user mode. It uses the libretro API, the interpreter and the null
renderer. It has no Android activity, ART, controller, display or actual game.
Keep all diagnostic binaries outside the APK. Use a fresh private scratch
directory and only run the native probe on the synthetic fixture.

## Reproduce

1. From the repository root, set `work` to an absolute scratch directory.
   Run the following commands once per fresh fixture. The opt-in JUnit test
   runs production extraction, staged verification, XML discovery, selection,
   configuration and launch preparation. The descriptor contains absolute
   paths, so leave the directory in place.

   ```sh
   qa="$PWD/scripts/qa/riivolution"
   python3 "$qa/fixture.py" "$work/proof"
   CARTDECK_RII_PREFLIGHT="$work/proof" ./gradlew :lemuroid-app:testFreeBundleDebugUnitTest \
     --tests '*RiivolutionPreflightTest' --rerun
   python3 "$qa/fixture.py" --sjis "$work/sjis"
   CARTDECK_RII_PREFLIGHT="$work/sjis" ./gradlew :lemuroid-app:testFreeBundleDebugUnitTest \
     --tests '*RiivolutionPreflightTest' --rerun
   ```

2. In the scratch directory supply these files.

   * Extract `lib/arm64-v8a/libdolphin_modern_libretro_android.so` from the
     signed APK into `dolphin_libretro_android.so` (the ELF SONAME). Extract
     `system/dolphin-emu/Sys` from the corresponding verified core artifact.
   * Extract `/system/bin/linker64` and `/system/lib64` under `android/system`
     from the Google Android API 28 ARM64 image `arm64-v8a-28_r02.zip`.
   * Supply [libretro.h](https://github.com/libretro/libretro-common/blob/master/include/libretro.h)
     in the scratch root. The tested header SHA-256 was
     `c514c89581056191046860cba32d5a2ec61d694c7d054f08041cf0720a3c55f9`.
     Put Zig 0.13.0 and qemu-aarch64 10.0.13 on PATH.

3. Run `(cd "$work" && "$qa/check.sh")`. The script compiles the probe and
   two diagnostic libraries only. All runs substitute Linux memfd for the
   missing Android ashmem device. Only the third run maps SJIS to ASCII for
   the ASCII-only names. That control cannot handle general Wii filenames and
   cannot satisfy the native check. The script exits nonzero if the actual
   selected run reads the wrong bytes. See original.log, selected.log and
   ascii.log in the scratch directory. With the sjis fixture present the
   probe also checks the eight filename bytes in the rebuilt FST and the
   replacement content for 車.bin, without the ASCII control. See japanese.log.

## Before and after the pinned Android build correction

Synthetic disc RIIE01, revision 0, SHA-256
`9e4a1d56091bb3bd79f45e6c550688320d4cd9c2012471d11c6fe302e450d60b`.
The PowerPC apploader reads the FST offset from the partition header and the
file offset from the FST. It requests the first file through DVDRead. Its
entry point writes 42 to a separate word. The probe samples MEM1 using
retro_get_memory_data. The three values below are independent.

| Run | Execution marker | Memory patch | File read | Result |
| --- | --- | --- | --- | --- |
| Base ISO | 2a | 00000000 | BASE | Pass |
| Original build 50918419383, launch.json | 2a | 52494921 | BASE | **Fail** |
| Same launch.json with diagnostic encoding control | 2a | 52494921 | MOD! | Control only |
| Rebuilt core 50960524155, launch.json | 2a | 52494921 | MOD! | Pass |
| Rebuilt core, Japanese filename | 2a | 52494921 | MOD! | Pass |

The rebuilt core has SHA-256
`25876f25ebe294f622c630153f9ef5dc5294035d4213bc51c08e72eea6fedd91`.
The selected and Japanese runs used no encoding substitution. The file
table retained `726163652e62696e` for race.bin and `8ed42e62696e0000` for
車.bin. On the old core the selected file table contained eight zero bytes.

The old core logged `Iconv initialization failure [SJIS]` and
`Iconv initialization failure [UTF-8]`. Repeating with just an exact-case
folder or an explicit file in place of all folder operations gave BASE in
both cases and MOD! under the encoding control. Missing overlays and case
lookup therefore do not explain the failure.

## Private package preflight

For offline validation only, place a trusted package at `package.zip` and an
authorized original Wii ISO at `proof.iso` in a separate fresh directory.
Point CARTDECK_RII_PREFLIGHT there for the JUnit command. It defaults to XML
choices. To override, supply a whitespace-separated `choices.txt` in XML and
option order (zero disables an option). Review options.txt, warnings.txt
and any combined test failure. Use separate directories for each selection.
Keep owner data and generated descriptors out of source control.

## Optional controller proof

After check.sh in the same isolated directory, set LIBRETRODROID_SOURCE_DIR
to the patched host source and HOST_INPUT_TEST_DIR to the output of
scripts/ci/test_libretrodroid_input.sh. Run "$qa/ports.sh". It generates a
separate synthetic disc which loops over the four Wii SI channels, copies the
high and low words to MEM1 and preserves the existing BASE/MOD! check.
The desktop host samples are replayed under QEMU. Only the guest writes
these results. The negative control uses ID 1 and expects no GC input.
Two positive runs use ID 1537 and check A, four buttons with independent
stick and trigger values, P1 release and P1 Start while P2–4 remain held.
This does not exercise the Android activity or a commercial game.
