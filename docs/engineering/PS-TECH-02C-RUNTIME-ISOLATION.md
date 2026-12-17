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
