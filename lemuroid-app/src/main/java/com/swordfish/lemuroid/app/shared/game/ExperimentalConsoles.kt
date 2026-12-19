package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID

internal object ExperimentalConsoles {
    val names =
        mapOf(
            SystemID.PLAYSTATION_3.dbname to "PlayStation 3",
        ).filterKeys(NativeGameSystems::active)

    fun allowed(
        context: Context,
        system: String,
    ): Boolean =
        NativeGameSystems.active(system) &&
            (system !in names || context.getSharedPreferences("experimental-consoles", 0).getBoolean(system, false))

    suspend fun change(
        context: Context,
        system: String,
        enabled: Boolean,
        verify: suspend () -> Boolean,
    ): Boolean {
        if (system !in names || !verify()) return false
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.getSharedPreferences("experimental-consoles", 0).edit().putBoolean(system, enabled).commit()
        }
    }
}
