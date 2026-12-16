# CUSTOM-04 — Responsive Studio engineering handoff

Owner approved unified Studio, three editing levels, twelve Quick editions, fifteen Designer collections, advanced editing, per-player designs and multiple saved designs. Existing CARTY/banner assets retained. Use studio-spec.json as route/state/acceptance contract and screen-register.svg as wireframe reference, not runtime assets.

## Implementation
- Mount a single Studio with CS-01 through CS-10. Existing Settings, Profile, Shelf and game menu shortcuts must route into the same draft/persistence authority, not duplicate editors.
- Quick and Designer use shared catalogue IDs. Read CUSTOM-02 and both CUSTOM-03 manifests. Preserve existing identifiers (including light-004), existing default and original renderer geometry. No external franchise branding.
- Creator exposes only implemented roles, grouped by domain. Add explicit application roles to shared appearance resolution; Thunder yellow hardware must not force yellow menu backgrounds. Use production preview components with sample cartridge titles, no changes to actual shelf.
- Keep draft changes local until Apply. Separate player identity, applied appearance and saved design identity. Migrate old appearance data once; preserve accessibility, game IDs, shelf layout and saves. Scope saved designs and staged decals per player. Apply, Save As, Cancel and dirty-switch behavior must match spec. No silent cross-profile mutation.
- Reuse approved CARTY and banner assets, existing color picker, lighting, decoration, decal storage and high-contrast/reduced-motion behavior. No new runtime or large raster variant library.
- Responsive window-size classes, system/IME insets, 48dp touch targets, accessible labels, short-landscape layout and persistent apply/cancel actions. Use independent scroll regions where appropriate; no clipped controls.

## Acceptance
Use actual product rendering in portrait and landscape, Original and Thunder plus all other factory palettes, representative new materials, player switching, saved design create/duplicate/edit/apply/delete, cancel and process restart. Verify screen-reader/large-text navigation and contrast after compositing. Report measured APK growth and render overhead; distinguish CI evidence from physical gameplay. Preserve all unrelated console regression tests.

## Sources
- ../custom-02/factory-editions.json
- ../custom-03/collections.json
- ../custom-03b/collections.json
- Existing ShelfAppearance, NamedAppearance, ShelfStore, CartdeckCuratedDesigns, AppearanceSelector, CartdeckAppearanceResolver and approved profile identity work.

This is production design preparation, not implemented Compose screens. Next CUSTOM-05 consolidated Codex integration; do not create a parallel branch.

## Owner-approved additive CARTY expansion (CUSTOM-04B)
In CUSTOM-05, include CUSTOM-05B as part of the same implementation run. Read ../custom-04b/README.md, carty-expansion.json, carty-components.svg and carty-presets.svg. Extend CS-08 using all additive tokens and presets: 10 bodies, 12 expressions, 20 colourways, 20 accessory options, 24 decal options, 12 backgrounds, 24 illustrated icons, 16 JUNIOR presets and 15 Standard presets. Preserve existing approved art, legacy IDs and permissions. Implement native layers, tinting and fallback mapping, not a browser-based preview. Verify mixed old/new recipes and every new option; the expansion sheets are design sources, not physical-device evidence.
