# CARTLINK companion verification · #329

The three sites expose version 1 reference feeds. Their standalone pages do not implement CARTDECK search or pin delivery. CARTDECK packages the public fields and supplies an offline search view under each verified HTTPS origin. The entry URL is local to WebView interception. It is not a deployment prerequisite or a link to visit in a browser.

| Companion | Production origin | safetyblade repository revision | Coverage |
| --- | --- | --- | --- |
| Arcade Scores | https://arcade-scores.vercel.app | arcade-scores@99e773359bb6031141a3a698204fbd722dbc5e18 | 104 partial guides, 416 searchable references and 104 tool pins |
| TrackRecords | https://trackrecords-iota.vercel.app | trackrecords@169039becf2e98dd8605282ec255e3de0f470bf1 | 170 games and variants, 549 presentations, 322 vehicles, 16 reference times |
| DeckBench | https://deckbench-five.vercel.app | deckbench@0cd12c6b86f18de40603691b24fe97a8aa71ccdb | 59 card games, 73 RPGs |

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

The website programme still owns public promotion of SR-01. WORLDMAP still needs a confirmed repository, deployment origin, supported games, icon and prepared adapter.
