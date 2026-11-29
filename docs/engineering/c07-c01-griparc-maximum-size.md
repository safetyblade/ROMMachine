# C07-C01 — GripARC maximum-size design

Owner acceptance: APK 91868861, baseline 274677bc. Hardware finish, GBA and DS passed. GameCube, PS2, Xbox, Xbox 360, SNES / Mega Drive, PS1, PSP and Arcade were partial because the controls, particularly the directional controls, were too small.

## Design

- Preserve the approved chassis, colours, measured aperture, input IDs, authored seat centres and four programmable seats. Do not change Standard or PivotARC.
- Allocate free space to D-pad and analogue targets first, then face targets. Grow around the existing centres; never shrink a target, steal a programmable seat, cross its containing hardware zone, cover the aperture, or overlap a neighbour. Keep at least 1dp additional clearance for grown targets.
- Expand the physical D-pad artwork to within 4dp of its target envelope. Enlarge analogue wells, and eliminate the tiny moving-cap treatment: use a 72% well-diameter cap box, with a reduced internal artwork inset. The GameCube C-stick remains recognisably smaller.
- Expand face caps together by existing size family so the face diamond stays consistent; preserve the GameCube A-button hierarchy. The existing button material and press-state painter remain in use.
- Retain shoulders, utilities, programmable controls, controller identity and mapping. Do not change GBA or DS; leave other unreported sizing families unchanged. Shared DualShock and GameCube profiles necessarily include PS3 and Wii GameCube mode.
- The sizing pass is monotonic and bounded by measured geometry; where a seat cannot grow, enlarge the visible art within the existing hit envelope. No viewport shrink or hidden compact fallback is introduced. Dense arrangements may still need a separate owner-approved reflow after physical testing.

## Verification

Compare baseline and revised placement across the existing portrait/landscape fixtures, including PSP primary-mode swap, both Mega Drive modes and all arcade modes. Verify complete input inventories, unchanged centres, dock and aperture, containment, non-overlap, non-decreasing visual/target sizes, larger thumb cap, preserved GameCube A hierarchy, exact GBA/DS baseline equality. Retain the existing native-graphics renderer screenshots and live-theme/layout regression. Handset acceptance must assess actual artwork and directional reach, including full stick deflection; solver tests are not physical proof.

No native engine, save, library, ticketing or unrelated C07-C changes. No merge or release authority.
