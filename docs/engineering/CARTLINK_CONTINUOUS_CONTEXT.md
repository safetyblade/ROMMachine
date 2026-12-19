# CL-DATA-03 — native continuous context

## Behaviour
Manual mode is the default. Per-cartridge PokeDeck setting Follow Encounter requires the separate Detect current battle consent. Manual pins remain in the original persisted list, and new manual pins take display priority. The automatic reference is a distinct ephemeral slot; Next cycles to it, and removing that slot suppresses following for the current Activity until the mode is toggled or a fresh gameplay session starts. It is never serialized as a manual pin or written to the workspace store. Existing PokeDeck and FIGHTDEX manual search, pinning and manual combo advancement are unchanged.

## Sampling
Foreground BaseGameActivity only; one cancellable coroutine, at most one outstanding fixed-size native observation; delay 750 ms after each observation, existing bounded GL wait 120 ms and native try-lock. No continuously running WebView, HTTP calls or frame-by-frame observation. Uses the exact-edition, core and profile-bound adapter. Stops and clears automatic display on menu open, pause and destruction. During loading or transition it does not display a previous opponent. A failed/unsupported sample immediately produces an unavailable card without old HP/species. Identical snapshots do not change the Compose card. Local species names use published pret/pokeemerald species constants; no remote lookup. This is a battle snapshot, not an authoritative damage or combat-event stream.

## Acceptance
Native/Android compile and regression, exact supported ROM on device (overworld, encounter, HP change, switch, double battle, end, menu, pause, reset, unsupported hack, consent off), manual pin priority/cycling/removal and data retention. Measure PSS, frame-time p95 and input latency with manual and follow modes on the same device/core/scene; target no material gameplay regression and no WebView retained. No performance measurements or device acceptance yet. The only registered adapter remains original English Emerald on mGBA, pending native build verification. Do not merge until exact-head gates and physical checks pass.

## Follow-on
FIGHTDEX CL-FD-04 native command recognition uses the earlier local input observation stream; not enabled by this commission. Other plugins can adopt the same manual/automatic ownership boundary after their own supported adapters exist.
