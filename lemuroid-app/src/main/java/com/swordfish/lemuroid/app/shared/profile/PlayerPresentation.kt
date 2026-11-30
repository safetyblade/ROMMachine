package com.swordfish.lemuroid.app.shared.profile

import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
import java.util.UUID

/** Personal presentation only. Never a game, save, entitlement or launch authorization. */
internal data class PlayerPresentation(
    val playerId: String,
    val revision: Long = 0,
    val shelf: ShelfLayout = ShelfLayout(),
    val favourites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val history: Map<String, Long> = emptyMap(),
) {
    fun validate(): PlayerPresentation {
        require(isCanonicalId(playerId))
        require(revision >= 0)
        require((favourites + hidden + history.keys).all(::isCanonicalId))
        require(history.values.all { it >= 0 })
        shelf.validate()
        return this
    }

    /** Caller supplies an already authorized roster. Junior is additionally default-deny. */
    fun project(
        games: List<Game>,
        player: PlayerProfile,
        juniorAllowed: Set<String> = emptySet(),
    ): List<Game> {
        require(player.profileId == playerId && !player.archived)
        val role = PlayerProfile.Role.valueOf(player.role)
        return games
            .filter {
                it.cartridgeId !in hidden &&
                    (role != PlayerProfile.Role.JUNIOR || it.cartridgeId in juniorAllowed)
            }
            .map {
                it.copy(
                    isFavorite = it.cartridgeId in favourites,
                    lastPlayedAt = history[it.cartridgeId],
                )
            }
    }

    companion object {
        fun isCanonicalId(id: String): Boolean =
            runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

        /** Explicit read-only legacy snapshot; original data remains authoritative before cutover. */
        fun legacyOwner(
            shelf: ShelfLayout,
            games: List<Game>,
            retired: List<RetiredCartridge>,
            hidden: Set<String>,
        ): PlayerPresentation {
            val favourites = retired.filter { it.isFavorite }.map { it.cartridgeId }.toMutableSet()
            val history = retired.mapNotNull { row -> row.lastPlayedAt?.let { row.cartridgeId to it } }.toMap()
            val active = games.map { it.cartridgeId }.toSet()
            favourites.removeAll(active)
            favourites.addAll(games.filter { it.isFavorite }.map { it.cartridgeId })
            val recent = history.filterKeys { it !in active }.toMutableMap()
            games.forEach { row -> row.lastPlayedAt?.let { recent[row.cartridgeId] = it } }
            return PlayerPresentation(
                playerId = PlayerProfile.LEGACY_OWNER_ID,
                shelf = shelf,
                favourites = favourites,
                hidden = hidden.toSet(),
                history = recent,
            ).validate()
        }
    }
}
