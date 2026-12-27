package com.swordfish.lemuroid.app.shared.game

/** Only touch quality controls. Never infer an order from the core's current-value-first list. */
internal object GraphicsQuality {
    private val levels =
        mapOf(
            DisplayEngineOptions.PSX_ENHANCED_RESOLUTION to ("disabled" to "enabled"),
            DisplayEngineOptions.PSX_ENHANCED_TEXTURE_FIXUP to ("disabled" to "enabled"),
            "dolphin_efb_scale" to ("1" to "2"),
            "dolphin_max_anisotropy" to ("0" to "2"),
            "mupen64plus-43screensize" to ("320x240" to "640x480"),
            "ppsspp_internal_resolution" to ("480x272" to "960x544"),
            "ppsspp_texture_anisotropic_filtering" to ("disabled" to "4x"),
            "reicast_internal_resolution" to ("640x480" to "1280x960"),
            "reicast_anisotropic_filtering" to ("off" to "4"),
            "desmume_internal_resolution" to ("256x192" to "512x384"),
            "play_res_multi" to ("1x" to "2x"),
            "citra_resolution_factor" to ("1x (Native)" to "2x"),
        )

    fun preset(
        options: List<DisplayEngineOptions.Option>,
        enhanced: Boolean,
    ): Map<String, String> =
        options.mapNotNull { option ->
            val pair = levels[option.key] ?: return@mapNotNull null
            if (pair.first !in option.values || pair.second !in option.values) return@mapNotNull null
            option.key to if (enhanced) pair.second else pair.first
        }.toMap()
}
