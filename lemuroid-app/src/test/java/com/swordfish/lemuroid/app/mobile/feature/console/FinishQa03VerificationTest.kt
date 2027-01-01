package com.swordfish.lemuroid.app.mobile.feature.console

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.XboxGameMenu
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.XboxMenuCapabilities
import com.swordfish.lemuroid.app.mobile.feature.help.HelpActionTarget
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreCatalog
import com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreScreen
import com.swordfish.lemuroid.app.mobile.feature.home.HomeScreen
import com.swordfish.lemuroid.app.mobile.feature.home.HomeViewModel
import com.swordfish.lemuroid.app.mobile.feature.home.useFloatingShelfActions
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkProtocol
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRegistry
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionResources
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionState
import com.swordfish.lemuroid.app.mobile.feature.main.PokeDeckReferenceEnricher
import com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay
import com.swordfish.lemuroid.app.mobile.feature.main.setCompanionEnabled
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagement
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagementPreviewState
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.CustomisationStudioScreen
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfCell
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfSection
import com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.StorageOperationKind
import com.swordfish.lemuroid.app.shared.game.ps3.Armsx3SampleDecision
import com.swordfish.lemuroid.app.shared.game.ps3.LibretroReturnDecision
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStateMachine
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.shared.support.SupportReportStore
import com.swordfish.lemuroid.app.utils.android.CartdeckProcessRole
import com.swordfish.lemuroid.app.utils.android.processRoleForName
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
class FinishQa03VerificationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val screenshotDir = File("build/reports/finish-qa-03")

    @After
    fun cleanupLocks() {
        GameProcessLock.releaseExclusiveForTesting()
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val root: View = compose.activity.window.decorView.rootView
        val bitmap =
            Bitmap.createBitmap(
                root.width.coerceAtLeast(1),
                root.height.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        root.draw(Canvas(bitmap))
        screenshotDir.mkdirs()
        File(screenshotDir, "$name.png").outputStream().use { out ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        bitmap.recycle()
    }

    private fun sampleGame(
        id: Int,
        title: String,
        fileName: String,
        systemId: String = "gba",
    ) = Game(
        id = id,
        fileName = fileName,
        fileUri = "file:///roms/$systemId/$fileName",
        title = title,
        systemId = systemId,
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 1L,
        cartridgeId = "qa03-$systemId-$id",
    )

    private fun appearanceFor(id: String): ShelfAppearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), id)

    private fun enrichedPikachuReference(): CartlinkReference {
        val nonce = "qa03-live-nonce"
        val v1Pin =
            """{"v":1,"type":"pin","nonce":"$nonce","title":"Pikachu · Gen 3",""" +
                """"body":"#25 electric · 2× ground · 0.5× flying, steel, electric"}"""
        val parsed =
            requireNotNull(
                CartlinkProtocol.parseMessage(v1Pin, nonce, CartlinkRegistry.pokedeck, profileAllowed = true),
            )
        val resources = CompanionResources()
        resources.seedJsonForTesting(
            Uri.parse("https://pokeapi.co/api/v2/pokemon/25"),
            """
            {
              "id": 25,
              "name": "pikachu",
              "types": [{"type": {"name": "electric"}}],
              "abilities": [
                {"ability": {"name": "static"}, "is_hidden": false},
                {"ability": {"name": "lightning-rod"}, "is_hidden": true}
              ],
              "stats": [
                {"base_stat": 35, "stat": {"name": "hp"}},
                {"base_stat": 55, "stat": {"name": "attack"}},
                {"base_stat": 40, "stat": {"name": "defense"}},
                {"base_stat": 50, "stat": {"name": "special-attack"}},
                {"base_stat": 50, "stat": {"name": "special-defense"}},
                {"base_stat": 90, "stat": {"name": "speed"}}
              ],
              "moves": [
                {"move": {"name": "thunder-shock"}, "version_group_details": [{"level_learned_at": 1, "move_learn_method": {"name": "level-up"}}]},
                {"move": {"name": "quick-attack"}, "version_group_details": [{"level_learned_at": 11, "move_learn_method": {"name": "level-up"}}]},
                {"move": {"name": "thunder-wave"}, "version_group_details": [{"level_learned_at": 8, "move_learn_method": {"name": "level-up"}}]},
                {"move": {"name": "thunderbolt"}, "version_group_details": [{"level_learned_at": 26, "move_learn_method": {"name": "level-up"}}]}
              ]
            }
            """.trimIndent(),
        )
        resources.seedJsonForTesting(
            Uri.parse("https://pokeapi.co/api/v2/pokemon-species/25"),
            """
            {
              "flavor_text_entries": [
                {"language": {"name": "en"}, "flavor_text": "When several of these Pokémon gather, their electricity could build and cause lightning storms."}
              ],
              "evolution_chain": {"url": "https://pokeapi.co/api/v2/evolution-chain/10/"}
            }
            """.trimIndent(),
        )
        resources.seedJsonForTesting(
            Uri.parse("https://pokeapi.co/api/v2/evolution-chain/10"),
            """
            {
              "chain": {
                "species": {"name": "pichu"},
                "evolves_to": [
                  {
                    "species": {"name": "pikachu"},
                    "evolves_to": [
                      {"species": {"name": "raichu"}, "evolves_to": []}
                    ]
                  }
                ]
              }
            }
            """.trimIndent(),
        )
        return PokeDeckReferenceEnricher.enrich(parsed, CartlinkRegistry.pokedeck, resources)
    }

    // -------------------------------------------------------------------------
    // QA03-A: PlayStation Vita activation & process/storage lease recovery
    // -------------------------------------------------------------------------

    @Test
    fun qa03A_processRolesAndScopedMaintenanceLeasePreventStorageLockSelfConflict() {
        val pkg = "com.swordfish.lemuroid"
        assertEquals(CartdeckProcessRole.MAIN, processRoleForName(pkg, pkg))
        assertEquals(CartdeckProcessRole.MULTI_MODE_CONSOLE, processRoleForName("$pkg:vita", pkg))
        assertEquals(CartdeckProcessRole.MULTI_MODE_CONSOLE, processRoleForName("$pkg:ps3", pkg))
        assertEquals(CartdeckProcessRole.MAINTENANCE, processRoleForName("$pkg:citra_maintenance", pkg))
        assertEquals(CartdeckProcessRole.MAINTENANCE, processRoleForName("$pkg:wii_maintenance", pkg))
        assertEquals(CartdeckProcessRole.GAMEPLAY, processRoleForName("$pkg:game", pkg))
        assertEquals(CartdeckProcessRole.GAMEPLAY, processRoleForName("$pkg:dolphin", pkg))

        val ctx = compose.activity
        val existingContent =
            File(ctx.filesDir, "cartdeck/vita-owner/preserved.txt").apply {
                parentFile?.mkdirs()
                writeText("existing-installed-content")
            }

        // 1. Cold-start firmware install -> separate font install -> readiness -> catalogue refresh consecutively
        runBlocking {
            val steps = mutableListOf<StorageOperationKind>()
            val operations =
                listOf(
                    StorageOperationKind.FIRMWARE_INSTALL,
                    StorageOperationKind.FIRMWARE_INSTALL,
                    StorageOperationKind.CATALOGUE_DISCOVERY,
                    StorageOperationKind.GAME_INSTALL,
                )
            for (op in operations) {
                val outcome =
                    GameProcessLock.withMaintenanceLease(ctx, op) {
                        assertEquals(op, GameProcessLock.activeOperation())
                        steps.add(op)
                    }
                assertEquals(
                    "Consecutive maintenance op $op must succeed cleanly",
                    MaintenanceLeaseOutcome.ACQUIRED,
                    outcome,
                )
                assertNull("Lease must be released after $op", GameProcessLock.activeOperation())
            }
            assertEquals(4, steps.size)
        }

        // 2. Concurrent maintenance rejection while an operation holds the lease
        runBlocking {
            val secondResult =
                async {
                    delay(40)
                    GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.CATALOGUE_DISCOVERY) {
                        error("Must never run concurrently")
                    }
                }
            val firstResult =
                GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.FIRMWARE_INSTALL) {
                    delay(120)
                }
            assertEquals(MaintenanceLeaseOutcome.ACQUIRED, firstResult)
            assertEquals(MaintenanceLeaseOutcome.GAME_OR_OPERATION_ACTIVE, secondResult.await())
        }

        // 3. Maintenance rejected while active gameplay owns exclusive lock; succeeds cleanly after exit
        GameProcessLock.acquire(ctx)
        assertEquals(StorageOperationKind.GAMEPLAY, GameProcessLock.activeOperation())
        runBlocking {
            val blocked =
                GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.FIRMWARE_INSTALL) {
                    error("Must not run while gameplay is active")
                }
            assertEquals(MaintenanceLeaseOutcome.GAME_OR_OPERATION_ACTIVE, blocked)
        }
        GameProcessLock.releaseExclusiveForTesting()
        runBlocking {
            val afterExit =
                GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.CATALOGUE_DISCOVERY) {
                    assertEquals(StorageOperationKind.CATALOGUE_DISCOVERY, GameProcessLock.activeOperation())
                }
            assertEquals(MaintenanceLeaseOutcome.ACQUIRED, afterExit)
        }

        // 4. Maintenance rejected while SafeSave owns SaveStorageLease; retry succeeds after release
        val saveLease = requireNotNull(SaveStorageLease.acquire(ctx))
        runBlocking {
            val busy =
                GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.GAME_INSTALL) {
                    error("Must not run while SafeSave holds lease")
                }
            assertEquals(MaintenanceLeaseOutcome.SAFESAVE_BUSY, busy)
        }
        saveLease.close()

        // 5. Cancellation/error inside maintenance releases lock cleanly so retry succeeds
        runBlocking {
            runCatching {
                GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.FIRMWARE_INSTALL) {
                    throw IllegalStateException("Simulated installer interruption")
                }
            }
            assertNull(GameProcessLock.activeOperation())
            val retry = GameProcessLock.withMaintenanceLease(ctx, StorageOperationKind.FIRMWARE_INSTALL) {}
            assertEquals(MaintenanceLeaseOutcome.ACQUIRED, retry)
        }

        assertTrue("Existing installed Vita content must remain intact", existingContent.isFile)
        assertEquals("existing-installed-content", existingContent.readText())
    }

    // -------------------------------------------------------------------------
    // QA03-B: PlayStation 3 evidence-based 13-stage launch state machine
    // -------------------------------------------------------------------------

    @Test
    fun qa03B_ps3LaunchStateMachineToleratesArmsx3StartupHandoffAndClassifiesRealFailures() {
        val armsx3 = Ps3LaunchStateMachine("armsx3", startupHandoffGraceMs = 20_000L, stoppedConfirmationSamples = 2)
        assertEquals(Ps3LaunchStage.LAUNCH_REQUESTED, armsx3.stage)

        // Stage progression up to boot acceptance
        armsx3.advanceTo(Ps3LaunchStage.STORAGE_ACCESS_ACQUIRED)
        armsx3.advanceTo(Ps3LaunchStage.NATIVE_ENGINE_INITIALIZED)
        armsx3.advanceTo(Ps3LaunchStage.FIRMWARE_READY)
        armsx3.advanceTo(Ps3LaunchStage.RENDERING_SURFACE_PREPARED)
        armsx3.advanceTo(Ps3LaunchStage.GAME_MEDIA_STAGED)
        armsx3.advanceTo(Ps3LaunchStage.NATIVE_BOOT_REQUESTED)
        armsx3.onBootAccepted(nowMs = 1_000L)
        assertEquals(Ps3LaunchStage.BOOT_ACCEPTED, armsx3.stage)

        // Tick 1 after boot acceptance: native state == 0 (STOPPED) during async thread handoff -> MUST NOT FAIL
        val tick1 = armsx3.evaluateArmsx3Sample(state = 0, framePeriodNs = 0L, progressMessage = "", nowMs = 1_500L)
        assertTrue(
            "Initial STOPPED after boot acceptance must wait during handoff",
            tick1 is Armsx3SampleDecision.Continue,
        )

        // Progress message activity extends startup grace
        val tick2 =
            armsx3.evaluateArmsx3Sample(
                state = 0,
                framePeriodNs = 0L,
                progressMessage = "Compiling PPU modules…",
                nowMs = 18_000L,
            )
        assertTrue(tick2 is Armsx3SampleDecision.Continue)

        // Guest transitions LOADING (1) -> RUNNING (3) -> first frame -> interactive gameplay
        val loading = armsx3.evaluateArmsx3Sample(state = 1, framePeriodNs = 0L, progressMessage = "", nowMs = 19_000L)
        assertTrue(loading is Armsx3SampleDecision.Continue)
        assertEquals(Ps3LaunchStage.GUEST_INITIALIZATION, armsx3.stage)
        assertTrue(armsx3.hasObservedActiveGuest)

        val running =
            armsx3.evaluateArmsx3Sample(
                state = 3,
                framePeriodNs = 16_666_666L,
                progressMessage = "",
                nowMs = 20_000L,
            )
        assertTrue(running is Armsx3SampleDecision.Continue && running.hasFrameTiming)
        assertEquals(Ps3LaunchStage.GUEST_RUNNING, armsx3.stage)

        armsx3.onFirstFramePresented()
        assertEquals(Ps3LaunchStage.INTERACTIVE_GAMEPLAY, armsx3.stage)

        // Transient single STOPPED sample after active guest (e.g. PS3 self-exec transition) does not prematurely fail;
        // 2 consecutive STOPPED samples confirm terminal failure.
        val transientStop =
            armsx3.evaluateArmsx3Sample(
                state = 0,
                framePeriodNs = 0L,
                progressMessage = "",
                nowMs = 21_000L,
            )
        assertTrue(transientStop is Armsx3SampleDecision.Continue)
        val confirmedStop =
            armsx3.evaluateArmsx3Sample(
                state = 0,
                framePeriodNs = 0L,
                progressMessage = "",
                nowMs = 21_500L,
            )
        assertTrue(confirmedStop is Armsx3SampleDecision.ConfirmedFailure)
        assertEquals(Ps3LaunchStage.CONFIRMED_FAILURE, armsx3.stage)
        assertEquals(Ps3LaunchStage.INTERACTIVE_GAMEPLAY, armsx3.lastVerifiedStage)

        val moduleFailure = Ps3LaunchStateMachine("armsx3")
        moduleFailure.onBootAccepted(1_000L)
        moduleFailure.evaluateArmsx3Sample(1, 0L, "Loading game modules", 1_500L)
        moduleFailure.evaluateArmsx3Sample(0, 0L, "", 2_000L)
        val moduleStop = moduleFailure.evaluateArmsx3Sample(0, 0L, "", 2_500L)
        assertTrue(moduleStop is Armsx3SampleDecision.ConfirmedFailure)
        assertEquals(Ps3LaunchStage.CONFIRMED_FAILURE, moduleFailure.stage)
        assertEquals(Ps3LaunchStage.GUEST_INITIALIZATION, moduleFailure.lastVerifiedStage)

        // FROZEN (5) immediately confirms failure
        val frozenMachine = Ps3LaunchStateMachine("armsx3")
        frozenMachine.onBootAccepted(1_000L)
        val frozen =
            frozenMachine.evaluateArmsx3Sample(
                state = 5,
                framePeriodNs = 0L,
                progressMessage = "",
                nowMs = 2_000L,
            )
        assertTrue(frozen is Armsx3SampleDecision.ConfirmedFailure)

        // Exceeding handoff grace with zero activity confirms failure
        val stuckMachine = Ps3LaunchStateMachine("armsx3", startupHandoffGraceMs = 5_000L)
        stuckMachine.onBootAccepted(1_000L)
        val stuck =
            stuckMachine.evaluateArmsx3Sample(
                state = 0,
                framePeriodNs = 0L,
                progressMessage = "",
                nowMs = 7_000L,
            )
        assertTrue(stuck is Armsx3SampleDecision.ConfirmedFailure)

        // RPCS3 Libretro return classification
        val libretroExit = Ps3LaunchStateMachine("rpcs3-libretro")
        assertEquals(
            LibretroReturnDecision.ControlledExit,
            libretroExit.evaluateLibretroReturn("PS3_CANCELLED", leaving = false, packageInstalled = false),
        )
        val libretroPkg = Ps3LaunchStateMachine("rpcs3-libretro")
        assertEquals(
            LibretroReturnDecision.PackageInstalled,
            libretroPkg.evaluateLibretroReturn("OK", leaving = false, packageInstalled = true),
        )
        val libretroFail = Ps3LaunchStateMachine("rpcs3-libretro")
        assertTrue(
            libretroFail.evaluateLibretroReturn("EBOOT load failed", leaving = false, packageInstalled = false)
                is LibretroReturnDecision.ConfirmedFailure,
        )

        // Media validation catches incomplete PS3 disc folders cleanly before native boot
        val tempDir =
            File(compose.activity.cacheDir, "qa03-ps3-disc").apply {
                deleteRecursively()
                mkdirs()
            }
        val missingEbootError =
            runCatching {
                Ps3LaunchStateMachine.validateArmsx3BootTarget(
                    tempDir,
                )
            }.exceptionOrNull()
        assertNotNull(missingEbootError)
        assertTrue(missingEbootError!!.message.orEmpty().contains("EBOOT.BIN"))
        val eboot =
            File(tempDir, "PS3_GAME/USRDIR/EBOOT.BIN").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(0x53, 0x43, 0x45, 0x00))
            }
        assertEquals(tempDir, Ps3LaunchStateMachine.validateArmsx3BootTarget(tempDir))
        assertTrue(eboot.isFile)
        tempDir.deleteRecursively()
    }

    // -------------------------------------------------------------------------
    // QA03-C & QA03-D: CARTLINK live delivery + explicit opt-in & migration
    // -------------------------------------------------------------------------

    @Test
    fun qa03CD_livePokeDeckResourcePolicyEnrichmentAndStrictOptInMigration() {
        val spec = CartlinkRegistry.pokedeck

        // Trusted PokeDeck resource allowlist covers fonts, PokeAPI, sprites, SPA subpaths; blocks untrusted origins
        assertTrue(
            CartlinkRegistry.isPermittedResource(spec, Uri.parse("https://pokecartdex.vercel.app/dex/25"), "GET", true),
        )
        assertTrue(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://fonts.googleapis.com/css2?family=Inter"),
                "GET",
                false,
            ),
        )
        assertTrue(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://fonts.gstatic.com/s/inter/v1.woff2"),
                "GET",
                false,
            ),
        )
        assertTrue(
            CartlinkRegistry.isPermittedResource(spec, Uri.parse("https://pokeapi.co/api/v2/pokemon/25"), "GET", false),
        )
        assertTrue(
            CartlinkRegistry.isPermittedResource(
                spec,
                Uri.parse("https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/25.png"),
                "GET",
                false,
            ),
        )
        assertFalse(
            CartlinkRegistry.isPermittedResource(spec, Uri.parse("https://evil.example/payload.js"), "GET", false),
        )

        // Live PokeDeck v1 pin + cached PokeAPI JSON enriches into full native structured reference
        val enriched = enrichedPikachuReference()
        assertEquals("Pikachu", enriched.title)
        assertEquals("#25 · Gen 3", enriched.subtitle)
        assertEquals(listOf("Electric"), enriched.tags)
        assertTrue(enriched.imageUrl.orEmpty().startsWith("https://raw.githubusercontent.com/PokeAPI/sprites/"))
        assertTrue(enriched.attributes.any { it.first == "Weak to" && it.second.contains("ground") })
        assertTrue(enriched.attributes.any { it.first == "Resists" && it.second.contains("flying") })
        assertTrue(enriched.attributes.any { it.first == "Abilities" && it.second.contains("Static") })
        assertTrue(enriched.attributes.any { it.first == "Evolution" && it.second == "Pichu → Pikachu → Raichu" })
        assertEquals(listOf("HP", "Atk", "Def", "SpA", "SpD", "Spe"), enriched.tableHeaders)
        assertEquals(listOf("35", "55", "40", "50", "50", "90"), enriched.tableRows.first())
        assertTrue(enriched.items.any { it.contains("Thunderbolt") })
        assertTrue(enriched.body.contains("electricity"))

        // Untrusted imageUrl in v2 payload is rejected strictly by protocol validator
        val nonce = "sec-nonce"
        val unsafeImgV2 =
            """
            {"v":2,"type":"reference","nonce":"$nonce","title":"Test","body":"Safe",
            "imageUrl":"https://evil.example/a.png"}
            """.trimIndent()
        assertNull(
            "Untrusted imageUrl must be rejected by protocol validator",
            CartlinkProtocol.parseMessage(unsafeImgV2, nonce, spec, profileAllowed = true),
        )

        // QA03-D: Strict explicit opt-in (no PokeDeck fallback for unrelated OR unactivated Pokémon cartridges)
        val ctx = compose.activity
        setCompanionEnabled(ctx, true)
        val unrelated = sampleGame(301, "Crysis 3", "crysis3.iso", "ps3")
        val pokemon = sampleGame(302, "Pokémon FireRed Version", "firered.gba", "gba")

        // Unrelated cartridge has no active companion, no recommendation, shortcut hidden
        val unrelatedPrefs = CartlinkPreferencesStore.load(ctx, unrelated)
        assertNull(CartlinkPreferencesStore.activeCompanion(ctx, unrelated))
        assertNull(CartlinkPreferencesStore.resolvedCompanion(ctx, unrelated))
        assertNull(CartlinkRegistry.recommendedFor(unrelated))
        assertFalse(unrelatedPrefs.effectiveShortcutVisible)

        // Pokémon cartridge gets a recommendation WITHOUT activating PokeDeck or enabling shortcut
        val pokemonPrefs = CartlinkPreferencesStore.load(ctx, pokemon)
        assertNotNull(CartlinkRegistry.recommendedFor(pokemon))
        assertNull(
            "Recommendation must NOT auto-activate PokeDeck",
            CartlinkPreferencesStore.activeCompanion(ctx, pokemon),
        )
        assertNull(CartlinkPreferencesStore.resolvedCompanion(ctx, pokemon))
        assertFalse(pokemonPrefs.effectiveShortcutVisible)

        // Explicit opt-in enables companion & shortcut; removing assignment clears both
        CartlinkPreferencesStore.save(ctx, pokemon, pokemonPrefs.withAssignedCompanion(CartlinkRegistry.POKEDECK_ID))
        val activated = CartlinkPreferencesStore.load(ctx, pokemon)
        assertEquals(CartlinkRegistry.POKEDECK_ID, CartlinkPreferencesStore.activeCompanion(ctx, pokemon)?.id)
        assertTrue(activated.effectiveShortcutVisible)

        CartlinkPreferencesStore.save(ctx, pokemon, activated.withoutAssignment())
        val deactivated = CartlinkPreferencesStore.load(ctx, pokemon)
        assertNull(CartlinkPreferencesStore.activeCompanion(ctx, pokemon))
        assertFalse(deactivated.effectiveShortcutVisible)

        // Safe v1 -> v2 migration: historical v1 record with shortcutVisible=true but NO assignedCompanionId
        // must NOT be treated as owner opt-in!
        val migratedUnassignedGame = sampleGame(303, "Historical Unassigned", "hist.gba", "gba")
        CartlinkPreferencesStore.prefsFile(ctx, migratedUnassignedGame).apply {
            parentFile?.mkdirs()
            writeText("""{"schemaVersion":1,"assignedCompanionId":"","shortcutVisible":true,"companionSettings":{}}""")
        }
        val migratedUnassigned = CartlinkPreferencesStore.load(ctx, migratedUnassignedGame)
        assertNull(migratedUnassigned.assignedCompanionId)
        assertFalse(
            "Historical default-on shortcut without assignment must migrate to inactive",
            migratedUnassigned.effectiveShortcutVisible,
        )

        // Historical v1 record WITH explicit assignment preserves opt-in & settings
        val migratedAssignedGame = sampleGame(304, "Historical Assigned", "hist-assigned.gba", "gba")
        CartlinkPreferencesStore.prefsFile(ctx, migratedAssignedGame).apply {
            parentFile?.mkdirs()
            writeText(
                """{"schemaVersion":1,"assignedCompanionId":"pokedeck","shortcutVisible":true,""" +
                    """"companionSettings":{"pokedeck":{"generation":"3","ruleset":"classic"}}}""",
            )
        }
        val migratedAssigned = CartlinkPreferencesStore.load(ctx, migratedAssignedGame)
        assertEquals(CartlinkRegistry.POKEDECK_ID, migratedAssigned.assignedCompanionId)
        assertTrue(migratedAssigned.effectiveShortcutVisible)
        assertEquals("3", migratedAssigned.setting(CartlinkRegistry.POKEDECK_ID, "generation"))
        assertEquals("classic", migratedAssigned.setting(CartlinkRegistry.POKEDECK_ID, "ruleset"))
    }

    // -------------------------------------------------------------------------
    // QA03-E: Compact floating card & hardware-integrated docked reference
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun qa03E_compactFloatingCardAndHardwareDockedPortraitRenderCleanly() {
        val thunder = appearanceFor(CartdeckCuratedDesigns.THUNDER_ID)
        val game = sampleGame(401, "Pokémon Emerald", "emerald.gba", "gba")
        com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.save(
            compose.activity,
            game,
            com.swordfish.lemuroid.app.mobile.feature.main.CartlinkCartridgePrefs()
                .withAssignedCompanion(com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRegistry.POKEDECK_ID),
        )
        val state =
            CompanionState().apply {
                quick = true
                reference = enrichedPikachuReference()
            }
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                ReferenceOverlay(
                    game = game,
                    state = state,
                    enabled = true,
                    play = {
                        Box(
                            Modifier.fillMaxSize().background(Color(0xFF0E1420)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Active Gameplay Viewport", color = Color.White)
                        }
                    },
                    open = {},
                )
            }
        }
        compose.waitForIdle()
        // Information-first: rich Pikachu content shown, management controls collapsed by default
        compose.onNodeWithText("Pikachu").assertIsDisplayed()
        compose.onNodeWithText("Pichu → Pikachu → Raichu").assertExists()
        assertTrue(compose.onAllNodesWithText("Opacity").fetchSemanticsNodes().isEmpty())
        saveScreenshot("cartlink-floating-compact")

        // Expand Tools drawer -> opacity, size, dock, lock, hide, unpin appear
        compose.onNodeWithContentDescription("Card settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Auto place").assertIsDisplayed()
        compose.onNodeWithText("Lock position").assertIsDisplayed()
        saveScreenshot("cartlink-floating-tools-expanded")

        // Dock into hardware-integrated portrait secondary display
        compose.onNodeWithText("Auto place").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pikachu").assertIsDisplayed()
        saveScreenshot("cartlink-docked-portrait-thunder")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun qa03E_hardwareDockedLandscapeUsesActiveVelocityCobaltChassis() {
        val velocity = appearanceFor("velocity-cobalt")
        val game = sampleGame(402, "Pokémon Sapphire", "sapphire.gba", "gba")
        com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.save(
            compose.activity,
            game,
            com.swordfish.lemuroid.app.mobile.feature.main.CartlinkCartridgePrefs()
                .withAssignedCompanion(com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRegistry.POKEDECK_ID),
        )
        val state =
            CompanionState().apply {
                quick = true
                reference = enrichedPikachuReference()
            }
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                ReferenceOverlay(
                    game = game,
                    state = state,
                    enabled = true,
                    play = {
                        Box(
                            Modifier.fillMaxSize().background(Color(0xFF0A1426)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Landscape Gameplay Viewport", color = Color.White)
                        }
                    },
                    open = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Right dock").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pikachu").assertIsDisplayed()
        saveScreenshot("cartlink-docked-landscape-velocity")
    }

    // -------------------------------------------------------------------------
    // QA03-F: Customisation Studio Full Preview compact portrait + large font
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi")
    fun qa03F_studioFullPreviewCompactPortraitLargeFontAndEditingFlowStayIntact() {
        val velocity = appearanceFor("velocity-cobalt")
        var dismissed = false
        var saved: ShelfAppearance? = null
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.3f)) {
                CartridgeLibraryTheme(velocity) {
                    CustomisationStudioScreen(
                        appearance = velocity,
                        onDismiss = { dismissed = true },
                        onSave = { saved = it },
                        initialDestination = StudioDestination.FULL_PREVIEW,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Handheld").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Portrait").assertIsDisplayed()
        compose.onNodeWithText("Landscape").assertIsDisplayed()
        // Prototype wording removed
        assertTrue(compose.onAllNodesWithText("Production", substring = true).fetchSemanticsNodes().isEmpty())
        assertFalse(dismissed)
        assertNull(saved)
        saveScreenshot("studio-full-preview-portrait-velocity-largefont")
        compose.onNodeWithText("Compare on Shelf").performScrollTo().assertIsDisplayed()
        saveScreenshot("ux02-preview-end-portrait-velocity-largefont")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun qa03F_studioFullPreviewLandscapeThunderRendersProductionHandheld() {
        val thunder = appearanceFor(CartdeckCuratedDesigns.THUNDER_ID)
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                CustomisationStudioScreen(
                    appearance = thunder,
                    onDismiss = {},
                    onSave = {},
                    initialDestination = StudioDestination.FULL_PREVIEW,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Handheld").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Landscape").assertIsDisplayed().performClick()
        compose.waitForIdle()
        saveScreenshot("studio-full-preview-landscape-thunder")
        compose.onNodeWithText("Compare on Shelf").performScrollTo().assertIsDisplayed()
        saveScreenshot("ux02-preview-end-landscape-thunder")
    }

    // -------------------------------------------------------------------------
    // QA03-G & QA03-H: Consumer copy, Help Centre routing & build provenance
    // -------------------------------------------------------------------------

    @Test
    fun qa03GH_consumerWordingHelpRoutingAndAppSourceRevisionProvenance() {
        // BuildConfig.SUPPORT_SOURCE_REVISION is populated cleanly from CARTDECK app source revision
        assertTrue(
            "Expected non-blank CARTDECK application source revision",
            BuildConfig.SUPPORT_SOURCE_REVISION.isNotBlank(),
        )
        assertTrue(
            "Expected all 91 Help Centre articles preserved",
            HelpCentreCatalog.articles.size >= 91,
        )
        // Updated CARTLINK article explains explicit opt-in
        val cartlinkDiscovery = requireNotNull(HelpCentreCatalog.findById("cartlink_discovery"))
        assertTrue(cartlinkDiscovery.summary.contains("opt in", ignoreCase = true))
        assertTrue(
            cartlinkDiscovery.body.joinToString(" ").contains("no active companion", ignoreCase = true),
        )

        // Verify simplified consumer wording in Vita setup & storage recovery
        val outcome =
            ConsoleOperationParser.parseVitaOutcome(
                operationName = "Verify PS Vita firmware and fonts",
                operationId = "qa03-op1",
                succeeded = false,
                rawReceipt = "[STORAGE_LOCK] Operation stopped at STORAGE_LOCK (IllegalStateException). Retained.",
                evidenceSummary = "Installation not confirmed yet.",
            )
        assertTrue(outcome.isStorageLock)
        assertTrue(outcome.technicalDetails.contains("STORAGE_LOCK"))

        val thunder = appearanceFor(CartdeckCuratedDesigns.THUNDER_ID)
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        ) {
                            VitaManagement(
                                authorise = { true },
                                onCatalogueChanged = {},
                                previewState =
                                    VitaManagementPreviewState(
                                        initialSection = ConsoleManagementSection.OVERVIEW,
                                        firmwareObserved = null,
                                        fontsObserved = null,
                                        evidenceSummary = "Installation not confirmed yet.",
                                        operationOutcome = outcome,
                                    ),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Setup progress", substring = true).assertExists()
        compose.onNodeWithText("Storage unavailable").assertExists()
        assertTrue(compose.onAllNodesWithText("Setup milestones ready").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Embedded Vita3K included").fetchSemanticsNodes().isEmpty())
        saveScreenshot("vita-simplified-setup-portrait")
    }

    @Test
    fun qa03H_helpCentreInGameplayNoticeAndActionRoutingWork() {
        val thunder = appearanceFor(CartdeckCuratedDesigns.THUNDER_ID)
        var triggered: HelpActionTarget? = null
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                HelpCentreScreen(
                    initialArticleId = "vita_storage_lock",
                    actionNotice =
                        "Return to Shelf first to open PlayStation Vita setup " +
                            "without closing your active game.",
                    onAction = { triggered = it },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Return to Shelf first", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open PlayStation Vita setup").performScrollTo().performClick()
        assertEquals(HelpActionTarget.OPEN_VITA_MANAGEMENT, triggered)
    }

    // -------------------------------------------------------------------------
    // QA03-J1: Universal problem reporting across Xbox 360 & all engine recovery paths
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun qa03J1_universalSupportReportingFromXbox360RecoveryAndAllEnginePaths() {
        val ctx = compose.activity
        val x360Game = sampleGame(701, "Halo 3", "halo3.iso", "xbox360")
        val failureMessage =
            "Xbox 360 could not start this game. Use Report a Problem to send diagnostics or Return to Shelf."

        // 1. Persisted failure report works even when native engine never initialized (no frame rendered)
        val persistedXbox360 =
            SessionDiagnostics.persistFailureReport(
                ctx,
                SessionDiagnostics.failureReport(
                    context = ctx,
                    title = x360Game.displayName(),
                    system = "Xbox 360",
                    requestedEngine = "xenia-canary-android",
                    failureReason = failureMessage,
                    launchStage = "NATIVE_UNAVAILABLE",
                    diagnostic = "snapshot=NATIVE_UNAVAILABLE; native_initialized=false",
                    game = x360Game,
                ),
            )
        val storedReports = SupportReportStore(ctx).list()
        assertTrue(
            "Failure report must survive Return to Shelf / process exit",
            storedReports.any { it.id == persistedXbox360.id },
        )
        assertEquals("Xbox 360", persistedXbox360["console"])
        assertEquals("xenia-canary-android", persistedXbox360["engine"])
        assertEquals("xenia-canary-android", persistedXbox360["requestedEngine"])
        assertEquals("NOT_CAPTURED", persistedXbox360["actualEngine"])
        val noCheckpoint =
            SessionDiagnostics.report(
                context = ctx,
                title = x360Game.displayName(),
                system = "Xbox 360",
                requestedEngine = "Xenia",
                game = x360Game,
            )
        assertEquals("Xenia", noCheckpoint["engine"])
        assertEquals("Xenia", noCheckpoint["requestedEngine"])
        assertEquals("NOT_CAPTURED", noCheckpoint["actualEngine"])
        assertEquals("SESSION_CHECKPOINT_UNAVAILABLE", noCheckpoint["captureUnavailableReason"])
        assertEquals("NATIVE_UNAVAILABLE", persistedXbox360["launchStage"])
        assertEquals("recovery", persistedXbox360["source"])
        assertTrue(persistedXbox360.text.contains("Halo 3"))
        assertTrue(persistedXbox360.text.contains("NATIVE_UNAVAILABLE"))

        // 2. Verify equivalent durable failure reporting across all other engines
        listOf(
            Triple("Xbox", "Haku-X", "PRE_BOOT"),
            Triple("PlayStation 3", "armsx3", "BOOT_ACCEPTED"),
            Triple("PlayStation Vita", "Vita3K", "VITA_RUNTIME_GATE"),
            Triple("PlayStation 2", "ARMSX2", "ARMSX2_STARTUP"),
            Triple("Wii U", "Cemu", "CEMU_STARTUP"),
        ).forEach { (console, engine, stage) ->
            val r =
                SessionDiagnostics.persistFailureReport(
                    ctx,
                    SessionDiagnostics.failureReport(
                        context = ctx,
                        title = "$console Sample Title",
                        system = console,
                        requestedEngine = engine,
                        failureReason = "$console launch failed",
                        launchStage = stage,
                        diagnostic = null,
                    ),
                )
            assertEquals(console, r["console"])
            assertEquals(stage, r["launchStage"])
            assertTrue("Missing native diagnostics must remain truthful NOT_CAPTURED", r.text.contains("NOT_CAPTURED"))
        }

        // 3. Render Xbox 360 failed-launch recovery UI & verify tapping Report a Problem launches SupportActivity
        val velocity = appearanceFor("velocity-cobalt")
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                GameMenuTheme(velocity) {
                    GameMenuPanel(
                        title = x360Game.displayName(),
                        console = "Xbox 360",
                        page = "Recovery",
                        canGoBack = true,
                        onBack = {},
                        onResume = {},
                    ) {
                        Text(failureMessage)
                        GameMenuLink("Report a Problem") {
                            ctx.startActivity(SupportActivity.intent(ctx, persistedXbox360, x360Game))
                        }
                        GameMenuLink("Copy Report") {}
                        GameMenuLink("Return to Shelf") {}
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Report a Problem").assertIsDisplayed()
        compose.onNodeWithText("Copy Report").assertIsDisplayed()
        compose.onNodeWithText("Return to Shelf").assertIsDisplayed()
        saveScreenshot("xbox360-failed-launch-recovery")

        compose.onNodeWithText("Report a Problem").performClick()
        compose.waitForIdle()
        val launched = shadowOf(ctx).nextStartedActivity
        assertNotNull("Report a Problem must launch SupportActivity", launched)
        assertEquals(SupportActivity::class.java.name, launched.component?.className)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun qa03J1_sharedNativeGameMenuExposesReportAProblemAcrossRecoveryDiagnosticsAndTroubleshooting() {
        val velocity = appearanceFor("velocity-cobalt")
        compose.setContent {
            CartridgeLibraryTheme(velocity) {
                XboxGameMenu(
                    title = "Sample ARMSX2 Failure",
                    engineInfo = "ARMSX2 unavailable",
                    capabilities = XboxMenuCapabilities(debug = false, compatibleProbe = false, rollback = false),
                    canResume = false,
                    onResume = {},
                    onReturnToShelf = {},
                    onCopyReport = {},
                    onProbe = {},
                    onPreviousEngine = {},
                    console = "PlayStation 2",
                    supportDiagnostic = null,
                    controls = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Advanced").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Report a Problem").assertIsDisplayed()
        compose.onNodeWithText("Diagnostics").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Report a Problem").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // QA03-J2: Responsive Shelf action controls (portrait bar vs landscape floating)
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun qa03J2_responsiveShelfUsesFloatingControlsInLandscapeAndShowsFullCartridgeRow() {
        // Viewport-driven heuristic (not orientation alone)
        assertFalse(
            "Portrait phone viewport keeps inline CompactShelfActionBar",
            useFloatingShelfActions(393.dp, 700.dp),
        )
        assertTrue("Landscape phone viewport switches to floating controls", useFloatingShelfActions(891.dp, 310.dp))
        assertTrue(
            "Height-constrained split-screen portrait switches to floating controls",
            useFloatingShelfActions(412.dp, 460.dp),
        )

        val thunder = appearanceFor(CartdeckCuratedDesigns.THUNDER_ID)
        val shelfGames =
            listOf(
                sampleGame(801, "Super Mario World", "smw.sfc", "snes"),
                sampleGame(802, "Chrono Trigger", "ct.sfc", "snes"),
                sampleGame(803, "Metroid Fusion", "fusion.gba", "gba"),
                sampleGame(804, "Golden Sun", "gsun.gba", "gba"),
                sampleGame(805, "Castlevania Aria", "aria.gba", "gba"),
                sampleGame(806, "Advance Wars", "aw.gba", "gba"),
            )
        val layout =
            ShelfLayout(
                appearance = thunder,
                sections =
                    listOf(
                        ShelfSection(
                            "s1",
                            "Favourites",
                            shelfGames.map {
                                ShelfCell(
                                    gameKey = shelfGameKey(it.systemId, it.fileUri),
                                    titleHint = it.title,
                                )
                            },
                        ),
                        ShelfSection("s2", "Handhelds", emptyList()),
                    ),
            )
        compose.setContent {
            CartridgeLibraryTheme(thunder) {
                HomeScreen(
                    state =
                        HomeViewModel.UIState(
                            libraryGames = shelfGames,
                            recentGames = listOf(shelfGames.first()),
                            indexInProgress = false,
                        ),
                    onGameClicked = {},
                    onGameLongClick = {},
                    onOpenCoreSelection = {},
                    onEnableNotificationsClicked = {},
                    onEnableMicrophoneClicked = {},
                    onSetDirectoryClicked = {},
                    shelfLayout = layout,
                )
            }
        }
        compose.waitForIdle()

        // Floating pill shows Filter and Manage Shelf without consuming a top horizontal band
        compose.onNodeWithText("Filter").assertIsDisplayed()
        compose.onNodeWithText("Manage Shelf").assertIsDisplayed()
        assertTrue(
            "Inline Add button should not occupy top vertical space in landscape",
            compose.onAllNodesWithText("Add").fetchSemanticsNodes().isEmpty(),
        )
        // Complete first cartridge row fits cleanly within the 411dp landscape viewport
        val cardBounds =
            compose.onNodeWithText(
                "Super Mario World",
                substring = true,
            ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Complete first cartridge row must remain visible in landscape (bottom=${cardBounds.bottom})",
            cardBounds.bottom.value <= 411f,
        )
        saveScreenshot("shelf-responsive-landscape-thunder")

        // Add and Continue remain direct actions outside the three-item menu.
        compose.onNodeWithContentDescription("Continue · Super Mario World").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add Cartridges").assertIsDisplayed()
        compose.onNodeWithText("Manage Shelf").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Shelf appearance").assertDoesNotExist()
        compose.onNodeWithText("Section Appearance").assertDoesNotExist()
        compose.onNodeWithText("Arrange Shelf").assertExists()
        compose.onNodeWithText("Refresh Library").assertExists()
        compose.onNodeWithText("Customisation Studio").assertExists()
        saveScreenshot("shelf-responsive-landscape-manage-expanded")
    }
}
