# GRAPHICS-FINAL-01 · PR #502

## Widescreen evidence · #504

APK 94212484 reported a fresh CISO boot, 3× scale, a requested patch with no checked identity, no match and no submission. Internal cheats were disabled and the separate hack was enabled. The old selector treated the container header as an ISO. A Nintendo CISO stores logical block zero after a 32 KiB map. A bounded positional read now validates the map, the inner magic, the six-byte ID and the revision without changing the descriptor offset. A missing first block, short read or invalid map fails closed. No conversion or game file change.

Exact revision INIs take priority over ID-wide settings. Only one named, verified code group may be selected. The pinned Dolphin implementation imports INI groups at boot and compares serialized operations before applying on its CPU thread. A match requests the cheat and import options before boot, suppresses the hack and requests a 16:9 frame for this session. Turning it off and reopening returns to stored preferences. The host still submits after the first callback and state load. Automatic resume skips a changed patch or disc receipt. Manual saves can restore old camera data.

GXXE01 has an ID-wide Action Replay entry (044ED860 3FC962F9). GM4E01 uses Gecko's 16:9 Widescreen v2. GM8E01 has no matching bundled group. Tests use synthetic headers with the settings archive from 94212484 and a small portable fallback fixture. They do not identify the owner's precise disc revision. In Advanced check disc and revision, submission, host frame and XD word readback. A present word cannot establish a wider camera. Compare lateral scenery at the same fixed camera after fresh launches from an in-game save. Native, 720p and 1080p sizing were already accepted.

## Renderer matrix

One row per console and engine. Generated from GraphicsInventoryTest plus the connected-only Cemu and ARMSX2 routes in NativeEngineRegistry and NativeSmartVisual. PS3 remains suspended. These are source capabilities subject to the installed engine, graphics API and actual core option lists. Engine policy means CARTDECK imposes no additional override in this group. The reopen column records required restart controls. Other core settings follow their existing application policy. For reliable preset comparisons reopen after changing detail.

SmartVisual GLES reuses the existing content pass for sharp pixels, smoothing, CRT, LCD, arcade scanlines, colour and contrast where supported. Colour replaces a look until disabled. Integer scaling stays in Display on eligible systems. No shader is added to hardware, overlays or unsupported native surfaces. No new default cost or external texture-pack loader. Existing texture loading is not offered without a verified pack workflow. Detail presets only change explicitly listed renderer settings, leaving AA, effects, timing and projection independent. Custom choices override the console/engine profile until reset.

| Console | Engine | Host | Renderer controls | Effects | Initial settings | Reopen | Limits |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 3ds | citra | LIBRETRO | Internal resolution, Texture sampling | SmartVisual GLES | Engine policy | Internal resolution | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| atari2600 | stella | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| atari7800 | prosystem | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| dc | flycast_modern | LIBRETRO | Internal resolution, xBRZ texture upscaling, Anisotropic filtering, Mipmapping, Threaded rendering, VBlank pacing, Game-specific widescreen patches, Widescreen geometry hack | SmartVisual GLES | reicast_internal_resolution=640x480, reicast_threaded_rendering=disabled, reicast_vblank_pacing=enabled | Anisotropic filtering, Threaded rendering, VBlank pacing, Game-specific widescreen patches | Complete disc families required, CDI settings preserved. |
| fbneo | fbneo | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| gb | gambatte | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| gba | mgba | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| gbc | gambatte | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| gc | dolphin_modern | LIBRETRO | Internal resolution, Anti-aliasing, Per-pixel lighting, Colour precision, Texture filtering, Anisotropic filtering, Widescreen geometry hack, bundled projection (verified disc groups only) | SmartVisual GLES | Auto aspect, patch and hack off, engine scale unless set | Internal resolution, Anti-aliasing, Per-pixel lighting, Colour precision, Texture filtering, Anisotropic filtering, patch | Keep controls and host aspect independent. No Riivolution patch injection. |
| gg | genesis_plus_gx | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| lynx | handy | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| mame2003plus | mame2003_plus | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| md | genesis_plus_gx | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| n64 | mupen64plus_next_gles3 | LIBRETRO | Internal 4:3 resolution, FXAA anti-aliasing, Texture filtering | SmartVisual GLES | mupen64plus-43screensize=320x240 | Internal 4:3 resolution, FXAA anti-aliasing | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| nds | desmume | LIBRETRO | Internal 3D resolution, xBRZ texture scaling, Texture smoothing | SmartVisual GLES | Engine policy | Internal 3D resolution, xBRZ texture scaling | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| nds | melonds | LIBRETRO | Texture filtering | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| nes | fceumm | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| ngc | mednafen_ngp | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| ngp | mednafen_ngp | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| pce | mednafen_pce_fast | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| ps2 | armsx2-android | ARMSX2_ANDROID | Vulkan or OpenGL, internal 1/1.5/2×, widescreen database | No host effect | Saved renderer or Vulkan, Auto widescreen policy | All listed controls | Connected build. Widescreen requires a game match. |
| ps2 | play_modern | LIBRETRO | Internal resolution, Bilinear texture filtering | SmartVisual GLES | play_res_multi=1x, play_bilinear_filtering=false | Internal resolution | GLES 3.2, BIOS-free Play!, variable compatibility, no states. |
| psp | ppsspp | LIBRETRO | Rendering resolution, Texture upscaling, Texture upscale style, Reduce texture banding, Anisotropic filtering, Texture filtering | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| psp | ppsspp_modern | LIBRETRO | Rendering resolution, Texture upscaling, Texture upscale style, Reduce texture banding, Anisotropic filtering, Texture filtering | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| psx | pcsx_rearmed | LIBRETRO | Enhanced resolution, Enhanced resolution texture fixup, PS1 colour dithering | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| psx | pcsx_rearmed_modern | LIBRETRO | Enhanced resolution, Enhanced resolution texture fixup, PS1 colour dithering | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| scd | genesis_plus_gx | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| sms | genesis_plus_gx | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| snes | snes9x | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| vita | vita3k | VITA3K_ANDROID | Core defaults | No host effect | Engine policy | None listed | Installed titles. No host post-processing. |
| wii | dolphin_modern | LIBRETRO | Internal resolution, Anti-aliasing, Per-pixel lighting, Colour precision, Texture filtering, Anisotropic filtering, Widescreen geometry hack, bundled projection (verified disc groups only) | No host effect | Engine policy | Internal resolution, Anti-aliasing, Per-pixel lighting, Colour precision, Texture filtering, Anisotropic filtering, patch | Keep controls and host aspect independent. No Riivolution patch injection. |
| wiiu | cemu-vulkan | CEMU_VULKAN | Native, 0.75×, 1.5×, 2× | No host effect | Engine policy | All listed controls | Requires the connected Cemu build. No layout changes. |
| ws | mednafen_wswan | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| wsc | mednafen_wswan | LIBRETRO | Core defaults | SmartVisual GLES | Engine policy | None listed | Core-specific compatibility, renderer negotiation remains enforced by the existing host. |
| xbox | hakux | HAKUX_SDL3 | FXAA, SGSR or bilinear | No host effect | Engine FXAA and upscaler defaults | All listed controls | Stock Vulkan driver. GPU compatibility varies, first-frame verification required. No save states. |
| xbox360 | xenia-android | XENIA_ANDROID | Anisotropy | No host effect | Engine filtering (-1) | All listed controls | System Vulkan, independentBlend required. Xclipse gameplay is a separate gate. No save states. |

## Shelf uninstall matrix

Preview → Full Setup or long press → More actions. Hide only changes Shelf visibility. Remove from library retires the registration with its file relationships. Game Library → Removed games explicitly restores the same identity. Room 15 adds one nullable column. Existing retired entries have no suppression marker. Keep the source connected when restoring. This affects the device library across profiles.

| Storage | Uninstall target | Protection and recovery |
|---|---|---|
| Local file or SAF document, ROM, ISO or compressed disc | Selected regular file | Grants and other owners checked first. SAF deletion requires a subsequent missing result. Reconnect or grant write permission before retry. |
| Linked archive member | Source archive only when unshared | Another indexed or deliberately removed member blocks deletion. Remove registration instead if retaining the archive. |
| Managed ZIP or 7z copy | Owned cartridge directory including installed tracks | Original archive retained. Directory must be canonical and free of symlinks and shared references. |
| CARTPATCH | Validated edition directory | Original and patch stay. |
| Riivolution | Installed modification directory | Original disc stays. Linked Wii base uninstall blocked while a dependent installation is registered or detached. |
| Installed Vita | Existing title removal transaction | Retains user saves, shared files and firmware. Refresh the installed catalogue if stale. |
| Wii U WUA/WUD/WUX | Individual source image | Unpacked RPX, ELF and TMD folders do not establish exclusive ownership. Remove registration and manage the full folder externally. |
| Direct GDI or CUE/BIN | Re-read descriptor and exact verified tracks, descriptor last | Preflight all grants. No recursive source deletion. Retry with the same storage. SAF cannot roll back files already deleted. |
| Other linked groups or playlists | No destructive group operation without proven ownership | Remove registration, retain files, inspect all dependencies separately. |

Managed deletion checks cleanup before dropping registration. External deletes retain registration on reported failure. There is no transactional undelete on external storage. Progress is retained by default. No game file deletion occurs during library-only removal. A removed linked game must be restored before uninstall. Automatic archive discovery remains open under #147.

## Verification

227 local tests passed across 36 suites. Two other tests requiring Android libarchive JNI skipped on the host JVM. Coverage includes the actual 94212484 settings ZIP, partial positional reads, revision selection, presets, migration, shared tracks, registration restore, managed archive cleanup and both installer routes. Whole-repository formatter and lint passed. Compose captures use Robolectric native graphics. All six product bars were checked with scrolling fixture content in 780 × 360 dp landscape. Studio checks include lighting, controller selection, category restore, Apply, Cancel and Full preview. No attached Android device, retail discs or provider-specific destructive tests were available. #504 remains open for guest projection. No merge or gameplay acceptance implied.
