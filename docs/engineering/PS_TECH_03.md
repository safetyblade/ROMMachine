# PS-TECH-03 Android execution checks

Use the signed consolidated ARM64 engineering APK. Check its digest and install it over the previous app without clearing data. Record the device model, Android build, Vulkan driver, APK version code, app source SHA and the selected core SHA from the launch receipt. The upstream revision alone cannot distinguish patched builds.

## Run each engine separately

1. Verify the existing library, profile, saves, firmware, engine selector and independent storage. Keep the installed firmware and caches. Use the normal Shelf path for every launch.
2. Start [CDHB00001](https://github.com/safetyblade/ROMMachine/actions/runs/49725326896/artifacts/16965486907) from `rsxtest_flip.pkg`. The expected SHA-256 is `215e059ae488c00110dd840a1d3952f18a828cae797000447355f977e61e841a`. An install-only exit may reopen the cartridge. Capture the game attempt separately.
3. Observe at least 30 seconds of **moving geometry**. Retain video and memory readings. Exercise the fixture's supported controls on touch and physical pads. Mark unsupported controls or audio untested. Monitor the longer stability interval in the [PS3 acceptance programme](PS3_ACCEPTANCE_PROGRAMME.md).
4. Open the game menu, pause, switch apps, resume and rotate where supported. Check for stuck controls, stale frames and missing audio. Return to Shelf, retain the receipt, then relaunch and compare memory, cache hits and progress. Confirm another controlled exit.
5. Only after that engine passes the fixture, launch the owner's Crysis 3 media. Reach interactive gameplay, verify motion, sound, responsive touch and physical controls, then save, exit and reload. Record the title ID, game update and each engine result separately. Verify switching engines leaves both profiles and storage intact.
6. On failure, preserve the receipt before retrying. Reopen diagnostics after Android terminates the process to collect matched system exit evidence. Record the last visible frame and stage. Avoid reinstalling the app, replacing firmware or deleting caches during comparison.

## Collect evidence

The retained launch receipt and the live report cover different intervals. Capture both. For an authorized USB debugging session, select the relevant engine and run the following during play. Repeat the receipt command immediately after leaving. The app stores one most recent attempt per engine.

```sh
app=dev.prestwich.cartdeck.debug
engine=armsx3  # or rpcs3-libretro
adb shell dumpsys meminfo "$app:ps3"
adb exec-out run-as "$app" cat "files/native/ps3/$engine/last-report.txt"
adb exec-out run-as "$app" cat "files/native/ps3/$engine/last-game-launch.properties"
```

* Each row in `trace_sec_rss_avail_heap_kib` gives elapsed seconds since sampling began, process RSS, system available memory and native heap allocated, separated by commas. Memory values are KiB. A missing value is -1. Check anonymous, file-backed, shared, swap and GPU memory separately. Heap and RSS overlap.
* ARMSX3 phase peaks sample cumulative process high-water RSS at native boundaries. Zero means no measurement. Compare successive peaks with the live progress, worker and cache counters. The Vulkan ring sizes describe initial allocation requests. GPU residency and peak RSS need device readings.
* RPCS3 reports boot acceptance, VM state, loop calls and returns, RSX flips and vblanks, hardware callbacks, repeat callbacks, successful presents, their elapsed span, submitted audio and input reads. A span can include pauses and stalls. Counters alone cannot verify motion, audio or player control.
* Report shutdown timeouts separately from clean exits. Record both cold and warm results when available. Preserve user data and omit personal paths and media from shared reports.
