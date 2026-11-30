package com.swordfish.lemuroid.app.shared.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.PlayStationMemoryCard
import com.swordfish.lemuroid.lib.saves.ProfileNativeEnvironment
import com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.saves.safesave.Armsx2FileCards
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.saves.safesave.ProfileSaveRoundtrip
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProfileMultiConsoleSaveTest {
    private fun game(system: SystemID) =
        Game(
            fileName = "fixture-${UUID.randomUUID()}.rom",
            fileUri = "content://fixture/${UUID.randomUUID()}",
            title = "Fixture",
            systemId = system.dbname,
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1,
        )

    private fun card(value: Byte): ByteArray =
        ByteArray(PlayStationMemoryCard.SIZE).apply {
            this[0] = 'M'.code.toByte()
            this[1] = 'C'.code.toByte()
            this[100] = value
        }

    @Test
    fun ps1AndDsSameOwnerRoundtripNeverReadAnotherPlayerOrLegacy() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val directories = DirectoriesManager(context)
            val cases =
                listOf(
                    SystemID.PSX to CoreID.PCSX_REARMED,
                    SystemID.PSX to CoreID.PCSX_REARMED_MODERN,
                    SystemID.NDS to CoreID.MELONDS,
                )
            for ((system, core) in cases) {
                val game = game(system)
                val config = SystemCoreConfig(core, hashMapOf())
                val owner = UUID.randomUUID().toString()

                fun runtime(id: String): ProfileRuntimeSaves {
                    val storage = ProfileSaveStorage(context.filesDir, id, game.cartridgeId, system, core)
                    return ProfileRuntimeSaves(storage, directories, "a".repeat(64))
                }

                val a = runtime(owner)
                val b = runtime(UUID.randomUUID().toString())
                val staging = File(context.cacheDir, "multi-console-${UUID.randomUUID()}")
                check(staging.mkdirs())
                val legacyName = game.saveFileName().substringBeforeLast('.') + ".sav"
                val legacy = File(directories.getSavesDirectory(), legacyName)
                legacy.writeBytes(byteArrayOf(99))
                try {
                    a.storage.bindEngineVersion(a.engineSha256)
                    b.storage.bindEngineVersion(b.engineSha256)
                    assertNull(a.ram.getSaveRAM(game, config))
                    val bytes = if (system == SystemID.PSX) card(1) else byteArrayOf(1, 2)
                    val changed = if (system == SystemID.PSX) card(2) else byteArrayOf(3)
                    a.ram.setSaveRAM(game, bytes, core)
                    assertNull(b.ram.getSaveRAM(game, config))
                    if (system == SystemID.PSX) {
                        assertTrue(runCatching { a.ram.setSaveRAM(game, byteArrayOf(4), core) }.isFailure)
                        assertArrayEquals(bytes, a.ram.getSaveRAM(game, config))
                    }
                    val archive = File(staging, "fixture.cartsave")
                    val service = ProfileSaveRoundtrip(context, a, game)
                    val manifest = service.export(archive)
                    val kind =
                        if (system == SystemID.PSX) CartSaveArchive.Kind.MEMORY_CARD else CartSaveArchive.Kind.GAME_SAVE
                    assertEquals(kind, manifest.saveGroups.single().artifacts.single().saveKind)
                    assertTrue(runCatching { ProfileSaveRoundtrip(context, b, game).preview(archive) }.isFailure)
                    a.ram.setSaveRAM(game, changed, core)
                    service.restore(archive, service.preview(archive), staging)
                    assertArrayEquals(bytes, runtime(owner).ram.getSaveRAM(game, config))
                    assertNull(b.ram.getSaveRAM(game, config))
                    assertArrayEquals(byteArrayOf(99), legacy.readBytes())
                } finally {
                    legacy.delete()
                    staging.deleteRecursively()
                }
            }
            assertEquals(
                ProfileSaveStorage.Coverage.UNSUPPORTED,
                ProfileSaveStorage.coverage(SystemID.NDS, CoreID.DESMUME),
            )
        }

    @Test
    fun armsx2CandidateDiscoversOnlyFormattedCardsInSelectedPlayerRoot() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val cartridge = UUID.randomUUID().toString()
        val plan =
            ProfileNativeEnvironment.plan(context.filesDir, owner, cartridge, SystemID.PLAYSTATION_2, "armsx2-android")
        val cards = File(checkNotNull(plan.root), "memcards")
        check(cards.mkdirs())
        val card = File(cards, "Mcd001.ps2")
        try {
            RandomAccessFile(card, "rw").use {
                it.setLength(8L * 1024 * 528 * 2)
                it.write("Sony PS2 Memory Card Format ".toByteArray(Charsets.US_ASCII))
            }
            assertEquals(listOf(card), Armsx2FileCards.discoverProfileCandidate(context.filesDir, owner, cartridge))
            assertTrue(Armsx2FileCards.discoverProfileCandidate(context.filesDir, other, cartridge).isEmpty())
            card.writeText("invalid")
            assertTrue(Armsx2FileCards.discoverProfileCandidate(context.filesDir, owner, cartridge).isEmpty())
        } finally {
            plan.root?.deleteRecursively()
        }
    }
}
