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
