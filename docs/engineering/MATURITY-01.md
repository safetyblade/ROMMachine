# MATURITY-01 • PR #502

Integration parent `41d71ac0c6bafeea69f2a699c632cc550f46f946`, signed reference 94318510, proposed merge tree built as 9d30a7878fe8137344042079a18e866cce324f19. Source and fixture evidence below is separate from connected build verification and owner acceptance.

## Recovery and storage

StorageLibrary indexed owners by URI, then used synthetic Vita keys to look up reference counts. An installed title could therefore throw NoSuchElementException and trigger generic reconnect guidance on readable storage. This path is confirmed in source. No owner stack trace attributes every reported symptom to it. The same indexed key list now governs measurement and ownership. Updates and add-ons without an application remain counted but unavailable, with recovery guidance. A read failure no longer leaves the last successful inventory actionable while remeasuring.

The original archive installer in 1a3e9bfb5 used filesDir/cartvault-installed. Current internal installations use the same root. Removable installs require an Android-mounted app folder, exact registered path and UUID. CARTPATCH uses its own noBackupFilesDir root. SAF originals retain separate document permissions. No new ownership inferred from a title, loose path or filename. Restore only through the registered source verification flow. No migration or change to journals or save paths.

The old total of 36 has no item record. Refresh again and open Storage Manager → Overview → Review last scan in the same process. File names stay local. Protected rows are listed alongside exclusions and may overlap them. Unknown I/O no longer implies corruption. Access, missing files, archive stages, unsupported systems, bad descriptors, firmware candidates and ambiguous files have distinct guidance. Recheck the original volume before restoring. Do not remove a game to fix unavailable storage.

| Capability | Evidence and boundary |
| --- | --- |
| Device, app, category, console and shared totals | Existing inventory, storage browser and lifecycle fixtures. No free-space claims for offline providers. |
| Installed library, filters, selection, protections, cleanup | Retained policy and storage UI. Verify real external volume and bulk actions on device. |
| Managed archive | Existing verified offload and restoration, source linking, retention, protected removal and recovery. No general relocation of arbitrary original files. |
| Vita | Populated inventory with 7 app + 13 update + 17 add-on bytes, 37 unique under two references. Missing application leaves 30 bytes unavailable. Native uninstall fixture retains save. |
| Other native installs, originals, shared dependencies | Existing console-specific management. No new offload entitlement or generic file deletion. |
| Interrupted refresh | Existing journal replay and populated ownership tests. Review held records individually. No forced ownership merge. |

Stable URI hits reuse the initial snapshot and a second snapshot inside the transaction. Misses retain the DAO fallback. A normal stable row avoids two individual queries. Native title component grouping runs once per inventory. Duplicate manual refresh taps coalesce within the Shelf composition. These are work reductions, not measured device launch times.

## Product, customisation and input

Plain vertical nameplates and cartridge badges now follow their respective semantic roles. Wide tablets also keep the assembled character beside the controls. Contextual Help, profile and existing live character layouts continue from the parent. Bright Editions was already active. Retain 12 Quick, 82 Designer, 82 standard and 24 Junior characters, 79 lighting recipes including 24 new, eight independent details and six lighting zones. Verify the unchanged catalogue, mixed design import, reset and opt-in lighting. No new artwork.

Refresh physical presence on activity handoff and resume. Resolve descriptor collisions once per enumeration and keep the mounted owner during changing HAT capabilities and unambiguous reconnects. Generic Xbox and Switch names remain generic absent assignment. No changes to mappings, profile schema, input contracts or companion code.

## Native integration register

All sources remain pinned. Build recipes apply selected deltas to temporary checkouts or packaged data. Preserve upstream notices, corresponding source and GPL obligations under the existing private ARM64 build. No standalone user interface or driver bundles.

* [ARMSX2 3.0.6](https://github.com/ARMSX2/ARMSX2/releases/tag/3.0.6) 70413bf911e59142b5f8c7eeac3f0373c078f3fd against 1a505bd7714a6a675752fd4a3c32a4aaf78a4eee. Backported [57f5d034](https://github.com/ARMSX2/ARMSX2/commit/57f5d034573c58eaf25d2844fd1a43f244ebb85b) to clear declared feedback at Vulkan pass end on the existing dynamic path, avoiding lingering state on affected drivers. [16a7c986](https://github.com/ARMSX2/ARMSX2/commit/16a7c986bd440437e12f85e338b7062595280c11) uses fractional division before integer conversion for temporary depth targets. Both applied to pinned files. Check Sonic Unleashed at fractional scale and repeat a supported Vulkan scene. No device speed claim. Wider pass consolidation, Dirge of Cerberus, other texture and accuracy changes need a compatible renderer review. Card classification 1045a1274c289fb06d7ce0891e8b27e4130db12e cannot apply to this pin, which lacks CardPages. Import, card safety, transactional state replacement, disc short reads and recovery require separate native contract verification. Standalone hotkeys, session UI and automatic driver selection do not apply.
* [PPSSPP 2.0.2](https://github.com/hrydgard/ppsspp/releases/tag/v2.0.2) facf1f401c5fe1cf56c66463352c80ec1f2f7419 against fa50bb1976065c4f8b1b47af227d367fe9771555. [22071e49](https://github.com/hrydgard/ppsspp/commit/22071e49c2fa8e8fc6970510ef9696f041dfffbd) adds 13 WWE retail IDs to DisallowFramebufferAtOffset in the packaged compatibility database. Verified ZIP and sidecar equality. Check crowds on a matched disc. Existing stability patch retained. [Ghost of Sparta #23509](https://github.com/hrydgard/ppsspp/pull/23509) needs changed hook entry and HLE wait semantics. This version uses an exit hook. Firmware playback, multiplayer timing, filtering and legacy state fixes require compatible core changes and state fixtures. Standalone Android activity changes do not map to the embedded host.
* [Vita3K 4765](https://github.com/Vita3K/Vita3K-builds/releases/tag/4765) against d9c2be18a3df779e0cd06301737251bd80edc99d. [#4788](https://github.com/Vita3K/Vita3K/pull/4788), 5003855bea1c153176bd3b6893b5c7665d2de4c3. Guard the mapped Vulkan copy with a widened end offset before memcpy. Pinned source patch verified. Exercise repeated launches and guest menus. This guard alone cannot establish a font or initial-view fix.
* [ARMSX3 1.9.6](https://armsx2.net/armsx3/updates/1.9.6), [1.9.9](https://github.com/ARMSX2/ARMSX3/releases/tag/1.9.9) d5f48fcbf28182d52a2df629d45238dfcc626bf5 and [1.9.10](https://github.com/ARMSX2/ARMSX3/releases/tag/1.9.10) 5bbaad016bc67a5faaa08452cabe13e6927e7298 against d396f0b6b8372789e6423a4f4d242cab4c5135eb. PS3 remains suspended. Uncharted, Ridge Racer 7, Ratchet, Black Ops II, target transitions, drivers and shutdown remain with that work. Clone and multiple Nintendo controller lessons apply through CARTDECK live IDs and collision handling. No SDL profile, rumble, preview or hotkey transplant.
* Flycast 1b7c7d63b73ea6987fb23f9334a7d597401a50f8 remains as reviewed. Play! 1f27232772e484bfb79364b751b84f41f4c87481, Xenia 779680ade075d2d2a4c589c6a8d57a8e26c116c0, Cemu a98df394fbdd09f6ccc85147c4a16692575dc33e, original Xbox a7cdb5a975e31730d488c47f6f10440b16c1e6f4 and classic/handheld engines have no demonstrated additional matched Android change here. No version bump.

## Trilogy and measurements

[libretro Dolphin](https://github.com/libretro/dolphin/tree/32c61f9d0e933331bb7087ba57e96883241b4960) at 32c61f9d0e933331bb7087ba57e96883241b4960 pushes audio per guest field. At 56.6% guest speed it cannot continuously feed a real-time sink. The prior host fix already stopped repeated priming. The longest GPU loop includes waiting, and the 5 μs synchronous miss and 11,177 μs WBFS maximum do not account for a 514,201 μs run. Keep CPU culling and visor RAM copies intact.

Only R3ME01 revision 0 enables the peripheral mixer shortcut. When both consumer granules and residual quantisation errors are zero, advance phase, dequeue and fade as usual and leave the existing integer samples untouched. Recheck on each granule change. Main DMA and streaming never qualify. No muting, timing change, frame skip or FIFO growth.

Run scripts/ci/test_trilogy_mix.py with pinned Mixer.h, original Mixer.cpp and patched Mixer.cpp. It compiles the real methods with deterministic simulated dequeue streams. All 2,160 paired fields agreed including transitions and accumulated error. Median of three x86 host runs over 5,000 fields of 800 stereo frames was 77,236 → 27,268 μs for silent input and 61,820 → 62,386 μs for sparse active input. No demonstrated active-channel speedup. Guest performance remains unresolved pending matched on-device tracing. No measurements inferred for thermals, startup or actual native frame rates.

## Verification and owner checks

105 targeted Android JVM tests passed, including upgraded ownership replay, interrupted and repeated refresh, protected removal, archive lifecycle, typography, rendering, catalogue and adaptive input. Whole-tree Kotlin checks passed. 36 Python build tests passed. No physical acceptance inferred.

1. Upgrade in place, refresh twice, review reasons and recheck storage. Inspect Vita components, shared totals, filters and protections. Offload and restore a backed-up eligible archive, confirm identity and save. Check interruption and missing drive behaviour.
2. Compare fonts, nameplates and cartridge labels in both orientations. Keep the character visible while editing. Verify Bright details, lighting and a mixed design round trip.
3. Try mounted controller handoff, touch boundary, menu chord, sleep and reconnect with another pad connected. Check an unassigned generic pad.
4. Compare Trilogy cold and warm at the same save and settings through visor changes. Collect speed, run bins, GPU loop, mix, missing FIFO and callback gaps.
5. Exercise the three changed renderer or compatibility paths above where titles and hardware are available. Retained passes stay closed. No companion changes or PS3 activation. Keep the PR draft.
