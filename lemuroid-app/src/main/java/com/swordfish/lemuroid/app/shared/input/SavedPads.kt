package com.swordfish.lemuroid.app.shared.input

import android.content.Context
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class SavedPad(
    val descriptor: String,
    val name: String,
    val family: ControllerHardwareProfile.Family,
    val fallback: Map<Int, Int>,
    val available: Set<Int> = fallback.keys,
)

internal class SavedPads(context: Context) {
    private val prefs = context.getSharedPreferences("controller-inventory-v1", Context.MODE_PRIVATE)
    private val prefix = ProfileRuntimeResolver.activeIdentity(context).profileId + "|"

    fun remember(pad: SavedPad) {
        if (pad.descriptor.isBlank()) return
        val key = prefix + pad.descriptor
        val value = Json.encodeToString(pad)
        if (prefs.getString(key, null) != value) prefs.edit().putString(key, value).apply()
    }

    fun all() =
        prefs.all.filterKeys { it.startsWith(prefix) }.values.mapNotNull {
            runCatching { Json.decodeFromString<SavedPad>(it as String) }.getOrNull()
        }.sortedBy { it.name }
}
