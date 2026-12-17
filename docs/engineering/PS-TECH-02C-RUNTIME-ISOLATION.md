# PS-TECH-02C — native runtime failure isolation

Owner evidence, 17 December 2026: both firmware statuses verified; two ISO launches and a decrypted/JB folder attempt produced the same loading failure; no report was available. Exact engine per attempt and actual native failure stage remain unconfirmed. RAP is not a base-disc requirement. Do not repeat downloads, firmware preparation or licence import without new evidence.

## 02C.01–02C.02 first increment

Persist a separate latest game-attempt receipt per engine before risky native calls, at existing periodic checkpoints, and before failure/early exit. Setup-only operations must not replace it. Copy it through CARTVAULT > PS3 > Advanced > Copy last PS3 launch report after returning to Shelf or restarting. It is not a crash dump, instruction counter or proof of gameplay. Historical attempts are not reconstructed. A missing new receipt remains explicit.

## Remaining acceptance

- Confirm unified Android CI and signed upgrade APK, preserving existing data.
- Run one independently verified PS3 homebrew fixture on each engine, capture receipt, exact device and build. A visible moving image and responsive exit are required; boot acceptance, frame callbacks and surface buffers alone are insufficient.
- Isolate media path, native boot return, PPU/SPU execution, module compilation and Vulkan first-frame evidence from actual device results. Correct confirmed failures.
- Retest the existing ISO and JB folder on each engine. Remain Experimental until genuine execution and physical acceptance.

## 02C.03–05 source corrections

- Pinned RPCS3 Vulkan context_reset returns void; a failed do_boot_game previously left game_loaded false and retro_run silently returning. Core adapter now sends a private bool receipt; host requires acceptance before entering the loop, rejects missing receipts (rebuild both source inputs and use the new RPCS3 artifact), and only destroys a context actually reset. Install-only PKG is handled without a renderer so the homebrew fixture can be installed.
- Pinned ARMSX3 native ABI uses two initialize arguments; the upstream Java wrapper additionally calls separate private cache and SoC setters. Match those calls, retain blocking native processor services on dedicated threads, fail if either unexpectedly returns, accept AlreadyAdded as upstream does, and sample real compile banner state and RSX thread identity. Neither proves guest instruction execution.
- Retain run entry/return counters and Vulkan operation/fence timing independently of actual presented images. These do not certify PPU/SPU instruction retirement. No device success or compatibility is claimed. Native builds and physical fixture remain mandatory.

APK release gate: source workflow checks out the recorded PR head and the canonical APK resolver compares all five source recipe Git blob IDs against the intended APK merge tree. Previously successful but incompatible engine inputs must not satisfy the gate. Complete the newly matching native source build and rerun the unified APK; an older green APK cannot verify the new boot-receipt protocol.

## 02C.06 — exact guest fixture and build recovery (18 December 2026)

Native source run [50143205039](https://github.com/safetyblade/ROMMachine/actions/runs/50143205039) succeeded for both engines at 3ed7005fb27754308aab37d2e8f2b7b354557f79, producing ARMSX3 artifact 17161057094, RPCS3 artifact 17161732697 and ABI receipt 17160102995. APK run 50143205153 failed before assembly because the matching engine source run had not yet succeeded when the resolver ran. Kotlin run 50143205324 identified non-autocorrectable PS3 management line-length violations; shorten/wrap those statements. No source recipe changes in this recovery commit; the artifact matching gate stays in force.

Fixture: [successful build 49725326896](https://github.com/safetyblade/ROMMachine/actions/runs/49725326896), [artifact 16965486907](https://github.com/safetyblade/ROMMachine/actions/runs/49725326896/artifacts/16965486907), CDHB00001, rsxtest_flip.pkg. Build log verifies package metadata and PowerPC64 ELF plus SHA256SUMS. Package SHA-256: 215e059ae488c00110dd840a1d3952f18a828cae797000447355f977e61e841a. ELF SHA-256: 2a4e6d533479d4fe1e7a4ab79d4825fc0e24ac11730a3609347a04a71fb6eaa1. Build provenance is not runtime evidence. Cg build dependency digest recorded but not pre-authorized; no Cg or SDK binaries in artifact.

Once the exact unified signed upgrade APK passes, install the fixture separately for each engine using CARTVAULT; launch installed cartridge; observe continuously moving geometry for at least 30 seconds; open and close CARTDECK menu; press Cross to exit; verify relaunch. Copy last PS3 launch report for selected engine after each attempt. Capture device, Android API and APK SHA-256. Do not mark SPU, audio, save or commercial game compatibility verified from this graphics/input fixture. No physical device is connected to this engineering session; both engine execution gates remain pending. Do not proceed to Crysis 3 before genuine execution is demonstrated.
