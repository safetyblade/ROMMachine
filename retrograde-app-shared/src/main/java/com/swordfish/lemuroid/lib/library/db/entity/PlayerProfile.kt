package com.swordfish.lemuroid.lib.library.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Local installation identity only; not a cloud account or native console identity. */
@Entity(tableName = "player_profiles")
data class PlayerProfile(
    @PrimaryKey val profileId: String,
    val displayName: String,
    val role: String,
    val avatarRef: String?,
    val themeId: String?,
    val createdAt: Long,
    val archived: Boolean,
) {
    companion object {
        // The existing PC local-owner namespace. Never generate another ID for legacy progress.
        const val LEGACY_OWNER_ID = "00000000-0000-4000-8000-000000000001"

        // No switching, creation UI or new-player launches until authenticated policy and isolation.
        const val MULTI_PLAYER_ENABLED = false
    }

    enum class Role {
        MANAGER,
        STANDARD,
        JUNIOR,
    }
}
