# PERFSUP initial Android recovery checkpoint

Tracked in #329 against master 76c7fb47f19abea2659482dcde72005497f42761, including #491 and #494. The signed #494 APK 93865324 (source tree identical to this master, SHA-256 90ade919b488b56f373a24c96cf11c732c09c65fe16e12c09aa305d2ead68442) is the initial rollback reference. Keep the installed package and signing identity. Master job 157503691091 failed in zipflinger BytesSource with Java heap exhaustion. Run checks and packaging sequentially in separate Gradle processes with identical inputs. The packaging process gets 3072 MiB heap. Android runtime defaults are unchanged.

## Evidence boundary

The device and game files were unavailable. All physical checks below are pending Jonathan and Marcus. This checkpoint tests host behavior, records what the selected runtime actually reports and preserves save recovery. A submitted image can be black. A surviving process can have a stalled guest. A selected engine can fail before it runs. Treat missing measurements as unknown.

For every comparison retain APK source and code, device, driver, thermal state, cartridge and profile, region/revision, representation, selected core digest and options, cold or resume route, input devices and output route. Compare the same save, scene and duration on baseline and candidate. Use cold and warm runs and retain the first failure with stage, timestamp, exit receipt and available native trace. Validate existing profiles, settings, manual states, in-game saves, SafeSave, layouts, CARTLINK and modification identities after an install-over. Never clear data to simulate a clean boot.

## Launch and storage · PERFSUP-00/01

| Case | Evidence and change | Required device result |
| --- | --- | --- |
| DS direct landscape | The initial null viewport and a delayed debug refresh could reapply configuration after startup. Require finite positive measurements for DS updates. Record attach and first core callback times, layout and size. | Cold start directly in landscape on both DS engines versus portrait then rotate. Verify actual both-screen content, flip, touch hit positions, pad, resume and in-game save after three launches. Distinguish missing attach, no callback and black submitted frames. |
| #493 Deluxe Channel | Explicit Restart also failed for the owner. Automatic state alone cannot explain the evidence. CARTVAULT Wii management can request Restart without resume. Only the exact modified cartridge automatic state, sidecars and atomic backups move to a unique sibling recovery directory. No NAND, XML, UUID, original save or manual slot is reset. | Use the existing failed installation. Check progress and modified content, then save and reopen twice. If still black, preserve both recovery and NAND, capture descriptor identity and first-frame evidence, compare a known working installation. Guest channel transition and persistent NAND effects remain unresolved. No safe channel-specific signal is established. |
| #341 fallback menus | Owner identified the in-game home screen → Riivolution settings. The resulting screen remains unspecified. No alternative unmodified launch was introduced. | Record exact action, destination and resumed cartridge, including user cancellation and return to Shelf. |
| CD-LU9M7U5ICR Journey 1.0.4 | ROM_STAGE on 92983529 precedes proven mGBA execution. Launch failures now distinguish access, missing source/member, free space, invalid length and archive reader failures without recording paths. | Compare the original file and archive through the same Android provider after eviction. Verify play and save reload or retain the exact failure category. |
| #147 | Opaque SAF IDs can lose ZIP/7z format after indexing. Resolve the provider display name for format, retaining member URI identity. Android instrumentation generates real 7z archives and compares bytes after staging. | Repeat the affected archive on ARM64 using its real provider. Cover single/multiple members, descriptor plus all tracks, missing track, corrupt, encrypted, traversal, low space, eviction, fallback, CDI/CHD/RVZ and save identity. The owner saw no cartridge after refresh. A single safe wrapper directory is supported for 7z. A directory lookup stays in the archive URI and never becomes the staged filename. Unrecognized archives and import exclusions have distinct refresh advice. Exact failing layout remains unknown. |
| BR-003 and BR-017 CD-HQ6K28G3AK | Original Conflict has prior ARMSX2 acceptance and Play! failures. The sequel froze at loading on 91924208 with no engine receipt. Retain separate cases. The Play! audio queue fixture alone cannot establish loader progress. | Capture each disc serial, BIOS, selected engine, journal, first core/present and input at identical loading points. Reach gameplay repeatedly on each supported route and verify save/reload. |
| BR-013 CD-ED0ITKITNN | Pokkén USA WUA report had 85,854 image callbacks and host paused on HDMI. Opening the report itself pauses Cemu. Preserve an allowlisted pre-menu pause, foreground, surface and callback snapshot separately. | Compare HDMI and internal output, freeze before menu, pause/resume, surface change and guest progress. Check run calls/returns, GPU wait, audio and first resumed image. |

## Vita3K · PERFSUP-01/03/04

The gate now distinguishes library load, dependency preparation and failure stage. Match the selected binary against the APK manifest asynchronously. Retain guest-running transitions observed by the existing foreground probe. Do not infer continuous frames from a first present.

| Reference | Last evidence | Isolation and pass condition |
| --- | --- | --- |
| Double Dragon IV CD-3PFQNDR4AN | VITA_LAYOUT, Bluetooth, no engine SHA | Verify game data and viewport alignment. Compare touch and pad launch through first present and play. |
| GTA SA CD-LCULT0DBJI | PROCESS_BOUND, failure exit despite reported dependencies | Identify failed prerequisite, data revision, ABI and native initialization. Require actual guest play. |
| Doom 3 CD-T4IGPF5UEH | VITA_FRAME, matched native exit 5/code 5 | Preserve matching tombstone, binary and supplementary files. Repeat failing scene without exit. |
| UMvC3 CD-04KQOU3V4G | First frame then Start freeze | Compare mapped Start, foreground running transition and advancing frames through match start. |
| Senran Kagura CD-PMRV7QGD9G | First frame, matched native exit 5/code 6 | Obtain matching trace and exact game action before attributing a crash. Repeat it through play and normal shutdown. |
| SFxT CD-DIE10EFPRG | Compiler overlay and missing text after first frame | Compare cold and warm shader runs on the same driver. Require readable text, selector and playable match. |

Verify homebrew-specific data, modules and firmware separately from retail guest compatibility. Never install kernel plugins automatically. Test front and rear guest touch independently at corners, center, rotated viewport and simultaneous gamepad input. Native traces and live guest coordinates are unavailable here.

## Xbox and audio · PERFSUP-02/03

Use scripts/ci/xbox_perf_benchmark.py with genuine paired captures. Its automated fixtures validate comparisons only. Keep speed, audio lag, input and exits separate.

* BR-007 Sonic must progress beyond the reported stop and reload. BR-016 Perfect Dark CD-9MFMNUFS78 recorded reason 1 after GUEST_BOOT. Obtain the matched exit and native trace, and compare stuttering without conflating it with exit.
* BR-011 GRID needs the prior working build and same race. Compare sustained frame intervals, stalls and speed. BR-008 BloodRayne needs the same gameplay segment. For Rumble Roses XX CD-R0SGT274CL compare normal and recorded ORDERED_UPLOADS only when the effective option is confirmed.
* STFS CD-QF5NF0FASQ uses bounded big-endian metadata from XenDroid XContentHeader for hash-like names. Verify original identity and custom labels survive rescan. Measure sound offset at repeated visible cues plus queue/yield counters. A title fix does not resolve lag.
* #366 metallic Wii U sound, Wii Metroid Prime Trilogy A10 crackling and GameCube Metroid Prime CD-ML3TGTIBM2 slow CISO playback need separate captured scenes. Record guest speed if exposed, callback/present gaps, sample rates, FIFO, xruns, underruns, sync, CPU/GPU, thermal and audio route including external devices. Use the same scene before any buffering or pacing change.

## Input · PERFSUP-04

One shared Android input subscription supplies the Libretro collectors. Owner ticket CD-RSQDTAHT1A on 93865324 confirms wireless failure in Mario Kart Deluxe X without a native input trace. The registry could leave the only replacement pad on P2. A single new descriptor now takes vacant P1 after returning-player matching. Port changes include descriptor identity, release stale input and request controller type reapplication after the frontend frame gate. The first forwarded button time measures Android event to host submission only. Test disconnect while holding axes/buttons, return with a different ID, replacement with reused ID, two identical pads, reversed enumeration, reassignment and background/foreground. Verify actual native response, one player per port and neutral release on Deluxe, ordinary Wii and other hosts.

BR-010 requires Hyrule Warriors first input and two independent Wii U players through hotplug, plus Select versus Back. Verify semantic PS2 face buttons and external audio routing. Original Xbox launch and saves remain accepted. Regress Soldier of Fortune movement plus aim, Phantom Dust and Dreamcast Rainbow Six diagonals on touch and pad. Record raw and dispatched axes and event ages. #365 requires true Citra accelerometer/gyro delivery, including Beyblade aim and pull for device and virtual tilt. No verified sensor path or guest result is available. Preserve existing controls.

## Disc and engine review · PERFSUP-05/06

The APK inventory in evidence/perf03-engine-baseline.json distinguishes binary digests from verified upstream pins. Legacy DS, mGBA and Citra artifacts lack digest-linked upstream commits. Preserve their hashes without inventing revisions.

* #473 and Episode 12. In CARTVAULT managed storage, calculate CRC32, MD5 and SHA-1 on demand in one cancellable stream. Compare only the same representation. A descriptor digest excludes tracks. Legacy rows lack ownership receipts. Migrate only with independent cartridge identity, never overwrite an existing UUID request. Accurate timing remains the request default.
* [ARMSX2 7a999782](https://github.com/ARMSX2/ARMSX2/tree/7a999782377e61fb96eca65e476b5ec0d182058e/pcsx2) ThreadedFileReader has eight lazy slots, bounded two-buffer prefetch and a new-request stop check. This applies to readers using that class. CDVD.cpp fastCDVD separately shortens eligible emulated delays. Pcsx2Config disables it by default. The CARTDECK NativeApp bridge has no verified setter/readback. Play! 1f272327 with the pinned patches exposes presentation, resolution and filtering in main_libretro.cpp. No disc control was found there. No acceleration is applied. Effective per-disc readback, GEM evidence and safe opt-in remain open. Compare Digital Devil Saga cutscenes and Shadow Man 2 textures with matching serial/region, timing, memory and thermal evidence before eligibility.
* [Flycast 1b7c7d63](https://github.com/flyinghead/flycast/blob/1b7c7d63b73ea6987fb23f9334a7d597401a50f8/shell/libretro/libretro_core_options.h) separates restart-dependent widescreen cheats, geometry hack and inaccurate fast GD-ROM loading. No blanket enabling. Check title, revision, patch provenance, HUD, clipping and original aspect rollback.
* [PPSSPP fa50bb19](https://github.com/hrydgard/ppsspp/tree/fa50bb1976065c4f8b1b47af227d367fe9771555) v1.20.4 sets SaveNewTextures false in Core/Config.cpp. TextureReplacer gates saving on it. CARTDECK Modern selects OpenGL. A PowerVR Vulkan queue recommendation needs an affected active backend and device. BR-014 Warriors Orochi 2 CD-PCHHD8CH2F has no symptom. Retain #114 and #261 dispositions.
* Vita3K d9c2be18, XenDroid 779680ad, Cemu upstream 444c5852, Dolphin 32c61f9d and hakuX a7cdb5a9 retain their pins. No engine replacement. FIFA Street 3 deferred, PS3 suspended, Windows separate.

## Maintenance evidence · PERFSUP-07 and #60

S01 retain source, timing and missing-field receipts. S02 Cemu reports cumulative core log calls and callback microseconds including lock and file work. Compare volume and p99 before buffering and preserve crash traces. S03 compare audio and pacing as above. S04 rotate and hotplug without losing surfaces. S05 separate cold staging from cache hit. S06 retain per-title overrides and verify actual options. S07 compare shader cold and warm paths without deleting caches. S08 compare first migration and repeat launch with backup integrity. S09 use game-specific reproductions and preserve accepted routes.

Compare CARTLINK closed, open, pinned and dismissed in identical sessions. Observe bridge readiness, disposal and process Java heap delta. This includes game allocations and excludes renderer memory. Measure renderer PSS, background CPU, thermal, battery and frame percentiles separately on the phone. No ongoing WebView polling was added. No physical performance claim, closure, merge or maintenance-branch transition until owner and independent QA evidence is attached.
