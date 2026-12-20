# WIN-01C — Windows foundation

Status: implementation started; all executable acceptance gates pending.
Baseline: 0809f8b74f13c5662599f92b849e02d9631c752e.

## ADR-001: isolated build
Use a separate Gradle build under cartdeck-windows; no changes to Android settings, dependencies or CI. Compose Desktop is provisional until native ARM64 and rendering proof. Avalonia fallback. Windows x64 and ARM64 are distinct deliverables; no emulated architecture may be labelled native.
## ADR-002: ownership
cartdeck-core is a pure Kotlin module for portable models and contracts. Android remains unchanged until individually tested extraction. Windows shell owns lifecycle and navigation; native runtime owns timing, audio, rendering and input. Canonical design SVG/JSON masters remain under design/. No duplicated brand source. 
## ADR-003: runtime
Engine capability negotiation must precede launch. No fake play/resume or save success. Native ABI is versioned; surface ownership, thread affinity, shutdown and errors must be explicit. Process isolation preferred where supported. Windows default is no controller overlays; physical input first. Switch/Switch 2 and PC game execution excluded.
## ADR-004: distribution
Separate architecture installers, no firmware or ROM redistribution, engine provenance and licensing before bundling. Development installers unsigned unless explicit trusted signing is configured; no public release.
## Acceptance register
All pending: native x64 install/run; native ARM64 install/run; shared real Compose components; actual embedded GBA fixture; physical controller; keyboard; resize/fullscreen; touch; CARTLINK provider handshake; persistent save; performance baseline; Android regression. A shell or ABI header is not gameplay evidence.
