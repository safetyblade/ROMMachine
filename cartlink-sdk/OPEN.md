# CARTLINK public instruments and supplementary releases

CL-OPEN-01 extends the v1 data and web manifests and the v2 reference protocol. [Create a companion](creator/README.md) or open [an RPG](examples/rpg.json) and [three timers](examples/timing.json) with Restore JSON. Both examples use illustrative content. Existing text, combo, checklist, schematic markers, progress, calculator and numeric comparison records keep their original shapes.

## Add native instruments

Add a `panel` to a record's `interactive` property. Declare the exact union of its instrument types across the pack in top-level `instruments`. In a web manifest declare the types your site can request. Omit this property for an ordinary reference companion. Use [the SDK](cartlink.mjs) and [types](cartlink.d.ts) for the closed set of legal options.

```js
import {newInstrument, validateInteractive} from "./cartlink.mjs"
const interactive = validateInteractive({
  kind:"panel", id:"encounter",
  tools:[
    {...newInstrument("health","hp","Health"),initial:12},
    newInstrument("resource","mana","Mana"),
    newInstrument("turn","order","Initiative"),
    newInstrument("checklist","steps","Encounter")
  ]
})
// Add instruments ["health","resource","turn","checklist"] to the manifest.
// A connected web provider can send the panel using the existing port.
provider.pin({title:"Encounter",body:"Mark each step manually.",interactive})
```

Each of 1–8 instruments requires a unique lowercase slug `id` (1–64 characters), `type` and `label` (1–40). Optional common settings are `collapsed` (boolean), `scope` (cartridge only), `revision` (integer 1–9999) and `reset` (initial or confirm). A panel must fit 3,000 UTF-8 bytes and a web reference must also fit its 4,096-byte envelope. Use plain text without control or directional override characters. No scripting, URLs as actions or expressions.

| Instrument | Additional fields | Native behaviour |
|---|---|---|
| stopwatch | none | Start, pause, resume, mark, reset |
| countdown | presets, 1–6 integer seconds from 1 to 86400 | Select preset while paused, time-up indication |
| split, sector | points, 1–16 ordered labels of up to 64 characters | Segment and cumulative times, stop at final point |
| lap | none | Up to 100 manual laps and best lap |
| health, resource, counter | initial, min, max, step. Optional down, target, unit | Clamp, undo, reset |
| score | Same range fields plus players | 2–4 named scores, leader and round |
| turn | players | Manual rotation through 2–4 names of up to 24 characters |
| status | turns (1–9999), targetName (up to 32) | Advance or extend remaining duration |
| dice | sides (2–1000), count (1–20), modifier (±10000) | Manual roll |
| notes | none | Up to 600 local characters |
| checklist | points as above | Toggle steps independently |
| calculator | operation, optional unit | add, subtract, multiply, divide or percent |

Ranges are integers within ±1,000,000. Require min below max, initial and target within bounds, step and down positive up to 1,000,000. Unit is at most 16 characters. Declaration order is the initial layout. Tap a heading to fold it. Arrange instruments moves, hides or restores tools. A new operating configuration or revision starts independent state. Preserve provider, origin, pack ID, panel ID, tool ID and operating fields for continuity. Label and initial collapse changes preserve values. Avoid reusing identities for unrelated content. State is per profile and cartridge with a 1,024-key public workspace limit. Reset obsolete tools before removing them. Native elapsed time uses the monotonic clock and the existing boot consistency check. Reset interrupted clocks. No wall-clock estimates are substituted.

## Authority

Install through CARTLINK management, review the source, select each instrument and approve. All tools on a panel must be approved to operate it. Apply permissions there to revoke. These device installation grants never make the provider a bundled tool provider. JUNIOR cannot use external plugins. Existing manager authentication, explicit cartridge assignment, hosting restrictions and same-origin v2 search negotiation still apply. The host parses the manifest, validates every card and checks current approval before operating a panel. State stays on device. No permission exposes storage, ROMs, saves, input interception, emulator configuration, memory or background execution.

For the web example serve `example-provider.html` and `cartlink.mjs` together under a permitted HTTPS origin. Edit the host in `example-web-manifest.json`. Import that manifest, approve counter and assign the provider. Search Training for practice and pin the first record. Revoke counter and try again. Both an ungranted counter and a substituted resource must fail. The example host is a placeholder. Installing a remote site does not make its online search offline.

## Independent releases

The exporter uses each site's public reference snapshot exclusively. Preserve the string `gameId`, `editionId` and unique row `id`. Include source and rights in the licence and records. `release` contains a self-declared provider slug, sourceRevision, UTC exportedAt and minimumContract CL-OPEN-01. A source revision identifies data. The manifest version identifies the distributed selection. Neither represents a deployment or signature. Optional signed distribution uses [publishing](publishing/README.md). Review source authenticity independently.

Use the same edition selection and a new version. Check removed rows and approve the replacement and its grants. Duplicate versions, stale approvals, provider conflicts and changed game or edition associations for surviving row IDs are rejected. The host validates before replacing with AtomicFile. Review previous version offers one explicit rollback. Back up original JSON separately. Grants are cleared before swapping files, so interruption may require reapproval. Legacy packs without release identity require a distinct pack ID. Omitted rows cannot be pinned on reopening. No update changes a bundled snapshot. Partition boundaries may shift after large edits. State does not follow records across pack IDs. Prefer one game per selection when continuity matters.

| Site | Public inputs and coverage |
|---|---|
| SplitRecord | reference-v1.json, timing method, category, available rules, checkpoints, route segments, practice attempts and lists. No runs. |
| Arcade Scores | cartlink/data.json, scoring, tables, modes where available, strategy, benchmarks, challenge checklists, counters, players and clocks. |
| TrackRecords | cartlink/data.json, layouts, cars, stats, available strategy and setup data, benchmarks and manual Race Engineer. MIT schematic samples include licence rows. No images. |
| DeckBench | cartlink/data.json, construction, cards, character and RPG records, abilities, encounters, equipment, materials, checklists and workshops. No personal decks. |

Run `node cartlink-sdk/export/build.mjs ..` from ROMMachine to regenerate standalone exporters after adapter changes. For content releases run the site's database tests and production build, then `node check-cartlink-pack.mjs` there. Compare with CARTLINK-PACKS.md. Review citations, incomplete coverage and changed IDs. Oversize groups fail visibly. Whole selections are partitioned within 100 titles, 5,000 rows and 2 MiB. Every file is imported separately.

### Optional compatibility adapters

[compatible.mjs](export/compatible.mjs) is an offline SDK API. It does not require either established product to ship new UI. Supply the public edition and fighter, and matching moves and combos from FightDEX src/data/referenceDataset.ts. The adapter checks every move link. For PokéCartDex use only public PokéAPI Pokémon and matching type responses. Damage relations are current, individual type charts. No historical or combined type inference is made.

```js
import {fighting,species} from "./export/compatible.mjs"
import {writeFileSync} from "node:fs"
const parts = fighting({edition,fighter,moves,combos},"1.0.0",datasetRevision)
const study = species(pokemon, [grassType],"1.0.0",snapshotRevision)
for (const {pack, raw} of [...parts,...study]) writeFileSync(pack.id+".json",raw)
```

Provide one fighter or species per selection. Fields and row lengths must fit the v1 limits or export fails. Never pass account, family, trainer or personal exports. Check rights before distribution.

## Reproduction

In cartlink-sdk run `npm test` and `npm run build:creator`. With four sibling production builds and Playwright installed by DeckBench, run `node export/browser.mjs ../.. /tmp/cartlink-check` with CHROME set to Chromium. Run `python export/schema_check.py /tmp/cartlink-check` with jsonschema 4. The browser uses routed local bytes and a simulated v2 port. CartlinkOpenTest consumes captured files on Robolectric. Repeat installation and actual play on a supported device before acceptance.

For a disconnected production check run `node ROMMachine/cartlink-sdk/export/offline.cjs` from the sibling repositories’ parent directory. Chromium visits each build on loopback and waits for service worker control before disconnecting and opening the exporter.

## Optional CARTLINK-MINI-01 presentation

Existing panels work unchanged. For new packs the first tool supplies the default presentation and order determines the primary tool. Optional instrument fields are `shortLabel` (1–18 characters), `icon` (time, health, score, goal), `group` (A, B, C), `compact` (actions, read), and `presentation` (micro, mini, expanded). Omit these fields for older hosts with strict field validation. The current Android host ignores unrecognized presentation choices and excludes these fields from operating identity. An author preference never grants permissions. Installers still validate the full tool, approved type set, record and provider origin.
