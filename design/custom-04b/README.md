# CUSTOM-04B — CARTY character expansion

Owner direction: extend the existing miniature CARTY identity with gaming lore and pop-culture archetypes. No replacement of Commission 004 approved art or franchise marks. This additive package supplies 56 editable SVG component masters, 12 palette recipes, 8 new JUNIOR and 13 new Standard presets. Totals: {"body":10,"expression":12,"colourway":20,"accessory":20,"decal":24,"background":12,"icon":24,"junior":16,"standard":15}.

## Sources
- carty-expansion.json: stable enum-safe additive tokens, layer references and curated recipes. Existing tokens are listed for validation, not redefinition.
- carty-components.svg: original reusable symbol masters and inspection sheet; 100-unit character coordinates and 24-unit decal/icon coordinates. The literal template colours #B7A2DC (shell), #6D568E (accent), #252138 (ink), #E7FFE9 (light) are semantic tint roles. Convert paths to cached native vectors/Canvas; do not use SVG browser rendering at runtime. Keep layer planes. Clip backdrops to the avatar disc. Use existing approved layers for existing tokens; do not substitute specimen art for legacy runtime assets.
- carty-presets.svg: composed design preview sheet; legacy component approximations are for review only. Actual Android rendering still requires visual acceptance.

## Creative direction
Fantasy questing (Kingdom/Relic), crystal RPGs (Eternity), creature-collecting energy (Thunder), mecha (Sentinel), space opera (Orbital), arcade racing (Velocity), rhythm and retro hardware. All motifs and characters are original CART silhouettes and genre homages. No imported game art, trademark badges, franchise names, copied sprites or mascot anatomy. Electric yellow #FFDA24 is the Thunder shell. Personal identity remains independent from the selected application design.

## Integration contract — CUSTOM-05B
Extend MiniatureCartIdentity enums and both approved-art and Canvas fallback renderers; preserve stable cart-v1 names, existing profile IDs, current saved recipes, Manager protection and JUNIOR gates. Add missing exhaustive when branches and resource mappings, test each new token in isolation and each new preset. Do not expose broken tiles if layers are absent. Keep 100x100 canvas, face x30..70/y30..59, decal anchor (65,69), accessory rear/front plane. Body masters are complete body layers including limbs/bezel/buttons; avoid duplicate drawing. Palette tint applies to new and existing art. New symbol icons reuse original shapes; scale separately for child icon tiles. No external requests, large bitmap variants or runtime browser. Keep the JUNIOR quick-pick visual-first; add search/grouping or adaptive grids for expanded options. Preview should be nonpersistent until saved. Test mixed legacy/new combinations, profile pill 40dp, picker 64dp, full builder 176dp, contrast, no clipping, process restart, randomise, and protected identity. Check real rendering on both orientations and report measured size. Do not claim design-source previews as Android or physical device evidence.

Count reconciliation: shoulder satchel omitted as duplicating Explorer Pack; Bolt Crest omitted as duplicating Lightning. Relic Explorer replaces the proposed Treasure+ label. Existing counts retained, no legacy replacement. This package is design source only; no Android integration.

## Production catalogue

The component lists in bodies.json, expressions.json, colourways.json, accessories.json, decals.json, backgrounds.json and illustrated-icons.json include both original and new stable IDs. The six matching vector directories contain the 56 extracted SVG masters. Each source path is relative to this directory. The approved-legacy marker means use the existing Android layer. The preset-catalogue.json file includes all 31 recipes. Resolve each field by name within its category. Icon suggestions remain independent from character layers.

Use carty-components.svg and carty-presets.svg for visual review. The canonical layer metadata and palette roles remain in carty-expansion.json. Thunder uses #FFDA24. The family coverage includes Kingdom, Relic, Crystal, Sentinel, Forge, Arcana, Wildbound, Pearl, Ember, Glacier, Eternity, Retro Arcade, Racer, Fighter, Sci-fi Explorer, Treasure Adventure and Circuit / Neon Tech through combinations of bodies, colours, symbols and accessories.
