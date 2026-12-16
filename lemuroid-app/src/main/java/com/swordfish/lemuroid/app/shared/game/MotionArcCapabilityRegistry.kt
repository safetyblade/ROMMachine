package com.swordfish.lemuroid.app.shared.game

import android.view.KeyEvent
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID

internal object MotionArcCapabilityRegistry {
    enum class Host {
        DOLPHIN_LIBRETRO,
        PCSX_REARMED,
        PLAY_LIBRETRO,
        HAKUX,
        ARMSX2,
        XENIA,
        CEMU_GAMEPAD,
        CEMU_PRO,
        VITA3K,
    }

    fun libretroHost(core: CoreID?): Host? =
        when (core) {
            CoreID.DOLPHIN_MODERN -> Host.DOLPHIN_LIBRETRO
            CoreID.PCSX_REARMED, CoreID.PCSX_REARMED_MODERN -> Host.PCSX_REARMED
            CoreID.PLAY_MODERN -> Host.PLAY_LIBRETRO
            else -> null
        }

    /** Resolve the same native host at settings entry points as the gameplay adapter. */
    fun nativeHost(
        host: NativeEngineRegistry.Host?,
        wiiuPro: Boolean,
    ): Host? =
        when (host) {
            NativeEngineRegistry.Host.HAKUX_SDL3 -> Host.HAKUX
            NativeEngineRegistry.Host.ARMSX2_ANDROID -> Host.ARMSX2
            NativeEngineRegistry.Host.XENIA_ANDROID -> Host.XENIA
            NativeEngineRegistry.Host.CEMU_VULKAN -> cemuHost(wiiuPro)
            NativeEngineRegistry.Host.VITA3K_ANDROID -> Host.VITA3K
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
        val pressurePercent: Int = 100,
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
        val analogTrigger: Boolean = false,
    ) {
        val shoulder: Boolean
            get() = keyCode in KeyEvent.KEYCODE_BUTTON_L1..KeyEvent.KEYCODE_BUTTON_R2
    }

    data class Capability(
        val system: SystemID,
        val controller: TouchControllerID,
        val host: Host,
        val actions: List<Action>,
        val defaults: Map<Preset, String> = emptyMap(),
        val profileKey: String? = null,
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

    val ps1DualShock = dualShock(SystemID.PSX, Host.PCSX_REARMED, "ps1")
    val playDualShock = dualShock(SystemID.PLAYSTATION_2, Host.PLAY_LIBRETRO, "ps2-play")

    val gameCube =
        Capability(
            system = SystemID.GAMECUBE,
            controller = TouchControllerID.GAMECUBE,
            host = Host.DOLPHIN_LIBRETRO,
            actions =
                listOf(
                    Action("gc.r", "R", KeyEvent.KEYCODE_BUTTON_R2),
                    Action("gc.l", "L", KeyEvent.KEYCODE_BUTTON_L2),
                    Action("gc.z", "Z", KeyEvent.KEYCODE_BUTTON_R1),
                    Action("gc.a", "A", KeyEvent.KEYCODE_BUTTON_A),
                    Action("gc.b", "B", KeyEvent.KEYCODE_BUTTON_B),
                    Action("gc.x", "X", KeyEvent.KEYCODE_BUTTON_X),
                    Action("gc.y", "Y", KeyEvent.KEYCODE_BUTTON_Y),
                ),
            defaults = mapOf(Preset.SHOOTER to "gc.r", Preset.RACER to "gc.a", Preset.CUSTOM to "gc.r"),
            profileKey = "gc-dolphin",
        )

    val wiiClassic =
        Capability(
            system = SystemID.WII,
            controller = TouchControllerID.WII_CLASSIC,
            host = Host.DOLPHIN_LIBRETRO,
            actions =
                listOf(
                    Action("classic.zr", "ZR", KeyEvent.KEYCODE_BUTTON_R1),
                    Action("classic.zl", "ZL", KeyEvent.KEYCODE_BUTTON_L1),
                    Action("classic.r", "R", KeyEvent.KEYCODE_BUTTON_R2),
                    Action("classic.l", "L", KeyEvent.KEYCODE_BUTTON_L2),
                    Action("classic.a", "A", KeyEvent.KEYCODE_BUTTON_A),
                    Action("classic.b", "B", KeyEvent.KEYCODE_BUTTON_B),
                    Action("classic.x", "X", KeyEvent.KEYCODE_BUTTON_X),
                    Action("classic.y", "Y", KeyEvent.KEYCODE_BUTTON_Y),
                ),
            defaults =
                mapOf(
                    Preset.SHOOTER to "classic.zr",
                    Preset.RACER to "classic.a",
                    Preset.CUSTOM to "classic.zr",
                ),
            profileKey = "wii-classic-dolphin",
        )

    val originalXbox =
        Capability(
            system = SystemID.XBOX,
            controller = TouchControllerID.XBOX,
            host = Host.HAKUX,
            actions =
                listOf(
                    Action("xbox.rt", "RT", KeyEvent.KEYCODE_BUTTON_R2, analogTrigger = true),
                    Action("xbox.lt", "LT", KeyEvent.KEYCODE_BUTTON_L2, analogTrigger = true),
                    Action("xbox.black", "Black", KeyEvent.KEYCODE_BUTTON_R1),
                    Action("xbox.white", "White", KeyEvent.KEYCODE_BUTTON_L1),
                    Action("xbox.a", "A", KeyEvent.KEYCODE_BUTTON_A),
                    Action("xbox.b", "B", KeyEvent.KEYCODE_BUTTON_B),
                    Action("xbox.x", "X", KeyEvent.KEYCODE_BUTTON_X),
                    Action("xbox.y", "Y", KeyEvent.KEYCODE_BUTTON_Y),
                ),
            defaults = Preset.entries.associateWith { "xbox.rt" },
            profileKey = "xbox-hakux",
        )

    val armsx2 =
        dualShock(SystemID.PLAYSTATION_2, Host.ARMSX2, "ps2-armsx2").let { capability ->
            capability.copy(
                actions =
                    capability.actions.map {
                        it.copy(analogTrigger = it.keyCode in KeyEvent.KEYCODE_BUTTON_L2..KeyEvent.KEYCODE_BUTTON_R2)
                    },
            )
        }

    val xenia =
        originalXbox.copy(
            system = SystemID.XBOX360,
            controller = TouchControllerID.XBOX360,
            host = Host.XENIA,
            actions =
                originalXbox.actions.map { action ->
                    when (action.keyCode) {
                        KeyEvent.KEYCODE_BUTTON_R1 -> Action("x360.rb", "RB", action.keyCode)
                        KeyEvent.KEYCODE_BUTTON_L1 -> Action("x360.lb", "LB", action.keyCode)
                        else -> action.copy(id = action.id.replace("xbox.", "x360."))
                    }
                },
            defaults = Preset.entries.associateWith { "x360.rt" },
            profileKey = "x360-xenia",
        )

    fun cemuHost(pro: Boolean): Host = if (pro) Host.CEMU_PRO else Host.CEMU_GAMEPAD

    private fun cemu(pro: Boolean): Capability {
        val key = if (pro) "cemu-pro" else "cemu-gamepad"
        return wiiClassic.copy(
            system = SystemID.WII_U,
            host = cemuHost(pro),
            actions = wiiClassic.actions.map { it.copy(id = it.id.replace("classic.", "$key.")) },
            defaults = mapOf(Preset.SHOOTER to "$key.zr", Preset.RACER to "$key.a", Preset.CUSTOM to "$key.zr"),
            profileKey = key,
        )
    }

    val vita =
        dualShock(SystemID.PLAYSTATION_VITA, Host.VITA3K, "vita").let { capability ->
            capability.copy(
                actions =
                    capability.actions.filterNot {
                        it.keyCode in KeyEvent.KEYCODE_BUTTON_L2..KeyEvent.KEYCODE_BUTTON_R2
                    }.map {
                        when (it.keyCode) {
                            KeyEvent.KEYCODE_BUTTON_L1 -> it.copy(label = "L")
                            KeyEvent.KEYCODE_BUTTON_R1 -> it.copy(label = "R")
                            else -> it
                        }
                    },
            )
        }

    val nativeCapabilities =
        listOf(
            ps1DualShock,
            playDualShock,
            gameCube,
            wiiClassic,
            originalXbox,
            armsx2,
            xenia,
            cemu(false),
            cemu(true),
            vita,
        )
    private val capabilities = listOf(wiiRelativePointer) + nativeCapabilities

    private fun dualShock(
        system: SystemID,
        host: Host,
        key: String,
    ): Capability =
        Capability(
            system = system,
            controller = TouchControllerID.PSX_DUALSHOCK,
            host = host,
            actions =
                listOf(
                    Action("$key.r1", "R1", KeyEvent.KEYCODE_BUTTON_R1),
                    Action("$key.r2", "R2", KeyEvent.KEYCODE_BUTTON_R2),
                    Action("$key.l1", "L1", KeyEvent.KEYCODE_BUTTON_L1),
                    Action("$key.l2", "L2", KeyEvent.KEYCODE_BUTTON_L2),
                    Action("$key.circle", "Circle", KeyEvent.KEYCODE_BUTTON_A),
                    Action("$key.cross", "Cross", KeyEvent.KEYCODE_BUTTON_B),
                    Action("$key.triangle", "Triangle", KeyEvent.KEYCODE_BUTTON_X),
                    Action("$key.square", "Square", KeyEvent.KEYCODE_BUTTON_Y),
                ),
            defaults = mapOf(Preset.SHOOTER to "$key.r1", Preset.RACER to "$key.cross", Preset.CUSTOM to "$key.r1"),
            profileKey = key,
        )

    fun resolve(
        system: SystemID,
        controller: TouchControllerID?,
        host: Host?,
    ): Capability? = capabilities.firstOrNull { it.system == system && it.controller == controller && it.host == host }
}
