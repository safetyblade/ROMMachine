package com.swordfish.lemuroid.app.mobile.feature.help

internal val playerGuide =
    listOf(
        HelpArticle(
            id = "guide_1",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "How do I play my first game?",
            summary = "Start with a player, then add a game in Vault → Game Library.",
            keywords = listOf("Getting started"),
            relatedIds = listOf("guide_2", "guide_18"),
            body =
                listOf(
                    "1. If Your CARTDECK appears, choose Recommended setup or Custom setup, then " +
                        "Finish setup when ready. Skip to Shelf is available. Choose your player. Use" +
                        " a game you own and can read on this device.",
                    "2. Open Vault. The page heading is CARTVAULT. Open Game Library for ordinary" +
                        " game files. For a Vita game use PlayStation Vita instead.",
                    "3. Follow the matching instructions below. Open Shelf, select the cartridge " +
                        "and play. If setup is requested, open Vault → Consoles to check readiness. A" +
                        " cartridge on the Shelf doesn't guarantee this device can run it.",
                ),
        ),
        HelpArticle(
            id = "guide_2",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "Which option do I need?",
            summary =
                "Choose a scan, a managed copy, a complete game, a modification or extra " +
                    "content.",
            keywords = listOf("Adding games folder mod"),
            relatedIds = listOf("guide_3", "guide_1"),
            body =
                listOf(
                    "Playable files already in folders → Game Library → Choose library folder. " +
                        "Leave that folder connected.",
                    "A ZIP or 7z containing playable games → Game Library → Install from archive." +
                        " Keep the original until you've tested the installed copy.",
                    "A complete PSP mod folder or package → CARTPATCH → Create patched cartridge " +
                        "→ Game. Keep the whole package for recovery.",
                    "Replacement files or a patch → CARTPATCH → select the original first. Keep " +
                        "the exact original and patch.",
                    "A Vita game and extra data → PlayStation Vita. Keep the game, extra files " +
                        "and any required licences.",
                    "A Wii Riivolution mod → Wii — Riivolution. The original must stay playable.",
                ),
        ),
        HelpArticle(
            id = "guide_3",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "I have a single file. Do I need to install it?",
            summary = "Scan ordinary game files in place. Keep disc tracks together.",
            keywords = listOf("cue bin"),
            relatedIds = listOf("guide_4", "guide_2"),
            body =
                listOf(
                    "For an ordinary supported file like an .nds or .gba, put it in your games " +
                        "folder and follow step 4. If it's already there, use Refresh library. A disc" +
                        " with a small track list needs its data tracks too. Keep names and relative " +
                        "paths intact. Several consoles use .iso, so check the detected console. An " +
                        "archive of patches is different from a game archive.",
                    "Example\nDisc/ → Game.cue + Track01.bin + Track02.bin\nKeep the filenames " +
                        "referenced by the cue sheet.",
                ),
        ),
        HelpArticle(
            id = "guide_4",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "How do I add a folder with several games?",
            summary = "Select the common parent. Keep Android access to that folder.",
            keywords = listOf("expired permission"),
            relatedIds = listOf("guide_5", "guide_3"),
            body =
                listOf(
                    "1. Open Vault → Game Library → Choose library folder.",
                    "2. Select the folder that contains your collection. For " +
                        "Games/Handheld/Example.gba and Games/DS/Example.nds, choose Games to include" +
                        " both. Grant Android access to that folder. A scan follows readable " +
                        "subfolders. Choosing just Handheld leaves DS outside that selection.",
                    "3. Let the library update. Use Refresh library to check for later additions." +
                        " Wait for Refreshing library… to finish and look for the cartridges on " +
                        "Shelf.",
                    "4. Keep that location accessible. Browse source folders is a read-only view." +
                        " It doesn't import games. Changing the library location can change which " +
                        "games you see.",
                    "You can group ordinary cartridge files by system. Keep multi-file discs " +
                        "together. A nested folder of extracted PSP game files or a Vita port needs " +
                        "its own installer below. Some formats depend on the build, identification " +
                        "and installed system files.",
                ),
        ),
        HelpArticle(
            id = "guide_5",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "Should I unzip a game first?",
            summary = "Install playable games from a ZIP or 7z without unpacking it first.",
            keywords = listOf("archive zip"),
            relatedIds = listOf("guide_6", "guide_4"),
            body =
                listOf(
                    "For a supported game ZIP or 7z you can install directly.",
                    "1. Open Vault → Game Library → Install from archive → Choose ZIP or 7z.",
                    "2. Under Select games, choose the titles. If asked, Choose the matching " +
                        "console. Keep a disc description and its tracks together in the same archive" +
                        " directory. A second archive inside the first isn't a playable choice in " +
                        "this installer.",
                    "3. Select Review selected and check the count, destination and free space. " +
                        "Select Install with the count. All selected games install together.",
                    "4. Wait for Installation successful. Use Show on Shelf, or Play or Manage " +
                        "when offered. On failure use Retry inspection for the same source or Change " +
                        "archive to choose another. Keep archives used directly by library entries.",
                ),
        ),
        HelpArticle(
            id = "guide_6",
            category = HelpCategory.CONSOLE_MANAGEMENT,
            title = "How do I install a Vita game with extra files?",
            summary =
                "Use Vita for ports and their data. Use Console storage for supported console" +
                    " add-ons.",
            keywords = listOf("add-on DLC Xbox 360 Wii U"),
            relatedIds = listOf("guide_7", "guide_5"),
            body =
                listOf(
                    "From a supported cartridge, open Full Setup → Cartridge management → " +
                        "Manage extra content. Check the edition and title before installing.",
                    "1. Open Vault → PlayStation Vita and finish setup. If Choose folder is " +
                        "missing, check Complete Setup first.",
                    "2. For Choose folder, select the one folder directly containing one .vpk and" +
                        " its data. Do not choose a parent that only contains several game folders. " +
                        "Data folders may have subfolders. Keep required files together and remove " +
                        "unrelated items from the selection by choosing a dedicated source.",
                    "3. For files choose Install Game or Port. Select one VPK or PKG with " +
                        "applicable data packages, or one game ZIP on its own. Add extra data later " +
                        "for that ZIP. A recognised file extension alone doesn't prove the data " +
                        "belongs to the game.",
                    "4. For an installed game open its Add or manage game data section. Choose " +
                        "Install Additional Game Data for an archive or Import extracted data folder " +
                        "for the data directory. Use Add loose files or keep a ZIP intact only when " +
                        "the port needs that arrangement.",
                    "5. Check Review additional game data, especially the destination and any " +
                        "replacements. Choose Install. Wait for the file counts and check the game " +
                        "status. If a required component is missing, check the port's requirements " +
                        "before retrying. Don't install a phone app to supply game data.",
                    "What if the extra files are for another console?",
                    "1. For an extracted Wii U game, keep code, content and meta together in the " +
                        "same game directory. Give library access to the parent that exposes all " +
                        "three. For an Xbox 360 game with an XEX, keep its surrounding files " +
                        "together. A package with a matching .data directory needs access to that " +
                        "sibling too. These are library sources. Check that the base appears before " +
                        "adding extras.",
                    "2. For supported add-ons go to Settings → Shelf & Library → Storage Browser " +
                        "→ Console storage with the required access.",
                    "3. For Install extracted Wii U DLC / update, choose the compatible Wii U " +
                        "base cartridge. Select the extracted add-on folder directly containing its " +
                        "own code, content and meta directories. Check the selected game and use " +
                        "Verify and install. The update or DLC must match the title. A packaged base " +
                        "may be unavailable if its identity can't be confirmed.",
                    "4. For Install Xbox 360 DLC / title update, choose the add-on file and " +
                        "review the confirmation before Install. For a Wii WAD or 3DS CIA choose the " +
                        "corresponding Inspect WAD package or Inspect CIA package. Proceed only where" +
                        " verification and installation are offered. CIA needs a verified installer.",
                    "5. Read the result and check the content inside the game. Installation alone" +
                        " doesn't prove the game recognises it.",
                    "Examples\nPort/ → game.vpk + data/\nWii U game/ → code/ + content/ + meta/\n" +
                        "Xbox game/ → default.xex + its files",
                ),
        ),
        HelpArticle(
            id = "guide_7",
            category = HelpCategory.CONSOLE_MANAGEMENT,
            title = "How do I install a complete PSP folder?",
            summary = "Choose the complete game folder with all its resources.",
            keywords = listOf("Mods and additional content"),
            relatedIds = listOf("guide_8", "guide_6"),
            body =
                listOf(
                    "1. Open Vault → CARTPATCH → Create patched cartridge. In Game, choose PSP " +
                        "game folder. For a ZIP or 7z with the same structure use PSP image or " +
                        "complete mod package. You can leave that archive packed.",
                    "2. Choose the single game folder containing PSP_GAME and UMD_DATA.BIN " +
                        "together. For GAME/WWE 2K26/PSP_GAME choose WWE 2K26. Include SAVEDATA, " +
                        "TEXTURES and Cheats alongside them when supplied. Choosing just PSP_GAME " +
                        "misses siblings. One wrapped disc tree can be recognised. If several are " +
                        "found, select just one game.",
                    "Game/\n  PSP_GAME/\n  UMD_DATA.BIN\n  SAVEDATA/ (optional)\n  TEXTURES/ " +
                        "(optional)\n  Cheats/ (optional)",
                    "3. When asked, choose Launch as folder for a folder-based game, or Build ISO" +
                        " when appropriate. The folder option needs the complete disc structure, " +
                        "including PARAM.SFO, SYSDIR/EBOOT.BIN and game data under USRDIR. A patch, " +
                        "image or partial tree can follow another path. An existing folder edition " +
                        "under repair retains its method. Games tied to exact disc sectors may " +
                        "require an already prepared image.",
                    "4. Wait through inspection and verification. At Review, read the file count," +
                        " method and separate saves, textures and cheats counts. Confirm this is a " +
                        "complete disc only if the whole game was supplied. If the roster needs " +
                        "saves, follow question 8 before installing.",
                    "In PPSSPP Modern, open the game menu and choose Cheats. Import a matching CWCheat " +
                        "INI, select entries, then save. Imports start off. For bundled cheats enable edition " +
                        "cheats in CARTPATCH. Exit to Shelf and reopen fresh. Follow the author’s timing notes " +
                        "and keep a backup before playing. Disable all and reopen fresh to stop applying codes.",
                    "5. Check Cartridge name, then Install cartridge. Wait for Installation " +
                        "successful. Check Manage Modifications and open the cartridge from Shelf. " +
                        "Keep the original folder for recovery. Folder editions don't offer image " +
                        "offload.",
                ),
        ),
        HelpArticle(
            id = "guide_8",
            category = HelpCategory.CONSOLE_MANAGEMENT,
            title = "Where are my extra wrestlers, textures or options?",
            summary =
                "Check the edition, included saves and trusted cheats before replacing " +
                    "anything.",
            keywords = listOf("missing progress roster wrestlers"),
            relatedIds = listOf("guide_9", "guide_7"),
            body =
                listOf(
                    "1. Check the installed edition in Vault → CARTPATCH. Thousands of textures " +
                        "can be present while the roster save is absent. Verify installation checks " +
                        "installed files. It can't prove a game's roster loaded.",
                    "2. Back up existing progress first. For an incomplete edition choose Repair " +
                        "or update and select the complete package again. Review Replace the existing" +
                        " resource set, including DLC carefully. Include resources you intend to " +
                        "keep. If the game has already created progress, choose Install as separate " +
                        "cartridge when offered to test the supplied roster without disturbing that " +
                        "progress.",
                    "3. In Review, select Use included save or Use all 3 included saves for a " +
                        "three-save set. If a trusted mod deliberately uses different names, review " +
                        "both and choose Keep supplied folder names. Leave the folders and files " +
                        "unchanged. Fresh progress skips the supplied roster. Existing Memory Stick " +
                        "progress is protected. Repair cannot force a starter save over it.",
                    "4. If the expected saves are missing, stop before confirming. Select the " +
                        "parent containing all the resources. Check Installation details. Choose only" +
                        " one version of overlapping add-ons.",
                    "5. Install and check the edition. Cheats start off. If needed use Enable " +
                        "edition cheats · next launch for that edition. Check the roster, save in the" +
                        " game, exit and reopen. Only the game can confirm compatibility.",
                    "DLC adds game data separately. Texture packs change images. Neither replaces" +
                        " a roster save.",
                ),
        ),
        HelpArticle(
            id = "guide_9",
            category = HelpCategory.CONSOLE_MANAGEMENT,
            title = "How do I use a partial PSP mod or a patch file?",
            summary =
                "Start with the exact original. Choose replacements or the matching patch " +
                    "next.",
            keywords = listOf("mod replacement"),
            relatedIds = listOf("guide_10", "guide_8"),
            body =
                listOf(
                    "1. Open Vault → CARTPATCH → Create patched cartridge. Pick the matching " +
                        "original under From your library or use Choose base file. For a PSP " +
                        "replacement pack, use the required original ISO. Check region and revision.",
                    "2. In Patch use Choose PSP files or package for the ZIP or 7z, or Choose PSP" +
                        " folder for extracted replacements. Select the update folder containing " +
                        "PSP_GAME. For a partial update containing only artwork and USRDIR, retain " +
                        "the original as the base. If asked, choose Apply replacements only for an " +
                        "overlay.",
                    "3. For an ordinary binary patch use Choose patch or package where shown. " +
                        "Supported types include Xdelta, IPS, BPS and UPS. If several choices appear," +
                        " select the intended edition.",
                    "4. Verify the method, name, storage and included content at Review. Choose " +
                        "Install cartridge. Don't remove a working edition to try another. For " +
                        "changes to existing add-ons review component conflicts before approval.",
                ),
        ),
        HelpArticle(
            id = "guide_10",
            category = HelpCategory.CONSOLE_MANAGEMENT,
            title = "What is different about Wii mods?",
            summary = "Keep the original Wii disc accessible alongside its Riivolution edition.",
            keywords = listOf("Wii mod"),
            relatedIds = listOf("guide_11", "guide_9"),
            body =
                listOf(
                    "1. Add the original Wii disc to Shelf. Open Vault → Wii — Riivolution → " +
                        "Installation. Select the original.",
                    "2. Select Import Riivolution ZIP. Keep the riivolution directory and its " +
                        "game files in the ZIP. Choose the patch options and cartridge name.",
                    "3. Choose Install separate cartridge. Review any skipped operations in View " +
                        "installation report. Try Play modified cartridge. Keep the original " +
                        "available.",
                    "4. For the same disc and unchanged extraction, Retry with extracted files " +
                        "rechecks the previous extraction. For a changed package select the ZIP " +
                        "again. If a Channel led to a black screen, open Installed modifications and " +
                        "use Restart without resume where offered. This preserves in-game saves and " +
                        "manual states.",
                ),
        ),
        HelpArticle(
            id = "guide_11",
            category = HelpCategory.GETTING_STARTED_SHELF,
            title = "Can I move games without moving files?",
            summary = "Arrange Shelf changes the display order.",
            keywords = listOf("Shelf"),
            relatedIds = listOf("guide_12", "guide_10"),
            body =
                listOf(
                    "1. On Shelf choose Manage Shelf → Arrange Shelf. Drag a cartridge before or " +
                        "after another, or onto a section tab.",
                    "2. With a controller use the D-pad and Accept to pick up and place. Back " +
                        "cancels the move. Check the chosen section and any active filter if a game " +
                        "disappears.",
                    "3. For one game's artwork or settings open Cartridge management from its " +
                        "actions. Full Setup exposes more options. GEM discovery and ratings are " +
                        "separate from owning or installing a game.",
                ),
        ),
        HelpArticle(
            id = "guide_12",
            category = HelpCategory.GAMEPLAY_CONTROLLERS,
            title = "How do I adjust one game or resume safely?",
            summary =
                "Check the scope before editing. A resume snapshot can hide imported " +
                    "progress.",
            keywords = listOf("Playing and controllers"),
            relatedIds = listOf("guide_13", "guide_11"),
            body =
                listOf(
                    "On the cartridge page choose Resume if available or Open to launch. Use the " +
                        "game menu for changes to the active game. For broader defaults open Settings" +
                        " → Display or Graphics. SmartVisual offers presentation profiles. A game or " +
                        "console override can take priority. Save inside the game before changing " +
                        "engines. Resume availability varies. After importing progress use Launch " +
                        "Fresh when offered so an older resume snapshot does not hide the imported " +
                        "save.",
                ),
        ),
        HelpArticle(
            id = "guide_13",
            category = HelpCategory.GAMEPLAY_CONTROLLERS,
            title = "Can I use a controller without sticks?",
            summary = "Check player assignment and directional mappings in Controls.",
            keywords = listOf("analogue"),
            relatedIds = listOf("guide_14", "guide_12"),
            body =
                listOf(
                    "1. Connect the controller. Use Vault → Controller Management for saved " +
                        "defaults. For a change to one game open Controls in its game menu and check " +
                        "the active controller, player and scope.",
                    "2. If the game needs analogue movement and the option appears, choose Use " +
                        "D-pad as left stick. For a PSP direction you still need, select Map a " +
                        "button, press and release L2 or R2 and choose the D-pad direction. Only " +
                        "independently detected buttons can have distinct assignments.",
                    "3. Test each direction, diagonals and release. Choose Save mappings. To " +
                        "reverse the preset use Restore D-pad directions and save. Assigning a " +
                        "controller to another player doesn't change who owns the save.",
                ),
        ),
        HelpArticle(
            id = "guide_14",
            category = HelpCategory.SAFESAVE,
            title = "How do I back up or transfer progress?",
            summary = "Back up first. Verify the player, edition, engine and replacement scope.",
            keywords = listOf("Saves and backups missing progress"),
            relatedIds = listOf("guide_15", "guide_13"),
            body =
                listOf(
                    "1. Save inside the game and close it. Confirm the correct player. In " +
                        "SafeSave → Back Up Everything check what's covered and use Choose Backup " +
                        "File. Keep a copy elsewhere.",
                    "2. On a compatible device with the game available, select SafeSave → Restore" +
                        " Backup and open the backup. Check the player, game, version and replacement" +
                        " list. A whole memory card may affect other games.",
                    "3. Select Restore after backup only when the preview matches. For an " +
                        "individual supported save use Import a Save and follow its compatibility " +
                        "preview. Check Unassigned Backups if you can't match it yet.",
                    "4. Verify inside the game before deleting any source. Automatic cloud sync " +
                        "isn't available in the Free build. A save state may depend on the exact " +
                        "engine.",
                ),
        ),
        HelpArticle(
            id = "guide_15",
            category = HelpCategory.SAFESAVE,
            title = "How do I free space?",
            summary = "Check storage totals and protect progress across all players.",
            keywords = listOf("Storage management"),
            relatedIds = listOf("guide_16", "guide_14"),
            body =
                listOf(
                    "Open Vault → Storage Management and wait for current totals. Reconnect " +
                        "missing storage before making changes. Stop if the totals are stale. Keep " +
                        "verified backups and the matching restore source before offloading. Check " +
                        "whether the action affects all players. Cache cleanup can cause rebuilding. " +
                        "Android Clear Storage can erase app data. Removing an edition, hiding a " +
                        "cartridge and clearing cache have different consequences.",
                    "Hiding keeps files. Removing a library entry changes the catalogue. Deleting" +
                        " files can affect everyone. Offload removes managed game data for later " +
                        "reinstallation. Keep the matching source.",
                ),
        ),
        HelpArticle(
            id = "guide_16",
            category = HelpCategory.CUSTOMISATION_STUDIO,
            title = "How do I make it mine?",
            summary = "Preview changes in Customisation Studio before applying them.",
            keywords = listOf("Personalising CARTDECK"),
            relatedIds = listOf("guide_17", "guide_15"),
            body =
                listOf(
                    "Open Shelf → Manage Shelf → Customisation Studio. Try Quick editions or " +
                        "Designer collections. Check Full preview on your Shelf and during play " +
                        "before applying. Use My CARTY for the character and Accessibility to check " +
                        "available adjustments. Manage players in Settings → System & Advanced → " +
                        "Profiles. Ask the manager to review JUNIOR access.",
                ),
        ),
        HelpArticle(
            id = "guide_17",
            category = HelpCategory.TROUBLESHOOTING_SUPPORT,
            title = "Why didn't my game appear?",
            summary = "Check visibility and folder access before repeating an install.",
            keywords = listOf("Troubleshooting expired permission"),
            relatedIds = listOf("guide_18", "guide_16"),
            body =
                listOf(
                    "1. Confirm the active player, shelf, filter and console visibility. Check " +
                        "the folder grant, drive and all disc tracks.",
                    "2. For library files use Refresh library. For an installation check its last" +
                        " stage and receipt. A folder scan doesn't install a Vita port or apply a " +
                        "patch.",
                    "3. If an operation stopped, check the installed list before starting again. " +
                        "Use Retry installation when offered after fixing the reported issue. Don't " +
                        "clear data or overwrite a working save.",
                    "Expired permission? Reconnect the drive and choose the original library " +
                        "folder again. For low space, check Storage Management before retrying. For " +
                        "missing files, restore the full package with the original folder names.",
                ),
        ),
        HelpArticle(
            id = "guide_18",
            category = HelpCategory.TROUBLESHOOTING_SUPPORT,
            title = "How do I get help?",
            summary = "Search offline first. Review a report before sharing it.",
            keywords = listOf("support"),
            relatedIds = listOf("guide_1", "guide_17"),
            body =
                listOf(
                    "Open Settings → System & Advanced → Help Centre. Use Search Help Centre. If " +
                        "still stuck, use CARTDECK Support in the same settings group. Choose Report " +
                        "a game problem or Report an application problem. In CARTPATCH choose Review " +
                        "PSP support report when offered. Include the build, last step, error, type " +
                        "of file and whether you used the folder or archive picker. Review what is " +
                        "shared. Keep private saves and game files on your device.",
                ),
        ),
    )
