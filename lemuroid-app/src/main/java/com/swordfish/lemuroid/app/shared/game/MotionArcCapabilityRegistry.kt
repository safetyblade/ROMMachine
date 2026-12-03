package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

internal object MotionArcCapabilityRegistry {
    enum class Host { DOLPHIN_LIBRETRO, PCSX_REARMED }

    fun libretroHost(core: CoreID?): Host? =
        when (core) {
            CoreID.DOLPHIN_MODERN -> Host.DOLPHIN_LIBRETRO
            CoreID.PCSX_REARMED, CoreID.PCSX_REARMED_MODERN -> Host.PCSX_REARMED
            else -> null
        }

    enum class Stick { LEFT, RIGHT }

    enum class Preset { SHOOTER, RACER, CUSTOM }

    enum class Response { LINEAR, PRECISE }

    data class NativeProfile(
        val enabled: Boolean = false,
        val preset: Preset = Preset.SHOOTER,
        val customStick: Stick = Stick.RIGHT,
        val actionIds: Map<Preset, String> = emptyMap(),
        val invertX: Boolean = false,
        val invertY: Boolean = false,
        val deadzonePercent: Int = 0,
        val response: Response = Response.LINEAR,
    ) {
        val stick: Stick
            get() =
                when (preset) {
                    Preset.SHOOTER -> Stick.RIGHT
                    Preset.RACER -> Stick.LEFT
                    Preset.CUSTOM -> customStick
                }

        fun action(capability: Capability): Action =
            capability.actions.firstOrNull { it.id == actionIds[preset] }
                ?: capability.actions.first { it.id == capability.defaults.getValue(preset) }
    }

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
        val defaults: Map<Preset, String> = emptyMap(),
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

    val ps1DualShock =
        Capability(
            system = SystemID.PSX,
            controller = TouchControllerID.PSX_DUALSHOCK,
            host = Host.PCSX_REARMED,
            actions =
                listOf(
                    Action("ps1.r1", "R1", KeyEvent.KEYCODE_BUTTON_R1),
                    Action("ps1.r2", "R2", KeyEvent.KEYCODE_BUTTON_R2),
                    Action("ps1.l1", "L1", KeyEvent.KEYCODE_BUTTON_L1),
                    Action("ps1.l2", "L2", KeyEvent.KEYCODE_BUTTON_L2),
                    Action("ps1.circle", "Circle", KeyEvent.KEYCODE_BUTTON_A),
                    Action("ps1.cross", "Cross", KeyEvent.KEYCODE_BUTTON_B),
                    Action("ps1.triangle", "Triangle", KeyEvent.KEYCODE_BUTTON_X),
                    Action("ps1.square", "Square", KeyEvent.KEYCODE_BUTTON_Y),
                ),
            defaults = mapOf(Preset.SHOOTER to "ps1.r1", Preset.RACER to "ps1.cross", Preset.CUSTOM to "ps1.r1"),
        )

    private val capabilities = listOf(wiiRelativePointer, ps1DualShock)

    fun resolve(
        system: SystemID,
        controller: TouchControllerID?,
        host: Host?,
    ): Capability? = capabilities.firstOrNull { it.system == system && it.controller == controller && it.host == host }
}
