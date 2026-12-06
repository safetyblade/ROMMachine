package com.swordfish.lemuroid.app.shared.game

import com.swordfish.libretrodroid.ShaderConfig

/** Optional additive pinned-host ABI. Standard host builds preserve their existing shader behaviour. */
internal object AuthenticDisplayBridge {
    enum class Treatment(val nativeId: Int, val label: String) {
        CRT(0, "Adjustable CRT"),
        LCD(1, "Adjustable LCD"),
        GREEN(2, "Monochrome green"),
        AMBER(3, "Monochrome amber"),
        GREY(4, "Monochrome greyscale"),
        COMPOSITE(5, "Analogue composite"),
        ARCADE(6, "Arcade monitor"),
        CEL(7, "Cel Shaded"),
        CINEMATIC(8, "Cinematic"),
    }

    private val constructor by lazy {
        runCatching {
            Class.forName("com.swordfish.libretrodroid.ShaderConfig\$AuthenticDisplay")
                .getConstructor(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
        }.getOrNull()
    }

    val available: Boolean
        get() = constructor != null

    fun forQuality(quality: ImageQuality?): Treatment? =
        when (quality) {
            ImageQuality.MONOCHROME_GREEN -> Treatment.GREEN
            ImageQuality.MONOCHROME_AMBER -> Treatment.AMBER
            ImageQuality.MONOCHROME_GREY -> Treatment.GREY
            ImageQuality.ANALOGUE_COMPOSITE -> Treatment.COMPOSITE
            ImageQuality.ARCADE_MONITOR -> Treatment.ARCADE
            ImageQuality.CEL_SHADED -> Treatment.CEL
            ImageQuality.CINEMATIC -> Treatment.CINEMATIC
            else -> null
        }

    // The new host validates modes 9..19; old hosts reject them and retain the previous look.
    fun colourConfig(
        treatment: ColourTreatment,
        strength: Int?,
    ): ShaderConfig? =
        if (treatment == ColourTreatment.OFF) {
            null
        } else {
            runCatching {
                constructor?.newInstance(treatment.mode, (strength ?: 2).coerceIn(1, 3)) as? ShaderConfig
            }.getOrNull()
        }

    val colourAvailable: Boolean
        get() = colourConfig(ColourTreatment.BRIGHTER, 2) != null

    fun config(
        treatment: Treatment,
        strength: Int?,
    ): ShaderConfig? =
        runCatching {
            constructor?.newInstance(treatment.nativeId, (strength ?: 2).coerceIn(1, 3)) as? ShaderConfig
        }.getOrNull()
}
