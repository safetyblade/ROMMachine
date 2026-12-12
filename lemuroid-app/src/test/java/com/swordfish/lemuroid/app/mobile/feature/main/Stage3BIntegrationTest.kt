package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultManager
import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory
import com.swordfish.lemuroid.app.shared.profile.ProfileSessionAdapters
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [34])
class Stage3BIntegrationTest {
    @Test
    fun cartVaultProfileIdUsesCanonicalLegacyOwnerAndPreservesLegacyDefaultProfileContinuity() {
        val freshManager = CartVaultManager()
        assertEquals(
            PlayerProfile.LEGACY_OWNER_ID,
            resolveCartVaultProfileId(activeProfileId = null, manager = freshManager),
        )
        assertEquals(
            "profile-active-1",
            resolveCartVaultProfileId(activeProfileId = "profile-active-1", manager = freshManager),
        )

        val migratedManager = CartVaultManager()
        migratedManager.createConsole(
            "default-profile",
            ConsoleIdentity("c1", "p1", "Living Room PS2"),
        )
        assertEquals(
            "default-profile",
            resolveCartVaultProfileId(activeProfileId = null, manager = migratedManager),
        )
    }

    @Test
    fun profileSwitchFenceBlocksWhileSaveStorageLeaseIsHeldAndPermitsOnceReleased() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val fence = ProfileSessionAdapters.idleFence(context)
            var switched = false

            val lease = checkNotNull(SaveStorageLease.acquire(context))
            try {
                val allowedWhileBusy = fence.whileIdle { switched = true }
                assertFalse(allowedWhileBusy)
                assertFalse(switched)
            } finally {
                lease.close()
            }

            val allowedWhenIdle = fence.whileIdle { switched = true }
            assertTrue(allowedWhenIdle)
            assertTrue(switched)
        }

    @Test
    fun nativeConsoleInventoryDiscoversRealPs3AndPerCartridgeVolumes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = context.filesDir.canonicalFile
        val ps3Hdd = File(files, "native/ps3/armsx3/guest/dev_hdd0").apply { mkdirs() }
        File(ps3Hdd, "savedata.bin").writeBytes(ByteArray(2048) { 7 })

        val cartridgeUuid = UUID.randomUUID().toString()
        val armsx2Cards = File(files, "native/ps2/armsx2/cartridges/$cartridgeUuid/memcards").apply { mkdirs() }
        File(armsx2Cards, "Mcd001.ps2").writeBytes(ByteArray(4096) { 3 })
        val ps2Game =
            Game(
                id = 7,
                title = "Gran Turismo 3",
                fileName = "gt3.chd",
                fileUri = "content://roms/gt3.chd",
                systemId = "ps2",
                developer = "Polyphony Digital",
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = cartridgeUuid,
            )

        val volumes = NativeConsoleInventory.volumes(context, listOf(ps2Game))
        val ps3Volume = volumes.first { it.label == "PS3 armsx3 HDD" }
        assertTrue(ps3Volume.present)
        assertEquals(2048L, ps3Volume.bytes)

        val ps2Volume = volumes.first { it.label == "ARMSX2 cards" && it.owner == "Gran Turismo 3" }
        assertTrue(ps2Volume.present)
        assertEquals(4096L, ps2Volume.bytes)
    }
}
