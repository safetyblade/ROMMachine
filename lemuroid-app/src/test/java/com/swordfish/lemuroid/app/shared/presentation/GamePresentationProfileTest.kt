package com.swordfish.lemuroid.app.shared.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePresentationProfileTest {
    private fun profiles() =
        GamePresentationProfiles(
            global =
                PresentationProfileChoices(
                    imageQuality = ProfileImageQuality.AUTOMATIC,
                    volumePercent = 80,
                    controllerProfileId = "global-pad",
                ),
            perSystem =
                mapOf(
                    "ps2" to
                        PresentationProfileChoices(
                            imageQuality = ProfileImageQuality.ENHANCED,
                            volumePercent = 60,
                        ),
                ),
            perGame =
                mapOf(
                    "cart-1" to PresentationProfileChoices(imageQuality = ProfileImageQuality.CRT, muted = true),
                ),
        )

    @Test
    fun resolutionFollowsGameThenSystemThenGlobal() {
        val resolved = PresentationProfileResolver.resolve(profiles(), "cart-1", "ps2")
        assertEquals(ProfileImageQuality.CRT, resolved.choices.imageQuality)
        assertEquals(FieldSource.GAME, resolved.sourceOf(ResolvedPresentation.FIELD_IMAGE_QUALITY))
        assertEquals(60, resolved.choices.volumePercent)
        assertEquals(FieldSource.SYSTEM, resolved.sourceOf(ResolvedPresentation.FIELD_VOLUME))
        assertEquals(true, resolved.choices.muted)
        assertEquals("global-pad", resolved.choices.controllerProfileId)
        assertEquals(FieldSource.GLOBAL, resolved.sourceOf(ResolvedPresentation.FIELD_CONTROLLER_PROFILE))
    }

    @Test
    fun unchosenFieldsStayUnsetAndResolverInventsNothing() {
        val resolved = PresentationProfileResolver.resolve(GamePresentationProfiles(), "cart-x", "nes")
        assertEquals(PresentationProfileChoices(), resolved.choices)
        assertTrue(ResolvedPresentation.FIELDS.all { resolved.sourceOf(it) == FieldSource.UNSET })
    }

    @Test
    fun codecRoundTripsAllLayers() {
        val original = profiles()
        assertEquals(original, PresentationProfileCodec.decode(PresentationProfileCodec.encode(original)))
    }

    @Test
    fun codecRejectsCorruptContent() {
        assertNull(PresentationProfileCodec.decode(null))
        assertNull(PresentationProfileCodec.decode("version=v9\nkind=presentation-profiles"))
        assertNull(
            PresentationProfileCodec.decode(
                "version=v1\nkind=presentation-profiles\nchoice=game|cart-1|volumePercent|900",
            ),
        )
        assertNull(
            PresentationProfileCodec.decode(
                "version=v1\nkind=presentation-profiles\nchoice=game|ghost|muted|true",
            ),
        )
    }

    @Test
    fun corruptLoadRecoversToGlobalDefaultWithRecoveryScreen() {
        val load = PresentationProfileApplication.load("version=v1\nkind=presentation-profiles\nbogus")
        assertTrue(load is PresentationProfileLoad.Recovered)
        val recovered = load as PresentationProfileLoad.Recovered
        assertEquals(GamePresentationProfiles(), recovered.profiles)
        assertEquals(
            PresentationProfileApplication.PROFILE_UNREADABLE_MESSAGE_KEY,
            recovered.errorScreen.messageKey,
        )
        assertTrue(recovered.errorScreen.recoveryActions.contains(RecoveryAction.RETURN_TO_SHELF))
    }

    @Test
    fun missingLoadIsAnEmptyLoadedProfileSet() {
        val load = PresentationProfileApplication.load(null)
        assertTrue(load is PresentationProfileLoad.Loaded)
        assertEquals(GamePresentationProfiles(), (load as PresentationProfileLoad.Loaded).profiles)
    }

    @Test
    fun sectionsCarryPerHostChoicesAndSources() {
        val resolved = PresentationProfileResolver.resolve(profiles(), "cart-1", "ps2")
        val sections = PresentationProfileApplication.sections(resolved)
        assertEquals(
            listOf(PresentationHost.DISPLAY, PresentationHost.AUDIO, PresentationHost.CONTROLLER),
            sections.map { it.host },
        )
        val display = sections.first { it.host == PresentationHost.DISPLAY }
        assertEquals(ProfileImageQuality.CRT, display.choices.imageQuality)
        assertEquals(FieldSource.GAME, display.sources[ResolvedPresentation.FIELD_IMAGE_QUALITY])
        val audio = sections.first { it.host == PresentationHost.AUDIO }
        assertEquals(60, audio.choices.volumePercent)
        assertTrue(audio.summary.contains("Muted"))
        val controller = sections.first { it.host == PresentationHost.CONTROLLER }
        assertEquals("global-pad", controller.choices.controllerProfileId)
    }
}
