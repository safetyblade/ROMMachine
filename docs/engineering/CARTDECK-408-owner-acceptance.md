# CARTDECK consolidation #408 — owner acceptance and merge gates
30 Nov 2026. Master 7ab50bab; #406 0b51360a and #407 e4ced019 preserved as merge parents. Prior APK from #405 run 46299899769 artifact 15326666682 is historical only; do not use it to sign off #408. Record exact APK build code, source SHA and device. No uninstall or data clearing. Back up existing progress first. Candidate release requires clean source, schema and unit suites, exact native receipts, signed connected APK, physical acceptance and support intake evidence. #406/#407 original PRs remain open until candidate acceptance and supersession. Intake PR safetyblade/Cartdeck-Support-Intake#1 separate; do not report deployment as completed.

| ID | Physical QA requirement | Expected |
|---|---|---|
| QA01 | Install over current app, open and restart | Library, UUIDs, names, covers, collections, appearance, saves retained; no forced profile setup |
| QA02 | Shelf → Vault → Shelf x3; enter Library, Sources, Recovery, PC subpages and return; GEM/SafeSave direct entry; landscape | Correct destination, no trapped navigation, Settings remains docked, GEM external search only |
| QA03 | Vault source reconnect, refresh, hide/undo/unhide and managed PC reversible media removal on disposable fixture | External media read-only; no loss of save/workspace, same UUID on recovery |
| QA04 | SafeSave original Manager export/preview/restore disposable save, restart | Correct cartridge; progress persists; corrupt archive denied; no destructive migration |
| QA05 | GripARC portrait/landscape GC, N64, PS1/PS2, Xbox/X360, Wii/Wii U, GBA/DS; arcade 2/3-button; programmable/Hold; PivotARC | Direction and face sizing, labels, no collisions or drift, correct input mapping and IR protection |
| QA06 | Physical controller map by button, cancel, save, reset, relaunch, reconnect | Correct mapping, no accidental assignment, persists, reset restores default |
| QA07 | SmartVisual shader on/off and appearance controls on same scene | Visible expected change, no unwanted performance or menu regression |
| QA08 | PS2 Conflict Desert Storm and Conflict Desert Storm II Back to Baghdad: both engines where available; BIOS/first launch, loading, controls, in-game save, exit/resume | Exact engine captured; no hang; if failure recover and report, no false success |
| QA09 | GC game and Wii Metroid Prime Trilogy, Wii Remote IR and Nunchuk, GamePad pointer protection | Boot/first frame, input and audio, exit/resume, no pointer leakage |
| QA10 | Xbox original: known working game | No colour fringe regression, gameplay, saves and exit |
| QA11 | Xbox360 GRID Autosport controlled same scene/settings/cache, Sonic and BloodRayne, owned XBLA full/trial | Compare frame timing, visual integrity, progression and input; no entitlement fabrication; full recognition only with legitimate evidence |
| QA12 | Wii U Hyrule Warriors prompt, touch/physical short taps, menu/resume; other known working Wii U title | Input survives polling and lifecycle, sound and display retained |
| QA13 | PSP NBA 2K13/WWE 2007/GTA LCS; PS1 Dead Ball Zone; GB/GBC/GBA/NDS, NES/SNES/MD, DC/3DS where included | Previously working titles still launch/save/resume; known failures recorded, no new regression |
| QA14 | Support gameplay report, failure recovery report, offline copy and reconnect, genuine authorized live ticket | Correct title/console/engine/version, last verified stage, callback absence vs presentation distinguished, save outcomes, support ref and received intake; no private keys in report |
| QA15 | Failure containment and re-open another game | Preserve selection, no stuck process, no false frame/presentation claim |
| QA16 | PS3 packaging only if separately authorised test artifact and prerequisites available | No distribution clearance implied; not in normal candidate |
| QA17 | PC existing DOS/installation preparation and safe media recovery | Existing runtime unaffected; no claim Wine works or optional runtime is delivered |
| QA18 | Profile foundation negative activation test | Current owner remains; no new-player gameplay/Junior route exposed; profile schema migration automatic and non-destructive |

## Deferred feature gates — not owner acceptance on standard APK
PROF A–D03 data layer and synthetic roundtrip tests, exact engine receipts, native plan and candidate cards; actual authenticated production host, UI, Junior, native accounts, multi-player per-engine isolation and cross-player transfer remain open. PC direct Windows optional runtime and Shandalar physical folder → executable → game → save/resume, Maker Vowmarked/Clockwork Quarry ROM build/play, PS3 distribution and full support native evidence completeness are separate lanes, not shipped by this candidate. Run only included engines and legal owned media. Record PASS/PARTIAL/FAIL/NOT TESTED with evidence per row. No closure from an unrelated APK.
