# PROF-01D03 — multi-console save ownership
Design checkpoint, before code. D02 focused tests and Room gate passed at b5d2c221ba470cf11c70d7710dd2ae3f16a06be5; whole APK/Kotlin format failed. Existing production host, profiles and legacy Owner remain unchanged; no engine certified for secondary-player gameplay.

## SafeSave / CARTVAULT UX
SafeSave > Selected player > Save coverage shows each console, supported artifact type, detected/unverified, skipped and recovery status. A memory card appears as a complete card, not a slot dump. CARTVAULT > Console Storage > selected player/system shows native account and environment readiness separately from saves-only coverage. Unverified engine blocks additional-player launch, no fallback, no account switching behind the player's back. Existing Manager plays with original storage. No actionable placeholders or claim of complete coverage. Junior remains protected by future trusted allowlist.

## D03A common-core adapters
PS1 PCSX ReARMed and modern: raw 128 KiB card (MC signature, existing PlayStationMemoryCard contract) in player/cartridge/core root; same-core exact binary version only, no automatic copy between PCSX versions. Classify archive as MEMORY_CARD, verify before read/write/restore. DS melonDS only: opaque raw battery data, no .dsv/.sav conversion or legacy reads in secondary-player context. DeSmuME stays unsupported. Bypass all legacy migration handler paths in scoped loader; modern PCSX must not snapshot legacy saves on secondary-player launch. BIOS/system provisioning remains required before physical validation. Common 8/16-bit and arcade cores not promoted without native-write audit. Same-owner restore only, typed paths, hash and journal.

## D03B native environment contract
Introduce explicit per-player/system/engine ownership planning, no directories created by planning, no live host binding. Each engine declares scope, native identity requirement, excluded mixed content, and evidence blockers. Candidate paths separate from legacy and each other. Source paths below are audit evidence, NOT proof of isolation.
- PS2 ARMSX2: native/ps2/armsx2/cartridges/<uuid>/memcards; separate BIOS/resources. Stage player/card-bank candidate using exact raw ECC card format and existing validator; no unreviewed INI redirects, no engine launch.
- Play!: native system/save dirs, actual card format needs audit.
- PSP: PPSSPP system/PSP SAVEDATA and modern separated native roots; need exact directory tree and write audit.
- Dreamcast: native Flycast system dirs/VMU; GC/Wii: Dolphin cards/NAND. Extract save-only groups; exclude mixed NAND.
- hakuX: native/xbox/hdd, mixed virtual disk; never export raw HDD as saves.
- Xenia: content/<XUID>, profile/player-one.xuid, config; bind distinct native identity and exclude Account/licensing/installed binaries.
- PS3 ARMSX3/RPCS3: native/ps3/<engine>, guest or system/rpcs3/dev_hdd0/home/<user>/savedata; distinct native IDs and firmware/installed content exclusions.
- Cemu: native/wiiu/cartridges/<uuid> NAND; per-cartridge not per-player; mixed NAND excluded.
- Citra: native user directory audit needed. DOSBox/Wine: PcWorkspace pc/<profile>/<cartridge> exists but actual session owner hardcoded, guest/runtime/media mixed; no entire workspace export.
Unknown engine stays unsupported, no default fallback. Future host binding must revalidate exact binary, ownership, native IDs, launch/restore fences, authenticated session and all writable roots. All native rows remain blocked until actual integration and two-player device evidence.

## Acceptance
PS1 raw-card positive/negative, DS isolation against legacy save, same-owner archive roundtrip, mismatched engine/version/owner rejection, scope disjointness and default-deny coverage. Real game two-player save/exit/reopen, process restart and restore, native account identity consistency; device proof pending. No new Room schema, no original data mutation, no cloud.
