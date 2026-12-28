# CARTLINK Creator — by Possibly So

A standalone, local-first no-code authoring tool for CARTLINK data plugins. No account, hosting or programming required for a data pack.

## Use

Download the `cartlink-creator-offline` artifact from a successful CARTLINK SDK workflow, extract `cartlink-creator.html`, and open it in a modern browser. The generated HTML embeds its stylesheet, model, editor, SDK validation and six example cards; it requires no network. Alternatively, host the cartlink-sdk directory as static files and open creator/index.html. Developers can run `npm test` and `npm run build:creator` from cartlink-sdk (Node 22; no package installation needed). Local browser storage is best-effort; export a JSON backup before closing or replacing a draft.

1. Set plugin name, stable pack-prefixed ID, version, exact game titles and source/rights declaration.
2. Select an editable example template or start from scratch. Add records individually, import an existing JSON pack, or append CSV records.
3. Choose a panel with up to eight instruments, or a reference, combo, checklist, map, progress, calculator or comparison card. Edit the labelled fields; add, remove or reorder list entries.
4. Preview the card in simulated top dock, side dock, floating or full-card layouts. Test the native-style controls in the preview; preview state is not exported.
5. Resolve validation errors and export the JSON file. In a compatible CARTDECK build, open CARTLINK → Import plugin pack, approve, then assign the pack to a cartridge.

CSV imports accept title,body and optional id,category headers (case-insensitive), quoted commas/quotes and CRLF. Blank IDs are generated uniquely. Existing duplicate IDs or invalid rows reject the entire import. CSV creates plain reference records; use the editor to add interactive fields. JSON imports replace the draft only after confirmation.

## Constraints

Matches the CL-C.01 data and interactive contracts: 2 MiB UTF-8 JSON, up to 5,000 records and 100 game titles, bounded text and attributes, unique record and interactive IDs, maximum 3,000 bytes per interactive object. Uses the shared SDK validator. Creator intentionally rejects unknown record/manifest fields, rather than stripping them silently. Data pack export does not execute scripts, include remote assets, publish content or create hosted web providers. No game or save data is read. The preview is a browser approximation, not Android evidence. Map markers use normalized schematic coordinates and combo steps are manual. User-authored content must have appropriate rights. Release preparation, SHA-256 inspection and publisher signing tooling are now documented in [Plugin publishing](../publishing/README.md). Creator does not authenticate signatures; use the publishing CLI with an independently trusted public key. Verify on a physical device before publication.

## Acceptance

Verify opening the offline HTML without a network, creating/editing/duplicating/deleting records, CSV and JSON round-trips, all card previews, draft recovery, validation errors, download and actual CARTLINK import/assignment/pinning on Android. CI covers model/SDK tests and artifact generation; browser and device acceptance remain separate gates.

## Prepare a release

Set a major.minor.patch version and fill the publisher declaration, provenance, release notes and rights confirmation. Export an unsigned release candidate from the publishing panel. Inspect a release to check its structure and payload digest; this does not authenticate the publisher. Signing, verification and distribution use the publishing CLI. Browser cryptography requires a supported secure context; otherwise use the CLI.

## Create a battle panel

Start a new pack and choose a unique ID such as pack-lantern-keep. Enter your game's exact title, source and rights. Choose RPG battle and Add template. In the record editor enter the game and platform edition IDs. Expand Health to set a current value and maximum. Expand Mana and change the unit, then change the player names in Turn and add an encounter step on its own line. Earlier and Later move a tool. Remove deletes it from the template. Change card type to Reference to remove all instruments. Add a record for any strategy notes.

Try the preview at different widths. Browser timing and dice are illustrations. Check pack and resolve any validation errors. Export plugin saves an installable JSON backup. Restore JSON replaces your local draft after confirmation. Export before clearing site storage or changing browsers. Local drafts can be lost if browser storage is disabled.

Import the JSON file in CARTLINK management. Review and approve the individual instruments. Assign to a cartridge from Game Menu and open CARTLINK during play. Search for the record and pin it. Tap the heading to collapse a tool or choose Arrange instruments to move, remove or restore it. See [instrument settings and updates](../OPEN.md).

Build both standalone HTML and a static index with npm run build:creator in cartlink-sdk. Serve creator/dist as a static root or open the downloaded HTML in a modern browser. No server code, tracking, login or API keys are required.

## Mini previews

Select Driver Dashboard to try a countdown, two counters, notes, a checklist and a calculator. In Preview choose Micro strip, Portrait Mini, Landscape Mini, Floating, a dock or Full card. The arrow buttons change pages. Preview actions have their own temporary state and leave starting values intact.

Choose Make primary to put an instrument first. Earlier and Later adjust its order. In Mini presentation you can give each tool a short label, icon, group and read-only preference. Set Preferred view on the first instrument. The player can change the presentation in Card settings and adjust grouping, visibility and controls under Arrange instruments. Leave preferences automatic for a pack without Mini-specific fields.

### Android Creator

Run `node creator/android.mjs --write` from cartlink-sdk after changing Creator. Commit the generated Android asset. Run `node creator/android.mjs` without arguments to verify it matches this SDK.

The app loads the bundled page offline with session-only drafts. Export before leaving to keep a portable copy. Review passes JSON through the normal Android validation and manager approval flow. Editing an installed pack preserves its ID for compatible version updates. Use a new ID to create an independent copy. Exporting does not grant capabilities or include private instrument values.
