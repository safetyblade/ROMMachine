# CUSTOM-03 — Designer collection source assets

Five owner-approved collections: Thunder / Circuit, Tidal / Pearl, Ember / Carbon, Glacier / Chrome, Retro / 1989. Original gaming-world motifs, no franchise artwork. Retain the existing four Designer collections and Light identity. 

- collections.json: complete coordinated role tokens, stable proposed IDs, material gradients, tint and opacity rules, static contrast receipts.
- patterns/: five 64-unit repeatable vector tile sources (white monochrome tint masks).
- engravings/: five 64-unit vector engraving sources (white monochrome tint masks).
- designer-masters.svg: editable specimen sheet, not actual Android render or replacement cartridge geometry.

Integration: map hardware/shelf roles onto existing ShelfAppearance, ShelfMaterials and CartdeckAppearanceResolver; map application roles into the shared POLISH appearance authority. Reuse actual cartridge and handheld geometry. Convert SVG paths to Compose/Android compatible vector primitives or cache a bounded tile once; do not use a WebView or per-frame rasterisation for decorative effects. Apply finish gradients as static layers, clip to existing surfaces; never place decoration on labels, game pixels or touch input regions. Preserve high contrast and reduced motion. Lighting off by default. No external image requests or runtime SVG dependency. Store stable design and pattern IDs; preserve all existing IDs, designs and saved profiles. The material recipes are engineering inputs, not already implemented effects.

Acceptance: visually compare actual Shelf, handheld and menus in portrait and landscape; test application palette, focus and disabled states, per-profile persistence, cancellation and gameplay performance. The five selected contrast pairs per collection pass 4.5:1; this is not complete accessibility or device certification. Verify pattern repetition and actual renderer clipping before release. Next CUSTOM-04 responsive Studio screen and interaction pack.
