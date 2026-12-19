# CARTLINK and supplementary Vita installation

## Suspended console

PlayStation 3 is suspended by owner decision. The internal `ps3Active` switch in `retrograde-app-shared/build.gradle.kts` controls the product catalogue, presentation queries and Android activity availability. Keep the native engines and registered identities for authorised recovery. The unfiltered Shelf query remains necessary for maintenance and identity reconciliation. No storage migration is required.

## CARTLINK

The Android host uses the existing CARTLINK reference pages and v2 message port. No new service, provider registration or continuous web session is required. Assign the companion to the current cartridge in Cartridge management or in the game menu. Other cartridges keep their own settings.

| Companion | Production entry | Vercel production revision |
| --- | --- | --- |
| PokeDeck (PokéCartDex) | [Reference](https://pokecartdex.vercel.app/cartlink-reference.html) | [6ac97e9](https://github.com/safetyblade/pokecartdex/commit/6ac97e9c1fa9f51f9eb0cfb0c09b03bfb3d09e1c) |
| FIGHTDEX | [Reference](https://fightdex.vercel.app/cartlink-reference.html) | [e1625e5](https://github.com/safetyblade/Fightdex/commit/e1625e5f93d3cd1016d18e9d046d0223751c89c9) |

In gameplay, drag the shortcut to position it. **Tools → Hide** collapses a pin. **Hide all** or a long press on the shortcut removes both surfaces until the companion is reopened from the game menu. In Mini, use **Done** to leave editing. PokéCartDex starts in page search mode. **Use Android search** switches to the host search controls and recognises “Metung” as Metang. Test both routes with observation disabled. For the Xbox edition of Soulcalibur II, select Spawn and save three to five moves. Check the saved playlist after closing and reopening the companion.

The reference entry expects a trusted CARTDECK session. Opening the link in a browser does not establish that session. The recorded test messages under `lemuroid-app/src/test/resources/cartlink` came from the deployed scripts in Chromium with a fresh message channel, synthetic party and battle samples, and responses from PokéAPI. The Android regression replays these messages through the production parsers and workspace store. The move and playlist also exercise the local command matcher and repetition tracking.

### Device checks

1. Launch a game without a companion. Check the menu, assign a companion, close the menu and reopen it. Confirm other profiles and cartridges retain their own assignments.
2. In PokeDeck, search for Mudkip in Emerald, open the record and pin it. Reopen CARTLINK and pin a second card. Cycle, remove one, rotate and relaunch. Check the remaining selection.
3. With the supported English Emerald revision and mGBA, enable saved party and battle detection separately. Resume gameplay and reopen CARTLINK to take a fresh snapshot. Test Follow Encounter in battle and on returning to the overworld. Disable it, switch profiles and try an unsupported version. Check no previous opponent or party leaks through.
4. In FIGHTDEX, select a fighter and browse moves with an empty query. Change fighters quickly, search and open a result. Use Back to search results. Pin an individual command. Build a playlist with multiple repetitions, pin it, advance and exit, then check restoration.
5. For supported Street Fighter III 3rd Strike commands, bind controls, start live practice, move the D-pad to establish direction and complete a command. Verify feedback, facing reversal and pause/reset with touch and physical inputs. Recognition is local practice feedback. It does not establish an in-game hit.
6. Check offline retry, provider refresh, pause, controller input after Resume and JUNIOR restrictions. Check frame time and memory on the same scene with companions on and off.

## Vita cartridge management

**Existing game** — Select the installed title on Shelf, open **Cartridge management → Manage Game → Install Additional Game Data**, select a ZIP, 7z or extracted folder and check the proposed destination against the port's instructions. For Double Dragon IV, confirm **ux0:app/DDIV00001/Media**. Choose **Install** and wait for the verified file count. The VPK does not need to be installed again.

**New game** — In **CARTVAULT → PlayStation Vita → Games**, use **Choose a folder with a VPK and ZIP, 7z or extracted data** and grant access to the folder containing one VPK and its supplementary archives or folders. Review the VPK first. CARTDECK compares the native installed catalogue before and after installation. Select the installed title manually if it is ambiguous. Review each item separately. Android's single-file permission does not grant access to sibling files. **Install Game** remains available for a VPK, ZIP or PKG on its own.

**Removal** — In **Manage Game**, remove any separate tracked media you no longer want first. **Uninstall game** removes the installed application, including its internal media. Keep all saves selected unless deliberately removing a specific Vita user's saves. Reinstall from Games and check the saved progress.

**GTA San Andreas** — [The port documentation](https://github.com/TheOfficialFloW/gtasa_vita/blob/master/README.md) specifies Android v2.00 game data. The importer accepts an ARM32 ELF shared library named `libGTASA.so` only at the root of the GTASA0000 data profile. Header validation cannot establish its version or provenance. The [pinned Vita3K plugin loader](https://github.com/Vita3K/Vita3K/blob/d9c2be18a3df779e0cd06301737251bd80edc99d/vita3k/modules/taiHEN/taiHEN.cpp) requires configured plugins. CARTDECK checks for missing dependencies before launch and never installs kernel plugins through media import. Compatibility with this Android build remains unverified.

The app stages data under its private storage using the existing maintenance and SafeSave leases. Each transaction targets one data folder, with a maximum of 50,000 entries, 8 GiB expanded and 256 MiB of spare storage. Existing files with different content block publication. Matching files and unrelated data are retained. If the process stops between directory renames, the next repair or game launch checks the pending backup before use.

### Device checks

- Confirm the signed package upgrades in place. Check the installed catalogue, controls, orientation, firmware and existing saves before repair.
- Repair Double Dragon IV with the owner's Media.zip. Verify the exact path, start the game, observe graphics and audio beyond loading, play, save, exit and relaunch.
- Repeat the folder path on a fresh installation when available. Verify cancellation, a wrong ZIP and an identical second import. Check another standalone VPK and VitaSnake.
- Report the displayed destination and the first failure message. A successful extraction verifies files only. It does not establish game compatibility.
