package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerActivityPresentationTest {
    private val dayMs = 86_400_000L
    private val nowMs = 20_000L * dayMs + 12L * 3_600_000L

    private fun activity(
        cartridge: String,
        title: String? = "Game $cartridge",
        sessions: Int = 1,
        playMillis: Long = 60_000L,
        lastPlayedAt: Long = 0L,
        isFavorite: Boolean = false,
    ) = CartridgeActivity(cartridge, title, "ps2", sessions, playMillis, lastPlayedAt, isFavorite)

    private fun summary(
        totalSessions: Int = 0,
        perCartridge: List<CartridgeActivity> = emptyList(),
        recentlyPlayed: List<CartridgeActivity> = emptyList(),
        favourites: List<CartridgeActivity> = emptyList(),
        achievements: List<AchievementView> = emptyList(),
    ) = PlayerActivitySummary(
        totalSessions = totalSessions,
        totalPlayMillis = perCartridge.sumOf { it.playMillis },
        cartridgesPlayed = perCartridge.size,
        perCartridge = perCartridge,
        recentlyPlayed = recentlyPlayed,
        favourites = favourites,
        achievementsUnlocked = achievements.count { it.unlocked },
        achievementsTotal = achievements.size,
        achievements = achievements,
    )

    @Test
    fun playTimeUnderAnHourShowsMinutesOnly() {
        assertEquals("45 min", PlayerActivityPresentation.formatPlayTime(45L * 60_000L))
        assertEquals("59 min", PlayerActivityPresentation.formatPlayTime(59L * 60_000L))
    }

    @Test
    fun playTimeAtAnHourShowsHoursAndMinutes() {
        assertEquals("1 h 0 min", PlayerActivityPresentation.formatPlayTime(60L * 60_000L))
        assertEquals("3 h 12 min", PlayerActivityPresentation.formatPlayTime((3L * 60L + 12L) * 60_000L))
    }

    @Test
    fun zeroPlayTimeIsNotPlayedYet() {
        assertEquals("Not played yet", PlayerActivityPresentation.formatPlayTime(0L))
    }

    @Test
    fun lastPlayedUsesLocalCalendarAndFriendlyDates() {
        assertEquals("Today", PlayerActivityPresentation.formatLastPlayed(nowMs - 1_000L, nowMs))
        assertEquals("Yesterday", PlayerActivityPresentation.formatLastPlayed(nowMs - dayMs, nowMs))
        assertEquals(
            java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(19_990L * dayMs)),
            PlayerActivityPresentation.formatLastPlayed(19_990L * dayMs, nowMs),
        )
        assertEquals("Not played yet", PlayerActivityPresentation.formatLastPlayed(0L, nowMs))
    }

    @Test
    fun totalsUseSessionsAndKeepRemovedGamesWithoutFilenames() {
        val history =
            listOf(
                PlaySession("1", "gone", "wii", 4000, nowMs),
                PlaySession("2", "gone", "wii", 6000, nowMs - dayMs),
                PlaySession("3", "owned", "wii", 5000, nowMs),
            )
        val games = listOf(LibraryGameView("owned", "/games/Go_Kart.WBFS", "wii", null, false))
        val summary = PlayerActivity.build(history, games, emptyList())
        val ranked = PlayerActivityPresentation.mostPlayed(summary)
        assertEquals(listOf("Removed game", "Go Kart"), ranked.map(PlayerActivityPresentation::displayTitle))
        assertEquals(listOf(9000L, 6000L), PlayerActivityPresentation.dailyTotals(summary.history).map { it.value })
        assertEquals(2, summary.cartridgesPlayed)
        assertEquals(3, summary.totalSessions)
    }

    @Test
    fun sectionsWithNoRowsAreOmitted() {
        val played = activity("cart-a", lastPlayedAt = nowMs)
        val model =
            PlayerActivityPresentation.build(
                summary(totalSessions = 1, perCartridge = listOf(played), recentlyPlayed = listOf(played)),
                nowMs,
            )
        assertFalse(model.isEmpty)
        assertEquals(
            listOf(PlayerActivitySectionKind.RECENTLY_PLAYED, PlayerActivitySectionKind.ALL_GAMES),
            model.sections.map { it.kind },
        )
    }

    @Test
    fun removedGameRendersWithRemovedGameLabel() {
        val removed = activity("cart-gone", title = null, lastPlayedAt = nowMs)
        val model =
            PlayerActivityPresentation.build(
                summary(totalSessions = 1, perCartridge = listOf(removed), recentlyPlayed = listOf(removed)),
                nowMs,
            )
        assertEquals(
            "Removed game",
            model.sections
                .first()
                .rows
                .single()
                .title,
        )
    }

    @Test
    fun achievementsSectionShowsUnlockedCountLine() {
        val achievements =
            listOf(
                AchievementView("a1", "First steps", unlocked = true),
                AchievementView("a2", "Marathon", unlocked = false),
                AchievementView("a3", "Collector", unlocked = true),
                AchievementView("a4", "Completionist", unlocked = false),
                AchievementView("a5", "Explorer", unlocked = false),
                AchievementView("a6", "Veteran", unlocked = false),
                AchievementView("a7", "Sharpshooter", unlocked = false),
                AchievementView("a8", "Archivist", unlocked = true),
            )
        val model = PlayerActivityPresentation.build(summary(achievements = achievements), nowMs)
        val section = model.sections.single { it.kind == PlayerActivitySectionKind.ACHIEVEMENTS }
        assertEquals("3 of 8 unlocked", section.summaryLine)
        assertEquals(8, section.achievementRows.size)
        assertEquals("Unlocked", section.achievementRows.first().statusLabel)
        assertEquals("Locked", section.achievementRows[1].statusLabel)
    }

    @Test
    fun brandNewPlayerGetsSingleEmptyState() {
        val model = PlayerActivityPresentation.build(summary(), nowMs)
        assertTrue(model.isEmpty)
        assertEquals("No play activity yet — games you play will appear here", model.emptyMessage)
        assertTrue(model.sections.isEmpty())
    }

    @Test
    fun playerWithOnlyFavouritesIsNotEmpty() {
        val favourite = activity("cart-fav", sessions = 0, playMillis = 0L, lastPlayedAt = nowMs, isFavorite = true)
        val model =
            PlayerActivityPresentation.build(
                summary(perCartridge = listOf(favourite), favourites = listOf(favourite)),
                nowMs,
            )
        assertFalse(model.isEmpty)
        assertNull(model.emptyMessage)
        val favourites = model.sections.single { it.kind == PlayerActivitySectionKind.FAVOURITES }
        assertEquals("Game cart-fav", favourites.rows.single().title)
        assertEquals("Not played yet", favourites.rows.single().playTimeLabel)
    }
}
