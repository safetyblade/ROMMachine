package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscTimingDeckFitRegistryTest {
    @Test
    fun bothEpisode12CasesAreRegistered() {
        assertEquals(2, DiscTimingDeckFitRegistry.cases.size)
        assertNotNull(DiscTimingDeckFitRegistry.caseForTitle("Shin Megami Tensei: Digital Devil Saga"))
        assertNotNull(DiscTimingDeckFitRegistry.caseForTitle("Shadow Man: 2econd Coming"))
    }

    @Test
    fun bothCasesRequireAccurateTimingOnPlayStation2() {
        DiscTimingDeckFitRegistry.cases.forEach { regressionCase ->
            assertEquals(DiscSpeedProfile.ACCURATE_TIMING, regressionCase.requiredProfile)
            assertEquals(SystemID.PLAYSTATION_2, regressionCase.system)
            assertEquals("The Emulation by CARTDECK Episode 12", regressionCase.sourceNote)
        }
    }

    @Test
    fun symptomsMatchTheEpisode12Failures() {
        val saga = DiscTimingDeckFitRegistry.caseForTitle("Shin Megami Tensei: Digital Devil Saga")
        assertTrue(saga!!.symptom.contains("Cutscene timing"))
        val shadowMan = DiscTimingDeckFitRegistry.caseForTitle("Shadow Man: 2econd Coming")
        assertTrue(shadowMan!!.symptom.contains("Texture corruption"))
    }

    @Test
    fun everyCaseRequiresTheResolvedDefaultProfile() {
        val defaultProfile = DiscTimingResolution.resolveProfile(gameProfile = null, systemProfile = null)
        assertEquals(DiscSpeedProfile.ACCURATE_TIMING, defaultProfile)
        assertTrue(DiscTimingDeckFitRegistry.cases.isNotEmpty())
        DiscTimingDeckFitRegistry.cases.forEach { regressionCase ->
            assertEquals(defaultProfile, regressionCase.requiredProfile)
        }
    }

    @Test
    fun casesForSystemFiltersToPlayStation2() {
        assertEquals(2, DiscTimingDeckFitRegistry.casesForSystem(SystemID.PLAYSTATION_2).size)
        assertTrue(DiscTimingDeckFitRegistry.casesForSystem(SystemID.PSX).isEmpty())
    }
}
