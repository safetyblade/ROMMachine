# Controller translation and acceptance

The PSP editor previously built the action list from key and press codes. A stick is a motion
channel and had no key code. Normalised directions therefore reached the PSP D-pad by default.
LibretroDroid input.cpp handles digital and analogue directions separately. PPSSPP libretro.cpp
polls left analogue X/Y independently. Detection alone says nothing about guest movement.

Open the game's controller mapping, confirm **This cartridge**, choose **Use D-pad as left stick**
and **Save mappings**. Restore D-pad directions to change just those four assignments. Reset the
cartridge override to inherit console or device defaults again. The shortcut is an explicit choice
because games on the same console need different controls. It replaces the four direction assignments
in the draft and leaves other buttons intact. Full digital travel cannot reproduce partial stick travel.

## Coverage by SystemID and active controller

Verification here is at the software boundary. All physical guest results remain open.
The selected controller layout determines the action inventory, even on the same console.

| Systems | Delivery and limitations | Evidence |
|---|---|---|
| PSP | RetroPad buttons, D-pad and left stick only | Cardinal, diagonal, neutral and simultaneous input tested at translator output. Core polling inspected |
| NES, SNES, GB, GBC, GBA, NDS | Digital controls. DS stylus stays separate | Shared digital translation tested, guest checks pending |
| SMS, GG, Genesis, Sega CD, PC Engine, Lynx, Atari 2600/7800, NGP/NGC, WS/WSC, FBNeo, MAME2003Plus | Layout-specific digital buttons, no new pointer, paddle or cabinet devices | Shared path implemented, guest checks pending |
| N64, 3DS, Dreamcast | N64 stick and C directions via second axis pair where configured. Circle pad or main stick for 3DS and Dreamcast | Implemented, guest checks pending |
| PSX, PS2 | Dual axes with compatible pad mode. Play! uses RetroPad positions. ARMSX2 uses native pad transport | Shared axis and native packing tests, guest checks pending |
| GameCube, Wii | Dolphin pad, Classic or Nunchuk layout. Remote pointer and motion retain their existing semantics | Implemented, mode and guest checks pending |
| Xbox, Xbox 360, Wii U | Native pad state, host-specific trigger handling and existing player ports | XboxPadState packing tested, native guest checks pending |
| Vita | Virtual overlay controller for translated frames. Trigger targets use existing rear and front touch controls | Implemented, SDL and guest checks pending |
| PS3 | Existing suspended route only | No activation or compatibility claim |
| Saturn, Switch, PC | No corresponding SystemID | Outside the installed platform inventory |

## Physical checks

1. With a digital pad, inspect detected buttons and test the four-direction assignment before saving.
   Capture a direction, release it, cancel, then check navigation and the scrolling action list.
2. In Battlefront II test all directions, diagonals, simultaneous fire, release and pause.
   Resume, rotate, reconnect and relaunch. Check a second PSP cartridge still uses the original D-pad.
3. On a conventional pad check proportional travel, axis-to-button threshold, button-to-trigger,
   L2/R2 as sources, two players and disconnection during movement. Check a native host and Dolphin.
4. Check menu focus, no input leakage, portrait clamp, detached landscape and touch after disconnect.
