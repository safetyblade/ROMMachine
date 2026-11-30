# PC-FINAL-01 — Runtime state contract
Baseline: 274677bc89417e726190e596b8b3b589adebc471
Visual reference: [five screen mockups](PC-FINAL-01-runtime-states.svg).

Daniel / functional constraints: no manual Windows install; native package must be capability-gated; preserve immutable cartridge, writable content and prefix; preparation may be long and must not block the UI; success must be driven by evidence, not timers. Never claim a working guest merely because the runtime is present.

Sienna / design candidate: dark midnight surfaces, pink primary action, compact header, Shelf terminology, distinct diagnostic failure and recovery states. Empty/unavailable = runtime not packaged, Ready = packaged but not yet verified/prepared, Loading = stage label with indeterminate progress until actual counts are available, Failure = failed stage and retained-data statement (only if true), Recovery = runtime-only repair. Cancellation/retry/repair buttons may be enabled only when safe implementation exists; no destructive fallback. Progress bar in mockup represents indeterminate activity, not a claimed percentage. Support uses existing reporting; avoid displaying raw private paths in normal UI.

Cassia / design review: approved as first-pass design direction for PC-FINAL-01 (not a claim of separately staffed review or rendered QA). Keep existing CARTDECK theme and shared Support flow when implementing; no separate desktop UI. Do not change user-facing screens before their own design-first gate. Initial engineering is non-UI native preparation correctness, followed by exact-head build. Recovery must never clear per-cartridge prefix or content. Retain old versioned runtime roots until safe cleanup is separately designed.

Marcus / acceptance: screenshot comparison against each state after implementation; verify missing package, package present, slow preparation, controlled failure, retry/recovery without save or registry loss, lifecycle cancellation, install-over where nativeLibraryDir changes, and exact APK identity. All physical checks pending. PC laboratory package remains separate until connected packaging and install-over acceptance.

No claim of gameplay acceptance; no merge or release until owner-approved physical evidence.
