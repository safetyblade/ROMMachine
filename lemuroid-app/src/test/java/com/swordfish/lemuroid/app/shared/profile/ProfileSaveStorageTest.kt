package com.swordfish.lemuroid.app.shared.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProfileSaveStorageTest {
    @get:Rule val folder = TemporaryFolder()

    private val game =
        Game(
            fileName = "same.gb",
            fileUri = "content://test/one",
            title = "Game",
            systemId = "gb",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1,
        )

    private fun storage(
        player: String = UUID.randomUUID().toString(),
        cartridge: Game = game,
    ) = ProfileSaveStorage(folder.root, player, cartridge.cartridgeId, SystemID.GB, CoreID.GAMBATTE)

    @Test
    fun managerApisUseSeparatePlayerStorageAndNeverReadLegacy() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val directories = DirectoriesManager(context)
            val legacy = java.io.File(directories.getSavesDirectory(), "same.srm")
            val existed = legacy.exists()
            val original = if (existed) legacy.readBytes() else null
            legacy.writeBytes(byteArrayOf(9))
            try {
                val a = storage()
                val b = storage()
                val config = SystemCoreConfig(CoreID.GAMBATTE, hashMapOf())
                val managerA = SavesManager(directories, profileStorage = a)
                val managerB = SavesManager(directories, profileStorage = b)
                assertNull(managerA.getSaveRAM(game, config))
                assertFalse(managerA.mayReadLegacySave(game))
                managerA.setSaveRAM(game, byteArrayOf(1), CoreID.GAMBATTE)
                managerB.setSaveRAM(game, byteArrayOf(2), CoreID.GAMBATTE)
                assertArrayEquals(byteArrayOf(1), managerA.getSaveRAM(game, config))
                assertArrayEquals(byteArrayOf(2), managerB.getSaveRAM(game, config))
                assertArrayEquals(byteArrayOf(9), legacy.readBytes())
                assertEquals(1, a.inspect(game).size)
                assertFalse(a.sramFile(game, CoreID.GAMBATTE) == b.sramFile(game, CoreID.GAMBATTE))
            } finally {
                if (original != null) legacy.writeBytes(original) else legacy.delete()
            }
        }

    @Test
    fun stateManagerRoundTripKeepsMetadataAndSlotsInTheSamePlayerNamespace() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val directories = DirectoriesManager(context)
            val a = storage()
            val b = storage()
            val first = StatesManager(directories, profileStorage = a)
            val second = StatesManager(directories, profileStorage = b)
            val metadata = SaveState.Metadata(diskIndex = 2, version = 7)
            first.setSlotSave(game, SaveState(byteArrayOf(3, 4), metadata), CoreID.GAMBATTE, 0)
            first.setAutoSave(game, CoreID.GAMBATTE, SaveState(byteArrayOf(5), metadata))
            assertNull(second.getSlotSave(game, CoreID.GAMBATTE, 0))
            assertNull(second.getAutoSave(game, CoreID.GAMBATTE))
            val reopened = StatesManager(directories, profileStorage = storage(a.playerId))
            val state = checkNotNull(reopened.getSlotSave(game, CoreID.GAMBATTE, 0))
            assertArrayEquals(byteArrayOf(3, 4), state.state)
            assertEquals(metadata, state.metadata)
            val auto = checkNotNull(reopened.getAutoSave(game, CoreID.GAMBATTE))
            assertArrayEquals(byteArrayOf(5), auto.state)
            assertEquals(metadata, auto.metadata)
            assertEquals(4, a.inspect(game).size)
            assertTrue(b.inspect(game).isEmpty())
        }

    @Test
    fun stateSlotsAndInventoryNeverShareOrInferOwnershipFromFilename() {
        val a = storage()
        val b = storage()
        val second = game.copy(cartridgeId = UUID.randomUUID().toString())
        val otherCartridge = storage(a.playerId, second)
        assertTrue(a.inspect(game).isEmpty())
        val slot = a.stateFile(game, "gambatte", "same.gb.slot1")
        slot.writeText("player a")
        a.stateFile(game, "gambatte", "same.gb.slot1.metadata").writeText("metadata")
        a.previewFile(game, "gambatte", "same.gb.slot1.jpg").writeText("preview")
        assertFalse(b.stateFile(game, "gambatte", "same.gb.slot1").exists())
        assertFalse(otherCartridge.stateFile(second, "gambatte", "same.gb.slot1").exists())
        assertEquals(
            setOf(
                CartSaveArchive.Kind.MANUAL_STATE,
                CartSaveArchive.Kind.STATE_METADATA,
                CartSaveArchive.Kind.STATE_PREVIEW,
            ),
            a.inspect(game).map { it.kind }.toSet(),
        )
        assertTrue(runCatching { a.stateFile(second, "gambatte", "same.gb.slot1") }.isFailure)
        assertTrue(runCatching { a.stateFile(game, "../gambatte", "same.gb.slot1") }.isFailure)
        assertTrue(runCatching { a.stateFile(game, "gambatte", "../escape") }.isFailure)
        assertEquals("player a", slot.readText())
    }

    @Test
    fun ownerAndUnsupportedEnginesRemainOutsideCandidateAdapter() {
        assertTrue(runCatching { storage(PlayerProfile.LEGACY_OWNER_ID) }.isFailure)
        assertEquals(
            ProfileSaveStorage.Coverage.CANDIDATE_UNVERIFIED,
            ProfileSaveStorage.coverage(SystemID.GB, CoreID.GAMBATTE),
        )
        assertEquals(
            ProfileSaveStorage.Coverage.UNSUPPORTED,
            ProfileSaveStorage.coverage(SystemID.WII_U, null),
        )
        assertEquals(
            ProfileSaveStorage.Coverage.UNSUPPORTED,
            ProfileSaveStorage.coverage(SystemID.PSP, CoreID.PPSSPP),
        )
    }
}
