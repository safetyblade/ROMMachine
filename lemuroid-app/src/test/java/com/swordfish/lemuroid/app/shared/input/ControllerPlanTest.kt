package com.swordfish.lemuroid.app.shared.input

import com.swordfish.lemuroid.app.shared.game.viewmodel.ControllerPlan
import com.swordfish.lemuroid.lib.library.ControllerConfigs
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerPlanTest {
    @Test fun nativePortsFollowGuestProfileAndTouchSurvivesPadRemoval() {
        val core = CoreID.DOLPHIN_MODERN
        val saved = mapOf(0 to ControllerConfigs.WII_GAMECUBE)

        fun ids(vararg ports: Int) = ControllerPlan.types(core, saved, ports.toSet()).mapValues { it.value.libretroId }
        assertEquals(mapOf(0 to 1537), ids())
        assertEquals(mapOf(0 to 1537, 1 to 1537), ids(0, 1))
        assertTrue(ControllerPlan.touchFallback(listOf(1)))
        assertFalse(ControllerPlan.touchFallback(listOf(0, 1)))
        assertEquals(ids(0, 1), ids(1))
        assertEquals(setOf(0, 1, 2, 3), ids(0, 1, 2, 3, 4).keys)
        assertEquals(mapOf(0 to 1537), ids())
        assertEquals(
            1,
            ControllerPlan.types(core, mapOf(0 to ControllerConfigs.GAMECUBE), emptySet()).getValue(0).libretroId,
        )
    }

    @Test fun unrelatedPlayersRetainPressedAxesAcrossDisconnectAndReplacement() {
        val before = mapOf(2 to (0 to "one"), 3 to (1 to "two"))
        val held = ControllerDigitalAxisState()
        held.update(0, setOf(97))
        held.update(1, setOf(98))
        val changed = ControllerPlan.changed(before, before - 2)
        assertEquals(setOf(0), changed)
        changed.forEach(held::release)
        assertTrue(held.update(0, setOf(97)).single().down)
        assertTrue(held.update(1, setOf(98)).isEmpty())
        assertEquals(setOf(0), ControllerPlan.changed(before, before + (2 to (0 to "new"))))
        assertEquals(setOf(0, 1), ControllerPlan.changed(before, mapOf(2 to (1 to "one"), 3 to (0 to "two"))))
    }

    @Test fun playDualShockAndSegaDirectPortsRespectNativeLimits() {
        val play =
            NativeGameSystems.configurations().flatMap {
                it.systemCoreConfigs
            }.single { it.coreID == CoreID.PLAY_MODERN }
        val ports =
            ControllerPlan.types(
                play.coreID,
                mapOf(0 to play.controllerConfigs.getValue(0).first()),
                setOf(0, 1, 2),
            )
        assertEquals(mapOf(0 to 257, 1 to 257), ports.mapValues { it.value.libretroId })
        assertEquals(2, ControllerPlan.capacity(CoreID.GENESIS_PLUS_GX, SystemID.GENESIS))
        assertEquals(1, ControllerPlan.capacity(CoreID.GENESIS_PLUS_GX, SystemID.GG))
    }

    @Test fun explicitResetReconnectsWiiWithoutUnpluggingOnEveryResume() {
        listOf(513, 769, 1025, 1537).forEach { id ->
            assertEquals(listOf(id), ControllerPlan.deviceSequence(SystemID.WII, id, false))
            assertEquals(listOf(0, id), ControllerPlan.deviceSequence(SystemID.WII, id, true))
        }
        assertEquals(listOf(1), ControllerPlan.deviceSequence(SystemID.GAMECUBE, 1, true))
    }

    @Test fun registeredHostsStayWithinNativeInputArrayBounds() {
        (GameSystem.all() + NativeGameSystems.configurations()).distinctBy { it.id }.forEach { system ->
            system.systemCoreConfigs.forEach { core ->
                val count = ControllerPlan.capacity(core.coreID, system.id)
                assertTrue(count in 1..8)
                if (core.coreID == CoreID.MEDNAFEN_PCE_FAST) assertEquals(5, count)
                if (core.coreID == CoreID.SNES9X) {
                    val primary = core.controllerConfigs.getValue(0).first()
                    val profiles = mapOf(0 to primary)
                    val two = ControllerPlan.types(core.coreID, profiles, setOf(0, 1))
                    val five = ControllerPlan.types(core.coreID, profiles, (0..4).toSet())
                    val eight = ControllerPlan.types(core.coreID, profiles, (0..7).toSet())
                    assertEquals(primary, two[1])
                    assertEquals(primary, five[0])
                    assertEquals(257, five[1]?.libretroId)
                    assertEquals(257, eight[0]?.libretroId)
                    assertEquals(257, eight[1]?.libretroId)
                }
                val primary = core.controllerConfigs.getValue(0).first()
                val plan = ControllerPlan.types(core.coreID, mapOf(0 to primary), (0..15).toSet(), system.id)
                assertEquals((0 until count).toSet(), plan.keys)
            }
        }
    }
}
