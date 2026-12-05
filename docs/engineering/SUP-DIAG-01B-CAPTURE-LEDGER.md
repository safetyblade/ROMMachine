# SUP-DIAG-01B — universal capture: bounded first implementation

Parent: 2e5525fc, consolidated PR #417. Source changes only; local Android SDK/Gradle unavailable. Preserve 01A wire schema. No new native binary, receipt or CI workflow changes. No physical acceptance claimed.

| Host / path | Delivered in this slice | Remaining |
|---|---|---|
| Universal private game process | Existing GameSessionCheckpoint projects processName, PID, stage, verified selected identity, host/build and save evidence to shared reports; failure path carries typed matched Android exit evidence | Full process-binding audit and source-level shutdown intent, persistence/exit lifecycle QA |
| LibretroDroid (Play!, Dolphin, PS1, PSP, other packaged libretro cores and DOSBox where routed) | Existing view model records named host/build; selected core hash once on I/O, session guarded; first core frame remains separate actual-engine proof | Pre-first-frame crash may predate digest completion; verify path and rollback receipts for every core; audit legacy PS2 recovery |
| Xenia | Verified selection identity from existing engine store; support snapshot includes current cartridge/PID-bound checkpoint | Native effective settings and final error capture, earlier failure/kill lifecycle, physical verification |
| hakuX | Verified selection identity from existing engine store | Confirm private-process binding and menu report projection, relaunch and failure behavior |
| ARMSX2, Cemu, PS3 optional hosts | Shared journal/report contract available | Audit exact host sources and selection/store wiring; no support claim |
| Wine / PC | Existing SessionDiagnostics stages use same checkpoint | Actual selected runtime identity, executable lifecycle, optional package evidence |

Tests added for identity fields and malformed digest handling. Existing SessionExitEvidence.matches test remains regression anchor. No host should treat selection, host initialization or callback presence as proof of playable guest behavior. Shutdown intent stays NOT_CAPTURED until the actual controlled shutdown path records it (01D). Native settings, errors, frame and media telemetry remain 01C; server and report acceptance remain 01E. No discretionary performance changes.

## Follow-up source wiring (e10d9ed)

- hakuX selection captured before native loading. Forwarded relaunch starts a fresh checkpoint after old process lock release. Shared XboxGameMenu projects the current cartridge/session evidence for hakuX, ARMSX2 and Cemu.
- ARMSX2 records verified selected page-model engine identity; Cemu records its already verified selected core checksum. Wine records verified loader checksum and manifest digest, not path-derived cache identity. Integrated DOSBox records packaged core digest once asynchronously, guarded by session; version unavailable remains NOT_CAPTURED.
- Play! legacy recovery retains its dedicated journal and projects named host/build, process/PID and matched exit evidence. Selected checksum uses existing version-store marker. No actual-engine claim before core frame. Physical recovery and early failure tests remain essential.
- Native private-process binding is performed at GameProcessLock.acquireExclusive; BaseGameActivity binds Libretro. PS3 remains review-only. No new native binary or runtime changes.
- Prior CI exposed GameDeleter.delete public signature with internal VaultVisibility; narrowed method visibility without modifying deletion behavior. Addressed reported Kotlin formatting defects. Pinned formatter and tests still need a fresh passing CI run.

### Required acceptance before closing 01B
Verify exact-head Kotlin and APK gates, then demonstrate supported hosts on device: selected engine/version/checksum, named host/build, process/PID and same-cartridge session; early failure and relaunch; Play! legacy journal recovery; Wine/DOSBox optional builds. No invented evidence. Native effective settings and diagnostics remain 01C; shutdown intent and durable correlation remain 01D; intake and end-to-end acceptance remain 01E. Actual game compatibility and playable guest presentation are separate gates.
