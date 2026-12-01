# DEF-RECOVERY — initial delivery record (1 December 2026)

Owner-directed engineering branch starts at master 75a736e4. GEM cartridge presentations lose the duplicate CARTDECK wordmark; Shelf and cartridge detail retain existing branding. All physical and APK acceptance gates remain mandatory.

## Baseline finding and selective CI repair

Master source gate 46515626132 passed. APK run 46515626072 failed at the independent native receipt gate: PS1, PSP, Dreamcast and GameCube verified; Play! failed `patch_sha256` identity. The selected binary is not suitable for this source tree. Do not disable receipt checking, substitute a different build, or alter the identity to match old artifacts.

The standalone APK pipeline now preflights Play! on master and this same-repository recovery PR. It rebuilds only Play! when its retained receipt cannot prove the exact recipe. Current-run artifacts require an independently successful producer job, exact name for the checkout SHA, and final complete receipt verification. Previously completed master producer runs may be reused only with matching artifact name, same repository, allowed workflow and successful producer job. The old manual dispatch policy remains unchanged for other engines. No new paid services or artifact deletions.

## Diagnostics and performance

- [RetroArch logging contract](https://github.com/libretro/RetroArch/blob/master/libretro-common/include/libretro.h) defines a standard core log callback; [its logging guide](https://github.com/libretro/docs/blob/master/docs/guides/generating-retroarch-logs.md) separates frontend and core verbosity. Next host-native integration: bounded warnings/errors, explicit capture capabilities, no raw filesystem paths, no per-frame logging.
- [Sentry Android ANR design](https://github.com/getsentry/sentry-docs/blob/master/docs/platforms/android/configuration/app-not-respond.mdx) uses historical exit records plus prior context. Extend existing ApplicationExitInfo and local journal instead of installing telemetry or a paid service.
- [PCSX2 graphics thread](https://github.com/PCSX2/pcsx2/blob/master/pcsx2/MTGS.cpp) deliberately separates GS scheduling and limits queued frames, with special FMV pacing handling. Treat this as investigation evidence, not a portable Play! patch. Compare original Conflict and II at identical engine revision, same owned media and scene, settings, shader and cache state; measure startup time, core frame intervals, audio counters, first playable mission, and recovery. No unmeasured global emulator tuning.
- Actual source improvement: remove AtomicFile journal writes from GL callbacks; persist vendor/renderer/version separately off the render thread and correlate live Libretro reports to their existing journal session. Physical timing improvement not yet measured.
- Xbox checkpoint and Wine/DOSBox host milestones now committed; configured runtime is not proof of guest progression or save persistence. Independent PC runtime remains optional.

## Required closure

All native adapter evidence, actual applied settings, save ownership and write evidence, common log bridge, per-game compatibility and measurements, live support intake/credential rotation, artifact quota and exact connected APK remain gated. Support intake integration tests previously passed 72/72 under captured email; production remains separate. Do not merge incomplete mandatory gates or call a new candidate accepted before physical QA.

## DEF-REC-07 — general selective native preflight

The Cemu rejection in APK run 46521062574 occurred after the first five cores and hakuX, Xenia and ARMSX2 passed. The standalone pipeline now preflights all ten CI-01 components in isolated jobs, aggregates exact artifact selections and schedules only missing/invalid components through the existing pinned producer. It preserves downstream receipt and source-compliance checks and verifies current-run producer success and historical producer provenance. PR merge SHA is checked against recorded base/head parents for retained standalone outputs. PS3 remains separately restricted. Candidate counts, downloaded bytes, elapsed time and rebuild decisions are recorded in the workflow summary; no APK or runtime improvement is claimed until the new revision passes. GitHub Actions matrix-output guidance (https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax) informed the per-component evidence aggregation; ccache exact-input principles (https://ccache.dev/manual/latest.html) inform fail-closed reuse, not an additional compiler cache.
