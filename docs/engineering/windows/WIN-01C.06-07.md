# WIN-01C.06–07 — First playable product release

Recommended reasoning: Medium. Escalate to High only for a confirmed native execution, save-integrity or audio failure. Baseline 4731388 / build 50188702900, both architectures with MGBA_SMOKE_PASS, MGBA_IPC_PASS and MGBA_VIEWPORT_PASS. No Android changes, no merge.

## Scope
- Native pause/resume, restart, checkpoint and clean quit; no frame advancement while paused, neutral input and reset of audio/pacing. Exit waits for native completion; timed-out stop reports failure rather than claiming save success.
- ROM SHA-256-specific save, state and recent selection; explicit Play (fresh boot with SRAM) vs Resume (native serialized checkpoint); atomic per-file replacements, game lock, preserved prior save on incompatible-size restore. SRAM and state are separate atomic files, not a multi-file transaction. No promise of crash recovery of unsaved progress.
- SafeSave raw SRAM export/import for a known game with an existing size-matched save. Import archives prior SRAM and invalidates/archives old checkpoint. Cross-game raw backup identification and import before first save, full Android SafeSave bundle parity and cloud sync remain future work. User must choose backup belonging to the game.
- Universal windowed gameplay controls, opt-in CARTLINK contextual dock displaying cartridge/session and persistent per-game manual notes. It is a first local companion, not a WebView2/external-provider handshake, automatic memory observation or full PokeDeck/FIGHTDEX integration.
- Native session metrics frames, audio frames, active seconds and measured FPS. CPU/GPU/memory and device audio latency require physical target measurement.

## CI gate
Dual native architecture build; retain MGBA_SMOKE_PASS, MGBA_IPC_PASS, MGBA_VIEWPORT_PASS. New independent original SRAM fixture proves pause stops frames, resume, reset, save byte actually written by guest, fresh boot reads it, snapshot restore and clean exit (MGBA_LIFECYCLE_PASS). JVM store round-trip checks identity, export, archive, restore, rejection, notes (SAFESAVE_STORE_PASS). Both MSI artifacts must match head. Development installers unsigned.

## Owner acceptance (both x64/ARM64)
Install corresponding MSI; select owned ROM; play with keyboard/controller; disconnect/reconnect; audible audio; F10 pause/continue; F11 fullscreen/Escape; checkpoint, exit, reopen, Resume; fresh Play retains in-game save; restart; export backup and import while idle; confirm old snapshot archived; open CARTLINK and save/reopen notes. Confirm no data loss, clean window close, repeated session launches, CPU/GPU/memory and frame pacing under representative gameplay. Audio unavailable on prior hosted CI; physical audio/controller and full screen not asserted by CI. WIN-01D remains gated by technical evidence and owner acceptance decision.
