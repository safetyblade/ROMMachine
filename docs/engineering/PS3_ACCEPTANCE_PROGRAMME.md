# CARTDECK — PS3 Packaging, Integration & Evidence-Led Acceptance Programme (Assignment C)

**Objective:** Establish PlayStation 3 as a genuine, integrated CARTDECK console platform while maintaining strict separation between **packaging readiness**, **host integration**, **guest execution**, and **physical device acceptance**.

> **Licensing & distribution gate:** Both pinned upstream PS3 engines (`ARMSX3` and `RPCS3 Libretro`) are GPLv2. Plaintext public APK distribution containing PS3 binaries remains gated by **REL-ENG-01 #307** (`distribution_licensing_cleared: false`). Encrypted owner-testing packages are delivered via `CARTDECK_PS3_OWNER_TEST_ENCRYPTED` using `CARTDECK_OWNER_TEST_PASSPHRASE`.

---

## 1. Current State Distinction Matrix

| Stage | Status | Evidence |
|---|---|---|
| **C01 — Source & ARM64 Packaging Readiness** | **VERIFIED (CI)** | Pinned `ARMSX2/ARMSX3` (`d396f0b6b8372789e6423a4f4d242cab4c5135eb`) and `WizzardSK/rpcs3-libretro` (`993a9914a05361e6b3afe0487c463d9cb5f5b12b`) built and verified in run [`47613990486`](https://github.com/safetyblade/ROMMachine/actions/runs/47613990486) (`PS3_ENGINE_armsx3` artifact `15974683193`, `PS3_ENGINE_rpcs3-libretro` artifact `15974550605`). 16 KiB ELF PT_LOAD alignment, exported native ABI, `DT_NEEDED` closure, and license notice packaging verified by `scripts/ps3/verify_engine.py`, `stage_package.py`, `verify_apk.py`, and `test_ps3_packaging_contract.py`. |
| **C02 — Host & Product Integration** | **CONNECTED (Automated)** | Connected to `NativeEngineRegistry` (`armsx3`, `rpcs3-libretro`), `GameLauncher`, `DocumentFileParser` (`.sfo`/`.pkg`/`.iso`), `Ps3Metadata`, `Ps3Storage` (isolated virtual HDDs, 8-digit users, RAP import, transactional firmware rollback), `Ps3PackageInstall` (CARTVAULT transactional PKG install/recovery), `NativeConsoleInventory`, `NativeStorageImports` (SafeSave Family.PS3), `Ps3Management` (Settings & Cartridge Setup), `XboxGameMenu`, `NativeControllerMappingSession` (7-port + GripArc/PivotArc), `DeviceFitAssessment`, `GameSessionCheckpoint`, `GemActivityStats` (Player Activity), thermal diagnostics, and failed-launch recovery. |
| **C03 — Guest Execution & Physical Acceptance** | **UNVERIFIED (Requires ARM64 Android 13+ Vulkan Device)** | Zero commercial-game compatibility claimed until physical owner test passes the 11-gate checklist below on the encrypted owner-test APK. |

---

## 2. Eleven-Gate Physical Acceptance Programme (C03)

Each gate must be recorded as `PASS` / `FAIL` / `BLOCKED` with exact APK SHA-256, device model, Android version, Vulkan driver version, selected engine (`armsx3` or `rpcs3-libretro`), and title ID:

1. **Emulator Package Installation:** Install encrypted owner-test APK over existing CARTDECK without uninstalling; confirm existing libraries/saves remain intact and `Ps3Engine.readiness()` reports ready.
2. **Firmware Recognition:** Supply legitimate user-owned `PS3UPDAT.PUP` via PlayStation 3 Setup → Import PS3 Firmware; verify `dev_flash/sys/external/liblv2.sprx` presence and interrupted-install rollback integrity.
3. **Game Discovery:** Scan a legitimate user-owned PS3 disc folder (`PS3_GAME/PARAM.SFO`), `.iso`, or `.pkg` + `.rap`; verify cartridge identity, title ID, and system placement without false cross-console matches.
4. **Game Boot:** Launch from Shelf into isolated `:ps3` process (`Ps3RuntimeActivity`); confirm `GameProcessLock` acquisition, PPU/SPU module compilation progress feedback, and absence of immediate JNI crash.
5. **Actual Guest Rendering:** Confirm non-black Vulkan guest frames presented to `SurfaceView` (`frame_period_ns > 0` for ARMSX3 or `presented_image_callbacks > 0` for RPCS3 Libretro) with proper viewport framing.
6. **Controller Input:** Verify DualShock D-pad, face buttons, L1/R1/L2/R2, both analog sticks, and Start/Select work via both touchscreen (Standard / PivotArc / GripArc) and physical Bluetooth/USB gamepad; Guide/Back opens in-game menu cleanly.
7. **Audio:** Verify audible guest audio output without continuous buffer underrun lockup or mute deadlock across pause/resume.
8. **Persistent Saves:** Create an in-game save under selected virtual user (`00000001`), export/verify via PS3 Save Management and SafeSave (`Family.PS3`), and confirm file integrity.
9. **Relaunch & Resume:** Return cleanly to Shelf (verify process exits within 15s shutdown deadline and lock releases), relaunch the same cartridge, and confirm the saved progress loads and Player Activity increments.
10. **Resource Usage & Thermal Behaviour:** Record memory footprint, battery/thermal transitions (`thermal_status` in diagnostic report), and sustained stability over a 10-minute session.
11. **Failure Recovery:** Verify that missing firmware, corrupt/incomplete media, or forced exit cleanly records `FAILED` in `GameSessionCheckpoint`, surfaces actionable recovery in `XboxGameMenu`, retains all prior saves/firmware, and permits immediate clean relaunch.
