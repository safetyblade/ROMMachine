# CARTDECK Commission 004 — D01 Asset Production Register

**Status:** Requirements baselined from the implemented D01 Compose screens and renderer.  
**Artwork status:** Final artwork pending. Production screens use the replaceable Kotlin Canvas fallback.
**Authority:** Jonathan Prestwich — Product Owner  
**Design owner:** Sienna Vale  
**Engineering:** Elliot Shaw / Codex
**Architecture:** Daniel Mercer

## 1. Production rules

1. Preserve the independently replaceable layer model. Never deliver a flattened whole-character image as the only source.
2. Keep the canonical renderer canvas square, normalised to a **100 × 100 viewBox**. Every layer uses the same canvas and origin.
3. For raster deliverables, supply **512 × 512 px RGBA PNG** with true alpha. Do not include checkerboards, baked shadows, text, borders or a canvas-sized opaque background.
4. Prefer clean, editable vector paths. Proposed Android destination is `lemuroid-app/src/main/res/drawable/` as individual VectorDrawable XML resources. Complex source vectors may be retained in `design-assets/cart_identity/source/`; do not add an SVG runtime dependency without Architecture approval.
5. Keep the eight CART identity colourways independent of the global application theme and all security/status colours. Use semantic shell/accent tokens; do not bake eight copies of each layer.
6. All foreground layers must align to the same 100 × 100 canvas. Preserve the coordinates below unless Sienna approves a deliberate redesign.
7. All artwork must remain recognisable at 40 dp (active player pill), 56 dp (icon picker), 64 dp (builder option), 72 dp (profile card), 80 dp (Quick Pick), 120 dp (removal review), 164 dp (portrait preview), and 176 dp (landscape builder / JUNIOR identity).
8. Artwork is visual identity only. No layer, icon, colour or preset may encode role, authentication, game permission or security status.

## 2. Layer stack and reusable asset requirements

Coordinates are in the current renderer's 100 × 100 local space. Centre is (50,50). Layer order is back-to-front.

| Stable asset ID | Asset / variants | Component category | Screen usage | Dimensions / ratio | Alpha, alignment and layer order | Colour / compatibility | Small-size requirement | Proposed destination | Production method |
|---|---|---|---|---|---|---|---|---|---|
| D01-CART-BG-01 | Circular backdrop; MIDNIGHT, AMETHYST, OCEAN, SUNSET | Background | Builder, profile cards, presets, JUNIOR entry, removal review | 100×100 vector; 1:1 | Circle centre (50,50), radius 48; behind every other layer; transparent outside circle | Four programmatic background tokens; no app-theme coupling | Distinct from shell at 40 dp | `res/drawable/cart_identity_bg_*.xml` or Compose renderer | Render programmatically; optional texture variants only if approved |
| D01-CART-BODY-01 | POCKET shell | Body | All CART previews and cards | 100×100; 1:1 | Polygon (26,18) (74,18) (74,80) (26,80); body layer | Shell token; no fixed palette | Silhouette must read at 40 dp | `res/drawable/cart_body_pocket.xml` | Draw as editable vector |
| D01-CART-BODY-02 | ARCADE shell | Body | Same | 100×100; 1:1 | Polygon (22,20) (78,20) (84,32) (79,81) (21,81) (16,32) | Shell token | Same | `res/drawable/cart_body_arcade.xml` | Draw as editable vector |
| D01-CART-BODY-03 | SHIELD shell | Body | Same | 100×100; 1:1 | Polygon (22,20) (78,20) (85,45) (73,77) (50,88) (27,77) (15,45) | Shell token | Same | `res/drawable/cart_body_shield.xml` | Draw as editable vector |
| D01-CART-BODY-04 | SPEED shell | Body | Same | 100×100; 1:1 | Polygon (30,18) (76,18) (86,35) (71,80) (20,80) (14,58) | Shell token | Same | `res/drawable/cart_body_speed.xml` | Draw as editable vector |
| D01-CART-BODY-05 | BUDDY shell | Body | Same | 100×100; 1:1 | Rounded rect x19 y17 w62 h65 r23 | Shell token | Same | `res/drawable/cart_body_buddy.xml` | Draw as editable vector |
| D01-CART-HW-01 | Side arm pair | Hardware / body detail | All CART previews | 100×100; 1:1 | Lines (25,48)→(14,64) and (75,48)→(86,64), current 7-unit stroke; behind body | Accent token | Keep visible at 40 dp | `res/drawable/cart_hardware_arms.xml` | Draw programmatically or vector |
| D01-CART-HW-02 | Leg / foot pair | Hardware / body detail | All CART previews | 100×100; 1:1 | Lines (36,76)→(36,87), (64,76)→(64,87), current 8-unit stroke; behind body | Fixed ink token | Keep feet distinct from shell at 40 dp | `res/drawable/cart_hardware_legs.xml` | Draw programmatically or vector |
| D01-CART-FACE-01 | Faceplate | Face | All CART previews | 100×100; 1:1 | Rounded rect x30 y30 w40 h29 r8; above shell, below eyes/mouth | Fixed ink token; separate from shell tint | Faceplate and expression must remain legible at 40 dp | `res/drawable/cart_faceplate.xml` | Draw as editable vector |
| D01-CART-EYE-01..07 | HAPPY, CALM, EXCITED, SLEEPY, BRAVE, CHEEKY, CURIOUS | Expression / eyes | Builder, presets, profile and JUNIOR previews | 100×100 each; 1:1 | Paired eye anchors centred at (41,42) and (59,42); independent layer above faceplate | Light/ink tokens; expression-specific geometry | Eye state must be distinguishable at 40 dp | `res/drawable/cart_eyes_*.xml` | Draw seven reusable vector variants |
| D01-CART-MOUTH-01..03 | Smile; neutral line; dot / surprised | Expression / mouth | Same | 100×100; 1:1 | Centre (50,52); smile arc in x45 y47 w10 h7; neutral line (46,52)→(54,52); dot radius 3 at (50,52) | Light token | Mouth must not merge into faceplate at 40 dp | `res/drawable/cart_mouth_*.xml` | Draw three reusable vector variants; map expressions in code |
| D01-CART-HW-03 | Cross / shell detail | Hardware detail | All CART previews | 100×100; 1:1 | Horizontal (32,65)→(42,65); vertical (37,60)→(37,70); above body | Fixed ink token | Remain a detail, not a focal feature | `res/drawable/cart_shell_cross.xml` | Draw programmatically or vector |
| D01-CART-HW-04 | Status lens / shell light | Hardware detail | All CART previews | 100×100; 1:1 | Circle centre (51,69), radius 2.5; above body | Light token | May simplify at 40 dp | `res/drawable/cart_shell_lens.xml` | Draw programmatically or vector |
| D01-CART-ACC-B01 | CAPE | Accessory / rear | Builder, presets, cards | 100×100; 1:1 | Rear polygon (28,38) (12,83) (88,83) (72,38); behind shell | Dedicated cape colour token, independent of shell | Must not cover feet or obscure body silhouette | `res/drawable/cart_accessory_cape.xml` | Draw as separate transparent vector |
| D01-CART-ACC-B02 | EXPLORER_PACK | Accessory / rear | Builder, presets, cards | 100×100; 1:1 | Rounded rect x13 y38 w74 h36 r9; behind shell | Accent token | Visible as side/rear protrusion at 40 dp | `res/drawable/cart_accessory_pack.xml` | Draw as separate transparent vector |
| D01-CART-ACC-F01 | HEADPHONES | Accessory / front | Builder, presets, cards | 100×100; 1:1 | Arc bounds x19 y8 w62 h52; ear cups x14 y33 w12 h20 and x74 y33 w12 h20; above face/body | Accent and light tokens | Cups must remain separate at 40 dp | `res/drawable/cart_accessory_headphones.xml` | Draw as separate vector |
| D01-CART-ACC-F02 | ANTENNA | Accessory / front | Builder, presets, cards | 100×100; 1:1 | Stem (64,20)→(70,8); tip centre (71,7), radius 4 | Light stem; gold tip | Tip must not crop at 40 dp | `res/drawable/cart_accessory_antenna.xml` | Draw as separate vector |
| D01-CART-ACC-F03 | RIBBON | Accessory / front | Builder, presets, cards | 100×100; 1:1 | Polygon anchored at (55,10), width 20, height 13 | Ribbon pink token; optional approved recolours | Readable at 40 dp | `res/drawable/cart_accessory_ribbon.xml` | Draw as separate vector |
| D01-CART-ACC-F04 | WHEELS | Accessory / front | Builder, presets, cards | 100×100; 1:1 | Two wheels centred at (33,82) and (67,82), outer radius 9, inner radius 3 | Ink/light tokens | Wheels must not merge with legs | `res/drawable/cart_accessory_wheels.xml` | Draw as separate vector |
| D01-CART-SYM-01..14 | STAR, ROCKET, DINO, WAVE/WHALE, MOON, HEART, LIGHTNING, TREASURE, PAW, RAINBOW, TURTLE, CAT, CLOUD, PUZZLE (WAVE/WHALE share one glyph family) | Shared decal / icon symbols | Builder decals, Icon Selection, Quick Pick where appropriate | 100×100 master; glyph bounds use current centre/radius anchors; 1:1 | Each symbol has transparent outside its path; decal anchor (65,69), radius 8; standalone icon centre (50,50), radius 36% of minimum dimension | Recolourable symbol token; Rainbow keeps its approved multi-band colours | Standalone symbol must read at 56 dp; decal can simplify at 40 dp | `res/drawable/cart_symbol_*.xml` | Draw 14 reusable symbol families; reuse across decal and icon systems |
| D01-CART-ICON-01..12 | DINO, ROCKET, STAR, WHALE, TURTLE, CAT, PAW, RAINBOW, MOON, TREASURE, CLOUD, PUZZLE | Standalone illustrated icon | Icon Selection, profile icon mode, JUNIOR identity | 100×100; 1:1 | Circular badge centre (50,50), radius 48; glyph centre (50,50), radius 36%; badge and glyph separate | Badge ink token; glyph uses profile shell colour, except Rainbow | Recognisable at 56 dp; do not use generic utility glyphs | `res/drawable/cart_icon_*.xml` | Compose from shared symbol family plus badge; no duplicated art |
| D01-CART-PALETTE-01..08 | GILDED, AMETHYST, OCEAN, BERRY, SKY, EMBER, DINO, MOON | Colourway tokens | Profile Colour, builder, all avatar surfaces | Token set; no image ratio | Applied to shell/accent masks; never baked into each asset | Exactly the eight current shell/accent pairs in `MiniatureCartIdentity.kt`; additional palettes require design approval | Contrast checked on all four backgrounds | `res/values/cart_identity_colors.xml` | Recolour programmatically |
| D01-CART-BG-TOKEN-01..04 | MIDNIGHT, AMETHYST, OCEAN, SUNSET | Background tokens | Builder, presets, profile cards | Token set; no image ratio | Fill the circular backdrop; transparent outside | Four current renderer background colours | Must contrast with all eight shell palettes | `res/values/cart_identity_colors.xml` | Render programmatically |
| D01-CART-PRESET-JR-01..08 | Dino, Rocket, Ocean, Star, Treasure, Jungle, Moon, Rainbow | JUNIOR preset recipes | Quick Pick, JUNIOR setup, profile cards | Recipe only; preview 80 dp square | Reuse body, expression, palette, accessory, decal, background layers | Preserve exact recipe mappings in `JuniorCartPreset`; do not create one flattened image per preset | Preset title plus silhouette legible at 80 dp | `MiniatureCartIdentity.kt` | Compose from shared layers; no unique artwork |
| D01-CART-PRESET-ST-01..02 | Gilded, Retro Arcade | Standard preset recipes | Quick Pick | Recipe only; preview 80 dp square | Reuse shared layers | Preserve exact `StandardCartPreset` mappings | Legible at 80 dp | `MiniatureCartIdentity.kt` | Compose from shared layers; no unique artwork |

## 3. Preset-to-layer reuse

| Preset | Body | Expression | Colourway | Accessory | Decal | Background | Unique artwork required |
|---|---|---|---|---|---|---|---|
| Dino CART | BUDDY | HAPPY | DINO | ANTENNA | DINO | OCEAN | None |
| Rocket CART | SPEED | EXCITED | SKY | ANTENNA | ROCKET | AMETHYST | None |
| Ocean CART | POCKET | CURIOUS | OCEAN | NONE | WAVE | OCEAN | None |
| Star CART | BUDDY | EXCITED | GILDED | RIBBON | STAR | SUNSET | None |
| Treasure CART | SHIELD | BRAVE | EMBER | EXPLORER_PACK | TREASURE | SUNSET | None |
| Jungle CART | BUDDY | CHEEKY | DINO | EXPLORER_PACK | PAW | OCEAN | None |
| Moon CART | ARCADE | SLEEPY | MOON | HEADPHONES | MOON | AMETHYST | None |
| Rainbow CART | POCKET | HAPPY | BERRY | RIBBON | RAINBOW | SUNSET | None |
| Gilded | SHIELD | BRAVE | GILDED | HEADPHONES | STAR | MIDNIGHT | None |
| Retro Arcade | ARCADE | CALM | AMETHYST | ANTENNA | LIGHTNING | AMETHYST | None |

## 4. Screen-to-asset sizing and use

| D01 screen | Required identity content | Render size / ratio |
|---|---|---|
| 01 Who's Playing? | Miniature CART avatar per player | 72 dp square |
| 02 My Profile | Active player pill and profile identity | 40 dp / 72 dp square |
| 03 Edit Name | Current identity preview | 164 dp square |
| 04 Add Player | No character artwork required before identity selection | — |
| 05 Choose Identity | Current identity preview | 164 dp square |
| 06 Quick Pick | Eight JUNIOR / two Standard preset cards plus preview | 80 dp / 164 dp square |
| 07 Build Your CART | Live layered preview and option thumbnails | 164 dp portrait; 176 dp landscape; 64 dp option tiles |
| 08 Icon Selection | Twelve standalone icons plus preview | 56 dp / 164 dp square |
| 09 Profile Colour | Live preview and colourway options | 164 dp / 64 dp square |
| 10 Manage Profiles | Per-profile avatar | 72 dp square |
| 11 JUNIOR Identity Entry | Enlarged read-only companion identity | 176 dp square |
| 12 Manager Authentication | No character asset; retain existing secure credential surface | — |
| 13 JUNIOR Profile Setup | Identity preview | 164 dp square |
| 14 Profile Removal Review | Identity under review | 120 dp square |
| 15 Final Confirmation | Identity under review | 120 dp square |
| 16 Operation Receipt | Identity and role context | 72 dp square |

All dimensions are logical dp at runtime. Raster source assets remain 512 × 512 px; vector sources use a 100 × 100 viewBox.

## 5. Explicit exclusions

- No unique illustration for each of the ten preset recipes.
- No duplicated art for a symbol shared between decals and standalone icons.
- No baked profile colour variants.
- No character art on the Manager authentication screen.
- No changes to global app theme, security/status colours, JUNIOR permissions or SafeSave.
- No new artwork or destructive profile-removal behaviour is authorised by this register.

## 6. Production and acceptance gates

1. Sienna approves the visual language and each base layer family.
2. Produce body, expression, accessory and symbol layers as separate editable assets.
3. Validate exact alignment against the current 100 × 100 renderer anchors.
4. Test every layer combination and all eight colourways on the four backgrounds.
5. Check legibility at 40, 56, 64, 72, 80, 120, 164 and 176 dp.
6. Confirm true alpha and absence of baked shadows/backgrounds.
7. Replace provisional Canvas paths through the existing renderer adapter; do not change profile identity encoding, registry persistence, IDs or session authority.
8. Re-run PRODUCT_SCREEN_TEST, profile lifecycle tests and the full APK gate. Capture the final 16-screen application pack.
9. Final artwork remains pending until Sienna's approval and Jonathan's owner acceptance.

## 7. Source basis

This register is derived from the D01 screen implementation and current renderer, not speculative character concepts:

- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/MiniatureCartIdentity.kt`
- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/MiniatureCartAvatar.kt`
- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/MiniatureCartComponents.kt`
- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/CartIdentityJourney.kt`
- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/JuniorPlayroomScreen.kt`
- `lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/profile/ProfileRemovalReview.kt`
- `lemuroid-app/src/test/java/com/swordfish/lemuroid/app/mobile/feature/main/ProfilesJuniorCommissionVerificationTest.kt`

**Register status:** Requirements complete for engineering handover; design approval and final artwork production outstanding.

## 8. Integrated fallback and outstanding source assets

The D01 branch contains the registered catalogue and no approved external D01 artwork. The drawable and editable-source paths above remain proposed destinations.

| Registered IDs | Integrated source | Outstanding approved assets |
|---|---|---|
| BG, BODY, HW, FACE, EYE, MOUTH and ACC families | `MiniatureCartAvatar.kt` draws aligned layers on the registered 100 × 100 canvas. The fallback adds a palette-derived shell finish, a rim on the backdrop and a faceplate bevel. | Editable body, face, expression, hardware and accessory layers |
| SYM and ICON families | `MiniatureCartAvatar.kt` shares symbol paths between decals and standalone badges. `CartIdentityJourney.kt` selects the saved icon or layered CART at the point of display. | Approved transparent symbols and badge treatment |
| PALETTE, BG-TOKEN and PRESET families | `MiniatureCartIdentity.kt` supplies recipe and colourway tokens. Backdrop tokens are drawn by `MiniatureCartAvatar.kt`. | Sienna’s contrast, alignment and small-size sign-off |

All ten Quick Picks remain recipes over shared layers. Foreground geometry and attachment positions retain the registered coordinate system. Final artwork replacement and approval remain open.
