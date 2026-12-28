# STORAGE-CRIT-02 · Library ownership recovery

Owner run c5b17829 on APK 94296985 failed before journal publication. No device database or stack trace was supplied. The error identifies an ordinary retirement and a live registration with the same cartridge ID. It cannot identify a title or the original writer.

## Why a retry failed

Room enforces uniqueness separately in the game table and retirement ledger. The ledger introduced in schema 13 can survive upgrades. Schema 15 adds a nullable list of explicitly detached files. A null value does not prove a managed install. The previous repair required both paths to pass managed archive or edition checks. The journal then needed one shelf destination per ID. Any other ordinary overlap failed before enumeration. Retrying read the same two records. Even during a scan the existing retired-source matcher deliberately skips IDs already active.

## Ownership rules

* Under the refresh lock, replay a pending journal first. Read live and retired registrations together. Verify the console, identity, member and compatible metadata before a merge. For ordinary registrations require exact nonempty URI equality or the same Android document with matching query and fragment. For managed installs retain both ownership checks, including installation aliases on renamed archive members.
* Editions and managed archive installs use the existing transactional publication path. An incomplete, unavailable or unverified managed path is insufficient evidence. A similar title, filename or cover never proves a match. Vita rediscovery cannot reactivate a second owner. Different consoles, explicit removals with their file manifests and incompatible custom details remain protected.
* Retain the live row ID, cartridge ID and current path. Restore missing custom details, earlier save aliases, favourites and latest activity before consuming a proved retirement in the same transaction. No source or save file changes are needed.
* Version 1 replay remains supported. Version 2 records a separate digest for each disputed pair, with the original registrations in Room. Verify both sides again before editing Shelf. A mismatch leaves the journal pending. Exclude protected registrations from scan moves, retirement, sidecar cleanup and ownership changes. Unrelated cartridges continue to refresh.
* CARTVAULT → Game Library → Review protected cartridges shows local details. Keep both if uncertain. Confirm only a recognised match after manager approval while gameplay is idle. Recheck the exact pair and pending journal before committing. For incompatible or detached pairs retain both and copy the sanitised counts for Support. No forced merge, reset or automatic file removal.

## Verification and owner checks

GameDeleterTest reconstructs a populated version 14 ledger in a private file-backed database and runs the real 14 to 15 migration. It reproduces the original exception, reconciles two pairs, holds four, closes and reopens before indexing and after committed scans, repeats refresh twice, checks inventory and verifies manual confirmation and stale rejection. A separate test changes a protected record during replay and verifies retention of the journal. These are constructed upgrade fixtures.

1. Upgrade in place. Refresh the existing library twice, restarting between runs. Check a familiar cartridge, its placement and saved progress.
2. If protected cartridges appear, open the review, leave uncertain pairs protected and copy the summary. Check that an unrelated discovery appears.
3. Open Storage Manager and Installed library. Check the inventory and that contested ownership cannot be removed through storage operations.

Device recovery and the ten Storage Manager acceptance checks remain open until Jonathan verifies the upgrade.
