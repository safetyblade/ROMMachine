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
- Required files and implementation references: Each PR changed-file list and source head, candidate production call sites in `app/src/main`, persistence and tests in `app/src`, Maker upstream contract in `spikes/cartmod-maker`. For Stage 2 consult `.github/workflows/cartdeck-kotlin-source-gate.yml`, `cartdeck-citra-maintenance.yml`, `cartdeck-prof-01-verification.yml`, `cartdeck-wii-regression.yml` and `cartdeck-consolidation-20261130.yml`.
- Required acceptance criteria: One implementation per requirement, retained regressions, and each unresolved requirement assigned to the corresponding Stage 3 package before source closure.
- Outstanding blockers: Missing programme-workspace register, rollback download provenance lookup and failed verification runs listed above.
- Safe handover commit: The documentation-only commit containing this checkpoint. It carries no application verification claim.

## Execution position

- Current stage: 1, repository reconciliation.
- Next stage: 2, engine protection and build recovery, after Stage 1 reconciliation.
- Continuing or stopping: Intake complete. Stage 1 remains partial.
- Reason for stopping, if applicable: N/A.
