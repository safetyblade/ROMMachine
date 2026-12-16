package com.swordfish.lemuroid.app.shared.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartVisualSettingsModelTest {
    private val globalScope = PresentationScope(PresentationScopeKind.GLOBAL)
    private val systemScope = PresentationScope(PresentationScopeKind.SYSTEM, systemId = "snes")
    private val gameScope = PresentationScope(PresentationScopeKind.GAME, systemId = "snes", cartridgeId = "cart-1")

    @Test
    fun unsetFieldsShowNotSetAndNeverMaterialise() {
        val core = SmartVisualSettingsCore(GamePresentationProfiles())
        val model = core.model(gameScope)
        assertTrue(model.rows.all { it.storedValueLabel == SmartVisualSettingsCore.NOT_SET_LABEL })
        assertTrue(model.rows.all { it.sourceLabel == "Not set anywhere" })
        assertTrue(model.rows.none { it.isSetHere })
        core.save { saved ->
            assertEquals(GamePresentationProfiles(), saved)
            true
        }
    }

    @Test
    fun editingOneLayerLeavesTheOthersUntouched() {
        val core =
            SmartVisualSettingsCore(
                GamePresentationProfiles(global = PresentationProfileChoices(volumePercent = 40)),
            )
        core.update(gameScope, PresentationProfileChoices(imageQuality = ProfileImageQuality.CRT))
        assertEquals(40, core.profiles.global.volumePercent)
        assertNull(core.profiles.global.imageQuality)
        assertEquals(ProfileImageQuality.CRT, core.profiles.perGame["cart-1"]?.imageQuality)
        assertTrue(core.profiles.perSystem.isEmpty())
    }

    @Test
    fun sourceLabelsComeFromTheResolver() {
        val core =
            SmartVisualSettingsCore(
                GamePresentationProfiles(
                    global = PresentationProfileChoices(volumePercent = 40),
                    perSystem =
                        mapOf(
                            "snes" to PresentationProfileChoices(imageQuality = ProfileImageQuality.ORIGINAL),
                        ),
                    perGame = mapOf("cart-1" to PresentationProfileChoices(muted = true)),
                ),
            )
        val rows = core.model(gameScope).rows.associateBy { it.field }
        assertEquals("Set globally", rows.getValue(ResolvedPresentation.FIELD_VOLUME).sourceLabel)
        assertEquals("Set for this system", rows.getValue(ResolvedPresentation.FIELD_IMAGE_QUALITY).sourceLabel)
        assertEquals("Set for this game", rows.getValue(ResolvedPresentation.FIELD_MUTED).sourceLabel)
        assertEquals("Not set anywhere", rows.getValue(ResolvedPresentation.FIELD_CONTROLLER_PROFILE).sourceLabel)
    }

    @Test
    fun clearingAFieldReturnsItToUnset() {
        val core = SmartVisualSettingsCore(GamePresentationProfiles())
        core.update(globalScope, PresentationProfileChoices(imageQuality = ProfileImageQuality.CRT))
        core.update(globalScope, core.choicesFor(globalScope).copy(imageQuality = null))
        val row = core.model(globalScope).rows.first { it.field == ResolvedPresentation.FIELD_IMAGE_QUALITY }
        assertFalse(row.isSetHere)
        assertEquals(SmartVisualSettingsCore.NOT_SET_LABEL, row.storedValueLabel)
    }

    @Test
    fun recoveredLoadCarriesTheRecoveryState() {
        val load = PresentationProfileApplication.load("not a profile document")
        val core = SmartVisualSettingsCore.fromLoad(load)
        val model = core.model(globalScope)
        assertTrue(model.recovered)
        assertEquals(SmartVisualSettingsCore.RECOVERY_TEXT, model.recoveryText)
        core.resetToDefaults()
        assertEquals(GamePresentationProfiles(), core.profiles)
    }

    @Test
    fun saveReportsTheStoreResultVerbatim() {
        val core = SmartVisualSettingsCore(GamePresentationProfiles())
        assertTrue(core.save { true })
        assertFalse(core.save { false })
    }
}
