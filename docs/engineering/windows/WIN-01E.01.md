# WIN-01E.01 — Classic console integration, candidate execution stage

Recommended reasoning: Medium; High only after confirmed native build or execution failure.
Verified E.00 baseline 90a86e6, build 50219449332: ENGINE_BUNDLE_PASS, ENGINE_REGISTRY_PASS, ENGINE_PACKAGED_PASS, native/viewport/lifecycle/save receipts and MSI artifacts x64 17192438257, ARM64 17193127467. Candidate failure isolation 50219449379 passed on both architectures. Parent Windows and Android workflows unchanged.

## Candidate families and pins
- mGBA 0.10.5: 26b7884bc25a5933960f3cdcd98bac1ae14d42e2 — Game Boy and Game Boy Color (GBA stable unchanged).
- libretro/Nestopia: d071ee07c39b5501bb7de5122beae05e11649fc6 — NES.
- libretro/Snes9x: af870e0e46e02c64818d02db221040cc06d4aafc — SNES.
- libretro/Genesis-Plus-GX: 51348f65738b0c75f4b8b4488fbc67645e3769af — Mega Drive, Master System, Game Gear.

Eight independent native Windows candidate jobs, fail-fast disabled. mGBA uses native CMake/MSVC; other cores use pinned upstream makefiles + MSYS2 CLANG64/CLANGARM64 with native PE machine proof for both core and probe. Toolchain compatibility is provisional, not assumed. Source and licensing notices accompany candidate outputs; no public distribution until license review.

## Actual guest proof
Fourteen independent cartridge fixtures (two original variants per system) write different backdrop palettes in guest machine code. No commercial ROM, BIOS, logo art or game assets. The independent libretro execution probe loads and runs both variants for 180 frames, checks non-null video frame delivery, matching geometry, audio samples, distinct framebuffer hashes and significant center-pixel difference. This demonstrates guest program effects, not just core loading or a boot screen. Receipt CLASSIC_GUEST_PASS per system and CLASSIC_MACHINE_PASS per architecture. Candidate success artifact contains pinned source, license, hash, raw receipt and a candidate-only manifest. No candidate connects to stable registry or installer.

## Remaining integration and acceptance
This is first E.01 implementation tranche, not complete playable product integration. After proof, implement variable native framebuffer protocol, per-system input profiles, audio, session lifecycle, engine-specific save contracts, extensions/library identification and explicit registry promotion on architectures that pass. Physical controller/audio/gameplay acceptance still required. No additional engines shown available until those integration tests pass. Existing GBA MSI remains unchanged.

Escalate only on confirmed failures. Use one consolidated verification of candidates rather than polling; failures isolated by engine and architecture. No Android or stable installation pipeline rerun required.
