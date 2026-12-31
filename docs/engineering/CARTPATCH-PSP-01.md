# CARTPATCH-PSP-01 • #505

Integration parent 66e55fb7c293042cb7bf9244180558b965db0c12 on #506. Retain the existing CARTPATCH transaction (#147) and native save adapters. No revival of #212, native replacement, asset distribution or CARTLINK changes.

## Installation contract

* Choose a game or an existing modified cartridge, then pick related files together or select a folder. A standalone or bundled PSP image can start at step one. Review the disc identity, groups, starting progress, title and space before committing. A binary delta is optional. Use the matching game revision required by the author. Header matching alone cannot verify compatibility.
* ISO and CSO v1 metadata comes from ISO9660 PSP_GAME/PARAM.SFO. Complete conventional extracted PSP_GAME trees use a plain ISO builder. This does not recreate original mastering or sector placement. Use the author's exact ISO for binary patches. CSO accepts resources only.
* ZIP and the existing 7z reader stage bounded private inputs. Up to 50,000 staged files, 12 GiB cumulative intake, 8 GiB single stream, 4 GiB ZIP member and lower reader/storage limits apply. No RAR, encrypted/split or ZIP64 packages. No plugin installation, PAC injection, standalone PBP installation or PPSSPP state import. Matching GAME resources are add-ons. They cannot provide missing licences.
* The Modern source at fa50bb1976065c4f8b1b47af227d367fe9771555 uses RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY for memStickDirectory in libretro/libretro.cpp. Core/Util/PathUtil.cpp and GPU/Common/TextureReplacer.cpp use PSP/GAME, PSP/SAVEDATA and PSP/TEXTURES/<disc ID>. Enable ppsspp_texture_replacement only on an active texture edition. Standard games retain their configured core. The fallback has no verified equivalent isolation contract for these editions and is refused.
* One managed cartridge UUID, independent per-player Memory Stick. Fixed links point only at edition texture and DLC roots. Save groups are copied once to private progress after metadata, SafeSave adapter, size and hash checks. A selected existing group must match the disc prefix. No inferred save sharing. The legacy SafeSave interface retains its owner and conflict checks. Resource updates replace the selected component set, never live progress. Repair with the complete set. Offload requires a separate exact local copy of the edition image. Keep this file for restore, including for a binary-patched game. Offloading retains resources. Removal retains progress.
* The edition transaction verifies staged bytes and the output disc before registration. Opening CARTPATCH reconciles pending publication, interrupted replacement and staged removals against the library. A missing or damaged resource can be checked with Verify. No per-frame scans.

## Verification and physical checks

Local JVM fixtures exercise synthetic ISO and CSO metadata, binary intake, 1,050 textures plus DLC, Unicode, empty folders, conflicting names, traversal, incompatible discs, malformed and save-only groups, first-use seeding, cancellation, separate sticks, disable, changed resources, removal and offload/restore. The Room test exercises publication, duplicate rejection, interruption, update and removal.

1. Install over the existing build. Check the original PSP cartridge, progress and profile. Try an authorised HD texture pack. Confirm an actual replaced texture in game, disable and re-enable the edition resources, and check the original remains unchanged.
2. Use a compatible roster group and check its contents in game. Save new progress, restart and switch players. Compare fresh and copied progress on independent editions.
3. Try a matching modified image plus resources and game-specific DLC. The synthetic KOMO VALERI V7 / KOMOFREE00001000 layout is a classification fixture only. An unmatched original should require the correct image or deselection. Do not rename folders.
4. Cancel a large import, retry, verify, repair, offload to an independently retained image, restore and remove. Check the Shelf, progress and original media after restart.

Device permission revocation, low-space behaviour, real process death, rendered textures, DLC visibility and in-game save recognition require device evidence. No owner acceptance inferred.
