# Wii Riivolution launch contract (#341)

The earlier assessment missed the JSON branch in [Core/Boot/Boot.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Core/Boot/Boot.cpp#L309-L332).
At the existing pin, DolphinLibretro/Boot.cpp passes normalized paths to
BootParameters::GenerateFromFile, then BootManager::BootCore. DiscIO parses a
version 1 dolphin-game-mod-descriptor, opens base-file, checks disc identity,
and generates the selected patches. AddRiivolutionPatches attaches them to
the boot parameters. The advertised extension list omits JSON. CARTDECK
keeps it out of library discovery.

Master run [50593998684](https://github.com/safetyblade/ROMMachine/actions/runs/50593998684)
selected [ARM64 artifact 16984420836](https://github.com/safetyblade/ROMMachine/actions/runs/49763856702/artifacts/16984420836).
Its provenance.txt and dolphin-modern.properties identify libretro/dolphin
32c61f9d0e933331bb7087ba57e96883241b4960. The extracted library SHA-256
194f5782e3eb78a31ebfbf9da305c1d14fcd723452b7ec1e221c3622f7100bc4
matches the manifest. Recheck the final APK against its own receipt.

## Installation and launch

Open CARTVAULT → Wii — Riivolution, select an original Wii disc and choose
Import Riivolution ZIP. The manager checks the embedded disc header before
offering compatible XML choices. Select an installed modification in the same
screen to inspect or save choices, launch it, or confirm removal. Saving
changes replaces only its installation settings after validation. Removal
targets the selected shelf row and its private package. Original discs and
save directories stay in place. Reimporting creates a new identity.
Use a trusted package with riivolution/*.xml and its sibling data directories
under the same SD root. A wrapper directory is allowed. Choose the options
and install a separate cartridge. A choice of zero disables that option.
Install another copy to keep a different configuration and separate progress.
Save redirection and macro expansion are unsupported.

GameLoader resolves the original cartridge UUID through its storage provider
with virtual files disabled. It regenerates a private launch.json on every
launch, after validation. RomFiles.Standard supplies its absolute path to
LibretroDroid. The GLRetroView source from [host artifact 17346697779](https://github.com/safetyblade/ROMMachine/actions/runs/50579015349/artifacts/17346697779)
dispatches gameFilePath to loadGameFromPath. The [pinned host](https://github.com/Swordfish90/LibretroDroid/blob/8835c3098514390a271e36983957f7bb5f40abf1/libretrodroid/src/main/cpp/libretrodroid.cpp#L320)
copies that string to retro_game_info.path. Dolphin sets need_fullpath, so the
host passes null data and size zero to retro_load_game. This is static evidence.
The save directory is scoped to the mod UUID under the active
save root. Dolphin appends User. State files use the new cartridge identity.
Advanced / Troubleshooting records validation or rejection. The engine report
and session checkpoint identify the descriptor route.

## Pinned interpretation and Android filename conversion

* [RiivolutionParser.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DiscIO/RiivolutionParser.cpp#L118-L385)
  uses the first options group and first matching patch definition. A macro
  clone never enters the section. The descriptor matches section plus ID or
  name. CARTDECK requires unambiguous options. The selected reference inherits
  option then choice parameters, with reference overrides and reserved disc
  variables taking precedence. Unrecognized operations and unresolved patch
  IDs contribute no candidate. Native code retains the original XML.
* [RiivolutionPatcher.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DiscIO/RiivolutionPatcher.cpp#L29-L205)
  resolves leading slashes from the SD root. Other paths use the patch root,
  defaulting to the document root attribute or the XML directory. The host
  tries exact case then case-insensitive names. CARTDECK rejects ambiguous
  matches and traversal. It never substitutes an unrelated directory.
* Folder patches enumerate files, recursively by default. Missing, empty and
  nonrecursive directories without direct files supply zero replacements.
  The create flag applies to individual disc targets. CARTDECK reports skips
  together, requires at least one candidate, checks explicit files and memory
  payloads, and protects installed inventories. Zero-byte files can truncate
  a disc target. Dolphin owns disc lookup, creation, offsets, resizing, search,
  Ocarina and conditional writes. CARTDECK rejects save redirects to preserve
  per-profile NAND isolation.
* **Previous Android build failure.** The [ARM64 check](../../scripts/qa/riivolution/README.md)
  observed the memory patch but read original file bytes. The core imports
  iconv_open from Android libc. [DiscIO reads names](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DiscIO/FileSystemGCWii.cpp#L118-L120)
  through SHIFTJISToUTF8 and [rebuilds them](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/DiscIO/DirectoryBlob.cpp#L1102-L1142)
  through UTF8ToSHIFTJIS. [StringUtil.cpp](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Source/Core/Common/StringUtil.cpp#L741-L822)
  returns an empty string on conversion initialization failure.
  [Android 15 Bionic](https://android.googlesource.com/platform/bionic/+/refs/heads/android15-release/libc/bionic/iconv.cpp#91)
  also lacks SJIS in its encoding list.
* The [corrected build](https://github.com/safetyblade/ROMMachine/actions/runs/50960524155)
  sets `USE_SYSTEM_ICONV=OFF`. The pinned CMake helper uppercases the library
  name. The previous mixed-case setting left selection on AUTO. The build
  rejects unresolved iconv_open imports. The original core revision, ABI,
  Android platform, page alignment and save contract are unchanged.
  Both ASCII and Japanese filename replacement passed on the rebuilt ARM64
  library under Android Bionic using QEMU user mode. Physical acceptance and
  owner package verification are separate checks.

## Device acceptance pending

Install the signed connected build over the previous build. Verify the existing
shelf, profiles, settings, Wii and GameCube saves. Record original progress,
then import the owner-supplied Deluxe X v10.0 package. Launch from its new
cartridge, capture visibly changed content and finish a modified race with
touch and physical controls. Reopen both cartridges and verify independent
progress, state slots and retained choices. Repeat after refresh. Verify missing
resources and wrong discs stop launch. A first frame cannot establish patch
application because Dolphin can skip invalid patches without failing boot.
