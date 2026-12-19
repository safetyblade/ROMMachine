package com.swordfish.lemuroid.app.shared.game.vita

import android.content.Context
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import java.io.File
import java.security.MessageDigest

/** Profile-scoped atomic presentation preferences, inheritable by cartridge. */
internal class VitaPresentationSettings(
    private val store: DisplaySettingsStore,
    private val legacyOpacity: () -> Int = { 100 },
) {
    constructor(context: Context) : this(
        DisplaySettingsStore(
            File(
                context.filesDir,
                "cartdeck/vita-presentation/" +
                    MessageDigest.getInstance("SHA-256")
                        .digest(ProfileRuntimeResolver.activeIdentity(context).profileId.toByteArray())
                        .joinToString("") { "%02x".format(it) },
            ),
        ),
        {
            context.getSharedPreferences("vita-controls", Context.MODE_PRIVATE).getInt("opacity", 100)
        },
    )

    fun readOpacity(cartridge: String?): Int =
        store.readSafely(cartridge).effective.engineOptions["vita:opacity"]
            ?.toIntOrNull()?.takeIf { it in levels }
            ?: normalize(runCatching(legacyOpacity).getOrDefault(100))

    fun saveOpacity(
        cartridge: String?,
        opacity: Int,
    ): Boolean =
        runCatching {
            store.setEngineOption(cartridge, "vita", "opacity", opacity.toString(), levels.map(Int::toString).toSet())
        }.isSuccess

    companion object {
        private val levels = listOf(100, 80, 60, 40)

        fun normalize(value: Int): Int = levels.minBy { kotlin.math.abs(it.toLong() - value) }

        fun nextOpacity(value: Int): Int = levels[(levels.indexOf(normalize(value)) + 1) % levels.size]
    }
}
