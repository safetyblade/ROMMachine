# CL-DATA-02C — Game edition and ROM-hack adapter framework

## Runtime authority

The compiled CartlinkEditionAdapters catalog is the only decoder authority. A materialized single ROM file from the actual game loader must match system, byte length, full SHA-1 and selected emulator library. Filename, library metadata, header, generation override and manually selected reference edition are not proof. Unrecognized ROMs, archives not materialized by the loader, multi-file content, modified ROMs and unmatched cores fail closed. The companion can request normalized context, never an address, fingerprint, file path, raw memory, decoder code or arbitrary script. The adapter session is invalidated on loading/replacement/clear; late verification/save results cannot cross the binding or profile. Existing opt-in sharing checks remain required.

Each compiled entry declares a stable adapter ID, reference edition, release kind (OFFICIAL / ROM_HACK), exact revision, system, ROM byte length and fingerprint, approved core, independently selected save and battle decoder capabilities, evidence and normalized schema version. Decoder selectors are closed enums, not user-uploadable memory maps. A hack entry may reuse a verified decoder only after its actual layout and semantic ID mapping pass tests. No entries for untested revisions are active. Snapshot provenance includes adapter ID, schema version and release kind; reference edition does not imply hack-specific Pokédex/move compatibility.

## Current coverage and intake

| Edition / family | Adapter position |
| --- | --- |
| Original English Emerald USA/Europe, mGBA | Registered candidate; prior native/save code, pending build and physical validation |
| Ruby / Sapphire | Separate fingerprints and save layouts needed |
| FireRed / LeafGreen | Separate fingerprints, save layouts, memory maps needed |
| Other language and revision variants | Separate entries and fixtures |
| Emerald-based ROM hacks | No approved adapters; exact patched build, species and move mapping needed |
| FireRed-based ROM hacks | No approved adapters; same requirements |
| Other engines and systems | No automatic decoder registered |

Manual search, edition selection, card pinning and manual combo progression do not depend on the adapter registry. Unknown games can still be assigned a companion. No manual edition choice enables memory access.

## Adding an adapter

1. Obtain the exact user-owned patched ROM fingerprint locally (do not upload ROM). Record base edition, hack release, size, SHA-1 and approved core build evidence.
2. Obtain matching public symbols or a reproducible author-supplied layout; validate working RAM descriptors, battle-state guard, active battler positions, transitions, bounds and save format. Never reuse offsets on the basis of title or base ROM.
3. Establish semantic species/move mapping to reference identifiers; unsupported custom species/moves are unavailable, not misidentified. Record hack-specific rules and reference dataset coverage independently.
4. Implement a fixed host-owned decoder and register it with independent save/battle capabilities. No arbitrary read/write endpoints or downloadable executable adapters.
5. Add synthetic positive/negative fixtures, exact ROM device checks, transition/reset/load-state/profile isolation, consent-off and manual fallback tests. Measure frame-time impact. Review and release only after native and application gates pass.
6. Publish normalized adapter capability and provenance; keep manual reference data independent. Do not upload fingerprints or raw memory to web providers.

## Next — CL-DATA-03

A native, session-scoped sampler using the selected adapter, a bounded cadence and latest-only normalized snapshots. Distinguish live, stale, unavailable, overworld and transition. Discard snapshots on lifecycle/adapter changes; no background WebView. Player controls Manual / Follow Encounter, default manual; only explicit Follow may replace a context-owned card. Never replace a manual pin. Test opponent transitions, supported and unsupported ROMs, timeout, consent changes and emulator frame-time overhead.

Sources: https://github.com/pret/pokeemerald/tree/symbols (gMain, battle flags, battler count/positions, battle mons, absent flags and outcome); https://github.com/pret/pokeemerald/blob/master/include/constants/species.h ; https://github.com/mgba-emu/mgba/blob/master/src/platform/libretro/libretro.c . The previous Emerald native symbol offsets were cross-checked against the published symbol map; this does not establish device correctness.
