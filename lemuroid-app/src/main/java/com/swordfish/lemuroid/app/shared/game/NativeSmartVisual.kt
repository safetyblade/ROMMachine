package com.swordfish.lemuroid.app.shared.game

import android.content.Context

/** Startup-only ARMSX2 renderer preference. The old global setting remains the migration fallback. */
internal object NativeSmartVisual {
    const val ARMSX2_NAMESPACE = "native:armsx2"
    const val RENDERER = "renderer"
    val renderers = setOf("Vulkan", "OpenGL")

    fun armsx2Renderer(
        context: Context,
        cartridge: String?,
    ): String {
        val saved = DisplaySettingsStore(context).readSafely(cartridge).effective
            .engineOptions["$ARMSX2_NAMESPACE:$RENDERER"]
        val legacy = context.getSharedPreferences("armsx2-runtime", Context.MODE_PRIVATE)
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
}
