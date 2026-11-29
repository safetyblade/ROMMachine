# CARTDECK consolidation candidate — 30 November 2026

Master baseline 274677bc89417e726190e596b8b3b589adebc471. Parent #400 9b20a389fb5e40ab47c2a58bf90ed904090de57f. Included exact source heads:
- #399: 65f1724f79a5689f94b05f6c9dacdc54889c64f9
- #401: 54c1051594f1d309a4cbfd009ef2a7ff5370d31c
- #402: e4136f78d1fbde627ff79c6d3198ba55f0963b8a
- #403: e3b833fbc535c65fcb0c5df287614966866b5a61
- #404: 68d9b75e0e93ba8a3449a3e69473f8058dc0b887

Only shared changed file is the connected APK reusable workflow. Both exact same-run Xenia and Cemu producer routes retained; scope limited to trusted same-repository branch and successful producer jobs, artifact merge SHA and existing strict receipts. Standard workflow may still reject old receipts; dedicated combined run is not a bypass. Native PC remains opt-in lab, not part of standard APK. #404 provisional candidate with two formatting corrections; no physical acceptance claimed. Original branches and master untouched; no feature PR closure before combined CI/owner device acceptance. Profiles/JR-01/SafeSave isolation next after baseline acceptance. Support endpoint included; physical submission requires authorized test.

Acceptance: install-over retains library/progress/settings; X360 progression and supported owned XBLA; Wii U Hyrule Warriors input; GripARC direction sizing; physical mapping persistence; support endpoint; compact Vault and Settings dock; GEM external search; existing consoles regression. Record exact APK SHA and version. No claim of native PC guest execution or all-engine profile isolation.

## Owner-directed X360 regression recovery — BR-011

Original PRs #399–#404 closed as superseded after confirming each exact head is an ancestor of #405; source branches retained, not merged or accepted. APK 91924208 / 9ada2e51 failed GRID owner acceptance: median guest swap 229.325ms versus earlier 45.629ms, Vulkan present 46.248ms versus 0.359ms, CPU-side submit 47.634ms versus 0.072ms. No controlled scene/cache equivalence; no individual patch causality claimed. FIFO overflow 38. Do not promote #405.

R01 restores every changed Xenia native recipe file to baseline 274677bc; compare of 161147f5 to baseline shows zero recipe diff. CI explicitly selects prior verified artifact 14855321292 / run 45246698038, checks producer identity and archive digest, current exact recipe receipt, then the core SHA256 c52120d5f73a2e3e1e326d43fd1996007c5e6a701cfe046f0d4a5cf58334fca8; no fallback. Retain same-run re-publication, downstream receipt checks, Cemu, CARTVAULT, PC, GripARC, support and Kotlin profile/edition/input-delta changes. Only native BR-007/008/009 experimental changes and their added test removed from active recipe; original commits preserved. Native edge FIFO and new command/mask counters are absent during R01; existing input issue and XBLA acceptance remain open. No master merge or release.

R02: install-over the R01 APK, confirm actual engine SHA and compare same GRID scene/settings/driver/cache and capture duration, including p95/p99, draw integrity and audio. If regression remains, investigate Kotlin/input/presentation and configuration differences; if restored, individually reintroduce native changes using original #399 commits, each with regression and actual device measurement. R03: design a bounded input event policy that cannot accumulate stale edges for polling-only titles; not a larger queue alone. R04/R05: reintegrate verified changes, retest Sonic, BloodRayne, XBLA, GRID and other consoles. Do not claim physical performance or full-game access from software gates.
