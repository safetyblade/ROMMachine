package com.swordfish.lemuroid.app.mobile.feature.product

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.controllerPortCapacity
import com.swordfish.lemuroid.app.mobile.feature.main.eligible
import com.swordfish.lemuroid.app.mobile.feature.main.inferredGeneration
import com.swordfish.lemuroid.app.mobile.feature.main.juniorCompanionAllowed
import com.swordfish.lemuroid.app.mobile.feature.main.setCompanionEnabled
import com.swordfish.lemuroid.app.mobile.feature.main.setJuniorCompanionAllowed
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.app.shared.support.SupportTicketTransport
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Targeted regression suite covering completion fixes across Support, Controllers (Wii U 2P),
 * CARTLINK JUNIOR policy + generation inference, and multi-format SafeSave portability using
 * synthetic generic test fixtures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProductCompletionRegressionTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun supportBlankOptionalDescriptionNormalizesToNotCapturedAndCapsLongFields() {
        val longValue = "x".repeat(900)
        val base =
            SupportReport.create(
                source = "settings",
                category = "Application problem",
                diagnostic = "sample diagnostic",
                mediaFormat = longValue,
                launchStage = longValue,
            )
        val updated = base.withPlayerDetails(description = "   ", category = "Game problem", frequency = "Always")
        assertEquals(SupportReport.NOT_CAPTURED, updated["description"])
        assertEquals(512, updated["mediaFormat"].length)
        assertEquals(512, updated["launchStage"].length)
        assertEquals(
            "Support intake returned HTTP 400 (missing_field: description).",
            SupportTicketTransport.formatErrorDetail(400, """{"error":"missing_field","detail":"description"}"""),
        )
    }

    @Test
    fun wiiUHostExposesSimultaneousFourPlayerControllerCapacity() {
        assertEquals(
            4,
            controllerPortCapacity(
                host = NativeEngineRegistry.Host.CEMU_VULKAN,
                declared = setOf(0, 1),
                hasGame = true,
            ),
        )
    }

    @Test
    fun cartlinkJuniorAccessDefaultsOffAndInfersGenerations() {
        setCompanionEnabled(context, true)
        setJuniorCompanionAllowed(context, false)
        assertFalse(juniorCompanionAllowed(context))

        setJuniorCompanionAllowed(context, true)
        assertTrue(juniorCompanionAllowed(context))
        setJuniorCompanionAllowed(context, false)

        val gen3 =
            Game(
                id = 1,
                fileName = "pokemon_emerald_rev1.gba",
                fileUri = "file:///roms/gba/pokemon_emerald_rev1.gba",
                title = "Pokemon Emerald Version",
                systemId = SystemID.GBA.dbname,
                developer = "Test Studio",
                coverFrontUrl = null,
                lastIndexedAt = 100L,
                cartridgeId = UUID.randomUUID().toString(),
            )
        assertEquals(3, inferredGeneration(gen3))
        assertTrue(eligible(context, gen3))

        val gen4 =
            gen3.copy(
                fileName = "pokemon_platinum.nds",
                title = "Platinum Edition",
                systemId = SystemID.NDS.dbname,
            )
        assertEquals(4, inferredGeneration(gen4))
        assertTrue(eligible(context, gen4))
    }

    @Test
    fun safeSaveGeneralizesPreFirstLaunchBatteryBindingBeyondGbaWithSyntheticFixtures() {
        val snesGame =
            Game(
                id = 101,
                fileName = "chronicle-revision-b.sfc",
                fileUri = "file:///roms/snes/chronicle-revision-b.sfc",
                title = "Chronicle Revision B",
                systemId = SystemID.SNES.dbname,
                developer = "Synthetic Works",
                coverFrontUrl = null,
                lastIndexedAt = 1_000L,
                cartridgeId = "33333333-3333-4333-8333-333333333101",
            )
        val gbGame =
            Game(
                id = 102,
                fileName = "starlight-quest-v2.gb",
                fileUri = "file:///roms/gb/starlight-quest-v2.gb",
                title = "Starlight Quest v2",
                systemId = SystemID.GB.dbname,
                developer = "Synthetic Works",
                coverFrontUrl = null,
                lastIndexedAt = 1_000L,
                cartridgeId = "33333333-3333-4333-8333-333333333102",
            )
        val binding =
            CartridgeSaveBinding(
                directories = DirectoriesManager(context),
                installedGames = { listOf(snesGame, gbGame) },
                retiredCartridges = { emptyList() },
            )
        val snesDest = binding.newSharedBatteryDestination(snesGame)
        val gbDest = binding.newSharedBatteryDestination(gbGame)
        assertNotNull("Expected pre-first-launch SRAM destination for synthetic SNES cartridge", snesDest)
        assertNotNull("Expected pre-first-launch SRAM destination for synthetic GB cartridge", gbDest)

        val snesGroup =
            CartSaveArchive.Group(
                groupId = "snes-battery",
                scope = CartSaveArchive.Scope.GAME,
                platformId = SystemID.SNES.dbname,
                engineId = "shared",
                engineVersion = "cartdeck-100/state-protocol-null",
                nativeUserRef = null,
                ownerId = PlayerProfile.LEGACY_OWNER_ID,
                linkedCartridgeIds = listOf("99999999-9999-4999-8999-999999999999"),
                artifacts =
                    listOf(
                        CartSaveArchive.Artifact(
                            artifactId = "snes-sram-1",
                            saveKind = CartSaveArchive.Kind.GAME_SAVE,
                            path = "artifacts/snes-sram-1.bin",
                            byteLength = 32768L,
                            sha256 = "0".repeat(64),
                            slot = null,
                            relativePath = "sram",
                        ),
                    ),
            )
        assertTrue(isNewSharedBatteryAssignment(snesGroup))
        assertFalse(isNewGbaAssignment(snesGroup))
    }

    @Test
    fun unassignedNativeSavesRetainsLabelAndDeletesCleanly() {
        val raw = File(context.cacheDir, "synthetic-rpg-save.sav").apply { writeBytes(ByteArray(8192) { 0x5A }) }
        val stored =
            UnassignedNativeSaves.retain(
                context,
                SafeSaveFileSelection(Uri.fromFile(raw), SafeSaveFileKind.RAW, "synthetic-rpg-save.sav"),
            )
        assertTrue(stored.isFile)
        assertEquals("synthetic-rpg-save.sav", UnassignedNativeSaves.label(stored))
        assertTrue(UnassignedNativeSaves.delete(context, stored))
        assertFalse(stored.exists())
    }
}
