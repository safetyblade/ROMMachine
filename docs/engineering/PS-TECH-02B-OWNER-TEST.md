# PS-TECH-02B — owner test handoff

Application baseline b1d2a9e70de65c9a1d6a6fdc4ddf70326caf8ee4 passed connected APK, native PS3, Vita, Kotlin and UI checks. Connected APK artifact 16818503457 (run 49406371844) is an existing internal integration candidate, subject to established distribution approval. No separate console APK.

The dedicated homebrew workflow builds the same pinned PSL1GHT sample from 02A using PS3DEV nightly-2026-11-16 (Linux X64, SHA-256 verified), and the upstream-required NVIDIA Cg 3.1 runtime downloaded only at build time. Cg archive digest is recorded, not pre-authorised against a known checksum. Do not distribute the SDK or Cg binaries. Only the fixture PKG, guest ELF, metadata, provenance and licence are uploaded. Verify actual CI success and artifact before distribution.

Owner run, independently for armsx3 and rpcs3-libretro:
1. Install existing approved unified APK over existing installation. Record exact APK hash, device and Android API. Do not uninstall.
2. Complete firmware installation in BIOS Management for both engines. Record both readiness receipts.
3. Import CDHB00001 PKG in CARTVAULT; select the engine, install, then launch the installed cartridge. If either engine rejects package or firmware, record actual failure; do not substitute commercial content.
4. Observe moving geometry for 30 seconds; open/close CARTDECK menu; press Cross to exit the guest.
5. Copy engine support report before leaving on error. Record last host phase, raw boot result/native stage, first frame evidence and whether the fixture visibly moved. A buffer or callback alone is insufficient.
6. Return to Shelf, reopen fixture, verify clean exit. Repeat on the other engine with its independent storage.
7. Use a fresh receipt per engine and attempt. Do not mark PPU/SPU, audio, save or Crysis 3 compatibility PASS from this test.

| Engine | Firmware | Package installation | Boot | Visible moving geometry | Cross exit | Relaunch | Native evidence |
|---|---|---|---|---|---|---|---|
| armsx3 | Pending | Pending | Pending | Pending | Pending | Pending | None |
| rpcs3-libretro | Pending | Pending | Pending | Pending | Pending | Pending | None |

No device execution asserted by fixture build verification. Stop at the first failing stage and retain the report for 02C/02D.
