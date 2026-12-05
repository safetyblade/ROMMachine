package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryCodec
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import java.io.File

/** Legacy access is never an authenticated secondary-player session. Fail closed for Junior,
 * Standard, invalid registry data or a future enabled multi-player flag. */
internal object LegacySafeSaveAccess {
    fun permitted(context: Context): Boolean =
        runCatching {
            if (PlayerProfile.MULTI_PLAYER_ENABLED ||
                GemRatingLocalStore.open(context).session.profileId != PlayerProfile.LEGACY_OWNER_ID
            ) return@runCatching false
            val root = context.applicationContext.filesDir.canonicalFile
            val registry = File(root, "cartdeck/profile-registry.txt")
            val backup = File(registry.path + ".bak")
            if (!registry.exists() && !backup.exists()) return@runCatching true
            // Do not authorise from a stale backup after a failed profile switch.
            if (registry != registry.canonicalFile || !registry.isFile ||
                registry.length() !in 1L..1048576L
            ) return@runCatching false
            val active = ProfileRegistryCodec.decode(registry.readText())?.active()
            active != null && active.kind == ProfileKind.MANAGER && !active.archived
        }.getOrDefault(false)

    fun requireOwner(context: Context) {
        check(permitted(context)) { "Current local Manager save access is required" }
    }
}
