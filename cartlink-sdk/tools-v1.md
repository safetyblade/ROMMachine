# Native tools v1

See [Public instruments](OPEN.md) for manager-approved panels available to data and web plugins. Bundled session exchange remains provider-specific.

A bundled provider may declare a cartlink-tools.json companion descriptor alongside its existing web manifest. See the public SDK types in cartlink.d.ts. An empty registry grant is the default. The trusted host intersects declared capabilities with the bundled provider grant. A remote site cannot opt itself into these controls. Existing v2 handshakes and 4096-byte reference messages remain unchanged.

SplitRecord maps a validated checklist ID of the form `<edition>-route-<offset>` to a local, reviewed template in reference-v1.json. Groups of 16 share one native session. Older hosts continue to render the individual checklist. Once pinned, choose **Pin tools** in the overlay. Multiple sections can be visible concurrently and can be independently collapsed or removed.

| Capability | Local behavior |
|---|---|
| split, segment, checkpoint, splits | Elapsed real time, current leg, next point and cumulative marks |
| pb, delta, summary | Matching RTA record, last matching checkpoint difference and saved result |
| practice, instructions, checklist | Segment repetition, source order or personal instructions and completion flags |
| stopwatch, countdown, lap, sector | Explicit start and pause, target seconds, cumulative and interval readings |
| score, counter, notes | Two scores, signed increments and local text |
| map, marker | Synthetic Tide Isles viewport and selected location |
| session | User-selected JSON import and export through the Android document picker |

## Time and controls

Start and Split are explicit. The last split finishes. Manual Finish can end early. SplitRecord uses elapsedRealtime across sleep and rotation. The difference between wall and elapsed clocks identifies suspect reboot or clock changes beyond two seconds. An uncertain live timer requires reset. Collapse only hides the readout. Visible readouts refresh ten times per second. Controller bindings observe post-forward port 0 events only while the pinned tool panel is composed. Bind an unused button because the game still receives it. There is no background key hook or automatic game detection.

## Map identity

Use an immutable map ID plus region, area and floor identifiers, independent of display text. Store normalized coordinates from the upper left in [0,1] on both axes. Project a point as (point − centre) × zoom + 0.5 on each axis, then multiply by the viewport extent. The local namespace includes the profile and cartridge. Use sheet-local marker IDs, selection and view position. The demo uses a shared grid visibility setting and up to 128 markers per sheet. No external map tiles or game memory are needed.

## Exchange

Export one personal route from SplitRecord Routes. Pin a route in CARTDECK, enable Exchange and import the file. Newly timed records are RTA. The session keeps the original category records, platform, version, splits in integer milliseconds, route and practice results. Export from Exchange and use the file picker in Settings and Data to add records. Files can contain private notes. No cross-device synchronization occurs. The Android reader accepts at most 1,048,576 characters and 512 checkpoints, each up to 160 characters. Conflicting sessions are rejected. Keep originals and back up first.

## Test evidence

[Timer and checkpoint](../docs/companion-02a/Native-timer.png) and [Tide Isles](../docs/companion-02a/Tide-Isles.png) were rendered under Robolectric in an isolated ComponentActivity with dark Material styling. Neither screenshot shows a running emulator. For host checks run CartlinkToolsTest and CartlinkCatalogueTest. The packaged provider can be exercised with scripts/qa/cartlink/splitrecord_browser.py.

## DeckBench

The bundled workspace selects a workshop via the existing checklist contract. A db- prefix plus the edition ID selects a trusted offline game. Entries mode and ref carry a supported workshop and a local reference ID or none. The native panel exposes only instruments in the game's tool list and requires the host grant. It shares the cartridge/profile preference scope and SimpleClock countdown. Version 1 deckbench.session documents are explicit user exports. No new commands, network APIs or gameplay inputs are added.
