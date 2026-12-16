# CARTDECK — Master product and delivery roadmap

## 15 December 2026 — FINISH-QA-02 (Console Management, Product Presentation & Integrated Help Centre)

Completes all nine player-facing product packages (`FINISH-QA-02A`–`02I`) on `engineering/cartdeck-unified` (Draft PR #471) over checkpoint `cb8d4f8c18af2683cfecd5aaaa442511d34b3138`, retaining all intervening `PS-TECH-01A/B/C` and `PS-TECH-02A/B` commits and all `FINISH-QA-01` deliverables:

| Package | Delivered scope & automated verification |
| --- | --- |
| **FINISH-QA-02A / 02F (Unified console management & shared readiness)** | Established shared four-tab console management architecture (**Overview**, **Setup**, **Games**, **Advanced**), independent status authorities (`Experimental` vs `Enabled`/`Disabled`, engine availability, firmware/font readiness, catalogue outcome), 13 typed `ConsoleReadinessState` values, real stage/determinate progress cards (`ConsoleReadinessComponents.kt`), and stage-aware `CartdeckLoadingScreen`. |
| **FINISH-QA-02B / 02C / 02D (PlayStation Vita setup, `STORAGE_LOCK` recovery & games)** | Upgraded `VitaManagement.kt` into the authoritative four-tab Vita destination (eliminating redirect to general BIOS Management). Added 7-step ordered setup with separate **Main system firmware (`PSVUPDAT.PUP`)** and **System fonts (`PSP2UPDAT.PUP`)** cards and verified acquisition register (`ConsoleFirmwareSources.kt`). Built structured `STORAGE_LOCK` / `IllegalStateException` failure presentation ("Vita storage could not be accessed.") preserving exact diagnostic receipts for `PS-TECH`, safe retry, engine check, and Support reporting without destructive lock/storage deletion. Added complete VPK/ZIP/PKG install journey, 7 distinct installed-title refresh states (never showing `—` or `0` on failed/unperformed refresh), and retained-catalogue display on failure. |
| **FINISH-QA-02E (PlayStation 3 setup & launch recovery)** | Upgraded `Ps3Management.kt` into the four-tab unified PS3 destination using real engine names (**ARMSX3**, **RPCS3 Libretro** — removing Option 1/Option 2 labels) and direct independent firmware preparation without launching a commercial game. Created dedicated `Ps3SetupAndRecoveryScreen` (`Ps3RecoveryScreen.kt`) wired into `Ps3RuntimeActivity.kt` so setup and failed launches never display inappropriate `Resume` or `Save & Load` gameplay controls. |
| **FINISH-QA-02G (System navigation consolidation)** | Added authoritative `MainRoute.CONSOLE_VITA`, `MainRoute.CONSOLE_PS3`, and `MainRoute.HELP_CENTRE` routes; consolidated `CartvaultScreen.kt`, `BiosSettingsScreen.kt` (removing redundant inline Vita/PS3 installers), and `SettingsScreen.kt` (routing directly to Help Centre and dedicated console destinations). |
| **FINISH-QA-02H / 02I (Offline native Help Centre & contextual Help)** | Created authoritative offline application-bundled catalogue (`HelpCentreCatalog.kt`: 91 verified articles across 8 categories), searchable native Compose `HelpCentreScreen.kt` with common setup tasks, related articles and functional in-app destination actions, standalone `HelpCentreActivity.kt` (preserving gameplay sessions from Game Menu / Controller settings / Customisation Studio), and unified `SupportActivity` FAQ backing. Wired contextual Help across all 15 product destinations via `MainTopBar` and screen headers. |

**Automated verification:** Verified via `FinishQa02VerificationTest` (7 journey & visual suites covering portrait, landscape, high contrast, `1.35×` font scale, Thunder, Velocity / Cobalt, Orbital / Vanguard, Ember Carbon, and Original), `SupportVisualComplianceVerificationTest`, `Stage3BTo3DVerificationTest`, `CartdeckChromeTest`, all `FinishQa01*` suites, whole-repository `ktlintCheck`, and connected ARM64 APK CI gates.

**Explicit PS-TECH dependencies (separate technical programme, NOT claimed resolved by UI fixtures):** Native `STORAGE_LOCK` acquisition/release root cause (`IllegalStateException`), stale Vita session ownership, native Vita3K firmware/font extraction & installed-title discovery, PS3 guest boot/Vulkan rendering stability, and physical PlayStation gameplay acceptance remain owned by `PS-TECH`. Both PS3 and PlayStation Vita remain **Experimental** until physical acceptance completes.

**Protected boundaries preserved:** PC, Wine, DOSBox Pure, CARTMOD, ROM modification and Showcase remain retired. PR #471 description reconciled to remove obsolete PC/Wine/DOSBox/Shandalar acceptance gates while retaining historical records for provenance.

## 14 December 2026 — FINISH-QA-01 (Consolidated Owner Acceptance Corrections)

Delivers all five owner-approved physical-acceptance correction packages on `engineering/cartdeck-unified` (PR #471) over baseline `f795534af890846bc337b6737b78cd4190def6d0` (alongside integrated `PS-TECH-01A/B/C` firmware diagnostics):

| Package | Delivered scope & automated verification |
| --- | --- |
| **FINISH-QA-01A (Universal CART visual integrity)** | Established single coordinate authority (`CartridgeFrontSpec` 320×390, `CartridgeSpineSpec` 94×340) and surface-specific WCAG contrast resolution (`resolveCartridgeVisualPalette`) in `Cartridge.kt` / `CartridgePainter.kt`. Eliminated label/artwork overlap across front and spine cartridges, added dedicated recessed Title + Console Badge information plate, preserved cover artwork aspect ratios without recolouring, and refined `Velocity / Cobalt` colour allocation (`CartdeckApprovedCatalogue.kt`). Verified across all 12 factory editions, 15 Designer collections and high contrast via `FinishQa01CartridgeIntegrityTest` and `ShelfFacingRenderTest`. |
| **FINISH-QA-01B (Customisation Studio usability)** | Separated Full Preview surface chips (`Shelf` / `Handheld` / `Application`) from orientation chips (`Portrait` / `Landscape`) with single-line non-wrapping layout; upgraded `CartdeckConsoleHardwarePreview` to render authentic CARTDECK Portrait and Landscape gameplay housing geometry; updated Studio draft persistence so edition/collection selection updates draft without closing Studio, **Apply** persists and stays inside Studio while updating the saved baseline, **Cancel** discards unapplied edits cleanly, **Close** exits (confirming if dirty), and **Back** steps cleanly out of nested destinations. Verified via `FinishQa01StudioUsabilityTest` and `CustomisationStudioVerificationTest`. |
| **FINISH-QA-01C (Compact Shelf interface)** | Consolidated Add Cartridges, Continue, Shelf Tools and floating Filters into `CompactShelfActionBar` immediately below Shelf categories with four accessible (`48dp`) actions (**Add**, **Continue**, **Filter**, **Manage Shelf**). Renamed Shelf Tools → **Manage Shelf** (menu: **Arrange Shelf**, **Refresh Library**, **Customisation Studio**) and Shelf appearance → **Customisation Studio**. Removed floating Filters pill and standalone Continue row. Verified via `FinishQa01CompactShelfTest`, `CartdeckChromeTest` and `CartridgeExperienceTest`. |
| **FINISH-QA-01D (CARTLINK brand identity)** | Created original 24dp native vector brand mark (`cartdeck_brand_cartlink.xml`: two interlocking miniature CART silhouettes joined by a central connection bridge) inheriting active appearance palette, selected/focused states and high contrast. Applied across bottom navigation, header, gameplay shortcut, Game Menu, Xbox/native Game Menu, companion management, cartridge management and Support without altering genuine controller-management icons. |
| **FINISH-QA-01E (Universal CARTLINK companion interface)** | Refactored CARTLINK into a reusable companion-independent host (`CartlinkRegistry.kt`, `CartlinkSession.kt`, `CartlinkOverlay.kt`, `CompanionResources.kt`) with PokeDeck as the first registered companion. Removed title-regex gating so any cartridge (including renamed builds or missing metadata) can access CARTLINK from the Game Menu or default-enabled gameplay shortcut (`CartlinkPreferencesStore` with per-player + per-cartridge + per-companion persistence and legacy migration). Implemented shared **Panel**, **Full screen** (preserving WebView session without unmount), **Pinned** (native drag/size/opacity/lock/hide/unpin/reopen), **Docked** (themed landscape/portrait region with fallback) and **Closed** presentation modes, plus bounded versioned v1/v2 structured reference protocol (backward-compatible with live PokeDeck v1 while supporting generic v2 attributes/lists/tables/move sequences). Preserved JUNIOR embedded-only Manager approval, origin/nonce/payload validation and paused native companion hosting (`XboxGameMenu`). Verified via `FinishQa01CartlinkVerificationTest` and `Stage3BTo3DVerificationTest`. Note: `safetyblade/pokecartdex` was outside the project GitHub token scope; PokeDeck standalone remains untouched and fully compatible via the v1/v2 adapter. |

**Protected boundaries preserved:** PC, Wine, DOSBox Pure, CARTMOD, ROM modification, Showcase and independent game promotion remain retired. PS3 and PlayStation Vita remain **Experimental** (disabled by default). No new consoles, emulator engines, marketplaces or extra companions were added.

**Physical-device acceptance still required:** Live ARM64 upgrade install over prior signed APK, visual inspection of Velocity / Cobalt and other editions on handset, Studio Apply/Cancel/Close/Back and Portrait/Landscape Full Preview on compact displays, Compact Shelf touch & controller reachability, live PokeDeck Panel/Full-Screen/Pinned/Docked gameplay continuity + input release + audio focus across standard/MotionARC/GripARC/PivotARC/external controllers, plus prior Completion Run 001 physical items (Wii U 2P, Select mapping, Vercel Support submission, PS3/Vita firmware + play).

## 14 December 2026 — AntiGravity Completion Run 001 (feature-complete delivery checkpoint)

Consolidates CUSTOM-05, CUSTOM-05B and residual product completion work on `engineering/cartdeck-unified` (PR #471) following recovery checkpoint `a275d5c1bcc56e45c0bbc2e9fd4a895b8822b1c0`. Feature development is frozen pending owner physical-device acceptance, defect correction, performance optimisation and release preparation.

| Package | Delivered scope & automated verification |
| --- | --- |
| **CUSTOM-05B (Expanded CARTY)** | Integrated `design/custom-04b/` native Compose vectors (`CartyExpansionVectors.kt`): 10 bodies, 12 expressions, 20 colourways (`Thunder #FFDA24`), 20 accessories (rear/front planes), 24 decals, 12 backgrounds, 24 illustrated icons, 16 JUNIOR presets, 15 Standard presets (56 new vector layers + 21 new presets). Preserves legacy Commission 004 bitmaps, `cart-v1` codec, saved recipes and profile permissions. Verified via `MiniatureCartComponentsTest`. |
| **CUSTOM-05 (Customisation Studio)** | Implemented unified Studio (`CS-01`–`CS-10`) in `CustomisationStudio.kt` over the single shared `ShelfAppearance` / `ShelfStore` / `CartdeckAppearanceResolver` / `CartridgeLibraryTheme` authority: Quick (12 factory editions), Designer (15 collections + details), Creator (6 domains, 11 static finishes, 22 vector patterns/engravings, lighting), live Shelf/Handheld/Application previews, personal named designs (create/duplicate/rename/edit/apply/cancel/delete/reset), integrated CARTY & 12 Player Banners, independent Accessibility overrides, live-themed Studio chrome, Thunder electric-yellow `#FFDA24` hardware + dark `#211E16` app UI, and Settings/Profiles/Shelf Tools/Gameplay entry points. Verified via `CartdeckSurfaceDesignTest`, `ShelfLayoutTest`, and `CustomisationStudioVerificationTest`. |
| **Appearance & usability** | Dynamic light/dark edge-to-edge system bars; `CartridgeLibraryTheme` / `GameMenuTheme` applied across standalone emulator activities (Xbox, Xbox 360, PS2 ARMSX2, Wii U Cemu, PS3, Vita, gamepad binding, relaunch), `CartdeckLoadingScreen`, and `JuniorPlayroomScreen`; removed debug-looking strings from normal player menus. |
| **CARTLINK** | Added Manager-controlled JUNIOR companion toggle (off by default, embedded-only without external browser escape), full title/displayName/fileName Pokémon matching, Gen 1–7 inference, expanded full-width `Consult` view, phone portrait/landscape Docked mode, draggable collapsed handle, continuous opacity slider, and `CompanionState` persistence across recreation. PokeDeck standalone web app preserved. |
| **Universal Restart Game** | Clears `GameSessionCheckpoint` on clean relaunch to prevent false crash recovery; added PS3 `PLAY_GAME_RESULT_LEANBACK` + `RELAUNCH` shutdown intent + conditional `cartdeck.reopen.engine`; guarded ARMSX2 `cartdeck.reopen` on clean shutdown; added controlled relaunch fallback if Libretro reset fails; added TV Libretro confirmation dialog. Verified via `test_restart_contract.py`. |
| **PS3 & PlayStation Vita** | Added PlayStation Support official firmware link, `SCEUF` `.pup` header validation, and single Manager auth per install in `VitaManagement`; added top-level PlayStation 3 destination tile in `CartvaultScreen`; fixed dual-engine PS3 readiness & optional Manager auth in `Ps3Management`; surfaced actionable Vita launch error messages. Both remain **Experimental**, off by default. |
| **SafeSave** | Generalised pre-first-launch shared SRAM binding (`newSharedBatteryDestination` / `isNewSharedBatteryAssignment`) beyond GBA across libretro SRAM consoles; enabled same-cartridge `.cartsave` battery restores across app version bumps; wired `Keep unassigned` action + metadata labels + delete in Unassigned Backups; removed hardcoded PSP root assumption from `SafeSaveRestoreExecutor`. Verified with synthetic multi-format fixtures in `ProductCompletionRegressionTest` and existing SafeSave suites. |
| **Controllers** | Enabled Wii U simultaneous 2-player capacity (`CEMU_VULKAN -> 2` + `GameplayControllerPresence(maxPorts = 2)` clamping); prevented real gamepad Select/Back (`KEYCODE_BACK`) from interrupting or exiting mapping across `NativeControllerMappingSession`, `GameMenuActivity`, `GamePadBindingActivity`, and `GamePadShortcutBindingActivity`; fixed missing `.await()` in `InputBindingUpdater`. MotionARC, GripARC and PivotARC preserved. |
| **Support (App + Intake)** | Fixed blank optional description HTTP 400 rejection on both Android (`SupportReport.withPlayerDetails`) and Vercel intake ([Cartdeck-Support-Intake PR #5](https://github.com/safetyblade/Cartdeck-Support-Intake/pull/5), CI verified); added 512-char caps, ZIP entry inflation cap, intake errorStream parsing, and permanent 4xx non-retry handling. |

**Protected boundaries preserved:** PC, Wine, DOSBox Pure, CARTMOD, ROM modification, Showcase and independent game promotion remain retired. No new consoles, emulator engines or external runtimes were introduced.

**Physical-device acceptance still required (not replaced by CI/Robolectric):** Live on-device ARM64 upgrade install over prior signed APK, save/profile retention, physical gamepad Select/Back mapping and Wii U 2-player play, live PokeDeck Consult/Pin/Dock on-device, live Vercel support submission after PR #5 deploys, PS3/Vita physical firmware + title + save verification, and GripARC / PivotARC / MotionARC handset validation.

## 14 December 2026 — Customisation Studio checkpoint (historical)

Recovery point [2dccc6ef4](https://github.com/safetyblade/ROMMachine/commit/2dccc6ef432861702564552e1943bf4dfa27fe16) includes CARTLINK, appearance persistence, setup and restart. [Verified ARM64 APK](https://github.com/safetyblade/ROMMachine/actions/runs/49211916377/artifacts/16717984788) is 305,460,573 bytes. [Product screens](https://github.com/safetyblade/ROMMachine/actions/runs/49211916423). PokeDeck main d3634ca. Physical acceptance remains open.

1. Preserve CUSTOM-02, CUSTOM-03, CUSTOM-03B and CUSTOM-04 designs and the existing player-specific appearance store.
2. CUSTOM-04B asset production uses the approved [CARTY masters](../../design/custom-04b/README.md). Extract stable named components and catalogues before Android integration.
3. CUSTOM-05 and CUSTOM-05B share one integration branch and one upgrade APK. Follow the [Studio handoff](../../design/custom-04/README.md), including Quick, Designer and Creator, and extend the native CARTY picker without changing saved cart-v1 names, profile IDs or permissions. Verify every layer, mixed recipes, presets, profile switching, compact and large surfaces, and JUNIOR approval.

## 14 December 2026 — CARTLINK & POLISH-FINAL-01 (controlling owner decision)

This entry supersedes earlier product directions. PC, Wine, DOSBox Pure, CARTMOD, ROM modification, Showcase and independent game promotion are retired. Ring Trials and other Vowmarked Studios games stay independent. Retain console engines and cartridge progress. The baseline is [e1827e17c](https://github.com/safetyblade/ROMMachine/actions/runs/49179900895), 305,387,145 APK bytes.

| Area | Implementation and release evidence |
| --- | --- |
| CL-03–05 | [Companion contract](CARTLINK-01_FEASIBILITY.md). PokeDeck remains free and standalone. Verify the game menu, shortcut, manual generation, consult, pin, view changes and return on hardware. |
| POL-01–02 | One shared Shelf layout with player-specific appearance choices. Product palettes inherit Original and explicitly chosen designs. Exercise profile switching, restoration and independent hosts. |
| POL-03–04 | BIOS guides system files. CARTVAULT installs games and licences. Both PS3 engines and Vita remain **Experimental**, off by default pending Manager opt-in. No change to other consoles' automatic setup. |
| POL-05–06 | Confirmed restart uses the existing core reset or native exit and fresh relaunch. Test each engine for input release, save retention, process exclusion, failure recovery and retained settings. |
| POL-07–08 | Check the product screen artifacts, Android suite and signed ARM64 package. Record performance only from instrumented play. DEX instruction totals exclude shared code, resources, compression and tables. |

Promotion requires physical evidence for setup, first visible frame, controls, gameplay, saves, process restart and recovery. Verify PS3 installation independently per engine. A selected PUP is pending. Verify both Vita firmware and fonts, package and licence retry, Shelf discovery and a real save round trip. No emulator expansion or permanent retirement is authorised.

## 13 December 2026 — Product finishing run (historical)

Supersedes every earlier active PC/DOS/Wine and CARTMOD instruction below. Historical material remains for provenance only. Ring Trials and related creative work transfer to independent Vowmarked Studios under Roxanne; no CARTDECK dependency or mandatory inclusion. CARTLINK replaces CARTMOD; PokeDeck remains a free standalone web application. No new engine expansion.

Baseline: PR #471, b03770850c0c462051eac8cb39341db048a3cce3, [successful canonical APK](https://github.com/safetyblade/ROMMachine/actions/runs/49082877103), artifact 16663808801. Vita compile, product screens and Citra maintenance passed; physical Vita/PS3 acceptance remains open. PC real Shandalar packaging failed and is retired, not a completion gate.

| Order | Work package | Required exit |
| --- | --- | --- |
| 1 | RET-01 PC + CARTMOD retirement | Preserve rollback/source and user data; remove Wine/DOSBox payloads, PC routes/scanning/setup/DeviceFit/active CI and CARTMOD maker/ROM modification product routes. Preserve unrelated CARTVAULT storage and supported cartridge playback. Existing PC data remains exportable/removable with explicit consent; no destructive migration. Measure exact APK/install footprint before/after. |
| 2 | PS3-FINAL | One themed firmware setup in BIOS, select PUP once and independently prepare/verify each compatible engine; preserve profiles and engine storage. Correct native boot, renderer, menu and diagnostic lifecycle; lightweight compatible title on each engine then Crysis 3 regression. |
| 3 | VITA-FINAL | Physical firmware/fonts, VPK/ZIP/PKG licence recovery, Shelf launch, controls/front/rear, rotation, SmartVisual, native save/reopen, SafeSave and return to Shelf. Fix failures only. |
| 4 | SAVE-04 | Inspect unassigned .cartsave, explicit compatible target assignment across UUID/revision, backup existing progress, checksum and restore, Launch Fresh as appropriate. Pokemon Fantasma regression; no assumed state portability. |
| 5 | PROF-UX-02 / CARTY | Finish approved profile identity/customisation and child-friendly flow; protected Owner/Manager, JUNIOR, shared save fallback where isolation unsupported. Preserve existing assets and appearance. |
| 6 | CARTLINK-01/02 | Bounded first-party companion feasibility and proof, then replace CARTMOD navigation with lightweight registry/Showcase and PokeDeck companion only if proof passes. See [technical assessment](CARTLINK-01_FEASIBILITY.md). Preserve free standalone web/PWA; no mandatory new runtime/backend. If proof fails, ship simple Showcase links or defer companion rather than block core product. |
| 7 | FINISH-QA / PERF / release | Resolve current owner blockers (support Vercel delivery, Wii U two-controller play, mapping Select exit, outstanding legacy console regressions); reconcile existing acceptance ledger, test upgrade/signing/save retention, measure default frame pacing/input latency/footprint, one canonical APK, Marcus and owner acceptance before release. |

Next reset: implement in this order on existing integration branch; commit incrementally, reuse existing approved designs, no repeated broad audits or new feature commissions. Distinguish source, CI and device acceptance. Preserve all supported console engines, existing saves, cartridge UUIDs, signatures and licensing records. No new Windows/DOS or CARTMOD development. Do not merge failing gates. Physical-only blockers must be explicitly recorded, not treated as passes.

## 12 December 2026 — Unified Application and Console Integration

Jonathan authorised work on the canonical CARTDECK application while Shandalar device acceptance proceeds independently. The engineering branch carries forward the promoted integration baseline, approved D01 artwork and PC-FINAL. The canonical engineering build uses the standard package and signing path. Existing native component checks remain available to reproduce and verify their inputs.

| Work | Current checkpoint |
| --- | --- |
| UNI-01 / PC-REJOIN | Source integrates the pinned Wine and DOSBox Pure payloads in standard packaging. Exact APK and physical upgrade evidence are required before replacing existing owner-test delivery. |
| PS3-ACT | Jonathan cleared PS3 for the standard development APK. The restricted APK paths are retired. Verified runtime behaviour remains open. |
| VITA-02 / VITA-03 | Pinned upstream Android ARM64 component verification is in progress. Embedding, product integration and physical acceptance remain open. |
| UNI-04 / UNI-05 | One all-engine engineering APK remains the acceptance gate. Physical Shandalar play, save and resume control PC-FINAL acceptance. CARTMOD is a separate commission. |

See the [Product Completion Register](PRODUCT_COMPLETION_REGISTER.md#commission-005--unified-application-and-console-integration) for source reconciliation and device checks.

## 20 November 2026 — UNI owner acceptance and Cassia SIGNATURE

- UNI-C portrait and landscape visual hardware accepted on device. Small duplicate purple lower landscape seam is non-blocking; remove it without moving video/control geometry.
- UNI-D3/D4/D5 active: group-preserving GripArc, PivotArc combined modes, adaptive sizing and full device/console matrix; existing GripArc #135 blocker remains until owner/Marcus physical acceptance.
- Cassia-approved SIGNATURE is **additive** UNI global branding plus a separate premium appearance. Midnight `#13131A`, neon pink `#FF4FA3`, electric cyan `#19F5DA`; app icon, launch/loading and global brand updated in its own implementation lane. Original and other editions remain. [Approved brand brief](../design/UNI-SIGNATURE-01-BRIEF.md). Not yet implemented in app source.



## 17 November 2026 — CONTROLLING PC-00 / REL-ENG owner decisions

**Bundled release:** CARTDECK includes **all approved, licence-cleared emulators within the app**. No runtime is installed through a separate emulator download or third-party app. At release Settings links to a **separate open-source emulator-only source/build repository** for the assembled engine technologies, **not** a CARTDECK engine downloader. [REL-ENG-01 #307](https://github.com/safetyblade/ROMMachine/issues/307) controls source/binary provenance and release; that separate repository does not independently fulfil applicable GPL app/host corresponding-source obligations.

**PC direction:** GameNative and all external gaming-storefront/sign-on integration **removed** from active engineering. Preserve the ability to run **locally imported Windows EXE/game installers** using embedded, compatible Wine/Box64/FEX/Hangover runtimes, with Winlator/MiceWine as technical source references only. Focus first on legacy PC: DOSBox Pure, DOSBox-X feasibility, Windows 3.x/95/98 and selective XP, original PC optical images and installation workflow. **Shandalar (MicroProse Magic 1997)** is the first real PC game test; DOSBox Pure first, Wine fallback.

| Lane | Scope | State |
| --- | --- | --- |
| [PC-00 #299](https://github.com/safetyblade/ROMMachine/issues/299) | Independent PC integration programme | Controlling |
| [PC-01 #300](https://github.com/safetyblade/ROMMachine/issues/300) | Local Win32/Win64 game execution and integrated compatibility technology | Research |
| [PC-02 #301](https://github.com/safetyblade/ROMMachine/issues/301) | Original PC CD, DOS/Win9x guest installers and execution | Research |
| [PC-03 #302](https://github.com/safetyblade/ROMMachine/issues/302) | Bundled runtime, cartridge, menu, profiles/Junior and SafeSave | Design |
| [PC-04 #305](https://github.com/safetyblade/ROMMachine/issues/305), [EXP-95 #195](https://github.com/safetyblade/ROMMachine/issues/195) | Shandalar-first protected [draft PR #306](https://github.com/safetyblade/ROMMachine/pull/306) | Source/native audit authored; no Win95/gameplay PASS |
| [REL-ENG-01 #307](https://github.com/safetyblade/ROMMachine/issues/307) | Engine-only open-source repository/build release and future in-app Settings link | Release design; repo not created |

**PC gates:** PC-R0 actual DOSBox Pure/native core audit → R1 licence/ABI candidates → R2 integrated engine/rights architecture → R3 game installer/media/input/profile/save UX → R4 lawful Shandalar test and hardware QA → R5 owner GO/NO-GO. **No engine binaries, APKs, repo publication, guest game or physical PASS** authorised by this roadmap correction.

**Protected:** PERF #60, PS3 #297, Wii U #296, X360 #295; GC-01 #262 / PR #294; selective CI-01, all existing consoles, library/Room/save identity, signing and rollback. Source detail: [PC-00 charter](../research/pc/PC00_LANE_CHARTER_AND_FEASIBILITY_GATES.md).

---

**Authoritative current checkpoint: 13 November 2026 · v2.6**
**Owner:** Jonathan Prestwich · **Project Director:** Cassia Rowan · **Design:** Sienna Vale · **Engineering:** Elliot Shaw · **Architecture:** Daniel Mercer · **QA:** Marcus Reid
**Controlled primary roadmap:** [CARTDECK Product & Delivery Roadmap v2.6 (Drive)](https://docs.google.com/document/d/1wlURBkCoASXTAOFbXrNQWzODEbnVuMJBUz4l68Vac4Q/edit)
**Repository:** `safetyblade/ROMMachine` · source checkpoint `master a0f3a1eed0a87700cc1c640a4d65a21d2f97482f`.
**Purpose of this file:** short, current engineering mirror of the controlled Drive roadmap. Older logs and issue conversations remain historical evidence. Update this summary whenever owner physical test outcomes supersede earlier source claims.

> **RELEASE BLOCKER — GRIPARC STILL FAILING.** The two owner screenshots from 13 November show **Standard + GripArc** (GBA and PS2-class), NOT PivotArc + GripArc. Standard + GripArc draws and the owner says the buttons work, but housing is too big and required native controls disappear when other consoles load. **PivotArc + GripArc does not work on the owner's handset**. Neither combined mode has complete device acceptance. Merged source PR #157 is not a PASS; [#135](https://github.com/safetyblade/ROMMachine/issues/135) remains open and BLOCKING.

## 1. Delivery board — source status and acceptance truth

| Lane | Owner decision / goal | Source milestone | What is still open / proof needed |
| --- | --- | --- | --- |
| **GripArc V2.2 — BLOCKER** [#135](https://github.com/safetyblade/ROMMachine/issues/135) | Slim *italic GripArc* premium L; only slight native console control displacement, no missing buttons; both Standard+ and PivotArc+ safe | Joint solver #152 and compact native inventory #157 MERGED | **FAIL** PivotArc+GripArc on handset; Standard+GripArc partial render/buttons only, too large; other console native buttons disappear. Needs owner/Marcus matrix |
| **Tablet and TV UX** [#162](https://github.com/safetyblade/ROMMachine/issues/162), [#165](https://github.com/safetyblade/ROMMachine/issues/165), [#166](https://github.com/safetyblade/ROMMachine/issues/166) | Responsive tablet menus and TV 10-foot library/settings, remote/gamepad focus, no touchscreen buttons on TV | Screen/eligibility policy and MENU button #163 MERGED | Full tablet layouts, branded TV focus/navigation, basic TV remote menu path and actual hardware QA **NOT ACCEPTED** |
| **Actual fullscreen video / Native ratio** [#167](https://github.com/safetyblade/ROMMachine/issues/167) | TV & landscape **Fill** by default (stretch 4:3 if required; no crop), Native aspect option from controller/remote game menu, live switch | Display policy and initial touch/shell hiding #163 MERGED | Native LibretroDroid C++/JNI Fill vs Native renderer, persistence, portrait fullscreen choice and source-pixel tests **NOT IMPLEMENTED/ACCEPTED** |
| **Controller connected = buttonless fullscreen** [#162](https://github.com/safetyblade/ROMMachine/issues/162) | In fullscreen on all screen classes hide Standard/PivotArc/GripArc/button wells/shell when enabled gamepad connected; touch controls return on phone/tablet unplug; TV never overlays; remote remains accessible | Foundation #163 + #170 source MERGED | Physical connect/disconnect, DS/touch fallback, complete portrait/fullscreen UI/renderer and game-menu escape QA **OPEN** |
| **Modern Function Controls** [#172](https://github.com/safetyblade/ROMMachine/issues/172) and [#176–181](https://github.com/safetyblade/ROMMachine/issues/176) | Map original *game action* to physical modern control location based on console+genre+verified title, not just original letters; reversible profiles | Research/documentation PR #175 MERGED: 16 games / 44 proposed mappings | **NO runtime action resolver or general hardware QA**; controller normalizer, exact core key bridge, title identity, UI, catalogue and Marcus tests OPEN |
| **Shelf editing / reserved holes** [#183](https://github.com/safetyblade/ROMMachine/issues/183) | Remove all spaces, Auto-arrange A–Z and by console, Done/Tools/Undo; drag must not manufacture vacancies; retain intentional explicit spaces | #184 MERGED, lint-only repair #185 MERGED, hotfix branch source preflight PASS | Current merged-master integrated ARM64 APK and actual owner Remove/Undo/Sort/drag/rescan/restart acceptance **OPEN** |
| **Emulator & ROM quality** [#143](https://github.com/safetyblade/ROMMachine/issues/143), [#145–148](https://github.com/safetyblade/ROMMachine/issues/145) | Preserve Wii/Dreamcast known gameplay, recover PS2 native frame, Xbox no-white frame, support reliable multi-track/ROM and protected saves | PS2 JavaVM crash fix #182 MERGED; isolated Xbox diagnostics #168/#169/#171 MERGED | Owner PS2 new-build retest not confirmed; Xbox still white in prior owner report; ROM management / archive / library integrity independent open lanes |

**Evidence key:** `MERGED` = source present; `CI PASS` = specific run passed; `OWNER DEVICE PASS` = exact gameplay on a named APK verified; `MARCUS QA PASS` = independently documented. Never substitute one for another. As checked, [latest merged-master build #43413014935](https://github.com/safetyblade/ROMMachine/actions/runs/43413014935) was **in progress**, while the hotfix branch [#43412688553](https://github.com/safetyblade/ROMMachine/actions/runs/43412688553) passed **source preflight**, not the whole device gate.

## 2. GripArc V2.2 — PRIMARY RELEASE BLOCKER

**Actual owner observed (13 Nov):**
- Standard + GripArc **renders on device** and present GripArc buttons respond; render/input partial PASS only.
- Module still consumes too much space, especially its mostly empty right vertical leg and horizontal leg with G1-only.
- Changing to other consoles can **remove native game buttons**; this remains a failure regardless of PR #157 native-inventory test results.
- **PivotArc + GripArc did NOT fit/render as required**; no physical PASS. Previous claims of PivotArc device success are expressly superseded.
- No blanket G1–G4, left/right, Console/PS2/GC/DC, profile restore, theme or device-fit acceptance.

**Design target locked:** GripArc should be a compact physically attached premium **full L**; italic *GripArc* engraving and subtle CARTDECK lit/relief materials. Four stable G1–G4 button slots, 1–4 active, no ghost buttons, ≥48dp nonoverlapping real hit areas. Reserve smaller L dock first, slightly scale **visible** native controls, nudge original console controls only bounded up/away from dock (initial target 8–12% visual compactness, 10–24dp movement only if measured fit). Never rearrange into generic PlayStation grid. All genuine D-pads, face buttons, triggers, analogs, utilities, console seats and accents remain. Game aperture unchanged. Standard-only and PivotArc-only remain unchanged.

**Next focused fix:** reconcile runtime **active native controller inventory** for each actual selected console/core (PS1/PS2/PSP, GameCube, Dreamcast, GB/GBC/GBA, SNES, supported Wii/Xbox where applicable); detect & reject missing controls before drawing; fix PivotArc dock with Hold A/B, shoulders and utility; align artwork and touch regions; no changes to G button ownership/chords/saves or ROM/emulator launch paths. Deliver real owner device QA and Marcus sign-off. [Issue #135](https://github.com/safetyblade/ROMMachine/issues/135); per-cart ARC [#123](https://github.com/safetyblade/ROMMachine/issues/123), [#125](https://github.com/safetyblade/ROMMachine/issues/125).

**Exit gate:** Standard+GripArc right/left and PivotArc+GripArc right/left render and work on owner handset; no missing native buttons; G1–G4 input, chords, held releases, toggles, theme light, 48dp safe region, saved profiles and replay/reopen/install-over verified. If a device cannot safely support both, show a usable explicit fallback without silently changing saved preference. Until this gate: **FAIL / OPEN**.

## 3. Display / tablet / TV experience — OPEN

**Layouts:** Tablet medium window ≥600dp / expanded ≥840dp: CARTRIDGE shelf responsive panels, sorting, details, accessible setup and game menus; no phone UI inflated to ten-foot television. TV Leanback: focused cartridge cards, readable settings, remote D-pad/OK/Back, discoverable access to Game Menu even on a minimal remote and a controller. Connect/disconnect/multiplayer tested; TV remote is navigation rather than full gamepad.

**Gameplay:** TV always **no visual buttons/shell**, regardless of controller connection; paired physical pad can play a supported game and can always open menu. Fullscreen on ANY device with an enabled gameplay controller hides **all** virtual Standard/PivotArc/GripArc touch buttons and decorative device shell; when last pad disconnects on touchscreen phone/tablet, re-enable playable on-screen controls without restarting. Never automatically force portrait phone into fullscreen because of a pad; explicit portrait fullscreen selection and native shell default preserved.

**Video:** TV and non-DS landscape default actual **Fill entire display** (stretch 4:3 to 16:9 if required, no crop). Menu offers **Native aspect** without restarting or losing game state; native source proportions with bars. Fill must be implemented in LibretroDroid host GL/JNI, not just AndroidView geometry. Preserve native game controls and coordinate transforms.

**DS:** Nintendo DS/3DS dual-screen games **incompatible** with TV or landscape-fullscreen gameplay; clearly label this when opening, but preserve shelf listing, portrait handheld/tablet two-screen + stylus and all DS saves.

**Tracking:** [Parent #162](https://github.com/safetyblade/ROMMachine/issues/162), [Tablet #165](https://github.com/safetyblade/ROMMachine/issues/165), [TV #166](https://github.com/safetyblade/ROMMachine/issues/166), [Renderer #167](https://github.com/safetyblade/ROMMachine/issues/167). Source policy [PR #163](https://github.com/safetyblade/ROMMachine/pull/163) merged; full UX and real video scaling/device QA not complete.

## 4. INPUT-02 — action-based universal modern controllers — OPEN

**Goal:** the SAME **FUNCTION** uses familiar modern **PHYSICAL location** even if original console labelled the input differently. Modern bottom face = Jump in relevant platformers or primary Pass/Kick in verified football titles; Right Trigger = Accelerate and Left Trigger = Brake in approved racing profiles; L-stick = Steer (to digital D-pad only when game expects that).

**Critical counterexample:** SNES B = **JUMP** in *Super Mario World* → physical South, while SNES B = **ACCELERATE** in *Super Mario Kart* → physical RT. GBA Mario Kart A = Accelerate → RT emits actual GBA A, PS2 Gran Turismo 3 Cross = Accelerate → RT emits Cross; Dreamcast Crazy Taxi already uses native analog RT/LT. Never map `SNES B -> RT` or `GBA A -> RT` across all games.

**Controller physical normalizer:** Xbox 360-style, Switch Pro, supported PS3/DualShock and generic Android gamepads share SOUTH/EAST/WEST/NORTH, triggers/sticks/dpad/shoulders. Preserve correct Android→RetroPad conversion; controller device identity, remap preferences, 0..1 analog supported outputs, multiple ports, disconnect/press ownership, game MENU and Xbox/GC/DC/Wii unusual native inputs.

**Modes:** Console Authentic (safe fallback), Modern Function (player opt-in then **verified per-title/edition** mapping automatic), Custom (saved per-cartridge). Confirmed console+genre candidates are **explicit suggestions**, never silently imposed; current Game metadata lacks reliable genre/action semantics. Show labels and confidence; one-click Undo; digital RT->face key must hold/release with hysteresis, original face key accessible and no false analog claims. Profiles keyed to actual stable cartridge/game/region/core, not an inferred screenshot or raw filename.

**Research status:** [PR #175](https://github.com/safetyblade/ROMMachine/pull/175) MERGED documentation only; 16 game examples, 44 proposed mappings; [#172](https://github.com/safetyblade/ROMMachine/issues/172), [#176](https://github.com/safetyblade/ROMMachine/issues/176) source validation, [#177](https://github.com/safetyblade/ROMMachine/issues/177) physical normalizer, [#178](https://github.com/safetyblade/ROMMachine/issues/178) resolver, [#179](https://github.com/safetyblade/ROMMachine/issues/179) UI, [#180](https://github.com/safetyblade/ROMMachine/issues/180) catalogue, [#181](https://github.com/safetyblade/ROMMachine/issues/181) independent QA ALL remain OPEN. No new live action mapping has been accepted.

## 5. Shelf edit / cartridge library — MERGED SOURCE, OWNER QA OPEN

**Screenshot (13 Nov):** "Reserved" holes among games, text wraps. Root cause in `ShelfBoard` drag target: dropping into visual last-row columns persisted empty `ShelfCell()` slots; successful ROM cleanup removes game-linked cells but preserves explicit/reserved cells. [PR #184](https://github.com/safetyblade/ROMMachine/pull/184) merges:
- Edit toolbar **Done / Tools / Undo**, Tools for Add section, **Remove all empty spaces** (keep order), Auto-arrange **A–Z** and **by console** within original sections.
- No implicitly persisted vacancy when dragging onto visual padding; **Empty** label instead of multi-line Reserved.
- Explicit manually inserted spaces still permitted; standard library refresh does not silently wipe intentional holes.
- Atomic `ShelfStore` and existing Undo; no ROM, cartridge, game-progress/save, VMU or core modification.
- [PR #185](https://github.com/safetyblade/ROMMachine/pull/185) fixed source/test lint after early #184 merge and is merged.

**Remaining:** Integrated current-master APK complete build, owner phone Remove spaces/Undo/A-Z/by-console, drag-to-padding restart, actual cartridge removal/complete refresh, failed scan protection, install-over and no missing game/saves. Keep [#183](https://github.com/safetyblade/ROMMachine/issues/183) OPEN until demonstrated.

## 6. Parallel architecture and emulator recovery — preserve all working paths

- Historical owner Wii Mario Kart and Dreamcast Soul Calibur CDI gameplay are known regression anchors, **not** all-games support.
- PS2 Play! JavaVM native crash fix [PR #182](https://github.com/safetyblade/ROMMachine/pull/182) merged, but owner new-build playable first frames, controller and memory-card reopens still unverified.
- Xbox hakuX GPU/white frame owner fault remains a separate unresolved issue; merged instrumentation #168/#169/#171 does not certify game frames.
- Dreamcast full multi-track/descriptor support, original-console library, ROM management, import/delete/archive and save isolation keep independent issue scopes: [#143](https://github.com/safetyblade/ROMMachine/issues/143), [#145](https://github.com/safetyblade/ROMMachine/issues/145), [#146](https://github.com/safetyblade/ROMMachine/issues/146), [#147](https://github.com/safetyblade/ROMMachine/issues/147), [#148](https://github.com/safetyblade/ROMMachine/issues/148). Do not regress preservation and launcher/setup paths.

## 7. Cross-stream delivery and acceptance gates

| Gate | What is required |
| --- | --- |
| **G0 Baseline / rollback** | Exact integrated APK, package/signing, master commit, existing ROMs/library/saves, controller mappings, known working games; preserve install-over |
| **G1 Source correctness** | Native button inventory, layout fitter, screen class/render policy, control action evidence/title identity, safe shelf transformations; pure tests/fixtures |
| **G2 CI / APK** | Kotlin lint + unit + actual ARM64 native host/core packaging + final installable artifact from SAME source and engine versions; don't count only preflight |
| **G3 Owner device** | GripArc BOTH combined modes including PivotArc, no missing buttons, console-specific inputs; TV/landscape Fill vs Native with remote; controller hotplug; shelf actions and Undo; actual game action mapping on sampled titles |
| **G4 Marcus independent QA** | PASS/FAIL/NOT TESTED matrix including source SHA, APK SHA/version, device/OS, console/core/controller/pad, real gameplay frame/action, saves/reopen and theme/48dp/gesture clearances. Failed or untested remains OPEN |
| **Release** | Cassia/owner acceptance + architecture/licensing and release review; no forced cross-lane sequencing, no disabling working functionality to satisfy one feature |

**Execution recommendation:** GripArc's failed physical integration #135 is a live blocker and must not be lost in new feature work. In parallel, complete #167 native Fill, #165/166 tablet/TV focus, #176/177 control evidence + normalizer (catalogue parallel), and post-merge shelf #183 device QA. Advance other emulation/ROM lanes separately with rollback.

**Primary truth and update mechanism:** Drive v2.6 controls owner decisions; GitHub source and issue links give implementation/PR/CI status; actual owner/Marcus testing gives physical acceptance. Update both roadmap surfaces after any new device result—especially GripArc, which remains **FAILED** as of this checkpoint.

---

## 16 November 2026 — Junior / Universal Profiles / SafeSave product readiness addendum

**Roadmap location:** Future `Library & Player Experience` lane (does **not** pre-empt active GC-01/CI-01, emulation quality, GEM or other owner priorities). Controlled Drive product roadmap updated with equivalent requirements.

| ID | Feature | Gate / state |
| --- | --- | --- |
| [#289 PROF-01](https://github.com/safetyblade/ROMMachine/issues/289) | Console-style local profiles (Manager / Standard / Junior), shared canonical ROM collection, per-player hide/allowlist, explicit profile switch and permissions | Full design; implementation / physical gates pending |
| [#290 SAVE-01](https://github.com/safetyblade/ROMMachine/issues/290) | Profile-isolated save ownership, native engine memory cards, default legacy save adoption | Source audit and detailed contracts complete; per-engine proof pending |
| [#290 SAVE-02](https://github.com/safetyblade/ROMMachine/issues/290) | **SafeSave** save inventory, export/import/restore and copy for one game/player/every player including verified memory cards, all exclusions reported | Archive protocol and QA ready; not yet built |
| [#288 JR-01](https://github.com/safetyblade/ROMMachine/issues/288) | **CARTDECK Junior** — parent-authenticated allowlist and personal themes, exactly **one cartridge on screen**, touch swipe/controller next/previous across handheld/tablet/TV | Sienna interaction design and Daniel architecture ready; not yet built |
| [#293 SAVE-03](https://github.com/safetyblade/ROMMachine/issues/293) | Optional account-linked **SafeSave Vault**, saves-only: metadata DB + encrypted private object storage; no ROM/BIOS/firmware upload | Concept/architecture documented; backend and release separate approval |

**Readiness pack:**
- [JR-01 final screen, controller and parent workflow](../design/jr01/JR01_FINAL_SCREEN_INPUT_PARENT_CONTRACT.md)
- [Daniel's cross-cutting architecture](../architecture/jr01/JR01_PROFILES_SAFESAVE_ARCHITECTURE.md)
- [Source-level engine persistence and Google Drive sync audit](../architecture/jr01/ENGINE_SAVE_SOURCE_AUDIT_2026-11-16.md)
- [SafeSave V1 archive / import / export protocol](../architecture/jr01/SAFESAVE_FORMAT_AND_API_V1.md)
- [Sequenced implementation plan + 34 independent QA cases](jr01/JR01_SAFESAVE_IMPLEMENTATION_READINESS_AND_QA.md)

**Source baseline:** Current `master` inspected on 16 Nov has Room **v13** and `CartridgeSaveBinding`. User-installed Room/ROM/save/engine/appearance/CI compatibility requirements from #145 remain binding; any new migration uses *actual* branch HEAD and tested roll-forward. Existing Play variant Google Drive folder save sync remains a coexistence risk. Native engine multi-profile isolation and backup fidelity are NOT yet tested.

**No runtime implementation or signed APK was produced in the design task.** Marcus must independently mark PASS/FAIL/BLOCKED/NOT TESTED for source/CI/device before release.
