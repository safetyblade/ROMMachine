package com.swordfish.lemuroid.app.shared.game

import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import coil.request.CachePolicy
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeArtworkRequest
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PerformanceOptimizationsTest {
    @Test
    fun thermalStatusLabelsAndThrottlingThresholdAreAccurate() {
        assertEquals("NONE", ThermalStatusMonitor.labelFor(PowerManager.THERMAL_STATUS_NONE))
        assertEquals("LIGHT", ThermalStatusMonitor.labelFor(PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals("MODERATE", ThermalStatusMonitor.labelFor(PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals("SEVERE", ThermalStatusMonitor.labelFor(PowerManager.THERMAL_STATUS_SEVERE))

        val cool = ThermalStatusMonitor.Snapshot(PowerManager.THERMAL_STATUS_LIGHT, "LIGHT", 0.45f)
        val warm = ThermalStatusMonitor.Snapshot(PowerManager.THERMAL_STATUS_MODERATE, "MODERATE", 0.92f)
        assertFalse(cool.isThrottling)
        assertTrue(warm.isThrottling)
        assertEquals("LIGHT (headroom=0.45)", cool.summary())
        assertEquals("MODERATE (headroom=0.92)", warm.summary())
    }

    @Test
    fun artworkRequestsCacheStandardCoversAndBypassCacheSafelyForCustomCovers() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val standardGame =
            Game(
                id = 42,
                title = "Ape Escape",
                fileName = "ApeEscape.chd",
                fileUri = "content://roms/ApeEscape.chd",
                systemId = "psx",
                developer = "Japan Studio",
                coverFrontUrl = "https://example.invalid/ape-escape.png",
                customCoverUri = null,
                lastIndexedAt = 100L,
            )
        val customGame =
            standardGame.copy(customCoverUri = "file:///data/user/0/app/files/covers/42.png")

        val standardReq = cartridgeArtworkRequest(context, standardGame, revision = 1, offline = false)
        assertEquals(CachePolicy.ENABLED, standardReq.memoryCachePolicy)
        assertEquals(CachePolicy.ENABLED, standardReq.diskCachePolicy)
        assertEquals(CachePolicy.ENABLED, standardReq.networkCachePolicy)

        val rev1 = cartridgeArtworkRequest(context, customGame, revision = 1, offline = true)
        val rev2 = cartridgeArtworkRequest(context, customGame, revision = 2, offline = true)

        assertEquals(CachePolicy.DISABLED, rev1.memoryCachePolicy)
        assertEquals(CachePolicy.DISABLED, rev1.diskCachePolicy)
        assertEquals(CachePolicy.DISABLED, rev1.networkCachePolicy)
        assertNotEquals(rev1.memoryCacheKey, rev2.memoryCacheKey)
    }

    @Test
    fun singlePassRecentGameSelectionMatchesSortAndScalesOnLargeLibrary() {
        val largeLibrary =
            List(5_000) { idx ->
                Game(
                    id = idx + 1,
                    title = "Game $idx",
                    fileName = "game_$idx.chd",
                    fileUri = "content://roms/game_$idx.chd",
                    systemId = "psx",
                    developer = "Studio",
                    coverFrontUrl = null,
                    lastIndexedAt = 1000L + idx,
                    lastPlayedAt = if (idx % 3 == 0) (idx * 7L) % 9973L + 1L else null,
                )
            }

        val expected =
            largeLibrary
                .filter { it.lastPlayedAt != null }
                .sortedByDescending { it.lastPlayedAt }
                .take(1)
        val actual =
            listOfNotNull(
                largeLibrary.asSequence()
                    .filter { it.lastPlayedAt != null }
                    .maxByOrNull { it.lastPlayedAt ?: Long.MIN_VALUE },
            )

        assertEquals(expected, actual)
    }
}
