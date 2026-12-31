# VITA-DATA-01 · port installation and recovery

Baseline b2b918c35 includes the accepted CUSTOM-11 base c2939a772 and CUSTOM-12. No engine, controller, CARTLINK or PSP changes.

## Installation

CARTVAULT → PlayStation Vita → Games accepts the original VPK, PKG and application ZIP route. Select one VPK with accompanying archives, a directory with one VPK, or a ZIP/7z distribution containing one VPK. The application always goes through the Vita host. After native discovery, review each additional component for the installed title. If Android drops temporary access, choose the files again from Game setup. The original selection is never removed.

Use Install Additional Game Data for ZIP/7z, Import extracted data folder for a tree or Add loose files for individual resources and opaque archives. Confirm the exact application or shared folder before committing. Select one destination per transaction. Unrelated resource roots require separate reviews. RAR is outside the pinned Android reader. Runtime modules use Firmware and Dependencies. No package may register a plugin or execute an installer.

## Resolution and safety

Explicit ux0/app/<current native id>/<resources> and ux0/data/<port> layouts take precedence in generic packages. Common wrappers are stripped once. Known ports retain stricter validators. Trusted versioned recipes describe required archives, internal markers, release length and digest. The reviewed manual route works without a recipe. A manual mapping provides no claim about unknown runtime requirements.

The private Vita root must match the native emulator path. The existing maintenance lease, per-title staging, owner receipts and atomic directory swap are reused. Recovery can finish a published receipt after interruption. A competing recorded folder owner blocks writes and removal. Modified files, existing unrelated resources, settings and user directories are protected. Application-local files outside the unchanged import inventory in tracked resource directories are retained before uninstall. Reinstall restores nonconflicting files. Conflicting and executable files remain separate. This does not discover arbitrary saves in unrelated untracked paths. Shared resources have no independent offload toggle.

## Verification

[Developer release](https://github.com/DrDecki/supertux-vita/releases/tag/v1.0) for STUX00001. VPK SHA-256 73b7107ae759bf6c8ed1151a27c5cc71927bfa47e504552664f2668c5f62dda2. Resource ZIP SHA-256 6f3f4b27b50d356464b737c822932d6fcc7db9a65bbd452f835571c773f21b4d.

The JVM fixture read the native title ID from param.sfo and staged the VPK executable in a temporary application tree without executing it. The production resource installer preserved ux0:/data/supertux2/data.zip at 327,223,403 bytes, with 5,136 ZIP entries and SHA-256 cf1e42040f206017d05009940fc8bedbd3459e770b892c8cc73a153e6c4ad0b4. Missing data changed to readable. Confirmed removal of the imported archive. Separate tests cover user progress, interruption, duplicates, native adapters, wrong titles, traversal and owner conflicts.

Device testing remains necessary for native installation, launch, guest reads, reboot, actual saves and repeated play. The reported native stop in 6bcfead4-9980-32b4-8ff0-650230198075 remains unexplained. A clean preflight establishes file readiness only.
