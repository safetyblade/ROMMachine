# CUSTOM-07 — In-app appearance review
Date: 27 December 2026 · design room · recommended reasoning Medium for renderer investigation and implementation, Instant for routine art review.
Baseline: active engineering/performance-continuous branch, source commit 980889b817f8413aa7f5dfcba1153c0b47bda63e, PR #502. Owner approval: Three Kingdoms, 20 Console Heritage directions, Retro Night as quality benchmark. Owner correction: media forms are My CARTY character bodies, never game cartridge geometry.

## Evidence and limits
- Reviewed 10 unique recent owner screenshots (nine application screens including landscape Shelf, GEM, CARTLINK, Vault, archive import, Jak 3 handheld, Graphics and game menu; one acceptance-list screenshot). Actual app evidence of the selected theme: #281536 deep violet and #21334F navy dominant on Shelf; #15909B teal and #D84A88 pink dominant on handheld. These closely match c06-roxy-retro-lounge source palette #271436/#22334F/#158F9A/#D94A88, with WebP variation. Owner calls the reference Retro Night; exact selection label is not visible in screenshots. Protect the actual applied appearance, do not rename it or assume an alias.
- Reviewed all 34 CUSTOM-06 original theme source masters, source preview boards, recipe tokens and character board. Prior 15 designer collections are preserved by activation-inventory.json; do not infer a device visual verdict for unscreened versions. Review is static/source + existing on-device screenshots, not a new APK execution or exhaustive per-collection physical acceptance.
- Actual branch code: CustomisationStudio.kt (coordinated preview, catalogue, profile/banner and CARTY builder), CartdeckCuratedDesigns.kt (apply), CartdeckSurfaceDesign.kt (drawCartdeckSurfaceDesign), Studio06.kt, Carty06.kt and MiniatureCartIdentity.kt. Activation inventory retains 15 existing designer IDs plus 34 added, 12 factory IDs. Do not alter existing IDs or regenerate runtime here.

## Benchmark — protect Retro Night
Why the visible reference is strong: high saturation contrast between pink shell and cyan secondary, dark purple/navy application and shelf surfaces, warm highlight hierarchy, coherent panel division, visible fine texture with restrained decoration. Selection feels like a consistent product skin, not one-colour tint. Keep current palette and render unchanged as control. Use screenshots to compare shelf, handheld input, CARTY and UI against the same visual quality, not the same colours.

## Source-confirmed improvement opportunities
| Priority | Area/evidence | Improvement |
|---|---|---|
| P1 | Native material fidelity: activate.py turns authored finish stops into one 0.38f alpha; CartdeckSurfaceDesign.kt approved vector patterns and stamps use base alpha 0.16f and 0.55f respectively. Source masters have different material and pattern opacity/angle values, but these renderer choices narrow variation. | Verify actual composition before changing: support theme-authored per-surface pattern/stamp strength, scale, placement and finish stop alpha where renderer permits, with safe fallback. Gloss, brushed metal, parchment, lacquer and translucent resin must visibly differ at normal size. No changes to CART geometry. |
| P1 | Collection discovery: CustomisationStudio.kt StudioDesignerCollectionsContent puts two 98dp previews side by side in each tile; 49 minimum current designs and approved additions make tiles tiny, scrolling heavy, and theme artwork absent until details (scene is 104dp). Width calculations are based on outer width even with two panes; grid text has variable 1–2-line height. | One strong full-width hero tile: actual collection chassis/material detail as focal image, name and category, selection state; equal aspect/height, tidy title and a single selection action. Filter and search remain; use lazy collection grid, available pane width, and full portrait/landscape preview on inspect. Do not show mismatched heights. |
| P1 | Banner treatment: actual Shelf screenshot shows uneven typographic treatment of sections; PlayerBannerCard draws full-bleed artwork with readableColor calculated against gradient stops, not real image pixels. Tiny 46dp artwork in catalogue cards. | Single baseline typography and consistent safe zones; full preview at actual banner ratio; scrim/contrast based on real background. Optional curated banner typography later, not different arbitrary font sizes. Maintain independent banner selection and accessibility, default typography unchanged for current users. |
| P1 | Theme composition: CartdeckCuratedDesigns.apply writes colour maps, patterns, stamps, finishes and cartridge style; new c06 lighting preserves previous lighting (intentional opt-in); no explicit application of recommendedCartyId, profileBannerId or shelfBannerId. That's appropriate for existing personal choices, but the product doesn't clearly expose the matched pieces in one place. | Add a coordinated preview including recommended CARTY and matching profile/section banners, "Use collection look" and optional individual select buttons that never silently overwrite current CARTY or banners. Explicitly distinguish optional lighting and preserve saved custom builds. |
| P1 | Actual handheld screenshot: the pink upper region and cyan action region work; fine horizontal texture is visible. Some themes may have graphics obscured by title/screen and touch controls. | Keep standard chassis, screen, button geometry; tune material on visible regions, use deliberate engraving locations, avoid overlays behind labels and gameplay, and test portrait/landscape/GripARC. |
| P2 | Custom06 has 22 new standard character presets using 9 body silhouettes (6 Field Cart and 4 Speed Cab); sport and racing characters especially look related. | Preserve modular design, add optional distinctive body accents / accessories; twelve corrected Media Heritage C07 bodies add silhouette variety without modifying CART. In preset browser display the rendered character, personality and name equally, with responsive grid. |
| P2 | Native generator compiles unique scene art, but 34 scene previews frequently share a right-side emblem, thin outline, gradient, and simple geometric setting. | Preserve specific gaming identity and give each family a unique composition, background depth, hero motif and purposeful shell texture. Use original art and licensed/self-generated motifs only; no game logos, console trade dress, or franchise characters. |
| P2 | Heritage filtering uses design.heritage and Classic hard-coded IDs; new generated CartdeckCuratedDesign presently does not pass heritage category. | Mark approved console heritage correctly, distinct from generic game-culture designs; retain searchable titles/genres and stable IDs. Use existing 12 Quick editions unchanged. |
| P2 | Runtime colour legibility: checked 34 source recipes onBackground/background, onSurface/surface, onPrimary/primary, onChassis/chassis, onButton/button, titleText/labelField; all static pairs >=4.5:1. Lowest chassis text ~4.55:1 (Mecha Hangar and Aerial Ace). | No blanket palette rewrites. Check rendered text and icon contrast over material, selected/focus/disabled states, image banners and high contrast. Use resolved display roles not raw nominal pairs for validation. Add exact device evidence. |

## Design triage: all 34 new collection sources
The following is a first-pass visual-art direction review, not an assertion each theme was seen on physical hardware. Use Retro Night as control; save before/after evidence. No legacy preset replacement or removal.
| Collection | Review direction | Priority |
|---|---|---|
| Roxy Retro Lounge (matched Retro Night screenshot palette) | Benchmark; preserve visible pink/cyan/navy and material placement. | KEEP |
| Ascension | Keep orange dominant; add energy contours, heat-haze / training-panel accents and deliberate dark cobalt secondary; no franchise icon. | P1 |
| Phantom Spirit | Make spectral resin translucent-looking with spectral wisps and depth instead of flat violet; keep ghost motif original. | P1 |
| Ring General | Embossed leather belt panel, brass edge stitching and arena lights, not generic brown. | P1 |
| Final Round | Punchy arcade fight-panel/impact gradients, steel texture and spotlight, avoid tiny generic star. | P1 |
| Remix Lab | Workbench layers, patch circuitry and component cards, purposeful mixed palette. | P2 |
| Kart Workshop | Pit panel seams, numbered-free racing stripe and checkered track detail; contrast with Rally and Fare Rush. | P1 |
| Fare Rush | Bright taxi enamel, rubber grip and urban fare/meter visual rhythm; clear yellow-forward identity. | P1 |
| Street Five | Street court markings, concrete texture, mesh/urban dusk; avoid generic dark green. | P2 |
| Beach League | Sand and sunlit cyan sea, beach net and warm edge accents; stronger differentiation from indoor sports. | P1 |
| Buzzer Beater | Pebbled basketball material, court-line treatment, arena light; warmer floor and ball texture. | P2 |
| Impact Yard | Scuffed steel, riveted panels and impact marks, readable and non-busy. | P2 |
| Pocket Expedition | Portable shell wear and exploration map graphic, stronger than plain blue gradient. | P2 |
| Creature Sanctuary | Botanical layer depth, leaf pattern and natural habitat accents. | P2 |
| Evolution Lab | Mineral acrylic with crystalline layers, laboratory specimen geometry (original). | P2 |
| Night Recon | Matte hardware with tactical contour lines and subdued instrument accents; no excessively dark labels. | P2 |
| Deep Signal | Subsea pressure glass/sonar glow, marine layers and curved instrumentation. | P1 |
| Orbit Navigator | Orbital diffraction, starfield depth, ring trajectories and tinted metal. | P2 |
| Mecha Hangar | Structural panel lines, brushed metal, caution-neutral highlights; ensure chassis text contrast. | P1 |
| Relic Archive | Bronze patina, engraved stone, stepped archaeological framing. | P2 |
| Dungeon Rest | Warm lantern glow, aged parchment and iron arches; stronger narrative setting. | P1 |
| Rhythm District | Speaker grille + equaliser / club light; distinct from Retro Lounge and static glow optional. | P1 |
| Pixel Museum | Deliberate pixel artwork and molded ABS texture; no duplicate generic city outlines. | P2 |
| Aerial Ace | Brushed alloy, wing geometry and horizon gradients; ensure small label contrast. | P2 |
| Survivor Academy | Gym lighting, ring/dojo line motif and satin sports jacket stitch details; differentiate from Ring General. | P1 |
| Oval Legends | Oval grass mowing stripes, goal posts, club pinstripe & stadium mood. | P2 |
| Last Over | Willow grain, crease/stump shadows, cricket ground atmosphere. | P2 |
| Counter Attack | Indoor resin court, arc lines and net geometry; distinct from Street Five. | P2 |
| Baseline Rival | Tennis court acrylic grain, net, baseline and racquet detail. | P2 |
| City Sandbox | Layered urban street signage, road grid and skyline perspective. | P1 |
| Rally Roadbook | Weather-resistant tape, topographic waypoint lines, gravel/dust texture and unique race palette. | P2 |
| Duel Archive | Foil card corner sheen, layered cards and paper texture; no copied trading card template. | P2 |
| Arcade Strafe | Cabinet laminate, pixel action geometry, angled neon accent; distinguish from Rhythm District. | P2 |
| Boss Rush | Original boss-rune motifs, armour facets and dark encounter lighting; maintain readable controls. | P1 |

## Before engineering integration
1. Owner-approved additions: Three Kingdoms manifest/art, 12 CARTY-only Media Heritage bodies + 12 Standard preset recipes; 20 Console Heritage concepts awaiting original production artwork; 12 Quick editions unaltered. Do not present concepts as completed assets.
2. Design decisions to validate: material examples, hero card layout, section banner typography and CARTY preview. Create representative before/after assets for the P1 themes, check in real rendering and carry forward the standard. Do not replace Retro Night benchmark.
3. Keep currently approved game cartridge shell/shape, cover artwork behavior, touch targets, game routes and saved appearance schema stable. No media-form migration, no CART shell variants, no per-game media shape settings.
4. Integrate via deterministic generator/activation inventory with stable legacy IDs. Ensure each authored component is individually selectable, export/import remains backwards compatible, profile-specific permissions apply, reduced motion and high contrast retain behavior.
5. Acceptance: screenshots per representative portrait/landscape/large type, benchmark unchanged; at minimum comparison of every new and updated theme's actual Shelf, handheld, application, CARTY and banner views, with 12 new media CARTY bodies rendering both small and large, all expressions/colourways compatible, and all 20 Heritage designs categorised and discoverable when produced. Physical device acceptance remains owner-run.
6. Dependencies and blocker: runtime work is ongoing on PR #502. Source review does not establish completed native activation; preserve current activation counts and prior engineering work. Escalate only confirmed clipping, unreadable renders, generator incompatibility, regression of saved identity or unsafe launch/shelf impact. No separate release gate beyond owner decision.
