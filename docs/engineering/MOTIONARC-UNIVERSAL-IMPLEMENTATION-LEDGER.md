# MotionARC universal implementation ledger

## MX-00A Wii baseline

- Owner accepted Wii build 92153251 overall. PR head `3dd55185a52dfb4780f7ad65aa961ee794f14e19`, merge-tree build `b13feef5068b0240a90cb3618f4dac2818e85dd1`. GitHub reports success for the connected APK and UI merge gate and records APK SHA-256 `d725c6faed8565601a9061f7edfa5351928d05017ad910c7c3ea31158eb67848`. [Actions run](https://github.com/safetyblade/ROMMachine/actions/runs/46869235177)
- GitHub lists the accepted ARM64 APK archive as artifact `15597214039`, with archive digest `sha256:2b554df0dfe9773b0e167bff28c09f1c44ecb447beab4e5b92eb8301dd08301a`. The artifact download returned HTTP 403 through Cloud and the direct retry could not connect. APK digest and signature were unverified locally. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/46869235177/artifacts/15597214039)
- Approved head `b9893d5aabb2a283aca5964a5f34610141779b56` adds two documentation commits. Comparing its prospective merge tree `e258ae6daaa71d935127a173068723c2bd9e8974` to the accepted build tree shows only the addition of the universal roadmap. They share base `ad008765b0a3287b6c4bbc55a1ccd487c8ae1978`. [PR #411](https://github.com/safetyblade/ROMMachine/pull/411)
- Current head Kotlin formatting, Wii controller regression and Room gates succeeded. The connected APK, mandatory unit suite and downstream UI gate succeeded in [Actions run 46983728761](https://github.com/safetyblade/ROMMachine/actions/runs/46983728761).
- Pre-merge master `ad008765b0a3287b6c4bbc55a1ccd487c8ae1978` has successful Kotlin and connected APK runs. [Master recovery artifact](https://github.com/safetyblade/ROMMachine/actions/runs/46775575744/artifacts/15555922056)

- PR #411 merged at `f580a18771b0874c4d8b6f49a3fe364043a33fe7`. Git confirmed its tree is identical to the CI-verified prospective merge tree. The expansion branch starts at that master revision. The [post-merge Kotlin run](https://github.com/safetyblade/ROMMachine/actions/runs/46986173919) and [post-merge APK run](https://github.com/safetyblade/ROMMachine/actions/runs/46986173903) passed against that exact commit.
- The verified prospective merge-tree APK is versionCode `92193084`, APK SHA-256 `99eb6ceee36d18875ec65cab2706cdbb4549d5edf6b31ba2b89a1e7cee5ba034`. [ARM64 APK archive](https://github.com/safetyblade/ROMMachine/actions/runs/46983728761/artifacts/15662290617)

- Post-merge master CI verified versionCode `92193966`, APK SHA-256 `718b21ab79286a8197ecf3379cb3c87ff936ac73bcb10179d2fad666f8d13f56`. [Master ARM64 APK archive](https://github.com/safetyblade/ROMMachine/actions/runs/46986173903/artifacts/15661948600)

## Source audit for MX-00B and MX-00C

- `MotionArcSettings` synchronously writes enablement, A/B, sensitivity and inversion under the existing cartridge key. `MobileGameScreen` resolves it alongside the legacy ARC profile and maintains a Wii-specific relative pointer and measured layout path. `UniversalControls` owns the separate Wii settings card. Keep the Wii event path intact while migrating the settings and resolving the product controller type.
- `XboxGameControls` selects native touch inventory from `StandaloneGripArcLayout` and `NativeControlInventory`. Haku, Xenia, ARMSX2, Cemu and the PS3 runtime have separate callers. Registry entries need explicit host and controller identity.
- Libretro has `GameViewModelTouchControls.dispatchPadKitDirection`. Native ARMSX2 has a 0–32767 pad route and original Xbox has a 0–255 trigger route. Establish host-specific neutral, axis polarity and trigger ownership before granting any readiness. Pinned PadKit beta1 derives output events from `snapshotFlow` and its analog-press ID from a double-tap window. The universal action path needs direct contact edges with a tracked owner and explicit cancellation. [Pinned upstream](https://github.com/Swordfish90/PadKit/tree/708908b28e31a2bda3db275fe964daa7a697816b)

## MX-00B source checkpoints

The registry resolves only the accepted Wii Nunchuk enumeration for the Dolphin Libretro host. Its A/B action descriptors drive the existing settings chooser and validation. Controls and the Libretro gameplay screen use one product ControllerType resolver for Wii and legacy layouts. MotionARC appears alongside legacy choices under Controller type with the italic wordmark. Opting out resolves the existing legacy mode or inherited default. The store now migrates the accepted Wii settings into one versioned per-cartridge record with semantic A/B IDs and legacy fallback. Whole-repository Kotlin formatting and lint passed locally, and 20 focused MotionARC tests passed with the documented Gradle configuration-cache opt-out. Exact-head connected APK and UI-gate verification remain pending. The preceding source checkpoint passed the Wii regression run. Its APK run was cancelled after the next push. [Wii regression](https://github.com/safetyblade/ROMMachine/actions/runs/46986991724) [Superseded APK run](https://github.com/safetyblade/ROMMachine/actions/runs/46986991806) [Consolidated draft PR #412](https://github.com/safetyblade/ROMMachine/pull/412)

### Controller type retirement

The owner-approved product choices are Standard, GripARC, PivotARC, and MotionARC where supported. Global and cartridge previews use the standalone choice list. A legacy combined layout override or encoded profile resolves to PivotARC before gameplay and previews. Profile reads preserve the stored identifiers and programmable assignments. The whole-repository formatter and lint passed. All 37 focused unit and Compose tests passed, including compact portrait and landscape previews and legacy profile readback.

## MX-00B / MX-00C / MX-01 PS1 candidate

- Resumed from `d1550838`. Kotlin, Wii regression, connected ARM64 and UI merge gates passed on that head. Its merge-tree APK version is `92194967` with source `f350aebcfa4bc002ca9f442009f1f11ec35ef67b`. [Previous verified checkpoint](https://github.com/safetyblade/ROMMachine/actions/runs/46989228085)
- Scoped the PS1 profile to PCSX ReARMed and DualShock. Shooter couples the right stick to R1 and Racer couples the left stick to Cross by default. Custom supports either stick. Action choices are saved per preset with deadzone, response and independent axis inversion. Wii preferences and relative IR retain their existing route. The native Xbox family still requires host-specific profile and dispatch wiring.
- Verified the PCSX ReARMed pinned modern source declares left and right analog routes, Cross and native stick clicks. The app's controller descriptors and existing Libretro dispatch supply the actual axis and key IDs. The PS1 digital controller is excluded. [Pinned PCSX ReARMed frontend](https://github.com/libretro/pcsx_rearmed/blob/7b0e8f8fadfbce3d170d195b9d9eecaabfa08c8e/frontend/libretro.c)
- The PS1 entry surface registers only after the authored geometry fits. A direct Compose gesture processes release before new down, uses one contact owner and sends native digital action edges through the existing key arbiter shared with manual input. Native coordinates use the existing Libretro axis dispatch. Analog trigger aggregation on native hosts and the full concurrent lifecycle harness remain outstanding.
- The PS1 chassis includes Hardware and Minimal with portrait and landscape previews, the italic wordmark, separate L3/R3 seats and native utility controls. Real gameplay, device fit and appearance sweeps require physical QA. Draft enablement is for candidate testing. Release eligibility requires owner proof. Local whole-repository Kotlin format and lint passed. All 57 focused tests passed, including a real Compose tap with both edges, stale secondary contact rejection, preset migration and geometry fit.

## MX-01 acceptance and MX-02A Play! candidate

- Owner reported that PS1 DualShock build `92224900` passed in full. CI-verified APK SHA-256 `6f2a0ceb044a59386968b5952096c17e7050e7863a038ec17351593018226f1d`, merge-tree source `5e0253b903aeb7629535303c40a9f78f41ed113f`, PR head `8ee6ff6b`. Device and game identifiers were not supplied. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47055579137/artifacts/15695433688)
- Play! uses the existing Libretro axes and digital R1/R2 and Cross dispatch. The pinned Play! source reads both stick pairs and dispatches buttons as booleans. Per-cartridge profiles are scoped to the host, and the PS1 record format remains readable unchanged. ARMSX2 eligibility is deferred to its own adapter and acceptance stage. Whole-repository Kotlin formatting and lint passed, along with all 1,008 local tests. [Pinned Play! input handler](https://github.com/jpd002/Play-/blob/1f27232772e484bfb79364b751b84f41f4c87481/Source/ui_libretro/PH_Libretro_Input.cpp)

## MX-02A acceptance and MX-03 GameCube candidate

- Owner accepted Play! DualShock 2 build `92227466`. CI-verified APK SHA-256 `0a96dcb0e61222aa0e6bc9b7416dd55e8f4515dc1a18f966f8d082481c9e53e4`, merge-tree source `08fe6af4b4eacc772b24bdba44dde9ad8bab4f16`, PR head `87a36401`. Device and game identifiers were not supplied. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47061298228/artifacts/15697618912)
- The GameCube profile is specific to Dolphin and uses its separate main and C-stick axes. Shooter defaults to full R and Racer to A. The MotionARC chassis retains the native face cluster, D-pad, Z, Start, Menu, and distinct soft and full L/R controls. Coupled shoulder actions use the existing full-click bindings. The physical analog route remains available through the existing adapter and the layout preserves the GameCube control inventory. Whole-repository Kotlin formatting and lint passed, along with all 1,011 local tests. [Pinned Dolphin mapping](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DolphinLibretro/Input.cpp)

## MX-03 acceptance and MX-04 Wii Classic candidate

- Owner accepted the GameCube QA candidate on signed build `92229444`. CI-verified SHA-256 `fbba7db03e1b41d16d60276d8e8d22e61ff7804e798c075c8a167c2df0647383`, source `de392f1ed689b3a77a7799177df8a069c7248788`, PR head `99c5b97f`. The report did not include device or title identifiers. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47066364487/artifacts/15701005160)
- Wii Nunchuk relative IR is the previously accepted baseline. Wii Classic uses a separate Dolphin profile and authored dual-stick chassis. Shooter defaults to ZR and Racer to A. Both shoulder pairs and the Home, Minus, Plus and Menu controls retain their native bindings. Sideways Wii and Wii U are outside this controller profile. Whole-repository Kotlin format and lint passed, along with all 1,014 tests. [Pinned Dolphin input descriptors](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DolphinLibretro/Input.cpp)

## MX-04 acceptance and MX-05 original Xbox candidate

- Owner approved Wii Classic build `92232807`. CI-verified APK SHA-256 `f9173ceccc1c0f3f3b3403c857282e00180377ff63a7e86d4a2330de9fcf534f`, source `f11080a4d20cef17e9b7e63e7cfad17ac7c420f7`, PR head `24ebc5d3`. The report did not identify the device or titles. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47075143642/artifacts/15702789128)
- Original Xbox uses the hakuX host and its existing overlay and physical-pad merge. Both presets default to RT. LT and RT offer 25%, 50%, 75%, and 100% levels. Manual full press, coupled trigger demand and physical analog input retain their independent sources. Black, White, both stick clicks and the native Y convention are preserved. [Pinned hakuX overlay merge](https://github.com/rfandango/hakuX/blob/a7cdb5a975e31730d488c47f6f10440b16c1e6f4/native/app/app_main.c)
- The owner asked for more finished MotionARC hardware after comparing its chassis with GripARC. Hardware now uses layered bevels, trim rails, fasteners, and revised control wells across existing native-stick profiles and the Nunchuk chassis. This artwork uses the existing fitted zones and edition palette, without enlarging touch targets or the viewport. Local formatting, lint, and all 1,017 app tests passed, including native trigger attribution, release, and both Xbox orientations. Minimal retains the control-only treatment.

## Visual identity and chassis acceptance

- During MX-00B, use italic MotionARC typography as the official wordmark in Controller Type selection and previews. The final owner direction supersedes the symbol proposal.
- During each console layout stage, use the italic wordmark as compact, theme-compatible printed or engraved chassis branding. Preserve control spacing, viewport visibility and the Minimal background experience. Author a manufactured controller with stick wells, moving thumb caps, recessed seats, coherent face clusters, hardware panels and consistent material finishes. Keep landscape branding subordinate to gameplay and omit a top CARTDECK wordmark.
- Sweep CARTDECK editions, themes and appearance settings. Verify portrait and landscape in Hardware and Minimal, including safe bounds, native control reach and cap alignment. Record the results in the same expansion PR and owner QA matrix.

## Owner QA matrix

| Stage | Controller and host | Physical result |
| --- | --- | --- |
| MX-00A | Wii Nunchuk, Dolphin Libretro | Owner accepted build 92153251 overall. Individual fixtures remain unverified here. |
| MX-01 | PS1 DualShock, PCSX ReARMed legacy and modern | Owner PASS in full on build 92224900. |
| MX-02A | PS2 DualShock 2, Play! Libretro | Owner PASS on build 92227466. |
| MX-03 | GameCube, Dolphin Libretro | Owner PASS on build 92229444. |
| MX-04 | Wii Classic, Dolphin Libretro | Owner PASS on build 92232807. |
| MX-05 | Xbox, hakuX | Owner approved consolidated build 92245849. |
| MX-02B | PS2 DualShock 2, ARMSX2 | Owner approved consolidated build 92245849. |
| MX-06 | Xbox 360, Xenia | Owner approved signed build 92248017. |
| MX-07 | Wii U GamePad and Pro, Cemu | Owner approved signed build 92249957 for both variants. |
| MX-08 | PS3 DualShock 3, ARMSX3 and RPCS3 Libretro | Not offered. Signed public APK excludes both engines. Per-host boot and input acceptance remain unverified. |
| MX-09 | New 3DS, Citra Libretro | Not offered. The packaged C-stick and ZL/ZR routes remain unverified. |

For each candidate record build, device, engine, game, preset, orientation, background and fixture result. Cover portrait and landscape with Hardware and Minimal, border Off where available, Shooter and Racer action lifecycles, axis and native control reach, lifecycle neutralization and legacy mode and physical pad regressions. Use the authoritative roadmap for exact fixture definitions. PS1, Play!, GameCube and Wii Classic are physically accepted on their listed builds.

## Next assignment

On `engineering/pcomp-00a`, verify the exact connected ARM64 audio and pressure candidate and record the restricted host matrix. Complete #248 device acceptance before SUP-DIAG-01. Quick Setup remains queued behind diagnostics.

## Owner defect — PS2 Standard controller Square/Triangle mapping (3 Dec 2026)

**FAIL — owner gameplay report:** Square and Triangle are mapped incorrectly on the PS2 base/Standard controller. Exact game, selected engine, APK and orientation not supplied. Required next-APK correction on this branch; not a reversal of the separately accepted Play! MotionARC checkpoint. Verify both Play! and ARMSX2 before widening the change.

- Source audit: `PSXDualShock.kt` renders Square on KEYCODE_BUTTON_Y and Triangle on KEYCODE_BUTTON_X, consistent with the shared RetroPad inventory. Pinned [Play! descriptors](https://github.com/jpd002/Play-/blob/1f27232772e484bfb79364b751b84f41f4c87481/Source/ui_libretro/main_libretro.cpp) and [guest enum](https://github.com/jpd002/Play-/blob/1f27232772e484bfb79364b751b84f41f4c87481/Source/ControllerInfo.h) agree: RetroPad Y = Square, X = Triangle, A = Circle, B = Cross. Do not blindly swap shared PSX/PSP icons, touch IDs or physical input bindings.
- Trace actual Standard touch hit -> semantic key -> selected host translation -> native guest button down/up. For Play! check actual LibretroDroid key conversion and loaded core descriptors/overrides. For ARMSX2 inspect the actual pinned native applyPadButton ABI, `Armsx2RuntimeProbeActivity` touch and hardware paths, `XboxPadState` and `Armsx2PadMapping`; its current button() forwards direct key codes without semantic translation. Distinguish RetroPad-position codes from Android hardware keys; prove all four face mappings, and normalize exactly once at the appropriate host/source boundary if required. Preserve physical mappings and user overrides. Root cause not yet established from report alone.
- Add regression tests for each face's down/up through the Standard controller and each host (Square west, Triangle north, Cross south, Circle east), portrait/landscape; check GripARC/PivotARC/MotionARC and PS1/PSP/PS3 unchanged unless separately proven affected. Check simultaneous presses, no latched input, Menu/Start unaffected. No native rebuild unless actual cause requires one. Include in next signed connected APK and record owner gameplay result on exact build. Route defect through #329 and keep #412 as implementation branch.


## Consolidated continuation and MX-02B ARMSX2

- Resumed from live head `76226053`. Signed baseline `92243272` passed Kotlin, Room, Wii regression, connected APK and UI gates and includes the GameCube GripARC geometry correction and its formatting follow-up. Keep the compact inventory, A/B priority, and Y/X/Z ordering. The corrected GameCube GripARC deck still needs physical Beach Spikers acceptance. [Previous verified archive](https://github.com/safetyblade/ROMMachine/actions/runs/47103764644/artifacts/15720220022)
- The ARMSX2 runtime supplies its explicit host identity and a separate per-cartridge profile. Coupled LT/RT demand is merged by maximum at the existing ARMSX2 trigger adapter. Manual and physical demand retain their existing normalization. The coupled path reaches the native 0–32767 range without conversion into Xbox guest button codes, and ARMSX2 uses its existing positive-down directional ABI.
- ARMSX2 Standard touch, PivotARC, GripARC and MotionARC touch faces use one RetroPad-to-native translation. The pinned native ABI is Square 99, Triangle 100, Cross 96 and Circle 97. Physical bindings already use those codes. Play!'s pinned source instead declares the same RetroPad face positions as CARTDECK's touch controls, so its adapter is unchanged. Retest both engines on the exact signed device build before closing the defect. [ARMSX2 native input](https://github.com/ARMSX2/ARMSX2/blob/7a999782377e61fb96eca65e476b5ec0d182058e/platforms/android/app/src/main/cpp/native-lib.cpp#L1706) [Play! descriptors](https://github.com/jpd002/Play-/blob/1f27232772e484bfb79364b751b84f41f4c87481/Source/ui_libretro/main_libretro.cpp#L136)
- The consolidated owner gate covered hakuX, ARMSX2 and the corrected GameCube GripARC deck, including hardware and minimal orientations and Play!/ARMSX2 Standard face labels. The owner subsequently approved that build as recorded below. Cemu, PS3 and New 3DS retain their roadmap gates. PCOMP-00A and SUP-DIAG-01 follow controller closure. [Controlling continuation](https://github.com/safetyblade/ROMMachine/pull/412#issuecomment-7377211677)
- Local whole-repository formatting and lint passed. All 1,020 app tests passed, including all 17 GripARC rendering fixtures, native face down/up and trigger maximum/neutral tests. No Android device was attached, so measured on-device layout and gameplay acceptance remain open.


## Consolidated owner approval and MX-06 Xenia candidate

- Owner approved the consolidated native build `92245849` at PR head `b87d7149`, including the hakuX and ARMSX2 MotionARC checkpoint, GameCube GripARC correction and PS2 touch recheck. No device or title identifiers were supplied. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47110704530/artifacts/15721959970)
- Xenia uses a separate host-scoped profile and the existing 24-entry Android input bridge. LT/RT merge individual sources by maximum and dispatch 0–255. The pinned upstream driver originally treated triggers as digital full pressure, and the repository's existing source preparation preserves both analog ranges. The existing signed stick order, LB/RB, thumb clicks and host Menu route are preserved. The pinned bridge exposes no guest Guide slot. [Xenia preparation](../../scripts/ci/xbox360/prepare_source.py)
- Local Kotlin lint and the full Free Bundle debug unit suite passed (1,023 tests, 0 skipped), including Xenia pressure arbitration, contact ownership and both authored layouts.
- The standalone Xbox 360 preflight initially failed to compile the arcade evidence test. Its JVM source list now includes the production class exercised by that test. All 30 standalone tests passed locally.
- Verify a known-working Xbox 360 title in Shooter and Racer, Hardware and Minimal, both orientations, LT/RT levels, overlap and zero release, stick signs, controller takeover and menu pause. Cemu GamePad and Pro follow physical acceptance.


## Owner-approved Xenia and MX-07 Cemu candidate

- Owner approved Xenia build `92248017` at PR head `f6277bed`, merge source `efc04a92c4b9dbceb1d68c67f140e0ece03b52b0`. Connected ARM64, UI merge, Xbox 360 preflight, Kotlin, Room and Wii gates passed. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47117063241/artifacts/15727134034)
- Cemu GamePad and Pro have separate MotionARC profiles. The established RetroPad routes carry digital L/R/ZL/ZR and both analog sticks. MotionARC shares the existing manual-input gate. It uses the existing GamePad touchscreen aperture and screen switch, clears pad and pointer state on controller changes, and waits for the native controller to apply before accepting a coupled contact. Pro has no Screen seat. [Pinned Cemu input](https://github.com/WizzardSK/cemu-libretro/blob/444c585202302a7f4b319bafb4cf72156a8cac8b/src/libretro/CemuLibretro.cpp#L7039)
- The local Free Bundle debug suite passed all 1,024 tests. The Cemu layout fixture covers both controller variants, both coupled sides and both orientations and checks the complete native seat inventory and viewport exclusion.
- Device QA is pending for each variant. Use Mario Kart 8 and a compatible action title, test both orientations and backgrounds, both presets, digital ZR press/hold/release with manual overlap, stick directions and clicks, menu pause and controller changes. On GamePad, verify taps and drags inside the visible touch aperture and confirm that Screen switches displays without activating a coupled action.


## MX-07 acceptance and MX-08 to MX-10 scope

- Owner approved signed Cemu build `92249957` at PR head `0a950c94`, merge source `fda4f5233e61526caa586956239f70a20560b00e`. GamePad and Pro are accepted within that checkpoint. Device and title identifiers were not supplied. [Accepted archive](https://github.com/safetyblade/ROMMachine/actions/runs/47122809083/artifacts/15730969899)
- MX-08 is conditional per host. ARMSX3 and RPCS3 Libretro have source builds, and the repository has a gated PS3 owner APK path. The normal PR APK omits both engines. Neither host has recorded exact-candidate physical boot and input evidence for this scope. The current host also thresholds physical R2 to a digital button. Keep both variants outside the MotionARC capability registry. [PS3 owner packaging](../research/PS3_OWNER_TEST.md) [Host input](../../lemuroid-app/src/debug/java/com/swordfish/lemuroid/app/debug/ps3/Ps3RuntimeActivity.kt)
- MX-09 remains conditional. The current CARTDECK touch configuration provides a left stick and L/R. The APK provenance verifier identifies the bundled legacy Citra ELF by blob and digest, with no proven upstream source revision. That receipt cannot establish the second axis or ZL/ZR for this binary. Keep New 3DS outside the MotionARC capability registry pending those actual routes and dual-screen QA. [Citra binary contract](../../scripts/ci/verify_citra_apk_provenance.py)
- Whole-repository Kotlin lint and all 1,025 Free Bundle debug tests passed locally. The consolidated selector regression covers all registered native profiles and checks that PS3 and New 3DS retain the legacy selection even with all enabled profiles present.
- MX-10 consolidates the owner-approved console checkpoints in one signed candidate. The consolidated device pass and independent #248 regressions remain open. The APK and its source and signing receipt will be recorded on PR #412.


## MX-10 handoff to PCOMP-00A

- Owner accepted consolidated build `92251576` and authorized the exact-head merge and #414 closure. PR #412 merged at `1102495cb5803f98e504a3fb87342178fa19f704`. Its tree matches the recomputed approved prospective merge. Issue #414 closed after master Kotlin and connected APK verification. Signed master build `92271827` has APK SHA-256 `7292693d0f8cc4c8f4d03d4eb7575698f6cf2f06475ce1f3b36c3e5d510414fb`. Broader independent regressions remain open in #248. [Signed master APK](https://github.com/safetyblade/ROMMachine/actions/runs/47192788171/artifacts/15770344156) [Approved APK](https://github.com/safetyblade/ROMMachine/actions/runs/47128082369/artifacts/15734618649) [Master verification](https://github.com/safetyblade/ROMMachine/actions/runs/47192788171)
- PCOMP-00A is separate from #412. Verified source checkpoints through `6ae58be7` cover Cemu final-output gain/mute and audio focus, fixed per-trigger touch limits on Xenia, hakuX and ARMSX2, and optional offline GEM guidance on first mobile play. Kotlin lint, 1,026 local app tests, 31 standalone Xbox 360 tests and the Cemu host callback fixture passed. One overlapping local test invocation collided on Gradle XML output. The serial combined suite passed.
- PCOMP-00A still needs the LibretroDroid Oboe output adapter, remaining eligible host and routing audits, the broader pressure policy and settings scopes, and full setup launch coverage, choice and rollback. Reuse the pinned LibretroDroid revision `8835c3098514390a271e36983957f7bb5f40abf1` and keep its audio clock running. The next native build needs the existing pinned NDK tooling. The modified Cemu frontend built for ARM64 locally with the pinned NDK and exported the expected audio JNI symbol. No PCOMP-00A signed candidate or device acceptance exists yet. [Universal Audio contract](https://github.com/safetyblade/ROMMachine/issues/262#issuecomment-7372184252) [Pressure and Quick Setup contract](https://github.com/safetyblade/ROMMachine/issues/262#issuecomment-7371490597)


## 4 December PCOMP-00A audio and pressure checkpoint

- LibretroDroid applies shared gain after its existing resampler. The pinned ARM64 AAR, JNI export, native provenance and audio fixture passed locally. Play! uses that output. ARMSX2 uses its existing SPU2 volume JNI and its symbol is required by the receipt verifier. Cemu, hakuX, and Xenia apply volume at their output routes. hakuX pinned patch application and ARM64 syntax check passed. Xenia pinned source preparation passed for AAudio and OpenSLES. The connected CI build must still verify the new full native packages before device QA. [Controlling steer](https://github.com/safetyblade/ROMMachine/issues/262#issuecomment-7391575153)
- Digital trigger pressure on hakuX, Xenia, and ARMSX2 uses the merged MotionARC trigger aggregation for touch and gamepad, with separate configurable scope. Measured analog travel and explicit coupled-action levels remain independent and take precedence by maximum. Existing GameCube half/full aliases and digital-only Play!/Cemu routes retain their meaning. Pressure faces and graded Dreamcast triggers remain unverified. PS3 and New 3DS code and packaging were untouched.
- Kotlin lint, all 1,026 app tests against the rebuilt LibretroDroid AAR, 31 standalone Xbox 360 tests, 14 ARMSX2 source-contract tests and seven native provenance tests passed. Earlier PC archive fixture failures reproduced the workspace storage reserve and passed after freeing space. No physical listening or trigger acceptance is claimed.
- Quick Setup is disabled for this candidate. After the signed audio and pressure APK passes physical acceptance in #248, resume SUP-DIAG-01 A–E before Quick Setup.
