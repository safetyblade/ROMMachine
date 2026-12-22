# CARTLINK companion verification · #329

The three sites expose version 1 reference feeds. Their standalone pages do not implement CARTDECK search or pin delivery. CARTDECK packages the public fields and supplies an offline search view under each verified HTTPS origin. The entry URL is local to WebView interception. It is not a deployment prerequisite or a link to visit in a browser.

| Companion | Production origin | safetyblade repository revision | Coverage |
| --- | --- | --- | --- |
| Arcade Scores | https://arcade-scores.vercel.app | arcade-scores@6ef37f7b9f0a581369744c87c3fec14ac2390e51 | 50 guides, 200 guide and practice records |
| TrackRecords | https://trackrecords-iota.vercel.app | trackrecords@2b3bcc1584a0bef40f0aace94da7dd0b02119618 | 9 games, 61 circuit presentations, 51 cars, 16 reference times |
| DeckBench | https://deckbench-five.vercel.app | deckbench@0cd12c6b86f18de40603691b24fe97a8aa71ccdb | 59 card games, 73 RPGs |

At review, each production origin returned HTTP 200. The deployed js/cartlink.js and js/store.js files and Arcade Scores js/guides.js matched the pinned source byte for byte. The generator builds from an empty store. Personal decks, scores and runs are excluded. Updates require a reviewed snapshot and an app update.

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

## Website delivery dependencies

SplitRecord at https://splitrecord.vercel.app (safetyblade/splitrecord@c0fd18373e7340e99328592460f9ec3a2c13c218) exports a selected personal run. The website programme still needs to supply a consented browsing bridge or public reference catalogue. No guest samples or backup files are used as reference data. WORLDMAP needs a confirmed repository, deployment origin, supported games, icon and prepared adapter. Neither is registered. Verify the artifacts and origin before enabling either.
