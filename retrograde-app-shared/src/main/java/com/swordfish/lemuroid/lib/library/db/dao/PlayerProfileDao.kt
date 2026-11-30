package com.swordfish.lemuroid.lib.library.db.dao

import androidx.room.Dao
import androidx.room.Query
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile

/** Foundation read surface only; future mutations must pass the authenticated profile service. */
@Dao
interface PlayerProfileDao {
    @Query("SELECT * FROM player_profiles ORDER BY createdAt, profileId")
    fun selectAll(): List<PlayerProfile>

    @Query("SELECT * FROM player_profiles WHERE profileId = :profileId")
    fun find(profileId: String): PlayerProfile?
}
