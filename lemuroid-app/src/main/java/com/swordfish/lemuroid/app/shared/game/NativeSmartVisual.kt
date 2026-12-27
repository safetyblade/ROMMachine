package com.swordfish.lemuroid.app.shared.game

import android.content.Context

/** Startup-only ARMSX2 renderer preference. The old global setting remains the migration fallback. */
internal object NativeSmartVisual {
    const val ARMSX2_NAMESPACE = "native:armsx2"
    const val XENIA_NAMESPACE = "native:xenia"
    const val HAKUX_NAMESPACE = "native:hakux"
    const val RENDERER = "renderer"
    val renderers = setOf("Vulkan", "OpenGL")

    fun armsx2Renderer(
        context: Context,
        cartridge: String?,
    ): String {
        val saved =
            DisplaySettingsStore(context).readSafely(cartridge).effective
                .engineOptions["$ARMSX2_NAMESPACE:$RENDERER"]
        val legacy =
            context.getSharedPreferences("armsx2-runtime", Context.MODE_PRIVATE)
                .getString("renderer", "Vulkan")
        return saved?.takeIf { it in renderers } ?: legacy?.takeIf { it in renderers } ?: "Vulkan"
    }

    fun setArmsx2Renderer(
        context: Context,
        cartridge: String?,
        renderer: String,
    ) {
        DisplaySettingsStore(context).setEngineOption(cartridge, ARMSX2_NAMESPACE, RENDERER, renderer, renderers)
    }

    data class StartupOption(
        val namespace: String,
        val key: String,
        val title: String,
        val values: Map<String, String>,
    )

    val armsx2Widescreen =
        StartupOption(
            ARMSX2_NAMESPACE,
            "widescreen",
            "Game-specific widescreen patches",
            linkedMapOf("off" to "Original · Auto", "on" to "Use matching patch · 4:3 videos"),
        )
    val armsx2Blending =
        StartupOption(
            ARMSX2_NAMESPACE,
            "accurate_blending_unit",
            "Blending accuracy",
            linkedMapOf(
                "0" to "Minimum",
                "1" to "Basic",
                "2" to "Medium",
                "3" to "High",
                "4" to "Full",
                "5" to "Maximum",
            ),
        )

    fun blendLevel(
        context: Context,
        cartridge: String?,
    ): String = saved(context, cartridge, armsx2Blending) ?: "1"

    val armsx2Resolution =
        StartupOption(
            ARMSX2_NAMESPACE,
            "internal_resolution",
            "HD 3D (internal resolution)",
            linkedMapOf("1.0" to "Native", "1.5" to "1.5×", "2.0" to "2×"),
        )

    val cemuResolution =
        StartupOption(
            "native:cemu",
            "cemu_internal_resolution",
            "HD 3D (internal resolution)",
            linkedMapOf("native" to "Native", "0.75x" to "0.75×", "1.5x" to "1.5×", "2x" to "2×"),
        )

    val xeniaFiltering =
        StartupOption(
            XENIA_NAMESPACE,
            "anisotropic_override",
            "Texture Clarity",
            linkedMapOf("-1" to "Engine default", "2" to "2×", "3" to "4×"),
        )

    val hakuxEdges =
        StartupOption(
            HAKUX_NAMESPACE,
            "fxaa",
            "Edge Quality (FXAA)",
            linkedMapOf("0" to "Off", "1" to "On"),
        )

    val hakuxUpscale =
        StartupOption(
            HAKUX_NAMESPACE,
            "upscale",
            "Screen upscaling",
            linkedMapOf("bilinear" to "Bilinear", "sgsr" to "SGSR"),
        )

    fun saved(
        context: Context,
        cartridge: String?,
        option: StartupOption,
    ): String? =
        DisplaySettingsStore(context).readSafely(cartridge).effective
            .engineOptions["${option.namespace}:${option.key}"]?.takeIf { it in option.values }

    fun xeniaArgs(
        context: Context,
        cartridge: String?,
    ): List<String> = listOfNotNull(saved(context, cartridge, xeniaFiltering)?.let { "--anisotropic_override=$it" })

    fun hakuxArgs(
        context: Context,
        cartridge: String?,
    ): List<String> =
        listOfNotNull(
            saved(context, cartridge, hakuxEdges)?.let { "fxaa=$it" },
            saved(context, cartridge, hakuxUpscale)?.let { "upscale=$it" },
        )
}
