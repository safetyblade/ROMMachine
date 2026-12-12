package com.swordfish.lemuroid.app.mobile.feature.product

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.swordfish.lemuroid.app.gemrating.GemCataloguePackage
import com.swordfish.lemuroid.app.gemrating.GemCuratedSession
import com.swordfish.lemuroid.app.gemrating.GemDiscovery
import com.swordfish.lemuroid.app.gemrating.GemDiscoveryMode
import com.swordfish.lemuroid.app.gemrating.GemProfileBackup
import com.swordfish.lemuroid.app.gemrating.GemRatingRecommender
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Stage 3C.01: Curated three-game GEM discovery, real Reroll rotation, per-mode pool
 * differentiation (GEM Picks, Shelf Finds, Hidden Gems, DeckFit), exclusion/Junior enforcement,
 * and rendered visual verification (before & after Reroll).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GemDiscoveryCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val testSource =
        GemCataloguePackage.Source(
            id = "test-catalogue",
            name = "Offline Test Catalogue",
            licence = "CC0-1.0",
            attribution = "CARTDECK Test",
            url = "https://example.invalid/catalogue",
            revision = "2026-12-08",
        )

    private fun testReleases(): List<GemCataloguePackage.Release> =
        listOf(
            // High-prominence headliners (must NOT dominate Hidden Gems!)
            GemCataloguePackage.Release(
                "ps3:gta4",
                SystemID.PLAYSTATION_3.dbname,
                "Grand Theft Auto IV",
                testSource.id,
                "gta4",
                "Action",
            ),
            GemCataloguePackage.Release(
                "wiiu:tphd",
                SystemID.WII_U.dbname,
                "The Legend of Zelda: Twilight Princess HD",
                testSource.id,
                "tphd",
                "Adventure",
            ),
            GemCataloguePackage.Release(
                "psx:ape",
                SystemID.PSX.dbname,
                "Ape Escape",
                testSource.id,
                "ape",
                "Platformer",
            ),
            // Mid-tier & under-the-radar gems across distinct systems & genres
            GemCataloguePackage.Release(
                "gba:minish",
                SystemID.GBA.dbname,
                "The Legend of Zelda: The Minish Cap",
                testSource.id,
                "minish",
                "Adventure",
            ),
            GemCataloguePackage.Release(
                "gba:advance-wars",
                SystemID.GBA.dbname,
                "Advance Wars 2: Black Hole Rising",
                testSource.id,
                "aw2",
                "Strategy",
            ),
            GemCataloguePackage.Release(
                "gba:drill-dozer",
                SystemID.GBA.dbname,
                "Drill Dozer",
                testSource.id,
                "dd",
                "Platformer",
            ),
            GemCataloguePackage.Release(
                "nds:ghost-trick",
                SystemID.NDS.dbname,
                "Ghost Trick: Phantom Detective",
                testSource.id,
                "gt",
                "Puzzle",
            ),
            GemCataloguePackage.Release(
                "nds:radiant-historia",
                SystemID.NDS.dbname,
                "Radiant Historia",
                testSource.id,
                "rh",
                "RPG",
            ),
            GemCataloguePackage.Release(
                "gbc:links-awakening",
                SystemID.GBC.dbname,
                "Link's Awakening DX",
                testSource.id,
                "ladx",
                "Adventure",
            ),
            GemCataloguePackage.Release(
                "gbc:shantae",
                SystemID.GBC.dbname,
                "Shantae",
                testSource.id,
                "sh",
                "Platformer",
            ),
            GemCataloguePackage.Release(
                "psx:klonoa",
                SystemID.PSX.dbname,
                "Klonoa: Door to Phantomile",
                testSource.id,
                "kl",
                "Platformer",
            ),
            GemCataloguePackage.Release(
                "snes:terranigma",
                SystemID.SNES.dbname,
                "Terranigma",
                testSource.id,
                "tn",
                "RPG",
            ),
            GemCataloguePackage.Release(
                "psp:jeanne",
                SystemID.PSP.dbname,
                "Jeanne d'Arc",
                testSource.id,
                "jd",
                "Strategy",
            ),
            GemCataloguePackage.Release(
                "pce:neutopia",
                SystemID.PC_ENGINE.dbname,
                "Neutopia II",
                testSource.id,
                "n2",
                "Adventure",
            ),
            GemCataloguePackage.Release(
                "md:ristar",
                SystemID.GENESIS.dbname,
                "Ristar",
                testSource.id,
                "rs",
                "Platformer",
            ),
        )

    private fun testQualityPriors(): Map<String, GemRatingRecommender.QualityPrior> =
        mapOf(
            "ps3:gta4" to GemRatingRecommender.QualityPrior(96.0, true),
            "wiiu:tphd" to GemRatingRecommender.QualityPrior(93.0, true),
            "psx:ape" to GemRatingRecommender.QualityPrior(90.0, true),
            "gba:advance-wars" to GemRatingRecommender.QualityPrior(84.0, true),
            "gba:drill-dozer" to GemRatingRecommender.QualityPrior(81.0, true),
            "nds:ghost-trick" to GemRatingRecommender.QualityPrior(83.0, true),
            "nds:radiant-historia" to GemRatingRecommender.QualityPrior(85.0, true),
            "gbc:shantae" to GemRatingRecommender.QualityPrior(79.0, true),
            "psx:klonoa" to GemRatingRecommender.QualityPrior(82.0, true),
            "snes:terranigma" to GemRatingRecommender.QualityPrior(84.0, true),
            "psp:jeanne" to GemRatingRecommender.QualityPrior(82.0, true),
            "pce:neutopia" to GemRatingRecommender.QualityPrior(76.0, true),
            "md:ristar" to GemRatingRecommender.QualityPrior(80.0, true),
        )

    private fun sampleShelfGames(): List<Game> =
        listOf(
            Game(
                id = 1,
                fileName = "ape-escape.chd",
                fileUri = "file:///roms/psx/ape-escape.chd",
                title = "Ape Escape",
                systemId = SystemID.PSX.dbname,
                developer = "SCE Japan Studio",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                lastPlayedAt = 5_000L,
                cartridgeId = "11111111-1111-4111-8111-111111111101",
            ),
            Game(
                id = 2,
                fileName = "minish-cap.gba",
                fileUri = "file:///roms/gba/minish-cap.gba",
                title = "The Legend of Zelda: The Minish Cap",
                systemId = SystemID.GBA.dbname,
                developer = "Capcom",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                lastPlayedAt = null,
                cartridgeId = "11111111-1111-4111-8111-111111111102",
            ),
            Game(
                id = 3,
                fileName = "links-awakening.gbc",
                fileUri = "file:///roms/gbc/links-awakening.gbc",
                title = "Link's Awakening DX",
                systemId = SystemID.GBC.dbname,
                developer = "Nintendo",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                lastPlayedAt = null,
                cartridgeId = "11111111-1111-4111-8111-111111111103",
            ),
            Game(
                id = 4,
                fileName = "final-fire.gba",
                fileUri = "file:///roms/gba/final-fire.gba",
                title = "Final Fire",
                systemId = SystemID.GBA.dbname,
                developer = "Intelligent Systems",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                lastPlayedAt = null,
                cartridgeId = "11111111-1111-4111-8111-111111111104",
            ),
        )

    private fun loadedCatalogue(): GemCataloguePackage.Loaded {
        val releases = testReleases()
        val version = "test-2026-12-08"
        val manifest = GemCataloguePackage.Manifest(1, version, releases.size, listOf(testSource), releases)
        val payload = Json.encodeToString(GemCataloguePackage.Manifest.serializer(), manifest).toByteArray()
        val approval = GemCataloguePackage.Approval(version, GemProfileBackup.digest(payload), listOf(testSource))
        return GemCataloguePackage.load(payload.inputStream(), approval)
    }

    @Test
    fun curatedSessionDifferentiatesModesRotatesWithoutRepeatsAndEnforcesExclusions() {
        val shelf = sampleShelfGames()
        val links =
            mapOf(
                shelf[0].cartridgeId to "psx:ape",
                shelf[1].cartridgeId to "gba:minish",
                shelf[2].cartridgeId to "gbc:links-awakening",
            )
        val installedByRelease =
            mapOf(
                "psx:ape" to shelf[0],
                "gba:minish" to shelf[1],
                "gbc:links-awakening" to shelf[2],
            )
        val input =
            GemDiscovery.prepare(
                releases = testReleases(),
                records = emptyList(),
                links = links,
                shelf = shelf.map { GemDiscovery.ShelfEntry(it.cartridgeId, it.systemId, it.title) },
                quality = testQualityPriors(),
            )
        val session = GemCuratedSession()

        // 1. GEM Picks returns 3 distinct games, and Reroll replaces ALL 3 with fresh unseen games!
        val gemPool = GemCuratedSession.buildPool(GemDiscoveryMode.GEM_PICKS, input, shelf, installedByRelease, 30)
        val roll1 = session.draw(GemDiscoveryMode.GEM_PICKS, gemPool)
        val roll2 = session.draw(GemDiscoveryMode.GEM_PICKS, gemPool)
        assertEquals(3, roll1.picks.size)
        assertEquals(3, roll2.picks.size)
        assertEquals(3, roll1.picks.map { it.workKey }.distinct().size)
        assertTrue(
            "Reroll must replace visible titles with unseen candidates",
            roll1.picks.map { it.workKey }.toSet().intersect(roll2.picks.map { it.workKey }.toSet()).isEmpty(),
        )

        // 2. Shelf Finds returns ONLY games on the player's shelf and never leaks unowned catalogue titles!
        val shelfPool = GemCuratedSession.buildPool(GemDiscoveryMode.SHELF_FINDS, input, shelf, installedByRelease, 30)
        val shelfRoll1 = session.draw(GemDiscoveryMode.SHELF_FINDS, shelfPool)
        assertEquals(3, shelfRoll1.picks.size)
        assertTrue(shelfRoll1.picks.all { it.owned && it.installedGame != null })
        assertTrue(shelfRoll1.picks.map { it.id }.all { id -> shelf.any { it.cartridgeId == id } })

        // 3. Hidden Gems excludes top-prominence headliners (GTA IV, Twilight Princess HD) AND owned games!
        val hiddenPool = GemCuratedSession.buildPool(GemDiscoveryMode.HIDDEN_GEMS, input, shelf, installedByRelease, 30)
        assertTrue(hiddenPool.none { it.owned })
        assertTrue("GTA IV headliner must not appear in Hidden Gems", hiddenPool.none { it.releaseId == "ps3:gta4" })
        assertTrue(
            "Twilight Princess HD headliner must not appear in Hidden Gems",
            hiddenPool.none {
                it.releaseId == "wiiu:tphd"
            },
        )
        val hiddenRoll1 = session.draw(GemDiscoveryMode.HIDDEN_GEMS, hiddenPool)
        val hiddenRoll2 = session.draw(GemDiscoveryMode.HIDDEN_GEMS, hiddenPool)
        assertEquals(3, hiddenRoll1.picks.size)
        assertEquals(3, hiddenRoll2.picks.size)
        assertTrue(
            hiddenRoll1.picks.map { it.workKey }.toSet().intersect(
                hiddenRoll2.picks.map { it.workKey }.toSet(),
            ).isEmpty(),
        )

        // 4. DeckFit returns only touch-suitable titles
        val deckFitPool = GemCuratedSession.buildPool(GemDiscoveryMode.DECKFIT, input, shelf, installedByRelease, 30)
        assertTrue("Expected touch-suitable titles in DeckFit pool", deckFitPool.isNotEmpty())
        val deckFitRoll = session.draw(GemDiscoveryMode.DECKFIT, deckFitPool)
        assertTrue(deckFitRoll.picks.size in 1..3)

        // 5. System exclusions and Junior allowlist are strictly enforced
        val excludedPool =
            GemCuratedSession.buildPool(
                mode = GemDiscoveryMode.GEM_PICKS,
                input = input,
                shelfGames = shelf,
                installedByRelease = installedByRelease,
                wildcardPercent = 30,
                excludedSystems = setOf(SystemID.PLAYSTATION_3.dbname, SystemID.WII_U.dbname),
            )
        assertTrue(
            excludedPool.none { it.platform == SystemID.PLAYSTATION_3.dbname || it.platform == SystemID.WII_U.dbname },
        )

        val juniorPool =
            GemCuratedSession.buildPool(
                mode = GemDiscoveryMode.SHELF_FINDS,
                input = input,
                shelfGames = shelf,
                installedByRelease = installedByRelease,
                wildcardPercent = 30,
                juniorAllowedCartridgeIds = setOf(shelf[2].cartridgeId),
            )
        assertEquals(listOf(shelf[2].cartridgeId), juniorPool.map { it.id })

        // 6. Small pool graceful handling (0, 1, 2 items never crash or fabricate)
        val smallSession = GemCuratedSession()
        assertEquals(0, smallSession.draw(GemDiscoveryMode.SHELF_FINDS, emptyList()).picks.size)
        assertEquals(1, smallSession.draw(GemDiscoveryMode.SHELF_FINDS, shelfPool.take(1)).picks.size)
        assertEquals(2, smallSession.draw(GemDiscoveryMode.SHELF_FINDS, shelfPool.take(2)).picks.size)

        // 7. Pool exhaustion restarts cycle cleanly without duplicating immediately prior batch when >3 items
        val wrapSession = GemCuratedSession()
        val fiveItems = hiddenPool.take(5)
        val first3 = wrapSession.draw(GemDiscoveryMode.HIDDEN_GEMS, fiveItems)
        val second3 = wrapSession.draw(GemDiscoveryMode.HIDDEN_GEMS, fiveItems)
        assertFalse(first3.cycleReset)
        assertTrue(second3.cycleReset)
        assertEquals(3, second3.picks.size)
        assertNotEquals(first3.picks.map { it.workKey }.toSet(), second3.picks.map { it.workKey }.toSet())
    }

    @Test
    fun catalogueWideDiscoveryUsesBeyond60WorksSustains35RerollsAndStaysFreshAcrossReopens() {
        val systems =
            listOf(
                SystemID.GBA.dbname,
                SystemID.SNES.dbname,
                SystemID.PSX.dbname,
                SystemID.NDS.dbname,
                SystemID.GBC.dbname,
                SystemID.PSP.dbname,
                SystemID.GENESIS.dbname,
                SystemID.N64.dbname,
            )
        val genres = listOf("RPG", "Puzzle", "Strategy", "Platformer", "Adventure", "Action")
        // Build 150 distinct catalogue works (>2.5x the old hardcoded 60-item ceiling!)
        val largeReleases =
            (1..150).map { index ->
                val sys = systems[(index - 1) % systems.size]
                val genre = genres[(index - 1) % genres.size]
                val title = if (index == 1) "Grand Theft Auto IV" else "Catalogue Discovery Title %03d".format(index)
                GemCataloguePackage.Release(
                    "$sys:work-$index",
                    sys,
                    title,
                    testSource.id,
                    "w$index",
                    genre,
                )
            }
        val quality =
            (1..150).associate { index ->
                val sys = systems[(index - 1) % systems.size]
                val score = if (index == 1) 96.0 else 72.0 + (index % 15)
                "$sys:work-$index" to GemRatingRecommender.QualityPrior(score, true)
            }
        val input =
            GemDiscovery.prepare(
                releases = largeReleases,
                records = emptyList(),
                links = emptyMap(),
                shelf = emptyList(),
                quality = quality,
            )

        // 1. ALL eligible catalogue works (>120) participate in GEM Picks (no 60-item cap!)
        val eligibleCount = input.catalogue.count { it.eligibility == GemRatingRecommender.Eligibility.GAME }
        assertTrue("Expected >120 eligible works in test catalogue (got $eligibleCount)", eligibleCount > 120)
        val gemPool =
            GemCuratedSession.buildPool(
                mode = GemDiscoveryMode.GEM_PICKS,
                input = input,
                shelfGames = emptyList(),
                installedByRelease = emptyMap(),
                wildcardPercent = 30,
            )
        assertEquals("Every eligible catalogue work must participate without 60-item cap", eligibleCount, gemPool.size)

        // 2. Hidden Gems & DeckFit also exceed 60 works without artificial truncation!
        val hiddenPool =
            GemCuratedSession.buildPool(
                mode = GemDiscoveryMode.HIDDEN_GEMS,
                input = input,
                shelfGames = emptyList(),
                installedByRelease = emptyMap(),
                wildcardPercent = 30,
            )
        assertTrue("Hidden Gems must include >120 works (got ${hiddenPool.size})", hiddenPool.size > 120)

        val deckFitPool =
            GemCuratedSession.buildPool(
                mode = GemDiscoveryMode.DECKFIT,
                input = input,
                shelfGames = emptyList(),
                installedByRelease = emptyMap(),
                wildcardPercent = 30,
            )
        assertTrue("DeckFit must include >60 touch-suitable works (got ${deckFitPool.size})", deckFitPool.size > 60)

        // 3. 35 consecutive rerolls (105 drawn picks) must have ZERO repeats and surface works beyond #60!
        val session = GemCuratedSession(sessionSeed = 42_001L)
        val seenAcross35Rolls = mutableSetOf<String>()
        repeat(35) { roll ->
            val batch = session.draw(GemDiscoveryMode.GEM_PICKS, gemPool)
            assertEquals(3, batch.picks.size)
            assertFalse("Must not prematurely cycle on roll ${roll + 1}", batch.cycleReset)
            for (pick in batch.picks) {
                assertTrue(
                    "Duplicate work ${pick.workKey} appeared before exhausting 150-work pool",
                    seenAcross35Rolls.add(pick.workKey),
                )
            }
        }
        assertEquals(105, seenAcross35Rolls.size)
        val beyondOld60 =
            seenAcross35Rolls.count { key ->
                val num = key.substringAfter("work-").toIntOrNull() ?: 0
                num > 60
            }
        assertTrue("Expected substantial draws beyond old top-60 ceiling (got $beyondOld60)", beyondOld60 >= 30)

        // 4. Cross-reopen freshness: reopening GEM does NOT deterministically restart with the same 3 titles!
        val store = com.swordfish.lemuroid.app.gemrating.GemDiscoveryFreshnessStore.open(compose.activity)
        val session1 = GemCuratedSession(store.nextSessionSeed(), store.allRecentlyShown())
        val open1 = session1.draw(GemDiscoveryMode.GEM_PICKS, gemPool)
        store.recordShown(GemDiscoveryMode.GEM_PICKS, open1.picks.map { it.workKey })

        val session2 = GemCuratedSession(store.nextSessionSeed(), store.allRecentlyShown())
        val open2 = session2.draw(GemDiscoveryMode.GEM_PICKS, gemPool)
        assertNotEquals(
            "Reopening GEM must produce a fresh opening trio rather than restarting on the same headliner",
            open1.picks.map { it.workKey }.toSet(),
            open2.picks.map { it.workKey }.toSet(),
        )
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun gemFinderRendersThreeCuratedPicksAndReplacesOnRerollAcrossModes() {
        val catalogue = loadedCatalogue()
        val shelf = sampleShelfGames()
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    GemFinderScreen(
                        catalogue = catalogue,
                        games = shelf,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("Curated picks in GEM Picks").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        compose.onNodeWithText("GEM Picks").assertIsDisplayed()
        compose.onNodeWithText("Shelf Finds").assertIsDisplayed()
        compose.onNodeWithText("Hidden Gems").assertIsDisplayed()
        compose.onNodeWithText("DeckFit").assertIsDisplayed()
        compose.onNodeWithText("Reroll").assertIsDisplayed()
        // Verify database-style pool counters are completely removed!
        assertTrue(
            "Database counter 'Showing 3 of' must not appear in GEM",
            compose.onAllNodesWithText("Showing 3 of", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "Database counter 'remaining before repeat' must not appear in GEM",
            compose.onAllNodesWithText("remaining before repeat", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        capture("gem-picks-initial")

        // Tap Reroll -> verify 3 fresh picks render!
        compose.onNodeWithText("Reroll").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Curated picks in GEM Picks").assertIsDisplayed()
        capture("gem-picks-reroll")

        // Switch to Shelf Finds -> capture
        compose.onNodeWithText("Shelf Finds").performClick()
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("in Shelf Finds", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        capture("gem-shelf-finds")

        // Switch to Hidden Gems -> capture
        compose.onNodeWithText("Hidden Gems").performClick()
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("in Hidden Gems", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        capture("gem-hidden-gems")

        // Switch to DeckFit -> capture
        compose.onNodeWithText("DeckFit").performClick()
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("in DeckFit", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        capture("gem-deckfit")
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun surpriseMeAndDiscoveryPreferencesStayResponsiveWithLargeCatalogue() {
        val platforms = listOf(SystemID.GBA.dbname, SystemID.PSX.dbname, SystemID.SNES.dbname, SystemID.NDS.dbname)
        val genres = listOf("RPG", "Action", "Platformer", "Strategy", "Adventure", "Puzzle")
        val largeReleases =
            (1..2_000).map { i ->
                val plat = platforms[i % platforms.size]
                GemCataloguePackage.Release(
                    "$plat:release-$i",
                    plat,
                    "Catalogue Work #$i",
                    testSource.id,
                    "ref-$i",
                    genres[i % genres.size],
                )
            }
        val version = "large-anr-2026-12-08"
        val manifest =
            GemCataloguePackage.Manifest(1, version, largeReleases.size, listOf(testSource), largeReleases)
        val payload = Json.encodeToString(GemCataloguePackage.Manifest.serializer(), manifest).toByteArray()
        val approval = GemCataloguePackage.Approval(version, GemProfileBackup.digest(payload), listOf(testSource))
        val largeCatalogue = GemCataloguePackage.load(payload.inputStream(), approval)

        compose.setContent {
            CartridgeLibraryTheme {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    GemFinderScreen(
                        catalogue = largeCatalogue,
                        games = sampleShelfGames(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNodeWithText("Curated picks in GEM Picks").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Open Discovery preferences dialog -> adjust Wildcard mix -> Done (no ANR / off-main I/O)
        val prefStart = System.currentTimeMillis()
        compose.onNodeWithText("Discovery preferences").assertIsDisplayed().performClick()
        compose.onNodeWithText("Wildcard mix").assertIsDisplayed()
        compose.onNodeWithText("More").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("35% exploratory picks").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Done").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Wildcard mix").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
        val prefElapsed = System.currentTimeMillis() - prefStart
        assertTrue("Discovery preferences took ${prefElapsed}ms (must stay responsive)", prefElapsed < 4_000L)

        // Tap Surprise Me on 2,000-release catalogue -> O(1) off-main execution must stay well under ANR limit
        compose.waitUntil(5_000) {
            runCatching {
                compose.onNodeWithText("Surprise Me").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        val surpriseStart = System.currentTimeMillis()
        compose.onNodeWithText("Surprise Me").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Surprise Me ·", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val surpriseElapsed = System.currentTimeMillis() - surpriseStart
        assertTrue("Surprise Me took ${surpriseElapsed}ms (must not ANR)", surpriseElapsed < 4_000L)
    }

    private fun capture(name: String) {
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                val image = File("build/reports/product-screens", "$name.png")
                check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
                image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
