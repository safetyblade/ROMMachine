package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

internal object MotionArcCapabilityRegistry {
    enum class Host { DOLPHIN_LIBRETRO }

    data class Action(
        val id: String,
        val label: String,
        val keyCode: Int,
    )

    data class Capability(
        val system: SystemID,
        val controller: TouchControllerID,
        val host: Host,
        val actions: List<Action>,
    )

    val wiiRelativePointer =
        Capability(
            system = SystemID.WII,
            controller = TouchControllerID.WII_NUNCHUK,
            host = Host.DOLPHIN_LIBRETRO,
            actions =
                listOf(
                    Action("wii.a", "A", KeyEvent.KEYCODE_BUTTON_A),
                    Action("wii.b", "B", KeyEvent.KEYCODE_BUTTON_B),
                ),
        )

    fun resolve(
        system: SystemID,
        controller: TouchControllerID?,
        host: Host?,
    ): Capability? = wiiRelativePointer.takeIf { it.system == system && it.controller == controller && it.host == host }
}
