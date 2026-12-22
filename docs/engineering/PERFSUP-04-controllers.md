# PERFSUP-04 | Android controller recovery and local multiplayer

Owner failed 93882529 on the existing Deluxe X v10.5 installation (CD-RSQDTAHT1A, #329, #495). No player input at title after wireless attachment, including after removal and reconnection. Jonathan subsequently confirmed Restart without resume restored controller function. This implicates the resumed session but does not establish corruption. P0 stays open. No device, exact saved Wii profile, installed modification, owner disc or independent QA session was available in the build workspace.

## What failed and what changed

* [Pinned Dolphin Input.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DolphinLibretro/Input.cpp#L55-L60) assigns 1 to an upright Wii Remote and 1537 to GameCube on Wii. The old Wii GameCube selection asked for 1. A Wii program reading the four SI channels received four no-response words even with keys held. With 1537 it read independent controls. This proves a failure in that profile. The profile used in the owner failure remains unknown. Ordinary GameCube continues to use 1. Sideways (513), Nunchuk (769) and Classic (1025) retain their identities and require separate guest tests.
* Ordinary Wii and installed Riivolution share system Wii and Dolphin Modern. Different cartridge UUIDs select independent saved profiles. The descriptor and isolated NAND change boot/storage, without changing host input. ControllerConfigsManager resolves saved name by cartridge, legacy source, system and compatible default. The saved name wii_gamecube now resolves correctly without a preference rewrite. No automatic assumption about other games supporting a GC pad.
* InputDeviceManager observes enabled Android devices, retaining live ID plus descriptor. ControllerPortRegistry fills vacant seats after matching returning hardware, bounds assignments by route, ignores conflicting or unsupported requests and keeps ambiguous descriptors session-local. A pad with a saved P2 can still play P2. Touch returns when P1 has no owner. Two indistinguishable devices disconnected simultaneously cannot be physically distinguished on return.
* GameViewModelInput publishes one ownership snapshot for keys, analog and digital axes, touch visibility and controller negotiation. A changed seat releases keys, D-pad, sticks and triggers. Earlier code released everyone and could leave P2 held on the real pad but neutral in the guest. Pause clears all inputs. Resume requests native types again. Reset Controller Connections clears session slots and bypasses saved player/button/calibration overrides until exit. Wii controller selection remains separate. Touch sends events to guest port 0.
* ControllerPlan uses the chosen P1 profile for additional active ports with no separate selection. Native device IDs must be advertised by the core. Negotiation runs on the GL queue after the frame gate, in order with host input. Changing physical pads does not itself disconnect a valid P1 guest controller. LibretroDroid Input.cpp limits its array to four. Other native hosts use GameplayControllerPresence with their own adapter limits. Cemu clears changed hardware independently. Native adapters exposing only one gameplay destination remain single-player.
* No changes to game data, state files, NAND, controller layouts, Dolphin, firmware, engine pins or Windows. No controller result closes #493.

## Resume and independent player evidence

The first-frame subscribers in GameViewModelInput and GameViewModelSaves had no ordering guarantee. [Dolphin SI DoState](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Core/HW/SI/SI.cpp) restores channel data, recent unplug status and device types. [Wiimote DoState](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Core/HW/Wiimote.cpp) restores remote state and can skip reconnection for an unchanged source. The host now invalidates stale inputs and orders fresh negotiation after successful Dolphin auto, manual and quick loads. Only the explicit Reset Controller Connections action sends device NONE before the selected Wii type. This requests a fresh connection without discarding save files. Verify normal resume separately from a cold restart. A synthetic ARM64 reset from GC to NONE to GC yielded Start on P1 and uninterrupted B on P2 at the next guest read. Under QEMU without a real graphics surface, Dolphin faulted at retro_serialize_size before a full state round-trip could be tested. No device crash is inferred.

Pinned Play! 1f272327 exposed one DualShock 2 (257), polled port zero and wrote only pad zero even though the SIO2 and PadMan listeners accept two. The build applies play-two-pads.patch and tests both callback modes, opposite sticks, separate digital L2/R2, P1 release and return while P2 remains held. The fixture fails on the original handler. The patched adapter does not provide pressure-sensitive PS2 buttons.

## Route matrix

Reconciled GameSystem.all(), NativeGameSystems.configurations(), NativeEngineRegistry.engines(), ControllerPlan and the activity adapters. One row per engine route, including both Wii boot paths. Saturn has no registered Android route. Linked handheld and network sessions are excluded.

**Read each row as follows.** Native lists the known direct hardware or guest interface limit, with '?' where a pinned core maximum has not been established. Host is the Android routing ceiling. The columns T, 1, 2, H and 3–4 cover touchscreen, one physical pad, simultaneous physical pads, hotplug/reassignment and extra players. P means a route exists and physical play is pending. Dash means unavailable through this host. G means synthetic guest evidence for that port count only, physical testing still pending. L indicates shared Libretro assignment and port-plan tests, A indicates adapter review only. No row has owner or Marcus gameplay acceptance on this build. Types are configured profiles. G denotes synthetic guest reads, including GC-on-Wii. A RAM read does not prove end-to-end Android gameplay. For every P, verify in-game input, pause/resume, rotation, background return, mapping, held release and relaunch. For each multiplayer P, verify independent actions in a compatible title and adapter or multitap selection where required.

| Console | Engine | Native | Host | Type | T | 1 | 2 | H | 3–4 | Evidence and remaining gate |
|---|---|---|---:|---|---|---|---|---|---|---|
| Atari 2600 | Stella | 2 joystick | 2 | joystick | P | P | P | P | – | L, joystick games |
| Atari 7800 | ProSystem | 2 | 2 | pad | P | P | P | P | – | L, P2 |
| NES | FCEUmm | 2, 4 adapter ? | 4 | NES | P | G | G | P | P | L, Four Score unverified |
| SNES | Snes9x | 2, multitap ? | 4 | SNES | P | G | G | P | P | L, multitap unverified |
| Nintendo 64 | Mupen64Plus Next | 4 | 4 | N64 | P | P | P | P | P | L, verify C buttons |
| GameCube | Dolphin Modern | 4 | 4 | GC 1 | P | P | P | P | P | L, verify analog triggers |
| Wii disc | Dolphin Modern | 4 per family | 4 | Remote, Classic, GC | P | G | G | P | G | L, GC 1537 only |
| Wii Riivolution | Dolphin Modern | 4 per family | 4 | Remote, Classic, GC | P | G | G | P | G | L, Deluxe P0 still open |
| Wii U | Cemu Vulkan | ? | 2 | GamePad, Pro | P | P | P | P | – | A, first input and Hyrule Warriors |
| Master System | Genesis Plus GX | 2 | 2 | SMS | P | G | G | P | – | L, direct pad ports |
| Mega Drive / Genesis | Genesis Plus GX | 2, adapter ? | 2 | 3/6 button | P | G | G | P | – | L, adapter not selected |
| Sega CD | Genesis Plus GX | 2, adapter ? | 2 | 3/6 button | P | P | P | P | – | L, adapter not selected |
| Dreamcast | Flycast Modern | 4 | 4 | DC | P | P | P | P | P | L, diagonals and triggers |
| PlayStation | PCSX ReARMed | 2, multitap ? | 4 | standard, DualShock | P | P | P | P | P | L, multitap |
| PlayStation | PCSX ReARMed Modern | 2, multitap ? | 4 | standard, DualShock | P | P | P | P | P | L, multitap |
| PS2 | Play! | 2 direct | 2 | DS2 257 | P | P | P | P | – | L, native pad interface fixture, retail guest pending |
| PS2 | ARMSX2 | 2 direct | 1 | DualShock | P | P | – | P | – | A, setPadButton lacks player parameter |
| Xbox | hakuX SDL3 | 4 hardware | 1 | Xbox | P | P | – | P | – | A, P1 filter, movement plus aim |
| Xbox 360 | Xenia Edge / XenDroid | 4 hardware | 1 | Xbox | P | P | – | P | – | A, one key_event stream |
| Arcade | FBNeo | title ? | 4 | 2/3/4/6 buttons | P | P | P | P | P | L, coin/start per cabinet |
| Arcade | MAME 2003 Plus | title ? | 4 | 2/3/4/6 buttons | P | P | P | P | P | L, coin/start per cabinet |
| PC Engine | Mednafen PCE Fast | 1, 5 multitap | 4 | 2/6 button | P | P | P | P | P | L, multitap, no fifth host slot |
| Game Gear | Genesis Plus GX | 1 | 1 | GG | P | P | – | P | – | L, single unit |
| Game Boy | Gambatte | 1 | 1 | GB | P | G | – | P | – | L, single unit |
| Game Boy Color | Gambatte | 1 | 1 | GB | P | P | – | P | – | L, single unit |
| Game Boy Advance | mGBA | 1 | 1 | GBA | P | P | – | P | – | L, single unit |
| DS | DeSmuME | 1 | 1 | DS | P | P | – | P | – | L, stylus and rotation |
| DS | melonDS | 1 | 1 | DS | P | P | – | P | – | L, stylus and rotation |
| 3DS | Citra | 1 | 1 | 3DS | P | P | – | P | – | L, motion #365 open |
| PSP | PPSSPP | 1 | 1 | PSP | P | P | – | P | – | L, single unit |
| PSP | PPSSPP Modern | 1 | 1 | PSP | P | P | – | P | – | L, single unit |
| Vita | Vita3K | ? | 1 | Vita | P | P | – | P | – | A, front/rear touch unverified |
| Lynx | Handy | 1 | 1 | Lynx | P | P | – | P | – | L, rotation |
| Neo Geo Pocket | Mednafen NGP | 1 | 1 | NGP | P | P | – | P | – | L, single unit |
| Neo Geo Pocket Color | Mednafen NGP | 1 | 1 | NGP | P | P | – | P | – | L, single unit |
| WonderSwan | Mednafen WSwan | 1 | 1 | WS | P | P | – | P | – | L, portrait/landscape |
| WonderSwan Color | Mednafen WSwan | 1 | 1 | WS | P | P | – | P | – | L, portrait/landscape |
| PS3 | ARMSX3 | suspended | – | – | – | – | – | – | – | untouched |
| PS3 | RPCS3 Libretro | suspended | – | – | – | – | – | – | – | untouched |

Additional ARM64 Bionic probes used original 6502, 65C816, Z80, 68000 and LR35902 test programs. They polled emulated controller registers and retained results in guest RAM. With P1 A and P2 B, P1 released, then P1 B, the NES returned 01000001 / 00000001 / 00000101. SNES returned P2 B in all samples, with P1 A, neutral then B. Master System showed dffb / fffb / effb, Mega Drive 6f5f / 6f7f / 6f6f in host RAM order. Game Boy returned de / df / dd. These tests inject Libretro state directly. They do not test a wireless transport.

## Reproduction and acceptance

Use the isolated scripts/qa/riivolution README setup, then ports.sh with LIBRETRODROID_SOURCE_DIR pointing at the patched checkout and HOST_INPUT_TEST_DIR at the output of scripts/ci/test_libretrodroid_input.sh. The desktop C++ stage feeds Android key codes and stick/trigger values through actual patched Input.cpp. Its snapshots feed the APK ARM64 core under QEMU/Bionic. A PowerPC program copies SI registers to RAM. The old ID yields c0000000 per channel. New P1–4 high words are 01800780, 0280f980, 04804780, 0880b980. P1 neutral is 00808080 then Start is 10800780. P2–4 remain held with independent trigger bytes 4c, 73, 99. Ordinary BASE and modified MOD! must both pass. This replay bypasses Android dispatch, Kotlin, JNI scheduling, actual wireless removal and commercial gameplay.

Install over the previous build. Record device, pad models, current Wii selection and existing save. Use the existing Deluxe X v10.5 cartridge. Check the original setting first. Select GameCube Controller in Controls → Wii controller for the verified SI route. For stale assignments try Controls → Physical controller · Map and test → Reset Controller Connections. Record whether recovery was required. Never clear data.

1. Launch with touch alone, pass the title and play.
2. Connect P1 during gameplay, steer and accelerate.
3. Disconnect while holding input. Confirm release and continue by touch.
4. Reconnect the same pad and continue.
5. Replace it with another pad and continue.
6. Enter split screen with two pads, steer in opposite directions and test independent triggers.
7. Remove P1 while P2 continues. Check P1 touch.
8. Reconnect P1. Repeat through pause, rotation and backgrounding.
9. Save, exit, reopen, verify progress and modified content. Compare the original Wii cartridge and its separate save.

Record failures at the first incorrect step. Keep #495 draft and the ticket open until Jonathan and independent QA verify.
