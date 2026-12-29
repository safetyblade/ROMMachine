package com.swordfish.lemuroid.app.mobile.feature.game

import com.swordfish.lemuroid.app.shared.game.DualGlass
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLandscapeTest {
    @Test
    fun rotationAndPadSleepReevaluateBothPanelRatios() {
        for (threeDS in listOf(false, true)) {
            val portrait = DualGlass(false, true, 360f, 580f, true)
            assertFalse(portrait.sideBySide(threeDS, "Auto"))
            assertTrue(portrait.sideBySide(threeDS, "Side-by-side"))
            val compact = DualGlass(true, true, 300f, 280f, true)
            assertFalse(compact.sideBySide(threeDS, "Auto"))
            assertFalse(compact.sideBySide(threeDS, "Side-by-side"))
            val tv = compact.copy(virtual = false, width = 1920f, height = 1080f)
            assertTrue(tv.sideBySide(threeDS, "Auto"))
            assertFalse(tv.sideBySide(threeDS, "Stacked"))
            val phone = compact.copy(width = 520f, height = 300f)
            assertTrue(phone.sideBySide(threeDS, "Auto"))
            assertFalse(phone.copy(controlsFit = false).sideBySide(threeDS, "Auto"))
            assertFalse(phone.copy(controlsFit = false).sideBySide(threeDS, "Side-by-side"))
            assertFalse(tenInchTablet(threeDS))
        }
    }

    private fun tenInchTablet(threeDS: Boolean) = DualGlass(true, true, 824f, 720f, true).sideBySide(threeDS, "Auto")

    @Test
    fun defaultDeckReservesGlassWithoutDisplacingSpecialisedOrPhysicalControls() {
        assertTrue(GameScreenLayout.defaultHardwareDeck(true, false, false))
        assertFalse(GameScreenLayout.defaultHardwareDeck(false, false, false))
        assertFalse(GameScreenLayout.defaultHardwareDeck(true, true, false))
        assertFalse(GameScreenLayout.defaultHardwareDeck(true, false, true))
    }

    @Test
    fun dedicatedTouchFallbackDoesNotOverlayDualScreenGlass() {
        assertFalse(GameScreenLayout.useFullLandscapeViewport(false, true, false, true))
        assertTrue(GameScreenLayout.useFullLandscapeViewport(true, false, false, true))
        assertTrue(GameScreenLayout.useFullLandscapeViewport(false, false, true, true))
    }

    @Test
    fun bothNativeInventoriesAndProgramButtonsClearTheTouchscreen() {
        for ((w, h) in listOf(568f to 280f, 640f to 320f, 852f to 393f, 1280f to 800f)) {
            val safe = PivotArcBounds(23f, 8f, w - 8f, h - 20f)
            val glass = checkNotNull(DualDeck.glass(safe, null))
            assertEquals(safe.height, glass.height, 0.01f)
            assertTrue(checkNotNull(DualDeck.glass(safe, null, threeDS = false)).width > glass.width)
            for (controller in listOf(
                TouchControllerID.MELONDS,
                TouchControllerID.DESMUME,
                TouchControllerID.NINTENDO_3DS,
            )) {
                val threeDS = controller == TouchControllerID.NINTENDO_3DS
                val glass = checkNotNull(DualDeck.glass(safe, null, threeDS = threeDS))
                val inventory = checkNotNull(StandaloneGripArcLayout.inventoryFor(controller))
                val deck =
                    checkNotNull(
                        StandaloneGripArcLayout.dualLandscape(inventory, safe, glass, GripArcDirectionSize.AUTO),
                    )
                assertTrue(deck.complete)
                assertEquals(setOf(1, 2), deck.dock.targets.keys)
                assertEquals(controller == TouchControllerID.NINTENDO_3DS, "AnalogL" in deck.controls)
                val all = (deck.controls.values + deck.dock.targets.values).toList()
                all.forEachIndexed { index, target ->
                    assertTrue(target.width >= 48f && target.height >= 48f)
                    assertTrue(target.inside(safe))
                    assertFalse(target.intersects(glass))
                    assertFalse(all.take(index).any { it.intersects(target) })
                }
            }
        }
    }

    @Test
    fun pivotRetainsTheOneHandConstellationBesideBothScreens() {
        for ((system, controller) in listOf(
            SystemID.NDS to TouchControllerID.MELONDS,
            SystemID.NINTENDO_3DS to TouchControllerID.NINTENDO_3DS,
        )) {
            val profile = checkNotNull(PivotArcSoloProfiles.forMode(system, controller, false, true))
            val safe = PivotArcBounds(8f, 8f, 844f, 370f)
            for (left in listOf(false, true)) {
                val glass = checkNotNull(DualDeck.glass(safe, left, profile))
                val side = if (left) safe.copy(right = glass.left - 3f) else safe.copy(left = glass.right + 3f)
                val fit = PivotArcSoloSolver.resolve(profile, side, glass, left, 0f, 0f, true, sidePanel = true)
                val controls = (fit as PivotArcResolution.Fits).placement.controls
                assertEquals(profile.seats.map { it.id }.toSet(), controls.keys)
                assertTrue(controls.values.all { it.inside(side) && !it.intersects(glass) })
            }
        }
    }

    @Test
    fun guestAspectCanOverrideEachFallbackWithoutUsingAndroidDimensions() {
        for (host in NativeViewportPolicy.Host.entries) {
            val fallback = NativeViewportPolicy.presentationAspect(host)
            assertEquals(fallback, NativeViewportPolicy.presentationAspect(host, Float.NaN))
            for (ratio in listOf(4f / 3, 16f / 9, 10f / 9, 3f / 2, 30f / 17)) {
                val fit = NativeViewportPolicy.fit(2400f, 1080f, NativeViewportPolicy.presentationAspect(host, ratio))
                assertEquals(ratio, fit.width / fit.height, 0.0001f)
                assertTrue(fit.left >= 0 && fit.top >= -0.001f)
            }
        }
    }
}
