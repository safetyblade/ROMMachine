package com.swordfish.lemuroid.app.shared.game.viewmodel

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiiMotionInputPolicyTest {
    @Test
    fun relativeAndAbsoluteStickModesBothSupportIndependentFire() {
        assertTrue(WiiMotionInputPolicy.usesStick("0"))
        assertTrue(WiiMotionInputPolicy.usesStick("1"))
        assertFalse(WiiMotionInputPolicy.usesStick("2"))
        for (mode in listOf("0", "1", "2")) {
            assertTrue(WiiMotionInputPolicy.supportsAimFire(mode))
        }
        assertFalse(WiiMotionInputPolicy.supportsAimFire("unknown"))
    }

    @Test
    fun nunchukTriggersRouteAsRemappableButtonsWithoutChangingGameCubeOrClassic() {
        assertTrue(WiiMotionInputPolicy.usesDigitalTriggers(SystemID.WII, TouchControllerID.WII_NUNCHUK))
        assertFalse(WiiMotionInputPolicy.usesDigitalTriggers(SystemID.WII, TouchControllerID.GAMECUBE))
        assertFalse(WiiMotionInputPolicy.usesDigitalTriggers(SystemID.WII, TouchControllerID.WII_CLASSIC))
        assertFalse(WiiMotionInputPolicy.usesDigitalTriggers(SystemID.GAMECUBE, TouchControllerID.GAMECUBE))
        assertFalse(WiiMotionInputPolicy.usesDigitalTriggers(SystemID.WII, null))
    }
}
