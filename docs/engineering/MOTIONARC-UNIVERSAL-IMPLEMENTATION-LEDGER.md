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

## Visual identity and chassis acceptance

- During MX-00B, use italic MotionARC typography as the official wordmark in Controller Type selection and previews. The final owner direction supersedes the symbol proposal.
- During each console layout stage, use the italic wordmark as compact, theme-compatible printed or engraved chassis branding. Preserve control spacing, viewport visibility and the Minimal background experience. Author a manufactured controller with stick wells, moving thumb caps, recessed seats, coherent face clusters, hardware panels and consistent material finishes. Keep landscape branding subordinate to gameplay and omit a top CARTDECK wordmark.
- Sweep CARTDECK editions, themes and appearance settings. Verify portrait and landscape in Hardware and Minimal, including safe bounds, native control reach and cap alignment. Record the results in the same expansion PR and owner QA matrix.

## Owner QA matrix

| Stage | Controller and host | Physical result |
| --- | --- | --- |
| MX-00A | Wii Nunchuk, Dolphin Libretro | Owner accepted build 92153251 overall. Individual fixtures remain unverified here. |
| MX-01 | PS1 DualShock, Libretro | NOT TESTED |
| MX-02A | PS2 DualShock 2, Play! Libretro | NOT TESTED |
| MX-03 | GameCube, Dolphin Libretro | NOT TESTED |
| MX-04 | Wii Classic, Dolphin Libretro | NOT TESTED |
| MX-05 | Xbox, Haku | NOT TESTED |
| MX-02B | PS2 DualShock 2, ARMSX2 | NOT TESTED |
| MX-06 | Xbox 360, Xenia | NOT TESTED |
| MX-07 | Wii U GamePad and Pro, Cemu | NOT TESTED for either controller |
| MX-08 | PS3 DualShock 3, each approved host | NOT TESTED. Packaging, boot and host input evidence required. |
| MX-09 | New 3DS, Citra Libretro | Conditional. Actual C-stick and extra shoulder routes unverified. |

For each candidate record build, device, engine, game, preset, orientation, background and fixture result. Cover portrait and landscape with Hardware and Minimal, border Off where available, Shooter and Racer action lifecycles, axis and native control reach, lifecycle neutralization and legacy mode and physical pad regressions. Use the authoritative roadmap for exact fixture definitions. No expansion variant has physical acceptance.

## Next assignment

Finish MX-00B by wiring the shared resolver to the native host boundary, implementing the host-scoped profile, preset configuration, and authored orientation previews. Verify the current draft head using the connected APK and UI gate. Use the italic MotionARC wordmark in selection and previews, and carry the printed or engraved finish into each authored chassis. No Android device was attached in this workspace. Refer to the matrix above for outstanding owner testing. Verify MX-00B before starting the reducer and UI contact work in MX-00C.
