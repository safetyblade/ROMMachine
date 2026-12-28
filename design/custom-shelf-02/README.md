# Roxy production handoff • CUSTOM-SHELF-02

Current Android activation and targets are maintained in [CUSTOM-06](../custom-06/NATIVE.md). The initial delivery quantities below describe the earlier handoff.

The shipping inventory is the Android catalogue plus reviewed additions in catalogue.json. baseline.json records existing identifiers. targets.json holds final totals, including None and the existing factory list. ProductionCatalogueTest exports the actual inventory to lemuroid-app/build/reports/design/inventory.json and checks limits, retention and the ordered Quick list. Empty groups have no selectable placeholder.

## Art delivery

Use a folder per collection, with stable lowercase ASCII kebab-case IDs of 1–48 characters starting with a letter. Name files `<kind>-<id>.svg`, `<kind>-<id>.png` and `<kind>-<id>-preview.webp`. Keep IDs permanent across retitles. Use original licensed work and include creator, rights and a source-revision note. Supply sRGB, straight alpha, no embedded scripts, links, fonts, metadata or personal imagery. Never bake game covers, captions, player names or interface labels into artwork.

| Master | Canvas | Safe area and production input |
|---|---|---|
| Designer or Creator preview | 1600 × 900 | Centre 80% for focal detail. Supply colour recipes and existing material IDs. Preview comes from native parts |
| Patterns and stamps | SVG viewBox 0 0 64 64 | Seamless pattern edges. Keep stamp marks in 6–58 on each axis. Flatten to a single absolute monochrome M/L/H/V/C/Q/Z path in the manifest, coordinates 0–64, no transforms. One-unit outline, optional fill |
| Finish or lighting swatch | 512 × 512 | Centre 384 × 384. Finish uses two opaque sRGB stops. Lighting uses existing safe zones only |
| Player banner | 1600 × 480 | Keep detail away from the left 60% and outer 10%. Supply start, end and accent colours plus a pattern ID |
| Section banner | 2048 × 256 | Keep left 55% quiet for live labels. Put focal detail in middle 50% vertically. Review at 36 and 64 dp. Production styles use an approved icon, accent and pattern. Local user images use centre crop |
| CARTY body, expression, accessory, decal or illustrated icon | Transparent SVG or PNG, 1024 × 1024 master | Match the approved custom-04b registration and layer planes. Keep details inside 10–90% and test the circular avatar mask. Preview at 48, 96 and 168 dp |
| CARTY background | 1024 × 1024 | Full bleed with central 60% quiet. Supply colourways separately as opaque shell and accent values |

These are handoff sizes. Source vectors, mood boards and review thumbnails are never loaded as arbitrary files by the player. The current production adapters consume reviewed native recipes. New illustration shapes, icon glyphs, complex finishes and CARTY components need an engineering adapter and visual review before exposure.

## Integration

1. Supply a proposed catalogue manifest against catalogue.schema.json, a JSON Schema for version 1. Use only approved entries. Review source artwork outside the packaged resources. Keep stable ID history and check targets before allocating an ID. Quick is locked.
2. For designer, player, section, pattern, stamp, finish, lighting, hardware, cartridges, shelf or interface, add a record in catalogue.json. Supply uppercase six-digit RGB colours prefixed with #. Roles are restricted by the compiler. Patterns are referenced by ID. Example section recipes are in catalogue.json.
3. CARTY uses persisted enum names. Extend the appropriate existing enum, renderer, player-safe presets and preview tests together. Keep all previous names, never repurpose a saved option. After native registration, refresh the corresponding adapter inventory without removing historical entries. A reviewed adapter record uses its uppercase enum name and the matching lower-case hyphenated ID. The compiler rejects unresolved adapters. Adding an adapter record cannot create a second selectable entry.
4. From the repository root use Python 3 with jsonschema 4. Run `python3 design/custom-shelf-02/catalogue.py --write`, then `./gradlew ktlintFormat --continue`. Review ProductionRecipes.kt and the schema. Run `python3 design/custom-shelf-02/catalogue.py` to check generated source equivalence and `python3 -m unittest discover -s design/custom-shelf-02`.
5. Run `./gradlew ktlintCheck :lemuroid-app:testFreeBundleDebugUnitTest --tests '*ProductionCatalogueTest' --tests '*DesignPackageTest' --tests '*CustomisationStudioVerificationTest' --continue`. Test new recipes in the Studio live previews, handheld, Shelf, application and player previews. Check focused control contrast ≥3:1 and text ≥4.5:1, touch and D-pad reachability, compact landscape, large fonts, reduced motion and high contrast.
6. Confirm imports made on the previous release. Publish only validated entries with inspected production previews. Use the existing PR and signed Android workflow.

The compiler is a repository build tool. Never run it on files received through the in-app design importer.
