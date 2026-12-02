# MotionARC v1.2 — Dual Entry and thumb-reach hardware

Owner feedback on APK 92118344: small touches overshoot, natural aiming to a particular spot is difficult, and the charge weapon exposes the re-press interaction weakness. Owner endorses Dual Entry direction and authorizes MotionARC-only sizing/spacing changes. No modifications to the locked Standard, GripARC or PivotARC Wii geometries. Sensitivity-only commit d67fa16e built successfully (APK 92124670); physical calibration not yet proven.

## Aim contract

Relative IR is velocity input, not absolute screen position (https://docs.libretro.com/library/dolphin/). Shaping the velocity helps fine aiming but cannot by itself remove the jump caused by touching a fixed-origin stick off center. New touch adapter must capture the initial contact's local position as a floating origin, send zero velocity at DOWN, calculate subsequent displacement relative to that origin, cap radially and apply the configurable response curve. Lift/cancel sends zero velocity; native relative IR owns cursor position. Do not integrate a second guest cursor. Both entry surfaces use exactly the same gain and response. A held stationary displaced finger still commands motion in velocity mode: validate whether users prefer this or a trackpad displacement mode. True displacement control requires proven core support (or a bounded, frame-aware adapter); do not claim it is provided by sensitivity alone. Verify settling near an aiming target, diagonal equality, no initial jumps, stopping without drift, edge recovery and fast turns. Existing 25/45/70/100 settings remain candidate values; add finer adjustment only after test evidence. Controller stick response remains independently calibrated.

## Dual Entry ownership

Aim Entry starts aim only. Action Entry starts configurable Wii A/B immediately on pointer down; sustained hold charges, subsequent drag tracks, lift releases; no dwell, re-press timer, drag-to-fire or auto-repeat. Initial entry determines ownership until actual pointer up/cancel, even when crossing hit regions. Another finger touching the other entry must not steal ownership or move the pointer. Use actual pointer identity/capture rather than inferring DOWN from repeated aggregate PadKit direction samples; inspect the dispatch path before wiring. Left stick stays independent. Native A/B, C/Z, D-pad, shake and utilities preserved. Pressed action owner shares the existing native gate with manual and physical actions. Release/neutralize on pause, menu, cancel, rotation, controller change, mode change and disconnect; reject stale contact. Distinguish source-held charge from a tap; no timed synthetic shots. Test with beam/charge and lock-on and secondary fire. Fire/action labels reflect selected native action. A/B remain independently accessible. Left movement plus a secondary button on the same thumb requires a separate intentional chord/entry or another finger; do not promise three independent held controls from two ordinary touch contacts.

## Authored geometry candidate

The old Standard portrait layout has an isolated 64dp IR stick beneath a four-button cluster, and left movement separated from C/Z. MotionARC needs a dedicated geometry rather than scaling that arrangement.

Portrait reference panel 336 x 312dp, 88dp movement, 76dp each aim/action entry, A/B 54dp, D-pad 64dp, remaining targets 48dp. Two equal right-thumb entries side by side, A/B directly above them. C/Z on the inner arc of the left thumb around movement; D-pad above movement; shake near outer lower corners; utility rail below. Landscape separate 108 x 280dp panels, movement 80dp, aim/action 76dp vertically stacked at same right-thumb reach, A/B above; left D-pad/C/Z and movement, shake below. Utilities on 300 x 48dp rail below glass. Use maximum uniform fit up to the existing 1.25 scale; no hit-region overlap or less than 48dp targets. Can reduce visual cap sizes, not hit target floor. No overlay across glass without explicit user approval. If insufficient room, use clearly labeled fallback or adjust the viewport allocation; never silently render MotionARC as working Dual Entry when it is not. Preserve original layout on disable. All native actions remain available even when a primary is duplicated by Action Entry.

## Delivery sequencing

1. Source-authored geometry and fit tests (this commit); validates full inventory, separate hit regions, fit and safe failure.
2. Implement pointer-ID-based Dual Entry router with floating local origin and source ownership; unit test down, drag, cross, hold, release, cancel and second contact.
3. Connect dedicated measured layout to MobileGameScreen and Controls preview in both orientations; no second PadKit owners; measured safe-area and viewport fit, actionable compact fallback.
4. Owner QA on Metroid: natural fine aim to spot, quick shot, sustained charge, track while charged, movement with right thumb action, left C/Z reach and native A/B. RE4 and Mario Galaxy check plus Standard restore. Confirm visual sizing and usability before locking geometry.
5. Consolidate exact signed APK, no further changes absent failing evidence.

This commit adds geometry and tests only, not runtime Dual Entry wiring. No native engine, renderer, dependency, save/profile changes.
