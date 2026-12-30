# TACO-04 portrait viewport register

Baseline 2bfa885c4, APK 94582500. The mounted safe area is measured after controller
occlusion and display insets. Portrait here means the physical orientation supplied by
AdaptiveControllers, even when the exposed rectangle is wider than it is tall.
Detached landscape, TV overscan and the touch control deck retain their existing solvers.

## Comparison

Synthetic safe area 1080 × 1440 px at density 3. Coordinates are relative to the safe origin.
The table describes the standard hardware opening. A floating card adds no reservation.
The previous native size includes Compose rounding to whole pixels.

| Case | Previous width × height at x,y | Current width × height at x,y |
|---|---|---|
| Dreamcast reference, 4:3 | 1044 × 783 at 18,24 | 1044 × 783 at 18,24 |
| ARMSX2 4:3 | 1042 × 782 at 19,18 | 1044 × 783 at 18,24 |
| Native 16:9 | 1042 × 586 at 19,18 | 1044 × 587 at 18,24 |
| PSP 30:17 | 1044 × 592 at 18,24 | 1044 × 592 at 18,24 |
| DS or 3DS flexible opening | 1044 × 1404 at 18,18 | 1062 × 1422 at 9,9 |

Previously the native fit inset the available rectangle by a pixel on each side and
placed it one trim width below the top. The native container also applied the bottom
system inset after the application had already excluded the physical clamp.
Libretro used a different top-aligned aperture. A 4:3 match under these conditions
explains only a small difference. The shipped wide patch match can select a 16:9 PS2
surface. Neither the patch match nor a surface measurement proves the shape of game pixels.
Compare aperture_px and wide_patch_requested / bundled_match in PS2 reports with the
Libretro aperture_px in launch evidence. Origins are relative to the native Compose root
or the Libretro view respectively. Compare captures at the same zoom, border, orientation
and companion mode. No trimming of guest black bars or resolution changes.

## Coverage

| Platforms in SystemID | Display contract | CARTLINK when eligible |
|---|---|---|
| Dreamcast, N64, GameCube, Wii, PSX, Play! PS2 | Standard 4:3 opening, core fits variable video including widescreen | Measured frame |
| NES, SNES, SMS, Genesis, Sega CD, Atari 2600/7800, PC Engine | Standard opening, core owns pixel aspect | Measured frame |
| GG, Lynx, NGP, NGC, WS, WSC, FBNeo, MAME2003Plus | Standard opening, variable and rotated guest output remains core-owned | Measured frame |
| GB, GBC, GBA, PSP | Existing 10:9 or compact 4:3, 3:2 and 30:17 openings | Measured frame |
| DS, 3DS | Flexible two-screen aperture. Core owns equal DS panels or unequal 400 × 240 and 320 × 240 3DS panels, swapping, hybrid and touch transforms | Portrait overlays do not shrink glass |
| ARMSX2 PS2, Xbox | Native 4:3 default, PS2 keeps wide match | Measured frame |
| Xbox 360, Vita | Native host aspect, existing Vita touch clearance retained | Measured frame |
| Wii U | Cemu supplies composed image aspect. TV or GamePad uses single fit. Presented mask 3 uses paired trim. Existing pointer transform retained | Pair uses portrait overlay |
| PS3 | Suspended host, shared layout only | No activation or gameplay claim |

The shared measurement runs on layout. Instrument logic, stored dock preferences, eligibility,
permissions, engines and controller mappings are unchanged. An explicitly docked portrait
companion on paired screens can cover content. Move, minimise or hide it for stylus access.
Only actual gameplay can establish the final visible image, touch accuracy and frame pacing.

## Device checks

1. Compare Crazy Taxi with its card below the image and Sonic in matched 4:3 mode. Check a second 4:3 core and PSP.
2. Switch between floating, docked, Mini, Micro, expanded and hidden. Inspect the frame above the clip.
3. On DS and 3DS tap the centre and all corners of the touch screen before and after swapping, with the card shown and hidden.
4. Switch Wii U TV, GamePad and both. Check the pointer after each switch.
5. Rotate while connected, return to portrait, then disconnect. Check for jumps, blocked input or visible stutter.
