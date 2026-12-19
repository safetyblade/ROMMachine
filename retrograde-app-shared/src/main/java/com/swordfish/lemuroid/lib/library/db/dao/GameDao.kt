/*
 * GameDao.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.swordfish.lemuroid.lib.library.db.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.Flow

private const val VISIBLE = "systemId != '${NativeGameSystems.SUSPENDED}'"

@Dao
interface GameDao {
    @Query("SELECT * FROM games WHERE $VISIBLE ORDER BY COALESCE(customName, title) COLLATE NOCASE, id")
    fun visibleGames(): Flow<List<Game>>

    // Maintenance and reconciliation need the complete inventory, including suspended cartridges.
    @Query("SELECT * FROM games ORDER BY COALESCE(customName, title) COLLATE NOCASE, id")
    fun selectShelfGames(): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE cartridgeId = :cartridgeId")
    suspend fun selectByCartridgeId(cartridgeId: String): Game?

    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun selectById(id: Int): Game?

    @Query(
        "UPDATE games SET customCoverUri = :replacement " +
            "WHERE id = :id AND cartridgeId = :cartridgeId AND customCoverUri IS :expected",
    )
    suspend fun replaceCoverIfCurrent(
        id: Int,
        cartridgeId: String,
        expected: String?,
        replacement: String?,
    ): Int

    @Query("SELECT * FROM games WHERE fileUri = :fileUri")
    fun selectByFileUri(fileUri: String): Game?

    @Query("SELECT * FROM games WHERE $VISIBLE AND lastIndexedAt < :lastIndexedAt")
    fun selectByLastIndexedAtLessThan(lastIndexedAt: Long): List<Game>

    @Query("SELECT * FROM games WHERE $VISIBLE AND isFavorite = 1 ORDER BY COALESCE(customName, title) ASC")
    fun selectFavorites(): PagingSource<Int, Game>

    @Query(
        """
        SELECT * FROM games WHERE $VISIBLE AND lastPlayedAt IS NOT NULL AND isFavorite = 0
        ORDER BY lastPlayedAt DESC LIMIT :limit
        """,
    )
    fun selectFirstUnfavoriteRecents(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE $VISIBLE AND isFavorite = 1 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun selectFirstFavoritesRecents(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE $VISIBLE AND lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun asyncSelectFirstRecents(limit: Int): List<Game>

    @Query("SELECT * FROM games WHERE $VISIBLE AND isFavorite = 1 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun selectFirstFavorites(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE $VISIBLE AND lastPlayedAt IS NULL LIMIT :limit")
    fun selectFirstNotPlayed(limit: Int): Flow<List<Game>>

    @Query(
        "SELECT * FROM games WHERE $VISIBLE AND systemId = :systemId ORDER BY COALESCE(customName, title) ASC, id DESC",
    )
    fun selectBySystem(systemId: String): PagingSource<Int, Game>

    @Query(
        "SELECT * FROM games WHERE $VISIBLE AND systemId IN (:systemIds) " +
            "ORDER BY COALESCE(customName, title) ASC, id DESC",
    )
    fun selectBySystems(systemIds: List<String>): PagingSource<Int, Game>

    @Query("SELECT DISTINCT systemId FROM games WHERE $VISIBLE ORDER BY systemId ASC")
    suspend fun selectSystems(): List<String>

    @Query("SELECT count(*) count, systemId systemId FROM games WHERE $VISIBLE GROUP BY systemId")
    fun selectSystemsWithCount(): Flow<List<SystemCount>>

    @Insert
    fun insert(games: List<Game>): List<Long>

    @Delete
    fun delete(games: List<Game>)

    @Update
    suspend fun update(game: Game)

    @Update
    fun update(games: List<Game>)
}

data class SystemCount(val systemId: String, val count: Int)
