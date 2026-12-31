package com.swordfish.lemuroid.app.mobile.feature.help

import java.util.Locale

internal enum class HelpCategory(val title: String) {
    GETTING_STARTED_SHELF("Getting started & Shelf"),
    CONSOLE_MANAGEMENT("Console management"),
    GAMEPLAY_CONTROLLERS("Gameplay & controllers"),
    SAFESAVE("SafeSave"),
    PROFILES_JUNIOR("Profiles & JUNIOR"),
    CUSTOMISATION_STUDIO("Customisation Studio"),
    CARTLINK("CARTLINK"),
    TROUBLESHOOTING_SUPPORT("Troubleshooting & Support"),
}

internal enum class HelpActionTarget(val label: String) {
    OPEN_SHELF("Open Shelf"),
    OPEN_CARTVAULT("Open CARTVAULT"),
    OPEN_VITA_MANAGEMENT("Open PlayStation Vita setup"),
    OPEN_PS3_MANAGEMENT("Open PlayStation 3 setup"),
    OPEN_BIOS("Open BIOS Management"),
    OPEN_DEVICE_FIT("Open DeviceFit"),
    OPEN_DEVICE_SETUP("Open Device Setup"),
    OPEN_SYSTEM_MANAGEMENT("Open System Management"),
    OPEN_CONSOLE_MANAGER("Open Console Manager"),
    OPEN_STORAGE_BROWSER("Open Storage Browser"),
    OPEN_CONTROLLERS("Open Controller settings"),
    OPEN_SMARTVISUAL("Open SmartVisual"),
    OPEN_DISPLAY("Open Display settings"),
    OPEN_SAFESAVE("Open SafeSave"),
    OPEN_PROFILES("Open Profiles"),
    OPEN_CUSTOMISATION_STUDIO("Open Customisation Studio"),
    OPEN_CARTLINK("Open CARTLINK"),
    OPEN_SUPPORT("Report a Problem / Support"),
}

internal data class HelpArticle(
    val id: String,
    val category: HelpCategory,
    val title: String,
    val summary: String,
    val body: List<String>,
    val keywords: List<String> = emptyList(),
    val relatedIds: List<String> = emptyList(),
    val actions: List<HelpActionTarget> = emptyList(),
)

/**
 * Single authoritative application-bundled offline Help Centre article catalogue (FINISH-QA-02H).
 * Shared by Settings -> Help Centre, contextual Help links, and SupportActivity.
 * Every statement reflects verified CARTDECK functionality; no speculative features or unverified
 * compatibility guarantees are included.
 */
internal object HelpCentreCatalog {
    val creatorExample =
        """
        {"schemaVersion":1,"type":"data","id":"pack-practice","name":"Practice","version":"1.0.0",
        "games":["Example Game"],"license":"Original training notes","records":[
        {"id":"first","category":"Training","title":"Opening","body":"Practise the first turn."}]}
        """.trimIndent()

    val panelExample =
        """
        {"schemaVersion":1,"type":"data","id":"pack-rounds","version":"1.0","name":"Rounds",
        "license":"Original notes","games":["Example Game"],"instruments":["dice","stopwatch"],
        "records":[{"id":"round","category":"Play","title":"Roll and time","body":"Roll once per turn.",
        "interactive":{"kind":"panel","id":"turn","tools":[
        {"type":"dice","id":"roll","label":"Roll","sides":6,"count":1,"modifier":0},
        {"type":"stopwatch","id":"time","label":"Time"}]}}]}
        """.trimIndent()

    val creatorPrompt =
        "Return only one UTF-8 JSON object following this example. Replace Example Game with [exact Shelf title]. " +
            "Use only my notes [paste here] and my rights statement [insert]. Use unique lowercase record IDs, " +
            "no extra keys, scripts or invented facts. Keep category/title/body within 32/80/400 characters. " +
            "Keep stable IDs on updates. For a timed dice panel follow this second example instead. " +
            creatorExample + " OR " + panelExample

    val commonSetupTaskIds: List<String> =
        listOf(
            "guide_2",
            "guide_8",
            "adding_cartridges",
            "vita_setup",
            "ps3_setup",
            "firmware_and_fonts",
            "controller_mapping",
            "safesave_backups",
        )

    private val referenceArticles: List<HelpArticle> =
        listOf(
            // ====================================================================
            // 1. Getting started & Shelf (9 articles)
            // ====================================================================
            HelpArticle(
                id = "what_cartdeck_includes",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "What CARTDECK includes",
                summary =
                    "Bundled console engines, Shelf library, SafeSave, Profiles, Customisation Studio and CARTLINK.",
                body =
                    listOf(
                        "CARTDECK bundles supported console emulator engines, your visual cartridge Shelf, " +
                            "SafeSave backup and restore tools, per-player Profiles & JUNIOR Playroom, " +
                            "Customisation Studio, SmartVisual presentation presets, and CARTLINK.",
                        "CARTDECK never bundles commercial games, proprietary Sony/Nintendo/Sega BIOS files, " +
                            "system firmware packages, or decryption licences.",
                    ),
                keywords = listOf("included", "engines", "overview", "getting started"),
                relatedIds = listOf("what_player_supplies", "supported_consoles"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_SETUP, HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "what_player_supplies",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "What the player supplies",
                summary = "Your own legally obtained game media, optional BIOS/firmware files and licences.",
                body =
                    listOf(
                        "Choose your own legally obtained games with the Android file or folder picker. " +
                            "Keep access to the files. For discs with tracks keep the complete set.",
                        "Open CARTVAULT → Consoles and check readiness for the selected engine. Provide " +
                            "required BIOS, firmware, fonts and licences from your own hardware or authorised " +
                            "sources. Requirements differ between engines.",
                    ),
                keywords = listOf("roms", "bios", "firmware", "licences", "legal"),
                relatedIds = listOf("adding_cartridges", "firmware_and_fonts", "legitimate_licences"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT, HelpActionTarget.OPEN_BIOS),
            ),
            HelpArticle(
                id = "adding_cartridges",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Adding cartridges to Shelf",
                summary = "Point CARTDECK at your ROM folder or install console packages in CARTVAULT.",
                body =
                    listOf(
                        "Tap Add on the compact Shelf action bar (or open CARTVAULT → Game Library) to select " +
                            "your local game folder through Android's storage picker.",
                        "CARTDECK scans recognised console formats and creates cartridges with persistent IDs " +
                            "so your saves stay attached across library refreshes.",
                        "PlayStation Vita packages (VPK, ZIP, PKG) are installed directly through CARTVAULT -> " +
                            "PlayStation Vita -> Games.",
                    ),
                keywords = listOf("add", "import", "scan", "folder", "rom"),
                relatedIds = listOf("supported_formats", "games_not_detected", "vita_setup"),
                actions = listOf(HelpActionTarget.OPEN_SHELF, HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "supported_formats",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Supported game formats",
                summary = "Recognised cartridge, disc and package extensions across supported consoles.",
                body =
                    listOf(
                        "Cartridge systems support standard dumps (such as .nes, .sfc/.smc, .gb/.gbc/.gba, " +
                            ".nds, .n64/.z64, .md/.gen, .sms, .gg, .pce) and ZIP and 7z archives where supported.",
                        "Disc systems support CHD, ISO, CUE/BIN, CSO, RVZ/WBFS (GameCube/Wii), GDI/CDI (Dreamcast), " +
                            "and WUA/WUX/RPX (Wii U).",
                        "PlayStation Vita supports VPK, ZIP and PKG installation packages in CARTVAULT. " +
                            "PC, Wine and DOSBox Pure are retired and not supported.",
                    ),
                keywords = listOf("7z", "formats", "extensions", "chd", "iso", "rvz", "vpk", "pkg", "zip"),
                relatedIds = listOf("adding_cartridges", "invalid_files", "supported_consoles"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "shelf_organisation",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Shelf organisation and sections",
                summary = "Arrange cartridges, create named sections, compact gaps and auto-sort.",
                body =
                    listOf(
                        "Choose Manage Shelf → Arrange Shelf. Stay on the same shelf and use the tabs to switch " +
                            "sections. Drag to the left or right half of a cartridge to insert before or after it. " +
                            "Hold near the top or bottom edge to scroll. Drop on a tab to move to that section.",
                        "Tap a cartridge for Show front, Show spine or Move to section. While browsing, " +
                            "long-press a cartridge and choose Flip cartridge. A plus reserves space. " +
                            "A minus removes it. Dropping on a reserved space swaps the two positions.",
                        "With a controller, use the D-pad and Accept to pick up, move and place. Back cancels. " +
                            "The west button flips and the north button opens options. Shoulder buttons change " +
                            "sections. Select Place at end to move into an empty section.",
                        "Use Tools to add a section, sort or close gaps. Edit section changes the name, order " +
                            "and presentation. In Customisation Studio, choose Shelves and select a Shelf. " +
                            "Choose artwork, a pattern, colour or icon. Keep local images available. Choose Apply.",
                        "Face or Spine displays the whole section that way. Mixed restores your individual choices. " +
                            "Flipping one cartridge returns the section to Mixed.",
                        "Undo reverses recent changes. Done returns to browsing. Organising leaves game files, " +
                            "cartridge IDs and saves untouched.",
                    ),
                keywords =
                    listOf(
                        "arrange",
                        "sections",
                        "sort",
                        "gaps",
                        "manage shelf",
                        "banner",
                        "flip",
                        "controller",
                    ),
                relatedIds = listOf("cartridge_management", "shelf_filters", "customisation_levels"),
                actions = listOf(HelpActionTarget.OPEN_SHELF),
            ),
            HelpArticle(
                id = "cartridge_management",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Cartridge management",
                summary = "Inspect cartridge details, change cover artwork, configure CARTLINK or hide/remove.",
                body =
                    listOf(
                        "Long-press or open a cartridge's details to view its console, file path, SafeSave backups, " +
                            "CARTLINK companion assignment, and launch options.",
                        "Hiding a cartridge removes it from the active Shelf without deleting the underlying ROM " +
                            "or save data; you can restore hidden titles from CARTVAULT -> Recovery.",
                    ),
                keywords = listOf("cartridge", "details", "hide", "delete", "rename"),
                relatedIds = listOf("cover_artwork", "shelf_refresh_recovery", "cartlink_manual_assignment"),
                actions = listOf(HelpActionTarget.OPEN_SHELF, HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "cover_artwork",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Cover artwork",
                summary = "Import an image and choose Smart Fit, Cover Fill, Original or Custom Position.",
                body =
                    listOf(
                        "Open a cartridge, choose Setup → Cartridge artwork, then Get artwork where " +
                            "available or Upload / replace image. Keep access to imported images.",
                        "Smart Fit shows the whole cover. Handheld covers use a smooth colour " +
                            "background to avoid repeating logos. Original keeps " +
                            "the whole image on plain glass. Cover Fill crops the edges.",
                        "Choose Custom Position to zoom and move the image. Select Save framing to keep the" +
                            " preview. Reset framing then save to restore Smart Fit. Framing leaves the image " +
                            "and game untouched.",
                    ),
                keywords = listOf("cover", "artwork", "box art", "images", "zoom", "crop"),
                relatedIds = listOf("cartridge_management", "customisation_levels"),
                actions = listOf(HelpActionTarget.OPEN_SHELF),
            ),
            HelpArticle(
                id = "shelf_filters",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Filtering and searching your Shelf",
                summary = "Filter by console, favourites or section using the compact Shelf action bar.",
                body =
                    listOf(
                        "Tap Filter in the compact action bar directly below the Shelf categories to narrow " +
                            "your collection by console, favourites, or play status.",
                        "Use the Search bar in the top chrome to locate titles instantly across every section.",
                    ),
                keywords = listOf("filter", "search", "favourites", "find"),
                relatedIds = listOf("shelf_organisation", "games_not_detected"),
                actions = listOf(HelpActionTarget.OPEN_SHELF),
            ),
            HelpArticle(
                id = "shelf_refresh_recovery",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Library refresh and cartridge recovery",
                summary = "Refresh your Shelf safely and reconnect missing or retired cartridges.",
                body =
                    listOf(
                        "Open Manage Shelf -> Refresh Library to scan for newly added titles without losing " +
                            "your manual section arrangement or saves.",
                        "If storage permissions changed or a folder moved, open Settings -> System & advanced -> " +
                            "Cartridge and save recovery (or CARTVAULT -> Recovery) to reconnect entries safely.",
                    ),
                keywords = listOf("refresh", "rescan", "recovery", "missing", "retired"),
                relatedIds = listOf("games_not_detected", "adding_cartridges", "safesave_recovery"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT, HelpActionTarget.OPEN_STORAGE_BROWSER),
            ),
            // ====================================================================
            // 2. Console management (15 articles)
            // ====================================================================
            HelpArticle(
                id = "supported_consoles",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Supported consoles",
                summary = "Supported handhelds and home consoles, including PlayStation Vita.",
                body =
                    listOf(
                        "CARTDECK supports NES, SNES, GB/GBC, GBA, DS, 3DS, N64, GameCube, Wii, Wii U, " +
                            "Master System, Game Gear, Mega Drive/Genesis, Sega CD, Saturn, Dreamcast, " +
                            "PS1, PSP, PS2, Original Xbox, Xbox 360, PC Engine, Atari, Arcade and more.",
                        "PlayStation Vita (Vita3K) is supported and requires official firmware and fonts.",
                        "PlayStation 3 (ARMSX3 and RPCS3 Libretro) remains Experimental and requires Manager opt-in.",
                        "PC, Wine, DOSBox Pure, CARTMOD and Showcase remain retired.",
                    ),
                keywords = listOf("consoles", "systems", "list", "vita"),
                relatedIds = listOf("devicefit_overview", "vita_setup"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_FIT, HelpActionTarget.OPEN_SYSTEM_MANAGEMENT),
            ),
            HelpArticle(
                id = "devicefit_overview",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "DeviceFit hardware recommendations",
                summary = "Provisional hardware headroom estimates separated from BIOS/firmware readiness.",
                body =
                    listOf(
                        "DeviceFit inspects your device's CPU core count, RAM, Android API level and graphics " +
                            "capabilities to provide conservative suitability tiers per console.",
                        "Missing firmware or BIOS files never lower your device's hardware estimate — software " +
                            "readiness is reported independently.",
                    ),
                keywords = listOf("devicefit", "hardware", "performance", "compatibility"),
                relatedIds = listOf("device_setup_overview", "poor_performance"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_FIT),
            ),
            HelpArticle(
                id = "device_setup_overview",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Device Setup",
                summary = "Review initial configuration without resetting your library or saves.",
                body =
                    listOf(
                        "Device Setup guides you through profile selection, visible consoles, display visuals, " +
                            "controllers, game sources and BIOS/firmware entry points.",
                        "Reopening Device Setup later never wipes your Shelf, saves or custom appearances.",
                    ),
                keywords = listOf("device setup", "onboarding", "wizard"),
                relatedIds = listOf("system_management_overview", "devicefit_overview"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_SETUP),
            ),
            HelpArticle(
                id = "system_management_overview",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "System Management",
                summary = "Control which consoles appear on your Shelf and restore hidden systems.",
                body =
                    listOf(
                        "System Management lets a Manager hide or restore individual consoles from Shelf " +
                            "discovery without deleting ROM files or save data.",
                        "For console storage, firmware and installed titles, use Console Manager or the " +
                            "console's dedicated CARTVAULT page.",
                    ),
                keywords = listOf("system management", "hide console", "restore system"),
                relatedIds = listOf("console_manager_overview", "experimental_access"),
                actions = listOf(HelpActionTarget.OPEN_SYSTEM_MANAGEMENT),
            ),
            HelpArticle(
                id = "bios_management_overview",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "BIOS Management",
                summary = "Check detected classic BIOS files and jump to dedicated PS2, PS3 or Vita setup.",
                body =
                    listOf(
                        "BIOS Management shows detected and missing system files for classic consoles (such as " +
                            "PS1, PS2, Sega CD, Saturn, Dreamcast and DS) and links straight to the File Manager.",
                        "Where do PS1, PS2, or DS BIOS files belong? Use BIOS Management or Storage Browser -> " +
                            "Firmware & BIOS to import them safely into CARTDECK's managed BIOS directory.",
                        "PlayStation Vita and PlayStation 3 each have their own dedicated four-tab console " +
                            "management destination linked from BIOS Management and CARTVAULT.",
                    ),
                keywords = listOf("bios", "system files", "ps1", "ps2", "ds", "firmware"),
                relatedIds = listOf("ps2_setup", "ps3_setup", "vita_setup", "firmware_and_fonts"),
                actions = listOf(HelpActionTarget.OPEN_BIOS, HelpActionTarget.OPEN_STORAGE_BROWSER),
            ),
            HelpArticle(
                id = "console_manager_overview",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Console Manager",
                summary = "Inspect per-console volumes, installed content and storage health in CARTVAULT.",
                body =
                    listOf(
                        "Console Manager inside CARTVAULT tracks managed console volumes, storage utilisation, " +
                            "entitlement status and installed title inventory.",
                        "Use it alongside Storage Browser and SafeSave to inspect disk usage safely.",
                    ),
                keywords = listOf("console manager", "volumes", "storage", "cartvault"),
                relatedIds = listOf("system_management_overview", "storage_requirements"),
                actions = listOf(HelpActionTarget.OPEN_CONSOLE_MANAGER, HelpActionTarget.OPEN_STORAGE_BROWSER),
            ),
            HelpArticle(
                id = "experimental_access",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Experimental consoles and access status",
                summary = "Experimental classification is separate from whether a console is currently enabled.",
                body =
                    listOf(
                        "PlayStation 3 remains Experimental while engine recovery continues.",
                        "Classification ('Experimental') and your current setting ('Enabled' or 'Disabled') are " +
                            "displayed independently. Enabling a console requires Manager verification.",
                    ),
                keywords = listOf("experimental", "enabled", "disabled", "manager"),
                relatedIds = listOf("ps3_setup", "experimental_console_permissions"),
                actions = listOf(HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "ps2_setup",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "PlayStation 2 setup",
                summary = "Configure Quick Play (Play!) or Enhanced Compatibility (ARMSX2) with your PS2 BIOS.",
                body =
                    listOf(
                        "CARTDECK includes both Play! (Quick Play) and ARMSX2 (Enhanced Compatibility) for PS2.",
                        "Enhanced Compatibility requires a legitimate PS2 BIOS dump placed in CARTDECK's managed " +
                            "BIOS directory via BIOS Management -> PlayStation 2 setup.",
                    ),
                keywords = listOf("ps2", "armsx2", "play!", "bios"),
                relatedIds = listOf("bios_management_overview", "storage_requirements"),
                actions = listOf(HelpActionTarget.OPEN_BIOS),
            ),
            HelpArticle(
                id = "ps3_setup",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "PlayStation 3 setup (ARMSX3 & RPCS3 Libretro)",
                summary = "Prepare official PS3UPDAT.PUP independently for ARMSX3 and RPCS3 Libretro.",
                body =
                    listOf(
                        "CARTDECK includes two Experimental PS3 engines: ARMSX3 and RPCS3 Libretro. One official " +
                            "PS3UPDAT.PUP download from PlayStation Support serves both engines.",
                        "Each engine maintains its own installed firmware, virtual users, licences and HDD saves. " +
                            "Open CARTVAULT -> PlayStation 3 -> Setup to prepare either engine directly without " +
                            "needing to launch a commercial game.",
                        "Firmware verification confirms required flash modules (such as liblv2.sprx) only — " +
                            "game compatibility still varies by title.",
                    ),
                keywords = listOf("ps3", "armsx3", "rpcs3", "ps3updat", "firmware"),
                relatedIds = listOf("firmware_and_fonts", "legitimate_licences", "experimental_access"),
                actions = listOf(HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "vita_setup",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "PlayStation Vita setup (Vita3K)",
                summary = "Install and verify required system files inside PlayStation Vita management.",
                body =
                    listOf(
                        "Open CARTVAULT -> PlayStation Vita -> Firmware and Dependencies to finish setup without " +
                            "leaving the Vita destination: check the engine, install missing main firmware " +
                            "(PSVUPDAT.PUP) and system fonts (PSP2UPDAT.PUP), verify readiness, then install a game.",
                        "Both PSVUPDAT.PUP and PSP2UPDAT.PUP must be installed and verified independently before " +
                            "installing Vita games (VPK, ZIP or PKG).",
                    ),
                keywords = listOf("vita", "vita3k", "psvupdat", "psp2updat", "fonts", "setup"),
                relatedIds = listOf("firmware_and_fonts", "vita_storage_lock", "failed_catalogue_refresh"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT),
            ),
            HelpArticle(
                id = "firmware_and_fonts",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "PlayStation firmware and separate Vita font package",
                summary = "Why Vita requires both PSVUPDAT.PUP and PSP2UPDAT.PUP, and how CARTDECK validates them.",
                body =
                    listOf(
                        "PlayStation Support's standard PS Vita update page provides the main system software " +
                            "(PSVUPDAT.PUP) only — it does not include the separate system font package.",
                        "Obtain the official Sony PS Vita font package (PSP2UPDAT.PUP) using the verified " +
                            "Vita3K quickstart guidance linked on the System Fonts card inside Vita Setup.",
                        "PlayStation 3 uses a single official PS3UPDAT.PUP package from PlayStation Support.",
                        "CARTDECK validates the actual SCEUF container header and native readiness mask rather " +
                            "than trusting filenames alone, and never bundles proprietary firmware.",
                    ),
                keywords = listOf("psvupdat", "psp2updat", "ps3updat", "pup", "fonts", "sceuf"),
                relatedIds = listOf("vita_setup", "ps3_setup", "missing_firmware_fonts"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "legitimate_licences",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Legitimate licences (RAP, RIF and BIN)",
                summary = "Importing your own licence files for PlayStation 3 and PlayStation Vita titles.",
                body =
                    listOf(
                        "PlayStation 3 PKG content may require a matching 16-byte .rap licence imported under " +
                            "PlayStation 3 -> Advanced -> Import RAP licence (stored per engine and virtual user).",
                        "PlayStation Vita PKG packages may require a matching .rif or work.bin licence imported " +
                            "under PlayStation Vita -> Games -> Import licence (RIF/BIN).",
                    ),
                keywords = listOf("licence", "license", "rap", "rif", "bin", "pkg"),
                relatedIds = listOf("licence_requirements_troubleshoot", "vita_setup", "ps3_setup"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "installation_and_readiness",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Understanding installation and readiness states",
                summary =
                    "Difference between Selected, Installed, Verification required, Verified and Gameplay observed.",
                body =
                    listOf(
                        "Selecting a file does not mean firmware is installed, and verifying firmware modules " +
                            "does not prove a specific game runs cleanly.",
                        "If no native installation receipt exists yet, CARTDECK marks readiness as unverified " +
                            "and prompts verification without deleting any existing files.",
                    ),
                keywords = listOf("readiness", "receipt", "verified", "unverified", "states"),
                relatedIds = listOf("unverified_installation", "failed_readiness_checks"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "storage_requirements",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Storage requirements and safe cache cleanup",
                summary = "Working space, installed content and what Clean safe cache removes.",
                body =
                    listOf(
                        "Allow space for the download, working copies and installed files. Check the " +
                            "displayed space requirement before installing. Back up saves separately before " +
                            "removing games.",
                        "Clean safe cache removes eligible temporary copies. Do this with games and " +
                            "installation tasks closed. Staged games may need to read the original again.",
                        "Android Clear cache may discard working files. Clear storage or Clear data can " +
                            "remove installed games, profiles and saves. Use CARTVAULT → Storage Management to " +
                            "review specific items.",
                    ),
                keywords =
                    listOf(
                        "storage",
                        "space",
                        "cache",
                        "staging",
                        "clean safe cache",
                        "FAQ",
                        "Riivolution",
                        "installer",
                    ),
                relatedIds = listOf("insufficient_storage", "console_manager_overview"),
                actions = listOf(HelpActionTarget.OPEN_STORAGE_BROWSER),
            ),
            HelpArticle(
                id = "compatibility_limitations",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Compatibility limitations",
                summary = "Why some discs, PS3/Vita titles, or dual-screen TV modes have limits.",
                body =
                    listOf(
                        "Emulation accuracy depends on your device GPU driver, Android version, and the " +
                            "specific title.",
                        "For PlayStation Vita, firmware readiness is a " +
                            "prerequisite for attempting launch, not a guarantee every commercial title works.",
                        "Dual-screen Nintendo DS/3DS games are designed for handheld/tablet orientation rather " +
                            "than single-screen TV fullscreen.",
                    ),
                keywords = listOf("compatibility", "limitations", "experimental", "ds", "tv"),
                relatedIds = listOf("devicefit_overview", "black_screens", "poor_performance"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_FIT, HelpActionTarget.OPEN_SUPPORT),
            ),
            // ====================================================================
            // 3. Gameplay & controllers (13 articles)
            // ====================================================================
            HelpArticle(
                id = "touchscreen_controls",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Touchscreen controls",
                summary = "Adjusting virtual handheld controls, haptic feedback and portrait/landscape layout.",
                body =
                    listOf(
                        "CARTDECK adapts touch layouts per console and orientation. Open Settings -> Controllers " +
                            "or the in-game Menu -> Controls to adjust layout defaults and touch haptics.",
                    ),
                keywords = listOf("touch", "on-screen", "haptics", "virtual"),
                relatedIds = listOf("motionarc_guide", "griparc_guide", "pivotarc_guide"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "external_controllers",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "External Bluetooth and USB controllers",
                summary = "Using Xbox, PlayStation, Switch Pro and generic Android gamepads.",
                body =
                    listOf(
                        "Connect a Bluetooth or USB controller before or during play. Fullscreen gameplay " +
                            "hides touch overlays automatically when a physical controller is active and restores " +
                            "touch controls safely if the last controller disconnects.",
                    ),
                keywords = listOf("bluetooth", "usb", "gamepad", "controller", "xbox", "dualshock"),
                relatedIds = listOf("controller_mapping", "multiplayer_controllers"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "controller_mapping",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Controller mapping",
                summary = "Remap buttons per controller or cartridge, including Select/Back capture.",
                body =
                    listOf(
                        "Use CARTVAULT → Controller Management to search by console and edit a default. " +
                            "Select a saved pad to review it when disconnected. Use Game Menu → Controls for " +
                            "the current cartridge only.",
                        "During active button capture, pressing Select/Back binds that button. Finish or " +
                            "cancel capture before using Back for navigation.",
                    ),
                keywords = listOf("mapping", "remap", "select", "back", "buttons"),
                relatedIds = listOf("external_controllers", "controller_audio_problems"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "multiplayer_controllers",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Multiplayer controllers",
                summary = "Assigning multiple physical controllers, including simultaneous Wii U 2-player support.",
                body =
                    listOf(
                        "Connect each pad and check the player assignments. Start a local multiplayer mode " +
                            "in the game. Wii U supports two players on compatible games. A second pad cannot " +
                            "create a link cable or a separate console.",
                        "If a pad disconnects, leave the other player connected. Reconnect the original " +
                            "pad, check its player number, then test each player separately.",
                    ),
                keywords = listOf("multiplayer", "2 player", "wii u", "ports"),
                relatedIds = listOf("external_controllers", "controller_mapping"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "motionarc_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "MotionARC",
                summary = "Touch-assisted motion, pointer and stick controls for Wii and motion-enabled consoles.",
                body =
                    listOf(
                        "MotionARC provides integrated IR pointer, tilt and gesture inputs for motion consoles " +
                            "without requiring external sensors. Configure MotionARC inside Controller settings.",
                    ),
                keywords = listOf("motionarc", "wii", "pointer", "ir", "motion"),
                relatedIds = listOf("touchscreen_controls", "griparc_guide", "pivotarc_guide"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "griparc_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "GripARC",
                summary = "Ergonomic thumb-arc grip triggers and chord controls for one-handed or compact reach.",
                body =
                    listOf(
                        "GripARC places quick-reach arc buttons along the screen edge so shoulder buttons and " +
                            "chords stay comfortable during touchscreen play. Toggle GripARC in Controller settings.",
                    ),
                keywords = listOf("griparc", "arc", "shoulder", "triggers"),
                relatedIds = listOf("touchscreen_controls", "pivotarc_guide"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "pivotarc_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "PivotARC",
                summary = "Pivoting directional and face-button layout adapting cleanly to your thumb posture.",
                body =
                    listOf(
                        "PivotARC lets you position and angle touch controls ergonomically while preserving " +
                            "all native console inputs and safe screen-edge clearances.",
                    ),
                keywords = listOf("pivotarc", "layout", "ergonomic"),
                relatedIds = listOf("touchscreen_controls", "griparc_guide"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "smartvisual_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "SmartVisual presentation and HD 3D",
                summary = "How to enable HD 3D, Widescreen, shaders or return to Authentic without touching saves.",
                body =
                    listOf(
                        "Open Game Menu → Graphics for supported resolution, filters and widescreen effects. " +
                            "Use Display for screen size and aspect ratio, and Appearance for borders.",
                        "Use Original detail or Enhanced detail where available. Edit console defaults applies " +
                            "to this console and engine. Choose Use console graphics defaults to inherit.",
                        "Screen effects include CRT, LCD, sharp pixels and smoothing on supported engines. " +
                            "Colour correction replaces the active look until switched off.",
                        "Choose Authentic where available to return to the original look. Check individual " +
                            "game overrides too. Graphics changes leave native saves intact.",
                    ),
                keywords = listOf("smartvisual", "hd 3d", "widescreen", "authentic", "shaders", "crt"),
                relatedIds = listOf("display_settings_guide", "poor_performance"),
                actions = listOf(HelpActionTarget.OPEN_SMARTVISUAL),
            ),
            HelpArticle(
                id = "display_settings_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Display settings",
                summary = "Configure aspect ratio, fullscreen presentation and handheld shell framing.",
                body =
                    listOf(
                        "In Game Menu → Display choose how much room the game uses and how its screens are " +
                            "arranged. Fullscreen fits within the available space. Bars can be normal when the " +
                            "picture and screen have different shapes.",
                        "Use Appearance for borders and Graphics for rendering detail. Choose Auto to " +
                            "follow a supported game’s picture shape. Forced ratios change the frame and can " +
                            "stretch content.",
                    ),
                keywords = listOf("display", "aspect", "fullscreen", "widescreen", "shell"),
                relatedIds = listOf("gamecube_picture", "smartvisual_guide", "customisation_levels"),
                actions = listOf(HelpActionTarget.OPEN_DISPLAY),
            ),
            HelpArticle(
                id = "audio_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Audio and startup sound",
                summary = "Adjust startup intro volume and in-game audio continuity.",
                body =
                    listOf(
                        "Adjust the startup sound in Settings. For gameplay, open Audio where available. " +
                            "Check Android media volume, output device and the game’s volume before changing " +
                            "performance settings.",
                        "If sound breaks up, compare the same scene on speakers and headphones at normal " +
                            "game speed. Try native resolution and include the route and scene when reporting " +
                            "recurring distortion.",
                    ),
                keywords = listOf("audio", "sound", "volume", "mute", "startup"),
                relatedIds = listOf("controller_audio_problems", "cartlink_return_gameplay"),
                actions = listOf(HelpActionTarget.OPEN_DISPLAY),
            ),
            HelpArticle(
                id = "fast_forward_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Fast-forward",
                summary = "Speed up supported classic engines from the in-game menu or mapped shortcut.",
                body =
                    listOf(
                        "Supported Libretro consoles allow toggling fast-forward from the in-game menu or a " +
                            "mapped controller shortcut. High-demand 3D engines may limit fast-forward headroom.",
                    ),
                keywords = listOf("fast forward", "speed", "turbo"),
                relatedIds = listOf("controller_mapping", "poor_performance"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "restart_game_guide",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Universal Restart Game",
                summary =
                    "Cleanly reboot the active cartridge while keeping persistent saves and bypassing stale " +
                        "auto-resume.",
                body =
                    listOf(
                        "Choose Restart Game from the Game Menu on any supported engine to reboot fresh without " +
                            "reloading an older automatic resume snapshot.",
                        "Your battery/memory-card saves, active player profile, controller mappings and " +
                            "SmartVisual settings remain intact.",
                    ),
                keywords = listOf("restart", "reset", "reboot", "fresh"),
                relatedIds = listOf("saves_vs_states", "returning_to_shelf"),
                actions = listOf(HelpActionTarget.OPEN_SHELF),
            ),
            HelpArticle(
                id = "returning_to_shelf",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Returning to Shelf safely",
                summary = "Always exit via Game Menu -> Return to Shelf so saves flush cleanly.",
                body =
                    listOf(
                        "Open the Game Menu and tap Return to Shelf to flush in-game battery saves and " +
                            "release native engine locks cleanly before switching games.",
                    ),
                keywords = listOf("exit", "quit", "return to shelf", "close game"),
                relatedIds = listOf("restart_game_guide", "vita_storage_lock"),
                actions = listOf(HelpActionTarget.OPEN_SHELF),
            ),
            // ====================================================================
            // 4. SafeSave (7 articles)
            // ====================================================================
            HelpArticle(
                id = "saves_vs_states",
                category = HelpCategory.SAFESAVE,
                title = "Save files versus save states",
                summary = "Why imported battery saves (.sav/.srm) need a fresh boot when an auto-resume state exists.",
                body =
                    listOf(
                        "In-game battery saves and memory cards are portable game data; save states are " +
                            "engine-version snapshots.",
                        "Why didn't my imported GBA or console .sav appear on resume? Normal Resume reloads " +
                            "your previous automatic save state instead of reading the imported battery save. " +
                            "Use Launch Fresh or Restart Game once to boot directly from the imported save.",
                    ),
                keywords = listOf("save", "sav", "srm", "save state", "resume", "launch fresh"),
                relatedIds = listOf("safesave_backups", "restart_game_guide"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "safesave_backups",
                category = HelpCategory.SAFESAVE,
                title = "Automatic and manual SafeSave backups",
                summary = "Protect your progress with verified .cartsave archives and rollback protection.",
                body =
                    listOf(
                        "Open SafeSave from the bottom dock to inspect every cartridge's save inventory, " +
                            "create manual backups, or export .cartsave archives.",
                        "SafeSave automatically backs up existing progress before every replacement so you " +
                            "can always undo an import byte-for-byte.",
                    ),
                keywords = listOf("safesave", "backup", "cartsave", "rollback"),
                relatedIds = listOf("safesave_export_restore", "safesave_protect_progress"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "safesave_export_restore",
                category = HelpCategory.SAFESAVE,
                title = "Exporting and restoring saves",
                summary = "Move verified .cartsave or raw battery saves safely with checksum validation.",
                body =
                    listOf(
                        "Select a cartridge or player in SafeSave to export a verified archive or import an " +
                            "existing save file. CARTDECK validates format compatibility and checksums before " +
                            "replacing active save data.",
                    ),
                keywords = listOf("export", "import", "restore", "checksum"),
                relatedIds = listOf("safesave_transfers", "safesave_unassigned"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "safesave_transfers",
                category = HelpCategory.SAFESAVE,
                title = "Compatible save transfers between revisions",
                summary = "Explicitly assign a compatible save to a different cartridge revision or identity.",
                body =
                    listOf(
                        "SafeSave lets you inspect an unassigned backup and explicitly select a compatible " +
                            "target cartridge on the same console system.",
                        "CARTDECK validates format and size compatibility and backs up the destination's " +
                            "existing save before transferring.",
                    ),
                keywords = listOf("transfer", "revision", "compatible", "assign"),
                relatedIds = listOf("safesave_unassigned", "safesave_protect_progress"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "safesave_unassigned",
                category = HelpCategory.SAFESAVE,
                title = "Unassigned backups",
                summary = "Inspect, keep unassigned, assign or delete backups whose original cartridge is absent.",
                body =
                    listOf(
                        "If a backup's original cartridge is not currently on Shelf, SafeSave lists it under " +
                            "Unassigned Backups with its system, format and size metadata.",
                        "You can assign it to a compatible target cartridge, keep it unassigned, or delete it.",
                    ),
                keywords = listOf("unassigned", "orphan", "backup library"),
                relatedIds = listOf("safesave_transfers", "safesave_recovery"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "safesave_shared_isolated",
                category = HelpCategory.SAFESAVE,
                title = "Shared and isolated saves",
                summary = "How per-player save isolation works and when engines fall back to shared saves.",
                body =
                    listOf(
                        "Owner keeps original legacy saves intact. Standard and JUNIOR profiles receive " +
                            "isolated per-player save directories on supported consoles.",
                        "Where a native engine does not support per-player save isolation, CARTDECK clearly " +
                            "indicates shared-save fallback rather than silently overwriting progress.",
                    ),
                keywords = listOf("isolated", "shared", "profile saves", "fallback"),
                relatedIds = listOf("profiles_shared_isolated", "safesave_protect_progress"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE, HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "safesave_protect_progress",
                category = HelpCategory.SAFESAVE,
                title = "Protecting existing progress",
                summary = "Automatic rollback copies before any save replacement or destructive action.",
                body =
                    listOf(
                        "How do I undo a save import or recover older progress? Open SafeSave -> Backup library " +
                            "or expand Technical details & rollback on the import receipt to restore your " +
                            "previous save byte-for-byte.",
                    ),
                keywords = listOf("undo", "rollback", "protect", "overwrite"),
                relatedIds = listOf("safesave_backups", "safesave_recovery"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            // ====================================================================
            // 5. Profiles & JUNIOR (7 articles)
            // ====================================================================
            HelpArticle(
                id = "profiles_creation",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Creating player profiles",
                summary = "Add Owner/Manager, Standard Player, or JUNIOR profiles with custom CARTY identities.",
                body =
                    listOf(
                        "Open Settings -> System & advanced -> Profiles (or tap the player avatar in the top " +
                            "bar) to add Standard or JUNIOR profiles, each with their own CARTY avatar, banner " +
                            "and personal Shelf appearance.",
                    ),
                keywords = listOf("profile", "create", "add player", "avatar"),
                relatedIds = listOf("profiles_switching", "studio_carty"),
                actions = listOf(HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "profiles_switching",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Switching players",
                summary = "Switch active profiles to load that player's saves, appearance and permissions.",
                body =
                    listOf(
                        "Tap the active player badge in the Shelf top bar to switch profiles. Switching " +
                            "immediately applies that player's appearance, CARTY avatar, and save scope.",
                        "Leaving JUNIOR Playroom always requires fresh Parent / Manager verification.",
                    ),
                keywords = listOf("switch", "active player", "junior exit"),
                relatedIds = listOf("profiles_permissions", "profiles_junior_controls"),
                actions = listOf(HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "profiles_permissions",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Owner and Manager permissions",
                summary = "Which system changes require Manager verification.",
                body =
                    listOf(
                        "Manager verification protects ROM library folder changes, Experimental console access, " +
                            "BIOS/firmware installation, profile management, and JUNIOR companion approval.",
                    ),
                keywords = listOf("owner", "manager", "pin", "authorisation", "permissions"),
                relatedIds = listOf("experimental_console_permissions", "profiles_junior_controls"),
                actions = listOf(HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "profiles_junior_controls",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "JUNIOR Playroom controls",
                summary = "Parent-curated game allowlist, visual-first navigation and Manager-locked exit.",
                body =
                    listOf(
                        "JUNIOR Playroom shows only Manager-approved cartridges in a large, single-cartridge " +
                            "visual browser navigable by touch swipe or controller.",
                        "System settings, destructive actions and external browsers stay blocked for JUNIOR.",
                    ),
                keywords = listOf("junior", "playroom", "child", "allowlist", "parent"),
                relatedIds = listOf("profiles_companion_permissions", "profiles_switching"),
                actions = listOf(HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "profiles_shared_isolated",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Shared and isolated player progress",
                summary = "How Profiles and JUNIOR keep game saves separate across supported consoles.",
                body =
                    listOf(
                        "How do Profiles and JUNIOR Playroom keep saves separate? Owner retains original saves " +
                            "untouched while Standard and JUNIOR profiles use isolated save directories on " +
                            "supported consoles, with explicit shared-save notices where native engines cannot " +
                            "isolate.",
                    ),
                keywords = listOf("progress", "separate saves", "junior saves"),
                relatedIds = listOf("safesave_shared_isolated", "profiles_creation"),
                actions = listOf(HelpActionTarget.OPEN_PROFILES, HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "experimental_console_permissions",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Experimental console permissions",
                summary = "Manager opt-in required to enable PlayStation 3.",
                body =
                    listOf(
                        "Only a verified Manager can enable or disable Experimental PlayStation 3 access " +
                            "or install official firmware packages for PS3.",
                    ),
                keywords = listOf("experimental", "permissions", "ps3", "manager"),
                relatedIds = listOf("experimental_access", "profiles_permissions"),
                actions = listOf(HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "profiles_companion_permissions",
                category = HelpCategory.PROFILES_JUNIOR,
                title = "Companion permissions for JUNIOR",
                summary = "Manager-controlled embedded-only CARTLINK approval for JUNIOR profiles.",
                body =
                    listOf(
                        "CARTLINK companions are off by default for JUNIOR profiles. A Manager can opt in " +
                            "under CARTLINK management; when enabled, JUNIOR remains strictly embedded-only " +
                            "with no external browser escape.",
                    ),
                keywords = listOf("junior", "cartlink", "companion", "embedded"),
                relatedIds = listOf("cartlink_security", "profiles_junior_controls"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            // ====================================================================
            // 6. Customisation Studio (10 articles)
            // ====================================================================
            HelpArticle(
                id = "customisation_levels",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Quick, Designer and Creator editing levels",
                summary = "Three ways to personalise CARTDECK's hardware, cartridges and app surfaces.",
                body =
                    listOf(
                        "Open Customisation Studio from Manage Shelf -> Customisation Studio or Settings -> " +
                            "Customisation.",
                        "Quick offers 12 factory editions. Search Designer collections by name. " +
                            "In Creator, mix handheld, cartridge, Shelf and application presets with individual " +
                            "materials, patterns and engravings. Choose lighting separately to turn it on.",
                    ),
                keywords = listOf("studio", "quick", "designer", "creator", "thunder", "cobalt"),
                relatedIds = listOf("studio_designs", "studio_full_preview", "studio_apply_cancel"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_designs",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Factory and personal designs",
                summary = "Save, duplicate, rename, edit, apply and delete named personal appearances.",
                body =
                    listOf(
                        "Each player can save multiple named personal designs in My Designs, duplicate a " +
                            "factory or Designer starting point, rename it, or reset back to defaults.",
                        "Use Export Design to save a .cartdeckdesign file. Import Design previews the " +
                            "package and saves a new design. Apply it when ready.",
                    ),
                keywords = listOf("my designs", "personal", "duplicate", "rename", "delete"),
                relatedIds = listOf("customisation_levels", "studio_apply_cancel"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_full_preview",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Full Preview (Shelf, Handheld & Application)",
                summary =
                    "Preview your live draft across Shelf, authentic handheld hardware, and app screens in " +
                        "Portrait or Landscape.",
                body =
                    listOf(
                        "Full Preview separates surface selection (Shelf, Handheld, Application) from " +
                            "orientation (Portrait, Landscape) and renders actual CARTDECK gameplay housing " +
                            "and cartridge components while preserving all unapplied draft edits. Choose a " +
                            "tab above Full preview. Back or Cancel returns to your draft. Use Apply in the " +
                            "editor to save.",
                    ),
                keywords = listOf("full preview", "portrait", "landscape", "handheld preview"),
                relatedIds = listOf("studio_apply_cancel", "customisation_levels"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_apply_cancel",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Selecting, applying and cancelling appearances",
                summary = "Selecting previews in your draft; Apply saves without closing Studio.",
                body =
                    listOf(
                        "Selecting a factory edition or Designer collection updates your live draft without " +
                            "closing Customisation Studio.",
                        "Tap Apply to save changes for the active player while remaining inside Studio so you " +
                            "can keep refining. Tap Cancel to discard unapplied edits back to the last applied " +
                            "baseline, or Close to exit Studio.",
                    ),
                keywords = listOf("apply", "cancel", "close", "draft", "baseline"),
                relatedIds = listOf("studio_full_preview", "studio_designs"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_cancel_reset",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Cancelling changes and resetting",
                summary = "Safely discard unapplied drafts or reset to the default CARTDECK appearance.",
                body =
                    listOf(
                        "Cancelling restores your last applied appearance without affecting other players' " +
                            "saved profiles or personal designs. Reset restores the Original factory appearance.",
                    ),
                keywords = listOf("cancel", "discard", "reset", "original"),
                relatedIds = listOf("studio_apply_cancel", "studio_accessibility"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_carty",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "CARTY character customisation",
                summary = "Build a personal CARTY avatar from bodies, expressions, colourways, accessories and decals.",
                body =
                    listOf(
                        "Customise your CARTY identity inside Customisation Studio or Profiles using curated " +
                            "Standard and JUNIOR presets, randomisation, or independent component layers.",
                    ),
                keywords = listOf("carty", "avatar", "presets", "accessories", "decals"),
                relatedIds = listOf("studio_banners", "profiles_creation"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO, HelpActionTarget.OPEN_PROFILES),
            ),
            HelpArticle(
                id = "studio_banners",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Player banners",
                summary = "Pair your CARTY avatar with a coordinated profile banner.",
                body =
                    listOf(
                        "Choose a player banner inside Customisation Studio to personalise your Profile card " +
                            "and header identity.",
                    ),
                keywords = listOf("banner", "player banner", "profile card"),
                relatedIds = listOf("studio_carty", "profiles_creation"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_materials",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Materials, patterns and engravings",
                summary = "Fine-tune shell finishes and engraved details in Creator mode.",
                body =
                    listOf(
                        "Creator mode lets you combine matte, satin, metallic or translucent finishes with " +
                            "approved surface patterns and engravings while maintaining readable label contrast.",
                    ),
                keywords = listOf("materials", "finish", "patterns", "engravings"),
                relatedIds = listOf("studio_lighting", "customisation_levels"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_lighting",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Lighting",
                summary = "Adjust subtle ambient lighting direction and intensity across hardware previews.",
                body =
                    listOf(
                        "Lighting controls adjust highlight intensity on cartridges and handheld shells without " +
                            "reducing title or console badge contrast.",
                    ),
                keywords = listOf("lighting", "highlights", "ambient"),
                relatedIds = listOf("studio_materials", "studio_accessibility"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            HelpArticle(
                id = "studio_accessibility",
                category = HelpCategory.CUSTOMISATION_STUDIO,
                title = "Appearance accessibility overrides",
                summary = "High contrast and reduced motion overrides preserved independently of theme choice.",
                body =
                    listOf(
                        "Enable High Contrast or Reduced Motion under Studio -> Accessibility to enforce " +
                            "strong borders, legible surfaces and static progress indicators across all editions.",
                    ),
                keywords = listOf("accessibility", "high contrast", "reduced motion", "font scale"),
                relatedIds = listOf("customisation_levels", "studio_cancel_reset"),
                actions = listOf(HelpActionTarget.OPEN_CUSTOMISATION_STUDIO),
            ),
            // ====================================================================
            // 7. CARTLINK (12 articles)
            // ====================================================================
            HelpArticle(
                id = "cartlink_creator",
                category = HelpCategory.CARTLINK,
                title = "Create a CARTLINK companion or write JSON",
                summary = "Start with a template in Creator or copy a data pack below into a UTF-8 .json file.",
                body =
                    listOf(
                        "Creator makes offline data packs. Combine guides, combos, checklists, progress cards, " +
                            "calculators and instrument dashboards. Use a template for interactive fields and export " +
                            "its JSON to see the tools and declarations. Web manifests use a separate importer. " +
                            "Built-in companions are managed by CARTDECK.",
                        "Use schemaVersion 1 and type data. Start the ID with pack- followed by 2–48 lowercase " +
                            "letters, digits or hyphens, starting with a letter or digit. Keep the ID for updates. " +
                            "Give a name (64 characters), version (32) and source or licence (160).",
                        "List 1–100 exact game titles (100 characters each) in games. Use the title on your Shelf, " +
                            "including the edition. After approval, open the installed companion and assign the " +
                            "cartridge if unsure. The pack ID identifies the guide.",
                        "Use 1–5,000 records within 2 MiB. Each needs a unique id (1–100 lowercase letters, digits " +
                            "or hyphens), category (32), title (80) and body (400). Optional attributes hold up to " +
                            "eight k/v pairs (36/96). Use plain text. Remove Markdown fences, comments and extra keys.",
                        "Optional description (240), record gameId and editionId (100 each) are text. Use games for " +
                            "title matching. Assign identical titles manually. Keep release " +
                            "metadata from an SDK export intact or omit it for a new local pack.",
                        "For a dashboard use interactive kind panel, a stable id and 1–8 tools. List exactly their " +
                            "distinct types in instruments. Use id (1–64 lowercase letters, digits or hyphens) " +
                            "and label (40). Optional scope cartridge, reset initial or confirm, collapsed boolean, " +
                            "revision 1–9999, shortLabel (18), icon time/health/score/goal, group A/B/C, compact " +
                            "read/actions and presentation micro/mini/expanded control display and state.",
                        "Stopwatch, lap and notes need no settings. countdown uses presets in seconds. split, sector " +
                            "and checklist use points. Counters and gauges use min, max, initial, step " +
                            "and optional down, unit and target. score and turn take players. status uses turns and " +
                            "targetName. dice uses count, sides and modifier. calculator uses operation and unit. " +
                            "Use Creator to export a working template with valid values for each type.",
                        "Save plain UTF-8 as a .json file. Offline data cannot run code, read ROMs or fetch content. " +
                            "Approve only the instruments you expect. For updates retain pack, card and tool IDs, " +
                            "change version and keep operating settings compatible to preserve progress.",
                        "For counter, health, resource and score keep min below max within ±1,000,000. " +
                            "Keep initial and target inside that range. step and down are 1–1,000,000. Use 1–6 " +
                            "presets (1–86,400 seconds), 1–16 points (64 each), 2–4 players (24). For status " +
                            "use 1–9,999 turns and a targetName up to 32 characters. For dice use 1–20 dice with " +
                            "2–1,000 sides and modifier within ±10,000. Calculator operations are add, subtract, " +
                            "multiply, divide or percent. A unit is up to 16 characters.",
                        "Alternative interactive kinds use id and kind without tools. combo has steps (input and " +
                            "optional note), checklist has entries (id and label), map has region and markers " +
                            "(id, label, x and y from 0 to 1), progress has label, target and initial. calculator " +
                            "takes operation, left and right labels, initialLeft and initialRight. comparison uses " +
                            "values with label and value. Keep interactive data within 3,000 UTF-8 bytes.",
                        "Preview each card, then validate. For your own file use CARTLINK → Import companion and " +
                            "choose offline JSON. Check errors, duplicate IDs, title spelling and requested " +
                            "instruments before approval. Review any AI output and keep the original before replacing.",
                    ),
                keywords = listOf("creator", "companion", "JSON", "AI prompt", "template", "validation"),
                relatedIds = listOf("cartlink_manual_assignment", "cartlink_security"),
            ),
            HelpArticle(
                id = "cartlink_discovery",
                category = HelpCategory.CARTLINK,
                title = "Universal CARTLINK companion discovery",
                summary = "Opt in to approved companions on any cartridge regardless of filename or metadata.",
                body =
                    listOf(
                        "CARTLINK is available from one unified entry in the Game Menu and cartridge details " +
                            "for any cartridge (subject to profile permissions) — even renamed ROMs or titles with " +
                            "incomplete metadata.",
                        "Newly added cartridges start with no active companion. Automatic matching suggests " +
                            "relevant companions without turning them on until you choose to assign one.",
                    ),
                keywords = listOf("cartlink", "companion", "discovery", "opt in", "renamed"),
                relatedIds = listOf("cartlink_manual_assignment", "cartlink_shortcut", "cartlink_pokedeck"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_manual_assignment",
                category = HelpCategory.CARTLINK,
                title = "Manual cartridge association",
                summary = "Assign, configure or remove a companion per player and cartridge.",
                body =
                    listOf(
                        "Open CARTLINK from the Game Menu or cartridge details to assign an approved companion " +
                            "(such as PokeDesk) to any cartridge, or remove an assignment to hide the shortcut.",
                        "Preferences are saved per player, cartridge and companion ID.",
                    ),
                keywords = listOf("assign", "manual", "cartridge", "remove", "opt in"),
                relatedIds = listOf("cartlink_discovery", "cartlink_configuration"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_recommendations",
                category = HelpCategory.CARTLINK,
                title = "Compatibility recommendations",
                summary = "How CARTLINK suggests companions without auto-activating them.",
                body =
                    listOf(
                        "When a cartridge matches a registered companion (for example a Pokémon title for " +
                            "PokeDesk), CARTLINK marks it as Recommended without activating it automatically.",
                        "Unrelated cartridges never show PokeDesk or the gameplay shortcut unless you assign it.",
                    ),
                keywords = listOf("recommended", "matching", "opt in", "suggestions"),
                relatedIds = listOf("cartlink_discovery", "cartlink_manual_assignment"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_shortcut",
                category = HelpCategory.CARTLINK,
                title = "Gameplay CARTLINK shortcut",
                summary = "Opt-in interlocking-CART button shown during gameplay once a companion is assigned.",
                body =
                    listOf(
                        "Once you assign a companion to a cartridge, the compact CARTLINK button appears in a " +
                            "safe screen-edge position across Portrait, Landscape, MotionARC, GripARC, PivotARC " +
                            "and external controller play without blocking gameplay.",
                        "Removing the assignment removes the shortcut, or you can toggle shortcut visibility " +
                            "inside CARTLINK Settings in the Game Menu.",
                    ),
                keywords = listOf("shortcut", "icon", "gameplay", "hide", "show"),
                relatedIds = listOf("cartlink_panel_fullscreen", "cartlink_discovery"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_pokedeck",
                category = HelpCategory.CARTLINK,
                title = "PokeDesk companion",
                summary =
                    "First registered CARTLINK companion for type charts, base stats, movesets and evolutions.",
                body =
                    listOf(
                        "PokeDesk is CARTDECK's first companion. Search Pokémon, inspect type advantages, " +
                            "base stats, abilities, evolutions and moves, then pin a structured native reference " +
                            "card to stay visible while you play.",
                        "PokeDesk remains an independent free web application outside CARTDECK.",
                    ),
                keywords = listOf("pokedeck", "pokemon", "pokedex", "companion", "stats", "moves"),
                relatedIds = listOf("cartlink_configuration", "cartlink_pinned"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_configuration",
                category = HelpCategory.CARTLINK,
                title = "Companion configuration (Generation & ruleset)",
                summary = "Override detected generation or ruleset manually per cartridge.",
                body =
                    listOf(
                        "Inside CARTLINK Settings, choose Auto or Gen 1–9 and Standard, Modern or Classic " +
                            "rulesets for any cartridge — ideal for custom builds or renamed games.",
                    ),
                keywords = listOf("generation", "ruleset", "config", "override"),
                relatedIds = listOf("cartlink_pokedeck", "cartlink_manual_assignment"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_panel_fullscreen",
                category = HelpCategory.CARTLINK,
                title = "Panel and full-screen companion modes",
                summary =
                    "Pause gameplay cleanly while browsing and switch Panel <-> Full screen without losing state.",
                body =
                    listOf(
                        "Opening CARTLINK pauses emulation, releases held controller inputs, and opens the " +
                            "interactive companion over your session.",
                        "Tap Full screen to expand and Panel to shrink back without reloading the companion or " +
                            "losing your search and navigation state.",
                    ),
                keywords = listOf("panel", "full screen", "expand", "pause"),
                relatedIds = listOf("cartlink_return_gameplay", "cartlink_pinned"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_pinned",
                category = HelpCategory.CARTLINK,
                title = "Pinned native reference cards",
                summary = "Compact information-first floating cards with collapsible controls during gameplay.",
                body =
                    listOf(
                        "Pinned references render natively so no live browser runs over gameplay. Cards keep " +
                            "management tools collapsed by default so type match-ups, stats and moves stay clear.",
                        "Tap Tools to dock, resize, adjust opacity, lock, hide or unpin. Locking hides editing " +
                            "controls so accidental taps do not interrupt play.",
                    ),
                keywords = listOf("pinned", "pin", "overlay", "opacity", "lock", "native card"),
                relatedIds = listOf("cartlink_docked", "cartlink_panel_fullscreen"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_docked",
                category = HelpCategory.CARTLINK,
                title = "Docked reference mode",
                summary = "Hardware-integrated secondary companion display alongside active gameplay.",
                body =
                    listOf(
                        "Tap Tools -> Dock on a pinned reference when screen space permits to mount it in a " +
                            "dedicated display styled to match your active CARTDECK handheld chassis and bezel.",
                        "Game aspect ratio is preserved, and tapping Float restores your full gameplay layout.",
                    ),
                keywords = listOf("docked", "dock", "float", "side panel", "chassis"),
                relatedIds = listOf("cartlink_pinned", "cartlink_return_gameplay"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_return_gameplay",
                category = HelpCategory.CARTLINK,
                title = "Returning to gameplay from CARTLINK",
                summary = "Close CARTLINK to resume the exact same emulator session without restarting.",
                body =
                    listOf(
                        "Tap Close and resume to return immediately to your paused game session with " +
                            "controller input and audio restored cleanly.",
                    ),
                keywords = listOf("resume", "close", "continuity", "audio"),
                relatedIds = listOf("cartlink_panel_fullscreen", "audio_guide"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_security",
                category = HelpCategory.CARTLINK,
                title = "CARTLINK security and permissions",
                summary = "Trusted origins, session nonces, bounded payloads and zero ROM/save access.",
                body =
                    listOf(
                        "CARTLINK allows only registered first-party trusted origins, validates per-session " +
                            "nonces, protocol version and payload size limits, and never exposes ROM contents, " +
                            "emulator memory, save files or arbitrary JavaScript bridges.",
                    ),
                keywords = listOf("security", "trusted origin", "privacy", "junior"),
                relatedIds = listOf("profiles_companion_permissions", "cartlink_connection_offline"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "cartlink_connection_offline",
                category = HelpCategory.CARTLINK,
                title = "CARTLINK connection and offline limitations",
                summary = "What works offline and how to retry when a companion cannot connect.",
                body =
                    listOf(
                        "Interactive web companions (such as PokeDesk) require network access to load fresh " +
                            "pages. Previously pinned native reference cards remain readable during your session " +
                            "even if connectivity drops, and the panel provides an explicit Retry action.",
                    ),
                keywords = listOf("offline", "connection", "retry", "network"),
                relatedIds = listOf("cartlink_connection_troubleshoot", "cartlink_security"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            // ====================================================================
            // 8. Troubleshooting & Support (18 articles)
            // ====================================================================
            HelpArticle(
                id = "games_not_detected",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Games not detected on Shelf",
                summary =
                    "Check folder permissions, file extensions, System Management exclusions and Refresh Library.",
                body =
                    listOf(
                        "1. Confirm your game file uses a supported format and is unzipped where required.",
                        "2. Check Settings -> System & advanced -> System Management to ensure the console is " +
                            "not hidden.",
                        "3. Run Manage Shelf -> Refresh Library or re-select your folder in CARTVAULT → Game Library.",
                    ),
                keywords = listOf("missing games", "not detected", "scan", "empty shelf"),
                relatedIds = listOf("supported_formats", "system_management_overview", "shelf_refresh_recovery"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT, HelpActionTarget.OPEN_SYSTEM_MANAGEMENT),
            ),
            HelpArticle(
                id = "invalid_files",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Invalid or rejected files",
                summary = "Why CARTDECK rejects corrupted archives, wrong headers or truncated PUP/PKG files.",
                body =
                    listOf(
                        "CARTDECK inspects file headers (such as SCEUF for PlayStation PUP firmware, PKG magic " +
                            "bytes, and ZIP headers) before staging so damaged or renamed files cannot corrupt " +
                            "storage.",
                        "Re-download the official firmware or re-dump your game media and try again.",
                    ),
                keywords = listOf("invalid", "corrupt", "sceuf", "header", "rejected"),
                relatedIds = listOf("firmware_and_fonts", "supported_formats"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "missing_firmware_fonts",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Missing firmware or fonts",
                summary = "Install PSVUPDAT.PUP and PSP2UPDAT.PUP for Vita, or PS3UPDAT.PUP for PS3.",
                body =
                    listOf(
                        "PlayStation Vita requires BOTH main system firmware (PSVUPDAT.PUP) and the separate " +
                            "system font package (PSP2UPDAT.PUP) installed inside PlayStation Vita -> Setup.",
                        "PlayStation 3 requires official PS3UPDAT.PUP prepared inside PlayStation 3 -> Setup " +
                            "for ARMSX3 and/or RPCS3 Libretro.",
                    ),
                keywords = listOf("missing firmware", "missing fonts", "psvupdat", "psp2updat", "ps3updat"),
                relatedIds = listOf("firmware_and_fonts", "vita_setup", "ps3_setup"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "unverified_installation",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Installation not confirmed",
                summary = "What 'Installation not confirmed' means and how to check setup without wiping files.",
                body =
                    listOf(
                        "Installation not confirmed means CARTDECK has not yet observed a completed setup " +
                            "check on this device — it does not prove your firmware is missing or damaged.",
                        "Run Verify firmware & fonts in Vita Setup (or Prepare firmware in PS3 Setup). CARTDECK " +
                            "never deletes existing files just because installation has not been confirmed yet.",
                    ),
                keywords = listOf("receipt", "unverified", "not confirmed", "not verified", "verification"),
                relatedIds = listOf("installation_and_readiness", "vita_storage_lock"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "failed_readiness_checks",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Failed readiness checks",
                summary = "Distinguishing a stopped check from genuinely missing system files.",
                body =
                    listOf(
                        "If a setup check stops early (for example because storage was busy or an emulator " +
                            "could not load), open View technical details to inspect the exact stage.",
                        "Retry after closing any active game or SafeSave backup, or share diagnostics via " +
                            "Report a Problem.",
                    ),
                keywords = listOf("readiness failed", "check failed", "stage", "storage_lock"),
                relatedIds = listOf("vita_storage_lock", "engine_unavailability"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_SUPPORT),
            ),
            HelpArticle(
                id = "failed_installation",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Failed firmware or game installation",
                summary = "Your existing games, saves and source files are kept when an install stops.",
                body =
                    listOf(
                        "When a Vita or PS3 installation stops, CARTDECK keeps existing games, saves, " +
                            "licences and your original source file.",
                        "Check available free storage, confirm you selected the right file, and inspect View " +
                            "technical details before retrying.",
                    ),
                keywords = listOf("install failed", "installation stopped", "error"),
                relatedIds = listOf("insufficient_storage", "invalid_files", "vita_storage_lock"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_SUPPORT),
            ),
            HelpArticle(
                id = "vita_storage_lock",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Storage unavailable during Vita setup",
                summary = "What 'Vita storage could not be accessed' means and safe recovery steps.",
                body =
                    listOf(
                        "If PlayStation Vita reports 'Vita storage could not be accessed', another game, " +
                            "setup task or SafeSave backup was using storage when the step began.",
                        "This does NOT mean firmware or fonts are missing or damaged, and existing games and " +
                            "source files stay completely intact.",
                        "Safe recovery: close any running game cleanly via Return to Shelf, wait for SafeSave " +
                            "backups to finish, then retry. If it repeats, tap Report a Problem to attach diagnostics.",
                    ),
                keywords =
                    listOf(
                        "storage_lock",
                        "storage lock",
                        "storage unavailable",
                        "illegalstateexception",
                        "vita storage",
                    ),
                relatedIds = listOf("failed_catalogue_refresh", "unverified_installation", "reporting_a_problem"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_SUPPORT),
            ),
            HelpArticle(
                id = "failed_catalogue_refresh",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Failed installed-title refresh",
                summary = "Previously discovered Vita games stay retained when a refresh fails.",
                body =
                    listOf(
                        "CARTDECK never replaces a failed installed-title refresh with '0 games'. Any previously " +
                            "discovered titles remain listed alongside the refresh failure notice.",
                        "Use Retry refresh in PlayStation Vita -> Games or inspect View technical details.",
                    ),
                keywords = listOf("refresh failed", "installed titles", "catalogue", "vita games"),
                relatedIds = listOf("vita_storage_lock", "vita_setup"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT),
            ),
            HelpArticle(
                id = "licence_requirements_troubleshoot",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Licence requirements for PKG games",
                summary = "Importing a matching RAP, RIF or BIN licence and retrying package installation.",
                body =
                    listOf(
                        "Encrypted PlayStation PKG packages require their matching legitimate licence file.",
                        "Import the licence (.rif/.bin in PlayStation Vita -> Games, or 16-byte .rap in " +
                            "PlayStation 3 -> Advanced), then tap Retry selected package.",
                    ),
                keywords = listOf("licence required", "rap", "rif", "work.bin", "decryption"),
                relatedIds = listOf("legitimate_licences", "failed_installation"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT, HelpActionTarget.OPEN_PS3_MANAGEMENT),
            ),
            HelpArticle(
                id = "insufficient_storage",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Insufficient storage",
                summary = "Free space needed for staging packages and how to reclaim safe cache.",
                body =
                    listOf(
                        "Large disc and Vita/PS3 packages require temporary staging space plus a 256 MiB reserve.",
                        "Open Storage Browser to inspect space by console and run Clean safe cache without " +
                            "touching your ROMs, saves or BIOS files.",
                    ),
                keywords = listOf("storage full", "space", "staging", "mib"),
                relatedIds = listOf("storage_requirements", "failed_installation"),
                actions = listOf(HelpActionTarget.OPEN_STORAGE_BROWSER),
            ),
            HelpArticle(
                id = "black_screens",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Black screen or stalled launch",
                summary = "Recovering when a game does not present video frames.",
                body =
                    listOf(
                        "Wait briefly for shader or PS3 module compilation (shown on the loading screen stage). " +
                            "If launch fails on PS3, the dedicated Recovery screen lets you retry, switch between " +
                            "ARMSX3 and RPCS3 Libretro, or open PS3 Setup without losing saves.",
                        "Check BIOS/firmware readiness and send a diagnostic report if frames never appear.",
                    ),
                keywords = listOf("black screen", "frozen", "no video", "crash", "stuck"),
                relatedIds = listOf("ps3_setup", "compatibility_limitations", "reporting_a_problem"),
                actions = listOf(HelpActionTarget.OPEN_PS3_MANAGEMENT, HelpActionTarget.OPEN_SUPPORT),
            ),
            HelpArticle(
                id = "engine_unavailability",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Engine unavailable on this device or build",
                summary = "Android API, ARM64 ABI and native library integrity checks.",
                body =
                    listOf(
                        "PlayStation Vita requires ARM64 Android 9 or newer with the embedded Vita3K library " +
                            "packaged. PlayStation 3 requires ARM64 Android 13 or newer with verified native cores.",
                        "Check the Advanced tab of the console's management page to see the exact requirement.",
                    ),
                keywords = listOf("engine unavailable", "arm64", "android 13", "library missing"),
                relatedIds = listOf("devicefit_overview", "vita_setup", "ps3_setup"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_FIT, HelpActionTarget.OPEN_VITA_MANAGEMENT),
            ),
            HelpArticle(
                id = "controller_audio_problems",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Controller and audio problems",
                summary = "Resolving stuck inputs, unmapped Select/Back buttons, or muted audio.",
                body =
                    listOf(
                        "If a gamepad button behaves unexpectedly, open Settings -> Controllers -> Controls to " +
                            "re-map inputs or reset bindings.",
                        "If audio stops after switching apps or overlays, open and close the Game Menu once " +
                            "to re-acquire audio focus cleanly. For metallic Wii U sound compare the same " +
                            "scene on the device speaker and headphones. Report the output, game speed and " +
                            "whether the picture also stutters through Support.",
                    ),
                keywords =
                    listOf(
                        "controller problem",
                        "no sound",
                        "audio crackle",
                        "Wii U metallic robotic",
                        "input stuck",
                    ),
                relatedIds = listOf("controller_mapping", "audio_guide"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "safesave_recovery",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Save recovery",
                summary = "Restoring automatic rollback backups or reconnecting missing cartridge saves.",
                body =
                    listOf(
                        "Open SafeSave to inspect automatic pre-replacement backups and unassigned backups.",
                        "If an imported battery save did not load, use Launch Fresh or Restart Game once to " +
                            "bypass an older automatic resume state.",
                    ),
                keywords = listOf("save lost", "recover save", "rollback", "restore"),
                relatedIds = listOf("saves_vs_states", "safesave_protect_progress", "safesave_unassigned"),
                actions = listOf(HelpActionTarget.OPEN_SAFESAVE),
            ),
            HelpArticle(
                id = "poor_performance",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Poor performance or frame drops",
                summary = "Check DeviceFit headroom and lower SmartVisual resolution scaling.",
                body =
                    listOf(
                        "Check DeviceFit to confirm whether your handset has comfortable headroom for the console.",
                        "Open SmartVisual and switch from HD 3D / enhanced scaling back to Authentic to reduce " +
                            "GPU load without affecting saves.",
                    ),
                keywords = listOf("slow", "lag", "fps", "stutter", "performance"),
                relatedIds = listOf("devicefit_overview", "smartvisual_guide"),
                actions = listOf(HelpActionTarget.OPEN_DEVICE_FIT, HelpActionTarget.OPEN_SMARTVISUAL),
            ),
            HelpArticle(
                id = "cartlink_connection_troubleshoot",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "CARTLINK connection failures",
                summary = "Retrying companion pages, checking network connectivity and using pinned offline cards.",
                body =
                    listOf(
                        "If PokeDesk or another trusted companion fails to load, confirm internet connectivity " +
                            "and tap Retry inside the CARTLINK panel. Your paused game session stays intact.",
                        "Pinned native reference cards stay visible without needing an active web connection.",
                    ),
                keywords = listOf("cartlink failed", "pokedeck offline", "webview", "retry"),
                relatedIds = listOf("cartlink_connection_offline", "cartlink_pinned"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "gamecube_picture",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "How do I keep GameCube games in 4:3?",
                summary = "Separate picture shape, graphics detail and widescreen effects.",
                body =
                    listOf(
                        "In Display choose Force standard (4:3) for a fixed shape. Auto follows the game and " +
                            "may switch during videos. Screen size controls the space used within the layout.",
                        "On matching ISO, GCM and Nintendo CISO discs, requesting a verified 16:9 patch " +
                            "uses a wide frame and suppresses the geometry hack for that session. Compare scenery " +
                            "at the same camera position. A wider frame alone does not prove a patch worked.",
                        "Save in the game before switching patches. Changing the patch may skip automatic resume.",
                        "In Graphics turn off the geometry hack and bundled patch, then exit and reopen. A " +
                            "forced wide frame alone cannot reveal more of the scene. A hack can distort menus. A" +
                            " patch changes a specific game and needs a matching disc.",
                        "Internal resolution adds detail within the same frame. Reopen after changing it. For" +
                            " slow play, try Native and compare the same scene. Check Advanced for the submitted " +
                            "settings. Confirm a wider field of view in gameplay.",
                    ),
                keywords = listOf("Dolphin Pokémon XD 720p 1080p Gecko Action Replay aspect ratio performance"),
                relatedIds = listOf("display_settings_guide"),
            ),
            HelpArticle(
                id = "cartpatch_files",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Which files should I keep after CARTPATCH?",
                summary = "The generated edition plays independently. Keep the original for its own cartridge.",
                body =
                    listOf(
                        "In CARTVAULT → CARTPATCH select a library game or device file. Choose a raw patch or" +
                            " a patch inside a ZIP or 7z. Check the selected variant, region, revision and available " +
                            "space before installing.",
                        "CARTPATCH prepares supported GameCube CISO, GCZ and RVZ discs automatically. " +
                            "CISO supports aligned padding and recognised NKit recovery data. For an " +
                            "incomplete block or footer, copy the complete image again. For RVZ use " +
                            "Zstandard, Bzip2 or no compression and blocks up to 4 MiB. " +
                            "Allow space for the temporary ISO, patch package and installed copy. " +
                            "RVZ also needs a temporary copy of the selected image.",
                        "For Akaneia Builder 1.0.1 choose Melee USA Rev 2 and the original 7z or patch.xdelta. " +
                            "CARTPATCH checks the full disc checksum. A scrubbed image can play normally but " +
                            "lack required bytes. Converting it again cannot recover those bytes. " +
                            "Use a complete dump of your own disc. Never run bundled scripts.",
                        "If verification fails, check the original against the author’s required checksum. " +
                            "Retry with the correct inputs. Leave the original and its saves in place.",
                        "The installed edition uses its own generated file. Keep that file for play and keep " +
                            "backups of the base and patch for repairs or updates. Removing the original can " +
                            "still break the original cartridge.",
                    ),
                keywords = listOf("Xdelta IPS BPS UPS Smash Remix modification CISO RVZ GCZ ISO Akaneia Melee"),
                relatedIds = listOf("cartridge_management"),
            ),
            HelpArticle(
                id = "riivolution_files",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Does Riivolution still need the original Wii game?",
                summary = "Keep the matching disc image accessible for every launch.",
                body =
                    listOf(
                        "Use Wii management to install the package as a separate cartridge. Keep the original" +
                            " disc file, its folder permission and the installed modification. Archive the source" +
                            " package separately for repairs.",
                        "If a resumed game shows a black screen, try Restart without resume. This skips the " +
                            "suspended session and can lose unsaved play. Keep your saves and installed files. " +
                            "Report a repeated freeze with the menu step that triggered it.",
                    ),
                keywords = listOf("Deluxe XML patches NAND disc"),
                relatedIds = listOf("black_screens"),
            ),
            HelpArticle(
                id = "managed_files",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Can I delete source files after a refresh?",
                summary = "A Shelf entry or temporary copy does not guarantee a permanent install.",
                body =
                    listOf(
                        "Keep linked ROMs, archives and all tracks alongside their CUE or GDI file. Restore " +
                            "folder access and refresh if games disappear. Deleting a shared archive can affect " +
                            "several games.",
                        "Exit games before using Storage Management to clear staged copies. The next launch " +
                            "can need the original, free space and time to copy it again. Never use Android Clear" +
                            " storage as cache cleanup. It can erase private installs, settings and progress.",
                        "Check the destination and back up saves before removal. A retained source can appear" +
                            " again on refresh. Check the separate rules for CARTPATCH editions and Wii " +
                            "modifications.",
                    ),
                keywords = listOf("cache deletion storage cleanup 7z files"),
                relatedIds = listOf("cartpatch_files", "riivolution_files"),
            ),
            HelpArticle(
                id = "vita_port_data",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Why does an installed Vita port still fail?",
                summary = "Check game data and dependencies in PlayStation Vita management.",
                body =
                    listOf(
                        "Check firmware, fonts and the port’s documented data revision, folder layout and " +
                            "required modules. A successful package import alone cannot establish gameplay " +
                            "compatibility.",
                        "Keep installed data and backups of source packages. Repair only the affected title. " +
                            "If launch still fails, include the port version and last working step in Support.",
                    ),
                keywords = listOf("homebrew supplementary shader kubridge"),
                relatedIds = listOf("vita_setup", "failed_readiness_checks"),
            ),
            HelpArticle(
                id = "controller_scope",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Which controller mapping takes priority?",
                summary = "Choose a console default or change just the active game.",
                body =
                    listOf(
                        "Open Controller Management in CARTVAULT and search for the console. Use Controls in " +
                            "the game menu for a cartridge override. A saved game override takes priority over " +
                            "the console mapping, then the controller default and factory layout.",
                        "For local multiplayer, connect each pad and check separate player assignments. Test " +
                            "both players in a local game mode. Player limits depend on the game and engine. " +
                            "Linking handhelds is a separate feature.",
                    ),
                keywords = listOf("mapping reconnect two players multiplayer"),
                relatedIds = listOf("controller_mapping", "multiplayer_controllers"),
            ),
            HelpArticle(
                id = "cartlink_mini",
                category = HelpCategory.CARTLINK,
                title = "How do I use a timer or counter while playing?",
                summary = "Pin a supported instrument and choose Mini.",
                body =
                    listOf(
                        "Use Micro to glance at a value. In Mini use the available timer or counter controls " +
                            "and page between instruments. Expand for full details or editing.",
                        "Check the current profile, cartridge and companion assignment if a pin is missing. " +
                            "Installed local data can work offline. Online search may need a connection.",
                    ),
                keywords = listOf("CARTLINK data pack dashboard pins"),
                relatedIds = listOf("cartlink_pinned", "cartlink_connection_offline"),
            ),
            HelpArticle(
                id = "safesave_vmu",
                category = HelpCategory.SAFESAVE,
                title = "How do I back up a Dreamcast VMU?",
                summary = "Check the player, file and slot before replacing a memory card.",
                body =
                    listOf(
                        "Exit the game. In SafeSave open Native console storage and export the target before " +
                            "changing it. HCSAVE bundles can contain multiple VMUs.",
                        "Check the entire destination name. Different games can each have an A1 slot. " +
                            "Replacing a shared VMU affects every game on it. If uncertain, keep each export and " +
                            "avoid importing or formatting until you identify the correct card.",
                    ),
                keywords = listOf("Hollycast HCSAVE recovery shared backup"),
                relatedIds = listOf("safesave_export_restore"),
            ),
            HelpArticle(
                id = "first_play",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Why is a console unavailable on first launch?",
                summary = "Check readiness before adding more files.",
                body =
                    listOf(
                        "Open CARTVAULT → Consoles. Check that the console is enabled and review Setup for " +
                            "the selected engine. DeviceFit is an estimate. A ready engine still needs a " +
                            "compatible game.",
                        "Use BIOS & Firmware for required system files. For PS2 check the selected BIOS. " +
                            "For Vita install both official firmware and fonts. Return to Game Library, refresh" +
                            " and try one game.",
                    ),
                relatedIds = listOf("bios_management_overview", "vita_setup", "games_not_detected"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "shelf_uninstall",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "How do I uninstall a game or restore a removed cartridge?",
                summary = "Open Full Setup → More actions from the Shelf.",
                body =
                    listOf(
                        "Hide keeps registration. Remove from library skips refresh and keeps files. " +
                            "Use CARTVAULT → Game Library → Removed games to restore the registration.",
                        "Uninstall game deletes owned media for all players. Keep the default to retain progress. " +
                            "A managed archive copy or modification can be removed without deleting the original.",
                        "Uninstall targets linked archives. Shared files and uncertain groups " +
                            "are protected. Reconnect storage and grant write access to the same folder to retry.",
                    ),
                keywords = listOf("uninstall", "delete", "remove", "restore", "saves"),
                relatedIds = listOf("archive_help"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "archive_help",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Why is a ZIP or 7z missing after refresh?",
                summary = "Check the contents and the selected folder.",
                body =
                    listOf(
                        "Choose CARTVAULT → Game Library → Install from archive. Select ZIP or 7z, " +
                            "review the games and storage, then install. This creates independent copies. " +
                            "Automatic refresh is a separate operation.",
                        "Only supported games inside readable archives can appear. A patch package belongs " +
                            "in CARTPATCH or Riivolution. Use PlayStation Vita management for installable Vita " +
                            "packages.",
                        "Try a complete uncompressed game in a permitted folder. Keep the original archive " +
                            "for entries launched from it. Preserve relative paths and every track named by a " +
                            "disc descriptor.",
                    ),
                relatedIds = listOf("supported_formats", "managed_files"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "graphics_speed",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "Should I enable threaded rendering?",
                summary = "Compare the same scene with one setting changed.",
                body =
                    listOf(
                        "For a compatible Flycast game open Graphics → Performance. Threaded rendering " +
                            "starts off. Reopen after changing it. Keep VBlank pacing enabled for the first " +
                            "comparison.",
                        "Check input response, sound and frame pacing. If the game slows down or shows " +
                            "visual errors restore your previous setting. Availability depends on the engine.",
                    ),
                relatedIds = listOf("gamecube_picture", "poor_performance", "audio_guide"),
            ),
            HelpArticle(
                id = "screenshots_gallery",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Where are my screenshots?",
                summary = "Find, view, share or export a game picture.",
                body =
                    listOf(
                        "Use Capture during play when available. Open CARTVAULT → Screenshots for the " +
                            "current player. Search by game or filter by console. Older captures may lack a " +
                            "console label.",
                        "Open the picture to view it full screen. Some older portrait captures are " +
                            "automatically framed. Use Show original to see the borders. Sharing and export " +
                            "keep the original image. Share sends a copy to an app you choose. " +
                            "Export saves a PNG to your chosen location. Delete requires confirmation and has " +
                            "no undo.",
                        "If a picture is unavailable, keep the original and try another capture during " +
                            "moving gameplay. Blank frames cannot recreate the original scene. Export important" +
                            " pictures before clearing app data.",
                    ),
                relatedIds = listOf("cover_artwork", "managed_files"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "cartpatch_install",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "How do I install or repair a patched cartridge?",
                summary = "Use an Xdelta, BPS, IPS or UPS patch offline.",
                body =
                    listOf(
                        "Choose the base and patch in CARTPATCH. For ZIP or 7z choose the right patch." +
                            " Check the exact base revision, console, format and storage, name the edition and " +
                            "install. A recognised patch alone cannot prove a revision match.",
                        "Keep the app open through verification and registration. A successful edition " +
                            "appears separately with independent saves. If an input fails, check file access " +
                            "and free space, then retry with the matching original.",
                        "To update or repair, select the installed edition and check the replacement " +
                            "inputs. Remove edition deletes its generated game and keeps its saves. Back up " +
                            "progress first.",
                    ),
                relatedIds = listOf("cartpatch_files", "managed_files"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "riivolution_setup",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "How do I install a Wii Riivolution ZIP?",
                summary = "Select a matching original, then choose the modification options.",
                body =
                    listOf(
                        "In CARTVAULT → Wii — Riivolution select the original Wii cartridge and ZIP. Match " +
                            "its region and revision. Choose the pack options, name the new cartridge and " +
                            "install. Leave My Stuff disabled unless you intend to load that optional content.",
                        "Read the installation report if files are missing. An empty optional overlay can " +
                            "add nothing. A required missing file needs the correct package.",
                        "After a successful launch you can remove the source ZIP if it is only the " +
                            "installer. Keep a backup for reinstalling. Manage installed modifications in the " +
                            "Wii screen. Keep the base game and installed package accessible.",
                    ),
                relatedIds = listOf("riivolution_files", "managed_files"),
                actions = listOf(HelpActionTarget.OPEN_CARTVAULT),
            ),
            HelpArticle(
                id = "vita_storage_touch",
                category = HelpCategory.CONSOLE_MANAGEMENT,
                title = "Can I remove a Vita installer?",
                summary = "Check permanent installation and keep a recovery copy.",
                body =
                    listOf(
                        "Open PlayStation Vita → Games and confirm the installed title launches after " +
                            "reopening. Keep a backup of VPK, ZIP or PKG inputs. Only remove a redundant " +
                            "installer when the installed title no longer needs that source.",
                        "Keep firmware, fonts, licences, installed apps and supplementary data. A homebrew " +
                            "port may depend on separate game assets. Removing them can prevent startup.",
                        "Use the game screen for front touch and the separate rear touch area when " +
                            "available. Test a supported interaction in the game. If a menu stays blank, report" +
                            " the title and last visible screen.",
                    ),
                relatedIds = listOf("vita_port_data", "installation_and_readiness"),
                actions = listOf(HelpActionTarget.OPEN_VITA_MANAGEMENT),
            ),
            HelpArticle(
                id = "touch_recovery",
                category = HelpCategory.GAMEPLAY_CONTROLLERS,
                title = "How do I get touch controls back?",
                summary = "Check connected pads, active layout and game focus.",
                body =
                    listOf(
                        "Return focus to gameplay. Disconnect unused controllers and check the touch layout" +
                            " in Controls. Reconnect one pad at a time and check the selected player. Save in " +
                            "the game before restarting.",
                        "For DS, 3DS or Wii U check Display and the screen shortcut where offered. Touch " +
                            "the interactive screen. On Wii U choose TV, GamePad or both as supported.",
                        "MotionArc describes a control layout. It does not guarantee native gyro or " +
                            "accelerometer input. Native 3DS motion remains unverified.",
                    ),
                relatedIds = listOf("controller_scope", "motionarc_guide", "external_controllers"),
                actions = listOf(HelpActionTarget.OPEN_CONTROLLERS),
            ),
            HelpArticle(
                id = "safe_upgrade",
                category = HelpCategory.SAFESAVE,
                title = "How do I protect progress before upgrading?",
                summary = "Keep native saves and verify your backup outside app storage.",
                body =
                    listOf(
                        "Save inside the game, exit to Shelf and export a SafeSave backup. Keep a copy " +
                            "outside the app. Check the player, cartridge and save type. A quick state may " +
                            "depend on a specific engine version.",
                        "Install a signed upgrade in place. If Android asks you to uninstall, stop and " +
                            "check the package and signature. Restore only after checking the destination and " +
                            "keeping a copy of current progress.",
                        "For Dreamcast use Repair save links only when SafeSave offers it after " +
                            "verification. It backs up the card and restores missing links. It cannot recover " +
                            "overwritten game data.",
                    ),
                relatedIds = listOf("safesave_vmu", "safesave_recovery", "saves_vs_states"),
            ),
            HelpArticle(
                id = "companion_tools",
                category = HelpCategory.CARTLINK,
                title = "How do I find a game and pin a training card?",
                summary = "Choose an available companion and check its game or edition.",
                body =
                    listOf(
                        "Look for FIGHTDEX, PokeDesk, SplitRecord, Arcade Scores, TrackRecords or " +
                            "DeckBench in CARTLINK. Availability depends on the installed provider and player " +
                            "permissions.",
                        "Assign the cartridge, search or select the game manually, open the reference and " +
                            "pin it. For supported combos select the training card and step through the inputs." +
                            " Use floating or docked mode where there is room.",
                        "Online services may ask you to sign in within the provider. An assignment does not" +
                            " sign you in. For offline play keep compatible local packs and saved references.",
                    ),
                relatedIds = listOf("cartlink_mini", "cartlink_manual_assignment", "cartlink_security"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "custom_dashboard",
                category = HelpCategory.CARTLINK,
                title = "How do I use a custom dashboard?",
                summary = "Install a trusted compatible pack and review its permissions.",
                body =
                    listOf(
                        "Open CARTLINK management, select the package and review what it can access before " +
                            "installing. Assign the companion to the game. Pin the supported instruments and " +
                            "use Mini for routine actions.",
                        "Check the player and cartridge before replacing a pack. Keep the original package." +
                            " A local dashboard can work offline while network-backed content may be " +
                            "unavailable.",
                    ),
                relatedIds = listOf("companion_tools", "cartlink_mini"),
                actions = listOf(HelpActionTarget.OPEN_CARTLINK),
            ),
            HelpArticle(
                id = "gem_discover",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "How do I choose a game in GEM?",
                summary = "Use GemFinder, Catalogue and Game Intelligence.",
                body =
                    listOf(
                        "Open GEM → Discover. Try GemFinder for suggestions or Catalogue to browse and " +
                            "filter releases. Use Game Intelligence to match a cartridge to the right edition.",
                        "Review the title, console and serial when available before confirming a match. If " +
                            "the catalogue fails to load, retry or check Manage GEM. Your games and saves " +
                            "remain separate.",
                    ),
                relatedIds = listOf("gem_player", "cartridge_management"),
            ),
            HelpArticle(
                id = "gem_player",
                category = HelpCategory.GETTING_STARTED_SHELF,
                title = "Where are my ratings and play history?",
                summary = "Use My Collection and Player in GEM.",
                body =
                    listOf(
                        "My Gems orders your installed, rated games by score. My Ratings lets you review " +
                            "saved scores and DeckFit. Confirm the active player before editing.",
                        "Achievements shows recorded milestones. Player Activity shows tracked sessions, " +
                            "recent and most played games and play time. Search All games by title or " +
                            "console. Removed cartridges still count towards historical totals. Missing " +
                            "history cannot be inferred from a save file. " +
                            "Use Manage GEM for preferences and catalogue management.",
                        "In Catalogue open Web search & homebrew. Enter a topic, choose All sources, My Sources " +
                            "or Homebrew, then select Search. Add a console to narrow the query. Under My Sources, " +
                            "choose Add website and enter a name and " +
                            "HTTPS address. Optional search addresses need {query}. Otherwise Search " +
                            "uses Google with a site filter. Use My Sources to " +
                            "open or search a site in your browser. The menu beside each source lets you " +
                            "edit or remove it. Curated Homebrew links stay separate.",
                    ),
                relatedIds = listOf("gem_discover", "profiles_switching"),
            ),
            HelpArticle(
                id = "reporting_a_problem",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Reporting a problem",
                summary = "Send diagnostic reports directly from Support or from any console failure card.",
                body =
                    listOf(
                        "Tap Report a Problem on any console failure card (including Vita STORAGE_LOCK or PS3 " +
                            "Recovery) or open Settings -> System & advanced -> CARTDECK Support.",
                        "Reports automatically attach the operation stage, engine status and diagnostic receipt " +
                            "for your review before sending, copying or exporting.",
                    ),
                keywords = listOf("report", "support", "bug", "ticket", "diagnostics"),
                relatedIds = listOf("diagnostics_and_privacy", "vita_storage_lock"),
                actions = listOf(HelpActionTarget.OPEN_SUPPORT),
            ),
            HelpArticle(
                id = "diagnostics_and_privacy",
                category = HelpCategory.TROUBLESHOOTING_SUPPORT,
                title = "Diagnostics and privacy",
                summary = "What CARTDECK includes in support packages and what is never uploaded.",
                body =
                    listOf(
                        "You always preview the full diagnostic text before submitting or exporting a report. " +
                            "Reports are never sent automatically without your action.",
                        "CARTDECK never uploads ROM files, BIOS/firmware binaries, decryption licences, " +
                            "game saves or personal files in support diagnostics.",
                    ),
                keywords = listOf("privacy", "diagnostics", "data", "upload"),
                relatedIds = listOf("reporting_a_problem"),
                actions = listOf(HelpActionTarget.OPEN_SUPPORT),
            ),
        )

    val articles = playerGuide + referenceArticles

    private val byId: Map<String, HelpArticle> = articles.associateBy { it.id }

    fun findById(id: String?): HelpArticle? = id?.let { byId[it] }

    fun findCategory(name: String?): HelpCategory? =
        name?.let { key ->
            HelpCategory.entries.firstOrNull {
                it.name.equals(key, ignoreCase = true) || it.title.equals(key, ignoreCase = true)
            }
        }

    fun search(
        query: String,
        category: HelpCategory? = null,
    ): List<HelpArticle> {
        val q = query.trim().lowercase(Locale.ROOT)
        val terms = q.split(Regex("\\s+"))
        val candidates = articles.filter { category == null || it.category == category }
        if (q.isEmpty()) return candidates
        val partial = mutableListOf<HelpArticle>()
        val exact =
            candidates.filter { article ->
                val fields =
                    listOf(article.title, article.summary, article.category.title) + article.keywords + article.body

                fun contains(term: String) = fields.any { it.contains(term, ignoreCase = true) }
                val match = contains(q)
                if (!match && terms.size > 1 && terms.all(::contains)) partial.add(article)
                match
            }
        return exact + partial
    }
}
