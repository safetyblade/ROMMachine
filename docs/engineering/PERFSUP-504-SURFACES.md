# Graphics integrity and Android product review · #329 / #504

Scope is the continuous Android candidate after 7c54ab897 and the retained signed build 94121571. This supplements the historical product completion register. The earlier checkpoints describe their own trees. No product relaunch, new cloud service, engine upgrade, save migration or change to the six main destinations.

## What the graphics evidence establishes

Dolphin Modern 32c61f9d0e933331bb7087ba57e96883241b4960 is unchanged. The host is LibretroDroid 8835c3098514390a271e36983957f7bb5f40abf1 with the ordered patches in build_libretrodroid_host.sh, including the new presentation patch.

* Options.cpp defines 0 Auto, 1 wide, 2 standard, 3 Stretch (default). Main.cpp FrameAspect can follow the widescreen detector in Stretch and during presenter setup. Disabling a geometry hack does not force a shape. Main.cpp ApplyAspectMode deliberately uses stretch internally so the frontend can fit the picture once. The old host accepted subsequent ratios even under explicit force. New GameCube default is Auto. Extract effective game then inherited selections from DisplaySettingsStore using the system/core namespace, replace duplicates before boot and on refresh. Explicit modes also constrain the final native quad. The Wii system widescreen switch remains Wii-only.
* GLContextLR.cpp Initialize fixes the GLES backbuffer at the starting scale. The former resume path could resend EFB scale while that buffer was alive. Main.cpp can publish SET_SYSTEM_AV_INFO and LibretroDroid can resize the renderer independently. This establishes a mismatch path. It does not prove the exact frame sequence on the owner's phone. Scale now changes at reopen on Dolphin. At fixed aspect, VideoLayout fits the foreground within the same normalized aperture. It does not divide available screen space by EFB scale.
* MobileGameScreen and screen-size, alignment, control and surround policies still own available space. The layout and inverse pointer transform use the same vertices. Fullscreen fits proportionally. A larger screen percentage, a resolution multiplier, an aspect constraint, a projection hack and a disc code are distinct controls. SmartVisual filters remain separate.
* DolphinWidePatch reads disc magic and the six-character identifier from a file or non-consuming pread, records header revision, and selects a single matching group with corresponding bundled verification. GXXE01.ini contains an Action Replay write 044ED860 3FC962F9. The earlier Gecko-only filter could never select it. The INI is ID-wide. No universal revision approval is inferred. Dolphin compares complete serialized operations and applies codes for the current game and revision. No loose region fallback, writes generated from disc titles or Riivolution injection.
* Submission follows the first core video callback and successful state restore on the emulation thread. The API returns void. Advanced separates request, local group, submission and an on-demand check of that one GXXE01 big-endian word under the core lock. Unavailable includes missing RAM, other IDs and a busy lock. Presence cannot prove causality or wider visible projection. Other codes have no equivalent guest result. Compare fixed-camera gameplay, not a video or HUD.
* On reopen a changed projection skips incompatible automatic resume without deleting states. Existing untagged states remain eligible for ordinary launches. Explicit off with unknown provenance also skips restore. A deliberately loaded manual state can contain old guest memory. Use an in-game save and reopen for comparisons. The receipt is associated with cartridge and save directory. It cannot identify an externally replaced quick state.
* The support report records the preference source, pending reopen, boot scale, frontend readback, FBO dimensions, callback dimensions, host quad, incoming and constrained aspects. Zero dimensions mean no observed value. Capture after gameplay begins. A host-reported option does not prove an internal title override.
* Cross-path review covered shared software and hardware Libretro final fit, Flycast dynamic AV, dual-screen layouts, native ARMSX2 and Cemu surfaces, Vita guest layout, original Xbox and Xenia. Dedicated native views do not run this Dolphin refresh. No second confirmed resolution defect justified changing those engines. PixelCopy changes only capture.

| Simulated callback in patched native fixture | Active area at forced 4:3, 2340 × 1080 | Pointer result |
|---|---|---|
|640 × 528|1440 × 1080|centre maps to centre, outside rejected|
|1280 × 1056|1440 × 1080|same|
|1920 × 1584|1440 × 1080|same|

The fixture alternates 4:3 and 16:9, checks Auto and forced wide, and releases the policy for another core. These are fit calculations with simulated callback values. No rendered guest pixels, live GL framebuffer or GPU performance are asserted.

## Surface register

MainNavigationRoutes and MainActivity supply the 32 mobile routes below. Additional rows describe nested tools, sheets, runtime activities and restricted entry points. Classification describes the finding at intake. ACCEPTED means preserve scope, including earlier owner decisions. It does not add owner sign-off. POLISH REQUIRED and FUNCTIONAL DEFECT rows specify changes made or retained gaps. INCOMPLETE keeps the named work open. Evidence keys are capture families in the handback. N indicates new Android Compose/Robolectric renders, R a retained reference on an earlier tree, S source review only. Screens without two fresh orientations still need visual verification. In particular, no screenshot proves focus handling, native boot or data safety.

|Surface or source entry|Class|Interaction and recovery review|Evidence|
|---|---|---|---|
|Startup / welcome / guided setup|ACCEPTED|Preserve startup and returning-player path. Guidance allows setup to resume when assessments are unavailable.|R setup|
|HOME Shelf|POLISH REQUIRED|Keep chassis, themed plate, pickup and grid. Fit cover within glass, use decoded image behind margins. Test portrait, square, landscape, transparent, narrow and small inputs.|N SMART and ORIGINAL, R shelf-face|
|FAVORITES|ACCEPTED|Uses stored preferences. Clearing a favourite should leave its game in the main list.|S FavoritesScreen|
|SEARCH|ACCEPTED|Review title query, clearing and return to the selected cartridge. Test physical text entry separately.|S SearchScreen|
|SYSTEMS / SYSTEM_GAMES|ACCEPTED|Console index to filtered results via metaSystemId. Preserve parent Back and visibility.|S MetaSystemsScreen|
|Organise / sections / filters|ACCEPTED|Keep arrange and undo, named sections, favourites and gaps separate from source actions.|R shelf-face 10|
|CARTRIDGE_MANAGEMENT / detail / pickup|POLISH REQUIRED|Setup and expanded views reuse CartridgeFront. Missing covers keep fallback art. Stable identity is unchanged.|N SMART, R cartridge-setup|
|Setup / cartridge artwork|POLISH REQUIRED|Existing online and image picker paths plus preview, zoom, horizontal and vertical correction. Save framing commits by cartridge. Reset framing then save. Image reset remains separate.|N editor and FILL|
|Remove / hide / recover|ACCEPTED|Differentiate retained links, source deletion and managed edition removal. Check shared tracks and backup dependencies before deleting. Preserve accepted Dreamcast recovery.|S MainGameContextActions, CartridgeRecoveryDialog|
|GEM home|POLISH REQUIRED|Eight equal entries replaced by Discover, My Collection, Player and Management. Primary GemFinder spans row. Short screens scroll.|N earlier-gem and gem|
|GemFinder|ACCEPTED|Preserve pick modes, reroll and exclusions. Catalogue error now offers retry.|R gem-picks, gem-hidden, gem-deckfit|
|Catalogue / search / disc editions|POLISH REQUIRED|Preserve platform, genre, sort, query, list and serial controls. Clear stale selection on entry. Return secondary lists to browser.|S GemLibraryScreen, GemDiscCatalogueScreen|
|Web search / homebrew / source editor|ACCEPTED|Explicit external handoff is separate from offline matches. Editing sources remains optional.|S GemWebsiteSearchScreen|
|Game Intelligence / matching|FUNCTIONAL DEFECT|Entry could retain catalogue heading or previous selection. Reset target and label the identification path. Installed artwork uses the common frame, catalogue-only records keep their generated motif.|N component, S GemIntelligenceRecord|
|Rate / DeckFit / My Ratings|ACCEPTED|Keep editable scores, independent DeckFit and saved records after a title leaves the library.|S GemRatingRow, GemMyRatingsScreen|
|My Gems|POLISH REQUIRED|Replaced two-link-only destination with descending real scores joined by installed cartridge ID. Empty, loading and read-error states. Direct ratings Back returns home.|S GemLibraryScreen|
|Achievements / stats / reveal|ACCEPTED|Recorded receipts, earned milestones and progress only. Preserve notification preferences.|S GemStatsScreen|
|PLAYER_ACTIVITY|ACCEPTED|Profile summary, session count, duration, recent active days, recent games, most played and favourites already exist. Reuse framed covers. Preserve empty and unavailable messages.|S PlayerActivityRoute|
|Manage GEM|ACCEPTED|Keep catalogue verification, data version, restore and notification choices. Do not infer player activity from catalogue data.|S GemManagementScreen|
|CARTVAULT home|ACCEPTED|Keep Library, Console Management and Device & Storage. Review child Back to home and gated tiles.|R cartvault-home, cartvault-tablet|
|Game Library / source browser / refresh|POLISH REQUIRED|Folder selection and refresh stay together. Added archive help for missing games and retained sources.|S VaultSourceBrowser|
|CARTVAULT_CONSOLES / SYSTEM_MANAGEMENT|ACCEPTED|Inventory, storage, readiness, visibility and enablement remain distinct actions reached from Consoles.|R stage3b-cartvault, system-management|
|Controller Management / console search|ACCEPTED|Aliases, customised filter, no results, saved pads, disconnected inventory and console scope.|R cartvault-controllers|
|Mapping editor / offline capture|ACCEPTED|Retain drafts, capture cancellation, conflict, reset and restoration. Cartridge-specific editor stays in gameplay.|R cartvault-editor, mapping-editor|
|CARTPATCH create / review / install / completion|ACCEPTED|Preserve ZIP choices, staged retry, cancel, verification, registration, launch and Shelf actions. Owner accepted Xdelta, BPS and IPS. No owner retest requested.|R cartpatch|
|CARTPATCH verify / repair / update / removal|ACCEPTED|Generated game retained independently. Removal has keep-saves confirmation. Preserve originals.|S Cartpatch, CartpatchScreen|
|Wii Riivolution import / choices / report / installed|ACCEPTED|Keep original dependency, XML choices, optional advisories, blocking errors and installation report.|S Riivolution|
|Wii settings / Channel / resume|INCOMPLETE|Black screen remains #493. Restart without resume is recovery only. Preserve accepted controller handoff.|S GameViewModelRetroGameView|
|CONSOLE_VITA / overview, firmware, fonts, licences|ACCEPTED|Readiness and storage-lock recovery retained. No automatic replacement of user files.|R vita-setup, vita-storage-lock|
|Vita install / game data / dependencies / launch|INCOMPLETE|Preserve progress, dependency checks and retained data on failure. Initial rendering, menu recovery and port-specific gameplay remain open.|R vita-install, vita-landscape, S VitaGameData|
|CONSOLE_PS3|ACCEPTED|Suspended. Keep gated routes and filtered Help out of normal navigation.|S NativeGameSystems|
|SETTINGS_BIOS / PS2 setup / firmware|ACCEPTED|Preserve file checks and links to dedicated management. Readiness varies by engine.|R guided-console-receipts|
|DEVICE_FIT / DEVICE_SETUP|ACCEPTED|Assessment, unsupported data and setup guidance retain explicit destinations. Scores are estimates.|R devicefit, setup-assessment|
|FILE_MANAGER / Storage Management / breakdown|ACCEPTED|Review category drill-down, empty storage, file operations and cleanup confirmation. Preserve save access gates.|R stage3b-file-manager, storage-browser|
|Recovery / checksum|ACCEPTED|Retain reconnection and on-demand checksum checks. Matching a checksum does not establish disc timing.|S VaultRecoveryPanel, DiscVerification|
|Screenshot shortcut / capture|FUNCTIONAL DEFECT|Use actual surface frame and clipped Libretro aperture, opaque pixels, bounded uniform-frame retry and stale-frame rejection. Native surfaces retain their own composite. No window fallback. Actual Vita and PS2 output pending.|S GameplayCapture|
|Screenshots / gallery / viewer|FUNCTIONAL DEFECT|Replace fixed Vita aspect, infer legacy labels only on unique matches, use sampled PNG reads, console and game filters, clearable empty state, full-size viewer, export, explicit share and confirmed deletion. No file deletion during preview.|N earlier-photos and photos|
|CARTLINK management / assignment / search|ACCEPTED|Keep trusted origins, permissions, assignment and manual game selection. Retain offline and unavailable states.|R cartlink-management|
|PokeDeck / PokéCartDex|ACCEPTED|Keep search, battle cards and optional supported local game context.|R cartlink-pinned, deck|
|FIGHTDEX|INCOMPLETE|Preserve accepted basic and training pins. Outstanding provider edition or search failures remain separate.|R fightdex-Basic and Punch|
|SplitRecord / Arcade Scores|ACCEPTED|Preserve timers, splits and scoring actions on assigned cartridges.|R mini, arcade-pin|
|TrackRecords / DeckBench|ACCEPTED|Retain race, schematic, resource and turn controls.|R tr, deck|
|Custom packs / permissions / dashboards|ACCEPTED|Keep local data, optional capabilities and existing instrument state. No provider reinstall or export change.|R open-native|
|Micro / Mini / docked / floating / full|ACCEPTED|Retain explicit focus, paging, tool actions and return to game without adding global input listeners.|R mini, cartlink-floating and docked|
|SAFESAVE / import and export|ACCEPTED|Review target preview, ownership, conflict, backup, cancel and receipt. Keep states distinct from native saves.|R safesave-centre, import-review|
|SAFESAVE_LIBRARY / unassigned / transfers|ACCEPTED|Review destination and keep-unassigned paths. Preserve restore and backup recovery.|R stage3b-safesave|
|Native console storage / VMU|ACCEPTED|Keep slot review, HCSAVE and checksum-eligible link repair. Never infer ownership from A1 alone.|R safesave-native-storage|
|PROFILES / picker / manager / edit / removal|ACCEPTED|Retain manager gate, new and existing player identity, review and removal receipts. Preserve separate histories.|R d01, profiles|
|JUNIOR_PLAYROOM / approvals|ACCEPTED|Preserve approved-only view, empty request and restricted navigation.|R junior-playroom, profiles-junior|
|Studio CS01–04|ACCEPTED|Home, quick editions, designer collections and details retain previews before apply.|R studio-cs01–03|
|Studio CS05–07|ACCEPTED|Creator, full preview and saved designs retain edits, cancellation, restore and removal.|R studio-cs05, cs07, studio-full-preview|
|Studio CS08–10|ACCEPTED|CARTY, banners, contrast and reduced motion stay in existing theme hierarchy.|R studio-cs08–10|
|Gameplay / touch / shortcuts / focus|ACCEPTED|GripARC, PivotArc, controller assignments, dual-screen and capture seating preserved. Uphold two-player Wii U and DS landscape acceptance.|R universal-controls and xbox-controls|
|Game Menu / Controls / Appearance|ACCEPTED|Keep per-game overrides, borders and supported control layout, save-state, exit and recovery paths.|R menu-Appearance, xbox-main|
|SETTINGS_DISPLAY / in-game Display|FUNCTIONAL DEFECT|Explicit aspect locks and Auto are separate. Verify maximum fit and pointer alignment on the phone.|R menu-Display, S native fixture|
|Graphics / widescreen / resolution|FUNCTIONAL DEFECT|Clarify restart, separate geometry and patch, expose evidence under Advanced. Preserve Flycast defaults.|R menu-Graphics, S #504|
|Audio / routing|INCOMPLETE|Keep current controls. Wii U metallic audio #366 needs matched-scene evidence.|S SharedGameMenu|
|SETTINGS / SETTINGS_SUPPORTED_GAMES|ACCEPTED|Keep setup links, system guidance, permissions and Help. No new primary destination.|R settings, S SupportedGamesScreen|
|SETTINGS_LAYOUT / SETTINGS_INPUT_DEVICES|ACCEPTED|Preserve PivotArc and device, binding and shortcut screens. Native 3DS motion #365 remains separate.|S PivotArcSettingsScreen, InputDevicesSettingsScreen|
|SETTINGS_SMARTVISUAL / SETTINGS_CORES_SELECTION|ACCEPTED|Preserve effects and engine eligibility. Do not conflate effects and resolution.|R smartvisual-surrounds|
|SETTINGS_SAVE_SYNC|ACCEPTED|Keep sync permissions and recovery distinct from backup restore.|S SaveSyncSettingsScreen|
|SETTINGS_ADVANCED / engine report|POLISH REQUIRED|Added on-demand geometry and projection evidence. Keep performance collection opt-in and file paths private.|R xbox-advanced, S LibretroEngineReport|
|Support / crash / problem report|ACCEPTED|Retain preview, opt-in diagnostics, compact recovery and report actions.|R support-landing, recovery and report|
|HELP_CENTRE / contextual Help|FUNCTIONAL DEFECT|Independent article scroll, preserved results position, multi-term search, empty-result reset, related links and direct topics. See FAQ matrix.|N help-centre|
|TV / external launcher / specialist activities|INCOMPLETE|TV settings, game and input binding, folder picker, CIA and WAD installers, relaunch, native recovery and gated debug probes retain their entry conditions. Separate TV remote and device checks remain outstanding.|S manifests|

## Physical handoff and retained work

1. Pokémon XD, same scene and screen size. Set 4:3, disable both effects. Compare native, 2× and 3× after reopening each, including menu transitions, rotation, fullscreen, touch controls, background and resume. Compare Advanced quad, framebuffer, callback and options.
2. On matching media, save in-game first. Compare unpatched and patched fixed-camera lateral scene content at the same height. Inspect submitted state and the guest word if GXXE01. Disable, reopen and compare again. Test Auto separately.
3. Short regression samples only on Double Dash, Metroid Prime, Soulcalibur and Mario Kart Wii Deluxe X for screen fit and input. No repeat of accepted full campaigns.
4. On existing portraits compare Smart Fit, Original and Fill. Position, save, reopen and reset. Check scroll on a large Shelf. Capture Vita and Rumble Roses in motion, verify old previews, console filtering, export, sharing and delete cancellation. Check GEM navigation, actual rating order and distinct player histories with a pad and large text.

Open #329 items include Vita, #493, #366, #473, #365, Xbox 360 including #295, remaining FIGHTDEX reports and previously unverified work. Preserve prior accepted checks including CARTPATCH, PSP, DS, Xbox, Wii U multiplayer, Dreamcast recovery, Riivolution controls, Sonic & All-Stars, OutRun and existing pins. No Hyrule Warriors or OutRun owner gate. No redesign proposal or automatic merge.
