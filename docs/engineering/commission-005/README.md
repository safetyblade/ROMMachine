# Commission 005 verification

These are Robolectric captures of CARTVAULT using the unit-test variant. The Vita demo entry and Shandalar PE32 input are fixtures. The test variant has no native Vita or Wine payload and shows their unavailable states. Only inspect native package contents in the connected APK.

| Screen | Portrait | Landscape |
| --- | --- | --- |
| PlayStation Vita | [Setup and library](vita-portrait.png) | [Setup](vita-landscape.png) and [scrolled library](vita-library-landscape.png) |
| PC | [Folder selection](pc-add-game-folder-first.png) | [Folder selection](pc-landscape.png) |

The [executable selection](pc-add-game-shandalar-confirm.png) and [cartridge receipt](pc-add-game-cartridge-ready.png) exercise the Windows import path. The separate large-folder test creates 17,000 data files and a PE32 fixture, scans the tree and checks the bundled file count. The previous 16,384 cutoff applied to supporting files too. The owner's actual directory listing was unavailable. Limits remain at 60,000 files, 80,000 provider rows, a weighted 12 million character metadata budget, 12 levels, 512 MiB per file and 2 GiB total.

## PS3 report 1111d975-1b4d-4543-b5f5-033b54894f6c

ARMSX3 d396f0b6b8372789e6423a4f4d242cab4c5135eb returns Emu.GetStatus(false) in android/src/armsx3-core.cpp. In rpcs3/Emu/System.h state 0 means stopped. The old host opened its menu on failed readiness and enabled Resume with just a cartridge. A stopped session with zero frame timing provides no evidence of a booted game.

Check dev_flash/sys/external/liblv2.sprx beneath native/ps3/armsx3/guest or native/ps3/rpcs3-libretro/system/rpcs3. RPCS3 993a9914a05361e6b3afe0487c463d9cb5f5b12b also discovers PS3UPDAT.PUP beneath system, system/rpcs3 or system/rpcs3/firmware. A staged update still needs native validation. Preserve the existing profile and guest directories.

## Physical acceptance still required

* Upgrade in place. Verify profile 00000001, installed titles, mappings and native saves before and after relaunch.
* On each PS3 engine, verify missing firmware routing and recovery. Boot a known compatible lightweight game first, then Crysis 3 on SM-S721B. Verify moving game imagery, input, background recovery, pause, retry, alternate engine, report capture and shutdown. A buffer may contain black pixels. Neither PixelCopy success nor an RPCS3 present callback proves gameplay.
* Install Vita firmware and fonts through BIOS Management. Exercise VPK, ZIP, PKG and matching licence recovery, interruption, Shelf, rotation, front and rear touch, display filters, controller appearance and native save backup and restore.
* Import an owned Shandalar 1997 folder through Android storage, prepare bundled Wine, launch from Shelf, save, quit and relaunch. Repeat with a real large installation. Check cancellation, low storage, DOSBox Pure and supported disc installs.
