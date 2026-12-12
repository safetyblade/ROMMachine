# CARTDECK Setup and DeviceFit — DF-01–05
Owner-endorsed direction, 5 Dec 2026. PREP-03 / P3; cross-lane PREP-01, 02, 06 and 08. Design for implementation, not shipped UI or benchmark evidence. Visual reference: [screen journey](CARTDECK-SETUP-DEVICEFIT.svg).

## Product boundaries
One global Setup flow, DeviceFit in CARTVAULT, per-cartridge Intelligent Quick Setup. DeviceFit estimates hardware suitability; DeckFit assesses controls. Do not block adult gameplay based on performance advice. Actual engine availability, firmware requirements, permissions and Junior authorisation remain independent gates.

## Screen contract
| Screen | Interaction and state |
|---|---|
| Welcome | Recommended / Custom / Skip to Shelf; no mandatory account, benchmark or BIOS |
| Player | Reuse canonical profile creation/selection and authenticated Manager routes; Junior cannot enter unrestricted setup |
| DeviceFit | Assess CPU/ABI, GPU/driver/rendering backend, available RAM/storage and verified runtime support; cancellable, offline, read-only; show estimated/measured/unknown, timestamp and engine/settings evidence |
| Systems | All (default), comfortable only, comfortable + variable, custom; separate visibility and future automatic import selection; explain exclusions and allow show all |
| BIOS & firmware | Present supported requirements and readiness; existing authorised picker; skip/defer, no automatic downloads or commercial media |
| Visuals | Original / Enhanced / Recommended; choose supported presets, advise trade-offs; do not apply unsupported settings |
| Controls | Reuse layout/gamepad/Quick Setup settings; preserve custom mapping |
| Game sources | Existing SAF picker/scanner, review permissions and exclusions; no automatic broad scan without consent |
| Review | Show changed stages, before/after, Apply or Cancel; no implied reset; show real operation failures and recoverable states |
| Shelf | Finish or skip; optional setup reminder, no mandatory repeat on upgrade |

CARTVAULT > DeviceFit, Device Setup and System Management. Settings shortcuts open the same canonical routes. Rerun DeviceFit updates assessment only, shows changed advice; filters and custom settings never change silently. Rerun Setup pre-populates committed settings, permits individual stages or full flow. Persist a versioned resumable draft; Cancel abandons only uncommitted choices. External SAF/profile/BIOS operations must have explicit scoped consent and clear real receipts; do not claim a global atomic rollback of external effects. Preserve existing ROMs, UUIDs, saves, history, grants, profiles, installed content, per-game choices and custom controls. Profile/firmware/source permissions are governed by existing services, not copied into a new preference database.

## Evidence and integration
Reuse SUP-DIAG-01 and actual engine capability/receipt adapters; no model-name score or guessed hard incompatibility. Classify Comfortable, Variable, Demanding, Not verified; distinguish unavailable runtime and proven incompatibility. Version by device evidence fingerprint and runtime/settings context, stale after relevant change. Store locally; do not expose unique hardware IDs or paths. No benchmark or performance claims without measurements; optional deep performance learning DF-06 remains held. Recommendations may initialise unset defaults only after acceptance. A game-specific override wins over the global preset; actual engine support wins over both.

Apply visibility at Shelf/GEM queries and automatic import eligibility at scan admission, not destructive pruning. A filtered system is not missing media. Manual import/launch remains a permitted adult choice with warning; never bypass Junior or ownership checks. Maintain independent visibility and import selections. Unknown or stale assessment must not silently remove existing access.

## Foundation and handoff
DF-01/02: canonical SystemID, evidence scope, stale handling and conservative advice. DF-03: draft/review lifecycle and one reusable setup route. DF-04: separate preferences and advisory query/import decisions; wire to existing repositories without new ownership policy. DF-05: recommendation adapters respecting explicit overrides. This branch only supplies pure domain foundations; no Android capability collection, persistence, Compose navigation, scanner or engine wiring yet. Daniel confirms thresholds and evidence adapters, Sienna refines screen design, Claire wires existing handlers, Elliot integrates after #417 acceptance, Marcus verifies actual devices. Do not create competing setup models or duplicate profile/BIOS/SAF/SmartVisual settings.

## Acceptance
Fresh install and upgrade; recommended/custom/skip; no firmware; partial/unknown hardware; stale driver/engine settings; cancel/resume and review; rerun assessment without changing preferences; rerun full setup without identity/save/grant loss; distinct visibility/import selections; excluded media survives scan; manual import and launch remain advisory; authenticated Junior denial cannot be overridden; explicit game settings preserved; actual engine failure stays truthful. Portrait, landscape, touch and controller focus. Unit tests are not physical evidence. Keep protected #417 untouched.
