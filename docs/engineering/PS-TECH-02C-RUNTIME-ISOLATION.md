# PS-TECH-02C — native runtime failure isolation

Owner evidence, 17 December 2026: both firmware statuses verified; two ISO launches and a decrypted/JB folder attempt produced the same loading failure; no report was available. Exact engine per attempt and actual native failure stage remain unconfirmed. RAP is not a base-disc requirement. Do not repeat downloads, firmware preparation or licence import without new evidence.

## 02C.01–02C.02 first increment

Persist a separate latest game-attempt receipt per engine before risky native calls, at existing periodic checkpoints, and before failure/early exit. Setup-only operations must not replace it. Copy it through CARTVAULT > PS3 > Advanced > Copy last PS3 launch report after returning to Shelf or restarting. It is not a crash dump, instruction counter or proof of gameplay. Historical attempts are not reconstructed. A missing new receipt remains explicit.

## Remaining acceptance

- Confirm unified Android CI and signed upgrade APK, preserving existing data.
- Run one independently verified PS3 homebrew fixture on each engine, capture receipt, exact device and build. A visible moving image and responsive exit are required; boot acceptance, frame callbacks and surface buffers alone are insufficient.
- Isolate media path, native boot return, PPU/SPU execution, module compilation and Vulkan first-frame evidence from actual device results. Correct confirmed failures.
- Retest the existing ISO and JB folder on each engine. Remain Experimental until genuine execution and physical acceptance.
