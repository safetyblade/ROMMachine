package com.swordfish.lemuroid.app.shared.input

import android.content.pm.ActivityInfo
import com.swordfish.lemuroid.app.mobile.feature.game.NativeViewportPolicy
import com.swordfish.lemuroid.app.shared.game.DualGlass
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveProfilesTest {
    private fun pad(
        name: String,
        manual: String? = null,
        collision: Boolean = false,
        id: Int = 1,
    ) = PhysicalProfiles.resolve(
        HardwareIdentity(id, "stable", name, 0 to 0, emptySet(), emptySet()),
        PhysicalAssignment(profile = manual),
        collision,
    )

    @Test fun identityIsIndependentOfProtocol() {
        for (alias in listOf("Gamesir -Pocket 1", "Gamesir Pocket 1", " GAMEsir - Pocket 1 ")) {
            val clip = pad(alias)
            assertEquals(Structure.CLIP, clip.definition.structure)
            assertEquals(setOf(108, 109), clip.definition.shortcut)
            assertTrue(clip.definition.verifiedIds.isEmpty())
            assertEquals(-1, clip.orientation.requested(-1))
            assertFalse(pad(alias, "standard").adapted)
        }
        for (name in listOf("Xbox Wireless Controller", "Pro Controller", "GameSir Pocket 10", "Wireless Controller")) {
            assertFalse(pad(name).adapted)
        }
        val anko = pad("Xbox Wireless Controller", "telescopic")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, anko.orientation.requested(-1))
        assertEquals(100, anko.visible)
        assertEquals(66, pad("Pro Controller", "pocket-1").visible)
        assertFalse(pad("Pro Controller", "pocket-1", collision = true).adapted)
        assertTrue(pad("Pro Controller", "pocket-1", id = 75).adapted)
        assertEquals(7, PhysicalProfiles.catalogue.map { it.structure }.distinct().size)
    }

    @Test fun liveMountSurvivesCapabilityAndRuntimeIdChanges() {
        val old = pad("Gamesir Pocket 1", id = 8)
        val other =
            pad("Xbox Wireless Controller", "telescopic", id = 2).let {
                it.copy(device = it.device.copy(descriptor = "other"))
            }
        val changed = old.copy(device = old.device.copy(axes = setOf(15, 16)))
        assertEquals(changed, PhysicalProfiles.owner(listOf(other, changed), old))
        val awake = changed.copy(device = changed.device.copy(id = 11))
        assertEquals(awake, PhysicalProfiles.owner(listOf(other, awake), changed))
        assertEquals(other, PhysicalProfiles.owner(listOf(other, awake.copy(ambiguous = true)), changed))
    }

    @Test fun secondPadDoesNotStealTheScreen() {
        val clip = pad("Gamesir Pocket 1")
        val assigned = pad("Wireless", "telescopic", id = 2)
        val standard = pad("Pro Controller", id = 3)
        assertEquals(clip, PhysicalProfiles.owner(listOf(assigned, standard, clip), clip))
        assertEquals(assigned, PhysicalProfiles.owner(listOf(assigned, standard, clip), null))
        assertNull(PhysicalProfiles.owner(listOf(standard), clip))
        assertEquals(10, PhysicalProfiles.owner(emptyList(), clip)?.orientation.requested(10))
    }

    @Test fun surfaceAndDualGlassFitPhoneBoundsWithoutPersistingRotation() {
        val clip = pad("Gamesir Pocket 1")
        for ((width, height) in listOf(720 to 1280, 1080 to 2340, 1440 to 3200)) {
            val safe = clip.boundary(height)
            assertEquals(height * 66 / 100, safe)
            for (aspect in listOf(4f / 3, 16f / 9, 3f)) {
                val fit = requireNotNull(NativeViewportPolicy.fit(width.toFloat(), safe.toFloat(), aspect))
                assertTrue(fit.left >= 0 && fit.top >= 0 && fit.right <= width && fit.bottom <= safe)
                assertEquals(aspect, fit.width / fit.height, 0.001f)
            }
            val glass = DualGlass(false, false, width.toFloat(), safe.toFloat(), true)
            for (three in listOf(true, false)) {
                assertTrue(glass.sideBySide(three, "Side-by-side"))
                assertFalse(glass.sideBySide(three, "Stacked"))
            }
        }
    }

    @Test fun coveredTouchAndCrossingCancelExactlyOnce() {
        val contacts = ContactGuard()
        assertEquals(ContactGuard.Decision.DROP, contacts.route(true, false, true))
        assertEquals(ContactGuard.Decision.DROP, contacts.route(false, false, false))
        assertEquals(ContactGuard.Decision.PASS, contacts.route(true, false, false))
        assertEquals(ContactGuard.Decision.CANCEL, contacts.route(false, false, true))
        assertEquals(ContactGuard.Decision.DROP, contacts.route(false, true, false))
        assertEquals(ContactGuard.Decision.PASS, contacts.route(true, false, false))
        assertEquals(ContactGuard.Decision.PASS, contacts.route(false, true, false))
    }

    @Test fun keysHatAndAxisShareOnePairOfEdges() {
        val edges = mutableListOf<Pair<Int, Boolean>>()
        val emit = { key: Int, down: Boolean -> edges += key to down }
        val dpad = PhysicalDirections(false)
        dpad.key(22, true, emit)
        dpad.motion(1f, 0f, 1f, 0f, emit)
        dpad.key(22, false, emit)
        dpad.motion(0f, 0f, 0.41f, 0f, emit)
        assertEquals(listOf(22 to true), edges)
        dpad.motion(0f, 0f, 0.25f, 0f, emit)
        dpad.motion(0f, 0f, 0.45f, 0f, emit)
        assertEquals(listOf(22 to true, 22 to false), edges)
        dpad.motion(0f, 0f, -1f, 1f, emit)
        dpad.clear(emit)
        assertEquals(setOf(21 to false, 20 to false), edges.takeLast(2).toSet())
    }

    @Test fun optionalCardinalLockKeepsFirstUntilReleased() {
        val edges = mutableListOf<Pair<Int, Boolean>>()
        val emit = { key: Int, down: Boolean -> edges += key to down }
        val pad = PhysicalDirections(true)
        pad.key(19, true, emit)
        pad.motion(1f, 0f, 0f, 0f, emit)
        pad.key(19, false, emit)
        pad.clear(emit)
        assertEquals(listOf(19 to true, 19 to false, 22 to true, 22 to false), edges)
    }

    @Test fun clipLayoutMaximisesBothScreensAndHonoursExplicitChoices() {
        for (three in listOf(true, false)) {
            val glass = DualGlass(false, false, 1080f, 1500f, true)
            assertFalse(glass.sideBySide(three, "Auto", clipped = true))
            assertTrue(glass.sideBySide(three, "Side-by-side", clipped = true))
            val short = glass.copy(height = 390f)
            assertTrue(short.sideBySide(three, "Auto", clipped = true))
            assertFalse(short.sideBySide(three, "Stacked", clipped = true))
        }
    }

    @Test fun clipClearanceFollowsActualRotationAndCalibration() {
        val clip = pad("Gamesir Pocket 1")
        val landscape = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        assertEquals(landscape, clip.orientation.requested(landscape))
        val visible = clip.accessibleHeight(1080, 2340, 385f, 2.75f)
        assertEquals(clip.boundary(2340, 385f) - 44, visible)
        assertEquals(visible - 46, clip.menuHeight(1080, 2340, 385f, 2.75f))
        assertEquals(1080, clip.menuHeight(2340, 1080, 385f, 2.75f))
        assertEquals(2340, pad("Pro Controller").menuHeight(1080, 2340, 385f, 2.75f))
        assertEquals(1080, clip.accessibleHeight(2340, 1080, 385f, 2.75f))
        assertEquals(visible, clip.accessibleHeight(1080, 2340, 385f, 2.75f))
        assertEquals(
            1126,
            clip.copy(assignment = PhysicalAssignment(visiblePercent = 50)).accessibleHeight(1080, 2340, 385f, 2.75f),
        )
        assertEquals(2340, pad("Pro Controller").accessibleHeight(1080, 2340, 385f, 2.75f))
    }

    @Test fun physicalFitAndHeldOutput() {
        val clip = pad("Gamesir Pocket 1")
        assertTrue(clip.boundary(2340, 385f) in 1540..1560)
        assertEquals(400 * 52 / 25.4f, (2340 - clip.boundary(2340, 400f)).toFloat(), 1f)
        assertEquals(clip.boundary(2340, 400f) + 200, clip.boundary(2540, 400f))
        assertEquals(1170, clip.copy(assignment = PhysicalAssignment(visiblePercent = 50)).boundary(2340, 400f))
        assertEquals(1f to -1f, heldDirection(0, listOf(0 to 22, 0 to 19, 1 to 21)))
        assertEquals(0f to -1f, heldDirection(0, listOf(0 to 19)))
        assertEquals(0f to 0f, heldDirection(0, emptyList()))
    }

    @Test fun axisOnlyDirectionsReachTheGuestControl() {
        for (code in 19..22) {
            assertEquals(code, directionTarget(code, 0, true))
            assertEquals(0, directionTarget(code, 0, false))
            assertEquals(96, directionTarget(code, 96, true))
        }
        val assignment = PhysicalAssignment()
        assertTrue(assignment.useStick(TouchControllerID.GAMECUBE))
        assertTrue(assignment.useStick(TouchControllerID.WII_NUNCHUK))
        assertFalse(assignment.useStick(TouchControllerID.WII_SIDEWAYS))
        assertFalse(assignment.copy(forceDpad = true).useStick(TouchControllerID.GAMECUBE))
        assertTrue(assignment.copy(stickMode = true).useStick(null))
    }
}
