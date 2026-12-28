# MATURITY-02 • Integration record

Base 50d805982 / APK 94355703. Owner passes retained. No release authority or CARTLINK changes.

## Storage

Riivolution uses a virtual cartridge URI. Verify the directory and installed choices against the original Wii disc. Reuse the inventory walk for private package bytes. Do not add the original disc size to a mod. CARTPATCH continues through Editions.file ownership. Unknown provider lengths fall back to a read descriptor. Keep measurement completeness separate from availability and removal eligibility.

A review stores a fingerprint locally, independent of protection. Changing ownership, storage identity or observed health invalidates it. Grouped duplicate names without unique evidence have no bulk acknowledgement. Scanner hints are candidates, never proof of dependency ownership. CCI discovery checks NCSD and 3DS system availability. No game, BIOS or save files are moved.

## Gameplay evidence

* [Dolphin 32c61f9 R3M](https://github.com/libretro/dolphin/blob/32c61f9d0e933331bb7087ba57e96883241b4960/Data/Sys/GameSettings/R3M.ini) enables CPU culling but requires EFB and XFB copying and disables deferred copies. The FIFO loop can wait and service CPU requests. Its maximum is not GPU execution time. 56.6% guest speed starves field-driven audio. The reported WBFS and shader maxima alone cannot explain a 514 ms run. Preserve the supported known-pipeline wait and startup priming. No blind preloading or rendering compromise.
* The report now pairs the peak run with calling-thread CPU time and counts consecutive pre-read shortages after priming. A zero CPU sample can also indicate clock unavailability. These samples cannot identify GPU load in isolation. Match APK 94355703 and candidate at the same save, native resolution, display mode and temperature. Measure first launch, repeat launch, visor changes and ten minutes of gameplay. Record speed, run histogram, shortage count and duration, missed frames and thermal state. FAIL remains open.
* [Vita3K d9c2be1 Vulkan](https://github.com/Vita3K/Vita3K/tree/d9c2be18a3df779e0cd06301737251bd80edc99d/vita3k/renderer/src/vulkan) uses staged texture uploads with explicit row stride. The guest dump resolves the next rendered frame by address, pitch and resolution multiplier. The Android surface extent check only establishes presentation. A matching background cannot prove that the glyph atlas, alpha and shader passes succeeded. Compare dump_frame and device capture on the same menu selection before changing rasterisation. An empty dump can indicate a pitch mismatch. No mapped-copy or viewport fix claimed. FAIL remains open.
* Sonic Unleashed fractional PS2 resolution remains pending.

## Motion

Creator → Lighting → Motion & Effects. Stored as validated numeric overrides, including per-property reset. Source art and the twelve factory choices are unchanged. Named designs retain the settings through the same portable palette. Still, high contrast and reduced motion suspend the new effects. One resumed MainActivity clock serves subscribed drawing layers. No clock is installed on gameplay hosts. The frame rate cap is a scheduling target and has not been benchmarked on the phone.

Compare Still with Showcase using the same profile and 200-game Shelf. Repeat a 30-second scroll and five section changes three times per setting. Compare Android frame timeline, PSS, CPU and temperature. Launch gameplay and verify that frontend frame callbacks stop, then return. Match controller and touch inputs. No device measurements were available during source development.

## Collection direction

IDs omit production generation prefixes. Recipes share effect families and use each collection's own accent and period. Original falls back to a static environment and Classic character. Existing Bright, Heritage, metallic, pastel and retro ranges were retained instead of adding duplicate colour editions.

| Collection | Background | Edge treatment | CARTY | Rail | Direction |
|---|---|---|---|---|---|
| aerial-ace | Stars | Prism | Floating | Sequence | Up |
| arcade-strafe | Scan | Prism | Arcade | Alternate | Left |
| arcana-gilded-002 | Stars | Foil | Relaxed | Breathe | Up |
| ascension | Reflection | Polished | Classic | Sequence | Up |
| baseline-rival | Reflection | Prism | Playful | Alternate | Right |
| beach-league | Aurora | Frost | Floating | Breathe | Right |
| boss-rush | Reflection | Edge | Arcade | Alternate | Left |
| buzzer-beater | Reflection | Prism | Playful | Alternate | Right |
| carbon | Scan | Brushed | Robot | Breathe | Left |
| circuit-grand-prix | Reflection | Polished | Arcade | Sequence | Right |
| circuit-ring | Reflection | Brushed | Arcade | Sequence | Left |
| city-sandbox | Still | Polished | Classic | Breathe | Right |
| coral-horizon | Aurora | Frost | Floating | Breathe | Right |
| counter-attack | Reflection | Prism | Playful | Alternate | Right |
| creature-sanctuary | Stars | Foil | Relaxed | Breathe | Right |
| crimson | Reflection | Edge | Arcade | Alternate | Left |
| crystal-eternity | Stars | Frost | Floating | Breathe | Right |
| crystal-portable | Stars | Frost | Floating | Breathe | Right |
| deep-signal | Stars | Prism | Floating | Sequence | Up |
| disc-dawn | Aurora | Polished | Robot | Sequence | Left |
| dos-workshop | Scan | Foil | Arcade | Sequence | Right |
| dual-deck | Aurora | Polished | Robot | Sequence | Left |
| duel-archive | Stars | Foil | Relaxed | Breathe | Up |
| dungeon-rest | Stars | Foil | Relaxed | Breathe | Right |
| eight-bit-revival | Scan | Foil | Arcade | Sequence | Right |
| ember-carbon | Reflection | Edge | Arcade | Alternate | Left |
| emerald-reactor | Scan | Edge | Robot | Sequence | Up |
| evolution-lab | Aurora | Polished | Robot | Sequence | Left |
| fairy-garden | Stars | Foil | Relaxed | Breathe | Right |
| fare-rush | Reflection | Polished | Arcade | Sequence | Right |
| final-round | Reflection | Edge | Arcade | Alternate | Left |
| fusion-sentinel | Scan | Edge | Robot | Sequence | Up |
| glacier-chrome | Stars | Frost | Floating | Breathe | Right |
| glitter-arena | Reflection | Prism | Playful | Alternate | Right |
| ice | Stars | Frost | Floating | Breathe | Right |
| impact-yard | Reflection | Edge | Arcade | Alternate | Left |
| indigo-vault | Scan | Brushed | Robot | Breathe | Left |
| kart-workshop | Reflection | Polished | Arcade | Sequence | Right |
| last-over | Still | Polished | Classic | Breathe | Right |
| light-004 | Still | Polished | Classic | Breathe | Right |
| mecha-hangar | Scan | Edge | Robot | Sequence | Up |
| mermaid-cove | Aurora | Frost | Floating | Breathe | Right |
| midnight-disc | Scan | Brushed | Robot | Breathe | Left |
| moon-prism | Stars | Frost | Floating | Breathe | Right |
| motion-studio | Aurora | Polished | Robot | Sequence | Left |
| neon-hearts | Aurora | Prism | Playful | Alternate | Up |
| night-recon | Scan | Brushed | Robot | Breathe | Left |
| obsidian-theatre | Scan | Brushed | Robot | Breathe | Left |
| ocean | Aurora | Frost | Floating | Breathe | Right |
| orange | Reflection | Polished | Arcade | Sequence | Right |
| orbit-navigator | Stars | Prism | Floating | Sequence | Up |
| orbital-archive | Stars | Prism | Floating | Sequence | Up |
| orbital-vanguard | Stars | Prism | Floating | Sequence | Up |
| oval-legends | Still | Polished | Classic | Breathe | Right |
| peach-court | Aurora | Foil | Playful | Breathe | Right |
| petal-circuit | Aurora | Foil | Playful | Breathe | Right |
| phantom-spirit | Aurora | Frost | Floating | Breathe | Left |
| pixel-museum | Scan | Foil | Arcade | Sequence | Right |
| pocket-advance | Reflection | Brushed | Arcade | Sequence | Left |
| pocket-chromatic | Scan | Prism | Arcade | Alternate | Left |
| pocket-expedition | Stars | Foil | Relaxed | Breathe | Right |
| polygon-playground | Aurora | Polished | Robot | Sequence | Left |
| rally-roadbook | Reflection | Polished | Arcade | Sequence | Right |
| relic-archive | Stars | Foil | Relaxed | Breathe | Up |
| relic-kingdom | Stars | Foil | Relaxed | Breathe | Up |
| remix-lab | Aurora | Prism | Playful | Alternate | Up |
| retro-1989 | Scan | Foil | Arcade | Sequence | Right |
| rhythm-district | Aurora | Prism | Playful | Alternate | Up |
| ribbon-tempo | Aurora | Prism | Playful | Alternate | Up |
| ring-general | Reflection | Foil | Classic | Alternate | Up |
| rose-gold | Aurora | Foil | Playful | Breathe | Right |
| roxy-retro-lounge | Scan | Prism | Playful | Alternate | Right |
| signature-005 | Still | Polished | Classic | Breathe | Right |
| sixteen-bit-dream | Scan | Foil | Arcade | Sequence | Right |
| speed-foundry | Reflection | Brushed | Robot | Sequence | Right |
| starlight-stage | Aurora | Prism | Playful | Alternate | Up |
| stealth-acid-001 | Scan | Brushed | Robot | Breathe | Left |
| strawberry-sprint | Reflection | Prism | Playful | Alternate | Right |
| street-five | Reflection | Polished | Arcade | Sequence | Right |
| street-pocket | Reflection | Brushed | Arcade | Sequence | Left |
| sunbeam-social | Aurora | Foil | Playful | Breathe | Right |
| survivor-academy | Still | Polished | Classic | Breathe | Right |
| sweet-quest | Aurora | Foil | Playful | Breathe | Right |
| three-kingdoms | Stars | Foil | Relaxed | Breathe | Up |
| thunder | Scan | Edge | Robot | Sequence | Up |
| thunder-circuit | Scan | Edge | Robot | Sequence | Up |
| tidal-pearl | Aurora | Frost | Floating | Breathe | Right |
| twin-pocket | Aurora | Polished | Robot | Sequence | Left |
| velocity-cobalt | Reflection | Brushed | Arcade | Sequence | Left |
| violet | Stars | Prism | Floating | Sequence | Up |
| wildbound-forge-003 | Stars | Foil | Relaxed | Breathe | Right |
