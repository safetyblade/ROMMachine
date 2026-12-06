# DeckFit calibration — reference-backed hardware index v2

## Method and safeguards

The approved CARTDECK-SETUP-DEVICEFIT design prohibits phone-model scoring and false incompatibility claims. The Android adapter reads actual reported SOC_MODEL (API 31+), ABI, graphics API and RAM; it does not look up a marketing phone model. The first reference set covers exact recognised Exynos platform identifiers. S5E9945 is shared across the Exynos 2400 family; use conservative S24 FE measurements rather than assume the faster variant. Published device measurements are reference evidence, never on-device measurements or emulation speed predictions.

Reference inputs (Geekbench 6 single-core / 3DMark Wild Life Extreme high):
- Exynos 1380 / S5E8835: 1027 / 811 (Galaxy A35 reference).
- Exynos 2400e / S5E9945 family: 2153 / 3861 (Galaxy S24 FE conservative reference).
- Overall normalization anchor: 2187 / 4960 (Galaxy S24 Ultra reference, not automatically assigned to all Snapdragon 8 Gen 3 variants).

Sources accessed 6 December 2026:
- https://www.phonearena.com/phones/Samsung-Galaxy-A35-5G_id12260
- https://www.phonearena.com/reviews/galaxy-s24-fe-review_id6669
- https://www.phonearena.com/phones/Samsung-Galaxy-S24-Ultra_id12115
- https://www.notebookcheck.net/Samsung-Exynos-2400e-Processor-Benchmarks-and-Specs.912673.0.html
- https://www.sammobile.com/news/galaxy-a35-shows-up-in-benchmark-with-exynos-1380-chip/
- https://developer.android.com/reference/android/os/Build#SOC_MODEL

Score = rounded 100 × minimum of CPU reference ratio, graphics reference ratio, measured total RAM ratio and 1. Overall reference: 2187/4960/8 GiB. Light target 500/300/2 GiB, standard 1027/811/4 GiB, demanding 1566/2208/6 GiB, advanced 2153/3861/6 GiB. These are provisional normalization targets, NOT empirically established emulator minimums. 100 means reaches the chosen reference envelope, not 100% title compatibility. No predicted frame rates or automatic restrictions. Registry compatibility gate remains independent. Reference matching requires arm64 and reported Vulkan 1.1 or later; unmatched silicon and unknown reference support retain the visibly provisional v1 resource index; missing resources remain unscored. Firmware, cartridge keys and runtime readiness do not alter hardware score. Existing local measured-play receipt attribution remains separate and does not award arbitrary score bonuses.

Illustrative same-RAM fixtures: 8 GiB / 8 logical cores S5E8835 overall 16; S5E9945 overall 78. Wii U reference envelope 21 and 100 respectively, only when mandatory requirements are met. Neither establishes any actual title's frame rate. Jonathan's successful Wii U gameplay is an owner acceptance case; device-side match, local receipt provenance, sustained GPU/driver variation and further silicon coverage require physical evidence. No deep benchmark programme, emulator changes or new background workload.

## 3A.03 System Management product integration

Retain existing canonical routes, exclusion codec/store, Manager authority and independent automatic admission. Source first increment: single themed console cards, human-readable names, search, hidden filter, independent switches, current counts and explicit independent restore actions. Quick selection uses existing presets with explicit destination and Apply; no automatic changes on assessment refresh. Shared panel also renders the existing custom setup visibility step. Next acceptance: confirm all system names, query projections and scanner admission, state reload, manager refusal, restore independence, real games/saves/identities unchanged, portrait/landscape/controller navigation, no stale recommendation writes. Use focused production screen tests and signed APK. Do not merge or start emulator performance work.
