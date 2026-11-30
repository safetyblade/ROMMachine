# C07-C07 — SmartVisual product design

Owner: stronger visual result; design first. Consolidated PR #405. Builds on approved Stage 1/1.5, not a new engine or a performance tuning lane.

## Product
Shared Display screen from Settings, cartridge and pause menu becomes SmartVisual workspace. Four main quality choices: Automatic (safe console-aware existing default), Original (unenhanced), Enhanced (existing CUT tier and saved preferences), Enhanced+ (new explicit high CUT3 pipeline; GLES2 falls back to CUT). Additional visual styles behind an optional disclosure: Sharp Pixels, CRT, LCD. Style choice is exclusive of enhancement, not a misleading stacked shader. Explicit labels describe actual effects, not native render resolution, AI, HDR or live gameplay preview. Show saved look and expected renderer treatment, not an assertion of active GPU state; changes apply next open. Advanced exposes existing enhancement quality tiers only for Enhanced, retaining old explicit tiers. Global and cartridge inheritance, legacy overrides and existing renderer fallback retained. Native hosts without verified shader bridge remain renderer-owned and hide choices. No change to screen fit, chassis, input, saves, native core or timing.

## Acceptance
Real ShaderConfig selection for each look; GLES fallback, saved choices, legacy migration, unsupported native UI and shared routes. Test source-level configuration and saved settings, retain existing shader compilation fallback; physical A/B screenshots and speed/audio comparison required. Do not claim the illustrative design is an actual shader render. No automatic expensive mode.
