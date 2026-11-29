# C07-C02 — Physical controller experience

Owner direction after build 91868861: open a menu, press a physical button, then choose what it will do. This is a product-level flow, not a control diagram restyle.

## Product flow
1. Open Controllers from Settings, cartridge configuration or the pause menu. Show selected device, player and mapping scope, and a prominent Map a button action.
2. Press and release one physical button. Capture a real matching down/up pair from the selected controller only; consume navigation while waiting; ignore repeats, other devices and reserved system keys. Cancel safely on Back, exit, disconnect or scope/device change.
3. Show the detected physical button and its current action. Choose a supported native console action by readable label, not Android integer code. Allow retry/cancel. Existing conflict review explicitly shows displaced inputs; no silent reassignment.
4. Review changed bindings, undo or discard, explicitly Save mappings in existing device/cartridge scope. Reopen and test. Keep calibration, device/port selection, menu shortcut and target-first/guided mapping available as secondary tools, not the default task.
5. Test real input and supported axis movement; no claim that continuous axes, macros, Hold/Turbo or arbitrary app actions can be remapped through the existing digital key-to-key persistence. Native hat capture limitations remain visible; Libretro hat input remains supported. Do not introduce a global dispatcher or alter emulator bridges.

## Implementation boundary
Shared PhysicalControllerMappingPanel and a shared menu-local capture session, wired into both Libretro GameMenuActivity and NativeControllerMappingSession (Settings, cartridge, Xbox/X360, PS2, Wii U, PS3 native hosts). Preserve existing player ports, defaults, profile history, legacy fallback, input tester, scope, pause and menu ownership. Preserve existing TV routes without claiming a new TV-native mapping screen.

## Acceptance
Source-first capture must require matching press/release from selected device and reject held/repeated/unmatched keys; menu/back, cancel and disconnect must not leak guest actions. Verify choice and conflict, no write before explicit Save, undo/discard, profile reopen, cartridge isolation, controller hotplug, both portrait and short landscape. Retain actual UI evidence and physical acceptance on a real pad. No merge or release authority.
