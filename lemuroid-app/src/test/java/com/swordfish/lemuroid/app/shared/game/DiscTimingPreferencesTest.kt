package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscTimingPreferencesTest {
    @Test
    fun defaultProfileIsAccurateTiming() {
        assertEquals(
            DiscSpeedProfile.ACCURATE_TIMING,
            DiscTimingResolution.resolveProfile(gameProfile = null, systemProfile = null),
        )
    }

    @Test
    fun fastLoadingOnlyWhenExplicitlyStored() {
        assertEquals(
            DiscSpeedProfile.FAST_LOADING,
            DiscTimingResolution.resolveProfile(gameProfile = null, systemProfile = DiscSpeedProfile.FAST_LOADING),
        )
        assertEquals(
            DiscSpeedProfile.FAST_LOADING,
            DiscTimingResolution.resolveProfile(
                gameProfile = DiscSpeedProfile.FAST_LOADING,
                systemProfile = DiscSpeedProfile.ACCURATE_TIMING,
            ),
        )
    }

    @Test
    fun gameProfileWinsOverSystemProfile() {
        assertEquals(
            DiscSpeedProfile.ACCURATE_TIMING,
            DiscTimingResolution.resolveProfile(
                gameProfile = DiscSpeedProfile.ACCURATE_TIMING,
                systemProfile = DiscSpeedProfile.FAST_LOADING,
            ),
        )
    }

    @Test
    fun readAheadDefaultsOffAndGameValueWins() {
        assertFalse(DiscTimingResolution.resolveReadAhead(gameEnabled = null, systemEnabled = null))
        assertTrue(DiscTimingResolution.resolveReadAhead(gameEnabled = null, systemEnabled = true))
        assertFalse(DiscTimingResolution.resolveReadAhead(gameEnabled = false, systemEnabled = true))
        assertTrue(DiscTimingResolution.resolveReadAhead(gameEnabled = true, systemEnabled = false))
    }

    @Test
    fun fastLoadingWarningNamesTheRisk() {
        assertTrue(DiscTimingPreferences.FAST_LOADING_WARNING.contains("Fast loading can break"))
        assertTrue(DiscTimingPreferences.FAST_LOADING_WARNING.contains("disc timing"))
    }
}
