# PS-TECH-02A — PS3 failure isolation and homebrew fixture

Both engines remain Experimental. This is an engineering fixture, not a compatibility claim.

## Fixture
Use the pinned MIT-licensed PSL1GHT sample [rsxtest_flip](https://github.com/ps3dev/PSL1GHT/tree/045c225d176f381cae4484b867ce1f21907c2e86/samples/graphics/rsxtest_flip). Source prints a start message, renders rotating geometry via RSX flip, and Cross exits. It has no commercial game dependency. Build with an installed open-source PS3DEV/PSL1GHT toolchain:

    bash scripts/ps3/build_homebrew_fixture.sh /path/to/new-output-directory

The recipe pins sample source, assigns CDHB00001 (nine-character scanner-compatible identity), retains licence and records SDK/compiler evidence and output digest. Toolchain itself is not fully pinned; this is a repeatable source recipe, not a bit-identical build claim. No proprietary firmware, keys, or commercial titles are included. The PKG is not yet built or device-tested in this environment. Verify package header and title identity before owner delivery.

## Device procedure
Install exact unified APK over existing data. Verify both firmware setups separately. Import the fixture PKG through the existing PS3 cartridge/package route; install separately for each engine and reopen installed title when required. Never reuse another engine's HDD or firmware root. Record APK hash, device/model/API, engine revision/hash, firmware receipt, native stage, visible moving geometry and Cross exit. Capture support report before leaving on failure. Do not classify a surface buffer, shader compilation, or a successful package install as gameplay.

## Isolation matrix
- ARMSX3: engine receipt, JNI load, native initialise, processor threads started (not proof of execution), surface attach, media staging, raw boot result, native state, frame period, surface buffer.
- RPCS3: engine receipt, JNI host preparation, media staging, native dlopen, retro_init, retro_load_game, Vulkan negotiation, context reset, image callback, audio counters and native return. Existing native-stage.txt and native-core.log remain authoritative for native boundaries.
- Both: host-stage.properties records the last host milestone before risky native calls. It is included in existing crash recovery alongside the native report. No synthetic frame or guest success.
- A return of NO_ERRORS is boot acceptance only. PPU/SPU instruction progress, audible output and saves require independent evidence.

Start with CDHB00001 before Crysis 3. Distinguish invalid media, firmware failure, core loading, guest startup, renderer failure and unsupported device. Crysis 3 is an unresolved owner case. A later SPU/audio/save fixture is needed for those separate gates; this sample does not prove them.
