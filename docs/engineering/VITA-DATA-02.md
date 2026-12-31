# VITA-DATA-02 · Port resources

Integration base bcd4561ff. Retain the owner passes for VPK and SuperTux. No runtime, firmware authority, CARTLINK, PSP or save migration changes.

## Workflow

CARTVAULT → PlayStation Vita → Install Game or Port uses the native application installer. Select one VPK alone or with related downloads, or a supported distribution containing one VPK. Review each data destination separately. For later imports use Additional Data, search for the installed application, then choose archives, an extracted tree or loose files. Use loose files for opaque ZIPs. ZIP and 7z are supported, RAR is outside the current reader. Firmware and Dependencies handles runtime modules separately.

Review the suggested guest path. Explicit guest structure, dedicated validators, data wrappers and common resource roots inform the proposal. Case is significant. A distribution suffix such as .zip.vpk is a routing hint only. Resource archives still undergo entry and executable checks. A port's own data/textures hierarchy must survive intact. If unsure, use the developer's instructions. A successful resource transfer cannot certify compatibility with Vita3K.

### Optional local recipe

Load a UTF-8 text file up to 16 KiB via Additional Data → Installation recipe → Load recipe. Example for an independently supplied mod named example.wad

```
VITA-DATA-1
title=CHOC66666
target=ux0:/data/chocolate/pwads/doom
require=example.wad
```

Use the exact installed title. Targets are a dedicated folder beneath ux0:/data/ or ux0:/app/<current title>/ and optional subdirectories. An optional strip=release/assets must match the complete common prefix of the incoming files. Repeat require= for readable, nonempty files relative to the destination. Requirements are checked in the merged staging tree before publication. No scripts, permissions or downloads. Built-in strict adapters retain their own rules.

Each reviewed transfer uses the existing maintenance lease, per-title ownership, recovery journal and receipts. Keep existing files adds missing resources while preserving conflicts. Conflicting title claims are refused. Unknown or modified files must be retained on managed removal. The storage check reserves 256 MiB beyond the expanded payload. No new gameplay scans.

## Readiness

VitaReadiness associates native observations with Android package lastUpdateTime. After an APK update a retained installation can lack a current observation until verification. Fresh firmware installation and manual verification both write observations through VitaRuntimeGateActivity. Leave the recoverable display discrepancy deferred. No fresh-install blocker established. A fresh physical install and retained-device refresh remain distinct from a simulated receipt test.

## Evidence and device checks

JVM tests exercise path validation, title binding, missing requirements, saves, conflicting claims, repeat imports, interrupted recovery, reserve and custom paths. Staged published resources were installed against test title roots. No third-party files are shipped. These checks do not execute guest code.

| Distribution | Owner check | Staged result |
| --- | --- | --- |
| [OpenTTD v0.3](https://store.brewology.com/vita/openttd/) | Select openttd.vpk and data.zip. Confirm ux0:/data/openttd/ and allow for extended first loading. Save and reopen. | 538 files, 71,392,800 bytes |
| [Chocolate Doom r3.1](https://store.brewology.com/vita/chocolate-doom/) | Select ChocolateDoom_r3_1.vpk and data.zip. Confirm ux0:/data/chocolate/iwads/doom1.wad. Add an authorised IWAD under iwads or a PWAD under pwads/doom. Check settings and saves after another import. | 11 files, 9,344,549 bytes |
| [EDuke32 v1.6](https://store.brewology.com/vita/eduke32-vita/) | Select EDuke32.vpk and the EDuke32.zip.vpk data download. Confirm ux0:/data/EDuke32/ including case. Add compatible user resources and check configuration after restart. | 3 files, 11,226,689 bytes |
| [SuperTux](https://github.com/DrDecki/supertux-vita/releases) | Preserve the accepted installation across upgrade. | ux0:/data/supertux2/data.zip retained compressed, 327,223,403 bytes, SHA-256 cf1e42040f206017d05009940fc8bedbd3459e770b892c8cc73a153e6c4ad0b4 |

On upgrade check that the same cartridges and progress remain. If setup looks stale, verify readiness once and record whether the status recovers. Report installation result separately from first launch, repeat launch and save continuity.
