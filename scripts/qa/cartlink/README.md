# CARTLINK companion verification · #329

The three sites expose version 1 reference feeds. Their standalone pages do not implement CARTDECK search or pin delivery. CARTDECK packages the public fields and supplies an offline search view under each verified HTTPS origin. The entry URL is local to WebView interception. It is not a deployment prerequisite or a link to visit in a browser.

| Companion | Production origin | safetyblade repository revision | Coverage |
| --- | --- | --- | --- |
| Arcade Scores | https://arcade-scores.vercel.app | arcade-scores@99e773359bb6031141a3a698204fbd722dbc5e18 | 104 partial guides, 416 searchable references and 104 tool pins |
| TrackRecords | https://trackrecords-iota.vercel.app | trackrecords@baacc90fbb4838ca239a4ec9a25cddea3dd00c6b | 170 games and variants, 549 presentations, 322 vehicles, 16 reference times |
| DeckBench | https://deckbench-five.vercel.app | deckbench@2703117a236192ccf9a45d923acef00cc19d4665 | 72 card games, 205 RPGs |

At the original #329 review, each production origin returned HTTP 200. The deployed js/cartlink.js and js/store.js files and Arcade Scores js/guides.js matched the pinned source byte for byte. The generator builds from an empty store. Personal decks, scores and runs are excluded. Updates require a reviewed snapshot and an app update.

## Reproduction

1. Check out each reviewed repository under one directory and compare the deployed files above using curl and cmp. Run node tests/run-tests.js inside each checkout.
2. From the ROMMachine root run the following with Node, Python Playwright and Chromium installed.

```sh
node scripts/qa/cartlink/catalogues.cjs /path/to/checkouts
python scripts/qa/cartlink/workspaces.py
./gradlew :lemuroid-app:testFreeBundleDebugUnitTest --tests '*CartlinkCatalogueTest'
git diff --exit-code -- lemuroid-app/src/main/assets/cartlink lemuroid-app/src/test/resources/cartlink
```

The browser test intercepts every request, transfers a MessagePort, negotiates v2 and exercises context, manual changes, filtering, no matches, details, input tools, controller keys, pinning, rotation and missing data. The JVM suite validates the exported payloads against CARTDECK's actual protocol and reopens representative pins. A WebView exists only inside the selected workspace. Disposal closes its channels, stops loading and destroys the view. Native pins do not need a browser or a polling loop.

## Measurement boundaries

The Chromium test reports elapsed navigation to matched selection, change in collected JS heap from a blank tab and task time over one idle second. On a shared Linux runner during compilation, Arcade Scores measured 397 ms / 2,492,388 B / 3.25 ms, TrackRecords 265 ms / 496,128 B / 1.52 ms and DeckBench 137 ms / 985,444 B / 1.68 ms. Four intercepted resources loaded per session. These are single browser observations, sensitive to runner load. They exclude Android process memory, game frame times and physical controller latency.

For owner and Marcus QA, upgrade over build 93854739 without clearing data. Verify profiles, layouts, saves, existing pins and settings. Compare the same device, game scene and control sequence for 60 seconds before opening, while a native card is pinned and after dismissal. Record CARTDECK frame timing, process PSS using adb shell dumpsys meminfo, renderer CPU and request activity. Check rotation, controller and touch in docked, floating and full screen. Repeat offline. Verify PokéDeck and FIGHTDEX including their previous shortcuts. In CARTVAULT verify the Deluxe success screen, report, return, launch and storage actions and a genuine dependency failure.

## SplitRecord SR-01

The built-in companion packages the reference entry from [safetyblade/splitrecord at 9a91ef0](https://github.com/safetyblade/splitrecord/tree/9a91ef00028ea2ff8817e3afb3272b239fd9dabf), version 1.0.0-rc.1. The source manifest fixes the HTTPS origin to splitrecord.vercel.app. The public manifest and cartlink-reference.html both returned 404 during integration. The Android host intercepts the entry and eight reviewed dependencies locally and denies other paths. No production deployment, remote installation or website fallback is required. The standalone logbook and guest sample store are excluded. Licenses accompany the packaged assets.

The six games are Super Mario 64, Kirby’s Dream Land, NES Open Tournament Golf, The Legend of Zelda: A Link to the Past, Celeste and Minecraft Java Edition. Only the four matching console editions receive automatic context. Manual choice remains available for all six. Explore Games, Categories, Routes, Runs and PBs. Test manual override, no results, keyboard focus, touch, orientation and both parts of the 120 Star route. Confirm native checklists survive reopening and remain scoped to this cartridge. A PB requires reviewing and explicitly sharing one exported run for this session. Do not assume access to the standalone site's storage.

Use a clean checkout of the pin above. Run `npm ci`, `npm run lint`, `npm test`, `npm run build` and `node tests/production.mjs` there. Then from ROMMachine run

```sh
python3 scripts/qa/cartlink/splitrecord.py /path/to/splitrecord
python3 scripts/qa/cartlink/splitrecord_browser.py
./gradlew :lemuroid-app:testFreeBundleDebugUnitTest --tests '*CartlinkCatalogueTest'
```

The packaging script gives the compiled reference resources stable filenames. The host-owned navigation.js adds directional focus inside the document. Browser checks use an intercepted origin and real MessageChannel. Android tests validate the captured result and checklist messages against the native parser and pin store. Physical WebView and gameplay checks remain required.

## Website delivery dependencies

The website programme still owns public promotion of SR-01. WORLDMAP is retired by owner decision. WM-01 is cancelled. Shared schematics, markers and TrackRecords maps remain supported.

## TrackRecords TR-02

The TrackRecords snapshot includes a shared view, versioned public reference, map licence and a game index with platform-specific aliases. A title collision returns no exact match, leaving manual selection available. The original nine game identifiers retain title fallback. Games without mapped vehicles or circuits can use named manual entries. A registered game does not guarantee emulator compatibility.

The browser harness covers 1,057 references and 170 Race Engineer requests. Run the CartlinkToolsTest class as well as CartlinkCatalogueTest. Its GT7 fixture came from the website export on PlayStation 4, Monza and the Mazda 787B. A successful Robolectric run writes tr.png, tr-timer.png and race-export.json in lemuroid-app/build/reports. Open the same combination in the website and import the file in the CARTLINK section. Reimporting the same file should leave only one instance of each ID. Never import the fixtures into personal profiles.

The local workspace uses the existing nonce and MessagePort protocol. Only the selection is sent to the pin. Choose instruments to enable the native tools. Results contains explicit file exchange. Track markers use unit coordinates and the real circuit layer of the shared map tool. Lap and sector events reference ToolClock marks. Refuelling, tyre condition, position and achievements are manual. Refer to the site's Coverage.md for remaining roster and source gaps.

On shared Linux Chromium, five isolated offline opens measured 349.1 ms median to game context, 2,345,144 bytes median collected heap increase and 1.87 ms median task duration over an idle second. This captures the cost of the larger catalogue. Actual phone launch time, emulator performance and controller passthrough require the connected build and hardware.

## DeckBench DB-02

The reviewed public snapshot is identical to the catalogue served by the website PR. The v1 web descriptor can advertise 100 titles. The offline index carries all 277 editions. Select a game or a card, character, spell or equipment reference and pin the corresponding workshop. Choose instruments controls visibility in the existing pin. Keep retains individual entries beside the active list. Choosing another edition opens its own local data. Android never reads game memory.

The workspace browser test creates 2,721 DeckBench reference payloads and 2,772 workshop requests including both modes for hybrids. The controller test exercises browser focus keys. It does not certify a physical controller. Run both CartlinkCatalogueTest and CartlinkToolsTest. The latter exercises the native counter, deck, party and manual checklist, reads a website sample and emits build/reports/deck.json inside lemuroid-app for the website import test.

Export a copy before importing. The deckbench.session v1 envelope replaces one matching edition. Clock settings transfer but a running Android monotonic clock stays local. Unknown construction rules remain incomplete. Existing save paths, controller routing, dock measurements and other providers are unchanged. Verify on hardware with a previous profile, portrait and landscape, dual-screen layouts, process death, offline cold launch and simultaneous overlays before release.
