# PERFSUP-08 | Candidate register

Parent 6115c18f4f2b6f21a4ef609dcbc1afb7666dcf04, PR #506. Keep all established passes. No independent engine version changes, new permissions, changes to package identity, companion code or save formats. Native changes run through the existing private ARM64 source recipes, patch receipts and upstream licensing paths. See also [previous engine register](MATURITY-01.md) and [Studio handback](CUSTOM-14R.md).

## A | Dolphin

Pinned [32c61f9d](https://github.com/libretro/dolphin/tree/32c61f9d0e933331bb7087ba57e96883241b4960). The prior R3ME01 report c23c73ee recorded 566 permille, 204,575 missing FIFO frames, 514,201 µs maximum run, 305,472 µs maximum GPU loop, 11,177 µs maximum WBFS read and 5 µs maximum synchronous pipeline miss. These are independent peaks. At normal speed the core produces audio per guest field. At 56.6% sustained speed it cannot meet real-time demand. The cause of that slow execution remains open. The existing one-time priming correction does not accelerate the guest.

The title INI requires EFB RAM copies for the scan visor and synchronous XFB behaviour. The loop runs a blocking work queue and its elapsed time cannot be interpreted as GPU busy time. Added staging ReadTexels count, maximum and cumulative time, plus cumulative loop wall and calling-thread CPU time at the existing 30-field reporting cadence. Separate versioned message keeps older reports usable. Costs overlap. Compare deltas over the same interval. Off-CPU time includes descheduling, GPU waits and idle time. No forced prewarm, quality reductions, change to CPU culling, shaders, field rate or buffering.

Extended the tested silent peripheral path to non-Trilogy sessions. Only exact silence in both granules with zero residual can avoid interpolation. Retain dequeue, fade, DMA and streaming. For Trilogy the new audio optimisation is the host copy below. No demonstrated device recovery yet.

## B–D | Native source decisions

* **ARMSX2** [3.0.6](https://github.com/ARMSX2/ARMSX2/releases/tag/3.0.6) against 1a505bd7714a6a675752fd4a3c32a4aaf78a4eee. Adapted [e932958f](https://github.com/ARMSX2/ARMSX2/commit/e932958faa54add919b37f28b7ac2d6d9d120717) before compressed frame and index allocation. Bound index spans, cached raw copy and short ZSO decoding. A null zip source previously fell through to the save writer. Fail explicitly for disk and buffer writers. The newer [state replacement](https://github.com/ARMSX2/ARMSX2/commit/ae0d46b280019ea59d0eac290af3cdd4727b20e1) relies on ordered writers absent on this pin. No partial adoption of its backup moves, autosave or shutdown changes. Preserve IPU, dynamic feedback and fractional depth patches. No new memory card handling or unverified Vulkan pass changes.
* **PPSSPP** [2.0.2](https://github.com/hrydgard/ppsspp/releases/tag/v2.0.2) against fa50bb1976065c4f8b1b47af227d367fe9771555. Adapted [54cc4712](https://github.com/hrydgard/ppsspp/commit/54cc47124f2fce8f91e9a2571ed29701b43e64b3) to bound nested scheduler callback depth while outer loops drain events. [2cac68d9](https://github.com/hrydgard/ppsspp/commit/2cac68d9dec47813861ac0b6cefee3ef3f2eb9a4) resets PMP context registration and verifies dimensions before conversion. Also reject invalid demux lengths before addition and free the converter on error. Retain WWE IDs. Ghost of Sparta changes depend on different HLE wait handling. No transplant of standalone lifecycle, renderer/filtering, networking or state format changes.
* **Vita3K** [comparison](https://github.com/Vita3K/Vita3K/compare/d9c2be18a3df779e0cd06301737251bd80edc99d...e6650148d2bac33c948bdac43c56f81060276cad). Adopted [35422389](https://github.com/Vita3K/Vita3K/commit/35422389441bf0ae9595a655897353b2c515cd7d) for partial-page vertex/index invalidation, including cached maximum index. Independently adopted [3e58f6fd](https://github.com/Vita3K/Vita3K/commit/3e58f6fd325d4a0b401f78493d845d7336470a76) for the screen quad upload-to-vertex dependency. Retain mapped-copy guard. Neither change establishes where Street Fighter X Tekken loses labels. Guest draw and final output captures of the same frame are still required. No evidence for changing guest font installation, palette handling, blend/shader code, audio decoder, surface size or controller lifecycle.

## E–F | Shared runtime and application

* LibretroDroid 8835c3098514390a271e36983957f7bb5f40abf1 used floating-point interpolation even for equal input/output counts. Copy the exact stereo block when counts match. Retain FIFO, rate control, gain, error handling and unequal-rate resampling. Relevant to Flycast, Play!, handheld and classic sessions on this host. No change to native Xenia, original Xbox or Cemu timing or lifecycle without matched evidence. The [ARMSX3 review](MATURITY-01.md) on render-target transitions, command stability, controller identity and shutdown remains deferred with PS3 suspended.
* Flip completion and drag lookup flattened all visible Shelf cells before searching. Stop at first match. For padded drop targets use the next row in the same section instead of copying the remainder twice. Preserve filtering and intentional gaps. Existing LivingCollection clock already requires RESUMED and an active consumer. No duplicate clock or speculative startup, artwork, indexing or controller changes.

## G | Local verification and repeat protocol

Host-only fixtures, unchanged parameters on both sides. Exclude one warm-up, report median of five.

| Workload | Parent | Candidate |
|---|---:|---:|
| JVM 17, 2,000 Shelf searches in ten sections of 1,000 cells | 51.57 ms | 20.99 ms |
| Same loop, allocated bytes via ThreadMXBean | 299,632,056 | 56 |
| C++17 -O3, 100,000 stereo callbacks at 192 in and 192 out | 103,854 µs | 534 µs |
| PCM samples differing from input in one such block | 187 of 384 by one unit | 0 |

Use section:cell string IDs, cycle 0:1, 4:555, 9:998, absent. Verify 1,500 hits and compare flatMap/firstOrNull with findShelfCell. Use int16_t(i*343) for stereo samples and compile resampler separately. These are isolated costs, not whole frame or device improvements.

Pinned mixer fixture passed 2,160 field pairs. PPSSPP harness drained 50,000 overdue events in order with nesting bounded at eight and rejected invalid demux lengths. Host scheduler, resampler, priming, shader and frame-signal fixtures passed. Python suite passed 21 PS2/inventory and three Vita checks. See PR checks for the integrated candidate.

### Focused owner checks

1. Upgrade without clearing data. Follow the linked Studio journey and check a flip and drag into a padded row next to a section boundary.
2. Compare cold and warm Trilogy runs on the same phone, save, settings and visor route. Capture Advanced reports at 30 seconds and five minutes, audio cuts and thermal state. Compare guest speed, shortages, readback and loop deltas. Do not interpret frontend callbacks as unique frames.
3. Check Vita guest text and values at the same selection, then resume and launch again. Capture guest and display frames if available.
4. Where applicable check a known good compressed PS2 image and a spare save slot, PSP video and a heavy scene, and audio at native and converted rates. Keep established passes closed.

No matched physical frame percentiles, unique frame counts, device memory retention, input latency, launch, GPU utilisation or thermal measurements available. No owner acceptance implied.
