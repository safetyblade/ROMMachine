# PERFSUP-04 | Android controller recovery and local multiplayer

Owner failed 93882529 on the existing Deluxe X v10.5 installation (CD-RSQDTAHT1A, #329, #495). No player input at title after wireless attachment, including after removal and reconnection. Jonathan subsequently confirmed Restart without resume restored controller function. This implicates the resumed session but does not establish corruption. Jonathan accepted recovery in 93914937. Restart without resume restored both wireless and touchscreen input. The lockout did not recur the following morning. No device, exact saved Wii profile, installed modification, owner disc or independent QA session was available in the build workspace.

## Accepted recovery baseline • 93914937

* [Pinned Dolphin Input.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DolphinLibretro/Input.cpp#L55-L60) assigns 1 to an upright Wii Remote and 1537 to GameCube on Wii. The old Wii GameCube selection asked for 1. A Wii program reading the four SI channels received four no-response words even with keys held. With 1537 it read independent controls. This proves a failure in that profile. The profile used in the owner failure remains unknown. Ordinary GameCube continues to use 1. Sideways (513), Nunchuk (769) and Classic (1025) retain their identities and require separate guest tests.
* Ordinary Wii and installed Riivolution share system Wii and Dolphin Modern. Different cartridge UUIDs select independent saved profiles. The descriptor and isolated NAND change boot/storage, without changing host input. ControllerConfigsManager resolves saved name by cartridge, legacy source, system and compatible default. The saved name wii_gamecube now resolves correctly without a preference rewrite. No automatic assumption about other games supporting a GC pad.
* InputDeviceManager observes enabled Android devices, retaining live ID plus descriptor. ControllerPortRegistry fills vacant seats after matching returning hardware, bounds assignments by route, ignores conflicting or unsupported requests and keeps ambiguous descriptors session-local. A pad with a saved P2 can still play P2. Touch returns when P1 has no owner. Two indistinguishable devices disconnected simultaneously cannot be physically distinguished on return.
* GameViewModelInput publishes one ownership snapshot for keys, analog and digital axes, touch visibility and controller negotiation. A changed seat releases keys, D-pad, sticks and triggers. Earlier code released everyone and could leave P2 held on the real pad but neutral in the guest. Pause clears all inputs. Resume requests native types again. Reset Controller Connections clears session slots and bypasses saved player/button/calibration overrides until exit. Wii controller selection remains separate. Touch sends events to guest port 0.
* ControllerPlan uses the chosen P1 profile for additional active ports with no separate selection. Native device IDs must be advertised by the core. Negotiation runs on the GL queue after the frame gate, in order with host input. Changing physical pads does not itself disconnect a valid P1 guest controller. The accepted baseline had four LibretroDroid input slots, two Cemu ports and single-pad adapters on ARMSX2 and both Xbox engines.
* No changes to game data, state files, NAND, controller layouts, Dolphin, firmware, engine pins or Windows. No controller result closes #493.

## Resume and independent player evidence

The first-frame subscribers in GameViewModelInput and GameViewModelSaves had no ordering guarantee. [Dolphin SI DoState](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Core/HW/SI/SI.cpp) restores channel data, recent unplug status and device types. [Wiimote DoState](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Core/HW/Wiimote.cpp) restores remote state and can skip reconnection for an unchanged source. The host now invalidates stale inputs and orders fresh negotiation after successful Dolphin auto, manual and quick loads. Only the explicit Reset Controller Connections action sends device NONE before the selected Wii type. This requests a fresh connection without discarding save files. Verify normal resume separately from a cold restart. A synthetic ARM64 reset from GC to NONE to GC yielded Start on P1 and uninterrupted B on P2 at the next guest read. An initial harness lacked backend initialization. The completed QEMU test with Null initialized restored both matched and changed-profile states. P2 B remained held during the two-pad test. See two.log and round.log. The owner lockout remains unreproduced.

Pinned Play! 1f272327 exposed one DualShock 2 (257), polled port zero and wrote only pad zero even though the SIO2 and PadMan listeners accept two. The build applies play-two-pads.patch and tests both callback modes, opposite sticks, separate digital L2/R2, P1 release and return while P2 remains held. The fixture fails on the original handler. The patched adapter does not provide pressure-sensitive PS2 buttons.

## Native multiplayer follow-up • PR #495

The accepted source is 34b5d1172, tested as 1f5c2fe4e against master 76c7fb47f. No engine pin changed. Recovery remains available via Reset Controller Connections. Native activities retain the existing session registry. Changed owners release their own keys and axes. Touch owns vacant P1. Controller Back is normalized to Select, preserving Android navigation Back. Advanced reports distinguish requested/issued bindings from actual guest acceptance. No raw descriptors are included.

* [ARMSX2 7a999782](https://github.com/ARMSX2/ARMSX2/blob/7a999782377e61fb96eca65e476b5ec0d182058e/platforms/android/app/src/main/cpp/native-lib.cpp) already exports setPadButtonForPort, hasActiveVM, enablePad2 and setMultitap on both page sizes. These interfaces remain present at b3b3a062. Use the original device code and pressure mapping. The VM must be running for hotplug. The upstream void calls may decline when VM parking fails and offer no attachment acknowledgement. Direct ports 0–1 and multitap extensions 2–4 and 5–7 follow native numbering. Multitap games may order players by socket. P2 remains a neutral attached pad after unplug.
* [hakuX a7cdb5a9](https://github.com/rfandango/hakuX/blob/a7cdb5a975e31730d488c47f6f10440b16c1e6f4/native/app/app_main.c) already routes four gamepads via the OHCI mask and nativeSetPad. Host now retains four separate hardware states and key owners. Overlay stays on P1. Test simultaneous move, aim and trigger pressure in Soldier of Fortune.
* [XenDroid 779680ad](https://github.com/rfandango/XenDroid/blob/779680ade075d2d2a4c589c6a8d57a8e26c116c0/emulator-core/src/main/cpp/xe_android_input_driver.cpp) enumerated one Android device. Both Xbox pins matched upstream HEAD at audit. Keep key_event(IZI)V. player_ports.py provides four stable slots with separate current/previous keys, transition masks, counters and connection flags. Each 32-code group uses 0–23 for input and 24 for attachment. Detached devices return DEVICE_NOT_CONNECTED. The UI retries full snapshots through subsystem readiness. Check retail sign-in and STFS separately.
* [Cemu 444c5852](https://github.com/WizzardSK/cemu-libretro/blob/444c585202302a7f4b319bafb4cf72156a8cac8b/src/libretro/CemuLibretro.cpp) polls four ports, also present at a2c8664d. Startup formerly delegated keys to Android throughout the loading overlay. After VM start, a bound pad can now deliver gameplay keys. Keep the 250 ms latch and independent axes. P1 uses the selected GamePad or Pro. P2 is Pro. Add P3/P4 Pro on demand and keep slots neutral when detached to avoid shifting WPAD channels. Games which probe once may need all players paired before launch. The actual Hyrule Warriors prompt remains a device test.
* [Vita3K 7546104e](https://github.com/Vita3K/Vita3K/blob/7546104ee237f8e217caf60e743c16a900de5efc/vita3k/touch/src/touch.cpp) maps R2 to front, L2 to rear. Adapted to d9c2be18 using the assigned pad, absolute calibrated right stick coordinates and isolated panel samples. No overlay redesign or velocity cursor. Test combined digital and analog triggers, custom bindings and pause release. The normal right stick still drives its game axis.
* [LibretroDroid 8835c309](https://github.com/Swordfish90/LibretroDroid/commit/8835c3098514390a271e36983957f7bb5f40abf1) stored four pads. The existing input patch now bounds reads, keys and motion at eight. Snes9x uses device 257 on socket two for 3–5 pads, both for 6–8. PC Engine uses up to five. Both PCSX cores enumerate eight slots. Both default to two direct pads. In advanced core options choose Multitap ports for compatible games. On both ARM64 cores the guest serial probe switched from two direct replies to eight independent replies after setting ports 1 and 2, including P1 neutral with seven active. No default change. The N64 guest read four distinct directions, then P1 neutral and three held, then all four again. These probes exercise core callbacks, not Android hardware.
* #365 stays open. On the shipped Android Citra binary a733a6dbb80a6f1de2bc551e41c3f50d3d5d937938571a0bc68da59ab922f063, ARM64 initialization requested environment callbacks 65581, 16, 35 and 27. No sensor request (65561) was observed at init. This does not exclude a later request. LibretroDroid environment.cpp has no GET_SENSOR_INTERFACE implementation. The legacy core has no digest-linked source revision. Neither real nor virtual tilt has a verified path. A separate sensor-capable core needs graphics, licensing and save compatibility verification before adoption.

## Route matrix

Inventory covers GameSystem, NativeGameSystems and NativeEngineRegistry on Android. Saturn has no route. Local counts exclude separate consoles, linked handhelds and network play. Windows is separate. HW is the direct or adapter capacity. Native is the known core interface. Host is the routing ceiling. A question mark means unestablished. T, 1, 2, H and 3–4 denote touch, one pad, two pads, hotplug and additional pads. P means physical verification pending. G means synthetic guest reads with physical play pending. L denotes shared Libretro tests and A a native adapter. The proof column gives the highest count actually exercised and its boundary. A dash means no such proof or no route. Every active row still needs physical A–M. No independent Marcus session was available.

| Console | Engine | HW | Native | Host | Type | T | 1 | 2 | H | 3–4 | Proof | Evidence and remaining gate |
|---|---|---|---:|---|---|---|---|---|---|---|---|---|
| Atari 2600 | Stella | 2 joystick | 2 joystick | 2 | joystick | P | G | G | P | – | 2 G | L, joystick games |
| Atari 7800 | ProSystem | 2 | 2 | 2 | pad | P | G | G | P | – | 2 G | L, joystick |
| NES | FCEUmm | 2 + Four Score | 2, 4 adapter ? | 4 | NES | P | G | G | P | P | 2 G | L, Four Score unverified |
| SNES | Snes9x | 2 + taps | 8 | 8 | SNES | P | G | G | P | G | 8 G | L, serial banks |
| Nintendo 64 | Mupen64Plus Next | 4 | 4 | 4 | N64 | P | G | G | P | G | 4 G | L, verify C buttons |
| GameCube | Dolphin Modern | 4 | 4 | 4 | GC 1 | P | G | G | P | G | 4 G | L, SI only |
| Wii disc | Dolphin Modern | 4 per family | 4 per family | 4 | Remote, Classic, GC | P | G | G | P | G | 4 G | L, GC 1537 only |
| Wii Riivolution | Dolphin Modern | 4 per family | 4 per family | 4 | Remote, Classic, GC | P | G | G | P | G | 4 G | L, GC 1537 only |
| Wii U | Cemu Vulkan | GamePad + 4 | 4 | 4 | GamePad, Pro | P | P | P | P | P | 4 raw polls | A, VPAD/WPAD title pending |
| Master System | Genesis Plus GX | 2 | 2 | 2 | SMS | P | G | G | P | – | 2 G | L, direct pad ports |
| Mega Drive / Genesis | Genesis Plus GX | 2 + taps | 2, adapter ? | 2 | 3/6 button | P | G | G | P | – | 2 G | L, adapter not selected |
| Sega CD | Genesis Plus GX | 2 + taps | 2, adapter ? | 2 | 3/6 button | P | P | P | P | – | – | L, adapter not selected |
| Dreamcast | Flycast Modern | 4 | 4 | 4 | DC | P | P | P | P | P | – | L, Rainbow Six diagonals |
| PlayStation | PCSX ReARMed | 2 + taps | 8 | 8 | standard, DualShock | P | G | G | P | G | 8 G | L, both taps for eight |
| PlayStation | PCSX ReARMed Modern | 2 + taps | 8 | 8 | standard, DualShock | P | G | G | P | G | 8 G | L, both taps for eight |
| PS2 | Play! | 2 + taps | 2 | 2 | DS2 257 | P | P | P | P | – | 2 pad listeners | L, no Play! multitap |
| PS2 | ARMSX2 | 2 + taps | 8 | 8 | DualShock | P | P | P | P | P | 8 JNI endpoints | A, hotplug and SIO gameplay pending |
| Xbox | hakuX SDL3 | 4 | 4 | 4 | Xbox | P | P | P | P | P | 4 XID reports | A, USB and game pending |
| Xbox 360 | Xenia Edge / XenDroid | 4 | 4 | 4 | Xbox | P | P | P | P | P | 4 driver slots | A, title polling pending |
| Arcade | FBNeo | cabinet | title ? | 4 | 2/3/4/6 buttons | P | P | P | P | P | – | L, coin/start per cabinet |
| Arcade | MAME 2003 Plus | cabinet | title ? | 4 | 2/3/4/6 buttons | P | P | P | P | P | – | L, coin/start per cabinet |
| PC Engine | Mednafen PCE Fast | 1 + tap | 5 | 5 | 2/6 button | P | G | G | P | G | 5 G | L, multitap |
| Game Gear | Genesis Plus GX | 1 | 1 | 1 | GG | P | P | – | P | – | – | L, single unit |
| Game Boy | Gambatte | 1 | 1 | 1 | GB | P | G | – | P | – | 1 G | L, single unit |
| Game Boy Color | Gambatte | 1 | 1 | 1 | GB | P | P | – | P | – | – | L, single unit |
| Game Boy Advance | mGBA | 1 | 1 | 1 | GBA | P | P | – | P | – | – | L, single unit |
| DS | DeSmuME | 1 | 1 | 1 | DS | P | P | – | P | – | – | L, stylus and rotation |
| DS | melonDS | 1 | 1 | 1 | DS | P | P | – | P | – | – | L, stylus and rotation |
| 3DS | Citra | 1 | 1 | 1 | 3DS | P | P | – | P | – | – | L, motion #365 open |
| PSP | PPSSPP | 1 | 1 | 1 | PSP | P | P | – | P | – | – | L, single unit |
| PSP | PPSSPP Modern | 1 | 1 | 1 | PSP | P | P | – | P | – | – | L, single unit |
| Vita | Vita3K | 1 | 1 handheld | 1 | Vita | P | P | – | P | – | 1 panel fixture | A, SDL and game pending |
| Lynx | Handy | 1 | 1 | 1 | Lynx | P | P | – | P | – | – | L, rotation |
| Neo Geo Pocket | Mednafen NGP | 1 | 1 | 1 | NGP | P | P | – | P | – | – | L, single unit |
| Neo Geo Pocket Color | Mednafen NGP | 1 | 1 | 1 | NGP | P | P | – | P | – | – | L, single unit |
| WonderSwan | Mednafen WSwan | 1 | 1 | 1 | WS | P | P | – | P | – | – | L, portrait/landscape |
| WonderSwan Color | Mednafen WSwan | 1 | 1 | 1 | WS | P | P | – | P | – | – | L, portrait/landscape |
| PS3 | ARMSX3 | suspended | suspended | – | – | – | – | – | – | – | – | untouched |
| PS3 | RPCS3 Libretro | suspended | suspended | – | – | – | – | – | – | – | – | untouched |

Additional ARM64 Bionic probes used original 6502, 65C816, Z80, 68000 and LR35902 test programs. They polled emulated controller registers and retained results in guest RAM. With P1 A and P2 B, P1 released, then P1 B, the NES returned 01000001 / 00000001 / 00000101. SNES returned P2 B in all samples, with P1 A, neutral then B. Master System showed dffb / fffb / effb, Mega Drive 6f5f / 6f7f / 6f6f in host RAM order. Game Boy returned de / df / dd. These tests inject Libretro state directly. They do not test a wireless transport.

## Reproduction and acceptance

See scripts/qa/players for the native fixtures. Run A–M for each active route with the title and adapter noted. A touch launch, B attach P1, C attach P2 where supported, D simultaneous action, E oppose sticks and buttons, F remove P1 while P2 acts, G reconnect, H replace P1, I remove all and continue by touch, J pause/resume and rotate, K save and reopen, L load supported state, M add remaining pads. Note unsupported steps, actual actions and first failure. Verify identical models, latency, external audio routing and independent progress. Original Wii and GameCube are save controls. No storage deletion.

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
