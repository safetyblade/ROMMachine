package com.swordfish.lemuroid.app.shared.game.viewmodel

import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

/** The Wii Remote/Nunchuk action layer is independent of the selected title and visual deck. */
internal object WiiMotionInputPolicy {
    fun usesStick(mode: String): Boolean = mode == "0" || mode == "1"

    fun supportsAimFire(mode: String): Boolean = usesStick(mode) || mode == "2"

    fun usesDigitalTriggers(
        system: SystemID,
        controller: TouchControllerID?,
    ): Boolean = system == SystemID.WII && controller == TouchControllerID.WII_NUNCHUK
}
