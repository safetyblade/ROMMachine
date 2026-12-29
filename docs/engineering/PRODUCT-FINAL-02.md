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
