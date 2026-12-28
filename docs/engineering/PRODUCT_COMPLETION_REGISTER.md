# CARTDECK — Stage 1 / Checkpoint 1

Verdict: PARTIAL
Work package: Repository intake and protected reference refresh.

## Repository

- Branch: `integration/wave3-consolidated`, authoritative draft [PR #464](https://github.com/safetyblade/ROMMachine/pull/464).
- Starting SHA: `7bb180dd97cb62ebd8ff50347c226d6d5be64cb9`.
- Current SHA: The starting SHA is the exact product tree evaluated here. This report is in its documentation-only child commit, identifiable with `git log -1 --format=%H -- docs/engineering/PRODUCT_COMPLETION_REGISTER.md`.
- Commits delivered: This register checkpoint.
- PRs closed: None by this checkpoint. GitHub already shows #429, #430, #439, #445, #446, #447, #449, #450, #451, #452, #453, #454, #455, #456, #457, #458, #459 and #462 closed. Their technical dispositions still require evidence.
- PRs remaining: #427 Maker contract, #432 DeviceFit/Setup foundations, #444 Maker Studio, #463 File Manager and candidate #464.

## Delivery

- Original roadmap requirements addressed: Product Completion Roadmap and owner directive Sections 4–11. Repository reference [master roadmap](CARTDECK_MASTER_ROADMAP.md), [owner verification ledger](cartdeck-consolidated-closeout.md), and the programme-workspace `tranche2/INTEGRATION-REGISTER.md` identified by PR #464. The latter was not located in the candidate tree or supplied shared files at intake.
- Functionality completed: Repository and CI intake.
- Functionality remaining: Audit actual source diffs against the candidate, including production entry points, regression evidence and persistence. Complete build recovery and Stage 3–5 requirements.
- Files changed: This register.
- Existing functionality preserved: Documentation-only checkpoint.

## Verification

- Tests executed: Git reference checks, GitHub PR inventory and exact-head workflow inventory. Application tests were not run locally during intake.
- Passed: Hosted Room schema and migration run [47560882160](https://github.com/safetyblade/ROMMachine/actions/runs/47560882160).
- Failed: Kotlin 47560882011, Profile 47560882021, Wii 47560882063, PC 47560882055, Citra CIA 47560882079, Xbox 360 47560882229, APK 47560882104 and exact native APK 47560882076. All refer to the starting SHA.
- Pending: Inspect job logs and formatter artifacts, restore required gates and verify the signed consolidated APK.
- Active workflow IDs and exact heads: All exact-starting-SHA runs were terminal at intake. Refresh after publication.
- Latest APK ID and link: No verified candidate APK identified. Protected rollback ID 92332963 is recorded in the master promotion commit; GitHub Actions artifact and release asset lookups by numeric ID returned HTTP 404. Availability and download link still need the original provenance record.

## Product register

- Products completed: None established by intake.
- Products connected: PR #464 reports mounted Unified Setup and eight other screens, plus six contextual File Manager entries. This checkpoint has not verified their runtime behavior.
- Products partial: Device setup, DeviceFit, system management, MotionARC/controller mapping, SmartVisual, CARTVAULT, profiles, SafeSave, File Manager, GEM, JUNIOR, Player Activity, cartridge management, PC and Maker remain open pending requirement-level evidence.
- Products blocked: Candidate build certification. SafeSave native and production restore, approved GEM data integration, JUNIOR session enforcement, PC retained gameplay and Maker playable output are open.
- Physical acceptance outstanding: All candidate-specific device and gameplay scenarios, including install/upgrade, continuity, controller use and owner/Marcus review.

## Protection

- Engine changes and justification: None in this checkpoint. Baseline comparison pending.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83`; protected signed rollback ID 92332963.
- Master unchanged: Remote `ca44a3fbe4b0b02c8792a54b19ced47dd8781393` confirmed at intake.
- No gate weakening: None.
- No deployment: None.

## Continuation

- Exact next assignment: Audit #427 and #444 together for contract, codec, packer, lifecycle and navigation parity, then #432 and #463. Inspect the 18 already-closed PRs for original intent and closure evidence. Record a disposition and evidence per PR before requesting any additional closure.
- Required files and implementation references: Each PR changed-file list and source head, candidate production call sites in `lemuroid-app/src/main`, persistence and tests in `lemuroid-app/src`, Maker upstream contract in `spikes/cartmod-maker`. For Stage 2 consult `.github/workflows/cartdeck-kotlin-source-gate.yml`, `cartdeck-citra-maintenance.yml`, `cartdeck-prof-01-verification.yml`, `cartdeck-wii-regression.yml` and `cartdeck-consolidation-20261130.yml`.
- Required acceptance criteria: One implementation per requirement, retained regressions, and each unresolved requirement assigned to the corresponding Stage 3 package before source closure.
- Outstanding blockers: Missing programme-workspace register, rollback download provenance lookup and failed verification runs listed above.
- Safe handover commit: The documentation-only commit containing this checkpoint. It carries no application verification claim.

## Execution position

- Current stage: 1, repository reconciliation.
- Next stage: 2, engine protection and build recovery, after Stage 1 reconciliation.
- Continuing or stopping: Intake complete. Stage 1 remains partial.
- Reason for stopping, if applicable: N/A.

# CARTDECK — Stage 1 / Checkpoint 2

Verdict: PARTIAL
Work package: Source inventory and initial parity review. Scope is the 22 source PRs from the directive. Completion requires semantic review of differences and a disposition per requirement before closure.

## Repository

- Branch: `integration/wave3-consolidated` ([#464](https://github.com/safetyblade/ROMMachine/pull/464)).
- Starting SHA: `f838abc9e9e3952b5b6723467a41e04b3d5efdc7` (intake checkpoint).
- Current SHA: Documentation-only child of the starting SHA. Use `git log -1 --format=%H -- docs/engineering/PRODUCT_COMPLETION_REGISTER.md` on this checkpoint revision to resolve its immutable SHA. Source comparisons used `7bb180dd97cb62ebd8ff50347c226d6d5be64cb9`.
- Commits delivered: Intake commit above and this audit checkpoint.
- PRs closed: None by this work package.
- PRs remaining: #427, #432, #444, #463 and candidate #464.

## Delivery

- Original roadmap requirements addressed: PREP-07/09/10, DF-01–05, B2-02/03/10/14/15, B3-01/02/03/05a–h/10 and FM-01 source traceability.
- Functionality completed: Refreshed the listed PRs and compared every path in their GitHub changed-file lists against the candidate. Initial dispositions are below.
- Functionality remaining: Verify divergent paths at the function and production call-site level, inspect prior closure evidence, and close or transfer each remaining PR only when its requirements are accounted for.
- Files changed: This register.
- Existing functionality preserved: There are no application changes in either checkpoint.

| PR | Requirement | Matching / divergent / absent candidate paths | Preliminary disposition or work package |
| --- | --- | --- | --- |
| #427 | MK-N01 canonical Maker contract and deterministic packer | 1 / 1 / 0 | Partial. Packer-side path retained by blob; host contract now uses typed runtime model. Native contract parity and runnable packaging belong in 3D. |
| #429 | SUP-DIAG-01 host labels and sentinel correctness | 6 / 1 / 0 | Already closed. Review divergent path and carry live intake/crash correlation to Stage 4. |
| #430 | SAF write grant upgrade, delete preflight and cleanup visibility | 4 / 2 / 0 | Already closed. Validate guards in candidate cartridge management in 3C. |
| #432 | DeviceFit, permanent Setup and System Management | 2 / 6 / 14 | Partial. Canonical destinations in shared/setup exist. Compare omitted hardware collection, policy, firmware/readiness, discovery admission, and regression fixtures for 3A. |
| #439 | SafeSave library and restore planner | 1 / 1 / 0 | Already closed. Review against #462 and authenticated restore requirements in 3B. |
| #444 | Maker Studio lifecycle and host packaging | 1 / 3 / 0 | Partial. Lifecycle service retained. Candidate Studio codec uses a different format and rejects earlier headers. Check whether legacy payloads exist and preserve explicit migration or recovery. No production MakerStudio constructor call found. 3D. |
| #445 | DeviceFit recommendations and manual authority | 0 / 4 / 0 | Already closed. Review with #432 in 3A. |
| #446 | Non-destructive exclusion and restore | 1 / 3 / 0 | Already closed. Trace persistence and discovery in 3A. |
| #447 | Maker GB/GBC creative editing | 4 / 2 / 0 | Already closed. Validate typed contract and production editor in 3D. |
| #449 | First-launch Unified Setup | 2 / 5 / 0 | Already closed. Check startup vs repeat setup and durable decisions in 3A. |
| #450 | Activity, recently played, favourites and achievements | 2 / 1 / 0 | Already closed. Verify authenticated attribution in 3C. |
| #451 | SafeSave library and restore UI | 1 / 3 / 0 | Already closed. Verify authenticated mount and actual restore in 3B. |
| #452 | Controller Mapping editor | 2 / 1 / 0 | Already closed. Verify persistent mapping and runtime behavior in 3A. |
| #453 | SmartVisual settings | 2 / 1 / 0 | Already closed. Verify persisted choice and application in 3A. |
| #454 | Cartridge Management and safe deletion | 2 / 1 / 0 | Already closed. Verify identity preservation with #430 in 3C. |
| #455 | CARTVAULT Console Manager and evidence | 2 / 1 / 1 | Already closed. Verify that B3-08 supersedes the absent evidence implementation and that management routes remain connected in 3B. |
| #456 | Profile Manager UI | 2 / 1 / 0 | Already closed. Verify authenticated switching, ownership and isolation in 3B. |
| #457 | JUNIOR Playroom | 2 / 1 / 0 | Already closed. Verify approved-content gating and leave session limits disabled in 3C. |
| #458 | GEM eligibility presentation | 2 / 1 / 0 | Already closed. Verify production RANK-03-FINAL adapter in canonical GEM route in 3C. |
| #459 | PC journey and recovery | 2 / 1 / 0 | Already closed. Verify the approved Shandalar journey in 3D. |
| #462 | SafeSave host adapter, persistence and ownership | 6 / 4 / 0 | Already closed. Verify post-integration deltas, Room schemas and production restore path in 3B. |
| #463 | Shared File Manager | 0 / 6 / 0 | Substantially retained in existing engine and mounted destination. Candidate adds durable journal, recursive search, identity protection and coverage. Verify source recognition/operation behavior and contextual entry parity before closing. 3B. |

Path counts are source comparisons against GitHub's PR changed-file lists. They do not establish behavioral equivalence or closure readiness.

## Verification

- Tests executed: Source changed-file blob comparison, targeted Maker and File Manager diffs, production constructor/route search, and staged whitespace checks. Application tests were not executed locally.
- Passed: The source audit ran for all 22 PRs. Earlier Room pass remains scoped to the original candidate head.
- Failed: The old Kotlin artifact download through `gh run download` received HTTP 403 from artifact storage. Original head build failures are recorded above.
- Pending: Refresh hosted runs after checkpoint publication. Retry formatter artifact retrieval via the connected GitHub artifact capability or regenerate with pinned `./gradlew ktlintFormat --continue`, then run repository-wide `ktlintCheck`. Capture the hosted logs for CIA, parser and native package gates.
- Active workflow IDs and exact heads: On intake SHA `f838abc9e9e3952b5b6723467a41e04b3d5efdc7`, observed APK 47570198178, Room 47570197755, Wii 47570197841, Xbox 47570197837, Kotlin 47570197916, PS3 47570197902, CIA 47570197845, PC 47570197968, GC 47570197843, PS2 47570197840, Profile 47570197903, Wii U 47570198275 and exact native APK 47570198095 queued or in progress at observation. Check before dispatching.
- Latest APK ID and link: No verified consolidated APK. Original-head Kotlin diagnostics artifact [15948929395](https://github.com/safetyblade/ROMMachine/actions/runs/47560882011/artifacts/15948929395).

## Product register

- Products completed: None verified.
- Products connected: DeviceFit and File Manager have production call sites in `MainActivity.kt`. File Manager has a SAF store and persistent operation journal.
- Products partial: The preliminary dispositions above qualify source coverage. No stage exit gate is signed off.
- Products blocked: Build certification, verified APK and downstream integrated acceptance.
- Physical acceptance outstanding: Candidate install and upgrade, data retention, profiles, device/control behavior, gameplay, storage, Shandalar, Maker and support.

## Protection

- Engine changes and justification: None. Stage 2 must classify the changes against `5ae47ea6`.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83` and signed rollback ID 92332963.
- Master unchanged: `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`.
- No gate weakening: None.
- No deployment: None.

## Continuation

- Exact next assignment: Review #463 first as a bounded closure package. Trace its six source files and all six contextual callers into the candidate, compare each source regression and record any 3B residual before closure. Then review #432 and #427/#444 and complete the closed-PR requirements and evidence ledger.
- Required files and implementation references: `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/filemanager/`, `app/mobile/feature/filemanager/FileManagerScreen.kt` under the same package root, `MainActivity.kt`, `FileManagerTest.kt`, `SafFileStoreBoundaryTest.kt`. PR #463 source head `539dfff8ce5be03ccebb24f07cf0d499f9a9ca7e`. For Maker inspect `MakerProjectContract.kt`, `MakerStudioStore.kt`, `MakerStudioTest.kt` and `spikes/cartmod-maker`.
- Required acceptance criteria: Verify PR intent against actual production call sites, SAF and journal persistence, regression cases, and identity protections. Explicitly transfer any unfinished obligation before closure.
- Outstanding blockers: Programme-workspace Integration Register and rollback download provenance still unavailable. Hosted exact-head source/build gates are unresolved.
- Safe handover commit: This checkpoint commit on PR #464. Resume by comparing its product tree with the verified starting references and refreshing all current run states.

## Execution position

- Current stage: 1.
- Next stage: 2 after reconciliation.
- Continuing or stopping: Checkpoint at the end of the source inventory package.
- Reason for stopping, if applicable: A full source-parity or Stage 2 implementation package cannot be represented as complete at this checkpoint.

### Concurrent candidate update

The first publication of this checkpoint was rejected as non-fast-forward. The live branch had advanced to `ea938b83eb37a9fb24999ba6df0d694e35db2ad5`, a product commit atop intake SHA `f838abc9e9e3952b5b6723467a41e04b3d5efdc7`. This report was rebased as documentation on top of that update. The table above is historical and cannot support closures at the new head without rechecking.

The live update adds `Wave3Hosts.kt` and changes SafeSave production routing. Its delta also removes substantial portions of `FileManagerScreen.kt`, `FileOperations.kt`, and tests in `FileManagerTest.kt`, `SafeSaveHostAdapterTest.kt`, `DeviceFitTest.kt` and `SystemManagementTest.kt`. It also changes the Maker contract and Studio codec. Before closure or build repairs, compare `git diff f838abc9e..ea938b83e` for these paths. Determine which behaviors and regression cases are still covered, and reconcile regressions into the existing implementation alongside the SafeSave wiring. Confirm earlier report findings against that revised tree.

Runs observed active on `ea938b83eb37a9fb24999ba6df0d694e35db2ad5` were Room 47570253088, Wii 47570252958, GC 47570252991, PS3 47570253066, PS2 47570252994, Profile 47570252933, Kotlin 47570252934, Xbox 47570252952, PC 47570253121, exact native APK 47570253028, Citra CIA 47570252964 and APK 47570252962. No manual runs were dispatched. Master was refreshed after the concurrent update and was still `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`.

# CARTDECK — Stage 1 / Checkpoint 3

Verdict: COMPLETE
Work package: Reconcile concurrent candidate changes and recover regression coverage.

## Repository

- Branch: `integration/wave3-consolidated`, draft PR #464.
- Starting SHA: `21480264b787e44573bbab7372763336a8e80eb4`.
- Current product SHA: `3e5e7b2ae36eeda1ea093acafb6e3a1c40e3c218`. This register is a documentation-only descendant.
- Commits delivered: `3e5e7b2ae36eeda1ea093acafb6e3a1c40e3c218` and this checkpoint.
- PRs closed: #427, #432, #444 and #463 closed with disposition evidence. All 39 earlier source closures were reviewed against the concurrent commit. Branches retained.
- PRs remaining: Draft #464, the sole open candidate.

## Delivery

- Original roadmap requirements addressed: FM-01, DF-01–05, B2-01/02/03/10/14/15, B3-03/10, PREP-07/09/10 and P1C-05C content integration.
- Functionality completed: Compared all 36 paths from `f838abc9e..ea938b83e`. Recovered the pre-existing behavior across the affected paths and retained the new SafeSave navigation contract. Against the intake tree only three production files differ: `MainActivity.kt`, `MainNavigationRoutes.kt` and `SafeSaveScreen.kt`.
- Functionality remaining: Exact-head build and product verification in Stages 2–5. Source dispositions are published and Stage 3 residuals are assigned below.
- Files changed and disposition of the concurrent diff:

| Paths | Disposition |
| --- | --- |
| `FileManagerScreen.kt`, `ContentRecognition.kt`, `FileManagerModels.kt`, `FileManagerScreenCore.kt`, `FileOperations.kt`, `SafFileStore.kt`, `FileManagerTest.kt` | Recovered the single mounted browser, recursive search, durable journal/history, staged transfer and restart recovery, stable SAF grant IDs, exact-target confirmation, private workspace confinement, indexed cartridge protection, typed recognition and contextual dispatch. The weak in-memory and whole-private-directory variant is superseded. Existing `FileOperationJournal.kt`, `RecursiveFileSearch.kt` and `SafFileStoreBoundaryTest.kt` now have their intended integrations again. |
| `CartmodScreen.kt`, `SettingsScreen.kt`, `DeviceFit.kt`, `DeviceFitAssessment.kt`, `DeviceFitPanel.kt`, `SystemExclusionStore.kt`, `SystemManagement.kt`, `UnifiedSetupSteps.kt`, `DeviceFitTest.kt`, `SystemManagementTest.kt` | Recovered permanent device destinations, timestamped readiness and firmware evidence, staged choices, independent discovery policy, durable exclusions, restores and settings entry points. |
| `MainActivity.kt`, `MainNavigationRoutes.kt`, `SafeSaveScreen.kt`, `Wave3Hosts.kt`, `SafeSaveScreens.kt`, `SafeSaveHostAdapter.kt`, `SafeSaveStore.kt`, `SafeSaveHostAdapterTest.kt`, `SafeSaveRoomExtensionTest.kt` | Kept the new `safesave/library` child route and backup action. Relocated its binding onto the existing canonical `SafeSaveRecordedLibrary` screen. Restored DeviceFit and File Manager navigation, credential gates, legacy owner and cartridge filtering, the save storage lease, PSP restore and live checksum verification, multi-format native imports, retained import history and rollback, and archive actions. Removed the competing unscoped library host that parked at native apply. The contextual File Manager entry reaches the same canonical screen through its existing inline navigation. |
| `MakerEditorValidation.kt`, `MakerProjectContract.kt`, `MakerStudio.kt`, `MakerStudioStore.kt`, `MakerCreativeToolsTest.kt`, `MakerStudioTest.kt` | Recovered the single typed project and rule model with UUID, versioned full-field JSON, deterministic encoding and explicit handling of ambiguous legacy rules. The duplicate type declarations and reduced line codec are superseded. |
| `GameDeleterTest.kt`, `SupportReportTest.kt` | Recovered automatic-admission identity regression and the existing capture-unavailability sentinel assertion. |
| `WiiuVulkanRuntimeProbeActivity.kt`, `GameLoader.kt` | Recovered existing P1C content recovery guards and the checksum-bound foreground Wii U title identity association. Only previously present product integration behavior was recovered. |

- Existing functionality preserved: `git diff f838abc9e 3e5e7b2ae -- '*.kt'` shows only the three additive SafeSave navigation changes above. No other audited behavior was relocated into a second implementation.

## Source PR disposition

| PR | Candidate evidence and disposition |
| --- | --- |
| #463 | Retained in the canonical File Manager. All six source files are present, the source test cases are retained, and five additional transfer, recovery, selection and search regressions are restored. All six contextual callers are present: CARTVAULT, cartridge, SafeSave, firmware/BIOS, Settings and PC. Stage 3B retains authenticated ownership and real SAF provider/device acceptance. |
| #432 | Canonical functionality retained in `shared/setup`, `MainActivity` and the existing admission-aware library index. Do not import the alternative DeviceFit stores/screens. Stage 3A owns the residual exact assessment-context invalidation, diagnostic export, engine/renderer/controller recommendation review, setup revision-conflict and resume parity, optional firmware flows, and physical/device evidence. Any GEM preference work must respect the approved ranking and eligibility policy. |
| #427 | Deterministic packer is blob-identical. The typed Maker contract supersedes reduced duplicate types and preserves ambiguous legacy rules for explicit migration. Stage 3D owns approved schema/native packer parity, legacy rule migration fixture and playable output. |
| #444 | Lifecycle, browser, confirmation-gated deletion and packaging history are retained. Full project codec and round-trip fixture restored. Stage 3D owns production studio mount, upgrade/reopen of the legacy v1 persisted format without data loss, and verified cartridge packaging. |

The 39 prior closures were reviewed by intersecting all GitHub changed-file lists with the 36 concurrently changed paths and checking the shared navigation/host changes. Direct overlaps were #429, #430, #445, #446, #447, #449, #451 and #462, covered in the delivery table. #421–426, #428, #431, #433–444 (excluding open #444), #448, #450, #452–461 had no direct overlap except the listed direct hits. Navigation consumers including CARTVAULT, GEM, profile, JUNIOR, PC, SmartVisual, Controller Mapping and cartridge management retain their pre-concurrent route code. No reopen is needed for this concurrent delta.

## Verification

- Tests executed: Git whitespace checks, changed-file and fixture comparison, production route trace. Ran pinned whole-repo `ktlintFormat --continue` and focused Android unit tests for File Manager, SAF boundaries, DeviceFit, System Management, SafeSave Room and host, Maker studio and creative tools, cartridge deletion and Support.
- Passed: Whitespace and source parity checks. All original #463 test methods were found and the candidate includes the additional five File Manager fixtures. Prior Room pass 47570381858 applies to the starting checkpoint SHA only.
- Failed: Initial formatter reported a non-auto-correctable long line in the recovered Wii U probe. Prior candidate Kotlin 47570381894, Citra CIA 47570381930, Profile 47570381837 and Wii 47570381851 failed. These workflows are scoped to the prior tree. Local focused tests stopped before execution because the second checkout lacked the pinned `lemuroid-cores` submodule and therefore had no bundled-core Gradle variant.
- Pending: Focused unit test result, formatter completion and `ktlintCheck`, exact-head app compile, Room and native receipts. No repaired APK is verified.
- Active workflow IDs and exact heads: Published product checkpoint `55c407d43cc4f37065d0ccfc7aeac83da1ccf88a` had native APK 47571179448, APK 47571179390, Kotlin 47571179337, Room 47571179289, Wii 47571179298, Profile 47571179319, PC 47571179321, Xbox 47571179296 and CIA 47571179322 queued or active at the last check. Refresh before dispatching. Starting checkpoint `21480264b787e44573bbab7372763336a8e80eb4` had native APK 47570382008, APK 47570381946 and PC 47570381988 on the last recorded check.
- Latest APK ID and link: No verified consolidated APK. Protected rollback ID 92332963 remains as recorded above.

## Product register

- Products completed: None certified as product complete.
- Products connected: File Manager, Unified Setup, DeviceFit, System Management and SafeSave library have production routes. SafeSave library uses the existing owner-scoped Room-backed path.
- Products partial: Stage 3A device and presentation parity; 3B authenticated storage and profile ownership, remaining native save adapters and provider/device verification; 3C approved GEM records, JUNIOR enforcement, player activity attribution and cartridge identity acceptance; 3D Shandalar retained progress and Maker production studio, migration and playable output.
- Products blocked: Consolidated engineering APK and downstream acceptance remain gated on Stage 2.
- Physical acceptance outstanding: All named candidate scenarios.

## Protection

- Engine changes and justification: Restored only P1C-05C content integration already in the intake tree. No native source, pins, emulation settings or performance work changed.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83` and rollback APK 92332963.
- Master unchanged: `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`.
- No gate weakening: Test cases and existing assertions recovered. No workflow or signing changes.
- No deployment: None.

## Continuation

- Exact next assignment: Enter Stage 2. Compare engine-related source against the protected baseline and classify the changes. Finish the pinned formatter and check, initialize the pinned core submodule for local tests, then repair CIA/SPIR-V, the parser environment and trusted native workflow in bounded commits.
- Required files and implementation references: The delivery table, exact recovery commit above, `.github/workflows/cartdeck-kotlin-source-gate.yml`, `cartdeck-citra-maintenance.yml`, `cartdeck-prof-01-verification.yml`, `cartdeck-wii-regression.yml` and `cartdeck-consolidation-20261130.yml`.
- Required acceptance criteria: All closures supported by a source disposition and Stage 3 assignment where needed. All stage exit checks must subsequently pass at the proposed exact head.
- Outstanding blockers: Hosted and local build results pending. Original rollback artifact download provenance remains unavailable.
- Safe handover commit: `3e5e7b2ae36eeda1ea093acafb6e3a1c40e3c218` is the repair boundary. Use this register's commit for continuity.

## Execution position

- Current stage: 1 complete for source reconciliation. Build and runtime certification carry forward.
- Next stage: 2, engine protection and build recovery.
- Continuing or stopping: Proceeding to Stage 2.
- Reason for stopping, if applicable: Not applicable at publication.

# CARTDECK — Stage 2 / Checkpoint 1

Verdict: PARTIAL
Work package: Engine delta review and initial build recovery.

## Repository

- Branch: `integration/wave3-consolidated`, draft PR #464.
- Starting SHA: `8988611731deb455c55c499f21fc674101cae9ca`.
- Current source SHA: `20710bec6f0cd153869b505e3c991cc5cdc2c4b6`. The checkpoint documenting it is a documentation-only descendant.
- Commits delivered: `27909d429425f29d4205fc4cca6906488eb3af9b` CIA configuration and initial trust fix, `74fa84a5126856f8eadbe4ac794947c888f12d49` corrected Xenia producer selection, `b878d0bcd6adcdbf2d4440bb7be953f3b2c51749` private process names, and `20710bec6f0cd153869b505e3c991cc5cdc2c4b6` Kotlin formatter.
- PRs closed: None during Stage 2. Stage 1 closed #427, #432, #444 and #463.
- PRs remaining: Draft #464.

## Delivery

- Original roadmap requirements addressed: ENG-BUILD-01, ENG-BUILD-02, ENG-BUILD-03 and native consolidation with source and binary receipts.
- Functionality completed in source: Applied pinned repository formatting output and split three non-auto-correctable lines. Selected the no-optimizer glslang configuration only for the isolated CIA maintenance library. Changed the two new non-exported maintenance process suffixes from hyphenated names to Android-valid underscore names. Old hosted Profile logs show a shared Android `PackageParserException` at test startup. Exact-head hosted execution must confirm the manifest correction resolves it.
- Functionality remaining: Validate hosted Android compilation, Room/migration, Profile, Wii and PC regressions; complete native packaging and signing. The candidate has a different Xenia immutable recipe from verified GRID artifact 14855321292, including `scripts/ci/xbox360/prepare_source.py`. The first trust change was superseded in the next commit. The wave branch now builds from pinned source through the usual native provenance path; older callers retain the exact GRID allowlist and artifact rules.
- Files changed: `.github/workflows/cartdeck-consolidation-20261130.yml`, `scripts/ci/build_citra_maintenance_arm64.sh`, `lemuroid-app/src/main/AndroidManifest.xml`, and the 11 Kotlin files in the formatter commit.
- Existing functionality preserved: No app logic or gate was removed. Existing dependency pins, exact artifact checksum checks, receipt verification and package signing rules remain in place.

## Verification

- Tests executed: Pinned `ktlintFormat --continue`; repository `ktlintCheck --continue` started; Bash syntax and manifest XML/private process validation; existing native artifact and receipt suites; focused Android unit test rerun following submodule initialization.
- Passed: Pinned formatter completed successfully. Native artifact resolver passed 18 tests, receipt issuance passed five, legacy component verification passed five, and remaining-engine verification passed seven. Both maintenance components remain private and isolated in the parsed manifest.
- Failed: Stage 1 local focused test attempt lacked the pinned core submodule. It is now initialized at `fee2e824525daa22bcf318f96127fe43fa8a15ad`. Older CIA workflow 47570381930 logged glslang failing at configuration because optimizer dependencies were unavailable. The old Profile job 145801635734 logged `ShadowPackageParser.java:57` caused by Android `PackageParserException`.
- Pending: Final local check and focused rerun results. New hosted Kotlin, compile, Room, Profile/SafeSave, Wii, PC, CIA and signed native APK outcomes.
- Active workflow IDs and exact heads: Refresh after push. A workflow triggered by the new source is required for all repaired gates; older heads cannot certify this checkpoint. No duplicate manual dispatches or speculative retries were started.
- Latest APK ID and link: No verified candidate APK produced. GRID input artifact [14855321292](https://github.com/safetyblade/ROMMachine/actions/runs/45246698038/artifacts/14855321292) remains available and was not repurposed for the changed recipe.

## Product register

- Products completed: No product acceptance status changed by build repair.
- Products connected: Stage 1 mounts and candidate scope are recorded in Checkpoint 3 above.
- Products partial: Stage 3A setup, DeviceFit, system rules, controls and presentation; 3B profiles, storage, SafeSave and File Manager; 3C GEM, JUNIOR, activity and cartridge management; 3D PC and Maker.
- Products blocked: Signed engineering APK and integrated acceptance pending hosted verification.
- Physical acceptance outstanding: Full Stage 5 scenario list in the owner directive.

## Protection

- Engine changes and justification: Compared the product candidate to `5ae47ea6`. Retained PS2 BIOS-gated Enhanced Compatibility default from #431 as accepted engine behavior. Classified Cemu foreground title export in `wiiu_cemu_contract.py` and `WiiuLibretroRunner.cpp` as required content identity integration. Cemu, Wii, Xenia and PS3 recovery/launch guards and maintenance entry points are content installation; Xenia VFS path/short-write checks protect installation integrity. `build_gamecube_upstream_core.sh` adds isolated WAD maintenance export and verification; the distinct CIA binary remains maintenance-only. Native storage, SafeSave and CartridgeSaveBinding changes are save/storage integration. ARMSX2 Gradle retries and the Profile SDK fetch changes are build verification with pins retained. No tuning or unrelated engine upgrade identified in the runtime/native recipe delta. Formatting-only edits are behavior-neutral.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83`; rollback 92332963 untouched.
- Master unchanged: `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`.
- No gate weakening: Original tests, source pins, receipt verification and signing retained. The CIA optimizer switch is confined to a maintenance target which never starts graphics.
- No deployment: None.

## Continuation

- Exact next assignment: Inspect exact-head Kotlin, Profile, Wii, PC, Room and CIA jobs and the reusable Xenia/Cemu/Play/LibretroDroid native jobs. If `ShadowPackageParser` persists, inspect the published test-results XML for the underlying manifest error. If an exact-head failure is proven to be transient HTTP 429, rerun only the failed job(s). Verify the candidate APK artifact and its producing run/digest before reporting green.
- Required files and implementation references: `AndroidManifest.xml`, `scripts/ci/build_citra_maintenance_arm64.sh`, `.github/workflows/cartdeck-consolidation-20261130.yml`, `cartdeck-ci01-native-engine.yml`, and the Profile, Wii and PC test workflows. Dependency-ordered Stage 3 work remains 3A `shared/setup` and DeviceFit/SystemManagement/controller/presentation tests; 3B `shared/profile`, `shared/cartvault`, `shared/saves`, `shared/filemanager` and their ownership/migration/provider fixtures; 3C `shared/discovery`/GEM, JUNIOR, activity and library integration tests; 3D PC journey/runtime and `feature/cartmod/maker` lifecycle, codec, packaging and gameplay tests.
- Required acceptance criteria: Whole-repo Kotlin pass; Android compilation, Room/migrations and regression suites pass; native receipt and binary packaging pass; signed exact-head engineering APK exists.
- Outstanding blockers: Await connected workflows and the local rerun. If local dependency resolution blocks compilation, use the connected hosted APK and focused verification, preserving their normal checks.
- Safe handover commit: `20710bec6f0cd153869b505e3c991cc5cdc2c4b6` for source, with this register's publication commit for context.

## Execution position

- Current stage: 2, build recovery under verification.
- Next stage: Stage 2 exact-head verification before Stage 3A.
- Continuing or stopping: Continue checks at the published head.
- Reason for stopping, if applicable: Not applicable at checkpoint publication.

# CARTDECK — Stage 2 / Checkpoint 2

Verdict: PARTIAL
Work package: Verify source gates and repair the next standalone CIA build failure.

## Repository

- Branch: `integration/wave3-consolidated`, draft PR #464.
- Starting SHA: `47ed4924be68307879a929286f09280090f97bdc`.
- Current source SHA: `57f6a98955f9235778fbaf15e1c71cd01dd34dee`, followed by this report-only commit.
- Commits delivered: `57f6a98955f9235778fbaf15e1c71cd01dd34dee`.
- PRs closed: None in Stage 2.
- PRs remaining: #464 only. All four source refs closed in Stage 1 were checked and remain present.

## Delivery

- Original roadmap requirements addressed: ENG-BUILD-01 through ENG-BUILD-03 and native build recovery.
- Functionality completed: Standalone CIA advanced from the glslang/SPIR-V configuration error to Android ARM64 compilation. It then exposed the pinned Citra source's incorrect Bionic `strerror_r` return-type selection. The isolated build patch selects the existing GNU branch where Android exposes that signature. Profile/SafeSave and Wii hosted gates passed after the manifest process-name repair.
- Functionality remaining: Compile and package the updated standalone CIA library, finish PC and focused local regression verification, and verify native receipts and the signed engineering APK.
- Files changed: `scripts/ci/build_citra_maintenance_arm64.sh` and this register.
- Existing functionality preserved: Emulator source pin, existing installer bounds, non-exported process, gameplay core and verification gates retained.

## Verification

- Tests executed: Pinned Gradle formatter and whole-repo lint, Android compilation within focused local unit invocation, Bash syntax, exact pinned patch-anchor smoke test, Cemu contract suite and host native regression tests. Hosted exact-head gates checked.
- Passed: Local Kotlin formatting/check and both Cemu host executables. Cemu contract tests passed 13/13 after installing pinned CMake 3.30.3 in task scratch. On `47ed4924be68307879a929286f09280090f97bdc`, Kotlin 47571594693, Room 47571594793, Profile/SafeSave/File Manager 47571594742 and Wii 47571594735 passed. Local app Kotlin/Java compilation completed before test compilation. Bash syntax and both upstream patch anchors passed for the new CIA script.
- Failed: CIA 47571594794 on the preceding head stopped in `src/common/error.cpp` after successfully generating the CMake build. Xbox engineering 47571594790 encountered documented dependency-only HTTP 429 failures in source preflight attempts 1 and 2. Only the failed jobs were rerun at the same head.
- Pending: Local focused unit result, updated CIA native compilation and artifacts, PC, exact native receipt/packaging and candidate signing. Do not treat prior native outputs as verification of the new tree.
- Active workflow IDs and exact heads: See the [exact-head evidence comment](https://github.com/safetyblade/ROMMachine/pull/464#issuecomment-7445789231). On `47ed4924be68307879a929286f09280090f97bdc`, exact native APK 47571594816, connected APK 47571594982 and PC 47571594795 were queued or active, with Xbox run 47571594790 retried only for confirmed 429. Refresh the newly published head after push.
- Latest APK ID and link: No verified signed consolidated APK. No rollback artifact replacement.

## Product register

- Products completed: No new product acceptance.
- Products connected: Source integration recovered and documented in Stage 1 / Checkpoint 3.
- Products partial: Stage 3A–3D scope and handover references are recorded in Stage 2 / Checkpoint 1.
- Products blocked: Native certification and signed engineering APK.
- Physical acceptance outstanding: All Stage 5 scenarios.

## Protection

- Engine changes and justification: Maintenance-only Bionic compile compatibility. No gameplay change, core upgrade or performance work.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83`; rollback ID 92332963.
- Master unchanged: `ca44a3fbe4b0b02c8792a54b19ced47dd8781393` at last fetch.
- No gate weakening: Original trust and receipt rules retained.
- No deployment: None.

## Continuation

- Exact next assignment: On the newly published revision, inspect the existing CIA and native APK workflows before any dispatch. Confirm CIA ARM64 export and provenance output. Verify app/Robolectric results, including PC, then verify connected receipt checks and signing. Preserve the unchanged SHA for failed-job retries proven to be 429.
- Required files and implementation references: `scripts/ci/build_citra_maintenance_arm64.sh`, `.github/workflows/cartdeck-citra-maintenance.yml`, and `.github/workflows/cartdeck-consolidation-20261130.yml`.
- Required acceptance criteria: All Stage 2 source checks, migration and regression suites, native inputs and signed APK pass at the proposed exact revision.
- Outstanding blockers: Hosted CIA rerun and native build/receipt/signing remain unresolved. Local focused tests are in progress.
- Safe handover commit: `57f6a98955f9235778fbaf15e1c71cd01dd34dee` with its report-only descendant on PR #464.

## Execution position

- Current stage: 2, partial.
- Next stage: Finish Stage 2 verification before Stage 3A.
- Continuing or stopping: Continue with the existing hosted jobs and focused local suite.
- Reason for stopping, if applicable: Not applicable at checkpoint publication.

### SafeSave Room v2 schema evidence

Source commit `6732a2e66cfe1769009ae07100b4d16cd716f5ca` tracks the missing Room v2 JSON generated by the actual Gradle annotation processor. The historical v1 schema is unchanged. A local SQLite check created the database from the committed v1 DDL, inserted a snapshot and its save file, ran the five production `MIGRATION_1_2` statements, and compared column, foreign key and index metadata against the generated v2 DDL. The migration retained both records, left the three new fields NULL and created an empty import history table. Application compilation completed and the focused Android suite entered test execution. This source checkpoint does not change the migration or runtime code.

The focused local `:lemuroid-app:testFreeBundleDebugUnitTest` run passed 97 tests across 10 suites, with zero failures and zero skips. Coverage included File Manager and SAF boundaries, DeviceFit, System Management, SafeSave host and Room, Maker studio and creative tools, cartridge deletion and Support. The test variant compiled the app and tests successfully. Results are for the application source from `47ed4924be68307879a929286f09280090f97bdc`; subsequent changes affect only the CIA build script, the generated schema export and this register.

# CARTDECK — Stage 2 / Checkpoint 3

Verdict: PARTIAL

## Repository

- Branch: `integration/wave3-consolidated` ([draft PR #464](https://github.com/safetyblade/ROMMachine/pull/464)).
- Starting SHA: `6e148591061ba446af367c9a189a1ba45a9668d3`.
- Current source SHA: `cafaff7e095b4857391816a488bd602063cb237c`; this report is in its documentation-only child commit.
- Commits delivered: `cafaff7e095b4857391816a488bd602063cb237c`, verified same-run packaging authorization.
- PRs closed: None in this checkpoint.
- PRs remaining: #464 only.

## Delivery

- Original roadmap requirements addressed: ENG-BUILD-01–03 and trusted native receipt packaging.
- Functionality completed: Connected assembly now recognizes same-repository PR #464 on the expected branch for its Play!, Xenia, Cemu and LibretroDroid producer artifacts. It still requires the exact current run, a successful named producer and the exact workflow SHA artifact; receipt and binary verification downstream are unchanged.
- Functionality remaining: Finish CIA ARM64 compilation and artifact verification, hosted PC integration, native producers, connected receipt assembly and signed APK verification.
- Files changed: `.github/workflows/cartdeck-connected-engines-apk.yml` and this register.
- Existing functionality preserved: Application, database, tests, engine source and pins unchanged in this chunk.

## Verification

- Tests executed: Full local `:lemuroid-app:testFreeBundleDebugUnitTest`; focused PC run; 24 direct checks of both workflow selector scripts using mock GitHub responses; repository whitespace and workflow YAML checks.
- Passed: All 1,410 unit tests across 287 suites on the starting application tree. All 36 focused PC tests passed. Selector checks pass for correct artifacts and reject fork, wrong PR, wrong run, failed producer and wrong SHA for each of four engines. Kotlin run 47572486724, Room 47572486653 and Profile/SafeSave 47572486732 passed on the starting SHA.
- Failed: Prior CIA 47571594794 exposed Bionic compile mismatch after successful CMake configure; fixed in the previous chunk. Earlier native and PC runs interrupted by superseding commits have no completion claim.
- Pending: Verify the repaired workflow against the new head and obtain the signed APK. Local PC unit tests do not establish hosted PC packaging or gameplay.
- Active workflow IDs and exact heads: On `6e148591061ba446af367c9a189a1ba45a9668d3`, CIA 47572486617, native APK 47572486623, connected APK 47572486734 and PC runtime 47572486828 were active or queued during this chunk. Use the draft PR checks to resolve replacement exact-head run IDs after publication.
- Latest APK ID and link: None verified. Require the named connected engineering artifact, SHA-256, application source SHA or audited merge-tree identity, ARM64 package identity, version code and certificate evidence from `verify_standalone_apk.sh`.

## Product register

- Products completed: Stage 1 source reconciliation only.
- Products connected: Product mounts and recovered implementations recorded in Stage 1 / Checkpoint 3.
- Products partial: 3A device experience, 3B storage and identity, 3C player experience, 3D PC and Maker.
- Products blocked: Exact-head native build, connected signing and engineering APK.
- Physical acceptance outstanding: All device, controller, gameplay and upgrade acceptance remains under Stages 4–5.

## Protection

- Engine changes and justification: Build/receipt selection only. The reviewed baseline delta remains limited to the accepted PS2 selection change and required content, storage and build integration documented in Stage 2 / Checkpoints 1–2.
- Protected baseline unchanged: `5ae47ea6bcd35b9c049badeb7551fe6559a1cf83`; rollback APK 92332963.
- Master unchanged: `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`.
- No gate weakening: Same-repository/PR authorization and exact-run/SHA checks kept. All existing unit tests and receipt gates retained.
- No deployment: None.

## Continuation

- Exact next assignment: Follow the already queued CIA, PC, native producer and connected assembly runs for the current PR head. Use job logs to repair deterministic failures. For proven dependency-only 429 retry the failed job on its existing SHA. Download the successful artifact, check `evidence/sha256.txt`, `evidence/signing.txt`, and `evidence/app-source-sha.txt`, and verify the APK certificate and ARM64 inventory independently.
- Required files and implementation references: `.github/workflows/cartdeck-connected-engines-apk.yml`, `cartdeck-consolidation-20261130.yml`, `cartdeck-citra-maintenance.yml`, `cartdeck-pc-native-lab.yml`, `scripts/ci/build_citra_maintenance_arm64.sh`, and `scripts/ci/verify_standalone_apk.sh`.
- Required acceptance criteria: Stage 2 exact-head Kotlin, app/Room/regression, CIA/PC and native receipt gates pass and the correct signed APK exists. Do not start the ordered packages below before Stage 2 certification.
- Outstanding blockers: Hosted native/packaging result and signed engineering APK.
- Safe handover commit: `cafaff7e095b4857391816a488bd602063cb237c` plus the published report commit.

### Ordered Stage 3 work packages

The application paths below are relative to `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/`. The named tests are under `lemuroid-app/src/test`. Keep each numbered change in a reviewable implementation commit.

1. **3A — Device experience.** Start from `mobile/feature/main/MainActivity.kt`, `shared/setup/UnifiedSetupSteps.kt`, `UnifiedSetupStore.kt`, `DeviceFitAssessment.kt`, `DeviceFitDestinations.kt` and `SystemExclusionStore.kt` in `shared/setup`. Complete draft reopen and revision conflict handling, evidence invalidation, optional firmware/BIOS and review-only recommendation flow. Check non-destructive exclusions separately from new Discovery admission in `shared/library/LibraryIndexWork.kt`. Connect the existing controls and presentation choices through `shared/input/ControllerMappingEditorContent.kt`, `shared/game/MotionArcSettings.kt`, `shared/presentation/GamePresentationProfileStore.kt` and `mobile/feature/main/Wave3Hosts.kt`. Run UnifiedSetupTest, UnifiedSetupScreenStateTest, DeviceFitTest, SystemManagementTest, ControllerMappingEditorModelTest, and SmartVisualTest. Accept when first and repeat setup preserve manual decisions across relaunch, exclusion restores prior cartridge identity, mappings persist, and the selected presentation is applied. Leave physical controls/gameplay evidence open until tested on device.
2. **3B — Storage and identity.** Wire the authenticated session from `shared/profile/ProfileSessionAdapters.kt` and `ProfileSessionCoordinator.kt` through `mobile/feature/main/Wave3Hosts.kt`, content and save actions. The feature flag in `retrograde-app-shared/.../library/db/entity/PlayerProfile.kt` is disabled; enable only after storage routing and access checks are exercised end-to-end. Extend existing console identity and ownership in `shared/cartvault` and `NativeConsoleInventory.kt`. Use `mobile/feature/product/SafeSaveScreen.kt`, `SafeSaveRecordedLibrary.kt`, `NativeStorageImportScreen.kt`, `shared/saves/SafeSaveHostAdapter.kt`, and library `BoundSaveRestore.kt` to preserve Manager data while connecting authenticated owners and remaining planned native restore adapters. Use the existing `mobile/feature/filemanager/FileManagerScreen.kt` and `shared/filemanager/SafFileStore.kt` for scoped transfer recovery. Run ProfileSessionCoordinatorTest, ProfileSaveRoundtripTest, SafeSaveRoomExtensionTest, SafeSaveHostAdapterTest, NativeStorageImportsTest, FileManagerTest and SafFileStoreBoundaryTest. Accept with authenticated owner isolation across restart, verified import/rollback and blocked cross-owner access, plus SAF provider recovery and retention of cartridge metadata and saves.
3. **3C — Player experience.** Work after 3B session ownership is authoritative. Route approved RANK-03-FINAL records through the five-gate services in `gemrating/GemDiscovery.kt`, `GemDiscoveryScreenModel.kt` and `GemDiscoverySurface.kt` into `mobile/feature/product/GemLibraryScreen.kt`; protect existing discovery and local ratings. Bind approved-content and profile-specific home/actions to `shared/profile/JuniorPlayroom.kt` and the playroom host in `mobile/feature/main/Wave3Hosts.kt`; keep session-limit enforcement disabled. Bind `gemrating/PlayerActivityService.kt` and `shared/game/GameSessionCheckpoint.kt` to session authority. Finish relocation/reassociation/delete using `shared/library/CartridgeFileAssociation.kt`, `CartridgeRecoveryManager.kt` and the existing cartridge destination. Run GemDiscoveryTest, GemDiscoverySurfaceTest, JuniorPlayroomTest, PlayerActivityTest, CartridgeFileAssociationTest and GameDeleterTest. Accept only with approved-source data, no hidden/blocked content launches, activity and saves isolated per session, and identity retained after storage operations.
4. **3D — PC and Maker.** Preserve `shared/game/pc/PcWineRuntime.kt`, `PcWineFolderTree.kt`, `PcJourneyProgressStore.kt` and `PcJourneyDestination` in `mobile/feature/main/Wave3Hosts.kt`. Bind folder recognition, persistent `PcCartridgeStore.kt` in the library module, runtime launch/exit and actual retained progress into one Shandalar path. Run PcJourneyProgressTest, PcCartridgeStoreTest, PcWineFolderBundleTest and PcWineExecutionTest, then demonstrate lawful device gameplay/save/exit/resume. Mount Maker Studio from `mobile/feature/cartmod/CartmodCreatorScreen.kt` using `feature/cartmod/maker/MakerStudio.kt`, `MakerProjectBrowser.kt`, `MakerStudioStore.kt`, `MakerEditorCodec.kt`, `MakerEditorValidation.kt` and `MakerDeterministicPacker.kt`. Add verified lossless legacy reopen/migration and native packer parity before creating an ordinary library cartridge. Run MakerStudioTest and MakerCreativeToolsTest, then verify create/edit/save/reopen/validate/package/play with real output.

## Execution position

- Current stage: 2, partial.
- Next stage: Stage 2 hosted completion, then 3A.
- Continuing or stopping: Continue from the existing exact-head workflows.
- Reason for stopping, if applicable: The remaining APK exit gate depends on hosted native compilation, receipt verification and signing.

# CARTDECK — Stage 3A / Checkpoint 1

Verdict: PARTIAL — repeat setup configuration seed implemented; verification pending.

- Owner-authorised parallel Stage 3 work isolated on `integration/stage3a-device-experience`, based on exact PR #464 head `3d70985378dd5ad6e284bfa44d78b8f767128ef9`. Candidate and master not modified.
- Source checkpoint: `879b177e4de717a2d98cc1de04f356c31738636e` (coordinator, production host, two regression cases). Both MainActivity first-use and Device Setup route already mount the same UnifiedSetupScreen.
- New setup sessions prefill completed console identities/volume selections and current System Management exclusions, rather than the stale exclusions recorded at prior setup. Persisted drafts take precedence; restart returns to the seeded configuration. DeviceFit review starts unacknowledged for a new session.
- Tests added in UnifiedSetupScreenStateTest for repeat completion and draft precedence/restart. Existing tests retained. Repository diff checked: only two setup source files and one test file. No Gradle execution or device acceptance claimed.
- No visual redesign; existing UI components retained. Specific approved setup screen design comparison and physical checks remain open.
- Exact-head Stage 2 workflow refresh: Kotlin 47573734431, Room 47573734443, Profile 47573734435, Wii 47573734440, standard APK 47573734487 and PC 47573734415 succeeded; CIA maintenance 47573734718 and consolidation exact native APK 47573734495 failed. Signed consolidated engineering APK remains unverified. Rollback 92332963 retained.
- Next: verify this checkpoint through applicable hosted gates; implement persistent draft edits and revision-conflict protection against changed records/system policy/manual choices; then optional firmware/BIOS and DeviceFit evidence/review. Do not claim repeat setup completion until those gates pass.
- No engine, performance, workflow, signing or deployment changes.

# Stage 3A — Checkpoint 2: capability-first setup and product screen verification

Verdict: PARTIAL — source delivered; exact-head engineering verification pending. Owner acceptance is separate and does not block independent subsequent product packages.

- Working draft PR #465, branch `integration/stage3a-device-experience`, source checkpoint `f45a4ca5b21861fcc93baf130ea1080ce4b9760c`. PR #464 and master remain protected. No native engine or production release changes.
- 3A.01 Unified Setup: owner screenshot identified first-screen overflow and wrong console-checklist-first journey. Canonical themed navigation replaces startup modal; capability-first welcome, recommended guidance, custom and resume options, persistent Skip to Shelf, fixed bottom actions and bounded scrolling. Recommended guidance opens existing profile, system management, firmware, SmartVisual, input-device and CARTVAULT routes; no automatic settings or storage changes. Custom drafts retain selections, manual choices and revision guard; optional BIOS path uses existing authorization. Guidance completion/skip do not falsely create a custom configuration record.
- 3A.02 DeviceFit: shared welcome and standalone product surface; live registry/hardware assessment plus CPU count, RAM and available storage; conservative comfortable/variable/demanding/ineligible/not-verified estimates; stale/refresh protection, manual choice preservation, path-free share diagnostics and optional firmware management. No game-speed benchmark or new emulator setting policy.
- Design reference: owner-approved direction in source PR #432, `docs/design/CARTDECK-SETUP-DEVICEFIT.md` at `66fb946a1af9092371728fa1baaf655d398443e7`; current product theme reused. Detailed design fidelity, actual screen render and focus evidence remain pending. Context-specific driver/renderer/settings invalidation and renderer/controller recommendation adapters remain open; do not invent performance thresholds or silently apply advice. Custom storage materialization and authenticated profile behavior depend on the canonical 3B work; do not introduce duplicate stores.
- Fast verification: `.github/workflows/product-screen-test.yml` (PRODUCT_SCREEN_TEST) reuses pinned Gradle, Android SDK and Robolectric checksum preparation; targeted host-side production Compose tests without native engine build/package steps. Added production component previews and synthetic states; host tests exercise portrait, short landscape, unavailable report, durable skip/guidance, DeviceFit reassess/share, setup revision and manual-choice regressions. PNG and XML/HTML artifact publication; optional exact-pixel golden comparison once reviewed reference PNGs are committed. No golden approval or rendered evidence claimed yet.
- Product Lab assessment: existing `freeDynamicDebug` core flavor and standalone debug ID mechanism are candidates. Need a dedicated internal debug ID (proposed `dev.prestwich.cartdeck.productlab.debug`), explicit launch/runtime and download protection, isolated fixture storage/permissions, and direct route catalog using the real production navigation/services. Validate native initialization dependencies before attempting build. No Product Lab APK or route catalog delivered yet. No modification of existing APK gates.
- Next checkpoint: inspect exact-head PRODUCT_SCREEN_TEST and fix compile/test issues; obtain PNGs and review against approved journey, establish reviewed golden references, verify canonical host navigation and guided route return. Complete context-specific DeviceFit evidence and review-only recommendations. Then progress to 3A.03–06 without waiting for Jonathan's device acceptance when engineering gates pass. Use Product Screen Test progressively; existing automatic production APK runs are still configured and unchanged.
- Numbered queue: 3A.01 Unified Setup; 3A.02 DeviceFit; 3A.03 System Management; 3A.04 MotionARC; 3A.05 Controller Mapping; 3A.06 SmartVisual. 3B.01 CARTVAULT; 3B.02 Profile Manager; 3B.03 SafeSave; 3B.04 Universal Save Import; 3B.05 File Manager. 3C.01 GEM Discovery; 3C.02 Player Activity; 3C.03 JUNIOR; 3C.04 Shelf; 3C.05 Cartridge Management. 3D.01 CARTMOD; 3D.02 PC-FINAL; 3D.03 Maker Project Studio; 3D.04 Maker Creative Tools.
- Reporting colors: grey queued, amber implementation/engineering verification, blue engineering complete awaiting Jonathan, green owner accepted, red technical blocker/failure. Visual queue each checkpoint; acceptance does not halt engineering. Keep source/visual/test evidence and latest APK link, and hand over before context exhaustion.
- Latest confirmed published APK remains 92452128, artifact 15957085375, run 47573734487 (PR #464 standard connected build; separate exact-native gate failed). Protected rollback 92332963.

## Stage 3A.01–02 — Checkpoint 3: full console assessment and responsive guidance

Verdict: PARTIAL — additional fixes committed; new exact-head screen and full APK gates pending. Source checkpoint `52b4a4028d8d52a355a921587e5670e832dfe9a0` on PR #465. Preserve #464, master and rollback 92332963.

- Prior checkpoint `5946355c3fe634cada70e0b9c6b109a52be73058`: PRODUCT_SCREEN_TEST 47585330043 passed 58 tests across six suites (zero failures/errors/skips), exact-head SHA verified inside artifact 15960257903. Inspected real portrait, landscape and standalone screenshots. Prior Room gate 47585330022 passed. Full APK 47585330042 failed twice before app compilation: five native recipe selection jobs reported GitHub installation API rate limit. No receipt or signing relaxation; no new APK produced.
- 3A.01: Fix capability-first setup catalogue to include canonical native configurations. Compact landscape actions to one pinned row, reset scrolling on stage transition, place guided actions before repeated assessment details. Actual production setup screen test seam reuses live path by default; fixture test exercises recommended guidance and finish using existing persistence and callbacks.
- 3A.02: Fix missing native systems from legacy-only catalogue. Assessment reports full recognised console roster without changing scanner or launch eligibility; user-facing native console names. Global display settings and connected gamepad evidence feed review-only recommendations via existing SmartVisual resolver and engine controller descriptions. Context digest binds current OS build, advertised hardware, global display preferences, connected gamepad count, runtime and firmware evidence; refresh on resume, display changes, input device changes and existing expiry. Actual GPU driver/backend and measured game speed remain runtime evidence, not inferred. No engine setting writes.
- Regression tests added for every recognised SystemID, actual assessment adapter, production recommended path. Source style long lines repaired. New screenshots and focused regression results required at published head; golden references remain unapproved. Product Lab deferred to progressive Stage 3 delivery.
- Next: inspect new exact-head PRODUCT_SCREEN_TEST results, fix deterministic compile/test failures, review rendered evidence and full signed ARM64 APK run. Retry only proven transient transport failures when quota permits. Verify APK artifact identity/signing and provide owner download; do not certify full APK before publication. Owner acceptance independent from engineering. Next independent product package 3A.03 System Management.
- Mandatory report footer: screen-test run/artifact, full APK run/download (label older builds accurately), next executable assignment. Visual numbered board every checkpoint. Last downloadable full APK remains 92452128, artifact 15957085375 from PR #464; does not contain redesigned setup.

## Stage 3A.01–02 — Checkpoint 4: themed screen edges and full APK formatting recovery

Verdict: PARTIAL — source corrections staged for one PR update; exact-head visual, functional and full APK verification required.

- Owner reported white borders in rendered evidence. Actual prior captures show a rounded setup panel with 12dp unpainted exterior and unthemed standalone DeviceFit content. Removed the outer setup panel margin/rounding, painted the full viewport with existing CARTDECK theme surface and explicit onSurface content colour; standalone DeviceFit uses the same full-size themed Surface. No image cropping or duplicate screens.
- Added host-side screenshot corner assertions against the real theme for welcome portrait/landscape and standalone DeviceFit; latest image evidence must be reviewed before acceptance. Existing safe-inset/content padding, compact footer and scroll behaviour retained.
- Prior exact HEAD `6b33f8d6912b8fa28e494296a867a7b3ff46930a`: PRODUCT_SCREEN_TEST 47587094443 and Room 47587094426 passed. Full APK 47587094429 passed all ten native preflights and aggregation; app build then failed main/test ktlint. Corrected every reported source-format finding. Added app main/test ktlint checks to PRODUCT_SCREEN_TEST without native packaging, with report artifacts. Existing full APK checks unchanged.
- Earlier failure logs confirm GitHub REST HTTP 403 on repository artifact listing, 5000/5000 core requests used, quota reset 2026-12-06 10:36:17 AEST. High commit cadence and repeated parallel artifact searches are plausible contributors; attribution of all requests is not established. Batch source changes on a staging branch and advance the PR once to reduce redundant PR-triggered builds. Further native artifact query consolidation should be a bounded CI repair only if recurring, without changing exact-receipt validation.
- No new signed APK or accepted golden references claimed. Next: verify current PRODUCT_SCREEN_TEST including corner assertions and formatter, inspect screenshots, verify full APK and publish its download. Next product 3A.03 System Management. Owner acceptance remains independent.

## Stage 3A.01–02 — Owner functional acceptance and approved polish

- Jonathan's physical functional PASS for Unified Setup and DeviceFit recorded on PR #465, comment 7449160606. Owner reports Wii U operates in full on his device. Accepted revision `c5b73e003c152d799d1c94804f6489acf6b4ddc9` preserved; PRODUCT_SCREEN_TEST 47590619158 and full APK 47590619179 passed; published full APK artifact 15962214599 and screen evidence 15962044946. Green functional acceptance with amber polish; do not reset acceptance or halt other product work.
- Owner approves polish plan: numerical DeviceFit assessment, separate hardware suitability, runtime availability, setup/cartridge prerequisites and observed gameplay; guided tasks with actual completion state; correct setup title; SIGNATURE default and saved theme inheritance; BIOS styling consistency; SmartVisual responsive controls in 3A.06.
- Source defect confirmed: existing estimate required at least one eligible engine with prerequisitesReady=true even for hardware suitability. Wii U Cemu uses null system-wide firmware readiness because keys are cartridge-specific, so an otherwise eligible device was classified as not verified.
- Bounded polish checkpoint `7cb4a5d0e673da82e6a09b4597c05fc78736dada`: separate hardware estimate from software readiness, distinguish cartridge-specific checks from missing BIOS/firmware and runtime unavailability; expose separate labels on existing production surfaces; regression cases for Wii U and independence of hardware classification from software readiness. Preset selection safety and engine settings unchanged. Exact-head CI pending.
- Remaining assessment work: numerical score with documented/calibrated model, meaningful device-specific CPU/GPU/RAM capability evidence beyond registry minimums and fixed demand tiers, and read-only integration of verified local gameplay/session evidence. A successful title is evidence for that device/engine/title/configuration, not a guarantee for the entire console. Do not fabricate scores or infer unavailable consoles from missing keys. Verify Wii U against owner device and actual engine evidence, no benchmark or emulator optimisation programme.
- Next: screen/functional verification of readiness separation, then complete approved score and guided setup polish. Continue 3A.03 independently; retain accepted full APK. Footer links to screen evidence and full APK on each checkpoint.

## Stage 3A.01/02 — Numerical capability and guided setup polish

- Owner instruction: finish 3A.01 and 3A.02 before changing chat. Prior owner functional PASS retained. The classification-separation revision `b53a310c74f2753685896093b4b6832472100fcb` passed PRODUCT_SCREEN_TEST 47593322266, Room 47593322317, and full APK 47593322282; signed build artifact 15963943530. Preserve this and original owner-accepted `c5b73e0` artifact 15962214599.
- 3A.02-P1 source delivered: DeviceFitScoring capability index v1. Overall reference 8 logical cores / 12 GiB RAM; console reference 2/2, 4/4, 8/8, 8/12 by declared demand class. Score = rounded 100 × min(capped core ratio, capped RAM ratio); per-console engine hardware eligibility gates the score; missing resource evidence is unrated and stale evidence not scored. This is provisional resource headroom, NOT calibrated CPU/GPU throughput, FPS or a guarantee. Graphics API compatibility remains an independent gate. Missing firmware, engine install and cartridge keys never reduce the hardware score. Calibration across real devices and actual GPU/CPU performance evidence remain open; do not fabricate performance estimates or claim 100 means all games playable.
- 3A.02-P2 source delivered: existing GemActivityStats callback-backed receipts retain locally attributed actual engine/version and software context hash from matching bound GameSessionCheckpoint. Local metadata is excluded from portable serialization and stripped on restore. Read-only DeviceFit aggregation distinguishes current-build local sessions, earlier-software local sessions and unattributed history, using only existing active legacy player authority. Unsupported multi-player authority yields no evidence; no duplicate activity store or emulator behavior change. Prior title history without local provenance does not prove this device's performance. A successful Wii U title is evidence for that engine/session, not all Wii U titles. No numerical bonus derived from uncalibrated gameplay.
- 3A.01-P1 source delivered: themed guided task cards with status from the current assessment, exclusions, profile selection and optional requirements; opened count explicitly not completed count. Capability index and expandable console rows shared with DeviceFit. Correct Setup/DeviceFit navigation titles; use existing curated SIGNATURE `signature-005` for fresh layout/default theme, retain persisted appearance on existing layouts; BIOS inherits the active shared theme rather than overriding it. Saved theme render test uses actual Arcana/Gilded preset. Remaining: check real route return and actual configuration status for remaining source/visual tasks; verify no appearance regression in legacy screens. SmartVisual responsive layout belongs to 3A.06.
- Source checkpoint `30294747a8374c701543f3e116eb8621e0da82f3`; staged coherently before one advance of PR #465. Tests added for resource scoring, Wii U firmware independence, portable receipt attribution stripping, new Signature default, selected-theme screenshot, plus all existing focused tests. Screen workflow includes these tests and ktlint; screen PNGs are required. No new CI results claimed until published head completes. Physical device verification of local engine attribution and full APK not yet available.
- Next: verify new exact-head PRODUCT_SCREEN_TEST, review actual screenshots (including saved appearance), fix confirmed defects, full signed APK publication, then close remaining polish evidence. Continue 3A.03 independently of owner acceptance. Keep all existing native receipt/signing gates, master, and PR #464 unchanged.

## Stage 3A.01/02 — Formatting recovery

- Revision `79507edf0fb9d61476d7b72edd4ced2182a3cd82`: host product compilation and focused tests succeeded, Room gate passed, all ten native preflight jobs and aggregation passed. Both PRODUCT_SCREEN_TEST 47595385780 and full APK 47595385819 failed the same app main Kotlin formatting gate. Confirmed findings confined to Cartridge.kt import ordering and DeviceFitPanel.kt import ordering and conditional braces. No API quota failure in this attempt.
- Formatting-only corrections staged at `f62193149503062b958c9adf53fe0abade9833af`. Existing functionality, tests, native receipt and signing gates preserved. Publish once and verify exact-head screen and full APK runs. Previous full APK 15963943530 remains the latest successful artifact until a new one is published. Owner functional acceptance remains intact; polish not yet certified.

## Stage 3A.01/02 — Owner visual acceptance and lighting compatibility recovery

- Jonathan confirms visual PASS for both 3A.01 and 3A.02, 6 December 2026. Functional PASS retained. Owner directs that 3A.03 begins only after full APK confirmation. Do not reopen accepted visuals absent regression.
- Revision `308e6938fcf208bd110a1d5a63a24ade1c53b56d`: PRODUCT_SCREEN_TEST 47596001950 and Room 47596001953 passed; direct rendered evidence artifact 15965046666. Full APK 47596001947 passed native preflight and formatting; full suite 1432 tests, one failure: CartdeckLightingTest.defaultIsOffAndLegacyAppearanceLoadsWithoutLighting, line 18. The legacy test instantiated ShelfLayout() assuming Original was default; owner-approved Signature default includes static neon lighting. This is an outdated test expectation, not grounds to remove legacy lighting checks.
- Recovery: explicitly exercise Original and missing-lighting legacy decode with the original assertions preserved; add separate Signature default lighting, persistence and Original selection assertions. Include CartdeckLightingTest in PRODUCT_SCREEN_TEST. No production source or runtime changes in this repair. Exact-head CI required; full APK not yet published. Previous successful APK artifact 15963943530 preserved. 3A.03 remains queued until signed APK confirmed. DeviceFit resource index is provisional, with physical gameplay provenance and throughput calibration still recorded as limitations, not a reason to rescind owner visual/functional acceptance.

## Stage 3A.02 calibration and 3A.03 staged commencement

- Owner functional/visual PASS for 3A.01 and 3A.02 retained. Current PR #465 head f84e7e63c659bcbe7df7f2a048a4001362dc720e passed PRODUCT_SCREEN_TEST 47607534575 (artifact 15969264895) and Room. Full APK 47607534551 passed prior formatting and lighting recovery but failed in packaging when the pinned XenDroid profile-source Git clone returned HTTP 403. The public repository and exact required commit 779680ade075d2d2a4c589c6a8d57a8e26c116c0 were subsequently verified accessible through GitHub. One bounded failed-job retry requested on the original run, not a gate bypass or source change. Last signed APK remains 15963943530 until current retry passes.
- Owner directs DeckFit calibration and commencement of 3A.03. Isolated branch integration/stage3a-system-management-polish begins from f84e7e6; no advance of PR #465 until its full APK passes.
- DeckFit reference calibration implemented in source: actual Android reported SoC identity, ABI, Vulkan version and total RAM; exact recognised Exynos 1380 and 2400-family reference profiles with published CPU/GPU measurement provenance, reference-backed versus provisional score distinction. Unknown silicon remains provisional, never mapped by phone marketing name. Console targets are normalization heuristics, not measured emulator minima. Existing gameplay evidence and readiness remain independent, no fabricated measured game performance. Expanded coverage, physical calibration and current driver's sustained throughput are not yet proven. See DECKFIT-CALIBRATION.md.
- 3A.03 first production polish increment implemented: reusable single themed system card list, human-readable names, search/hidden filtering, counts, independent Shelf/GEM and discovery switches and restoration, explicit preset target/apply, route title, existing authorisation/store/reassessment. Tests added for score reference coverage, independent switch actions and required screen capture. No game deletion, identity change, profile override or scanner implementation changes. Source checkpoint 86171e8536a77a33590adc05131bcafaa71e3136.
- Stage 3A.03 remains amber source in progress. Next once accepted APK is signed: publish isolated checkpoint into a draft PR for screen test and full build; inspect actual portrait/landscape images, verify persistence, authorization and real integration with Shelf/GEM/scanner, restore and manual import/launch preservation. Do not claim tests or rendered evidence before CI completes. Existing owner acceptance retained. Keep master and #464 protected.

## Stage 3A.03 — Accepted baseline consolidation and single active work PR

- Owner directs 6 December 2026: consolidate accepted work before advancing; only current product work PR open. Full APK recovery 47607534551 succeeded: engineering APK versionCode 92474230, versionName 1.17.0-DEBUG, package dev.prestwich.cartdeck.debug, SHA-256 7d206386f2ee5db04b1ab70cdde3343253d9293b851e74f088ad73ab40d3db09; artifact 15970163805. Screen test 47607534575 and Room gate 47607534539 passed. CI tested merge source ced9022b7c7e2a54178a608bec2059e877503d85. Owner's prior functional/visual acceptance for 3A.01/02 stands; physical testing of this new APK is not separately claimed.
- PR #465 merged by exact-head fast-forward of integration/wave3-consolidated from 3d70985378dd5ad6e284bfa44d78b8f767128ef9 to f84e7e63c659bcbe7df7f2a048a4001362dc720e. GitHub confirms merged/closed. PR #464 closed as parked master-target draft; integration baseline retained, master ca44a3fbe4b0b02c8792a54b19ced47dd8781393 unchanged. No production deployment.
- Separate draft #466 (B3-11 GEM adapter) closed/parked, not merged: exact head e099bb72e2a86174386fed4896820a409bd814b8 on b3-11-gem-record-adapter retained. Two changed files GemEvidencePackage.kt and GemEvidencePackageTest.kt absent from accepted baseline. Full APK 47595671145 failed early formatting; reconcile at 3C.01, do not lose or claim integrated work. Branches retained for traceability.
- Current work is exclusively integration/stage3a-system-management-polish, based directly on accepted integration baseline f84e7e6. Initial DeckFit calibration and 3A.03 UI changes committed at 3fed68556af12db283655c91f0c3a6aec9f92687. Open one draft PR against integration/wave3-consolidated, not master; run screen and full build gates. Staged source is not accepted until exact-head CI, visual evidence and physical acceptance as applicable. 3A.03 retains independent settings, authorisation and real library preservation; remaining validation is as specified in DECKFIT-CALIBRATION.md.

## Stage 3A.03–05 — Combined controls completion checkpoint

- Owner directs recovery of failed 3A.03 APK and continuation through 3A.04 MotionARC and 3A.05 Controller Mapping, retaining existing verified gameplay implementations. One active PR #467. Engineering baseline f84e7e63c659bcbe7df7f2a048a4001362dc720e / APK 92474230 (artifact 15970163805) remains protected; master unchanged.
- Exact head 0977650a50267afa076946a9c6bd120754fb5994: Room PASS; APK 47614073801 failed at ProductSetupScreensTest.kt:214 multiline expression formatting. PRODUCT_SCREEN_TEST 47614073811 compiled and executed 82 tests; one failed because the scroll selector matched both vertical and horizontal scroll nodes (actual XML artifact 15972802839). Corrected formatting and identified the production vertical scroll with a dedicated test tag; retain all independent visibility/discovery assertions. First rendered screenshot inspected; quick selection occupied excessive height and narrow card, so made its full-width preset section expandable and default collapsed. New rendering and full CI pending.
- 3A.04 MotionARC: inspected exact current source for Libretro MobileGameScreen/ControllerType/MotionArcSettings, hakuX NativeCoreActivity, ARMSX2 runtime, Xbox360Activity and WiiuVulkanRuntimeProbeActivity (GamePad/Pro). All previously accepted host dispatch and profile routes present. Existing implementation ledger records historical physical acceptances, not new exact-head physical tests. PS3 and New 3DS remain outside verified MotionARC scope. Reuse selected actual engine in CartridgeSetupSheet; shared native host resolver covers hakuX/ARMSX2/Xenia/Cemu and declines unsupported hosts; Quick Setup reads saved controller config instead of singleOrNull. Existing settings/pause menu inherits approved Signature default then saved appearance. Controller selection notifies canonical physical mapping session of updated inventory. No changes to engine/native gameplay dispatch, layout geometry, performance or accepted controls. Added host-route regressions.
- 3A.05 Controller Mapping: source found separate B2-04 profile editor mounted below UniversalControls with empty defaults and no gameplay consumer; it intercepted physical capture independently. Replace that mount with real named templates inside existing PhysicalControllerMappingPanel and NativeControllerMappingSession, retaining the same persisted library. Snapshot supported saved button mappings, preview valid scope/inventory-specific template into canonical ControllerMappingDraft; explicit Save mappings remains sole runtime write. Preserve legacy opaque profiles as incompatible/unapplied records, no guessed translation, no automatic global active marker, no claimed console-default runtime scope. Existing rename/duplicate/delete guards retained. Family-based themed, accessible button schematic uses reported/observed input codes and held state; clicking opens existing action picker, conflict review, undo/discard and save. This is a schematic, not exact hardware artwork. Direct Settings mapping-only link, cartridge and gameplay entry points share panel. Selected console inventory stays current. Tests for template safety, no uncommitted writes and schematic click/pressed state; product screen gate extended with existing MotionARC and mapping suites and required portrait screenshot.
- Source checkpoint 298934efc3147bc77c1a411ef1e9dc410266ca4a staged for single fast-forward PR #467 publish. 3A.03–05 source delivered for verification; do not claim fresh CI, visual acceptance or physical acceptance until evidenced. Verify exact-head screen and full APK, review System Management and mapping captures, confirm actual visibility/discovery persistence and physical mappings with device, confirm MotionARC previously accepted hosts remain linked, then consolidate together. Remaining explicit gaps: real-device controller and scope template round-trip, legacy profile translation and unsupported console-default authority; DeckFit limited hardware reference coverage. 3A.06 remains queued. No master merge or deployment.

## Stage 3A.03–05 — Final controller imaging and verified rollback

- Correction-only checkpoint 6d03c8e85b3cf297349f0d428e3540f05ca62542 passed PRODUCT_SCREEN_TEST 47623987599 (artifact 15977251310), Room 47623987662, and full APK 47623987692 (signed artifact 15977884385). Preserve as rollback; no new physical verification claimed. The predecessor screen run compiled and passed 116 tests but failed one blank-line ktlint rule; corrected without changing behavior.
- Owner directs finish Controller Mapping imaging, consolidate 03–05 and advance to SmartVisual. Final mapping imaging source adds theme-aware vector controller housing, family labels, detected-only accessible controls, live pressed state, full controller portrait test and required image, preserving existing canonical mapping transaction. This is family-based artwork, not exact device-specific hardware imaging. Final imaging source checkpoint fc0d513f5dcbc712c1e02291ec11629ce8fa5992. Verify exact-head screen and full APK before fast-forward consolidation; no master merge or deployment.
- 3A.06 source audit: MainActivity routes setup guidance and Settings SmartVisual to Wave3Hosts.SmartVisualDestination, which uses GamePresentationProfileStore and a scope-kind-only model with blank system/game IDs. The screenshot defect is in SmartVisualSettingsScreen.EnumFieldRow: fixed horizontal chips wrap one character at a time. Actual shared display route DisplaySettingsScreen uses DisplaySettingsStore (global/cartridge), supports Automatic/Original/Enhanced/Enhanced+, exclusive styles, borders, advanced and verified renderer options. Do not confuse draft storage with live application. Next: unify real runtime route, preserve stored draft profiles without silent overwrites, resolve scope identities and authorisation, responsive and scrollable presentation, test actual persistent choices and inheritance, review screens. No renderer performance development.

## Stage 3A.06 — SmartVisual staged commencement

- Final 03–05 imaging checkpoint f6b5abf6c1205b2fa60d1dd0ff144726756adb4d published on sole active PR #467; screen run 47629863312, full APK 47629863339, Room 47629863376. Wait for exact-head verified artifacts before consolidating, never merge an unverified visual change into accepted baseline. Previous signed artifact 15977884385 remains rollback.
- 3A.06 isolated source staging branch integration/stage3a-smartvisual-polish-staging, based on that exact final imaging head. Initial source checkpoint b7dbe1eddcb15259687f1fa8c4f9efa0034e1ee2: canonical SmartVisualDestination renders the existing DisplaySettingsScreen and DisplaySettingsStore with a single scroll container. Removes the duplicate fixed-horizontal draft-only interface from the live settings/setup route, retains the earlier GamePresentationProfileStore document and exposes truthful support notice if saved data or recovery state exists. No silent import, reset or overwrite of older settings. Shared heading differentiates global and cartridge context. New 320dp screen test writes Enhanced and asserts real global store persistence; required screenshot. Existing renderer policy and gameplay hosts untouched.
- Remaining 3A.06 scope: safe explicit review/import of earlier profile choices, true system-level runtime preference authority (global/cartridge currently canonical), source and scope identity, responsive visual presentation across orientations, existing engine capability restrictions, real persistence/inheritance and independent physical QA. Legacy draft scope IDs are not evidence of applied preferences. No performance or shader engine programme. Keep branch parked without a second PR until #467 merges; advance the sole active work PR only after the previous exact-head gate.

## Stage 3A.06 — Activation following owner acceptance

- Owner accepted final Controller Mapping shoulder correction; PR #467 merged at 4bab005ddba6ed67eff383b085f28d5477ed8537. Exact pre-merge screen and Room gates passed; full APK still running at inspection. Preserve signed artifact 15977884385 as rollback until a newer signed artifact is verified.
- Activate staged canonical display route on merged baseline, retaining all controller portrait/landscape tests and required artifacts. First UI pass promotes Sharp Pixels, describes smoothing trade-offs for sprite art, and hides unavailable Wii frontend effects without changing the recovery lock. Native renderers remain capability-gated. No shader or runtime preference migration yet; investigate console-specific coverage and pixel-preserving enhancement with actual output comparisons. Owner physical acceptance remains separate.

## Stage 3A.06 — Comparison interface and renderer audit

- Source checkpoints 2d3fe166 and 5bb2efb29: canonical quality cards now include clearly labelled synthetic visual guides; landscape test checks Sharp Pixels persistence and screenshot is mandatory alongside narrow portrait. Illustrations are not shader captures. Existing global/cartridge choices remain unchanged until explicit selection. No new settings authority.
- Entry points inspected: MainActivity Settings Display and SmartVisual, Wave3Hosts SmartVisualDestination, CartridgeSetupSheet, GameMenuActivity Libretro, XboxGameMenu native hosts, DisplaySettingsActivity TV, TVGameScreen and XboxGameControls border consumption. GameViewModelRetroGameView uses ShaderChooser at creation and observes canonical cartridge choices for live updates except Wii. Native HAKUX_SDL3, XENIA_ANDROID, CEMU_VULKAN, ARMSX2_ANDROID, ARMSX3_ANDROID and RPCS3_LIBRETRO are not proven to consume common image shaders; retain truthful restrictions rather than exposing inert controls. Wii frontend bypass stays protected. System-specific engine options require discovered namespace and valid options. No claim of new console shader support.
- Pixel-art investigation: ShaderChooser CUT/CUT2/CUT3 uses contrast blending and edge search; Sharp is existing distinct real renderer mode. Pokémon complaint consistent with smoothing but no title-specific frame capture obtained. Compare actual same-frame Original, Sharp, CUT tiers on GB/GBC/GBA and representative DS 2D title, plus mixed PS1 and 3D title, before changing automatic defaults or shader coefficients. Keep legacy explicit choices and native receipt gates. Actual game-output verification requires compatible runtime and representative game content, not synthetic UI previews. 

## Stage 3A.06 — Expanded SmartVisual catalogue and implementation sequence

- Prior exact head 2f310e3c: 127/127 automated tests passed; portrait and landscape produced in artifact 15982377517; formatter failed one blank line, corrected in next source. Room passed; full APK not yet verified.
- Owner directs one continuous scrollable catalogue with current headline quality choices retained and visually prominent authentic, artistic, graphics and screen options. Setup, application settings, cartridge setup and in-game menus share canonical authority. Global > console > cartridge inheritance to be implemented only with real runtime support. Native renderer adapters must distinguish live, resume, reopen and unsupported; do not claim application without receipt. Never restart automatically.
- Sequence within 3A.06: canonical scrollable interface and application status; Pixel Perfect integer scaling and Pixel Refined sharp-bilinear/band-limited sampling; expand only actual reported/exposed core options; CRT/LCD controls, composite and arcade monitor; native adapters; HD 3D resolution, texture filtering/upscale, AA and anisotropy; monochrome, illustrated, cel shading and cinematic; aspect/fit/position/dual screen/overscan, hardware/minimal/arcade/custom surrounds, brightness/contrast/saturation/gamma and accessibility; safe texture replacement packs; actual same-frame comparisons and moving gameplay; scope persistence, rollback and signed APK. Unimplemented options are read-only labelled concepts, never fake selections.
- Pixel Refined investigation starts with upstream sharp-bilinear (https://github.com/libretro/glsl-shaders/blob/master/interpolation/shaders/sharp-bilinear.glsl) and pixel_aa alternatives. Requires inspecting CARTDECK-pinned LibretroDroid renderer API and shader lifecycle, license and actual frame evidence; do not alias Sharp or CUT as a new effect. Reference titles Pokémon Yellow/Emerald/HeartGold, Sonic, Street Fighter III, FFIX, Mario 64, Metroid Prime, GT4, Shandalar. No new shader shipped in this checkpoint.

- Owner decision: existing Sharp Pixels is the canonical pixel-aware refinement mode, confirmed by pinned upstream defaultSharpFragment using density-aware interpolation. Remove duplicate Pixel Refined research card; no new native shader ID or ABI change. Advance to Pixel Perfect integer scaling, with viewport fit, touch mapping and dual-screen compatibility checks. Full APK may be batched until implementation completion; retain all verification gates. Section screenshot tests added; preceding screen run 127/128, failure at Help visibility after scrolling, repair scroll assertion without removing coverage. Room retry passed.

- Pixel Perfect source implementation: independent persisted boolean with global/cartridge inheritance; mobile Libretro measured aperture integer fit for fixed GB/GBC/GBA source geometry, centered inside existing guard, safe proportional fallback for undersized space and untouched unsupported/dual-screen geometry. No change to shader or native host. TV and other renderers not yet integrated. Automated geometry coverage added; physical output and exact integer rendering still require verification. Next authentic and artistic effects require real renderer capabilities; batch native modifications and retain receipt gates.

- Authentic display source batch: add pinned LibretroDroid host shader ID 7 (existing IDs unchanged), adjustable CRT/LCD intensity, monochrome green/amber/greyscale, bounded horizontal chroma-bandwidth composite approximation, and arcade phosphor/scanline mask. Explicit new modes use the optional patched host ABI, old host falls back safely and menu locks unsupported effects; CRT/LCD default strength preserves existing shaders. Canonical persisted strength preferences, capability gating, illustrated cards, portable native dispatch contract, receipt patch inventory and app tests added. Wii frontend bypass unchanged. Curvature, custom palette authoring, full NTSC signal emulation, native console parity and actual GPU output remain unverified/outstanding. No separate intermediate APK required; batch with remaining effects.

- Artistic treatments source batch: Illustrated links directly to existing Enhanced/Enhanced+ choices; Cel Shaded uses bounded screen-space luminance edge detection and colour quantization (not geometry-aware cel shading); Cinematic uses bounded saturation/contrast/warm highlights. Extend existing shader ID 7 with mode 7/8; preserve old identifiers and default paths. Native dispatch contract expanded to 27 combinations. Prior screen compile/tests passed but formatting failed; correct reported source style. Modern graphics audit confirms configured PPSSPP internal resolution/texture scaling and Reicast internal resolution, still subject to runtime-reported option gate. Actual shader output and native host compilation outstanding.

- Modern graphics source implementation: four canonical cards map only exposed and runtime-reported core options to resolution, texture enhancement, edge quality and filtering. PPSSPP resolution/texture scaling and Flycast resolution are configured; Dolphin efb scale, Citra resolution factor and Play! resolution/bilinear filtering now classified. Saved choices use existing namespace persistence and resume-time core variable application. No unreported values invented. Global menu explains cartridge selection requirement. Native hosts remain explicitly unavailable until real configuration adapters exist; anti-aliasing/filtering only selectable when exposed and reported. GPU receipt and restart acknowledgement outstanding.

- Native SmartVisual ARMSX2: canonical per-cartridge renderer preference with inherited global and legacy armsx2-runtime fallback; validated Vulkan/OpenGL values, startup consumer calls existing NativeApp renderer methods, old competing menu selector removed. Restart required; no claim of applied renderer receipt. Xenia/hakuX/Cemu graphical startup values remain blocked pending pinned-source consumer validation; do not expose diagnostic toggles or surface size as internal resolution.

- Xenia/hakuX startup adapters: pinned XenDroid gpu_flags.cc and vulkan_texture_cache.cc validate anisotropic_override -1/2/3 (default/2x/4x); pinned hakuX native/app/app_main.c validates fxaa=0/1 and upscale=bilinear/sgsr. Canonical cartridge options feed existing launch arguments only when explicitly saved; restart required, defaults untouched. hakuX scale parser identified but supported range not yet validated. Cemu host GET_VARIABLE path identified; new options require actual upstream core consumer and JNI transport. No Cemu graphics control claimed. Actual native application remains unverified.

- Cemu native resolution transport: pinned core defines cemu_internal_resolution and consumes it; expose native/0.75x/1.5x/2x only, startup JNI setter with old-host fallback, atomic choice reset on prepare, override only when exact runtime core option value is advertised. Graphic packs may override resolution; game compatibility and native receipt remain open. Xenia draw scale flags exist but pinned UMA readback restrictions require compatibility validation before exposure. ARMSX2 native setSetting API identified but exact key/packaged ABI verification outstanding. No intermediate APK acceptance.

- ARMSX2 resolution adapter: pinned NativeApp.renderUpscalemultiplier(float) connected through additive Java bridge; explicit native/1.5x/2x choices, startup only, old-host missing-symbol fallback. Fixed reported debug import and DisplayEngineOptionsTest formatting. Device acceptance and shipped JNI receipt still required. Xenia scaling remains compatibility restricted for UMA readback; hakuX scale range not confirmed. Screen presentation/accessibility/custom art still open.

- Owner-approved SmartVisual final scope: freeze 18 implemented feature areas for development (defects only); F1 presentation, F2 colour/accessibility, F3 surrounds/texture management, F4 visual polish, F5 consolidated verification. Defer unsupported Xenia/hakuX resolution expansion and advanced renderer enhancements. F1 adds canonical 100/90/75% proportional aperture fit with alignment, preserving measured glass, dual-screen geometry and integer scaling. Source tests added; CI/device evidence pending. Native and dual-screen sizing not overridden.

- F1 source closure: explicit Fit/Compact/Small and Top/Centre/Bottom selections; dedicated Aspect ratio and layout section surfaces only installed-core verified aspect/widescreen, dual-screen layout/gap/position and overscan options through existing canonical core variable consumer. Removed duplicate research and generic controls. Native and unreported core options retain original fit, no forced crop/stretch. F1 development closed at supported scope; compile, formatting, screenshots and device evidence retained for F5. Unsupported renderer-specific additions deferred under owner-approved scope.

- F2: canonical colour treatment and intensity, additive pinned shader modes 9–19, brightness/dimming, high/soft contrast, richer/reduced saturation, gamma lift/darken, red-green and blue-yellow distinction aids, greyscale. Single-pass treatment deliberately replaces existing look while active; OFF restores previous look without mutating imageQuality. Compatible Libretro only; Wii bypass preserved; old host constructor rejection falls back. Not medical colour correction. Native/GLSL build, screen and device proof pending F5.

- F3 source: local bounded artwork import (8 MB encoded, max 4096 dimensions, sampled <=2048), atomic PNG storage with content hash, persistent global/cartridge selection, hardware/arcade trim and custom artwork rendered only outside measured video bounds in mobile Libretro and standard native touch shell. Border Off hides artwork; maximised native frame unchanged. No texture-pack import advertised: shipped loading paths not established. Device/compile and visual evidence outstanding. Artwork library deletion/preview and maximised host parity remain open.

- F3 development closure: imported artwork thumbnail cards, confirmed shared artwork deletion, missing artwork falls back to existing hardware, maximised native hosts consume selected artwork without moving video or touch geometry. Texture packs deferred at shipped-loader boundary. F4 starts with real previews and removal of stale catalogue duplication. Compilation/visual/device verification remains F5.

- F4 source closure: consistent illustrated colour-treatment cards using matching standard-intensity transformations, selected-state semantics, built-in surround cards, deferred research reduced to compatibility note, expanded real Compose screenshot capture list covering colour/accessibility/position/layout/artwork. F5 starts: native contract extended to all 60 mode/strength combinations and invalid mode 20. No images or signed APK claimed until exact-head artifacts exist. Preserve rollback baseline; do not merge before actual owner acceptance.

- Owner acceptance correction: Ape Escape PS1 Modern Graphics failed (empty cards). PCSX ReARMed enhanced resolution now accepts the exact active-core report for the pinned NEON enhancement key without enabling speed hacks. Late registration capture added; empty early report cannot erase same-build cache. Unsupported graphics cards hidden. Decorative trim settings removed and render path disabled for all gameplay hosts; original hardware and border controls retained, imported artwork untouched. Regression test and screenshot inventory updated. Signed APK and owner retest outstanding.

## Commission 001 — Stage 3A SmartVisual closeout, performance programme, PS3 integration & Stage 3B commencement

- Scope executed on active draft PR #468 (`integration/stage3a-smartvisual-polish`, targeting `integration/wave3-consolidated` @ `4bab005d`); master (`ca44a3f`) and rollback signed APKs (`16032946342`, `15977884385`, `15970163805`) untouched. No merge into master or public deployment.
- **Assignment A (Stage 3A SmartVisual):**
  - Root-cause fix for Ape Escape PS1 Modern Graphics: `DisplayEngineOptions` now recognises `PCSX_REARMED_MODERN` and `PPSSPP_MODERN` (previously excluded), supplies binary/upstream-verified pre-gameplay authoritative options (`PCSX ReARMed`, `Mupen64Plus-Next`, `PPSSPP`, `Flycast`, `Dolphin`, `Citra`, `DeSmuME`, `melonDS`, `Play!`) alongside live-discovered runtime variables, applies saved overrides at startup BEFORE `retro_load_game()` (`GameViewModelRetroGameView.initialize`) while preserving Wii recovery and controller priority overrides, captures late variables cleanly on resume and menu open (`BaseGameActivity`), and surfaces explicit `"Applies live"` vs `"Reopen game to apply"` badges plus active renderer identity.
  - Surround correction: retired decorative `"arcade"` trim writes in `DisplaySettingsStore` (preserving read continuity) and removed dead `SurroundLookGuide`; CARTDECK hardware borders and imported custom artwork preserved.
  - Presentation polish: wrapped `DisplaySettingsScreen` and `SmartVisualDestination` in themed dark `MaterialTheme.colorScheme.surface` / `onSurface` rendering (fixing unpainted white-background contrast defect observed in Robolectric PNGs) while keeping parent scroll containers intact. Added `docs/engineering/SMARTVISUAL_CAPABILITY_MATRIX.md` and `smartvisual-psx-modern-graphics.png` capture gate.
- **Assignment B (Performance & autonomy):**
  - Application: deferred non-critical WorkManager startup enqueues via main-looper `IdleHandler` (`MainProcessInitializer`); re-enabled Coil memory cache with revision-keyed invalidation for custom covers (`Cartridge`); added bounded 32-entry LRU vector cache (`CartridgePainter`); hoisted shelf-wide GripArc badge observation off per-cell composition (`GripArcProfiles` + `ShelfBoard`); gated `DropSurface` root-bounds tracking to arrange mode and hoisted row next-cell lookup (`ShelfBoard`); memoized shelf projections (`HomeScreen`) and single-pass O(N) recent-game scan (`HomeViewModel`); removed 4 duplicate Room `selectShelfGames()` subscriptions and deduplicated `Wave3ProfileHost` (`MainActivity`); debounced `InputDeviceListener` bursts (`DeviceFitDestinations`).
  - Gameplay & thermal autonomy: removed artificial 200ms debounce delay on terminal `Ready`/`Loaded` states (~400ms launch speedup), cached `audioPerformanceCounters` reflection method, moved 60Hz `CoreFrameRendered` timing collector off `Dispatchers.Main.immediate` to `Dispatchers.Default` (`GameViewModelRetroGameView`), avoided reactive lighting `StateFlow` collection/animation when disabled (`MobileGameScreen`), and added read-only `ThermalStatusMonitor` (`PowerManager` status + headroom) to diagnostics without silently degrading visual quality.
- **Assignment C (PS3 packaging & integration):**
  - Confirmed pinned ARM64 builds (`ARMSX3` @ `d396f0b6`, `rpcs3-libretro` @ `993a9914`) already built and unexpired in GitHub Actions run `47613990486` (`PS3_ENGINE_armsx3` `15974683193`, `PS3_ENGINE_rpcs3-libretro` `15974550605`); updated `.github/workflows/cartdeck-ps3-owner-test.yml` default `ps3_source_run_id` from expired `44012020331` to `47613990486`.
  - Connected `Ps3RuntimeActivity` to `GemActivityStats` Player Activity recording, `ThermalStatusMonitor` diagnostics, and `GameSessionCheckpoint` failure observation (`FAILED` + `nativeError`).
  - Added `scripts/ps3/test_ps3_packaging_contract.py` (5 contract tests) and `docs/engineering/PS3_ACCEPTANCE_PROGRAMME.md` (11-gate physical acceptance programme distinguishing packaging readiness, host integration, guest execution, and physical gameplay acceptance).
- **Assignment D (Stage 3B commencement — 3B.01–3B.03):**
  - `3B.01 CARTVAULT`: aligned default console owner to canonical `PlayerProfile.LEGACY_OWNER_ID` with legacy `"default-profile"` continuity (`resolveCartVaultProfileId`) and connected live `NativeConsoleInventory.volumes` + `ps3Titles` (loaded on `Dispatchers.IO`) to `CartVaultConsolesDestination`.
  - `3B.02 Profile Manager`: kept `PlayerProfile.MULTI_PLAYER_ENABLED = false` per register rule; wired `ProfileSessionAdapters.idleFence` (`GameProcessLock` + `SaveStorageLease` + `!BoundSaveRestore.recoveryPending`) into `ProfileManagerDestination` profile switching and moved registry writes onto `Dispatchers.IO`.
  - `3B.03 SafeSave`: added production `SafeSaveRestoreAdapters.pspModern(store, modernSaveRoot)` backed by `SafeSaveStore.restore` (atomic swap + SHA-256 verification) and routed `SafeSaveRecordedLibrary.restorePspSnapshot` through canonical `SafeSaveRestoreExecutor` with full safety-backup and journal recording.
- **Verification & physical boundary:** Whole-repo `ktlintCheck`, 47/47 Python CI & PS3 contract tests, and targeted Android unit + Compose product-screen suites verified locally; hosted exact-head CI runs (Kotlin gate, Room gate, `PRODUCT_SCREEN_TEST`, consolidated signed APK) triggered on push. Physical on-device GPU output verification (SmartVisual), thermal/frame-pacing device profiling, and 11-gate PS3 physical gameplay acceptance remain required owner gates prior to merge.


## Commission 001 — 7 December requirements reconciliation and continuation

- Read [Commission continuation requirements](COMMISSION_001_CONTINUATION_REQUIREMENTS.md) before further development. Active Drive roadmap v3.0 addenda (default frame-skip/input-latency measurement and unified saves/states database), UX/QA/licensing boundaries and Maker Owner Test 01A/01B are now explicitly indexed in-repo, together with all 20 numbered packages. Bounded review only; not exhaustive Drive parity. APK 47800371207 failed one of 1464 tests (CartridgeV1RepairTest.originalArtworkAndCustomPrecedenceSurviveReset); fix before signing, then advance 3B.04/05 and remaining ownership/save dependencies. No product source changed by this documentation checkpoint.

## Evening Engineering Commission — APK recovery, Stage 3B completion, Stage 3C progression, Performance Probe & Stage 3D commencement

- **Branch & PR:** `integration/stage3a-smartvisual-polish` — active draft PR #468 targeting `integration/wave3-consolidated` (`4bab005d`). `master` (`ca44a3fbe4b0b02c8792a54b19ced47dd8781393`) and protected rollback APKs (`16032946342`, `15977884385`, `15970163805`) untouched. No merge into master or public deployment.
- **APK Regression Recovery (`e3f156b8`):**
  - Root cause: `Cartridge.kt` had enabled Coil `memoryCachePolicy(ENABLED)` for `customCoverUri != null`, breaking `CartridgeV1RepairTest.originalArtworkAndCustomPrecedenceSurviveReset` (which requires `DISABLED` so in-place custom cover replacements/resets never serve stale cached bitmaps).
  - Fix: Restored `memoryCachePolicy(if (game.customCoverUri != null) DISABLED else ENABLED)` while retaining `ImageRequest` memoization and full memory/disk caching for standard covers. Updated `PerformanceOptimizationsTest.kt`; left `CartridgeV1RepairTest.kt` unmodified.
  - Verified 1,464/1,464 mandatory tests locally and on hosted CI (`PRODUCT_SCREEN_TEST` `47811250161`, `Room schema` `47811249875`, `Xbox 360` `47811249841`, `GC-01` `47811249861`, `PS2-01` `47811250106`, `CI-01`, `DC-01`, `PERF-XB`, and `CARTDECK APK` `47811250241`).
- **Stage 3A Protection:** Preserved accepted 3A.01–3A.05 and Commission 001 SmartVisual work with zero feature expansion; physical acceptance remains owner gate.
- **Stage 3B — Storage & Identity (3B.01–3B.05):**
  - `3B.01 CARTVAULT`: Connected `BiosManager` readiness (`detected` of `total` recognised files), live native engine storage volumes, PS3 installed & archived title actions (`SaveStorageLease`-guarded), direct navigation to Firmware/BIOS & SafeSave & File Manager, and Junior read-only permission enforcement in `CartVaultConsolesDestination`.
  - `3B.02 Profile Manager`: Kept `PlayerProfile.MULTI_PLAYER_ENABLED = false` per register safety boundary; added atomic `JuniorAllowlistStore` (`filesDir/cartdeck/junior-allowlist.txt`, default-deny) with Manager-authenticated allowlist card in `ProfileManagerDestination`; fixed compact-portrait `Archive` label wrapping in `ProfileManagerScreen.kt`.
  - `3B.03 SafeSave & 3B.04 Universal Save Import`: Added `UnifiedSaveInventoryService` (owner roadmap v3.0 unified saves/states inventory aggregating cartridge-bound battery/states/memory-cards/ARMSX2, `SafeSaveDatabase` Room snapshots, and native console storage across DC/GC/Wii/WiiU/3DS/Xbox/X360/PS3/PC with explicit cross-engine state-restore refusal), extended `SafeSaveRestoreAdapters.boundFile(...)` (canonicalized atomic `BoundSaveRestore` path beyond PSP), and wrapped `SafeSaveRecordedLibrary` in dark Material 3 `Surface` displaying the live unified inventory.
  - `3B.05 File Manager`: Wrapped main browser, `ConsoleStorageScreen`, and embedded `SafeSaveScreen` sub-panels in `FileManagerDestination` with dark Material 3 `Surface`, eliminating unpainted white background defects caught during rendered screenshot verification.
- **Stage 3C — Discovery, Activity & Playroom (3C.01–3C.05):**
  - `3C.01 GEM Discovery`: Reconciled parked PR #466 (`b3-11-gem-record-adapter` @ `e099bb72` — `GemEvidencePackage.kt` + 21-test `GemEvidencePackageTest.kt`) cleanly formatted to whole-repo ktlint and connected `GemEvidencePackageAdapter` into `GemManagementScreen.kt` (verifying optional `filesDir/cartdeck/gem-evidence-package` against the loaded catalogue identity index without fabricating metadata).
  - `3C.02 Player Activity`: Preserved Libretro + PS3 activity recording (`GemActivityStats`) and verified clean routes.
  - `3C.03 JUNIOR Playroom`: Upgraded `JuniorPlayroomScreen` to approved one-cartridge-at-a-time presentation (`Cartridge N of M`, prominent Play button, Previous/Next touch & controller navigation, Manager settings exit, session-limit enforcement kept disabled); connected `JuniorAllowlistStore` persistence in `JuniorPlayroomDestination` and hoisted `launchIfPermitted` in `MainActivity.kt` to enforce Junior allowlist across Shelf, Cartridge Detail, GEM picks, and CARTVAULT guest launches.
  - `3C.04–3C.05 Shelf & Cartridge Management`: Protected accepted behaviour and custom-artwork precedence (`CartridgeV1RepairTest`).
- **PS3 Packaging & Performance Instrumentation:**
  - `PS3`: Preserved 8-rung distinction; verified 5/5 `scripts/ps3/test_ps3_packaging_contract.py` tests and monitored `CARTDECK PS3 real ARM64 engines` (`47811250004`).
  - `Performance`: Added `GameplayPerformanceProbe` (default-settings startup-to-first-frame ms, frames observed, frames skipped for >25ms gaps excluding pause, longest frame gap ms, input dispatch latency average/max) wired into `GameViewModelRetroGameView.kt` diagnostics (`perfProbe` + `diagnosticTail`) with zero default-UI clutter or visual degradation.
- **Stage 3D — Creation & PC (3D.01–3D.04):**
  - `3D.01 / 3D.03 / 3D.04 Maker Project Studio & Creative Tools`: Added atomic `FileMakerStudioStorage` + `MakerStudioStore.open(context)` and replaced placeholder card in `CartmodCreatorScreen.kt` with live persistent **CARTMOD Maker Project Studio** (`Create`, `Edit`, `Duplicate`, deterministic `Package` receipt, two-step `Delete` confirmation) plus touch-first **8×8 GB/GBC Tile Editor** (4-colour palette + Undo/Redo) and **8×6 Bounded Map Grid Editor** (Undo/Redo). Truthfully notes ENG-05 native ROM binary compiler and GBA targets remain gated separately.
  - `3D.02 PC-FINAL`: Wrapped `PcJourneyDestination` in themed dark `Surface`; Shandalar live device acceptance remains physical gate.
- **Verification:** Whole-repo `./gradlew ktlintFormat --continue` + `./gradlew ktlintCheck --continue` **PASSED (0 violations)**; full mandatory `:lemuroid-app:testFreeBundleDebugUnitTest` **PASSED: 1,496 / 1,496 tests (0 fail, 0 err, 0 skip)** including 21 reconciled `GemEvidencePackageTest` tests and 11 new `Stage3BTo3DVerificationTest` tests with 6 visually inspected dark-surface rendered product screenshots (`stage3b-cartvault-consoles.png`, `stage3b-profile-manager.png`, `stage3b-safesave-library.png`, `stage3b-file-manager.png`, `stage3c-junior-playroom.png`, `stage3d-maker-studio.png`); 5/5 PS3 contract tests & 211 standalone Python CI tests PASSED.

## Elliot Shaw — Stage 3 Product Completion & Owner Correction Commission (8 December checkpoint)

- **Owner Acceptance Baseline (`f223065c` / APK `16062494370`, PR #468 `#issuecomment-7493678127`):** 7/15 PASS, 8/15 PENDING.
  - **Owner Accepted (🟢 preserved, not reopened):** Stage **3A.01–3A.06** (DeviceFit, Permanent Setup, System Management, MotionARC/Controllers, Accessibility, SmartVisual Ape Escape Modern Graphics + hardware surrounds), **SafeSave functional**, **File Manager functional**, **Shelf**, **Cartridge Management**, and **Default-settings gameplay performance**.
  - **Pending Owner Acceptance:** CARTVAULT, Profile Manager, Universal Save Import (Final Fire & formats), JUNIOR Playroom, GEM Discovery & Player Activity, CARTMOD Maker, PC-FINAL (Shandalar), separate encrypted PS3 owner-test APK.
- **Branch & Protection:** Continued on active draft PR #468 (`integration/stage3a-smartvisual-polish`, targeting `integration/wave3-consolidated` @ `4bab005d`). Protected `master` (`ca44a3fbe4b0b02c8792a54b19ced47dd8781393`) and verified rollback APKs (`16062494370`, `16032946342`, `15977884385`, `15970163805`) untouched. Parked PR #466 already closed.
- **3B.03 SafeSave Visual Compliance:**
  - Added `SafeSaveBrandTheme.kt` (`canonicalPurpleGoldCreamPalette` derived from `CartdeckCuratedDesigns.ARCANA_GILDED_ID`: deep amethyst `#17101F`, royal purple `#362347`/`#4B345E`, antique gold `#E7C67F`, warm cream `#F3E8D5`, gilded borders `#BDA16F`), replacing legacy hardcoded electric turquoise (`#19F5DA`) / near-black Material defaults across `SafeSaveSurface`, `MainTopBar` (`SAFESAVE` / `SAFESAVE_LIBRARY`), `SafeSaveScreen` (all dialogs), `SafeSaveRecordedLibrary` (all dialogs + unified inventory), `SafeSaveScreens` (`BackupLibraryScreen`, `RestorePlannerScreen`, `ImportHistoryScreen`), and `NativeStorageImportScreen`, while preserving any player-saved custom/curated appearance (verified against `LIGHT_ID`).
- **3B.04 Universal Save Import & Final Fire GBA Recovery:**
  - Added pre-commit `inspectNativeCandidate(...)` validating format, file size, destination binding, and existing save conflicts before confirmation; upgraded `importNativeSave(...)` to run strictly on `Dispatchers.IO` and return `NativeImportCommitResult` (exact bytes, SHA-256, destination name, replacement flag, Room history status, rollback `importId`).
  - Added structured `SaveImportReceipt` (`SaveImportOutcome` + `SafeSaveReceiptCard`) surfaced in `SafeSaveSurface` and `NativeStorageImportScreen` showing Game, Console, Profile, Save type, Existing progress/backup status, Verification detail, explicit separation between verified file storage vs confirmed in-game recognition, and next action. Directs raw saves opened via Restore Backup cleanly to `Import native save`.
  - Added `SafeSaveCommissionVerificationTest` verifying zero electric turquoise pixels across rendered SafeSave screens, `LIGHT_ID` preservation, receipt display, and full Final Fire GBA end-to-end inspect/commit/SHA-256/invalid-file-refusal/conflict-backup/byte-for-byte rollback.
- **3C.01 GEM Curated Three-Game Discovery & Real Reroll:**
  - Added `GemCuratedSession.kt` and upgraded `GemFinderScreen.kt` from the repetitive 20-item feed to **three distinct curated games + prominent Reroll** with session-tracked rotation (no repeats until eligible pool exhausted; graceful cycle restart and small-pool handling).
  - Differentiated candidate pools across **GEM Picks** (taste/starter picks), **Shelf Finds** (player's installed shelf only, prioritising unplayed/revisit titles), **Hidden Gems** (unowned deeper catalogue excluding top-prominence headliners `qualityPrior >= 88.0`), and **DeckFit** (touch-suitable titles ordered by touch fit). Enforces `SystemExclusionStore` and Junior allowlist; replaced clipped horizontal tabs with clean wrapping `FlowRow` chips; preserved Discovery Preferences, Surprise Me, Game Intelligence navigation, and reconciled `GemEvidencePackage`.
  - Added `GemDiscoveryCommissionVerificationTest` with rendered before/after Reroll and per-mode screenshots (`gem-picks-initial.png`, `gem-picks-reroll.png`, `gem-shelf-finds.png`, `gem-hidden-gems.png`, `gem-deckfit.png`).
- **3D.02 PC-FINAL Folder-First Setup (Shandalar Flow):**
  - Added obvious **`Add PC Game`** entry points reachable from **Shelf** (`Shelf tools → Add PC Game`) and **CARTVAULT** (`Add PC Game (Folder-First)` hero action + `PC Games` tile) without hiding folder-first import behind `BuildConfig.PC_WINE_NATIVE_ENABLED`.
  - Redesigned `PcWineImportSettings.kt` around the explicit 4-step workflow **`1. Select Game Folder → 2. Select Executable → 3. Confirm Cartridge → 4. Play`**: persists SAF read permission when granted, auto-selects unambiguous game EXEs (`choosePreferredPcExecutable`) with manual override, provides editable cartridge name confirmation, surfaces honest storage & Windows runtime readiness status, and exposes `Play Now` / `Open on Shelf` after creation. Separated secondary routes (`Single Windows Executable (.exe)`, `Disc Image or Installer (ISO)`, `Manage installations` runtime/guest disk setup).
  - Added `PcFinalCommissionVerificationTest` verifying EXE auto-selection/override, Shandalar folder bundle creation, durable reload, cold-reopen save continuity (`SAVES/CAMPAIGN.SAV`), and rendered screens (`pc-add-game-folder-first.png`, `pc-add-game-shandalar-confirm.png`). Live Shandalar execution on physical device remains an owner runtime gate once Windows runtime is provisioned.
- **3D.04 ENG-05 Maker Native Export Boundary:**
  - Audited `spikes/cartmod-maker/EXPORT_ADAPTER_CONTRACT.md`: confirmed `GBC.exporter = BLOCKED_NATIVE_RUNTIME_PROOF`, `GBA.exporter = BLOCKED_NATIVE_RUNTIME_PROOF`, and `PSP = OUT_OF_CURRENT_SCOPE`. No native GB/GBC ROM compiler exists in-tree; Maker Studio remains cleanly gated at validated project authoring + deterministic package receipt without fabricating playable ROM output.
- **Section 10 Performance Probe Cadence Fix:**
  - Updated `GameplayPerformanceProbe.kt` to assess frame-pacing gaps against explicit or adaptively inferred engine frame cadence (60Hz `17ms`, 50Hz PAL `20ms`, 30fps `33ms`, threshold `1.5× budget`) rather than a fixed `25ms` skip threshold, eliminating false skipped-frame counts on 30fps and 50Hz PAL titles while accurately flagging genuine stalls.
- **Section 9 PS3 Separate Owner-Test Packaging:**
  - Verified latest exact-branch PS3 source run `47820776038` holds unexpired pinned builds (`PS3_ENGINE_armsx3` `16064972396`, `PS3_ENGINE_rpcs3-libretro` `16063152119`); refreshed `.github/workflows/cartdeck-ps3-owner-test.yml` default `ps3_source_run_id` to `47820776038` while preserving `refs/heads/master`, `publish_apk: false`, `distribution_licensing_cleared: false`, and passphrase-encrypted `CARTDECK_PS3_OWNER_TEST_ENCRYPTED` distribution gating intact.

## Elliot Shaw — Owner Correction Commission 002 (Production Completion & Visual Compliance Checkpoint)

- **Owner Retest Inputs:** Physical retest (`#issuecomment-7505944273`) & supplementary feedback (`#issuecomment-7508514833`) on verified APK `16106729190` (`a6d18d13`).
- **Branch & Protection:** Continued on sole active draft PR #468 (`integration/stage3a-smartvisual-polish`, targeting `integration/wave3-consolidated` @ `4bab005d`). Protected `master` (`ca44a3fbe4b0b02c8792a54b19ced47dd8781393`) and verified rollback APKs (`16106729190`, `16062494370`, `16032946342`, `15977884385`) untouched. No merge into master or public deployment.
- **Assignment 1 — Storage Browser Crash Fix & Complete Storage Management (3B.05):**
  - Fixed `Settings → Storage Browser` crash caused by main-thread SAF/symlink resolution and unguarded `DocumentFile` / `persistedUriPermissions` calls: `SafFileStore` canonicalizes symlinked app-private directories and guards all SAF calls in `runCatching`; `MainNavigationRoutes.findByRoute` safely falls back to `HOME`; `FileManagerScreen` loads SAF grants and storage inventory off the main thread (`Dispatchers.IO`) and dispatches UI state on `Dispatchers.Main.immediate`.
  - Added `StorageManagementInventory.kt` computing single-pass, non-double-counted storage breakdown across all 11 CARTDECK storage categories (saves, states, SafeSave backups, cartridges, PC bundles, BIOS/firmware, custom covers, surrounds, caches, etc.) plus separated external SAF folders and `GameProcessLock`/`SaveStorageLease`-guarded disposable cache cleanup.
  - Added `StorageBrowserCommissionVerificationTest` (5/5 tests) with visually verified `storage-browser-summary.png`, `storage-browser-category-drilldown.png`, and `storage-browser-empty.png`.
- **Assignment 2 — Profile Manager & JUNIOR Production Journey (3B.02 & 3C.03):**
  - Preserved `PlayerProfile.MULTI_PLAYER_ENABLED = false` and Manager credential gates. Prevented archiving or demoting the last active `MANAGER` (`ProfileLifecycle.kt`); auto-seeded canonical Owner `MANAGER` baseline before adding Junior/Standard profiles and added authenticated `recoverOwnerManager` recovery for upgraded devices stuck with only a Junior profile (`Wave3Hosts.kt`).
  - Made `Wave3ProfileHost.state` Compose-reactive with disk-first `persistAsync` (keeping `LegacySafeSaveAccess` disk checks in sync) and Main-thread `NavController` dispatch. Added tappable current-player pill (`Owner` / `JUNIOR · <name>`) in `MainTopBar`, restricted JUNIOR bottom dock (`Playroom` + `Switch player`) in `MainNavigationBar`, rebuilt `ProfileManagerDestination` with clear Player Selection / 4-step JUNIOR setup / searchable console-filterable `CartridgeFront` artwork allowlist picker (`Approve visible (N)` & confirmed `Clear all`), and upgraded `JuniorPlayroomScreen` with `CartridgeFront` artwork & `Exit JUNIOR`.
  - Added `ProfilesJuniorCommissionVerificationTest` with visually verified `profiles-player-selection.png`, `profiles-junior-picker.png`, and `junior-playroom-approved.png`.
- **Assignment 3 — SafeSave File-First `Import a Save` & Final Fire GBA Runtime Loading (3B.03 & 3B.04):**
  - Added `UniversalSaveInspector.kt` for file-first save inspection (`.cartsave`, Play! ZIP, PS1 `MC` 128 KB card, PS2 ARMSX2 card, GBA raw battery sizes + 16-byte RTC footer detection, and other raw SRAM) and runtime `inspectResumeStateConflict` detecting existing `AUTOSAVE`/`MANUAL_STATE` files and active core label (`mGBA (libretro)`).
  - Replaced duplicate technical import rows with one clear gold **`Import a Save`** hero action in `SafeSaveSurface` → file-first inspection → compatible-only searchable `CartridgeFront` artwork picker → pre-import review with exact runtime destination and autosave warning → atomic commit + SHA-256 receipt featuring **`Launch Fresh (Load Imported Save)`** (`restart = true` so existing automatic resume states never silently mask the newly imported `.sav` while preserving autosaves untouched). Added contextual `Import Save for <game>` in `CartridgeManagementDestination`.
  - Expanded `SafeSaveCommissionVerificationTest` (7/7 tests) verifying actual `StatesManager.setAutoSave` conflict detection, actual `SavesManager.getSaveRAM(finalFire, gbaConfig)` byte-for-byte readback, autosave preservation, `Launch Fresh` (`restart = true`), and visually verified `safesave-file-first-picker.png` and `safesave-receipt-fresh-launch.png`.
- **Assignment 4 — GEM Catalogue-Wide Discovery & Freshness (3C.01):**
  - Removed all 60-item caps (`limit = 60`, `interleaved.size >= 60`) in `GemCuratedSession.kt` across `GEM_PICKS`, `SHELF_FINDS`, `HIDDEN_GEMS`, and `DECKFIT`; implemented Efraimidis–Spirakis weighted random sampling with recency penalty and platform/genre diversity across the 3 slots.
  - Added `GemDiscoveryFreshnessStore.kt` persisting rolling 60-item per-mode recency and incrementing session seeds across app reopens; removed visible DB counters (`Showing 3 of 60` / `remaining before repeat`) from `GemFinderScreen.kt`.
  - Expanded `GemDiscoveryCommissionVerificationTest` verifying >120 catalogue eligibility with zero 60-cap, 35 consecutive rerolls yielding 105 unique works including ≥30 beyond top-60, fresh reopen across sessions, and zero DB counters.
- **Assignment 5 — PC-FINAL & CARTVAULT Integration (3B.01 & 3D.02):**
  - Removed duplicate `"Add PC Game (Folder-First)"` home banner from `CartmodScreen.kt`; enriched `PC Games` tile with live PC cartridge count; decoupled `Select Game Folder` in `PcWineImportSettings.kt` from background library scans (only gated by active import or read-only storage, with clear non-blocking notices), added `Installed PC Games (N)` quick-launch card, and removed `"Folder-First"` jargon.
  - Expanded `PcFinalCommissionVerificationTest` with visually verified `cartvault-home-clean.png` and `pc-games-hub.png`.
- **Assignment 6 & 7 — Support Visual Compliance & Cross-Product Palette Audit:**
  - Replaced hardcoded legacy hot pink (`#FF4FA3`) and electric turquoise (`#19F5DA`) in `SupportDesign.kt`, `SupportSignature.kt`, `SupportActivity.kt`, `GameCrashActivity.kt`, and `Cartridge.kt` (`CatalogueCoverArtwork`) with theme-aware resolution against the player's saved `ShelfAppearance` (`ShelfStore.readSavedAppearance`), yielding CARTDECK's canonical deep amethyst / antique gold / warm cream palette under `SIGNATURE_ID` and warm ivory adaptation under `LIGHT_ID` without mutating accepted `CartdeckCuratedDesigns.SIGNATURE_ID` Shelf constants.
  - Added `SupportVisualComplianceVerificationTest` with pixel-level zero-turquoise and zero-hot-pink assertions and visually verified `support-landing-signature.png`, `support-landing-light.png`, and `support-compose-signature.png`.
- **Stage 7 — Remaining Stage 3 Obligations:**
  - Advanced `.github/workflows/cartdeck-ps3-owner-test.yml` default `ps3_source_run_id` from `47820776038` to latest verified unexpired PS3 source run `47918737320` (`PS3_ENGINE_armsx3` `16107228035`, `PS3_ENGINE_rpcs3-libretro` `16107444974`), keeping `refs/heads/master`, `distribution_licensing_cleared: false`, `publish_apk: false`, and passphrase-encrypted packaging intact (5/5 `scripts/ps3/test_ps3_packaging_contract.py` tests pass).
  - Confirmed `3D.04 ENG-05` native GB/GBC ROM binary compiler remains truthfully gated (`BLOCKED_NATIVE_RUNTIME_PROOF`); Maker Studio continues providing validated authoring and deterministic package receipts with no fabricated ROM output.
  - Updated `.github/workflows/product-screen-test.yml` to execute all Commission 002 verification suites and require all 13 new rendered product PNGs.

## Elliot Shaw — Commission 003: Product Finish & Technical Closure

- **Owner Acceptance Baseline (`ffba16f8` / APK `16151286544`, PR #468 `#issuecomment-7513520970`):** 18/21 formal checks PASSED.
- **Branch & Protection:** Continued on sole active draft PR #468 (`integration/stage3a-smartvisual-polish`, targeting `integration/wave3-consolidated` @ `4bab005ddba6ed67eff383b085f28d5477ed8537`). Protected `master` (`ca44a3fbe4b0b02c8792a54b19ced47dd8781393`) and owner-tested rollback APKs (`16151286544`, `16106729190`, `16062494370`) remain untouched. PR #468 remains Draft; no merge to `master` and no public deployment.
- **Part A — Technical Closure:**
  - **A1 — JUNIOR Authentication (CRITICAL):**
    - *Root cause:* Stale `managerCredentialVerified` survived entering JUNIOR; `MainTopBar` showed a back arrow on `JUNIOR_PLAYROOM` calling `popBackStack()`; entering JUNIOR did not `popUpTo(0)`; `JuniorPlayroomDestination` lacked a `BackHandler`; cold starts / deep links started on `MainRoute.HOME`.
    - *Implementation:* Added fail-closed `JuniorSessionGate.kt` revoking all prior setup authorizations immediately on `lockForJuniorSession()` and requiring a fresh Manager credential challenge (`requestFreshExitFromJunior`) minting a single-use 60-second `ExitGrant`. Wired `JuniorSessionGate` into `MainActivity.kt` (`NavHost` starts on `JUNIOR_PLAYROOM` when `inJuniorSession`, global `LaunchedEffect(inJuniorSession, currentRoute)` bounces any unauthorized route back to `JUNIOR_PLAYROOM` with `popUpTo(0)`, `BackHandler(enabled = inJuniorSession)` blocks Android Back, all exit routes call `requestAuthenticatedJuniorExit()`), suppressed `MainTopBar` and `MainNavigationBar` on `JUNIOR_PLAYROOM`, and hid top-bar back navigation during any JUNIOR session.
    - *Verification:* `ProfilesJuniorCommissionVerificationTest` proves setup auth cannot be reused, Android Back stays locked, cancel/reject/expired/replayed grants fail closed, and process recreation lands inside `JUNIOR_PLAYROOM`.
  - **A2 — Profile Save Isolation (CRITICAL):**
    - *Root cause:* `ProfileSaveStorage` and `ProfileRuntimeSaves` existed in `retrograde-app-shared` and `GameLoader` accepted `profileRuntime`, but `GameLauncher`, `BaseGameActivity`, `BaseGameScreenViewModel`, `GameViewModelRetroGameView`, `GameMenuActivity`, and `TVGameMenuActivity` never resolved or passed isolated per-profile storage.
    - *Implementation:* Expanded `ProfileSaveStorage.kt` safely across pure Libretro SRAM/state cores (`GB`, `GBC`, `GBA`, `PSX`, `NDS/MELONDS`, `NES/FCEUMM`, `SNES/SNES9X`, `GENESIS/SEGACD/SMS/GG/GENESIS_PLUS_GX`, `N64/MUPEN64_PLUS_NEXT`, `PC_ENGINE/MEDNAFEN_PCE_FAST`, `ATARI2600/STELLA`, `ATARI7800/PROSYSTEM`, `LYNX/HANDY`, `NGP/NGC/MEDNAFEN_NGP`, `WS/WSC/MEDNAFEN_WSWAN`, `FBNEO`, `MAME2003PLUS`) while keeping `NDS/DESMUME`, `PSP/PPSSPP`, `WII_U`, and native engines (`PS2`, `PS3`, `WII_U`, `DOS/PC`, `XBOX`, `XBOX360`) strictly `UNSUPPORTED` / fail-closed without globally enabling `PlayerProfile.MULTI_PLAYER_ENABLED`. Added `ProfileRuntimeResolver.kt` preserving Owner's original legacy save paths untouched, routing non-Owner profiles to isolated `filesDir/cartdeck/player-saves-v1/<profileId>/<cartridgeId>/<core>/` with read-only required BIOS mirroring, and wired it across the full gameplay & menu launch/save/state pipeline and `StorageManagementInventory.kt`.
    - *Verification:* `ProfilesJuniorCommissionVerificationTest` proves bidirectional GBA battery SRAM, autosave, and slot-1 isolation between Owner, Standard Player, and JUNIOR profiles plus fail-closed refusal on un-isolated engines.
  - **A3 — GEM ANR Fix:**
    - *Root cause:* `GemFinderScreen.kt` executed an O(N^2) `data.catalogue.firstOrNull` scan synchronously on the Android Main thread inside `Surprise Me`'s `onClick`, plus synchronous `GemDiscoveryFreshnessStore` disk I/O on the Main thread during `remember` and `Reroll`.
    - *Implementation:* Pre-indexed `platformByRelease` off-main (O(1) lookup), moved `Surprise Me`, `Reroll`, `freshnessStore`, and `Discovery preferences` persistence 100% off the Main thread (`Dispatchers.Default` / `Dispatchers.IO`) with structured `Job` cancellation, and added a truthful catalogue fallback for `Surprise Me`.
    - *Verification:* `GemDiscoveryCommissionVerificationTest.surpriseMeAndDiscoveryPreferencesStayResponsiveWithLargeCatalogue` verifies ANR-free responsiveness across a 2,000-release catalogue.
  - **A4 — PC Windows Runtime Packaging Boundary:**
    - *Root cause:* The standard <256 MiB connected-engines APK (`CARTDECK_APK_MAX_MIB: '256'`, already ~206 MB) cannot fit the 333 MB ARM64 Wine 10 + WoW64 runtime, and `.github/workflows/cartdeck-pc-wine-native.yml` only triggered on `pull_request: branches: [master]` while rebuilding Wine from scratch (~180 min).
    - *Implementation:* Added `integration/**` PR trigger and a cryptographically verified `spikes/pc/wine-android/` SHA-256 tree-check fast path (`fc2c04ccbf330244314d334453a145a104f11ee104e113529b90aaf6b1a37eba`) to `.github/workflows/cartdeck-pc-wine-native.yml` that reuses the verified unexpired Wine 10 ARM64 + WoW64 runtime artifact from run `47332363881` (`15842135476`) when source-identical (falling back to full source cross-compile on any change) while executing full `ktlintCheck`, `:lemuroid-app:testFreeBundleDebugUnitTest`, `verify_integrated_apk.py`, `verify_native_apk.py`, `apksigner`, and `zipalign` to deliver an exact-HEAD signed **CARTDECK PC + Native Wine 10 ARM64 Owner-Test APK**. Upgraded `GameLauncher.kt` and `PcWineImportSettings.kt` to clearly explain the DOSBox vs PC Wine Owner-Test APK boundary while preserving all imported Shandalar folders and saves.
- **Part B — Premium Product Finish:**
  - **B1 — Profiles (`Wave3Hosts.kt`):** Separated `Who's playing` (monogram player cards + truthful `How player roles work` guide covering Owner, Standard Player, and JUNIOR without advertising unsupported Guest) from authenticated `Manage profiles`, styled in canonical `CartdeckSafeSaveTheme` (amethyst / antique-gold / warm-cream, zero neon cyan).
  - **B2 — JUNIOR Playroom (`JuniorPlayroomScreen.kt`):** Dedicated full-viewport velvet-amethyst Playroom canvas (`#140D22` → `#231639` → `#100A1B`), large centerpiece `CartridgeFront` artwork (`176.dp`), bold title + gold console label, tall antique-gold `Play`, directional `Previous`/`Next`, and ONE single authenticated `Parent / Manager` button.
  - **B3 — Storage Health (`StorageManagementInventory.kt`, `FileManagerScreen.kt`):** Added real device free/total storage via `StatFs`, proportional color-coded category bar, highlighted safely reclaimable cache callout, color-coded expandable category drilldowns with share percentages, separated External ROM folders, and canonical amethyst/gold theming.
  - **B4 — SafeSave (`SafeSaveBrandTheme.kt`, `SafeSaveScreen.kt`, `NativeStorageImportScreen.kt`, `FileManagerScreen.kt`, `MainActivity.kt`):** Concise success card with prominent gold `Launch Fresh (Load Imported Save)` CTA and collapsible `Technical details & rollback ▼` disclosure (filename, bytes, SHA-256, rollback); wired `onLaunchGame` through `MainActivity` → `FileManagerDestination` → embedded `SafeSaveScreen`; replaced all hardcoded `"Manager (local)"` / `"Current player"` labels with real active player identity via `ProfileRuntimeResolver.activeIdentity(context)`.
  - **B5 — GEM (`GemFinderScreen.kt`):** Wrapped in canonical `CartdeckSafeSaveTheme` (zero neon cyan); three recommended cartridges sit immediately above the fold with compact mode chips, `Discovery preferences` tucked behind a dedicated header dialog, and prominent `Reroll` + `Surprise Me`.
  - **B6 — PC Games (`PcWineImportSettings.kt`, `CartmodScreen.kt`):** Wrapped CARTVAULT and PC Games in canonical `CartdeckSafeSaveTheme`; separated Installed PC Games (friendly titles, zero UUID `.dosz` filenames), Add a PC Game (choice-first folder / ISO / standalone `.exe` guide), and truthful Runtime & Compatibility status card.
  - **B7 — Support (`SupportDesign.kt`, `SupportActivity.kt`):** Fixed status-bar overlap and keyboard IME insets (`requestApplyInsets` on attach, transparent status/nav bars with dynamic light/dark icon contrast, `SOFT_INPUT_ADJUST_RESIZE`); added searchable, categorised **Help Centre & FAQ** built from real CARTDECK behaviour; streamlined compose/review screens and placed copy/export/JSON/text/share/email utilities cleanly behind `Advanced diagnostics`.
- **Separate Tracks Preserved:**
  - **PS3 Owner-Test Packaging:** Updated `.github/workflows/cartdeck-ps3-owner-test.yml` default `ps3_source_run_id` to latest verified unexpired PS3 source run `48017287007` (`PS3_ENGINE_armsx3` `16151084642`, `PS3_ENGINE_rpcs3-libretro` `16151374073`), keeping `refs/heads/master`, `distribution_licensing_cleared: false`, `publish_apk: false`, and passphrase-encrypted packaging intact (5/5 `test_ps3_packaging_contract.py` tests pass).
  - **ENG-05 Maker Native Export:** Remains truthfully gated (`BLOCKED_NATIVE_RUNTIME_PROOF`) — no fabricated GB/GBC ROM compiler.
  - **PRODUCT_SCREEN_TEST:** Updated `.github/workflows/product-screen-test.yml` to assert `support-help-centre.png` in addition to all existing product screen evidence.





### Commission 004 D01 — Profile Identity, PR #470

- Starting source `4bb678188111fbbb571e85f6f52980e25876bafc`, base `integration/stage3a-smartvisual-polish` at `99101110c4d4129b7825dec2a7a8425281019c30`.
- D01.05 uses the existing Compose selection and click actions for one focus target per tile. The active player pill, chooser, management and JUNIOR surfaces use the saved CART or standalone icon. CARTVAULT uses the shared top bar. Layered fallback artwork is tracked in [the D01 asset production register](../commission-004/D01-asset-production-register.md).
- D01.06 requires final candidate screens, profile and save-isolation tests, and the existing Kotlin, Room and native gates. The native workflow shares artifact discovery across the ten components and retains provenance and binary verification.
- D01.07 requires the signed connected ARM64 artifact and matching package, version, checksum and certificate evidence. Preserve protected rollback packages and existing saves. An older APK using the v1 registry reader cannot interpret identity-bearing v2 records. A working rollback after v2 writes needs independent data-recovery acceptance.
- D01.08 stays on draft PR #470 pending engineering evidence, Marcus Reid’s physical QA and Jonathan Prestwich’s owner acceptance. Profile removal remains a read-only review with a blocked receipt pending Daniel Mercer’s retention and recovery contract. Approved layered artwork remains with Sienna Vale.

#### Physical-device acceptance for Marcus Reid and Jonathan Prestwich

All physical cases are **NOT TESTED** at engineering handover.

1. Compare the candidate APK checksum, package ID, version and certificate against the published evidence and installed owner-test build. Install in place on an ARM64 device while retaining app data. Preserve the existing rollback package and recoverable save baseline.
2. On phone portrait, phone landscape, tablet and large Android font settings, walk all 16 screens. Check readable previews, scroll reachability and the pinned landscape Save action.
3. On Android TV or a controller-connected device, verify visible focus, directional movement, one activation per D-pad centre or keyboard Enter press, touch parity and back navigation.
4. Create a Standard player and a JUNIOR player. Exercise Quick Pick, every builder category, randomise, reset, icon, colour, rename, save, discard and reopen after a process restart. Compare the saved identity across the pill, chooser, management, Playroom and CARTVAULT while confirming the theme and role stay independent.
5. Confirm a new JUNIOR sees zero approvals. Approve one cartridge and confirm it remains the only playable cartridge while opening and closing the enlarged identity view. Try Back, a deep link, recreation and cancelled or stale authentication. Complete a fresh Manager challenge to exit.
6. Reopen existing owner and isolated saves using supported engines. Verify unsupported engines refuse non-owner launch, the Owner cannot be removed or demoted, and review and receipt leave profile data and bindings present. Verify recovery against a backed-up test dataset before approving rollback from a v2 registry.

**ASSET-11 integration update.** The D01 candidate includes the verified approved design branch and imports the 102 registered D01 runtime PNGs. Architecture review of the Wheels/feet treatment and device memory acceptance remains open. D02 stays design-only. See the [D01 asset register](../commission-004/D01-asset-production-register.md#8-asset-11-source-and-runtime-integration).

### Commission 005 — Stage 3D.02 PC-FINAL recovery

Controlling draft [PR #469](https://github.com/safetyblade/ROMMachine/pull/469). The local consolidation starts with the authorised integration base `99101110c4d4129b7825dec2a7a8425281019c30`. It retains the original PC recovery history and brings in D01 candidate `9003799c514b9b728ac79a6dd973703ed5486aee` and its ASSET-11 ancestry. Protected branch and rollback positions remain at their existing revisions pending acceptance.

| Retained commits | Delivery retained |
|---|---|
| `bd0ff6a1` | Wine extraction limits, PE routing, SAF import, readiness and recovery labels |
| `762f9659`, `31b9d331` | JUNIOR regression fixtures, recovery activity cleanup and Android 14 controller setup |
| `c8ed1420` | Runtime cache identity, storage preflight and protected repair |
| `04c344fb`, `2d60345b` | Kotlin formatting corrections |
| `308072cc`, `7bf5331f` | Off-Main tree grant and regression coverage. The revised test checks the worker boundary without blocking Robolectric's Main looper. |

The PC folder picker and Files entry point share a bounded off-Main reader. A 90-second deadline releases the UI, even if the provider ignores interruption. The worker pool admits at most two blocked reads. Cancel clears the busy state and stale completions cannot update a replacement operation. Runtime readiness inspection also runs off Main. The pictured product surfaces resolve explicitly customised palettes, and CARTMOD receives the same theme scope as the Vault and SafeSave. No new CARTMOD features are in this candidate.

Engineering evidence includes 78 focused automated passes and 24 local PC native-audit passes. Bundled DOSBox ELF passed ARM64 and 16 KiB checks. Scope of the Wine candidate remains PE32. PE64, ARM64 Windows binaries and legacy installers require separate evidence. The archive, Wine loading, Android graphics and audio, real SAF behaviour and game-produced saves require device evidence. The standard and Wine owner-test package identities remain separate.

#### Physical acceptance matrix for Marcus Reid and Jonathan Prestwich

| Check | Status |
|---|---|
| Install verified Wine owner-test build in place. Compare package, version, signing certificate and checksum. Preserve the earlier installer and app data. | NOT TESTED |
| CARTVAULT → PC Games → select the existing Shandalar folder in Samsung Files. Check ready, timeout, cancel, retry and manual executable selection, then confirm the actual PE32 executable and import once. | NOT TESTED |
| Launch from PC Games and Shelf. Record visible gameplay, input, audio, display and the actual guest progress, including an overworld and duel checkpoint where available. | NOT TESTED |
| Create a save, exit to CARTDECK, relaunch and resume. Repeat after process termination, reboot, compatible update and supported runtime repair. | NOT TESTED |
| Check a DOS cartridge still takes the DOSBox pathway, unsupported binaries show a clear explanation, profile restrictions hold and no duplicate import overwrites progress. | NOT TESTED |

Keep both PRs draft pending their gates. PC-FINAL acceptance requires observed Shandalar play, save and resume. Keep installed user data and rollback APKs intact. CARTMOD remains a separate assignment.

### Commission 005 — Unified Application and Console Integration

The integration candidate reconciles PC-FINAL source `5a96167b805d800c51d0734048b3842e6e61df2a` and the owner-promoted `master` baseline `ca44a3fbe4b0b02c8792a54b19ced47dd8781393`. It includes the approved D01 artwork through `9003799c514b9b728ac79a6dd973703ed5486aee`. PC-FINAL physical acceptance runs in parallel with source integration. Preserve the verified PC-FINAL, standard and D01 owner-test APKs as rollback evidence.

| Scope | Integration and remaining gate |
| --- | --- |
| UNI-01 | The standard ARM64 pipeline stages Wine and isolated DOSBox Pure alongside the existing console bundle. PC and Wine add their manifest declarations alongside the existing console activities and services. Packaging verifies those declarations, the canonical `dev.prestwich.cartdeck.debug` package, the existing signing certificate, exact payload bytes and 16 KiB APK ZIP alignment. Legacy PC, PS2 and Wii U component checks retain verification receipts. |
| PC-REJOIN | Retains PC-FINAL SAF cancellation, PE routing, persistent workspaces, Wine repair and fail-closed non-Owner execution. Earlier `pclab.debug` data is in a separate Android sandbox. A canonical install updates the existing standard app and preserves its data. Test any supported export/import before retiring the previous PC install. |
| PS3-ACT | The encrypted owner APK and compile-only PS3 APK jobs are retired. Jonathan Prestwich cleared redistribution for the unified development APK. The standard pipeline requires both receipt-verified PS3 engines and retains pinned source references, patches and notices. Native component checks remain available. ARMSX3 `d396f0b6b8372789e6423a4f4d242cab4c5135eb` and RPCS3-libretro `993a9914a05361e6b3afe0487c463d9cb5f5b12b` retain their licensing, firmware and restricted delivery controls. Physical gameplay remains pending. |
| VITA-02 / VITA-03 | Component verification begins at official Vita3K `d9c2be18a3df779e0cd06301737251bd80edc99d`, with upstream gitlinks, vcpkg baseline `77df67cfff9c12ccfdb52284e07c87c75092f723` and NDK `30.0.16248370`. The build verifies the native JNI library and records its ABI and dependencies. The CARTDECK host, native save integration and gameplay remain open. |
| UNI-04 / UNI-05 | Final release gate requires a single signed artifact with all authorised engines, exact workflow and screen evidence, and lawful source and notices. Vita embedding and device evidence remain open. |

**Corresponding source and attribution.** The connected job retains checksum-verified Wine and Box64 source, patches, build recipe and licences from artifact `16501653177`, plus the pinned DOSBox Pure source, licence and PC host source and patches. The PS3 verifier requires matching source and notices. Vita3K ships the GPLv2 text and the reviewed Android JNI source headers permit later versions. Before distributing an embedded Vita candidate, retain the corresponding source, integration changes, dependency notices and build recipe, and resolve distribution obligations. Firmware and fonts requiring separate provision remain a setup dependency.

**Physical acceptance for Marcus Reid and Jonathan Prestwich.** On Samsung SM-S721B and SM-S948B, install as an in-place update. Confirm existing profiles, cartridges and saves. Exercise Shandalar via folder import, actual play, in-game save, exit, resume, restart and upgrade. Launch and resume a known DOS cartridge, then run firmware, content discovery, interface, gameplay, save and exit checks for authorised PS3 and Vita candidates when available. Check touch and physical controllers, including Wii U two-player input and the Select-button mapping case. Verify a genuine Support Intake submission and receipt. These physical checks are pending. Keep the branch unmerged and CARTMOD outside this commission.

## Continuous Android review · #329 and #504

See the [surface register](PERFSUP-504-SURFACES.md) and [offline Help matrix](PERFSUP-504-FAQ.md). These supplement prior checkpoints and preserve outstanding physical verification.

## CUSTOM-SHELF-02 • Owner acceptance pending

The verified starting candidate is APK 94179073 on PR #502, source b265f24ab29903f4b4860a006f56e455e3be9f4a. This checkpoint changes only mobile Shelf interactions and cosmetic design handling. Existing PERFSUP obligations in #329 remain open.

| Work | Implementation and evidence | Remaining acceptance |
|---|---|---|
| SHELF-MGMT-01R | Previously only Edit section exposed the hidden-by-default banner and multi-section headings lacked a banner. Manage Shelf now opens a section selector from both action bars. Individual sections keep optional pattern, icon, accent and local photo settings in the existing store. ShelfOrganisationTest and DesignPackageTest exercise the dialog, normal browsing, independent styles and storage reload. | Real document grants, restart, upgraded collection, touch and controller |
| SHELF-MENU-01 | The large preview remains. Full Setup and long press use a single sheet. Existing settings and actions are grouped with quick movement, favourite, controls and flip. CartridgeExperienceTest, CartridgeV1RepairTest and ShelfOrganisationTest cover the routes and confirm action. | Physical focus return, remote input, per-game Resume eligibility and Junior restrictions |
| DESIGN-PACK-01 | [Portable v1 contract](../../design/custom-shelf-02/DESIGN-PACK.md). Bounded canonical offline archive with native previews and explicit add-as-new. Tests cover content URI import, portable decal, round trip, invalid inputs and preserving the active design. | Cross-device Android save, share and import, cancel and reapply |
| DESIGN-CATALOGUE-01 | [Production intake](../../design/custom-shelf-02/README.md). All 21 inventory targets are enforced against Android identifiers. Three live section recipes reuse existing art. Quick remains fixed at 12. | Roxy artwork, authored presets and review of future native adapters |

No issue closure or merge is implied by the automated results. The device checklist is limited to these changes and upgrade continuity.

### CUSTOM-06 · PR #502 · owner acceptance pending

- Studio and My CARTY — 532 additions to 242 existing entries. Check the [activation inventory](../../design/custom-06/activation-inventory.json) and [native integration](../../design/custom-06/NATIVE.md). Check a mixed design, lighting opt-in, export and import to a new design, restart and profile isolation on upgrade.
- Shelf — saved section styles render on horizontal tabs and vertical nameplates. Check two independent appearances, a local image and Plain after restart.
- Full Setup — compare preview → Full Setup with direct long press. Check quick actions, detail navigation, controller focus and Back in both orientations.
- GEM — check All sources, My Sources, Homebrew, console filter, individual template and browser handoff. Historic website entries stay with the owner. Other profiles have independent lists.
- Physical upgrade and independent QA remain open. No emulator, save or gameplay issues closed.

## CUSTOM-07 · CUSTOM-LIGHT-01 · CARTLINK-PRODUCT-01 — PR #502

Upgrade reference 94202689. Implementation on the continuous branch. Physical acceptance and independent QA remain open.

- Studio — visual component grids, search and category previews. Compare the 774 catalogue IDs including 12 Quick editions. Check mixed drafts, Apply, Cancel, restart and controller navigation in both orientations.
- Lighting — compare Off, low and high intensity on Ascension, Thunder and Phantom Spirit. Verify separate zones, finishes, motion preferences and protected gameplay and control areas.
- CARTLINK — one library resolves built-ins and approved local packs and web companions through existing stores. Review the bundled directory, offline Creator, Android import, access and removal controls. Confirm the owner's Crazy Taxi 2 and BT4 assignments, grants, instruments and values after upgrade. Create another companion and import a separate JSON file.
- Local evidence uses Compose native graphics, synthetic profiles and fixture packs. The BT4 fixture exercises registration and presentation only. No gameplay items closed.

### PERFSUP-R3 and CUSTOM-07 consolidated candidate after 94202689

- Local verification supersedes the earlier fixture-only note. Both original Drive exports installed in a test profile (Crazy Taxi 2, four records and Budokai Tenkaichi 4, 360). Checked unified listing, BT4 search, Driver Dashboard assignment and opening, controller picker and Driver export. Physical migration of installed dashboards remains open.
- 237 focused tests passed, two ARM-dependent skips on x86. Kotlin formatting checks and connected test compilation passed. Check compact phone landscape navigation and CARTPATCH actions, Nintendo versus PSP/Vita cover defaults, explicit overrides and manual placement on device.
- #147 owner run 6f63d99f-15e6-48ee-acb5-4ac78a2b4900 only establishes archive_expansion I/O failure. Independent reproduction with ARM64 Android libarchive-jni 1.1.6 under QEMU returned -20 converting UTF-16LE member names in a solid 7z. Explicit UTF-8 and raw pathname decoding recovered both names and 460800 / 13 bytes. Added staged failure attribution, per-archive deferral and partial-refresh preservation. Verify the original provider, mixed good/bad refresh, managed ZIP/7z selection, disc siblings, cancellation and restart on Android.
- CARTLINK pin header reads native placement, visibility and presentation. Check creation, replacement, show/hide, removal and reopening with touch and controller. FIGHTDEX deployed 29ddd31 lacks direct detail pinning from search and rejects manual SFxT playlist IDs. Local companion correction emitted reference, practice and playlist messages for sfxt, sc1hd, t3 and sc2, replayed through Android tests. Publication and deployment pending. Rumble Roses has no deployed catalogue entry. Check live delivery and restoration before acceptance.
- Vita3K d9c2be18a3df779e0cd06301737251bd80edc99d startup now compares submitted swapchain size with SurfaceHolder buffer dimensions. No guest workaround. SFxT direct start and absent menu labels remain unresolved. Guest font module selection, glyph draws, shader and texture bindings need a title trace. Check controller and touch together with visible guest labels.
- No issue closure or physical acceptance inferred. Preserve #329 obligations and closed #366.

### GRAPHICS-FINAL-01 · candidate after 94212484

[Engine controls, storage matrix and verification](GRAPHICS-FINAL-01.md). #504 CISO recognition and verified patch selection corrected in source. Confirm actual lateral projection on fresh launch and return to the original picture after disabling. Owner accepted stable aspect and 720p/1080p sizing. #147 owner accepted managed install in Game Library. Verify its direct tile separately from automatic archive recovery. Shelf uninstall and explicit removal/restore require upgrade and device storage checks. Keep #329 and outstanding technical obligations open.

**LANDSCAPE-POLISH-02 / CUSTOM-POLISH-02 / CUSTOM-SETTINGS-01** — The compact app bar formerly capped the entire inset-bearing Material bar at 48 dp. The shared phone landscape header now measures its contents below safe insets and the compact dock reserves the lower safe area. CARTPATCH and Vault tighten vertical spacing. Studio uses aligned graphic wells, edition swatches, wrapping controls and a selected category palette. Restore applied reverses local edits in the selected group. The workspace reset remains separate. No catalogue, profile format or design archive changes.

Check the six shared headers, player and Help actions, end-of-scroll clearance, aligned workshop tiles and Creator lighting with controller and touch on an upgraded phone. Local Compose fixtures exercise the actual bars with scrolling test content, Studio editing and preview controls. Device cutouts, large font scales and upgrade retention still need physical observation.

**#147 · externally deleted titles** — Owner reported Dead or Alive Paradise still visible with one deferred archive. The old global cleanup guard reproduced zero removals instead of two in the Room fixture. After successful enumeration, protect only games and data files belonging to the deferred source, including explicit member URIs and opaque SAF identities. Retire unrelated vanished entries and keep their identity and saves. Incomplete enumeration still aborts publication. All ten refresh tests pass, including the mixed failure case and a second refresh. Confirm the actual folder and title on device. A managed copy remains installed independently of its source archive. Unreadable archives still require their own investigation.

### CUSTOM-08 · PR #502 · #329

Jonathan confirmed the 22 checks on 94231030. Retain that signed rollback. Includes the PokeDesk identity and alias changes through 2ee022e1. No merge or physical acceptance implied for this candidate.

- Studio targets 70 Designer incl. 20 Console Heritage and Three Kingdoms, 12 Quick, 70 Standard, 24 Junior. 34 overlay refinements retain prior IDs. Validate using the combined inventory, 84 resource pairs in design/custom-07/artwork.lock.json and ProductionCatalogueTest. Original lettering is the default on old profiles. Four text roles are editable. The handheld wordmark is protected artwork.
- Scope includes shared headers, workshop and lighting, Game Library archive stages using the existing transactional installer, game menu icons and renderer option disclosure.
- Host CISO benchmark with CARTDECK_PREP_BENCH=1, DiscPreparationTest.preparationStages, synthetic sparse 1,459,978,240 bytes. Baseline expansion 2,896 ms and hashing 13,980 ms. Sparse staging 21 ms and concurrent independent checks 9,009 ms. Same SHA-256 with pre-install and final verification retained. One run each, no provider or phone timing inferred.
- DC-GFX-01 at Flycast 1b7c7d63. Correct base geometry for GLES framebuffer allocation. Separate compiled VideoLayout fixture verifies unchanged viewport, 4:3 and 16:9 in both orientations and input round-trip. Confirm Soulcalibur at native and high resolution on hardware.
- WII-GFX-01 · Report 774ae34d, Trilogy USA WBFS, Xclipse 940 ANGLE, native scale, no patch. 107 frontend events over 3463 ms, max gap 41 ms. Not a guest-speed or shader trace. The blanket DEF-WII-R04 override suppressed chosen shader modes and the pinned engine did not wait for known pipelines. For verified R3ME01 raw or mapped WBFS, respect explicit 0/1/2 on boot and enable wait-for-shaders. Unknown titles, Riivolution and GC keep their launch policies. Compare the same route on first and warm runs, including visor, transitions, startup delay and audio. Do not force async given the historic black-screen case. Physical cause and improvement unconfirmed.
- DC owner report 02319fd2 adds auto-restored GDI, 1280×960, threaded and both widescreen options on, 2340×1080 landscape. The prior report has no FBO dimensions. Check this combination plus native and enhanced portrait.
- PS2 · ARMSX2 1a505bd7 maps EmuCore/GS/accurate_blending_unit to six native levels. Jak 3 USA SCUS-97330 recommends 3 (High). Basic remains the fallback. Per-game and console overrides use the existing settings store. Read back the effective post-fix value on the VM thread alongside disc timing. Check High, reopen, verify Advanced, then check an untouched cartridge and inheritance.
- Appearance · Use published Shelf data for first composition, keyed by profile and atomic file identity. Keep loading reads on IO. Test from cold boot, launch and return with distinct profiles. Android splash artwork remains unchanged.
- Menu · Use configured Menu chords in the separate menu activity, ignore orphaned releases and close on the next complete release. Native overlay and activity navigation accept hats and left stick. Test Guide, mapped chord, Resume focus, Back, reconnect and no guest leakage on physical controllers.
- Pending device checks cover upgrade, mixed design import, lighting clearance, headers, focus, archive install, graphics persistence, actual patch timing and DC framing. No unrelated gameplay checks reopened.

## STORAGE-01A–D · PR 502 · device acceptance pending

Baseline CUSTOM-08 94270253. CARTVAULT → Storage Management and Full Setup → Cartridge management → Storage Manager share the installed library. Figures are logical bytes for visible media and reachable app directories. Device capacity is reported separately. Indexed media and app files overlap. Never add the two totals. Missing provider sizes and private engine breakdowns can be unknown. Inactivity uses recorded GEM activity for the active player and known archive installation dates. It never grants permission to remove anything.

| Source | Measured and managed | Recovery and boundaries |
| --- | --- | --- |
| Managed ZIP and 7z games including disc families | Verify the original against every installed byte and the content-derived cartridge ID before offload. Offload or uninstall confirmed selections one game at a time. | Reinstall the exact revision to the original location. Keep the cartridge row during offload. Reconnect the archive for older installs. Inaccessible, extra or shared files block removal. |
| Android document sources | File and track sizes where supplied. Shared URI fragments count once in aggregate. | Existing Storage Browser relocation for compatible, identical single-file copies. External originals are outside bulk removal. |
| Vita | Per-title application, update and add-on bytes where installed. Console storage retains dependencies and saves. | After an upgrade the current native title catalogue may be unavailable. Ordinary uninstall can use an exact Room title ID, URI and owned app directory. Additional media or save removal still requires the native catalogue. |
| CARTPATCH and Riivolution | Edition and modification storage in managed categories | Existing installers and dedicated removal paths. No automatic deletion of original media. |
| Other console data, SafeSave and system files | Existing category inventory, console tools, staged ROM cache and protected remainder | No generic engine data deletion. Unidentified or third-party downloads require manual review. No remote download service. |

New archive installations can use mounted app-specific removable storage where supported. Destination, reserve, optional private installer retention, low-space warning, cache and inactivity preferences apply within Storage Manager and archive installation. Switching destination does not move an installed title. Cleanup checks original and private package SHA-256 before discarding a redundant copy. Temporary cleanup is limited to known inactive archive staging and approved cache roots. Cache targets are applied on confirmation.

The large modification regression covered both package and member limits. Each is bounded at 4 GiB with an aggregate 8 GiB patch budget, 64 choices and existing integrity checks. The owner's Double Dash Plus v3.3 package, prepared disc compatibility and execution remain physical checks. The Vita and refresh report is consistent with two reproduced paths. Managed deterministic reinstallation can leave a stale ordinary retirement, and the Vita catalogue expires at APK update. Repair accepts exact managed matches and retains ambiguous cases for review. Journal replay precedes Vita removal.

Evidence lives in ManagedArchiveTest, CartpatchTest, LibraryRefreshJournalTest, GameDeleterTest, StorageBrowserCommissionVerificationTest and Stage3BTo3DVerificationTest. Test artwork and files are fixtures. Physical storage volumes, controller navigation, interrupted device operations, upgrade, owner library recovery and gameplay remain open.

### OWNER-STEER-01 • STORAGE-01 integration • physical acceptance open

- Profiles use the player's existing banner and identity, wider actions, selected navigation and compact spacing. Header wordmarks keep their artwork with reduced landscape height. Headline and label roles inherit workshop typography.
- Designer resolves authored overlays for colourless saved records, scales repeats for small protected regions and previews the chosen surface behind the hardware. Production preview includes the material. A missing scene no longer borrows the first collection's image. Reset to Original Design stages the collection again. Standalone modular hardware retains its explicit artwork and saved packages.
- With a physical controller in landscape, both hosts formerly painted trim for Hardware as well as Minimal. Only Minimal now requests the fullscreen frame. Incomplete shell rims are suppressed. CARTLINK has borders on instrument cards but the shared frame paths operate independently. Verify both placements and symptom attribution on device.
- Shared menu takes keyboard and view focus after touch, routes home directions explicitly, and sends native navigation through the window instead of a nullable current child. Validate real Switch Pro shortcuts, hats, sticks, Back, reconnect and guest isolation. No change to mappings or engine defaults.
- PS2 blending and Dreamcast framing retained as accepted. Double Dash Plus v3.3 installation is pending verification. Neither CUSTOM-08 nor STORAGE-01 has owner sign-off.

### STORAGE-CRIT-01 • TYPE-01 • PROFILE-01–02

Owner run a91d52ff-2d31-4b17-8808-a3167f77a35d supplied only journal_prepare / scan_failure / other. The private exception was unavailable. The upgraded Room fixture reproduces this signature on the prior implementation. A legacy reinstall of identical archive content with a different member name can republish a deterministic UUID beside its retirement. The previous exact-path repair misses it and LibraryRefreshJournal.prepare throws IllegalStateException. The schema migration itself succeeds.

- Match managed records using the same UUID, console, validated live and historic managed locations and archive aliases for changed paths. In a transaction recheck both records, preserve player metadata and consume only the superseded ordinary retirement. Explicit detachments and unverified changes still block preparation. Read live and retired tables together. Distinguish repair, snapshot, journal and admission failures with bounded codes.
- GameDeleterTest.populatedUpgradeWithRenamedManagedReinstall migrates a populated disk database from 14 to 15, reproduces the conflict, prepares, indexes, reopens after commit, replays and checks the Storage Manager inventory and second preparation. detachedAndUnverifiedCollisionsStayProtected retains conflicting records. The ten physical Storage Manager checks await successful owner refresh.
- ProductType resolves the Material heading and control scales and independent section, player and cartridge styles from the original font. Previously some labels omitted overrides, the Original option inherited another area's font and explicit cartridge weights overrode selections. Preserve wordmark artwork, fixed-width diagnostics, timer digits and body copy. The portrait and landscape comparison fixtures use real headers, navigation, player banners, section artwork, menu and Creator components.
- Profiles surfaces the current identity and direct Studio action, keeps Junior restrictions, and stacks switch actions in narrow layouts. Owner acceptance remains open. The 12 previously accepted checks stay accepted.
- The isolated Vita compilation job uses the connected build's 3 GiB in-process Kotlin setting following two prior timeouts. No lint, compile, packaging or verification task was removed.

### METROID-PERF-02 · R3ME01 disc 0 revision 0 · pending hardware verification

- Report 0ee1cced on 94277930 recorded 54 frontend events in 1788 ms. These do not measure guest speed. At Dolphin 32c61f9d, Boot sets the base shader enum to 2 (asynchronous UberShaders) and wait affects startup. Speed 0 bypasses internal throttling while the host schedules retro_run. Core::Callback_NewField sends sync audio even for repeated images. XFB suppression and host redraw are separate. The bundled R3M.ini requests CPU culling and RAM copies for the scan visor. Keep those overrides and all existing display, DSP, save and controller settings.
- Only the verified non-Riivolution Trilogy launch signals the host. When no workers exist, AsyncShaderCompiler::QueueWorkItem compiles synchronously. For mode 2 cache misses retain the UID for reload, avoid that inline job and use the complete UberShader through VertexManagerBase. Worker-backed compilation, ready pipelines and other titles keep their routes.
- A default 48 kHz host callback can request 1280 stereo frames after only 800 have arrived. Instead of draining the partial field into a zero-padded read, prime from the existing FIFO at start, resume and after starvation for a callback plus one field of phase margin. Initial silence and re-prime holds are reported separately. No blocking, new audio allocation or speed change.
- Advanced reports guest speed (1000 = real time), effective shader and copy settings, no-worker deferrals, synchronous pipeline misses, WBFS read, mix, GPU loop and retro_run timings and host FIFO short reads. GPU loop includes CPU waits. These are not hardware timestamps, Android xruns or proof that a particular stall occurred on the owner's device.
- Host callback tests exercise partial input and re-prime plus 200 phase/callback simulations. Native shader dispatch harness covers eight combinations of activation, worker presence and mode. Physical cause and resolution still require matched cold/warm launches, sustained play, visor changes, listening and in-game save/reload on the SM-S721B. No automatic acceptance.

### CARTPATCH-UPS-01 · Pokémon XG · physical acceptance pending

- UPS1 used a file-position query and unbuffered read per XOR byte. Publication separately read the staged source, patch and output for SHA-256 and then CRC32. Inspection already rejects incompatible source size and CRC32. The old decoder itself waited until after writing the entire output to compare checksums.
- The UPS-only path now streams commands in 128 KiB chunks. Biased offsets are bounded to the remaining image and XOR runs may cross block boundaries and the final byte. Staged SHA-256 and CRC32 share one pass per file, patch CRC excludes only its own last four bytes. Validate both inputs before output creation and check the synced output from disk before registration. Keep the existing storage reserve, private work directory and rollback. Report stage and MiB separately, with expected and actual CRC32. No changes to ISO preparation, saves, IPS/BPS decoding or Xdelta.
- Local JVM, 128 MiB maximum heap, memory-backed storage, synthetic 1,459,978,240-byte GameCube image and 67,108,894-byte UPS with 64 MiB of continuous changes. Matched decoder calls including verification measured 20.488 s before and 2.741 s after. Both SHA-256 c795a93b7a3e437535a403e0eed2dbff944b36305a2cc8ceed1e07239b48f135. This measures the decoder only. Run UpsDecoderTest.discScale with CARTDECK_UPS_BENCH=1 for separate sparse CISO preparation, validation, patch staging, XOR and read-back timings. Device flash, real CISO density and the owner patch can differ.
- Targeted checks cover expansion, truncation, multi-byte offsets, final terminator, every CRC, interrupted verification, cancelled publication and retry. No owner UPS or prepared source CRC was available for an exact match. Confirm the actual patch and original revision before accepting installation and gameplay.
