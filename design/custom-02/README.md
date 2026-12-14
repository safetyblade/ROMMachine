# CUSTOM-02 — Factory edition engineering handoff

Owner decision: twelve editions approved; existing Original, Pink, Green and Light retained. Eight new editions approved for production. Designer collection names retained, with original game-world inspiration.

## Controlling deliverables
- factory-editions.json — eight new coordinated colour masters, plus four existing factory references.
- factory-edition-masters.svg — editable visual reference, not production cartridge artwork.

## Integration requirements
Use the existing ShelfAppearance, NamedAppearance, CartdeckCuratedDesigns, CartdeckAppearanceResolver, ShelfMaterials and ShelfStore. Preserve original geometry, existing resource artwork and stable factory identifiers. Preserve Light's light-004 ID. Do not modify the existing default appearance implicitly. Introduce the eight factory IDs as stable IDs and ensure choosing or restoring one does not silently fall back to Original. Keep player ID separate from named appearance ID.

The hardware and shelf keys in the manifest correspond to existing roles. The application keys are proposed explicit theme roles and need mapping into the shared appearance authority being delivered by POLISH-FINAL-01. Do not create a second competing theme provider. In particular Thunder uses #FFDA24 hardware with dark application background #211E16. A global theme inferred only from the chassis will not meet this design.

Use actual existing cartridge and handheld rendering for previews. Do not ship the reference SVG as a substitute for actual geometry. Preserve the approved original/pink/green/light palette data. Retain existing Signature, Stealth / Acid, Arcana / Gilded and Wildbound / Forge collections. Lighting defaults off for new factory editions. Accessibility options take precedence over decorative styling.

## Lore direction for CUSTOM-03
- Thunder / Circuit: creature-collecting adventures and electric elemental powers; branching energy traces and charcoal carbon inlays.
- Tidal / Pearl: maritime adventures and submerged kingdoms; flowing current lines, sonar rings and pearlescent finish.
- Ember / Carbon: underground racing, industrial combat and volcanic worlds; heat-channel geometry and carbon weave.
- Glacier / Chrome: futuristic racing and frozen sci-fi worlds; angular ice facets, speed lines and polished metal.
- Retro / 1989: early cartridge-era handheld games; restrained grid, vintage plastic and retro display geometry.
All artwork original; no franchise characters, game logos, copied sprites or proprietary marks.

## Verification
Manifest includes five selected static contrast pairs per new edition; all meet 4.5:1. This is not full accessibility certification. Require actual application, shelf and handheld previews, readable disabled and focus states, high contrast, reduced motion, portrait/landscape, apply/cancel, profile switching and persistence. Check that gameplay hosts consume the same resolved appearance and that factory changes never alter cartridge order or game progress.

## Delivery boundary
CUSTOM-02 design sources are prepared for engineering. No Android integration or device test is represented by this package. CUSTOM-03 material/pattern source production and CUSTOM-04 studio integration are separate work packages. Continue on the existing engineering/cartdeck-unified branch; no parallel product build.
