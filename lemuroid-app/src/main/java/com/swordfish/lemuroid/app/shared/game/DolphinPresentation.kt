package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.SystemID

internal object DolphinPresentation {
    const val SCALE = "dolphin_efb_scale"
    const val ASPECT = "dolphin_aspect_ratio"
    const val HACK = "dolphin_widescreen_hack"
    const val PATCH = "native:dolphin:wide_patch"

    // GLContextLR fixes its backbuffer in Initialize. Do not resize the frontend FBO
    // under that context when the user returns from Graphics.
    fun refresh(
        system: SystemID,
        desired: List<CoreVariable>,
    ) = if (system == SystemID.GAMECUBE || system == SystemID.WII) {
        desired.filterNot { it.key == SCALE }
    } else {
        desired
    }

    fun options(
        system: SystemID,
        saved: Map<String, String>,
        namespace: String,
        patched: Boolean = false,
    ): List<CoreVariable> {
        if (system != SystemID.GAMECUBE && system != SystemID.WII) return emptyList()

        fun value(
            key: String,
            values: Set<String>,
            fallback: String,
        ): CoreVariable? {
            val choice =
                saved["$namespace:$key"]?.takeIf { it in values }
                    ?: fallback.takeIf { system == SystemID.GAMECUBE }
            return choice?.let { CoreVariable(key, it) }
        }
        return listOfNotNull(
            // A matched 16:9 projection needs a wide frame, never a second geometry correction.
            // Session-only overrides leave the unpatched preferences intact.
            if (patched) CoreVariable(ASPECT, "1") else value(ASPECT, setOf("0", "1", "2"), "0"),
            if (patched) CoreVariable(HACK, "disabled") else value(HACK, setOf("enabled", "disabled"), "disabled"),
            saved["$namespace:$SCALE"]?.takeIf { it in setOf("1", "2", "3") }?.let { CoreVariable(SCALE, it) },
        )
    }

    fun reconcile(
        options: List<CoreVariable>,
        overrides: List<CoreVariable>,
    ): List<CoreVariable> {
        if (overrides.isEmpty()) return options
        val keys = overrides.map { it.key }.toSet()
        return options.filterNot { it.key in keys } + overrides
    }

    // Old builds did not tag states. Keep ordinary unconfigured resumes, but
    // an explicit patch transition must not restore unknown guest projection data.
    fun skipResume(
        previous: Boolean?,
        choice: String?,
        matched: Boolean,
    ): Boolean = previous?.let { it != matched } ?: (choice == "off" || matched)

    fun hostReport(): String =
        runCatching {
            Class.forName(
                "com.swordfish.libretrodroid.LibretroDroid",
            ).getMethod("dolphinPresentation").invoke(null) as String
        }.getOrDefault("host_geometry=unavailable")
}
