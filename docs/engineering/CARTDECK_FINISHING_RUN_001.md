# Product finishing run 001

PR [471](https://github.com/safetyblade/ROMMachine/pull/471) continues from b96912c83. Compare the raw ARM64 APK against [49082877103](https://github.com/safetyblade/ROMMachine/actions/runs/49082877103), 649,335,615 bytes. The standalone verifier reports the signed APK size and delta. GitHub artifact ZIP sizes include other material and cannot measure the reduction.

| Package | Engineering changes | Acceptance still needed |
| --- | --- | --- |
| Retirement | Removed PC and CARTMOD routes, payloads, discovery and build paths. Retained CARTVAULT and common archive operations. Inventory expects 19 legacy, five modern and seven native implementations across 33 systems. | Check upgrade, library scan, Vault and console management on the canonical APK. |
| PS3 | One PUP selection stages independent engine inputs. Installation happens under each engine at launch. Added surface and lifecycle checks. | Verify both installations, first visible frame, menu, resume and failure diagnostics with real content. A readable surface cannot establish gameplay. |
| Vita | Preserved BIOS, CARTVAULT and Shelf integration. Addressed installer and licence retry state. | Exercise firmware and fonts, VPK, ZIP, PKG, licence retry, front and rear input, rotation, SmartVisual, save, reopen and restore. |
| SafeSave | Added explicit target selection and pre-launch GBA battery destination checks. Covered changed identifiers with synthetic Fantasma data. Unsupported isolation falls back to shared saves. | Test the original owner archive, preservation of current progress and Launch Fresh on device. |
| Profiles | Updated CARTY identity, banner and JUNIOR preset approval. | Check tablet and phone appearance, manager protection and profile switching. |
| CARTLINK | Fixed first-party registry and Showcase open the free PokeDeck deployment externally. No game context crosses the boundary. | The feasibility specification requires SM-S721B pause, memory, audio, input and resume proof before embedding. No embedded companion enabled. |
| Support and input | Aligned client payload and timeout with deployed intake. Local capture verification passed. Live invalid ZIP reached validation. Added Wii U guest input state and protected remapping from menu shortcuts. | Confirm real mail receipt with an authorised ticket, two physical pads and Select mapping. |

No Android target was attached during this run. Keep the owner ledger open, including GC, Wii and N64 GripArc, Metroid Prime Trilogy and XBLA full-game recognition. Do not infer acceptance from compilation, inventory or automated screen tests.
