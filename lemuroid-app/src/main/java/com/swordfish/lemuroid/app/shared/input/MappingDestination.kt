package com.swordfish.lemuroid.app.shared.input

import android.content.Context
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile

internal object MappingDestination {
    private const val PREFIX = "mapping-v2|"

    fun scoped(key: String) = key.startsWith(PREFIX)

    fun key(
        context: Context,
        system: String,
        cartridge: String?,
    ) = key(
        ProfileRuntimeResolver.activeIdentity(context).profileId,
        system,
        cartridge,
    )

    fun key(
        profile: String,
        system: String,
        cartridge: String?,
    ): String {
        require(
            profile.isNotBlank() && system.isNotBlank() && listOfNotNull(profile, system, cartridge).none { '|' in it },
        )
        return "$PREFIX$profile|$system|${cartridge.orEmpty()}"
    }

    fun direct(
        key: String,
        read: (String) -> ControllerProfileStore.Profile?,
    ): ControllerProfileStore.Profile? {
        read(key)?.let { return it }
        if (!scoped(key)) return null
        val fields = key.split('|')
        // Legacy cartridge overrides belong to the original owner only. A scoped reset
        // stores a null button map to stop the previous override from resurfacing.
        return if (fields[1] == PlayerProfile.LEGACY_OWNER_ID && fields.last().isNotEmpty()) {
            read(
                fields.last(),
            )
        } else {
            null
        }
    }

    fun resolve(
        key: String?,
        read: (String) -> ControllerProfileStore.Profile?,
    ): Map<Int, Int>? {
        if (key == null) return null
        direct(key, read)?.buttons?.let { return it }
        if (!scoped(key) || key.endsWith('|')) return null
        return read(key.substringBeforeLast('|') + "|")?.buttons
    }
}
