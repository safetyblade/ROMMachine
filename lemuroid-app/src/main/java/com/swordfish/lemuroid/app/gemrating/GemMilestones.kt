package com.swordfish.lemuroid.app.gemrating

import java.time.Instant
import java.time.ZoneId

/** Stable IDs; a qualifying session requires one minute of measured active intervals. */
internal object GemMilestones {
    const val QUALIFYING_MS = 60_000L

    enum class Tier { BRONZE, SILVER, GOLD, AMETHYST }

    data class Progress(
        val id: String,
        val title: String,
        val description: String,
        val value: Long,
        val target: Long,
        val tier: Tier = Tier.BRONZE,
        val category: String = "Library",
        val available: Boolean = true,
        val system: String? = null,
    ) {
        val unlocked: Boolean get() = available && value >= target
    }

    data class Evidence(
        val games: Int,
        val sessions: Int,
        val systems: Int,
        val millis: Long,
        val gameSessions: Int = 0,
        val gameMillis: Long = 0,
        val weekends: Int = 0,
        val consoleGames: Int = 0,
        val ratings: Int = 0,
        val completed: Int = 0,
        val recommendationPlayed: Boolean? = null,
        val wildcardRated: Boolean? = null,
        val genres: Int? = null,
        val consoles: Map<String, Console> = emptyMap(),
    )

    data class Console(val sessions: Int, val games: Int, val millis: Long)

    fun evaluate(
        games: Int,
        sessions: Int,
        systems: Int,
        millis: Long,
    ): List<Progress> = evaluate(Evidence(games, sessions, systems, millis))

    fun fromReceipts(
        receipts: List<GemActivityStats.Receipt>,
        ratings: Int,
        completed: Int,
        consoleIds: Set<String>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Evidence {
        val qualified = receipts.filter { it.millis >= QUALIFYING_MS }
        val byGame = qualified.groupBy { it.cartridge }
        val byConsole = qualified.groupBy { it.system }
        val weekends =
            qualified.mapNotNull {
                val date = Instant.ofEpochMilli(it.lastPlayed).atZone(zone).toLocalDate()
                when (date.dayOfWeek) {
                    java.time.DayOfWeek.SATURDAY -> date
                    java.time.DayOfWeek.SUNDAY -> date.minusDays(1)
                    else -> null
                }
            }.distinct().size
        return Evidence(
            games = byGame.size,
            sessions = qualified.size,
            systems = byConsole.size,
            millis = receipts.sumOf { it.millis },
            gameSessions = byGame.values.maxOfOrNull { it.size } ?: 0,
            gameMillis = receipts.groupBy { it.cartridge }.values.maxOfOrNull { it.sumOf { row -> row.millis } } ?: 0L,
            weekends = weekends,
            consoleGames = byConsole.values.maxOfOrNull { rows -> rows.map { it.cartridge }.distinct().size } ?: 0,
            ratings = ratings,
            completed = completed,
            consoles =
                (consoleIds + byConsole.keys).associateWith { id ->
                    val rows = byConsole[id].orEmpty()
                    Console(
                        rows.size,
                        rows.map { it.cartridge }.distinct().size,
                        receipts.filter { it.system == id }.sumOf { it.millis },
                    )
                },
        )
    }

    fun evaluate(e: Evidence): List<Progress> =
        buildList {
            fun addMilestone(
                id: String,
                title: String,
                description: String,
                value: Long,
                target: Long,
                tier: Tier,
                category: String,
                available: Boolean = true,
                system: String? = null,
            ) {
                add(Progress(id, title, description, value, target, tier, category, available, system))
            }

            fun hours(
                id: String,
                title: String,
                target: Long,
                tier: Tier,
            ) = addMilestone(
                id,
                title,
                "Record $target hours of active gameplay",
                e.millis / 60_000,
                target * 60,
                tier,
                "Playtime",
            )

            hours("first_hour", "One More Game", 1, Tier.BRONZE)
            hours("hours_5", "Time Well Spent", 5, Tier.BRONZE)
            hours("hours_10", "Getting Comfortable", 10, Tier.SILVER)
            hours("hours_25", "Dedicated Player", 25, Tier.SILVER)
            hours("hours_50", "Retro Regular", 50, Tier.GOLD)
            hours("hours_100", "Time Traveller", 100, Tier.GOLD)
            hours("hours_500", "Living Legend", 500, Tier.AMETHYST)

            fun sessions(
                id: String,
                title: String,
                count: Long,
                tier: Tier,
            ) = addMilestone(
                id,
                title,
                "Record $count qualifying gameplay sessions",
                e.sessions.toLong(),
                count,
                tier,
                "Gameplay",
            )

            sessions("first_session", "First Steps", 1, Tier.BRONZE)
            sessions("ten_sessions", "Back for More", 10, Tier.BRONZE)
            sessions("sessions_50", "In the Groove", 50, Tier.SILVER)
            sessions("sessions_100", "Muscle Memory", 100, Tier.GOLD)
            addMilestone(
                "same_game_10",
                "Never Gets Old",
                "10 qualifying sessions in one cartridge",
                e.gameSessions.toLong(),
                10,
                Tier.SILVER,
                "Gameplay",
            )
            addMilestone(
                "same_game_hours_10",
                "Old Favourite",
                "Record 10 hours in one cartridge",
                e.gameMillis / 60_000,
                600,
                Tier.SILVER,
                "Gameplay",
            )
            addMilestone(
                "weekends_10",
                "Weekend Warrior",
                "Record qualifying play on 10 different weekends",
                e.weekends.toLong(),
                10,
                Tier.GOLD,
                "Gameplay",
            )

            fun games(
                id: String,
                title: String,
                count: Long,
                tier: Tier,
            ) = addMilestone(id, title, "Play $count different cartridges", e.games.toLong(), count, tier, "Collection")

            games("five_games", "Collector in Motion", 5, Tier.BRONZE)
            games("games_10", "The Explorer", 10, Tier.BRONZE)
            games("games_25", "Hidden Treasure", 25, Tier.SILVER)
            games("games_50", "Cartridge Connoisseur", 50, Tier.SILVER)
            games("games_100", "The Archivist", 100, Tier.GOLD)
            games("games_250", "Living Library", 250, Tier.AMETHYST)

            fun systems(
                id: String,
                title: String,
                count: Long,
                tier: Tier,
            ) = addMilestone(
                id,
                title,
                "Play on $count systems",
                e.systems.toLong(),
                count,
                tier,
                "Console exploration",
            )

            systems("three_systems", "Across Generations", 3, Tier.BRONZE)
            systems("systems_5", "Multiplatform", 5, Tier.SILVER)
            systems("systems_10", "Console Collector", 10, Tier.GOLD)
            systems("systems_15", "Hardware Historian", 15, Tier.GOLD)
            systems("systems_20", "Universal Player", 20, Tier.AMETHYST)
            addMilestone(
                "console_games_25",
                "Console Loyalist",
                "Play 25 cartridges on one system",
                e.consoleGames.toLong(),
                25,
                Tier.GOLD,
                "Console exploration",
            )

            fun ratings(
                id: String,
                title: String,
                count: Long,
                tier: Tier,
            ) = addMilestone(
                id,
                title,
                "Personally rate $count games",
                e.ratings.toLong(),
                count,
                tier,
                "GEM discovery",
            )

            ratings("rating_1", "First Impression", 1, Tier.BRONZE)
            ratings("ratings_10", "The Critic", 10, Tier.BRONZE)
            ratings("ratings_50", "Refined Taste", 50, Tier.SILVER)
            ratings("ratings_100", "Gemologist", 100, Tier.GOLD)
            addMilestone(
                "recommendation_play",
                "Beyond the Shelf",
                "Play a GemFinder recommendation",
                if (e.recommendationPlayed == true) 1 else 0,
                1,
                Tier.BRONZE,
                "GEM discovery",
                e.recommendationPlayed != null,
            )
            addMilestone(
                "wildcard_favourite",
                "Unexpected Favourite",
                "Rate a played wildcard recommendation 8/10 or higher",
                if (e.wildcardRated == true) 1 else 0,
                1,
                Tier.SILVER,
                "GEM discovery",
                e.wildcardRated != null,
            )
            addMilestone(
                "genres_5",
                "Eclectic",
                "Play across 5 verified genres",
                (e.genres ?: 0).toLong(),
                5,
                Tier.SILVER,
                "GEM discovery",
                e.genres != null,
            )
            addMilestone(
                "genres_10",
                "Genre Traveller",
                "Play across 10 verified genres",
                (e.genres ?: 0).toLong(),
                10,
                Tier.GOLD,
                "GEM discovery",
                e.genres != null,
            )

            fun completion(
                id: String,
                title: String,
                count: Long,
                tier: Tier,
            ) = addMilestone(
                id,
                title,
                "Mark $count played cartridges complete (self-reported)",
                e.completed.toLong(),
                count,
                tier,
                "Game completion",
            )

            completion("complete_1", "The Finish Line", 1, Tier.BRONZE)
            completion("complete_10", "Completionist", 10, Tier.SILVER)
            completion("complete_25", "End Credits", 25, Tier.GOLD)
            completion("complete_50", "No Unfinished Business", 50, Tier.GOLD)
            completion("complete_100", "Master of the Collection", 100, Tier.AMETHYST)

            e.consoles.toSortedMap().forEach { (system, console) ->
                fun consoleMilestone(
                    suffix: String,
                    title: String,
                    description: String,
                    value: Long,
                    target: Long,
                    tier: Tier,
                ) = addMilestone(
                    "console.$system.$suffix",
                    title,
                    description,
                    value,
                    target,
                    tier,
                    "Console mastery",
                    system = system,
                )

                consoleMilestone(
                    "debut",
                    "First Contact",
                    "Record a qualifying session on this console",
                    console.sessions.toLong(),
                    1,
                    Tier.BRONZE,
                )
                consoleMilestone(
                    "games5",
                    "Console Explorer",
                    "Play 5 different cartridges on this console",
                    console.games.toLong(),
                    5,
                    Tier.BRONZE,
                )
                consoleMilestone(
                    "hours10",
                    "Home Ground",
                    "Record 10 hours on this console",
                    console.millis / 60_000,
                    600,
                    Tier.SILVER,
                )
                consoleMilestone(
                    "games25",
                    "Console Specialist",
                    "Play 25 cartridges on this console",
                    console.games.toLong(),
                    25,
                    Tier.GOLD,
                )
                consoleMilestone(
                    "hours50",
                    "Console Master",
                    "Record 50 hours on this console",
                    console.millis / 60_000,
                    3000,
                    Tier.AMETHYST,
                )
            }
        }
}
