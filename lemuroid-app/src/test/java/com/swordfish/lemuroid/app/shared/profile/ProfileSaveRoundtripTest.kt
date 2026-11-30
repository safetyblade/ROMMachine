package com.swordfish.lemuroid.app.shared.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.saves.safesave.ProfileSaveRoundtrip
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProfileSaveRoundtripTest {
    @Test
    fun sameOwnerArchiveRestoresVerifiedRamAndStateAndRefusesOtherOwnerOrStalePreview() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val directories = DirectoriesManager(context)
            val game =
                Game(
                    fileName = "fixture.gb",
                    fileUri = "content://fixture/roundtrip",
                    title = "Fixture",
                    systemId = "gb",
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 1,
                )
            fun runtime(
                owner: String,
                hash: String = "a".repeat(64),
            ) =
                ProfileRuntimeSaves(
                    ProfileSaveStorage(context.filesDir, owner, game.cartridgeId, SystemID.GB, CoreID.GAMBATTE),
                    directories,
                    hash,
                )
            val owner = UUID.randomUUID().toString()
            val a = runtime(owner)
            val b = runtime(UUID.randomUUID().toString())
            val staging = File(context.cacheDir, "profile-roundtrip-${UUID.randomUUID()}")
            check(staging.mkdirs())
            val archive = File(staging, "fixture.cartsave")
            val service = ProfileSaveRoundtrip(context, a, game)
            try {
                a.storage.bindEngineVersion(a.engineSha256)
                b.storage.bindEngineVersion(b.engineSha256)
                a.ram.setSaveRAM(game, byteArrayOf(1, 2), CoreID.GAMBATTE)
                b.ram.setSaveRAM(game, byteArrayOf(9), CoreID.GAMBATTE)
                val metadata = SaveState.Metadata(diskIndex = 1, version = 7)
                a.states.setSlotSave(game, SaveState(byteArrayOf(3, 4), metadata), CoreID.GAMBATTE, 0)
                val manifest = service.export(archive)
                assertEquals(manifest, CartSaveArchive.inspect(archive))
                assertEquals(owner, manifest.saveGroups.single().ownerId)
                assertTrue(runCatching { ProfileSaveRoundtrip(context, b, game).preview(archive) }.isFailure)
                val wrongEngine = ProfileSaveRoundtrip(context, runtime(owner, "b".repeat(64)), game)
                assertTrue(runCatching { wrongEngine.preview(archive) }.isFailure)
                val preview = service.preview(archive)
                a.ram.setSaveRAM(game, byteArrayOf(5), CoreID.GAMBATTE)
                assertTrue(runCatching { service.restore(archive, preview, staging) }.isFailure)
                service.restore(archive, service.preview(archive), staging)
                val reopened = runtime(owner)
                assertArrayEquals(byteArrayOf(1, 2), reopened.storage.sramFile(game, CoreID.GAMBATTE).readBytes())
                assertArrayEquals(byteArrayOf(9), b.storage.sramFile(game, CoreID.GAMBATTE).readBytes())
                val state = checkNotNull(reopened.states.getSlotSave(game, CoreID.GAMBATTE, 0))
                assertArrayEquals(byteArrayOf(3, 4), state.state)
                assertEquals(metadata, state.metadata)
                assertFalse(BoundSaveRestore.recoveryPending(context))
            } finally {
                staging.deleteRecursively()
            }
        }
}
