# CARTLINK Creator — CL-D.01

A standalone, local-first no-code authoring tool for CARTLINK data plugins. No account, hosting or programming required for a data pack.

## Use

Download the `cartlink-creator-offline` artifact from a successful CARTLINK SDK workflow, extract `cartlink-creator.html`, and open it in a modern browser. The generated HTML embeds its stylesheet, model, editor, SDK validation and six example cards; it requires no network. Alternatively, host the cartlink-sdk directory as static files and open creator/index.html. Developers can run `npm test` and `npm run build:creator` from cartlink-sdk (Node 22; no package installation needed). Local browser storage is best-effort; export a JSON backup before closing or replacing a draft.

1. Set plugin name, stable pack-prefixed ID, version, exact game titles and source/rights declaration.
2. Add records individually, import an existing JSON pack, or append CSV records.
3. Choose a reference, combo, checklist, map, progress, calculator or comparison card. Edit the labelled fields; add, remove or reorder list entries.
4. Preview the card in simulated top dock, side dock, floating or full-card layouts. Test the native-style controls in the preview; preview state is not exported.
5. Resolve validation errors and export the JSON file. In a compatible CARTDECK build, open CARTLINK → Import plugin pack, approve, then assign the pack to a cartridge.

CSV imports accept title,body and optional id,category headers (case-insensitive), quoted commas/quotes and CRLF. Blank IDs are generated uniquely. Existing duplicate IDs or invalid rows reject the entire import. CSV creates plain reference records; use the editor to add interactive fields. JSON imports replace the draft only after confirmation.

## Constraints

Matches the CL-C.01 data and interactive contracts: 2 MiB UTF-8 JSON, up to 5,000 records and 100 game titles, bounded text and attributes, unique record and interactive IDs, maximum 3,000 bytes per interactive object. Uses the shared SDK validator. Creator intentionally rejects unknown record/manifest fields, rather than stripping them silently. Data pack export does not execute scripts, include remote assets, publish content or create hosted web providers. No game or save data is read. The preview is a browser approximation, not Android evidence. Map markers use normalized schematic coordinates and combo steps are manual. User-authored content must have appropriate rights. Release preparation, SHA-256 inspection and publisher signing tooling are now documented in [Plugin publishing](../publishing/README.md). Creator does not authenticate signatures; use the publishing CLI with an independently trusted public key. Public directory and independent device acceptance remain subsequent work.

## Acceptance

Verify opening the offline HTML without a network, creating/editing/duplicating/deleting records, CSV and JSON round-trips, all card previews, draft recovery, validation errors, download and actual CARTLINK import/assignment/pinning on Android. CI covers model/SDK tests and artifact generation; browser and device acceptance remain separate gates.

## Prepare a release

Set a major.minor.patch version and fill the publisher declaration, provenance, release notes and rights confirmation. Export an unsigned release candidate from the publishing panel. Inspect a release to check its structure and payload digest; this does not authenticate the publisher. Signing, verification and distribution use the publishing CLI. Browser cryptography requires a supported secure context; otherwise use the CLI.
