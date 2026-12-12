# CARTDECK — SmartVisual Capability Matrix & Physical Device Acceptance (Stage 3A.06)

**Scope:** Verified runtime capability matrix across all CARTDECK Libretro and native emulator hosts, distinguishing **shader treatments** (live LibretroDroid GLES post-processing), **core/engine graphics options** (actual renderer controls), **layout/presentation options**, and **hardware surrounds**.

> **Verification state discipline:** Automated unit tests and host-side Compose renders verify capability discovery, persistence, startup/runtime variable plumbing, and UI presentation. Physical on-device GPU output, frame pacing, and gameplay acceptance remain distinct and are tracked in the acceptance checklist below.

---

## 1. Emulator & Host Capability Matrix

| Console | Engine / Core | Host | Shaders (Look & Colour) | Pixel Perfect | Modern Graphics — HD 3D | Modern Graphics — HD Textures | Modern Graphics — Edge Quality | Modern Graphics — Texture Clarity | Aspect / Layout | Timing |
|---|---|---|---|---|---|---|---|---|---|---|
| **PS1** | `PCSX_REARMED` / `PCSX_REARMED_MODERN` | Libretro | Live (all 14 looks + 11 colour treatments) | — | `pcsx_rearmed_neon_enhancement_enable` (Native / 2× native) | `pcsx_rearmed_neon_enhancement_tex_adj_v2` (Off / On) | — | `pcsx_rearmed_dithering` (Off / Authentic / Always on) | `pcsx_rearmed_show_overscan` | Live + startup |
| **N64** | `MUPEN64_PLUS_NEXT` | Libretro | Live | — | `mupen64plus-43screensize` (1×–4×) | — | `mupen64plus-FXAA` (Off / On) | `mupen64plus-BilinearMode` (Standard / N64 3-point) | `mupen64plus-aspect` (4:3 / 16:9 / hack) | Startup (res/FXAA/aspect), Live (filter) |
| **PSP** | `PPSSPP` / `PPSSPP_MODERN` | Libretro | Live | — | `ppsspp_internal_resolution` (1×–4×) | `ppsspp_texture_scaling_level` (Off–5×), `ppsspp_texture_scaling_type`, `ppsspp_texture_deposterize` | — | `ppsspp_texture_anisotropic_filtering` (Off–16×), `ppsspp_texture_filtering` | — | Live + startup |
| **Dreamcast** | `FLYCAST_MODERN` | Libretro | Live | — | `reicast_internal_resolution` (1×–2×) | `reicast_texupscale` (Off / 2× / 4×) | — | `reicast_anisotropic_filtering` (Off–16×, restart), `reicast_mipmapping` | `reicast_widescreen_hack` | Startup (AF), Live (others) |
| **GameCube** | `DOLPHIN_MODERN` | Libretro | Live | — | `dolphin_efb_scale` (1×–3×) | — | `dolphin_anti_aliasing` (Off / 2× / 4× MSAA) | `dolphin_max_anisotropy` (Off–16×) | `dolphin_aspect_ratio`, `dolphin_widescreen_hack` | Startup (res/AA/AF), Live (aspect) |
| **Wii** | `DOLPHIN_MODERN` | Libretro | Bypassed (DEF-WII-R03 safety lock) | — | `dolphin_efb_scale` (1×–3×) | — | `dolphin_anti_aliasing` (Off / 2× / 4× MSAA) | `dolphin_max_anisotropy` (Off–16×) | `dolphin_aspect_ratio`, `dolphin_widescreen_hack` | Startup (res/AA/AF), Live (aspect) |
| **Nintendo 3DS** | `CITRA` | Libretro | Live | — | `citra_resolution_factor` (1×–4×) | — | — | `citra_texture_sampling` (Game / Nearest / Linear) | `citra_layout_option` (Top-Bottom / Side-by-Side) | Startup (res), Live (sampling/layout) |
| **Nintendo DS** | `DESMUME` | Libretro | Live | — | `desmume_internal_resolution` (1×–4×) | `desmume_gfx_texture_scaling` (Off / 2× / 4×) | — | `desmume_gfx_texture_smoothing` (Off / On) | `desmume_screens_layout` | Startup (res/scale), Live (filter/layout) |
| **Nintendo DS** | `MELONDS` | Libretro | Live | — | — | — | — | `melonds_opengl_filtering` (Nearest / Linear) | `melonds_screen_layout1` | Live + startup |
| **PS2 (Quick Play)** | `PLAY_MODERN` | Libretro | Live | — | `play_res_multi` (1× / 2× / 4×) | — | — | `play_bilinear_filtering` (Off / On) | `play_presentation_mode` | Startup (res), Live (filter/mode) |
| **PS2 (Enhanced)** | `ARMSX2` | Native (`ARMSX2_ANDROID`) | Native-owned | — | `internal_resolution` (1.0× / 1.5× / 2.0×) + `renderer` (Vulkan / OpenGL) | — | — | — | Native-owned | Startup (reopen required) |
| **Wii U** | `Cemu` | Native (`CEMU_VULKAN`) | Native-owned | — | `cemu_internal_resolution` (Native / 0.75× / 1.5× / 2×) | — | — | — | Native-owned | Startup (reopen required) |
| **Xbox 360** | `Xenia Edge` | Native (`XENIA_ANDROID`) | Native-owned | — | — | — | — | `anisotropic_override` (Default / 2× / 4×) | Native-owned | Startup (reopen required) |
| **Original Xbox** | `hakuX` | Native (`HAKUX_SDL3`) | Native-owned | — | — | — | `fxaa` (Off / On) | `upscale` (Bilinear / SGSR) | Native-owned | Startup (reopen required) |
| **PS3** | `ARMSX3` / `RPCS3 Libretro` | Native (`ARMSX3_ANDROID` / `RPCS3_LIBRETRO`) | Native-owned | — | Engine-managed | Engine-managed | Engine-managed | Engine-managed | Native-owned | Engine-managed |
| **GB / GBC / GBA** | `GAMBATTE` / `MGBA` | Libretro | Live | Yes (integer aperture) | — | — | — | Core palette / colour correction / frame blending | Core-reported | Live + startup |
| **NES / SNES / Genesis / SMS / GG / Atari / PCE / Lynx / WS / Arcade / DOS** | Bundled Libretro cores | Libretro | Live | — | — | — | — | Core NTSC/LCD filter where exposed | Core overscan / rotation where exposed | Live + startup |

---

## 2. Surrounds & Screen Fit Policy (A03)

- **Accepted CARTDECK Hardware Surrounds** (`Hardware`, `Minimal`, `Off`, independently scoped for Portrait and Landscape) remain the canonical surround experience.
- **Decorative Trim Retired:** The `arcade` decorative trim option that previously obscured `CartdeckHardwareShell` has been removed from UI, rejected by `DisplaySettingsStore.set(..., "surroundArt", ...)`, and disabled (`SmartVisualSurround = Unit`). Previously written preference files remain safely readable without data loss.
- **Screen Fit & Position:** `100%` (Fit screen), `90%` (Compact), `75%` (Small) with `Top`, `Centre`, `Bottom` alignment operate strictly inside the measured hardware aperture on standard single-screen Libretro hosts without moving touch geometry or distorting dual-screen DS/3DS bounds.

---

## 3. Physical Device Acceptance Checklist (Owner Verification)

To mark Stage 3A **Owner Accepted**, verify the following on a physical ARM64 Android device with the consolidated signed APK:

1. **PS1 Ape Escape (`PCSX_REARMED_MODERN`) — Pre-Launch & In-Game Modern Graphics:**
   - Open Cartridge Setup → Display **before** launching Ape Escape. Confirm **HD 3D** (`Native` / `2× native`), **HD Textures** (`Off` / `On`), and **Texture Clarity** (`Off` / `Authentic` / `Always on`) are populated immediately with no "launch core to discover" error.
   - Launch Ape Escape, open in-game Display menu, toggle **HD 3D → 2× native**, return to gameplay, and confirm sharper 3D geometry live.
   - Force-close CARTDECK, reopen, verify **2× native** persists and applies immediately on relaunch.
2. **Multi-Core Modern Graphics Spot Check (Restart-Required vs Live):**
   - N64 (`mupen64plus-43screensize` 2×, `mupen64plus-FXAA` On): confirm "Reopen game to apply" badge; reopen game and confirm crisp 640×480 render.
   - PSP (`ppsspp_internal_resolution` 2×, `ppsspp_texture_anisotropic_filtering` 8×): verify live update and persistence.
   - Native host (ARMSX2 2× or Cemu 1.5×/2×): confirm reopen applies selected resolution cleanly.
3. **Global vs Cartridge Inheritance:**
   - Set Global Image Quality = `Sharp Pixels`; verify unconfigured cartridges inherit `Sharp Pixels`.
   - Override one cartridge to `CRT` (Strong) or `Monochrome · Green`; verify other cartridges remain `Sharp Pixels`, and tapping **Use Global Default** restores inheritance cleanly.
4. **Hardware Surround Preservation (A03):**
   - Verify portrait and landscape **Hardware**, **Minimal**, and **Off** borders render accepted CARTDECK hardware shells, seats, and touch controls cleanly with zero missing hardware or obscured buttons.
5. **Wii Safety Lock:**
   - Confirm Wii gameplay remains unaffected (frontend shader bypass preserved, `dolphin_efb_scale` / `dolphin_max_anisotropy` available cleanly).
6. **Navigation & Input:**
   - Verify SmartVisual is reachable and navigable by touch and physical controller D-pad/A/B from Settings → SmartVisual, Cartridge Setup → Display, and In-Game Menu → Display in both portrait and compact landscape.
