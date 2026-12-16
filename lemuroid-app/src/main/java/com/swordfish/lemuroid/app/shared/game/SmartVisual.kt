package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.shared.settings.HDModeQuality
import com.swordfish.lemuroid.lib.library.SystemID

enum class ImageQuality {
    AUTOMATIC,
    ORIGINAL,
    ENHANCED,
    ENHANCED_PLUS,
    SHARP_PIXELS,
    CRT,
    LCD,
    MONOCHROME_GREEN,
    MONOCHROME_AMBER,
    MONOCHROME_GREY,
    ANALOGUE_COMPOSITE,
    ARCADE_MONITOR,
    CEL_SHADED,
    CINEMATIC,
}

/** Startup-only renderer policy. The core, viewport, timing and saved preferences are independent. */
internal object SmartVisual {
    enum class Shader { NATIVE, UNFILTERED, SHARP, LCD, CRT, LEGACY_FILTER, CUT, AUTHENTIC }

    data class Selection(
        val shader: Shader,
        val tier: HDModeQuality = HDModeQuality.LOW,
        val treatment: AuthenticDisplayBridge.Treatment? = null,
    )

    fun describe(selection: Selection): String =
        when (selection.shader) {
            Shader.NATIVE -> "Native renderer"
            Shader.UNFILTERED -> "Unenhanced output"
            Shader.SHARP -> "Sharp pixel edges"
            Shader.LCD -> "LCD display treatment"
            Shader.CRT -> "CRT display treatment"
            Shader.LEGACY_FILTER -> "Existing custom filter"
            Shader.AUTHENTIC -> selection.treatment?.label ?: "Display treatment"
            Shader.CUT ->
                when (selection.tier) {
                    HDModeQuality.LOW -> "CUT · balanced enhancement"
                    HDModeQuality.MEDIUM -> "CUT2 · advanced enhancement"
                    HDModeQuality.HIGH -> "CUT3 · maximum enhancement"
                }
        }

    fun usesLegacyQuality(choices: DisplaySettingsStore.Choices): Boolean =
        choices.imageQuality == null && choices.hasLegacyQualityOverride()

    fun resolve(
        choices: DisplaySettingsStore.Choices,
        system: SystemID,
        libretro: Boolean,
        glEsMajor: Int,
    ): Selection {
        if (!libretro) return Selection(Shader.NATIVE)
        if (glEsMajor < 2 || choices.imageQuality == ImageQuality.ORIGINAL) return Selection(Shader.UNFILTERED)
        when (choices.imageQuality) {
            ImageQuality.ENHANCED_PLUS ->
                return Selection(Shader.CUT, if (glEsMajor >= 3) HDModeQuality.HIGH else HDModeQuality.LOW)
            ImageQuality.SHARP_PIXELS -> return Selection(Shader.SHARP)
            ImageQuality.CRT -> return Selection(Shader.CRT)
            ImageQuality.LCD -> return Selection(Shader.LCD)
            ImageQuality.MONOCHROME_GREEN, ImageQuality.MONOCHROME_AMBER, ImageQuality.MONOCHROME_GREY,
            ImageQuality.ANALOGUE_COMPOSITE, ImageQuality.ARCADE_MONITOR,
            ImageQuality.CEL_SHADED, ImageQuality.CINEMATIC,
            -> return Selection(Shader.AUTHENTIC, treatment = AuthenticDisplayBridge.forQuality(choices.imageQuality))
            else -> Unit
        }
        if (choices.imageQuality == ImageQuality.ENHANCED || (usesLegacyQuality(choices) && choices.hd == true)) {
            val tier =
                choices.quality?.let { HDModeQuality.parse(it) }
                    ?: if (usesLegacyQuality(choices)) HDModeQuality.MEDIUM else HDModeQuality.LOW
            return Selection(Shader.CUT, if (glEsMajor >= 3) tier else HDModeQuality.LOW)
        }
        if (usesLegacyQuality(choices)) return Selection(Shader.LEGACY_FILTER)
        return Selection(
            when (system) {
                SystemID.GB, SystemID.GBC, SystemID.GBA, SystemID.GG, SystemID.LYNX,
                SystemID.NDS, SystemID.NGP, SystemID.NGC, SystemID.WS, SystemID.WSC,
                -> Shader.LCD
                SystemID.NES, SystemID.SNES, SystemID.SMS, SystemID.GENESIS, SystemID.SEGACD,
                SystemID.PC_ENGINE, SystemID.FBNEO, SystemID.MAME2003PLUS,
                SystemID.ATARI2600, SystemID.ATARI7800, SystemID.PSX,
                -> Shader.SHARP
                else -> Shader.UNFILTERED
            },
        )
    }
}
