# PRODUCT-FINAL-02 and PSP-SAVE-02

Baseline is PR #506 at 50fcf024f, APK 94520981. Installation is separate from in-game acceptance.

* Studio shows the proposed Shelf selection while the picker is open. Cancel drops the proposal. Edit selected transfers the targets to the existing appearance editor.
* Creator uses the packaged offline SDK. The Android page selector hides inactive sections without rebuilding the editor or replacing the pack. Back from Creator review returns the serialized draft. The Help Centre includes a plain JSON example tested against the importer and a prompt. Normal imports, runtime and grants are unchanged.
* In CARTPATCH, choose Manage DLC on an installed PSP edition. Pick a package to add, update or repair. Review or remove installed DLC works without a package. Confirm the component list before updating. An optional local index preserves group boundaries for new installations. Older receipts lacking boundaries group by destination folder. To retain two variants that share paths or a public EDAT content ID, create a second cartridge from the base and select the other variant there. A different filename does not establish a different slot. Unknown slots, game-specific compatibility, licences and actual rendering still require in-game checks.
* The same staged image, private receipt, idle lock, protection check, authorised publication, rollback and recovery apply. Budget free space for staging and output. Existing progress stays on the cartridge's independent stick. Untracked PSP resources block component editing. The installer does not rewrite EDAT files or infer entitlements.

## PLAYER1 investigation

The owner reproduced a freeze and missing profile on reload. Disabling Fast Memory did not fix it. The older 94482635 report proves only that the selected host directory was writable and the frontend reported inserted. No guest save return was recorded.

Pinned Modern fa50bb1976065c4f8b1b47af227d367fe9771555 uses the Libretro save directory for ms0, then PSP/SAVEDATA. GameLoader chooses the profile or engine root before PspEdition scopes managed cartridges by cartridge ID and owner root. The check writes, renames and reads back a temporary file. The guest sees the smaller of simulated stick capacity remaining and host free space subject to the core's compatibility rules. The dialog can convert a failed Save call into a generic failed display. A populated directory or a metadata file cannot establish a complete save.

The Modern source patch adds numeric evidence at request intake, guest capacity calculation, native Save entry and return, and dialog reply. It changes no save decisions. On report generation a bounded process and session filtered sample reads only the diagnostic tag. Android may restrict or evict these lines. Unavailable evidence is inconclusive. No player names, guest payloads, credentials or paths are emitted by these probes.

Compare stock and modified media on the same engine and player after cold boot. Capture a gameplay report at the failure before exiting if possible. Inspect psp_guest_save alongside psp_launch and psp_savedata_at_report. Request modes 1, 3 and 5 are autosave, save and list save. A writeResult of 0x0 indicates a successful native return only. Verify PLAYER1 loads after fully restarting the app and subsequent gameplay saves persist. Root cause remains open until guest evidence and reproduction are available.

## PRODUCT-FINAL-03 • PR #506

Baseline e84f2b86c, APK 94530893. Retain earlier passes and all save namespaces.

* Clip geometry uses display height and physical Y density with an estimated 52 mm grip based on the confirmed two-thirds visible area on the owner’s 2340 px Samsung (about 66% usable at 385 dpi), an existing percentage override and a 66% fallback on implausible metrics. Android does not report the clip edge. Validate the first fit against the real screen and adjust visible area in Physical setup. The game aperture is separate from the shell and companion area. Auto compares measured dual-screen layouts and favours stacked panels on the photographed portrait geometry. Explicit choices remain intact.
* Axis normalisation previously forwarded neutral left and hat values after synthesising directions. The Libretro adapter now submits the mapped held set per port, including diagonal releases. Direction output can target a digital left stick. The mapping window previously probed axes without capturing them. Normalised controller capture now uses the existing mapping transaction. Saved physical bindings take precedence over temporary Wii presets.
* Report ed4c405a on 94530893 showed writable storage and zero groups. Log absence cannot prove which guest path executed. Modern now initialises a bounded 64-byte shared cache page at retro_load_game. No symbol lookup, log permission or guest filesystem write is needed. The build checks the stripped binary for the channel marker. An all-zero page means no handshake. With a handshake each field reads count@last, with hexadecimal result codes and guest-reported free KiB. The latest events can be from different requests. These are live samples, not an atomic transaction log. The pinned core offers I/O timing, no separate I/O thread switch. No compatibility, ISO or save policy was changed.
* Creator receives only visible Shelf titles. Advanced fields reveal identifiers and manual matching. The existing import validator, permission review and runtime remain authoritative.

### Device checks

1. Start with the clip attached. Check logo, bottom row, touch boundary, shell and companion drag/dock. Disconnect and reconnect while holding a direction. Check DS touch.
2. GBA cardinal and diagonal movement, PSP shoulders and face buttons, PS1 held movement with two buttons. Wii Nunchuk digital left stick, steer and map acceleration, brake and item. Verify menu shortcut, resume, reconnect and remembered mapping. Repeat basic movement with conventional Bluetooth and touch only.
3. Cold start original and modified Battlefront separately on the same player and engine. Capture reports before save and at failure or success. Check request, write, writeResult and reply deltas, disc and group counts. Check PLAYER1 after a full restart. Isolate a pre-request stall from a blocked native write or returned error before changing compatibility. No authorised comparison media or physical save result available here.
4. Create a guide and instrument panel for two games. Check compact landscape, edit and Back, preview, export, import, permissions, installation, and editing an existing pack without ID changes.

### GameCube and axis-only pads

The Android gamepad default mapped unadvertised directional keys to UNKNOWN even when the profile had normalised HAT or X/Y into those keys. Preserve the normalised direction and respect explicit button remaps. Automatic selects digital main-stick output for the GameCube pad (also on Wii) and Wii Nunchuk. Other layouts default to D-pad. Physical setup cycles automatic, digital left stick and D-pad. The adaptive_directions report counts host submissions, neutral transitions and the last destination. It cannot establish guest consumption. Verify full directional movement, diagonals, stop on release and simultaneous actions on GameCube, then select D-pad for a digital menu and return to Automatic.
