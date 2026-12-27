package com.swordfish.lemuroid.app.gemrating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerActivityTest {
    private fun session(
        id: String,
        cartridge: String,
        millis: Long,
        lastPlayed: Long,
        system: String = "ps2",
    ) = PlaySession(id, cartridge, system, millis, lastPlayed)

    private fun game(
        cartridge: String,
        lastPlayedAt: Long? = null,
        isFavorite: Boolean = false,
    ) = LibraryGameView(cartridge, "Game $cartridge", "ps2", lastPlayedAt, isFavorite)

    @Test
    fun aggregatesSessionsPerCartridge() {
        val summary =
            PlayerActivity.build(
                sessions =
                    listOf(
                        session("s1", "cart-a", 60_000L, 100L),
                        session("s2", "cart-a", 30_000L, 300L),
                        session("s3", "cart-b", 10_000L, 200L),
                    ),
                library = listOf(game("cart-a"), game("cart-b")),
                achievements = emptyList(),
            )
        assertEquals(3, summary.totalSessions)
        assertEquals(100_000L, summary.totalPlayMillis)
        assertEquals(2, summary.cartridgesPlayed)
        val a = summary.perCartridge.first { it.cartridgeId == "cart-a" }
        assertEquals(2, a.sessions)
        assertEquals(90_000L, a.playMillis)
        assertEquals(300L, a.lastPlayedAt)
    }

    @Test
    fun recentlyPlayedIsNewestFirstAndLimited() {
        val sessions = (1..12).map { session("s$it", "cart-$it", 1_000L, it.toLong()) }
        val summary = PlayerActivity.build(sessions, emptyList(), emptyList(), recentLimit = 10)
        assertEquals(10, summary.recentlyPlayed.size)
        assertEquals("cart-12", summary.recentlyPlayed.first().cartridgeId)
        assertEquals("cart-3", summary.recentlyPlayed.last().cartridgeId)
    }

    @Test
    fun libraryLastPlayedIsFallbackForCartridgeWithoutReceipts() {
        val summary =
            PlayerActivity.build(
                sessions = emptyList(),
                library = listOf(game("cart-old", lastPlayedAt = 555L)),
                achievements = emptyList(),
            )
        assertEquals(1, summary.recentlyPlayed.size)
        assertEquals(555L, summary.recentlyPlayed.single().lastPlayedAt)
        assertEquals(0, summary.recentlyPlayed.single().sessions)
        assertEquals(0, summary.cartridgesPlayed)
    }

    @Test
    fun receiptsForRemovedLibraryGameKeepHistoryWithNullTitle() {
        val summary =
            PlayerActivity.build(
                sessions = listOf(session("s1", "cart-gone", 5_000L, 10L)),
                library = emptyList(),
                achievements = emptyList(),
            )
        val row = summary.perCartridge.single()
        assertEquals("cart-gone", row.cartridgeId)
        assertNull(row.title)
        assertEquals("ps2", row.systemId)
    }

    @Test
    fun favouritesComeFromLibraryFlagSortedByRecency() {
        val summary =
            PlayerActivity.build(
                sessions =
                    listOf(
                        session("s1", "cart-a", 1_000L, 100L),
                        session("s2", "cart-b", 1_000L, 900L),
                        session("s3", "cart-c", 1_000L, 500L),
                    ),
                library = listOf(game("cart-a", isFavorite = true), game("cart-b"), game("cart-c", isFavorite = true)),
                achievements = emptyList(),
            )
        assertEquals(listOf("cart-c", "cart-a"), summary.favourites.map { it.cartridgeId })
        assertTrue(summary.perCartridge.first { it.cartridgeId == "cart-c" }.isFavorite)
    }

    @Test
    fun achievementCountsReflectUnlockedViews() {
        val achievements =
            listOf(
                AchievementView("a1", "First steps", unlocked = true),
                AchievementView("a2", "Marathon", unlocked = false),
                AchievementView("a3", "Collector", unlocked = true),
            )
        val summary = PlayerActivity.build(emptyList(), emptyList(), achievements)
        assertEquals(2, summary.achievementsUnlocked)
        assertEquals(3, summary.achievementsTotal)
        assertEquals(achievements, summary.achievements)
    }

    @Test
    fun emptyInputsProduceEmptySummary() {
        val summary = PlayerActivity.build(emptyList(), emptyList(), emptyList())
        assertEquals(0, summary.totalSessions)
        assertEquals(0L, summary.totalPlayMillis)
        assertTrue(summary.recentlyPlayed.isEmpty())
        assertTrue(summary.favourites.isEmpty())
    }

    @Test fun visibleActivityKeepsHistoryAndSeparatesSortOrders() {
        val summary =
            PlayerActivity.build(
                listOf(session("1", "removed", 500, 500), session("2", "Zed", 20, 300), session("3", "Amy", 80, 100)),
                listOf(game("Amy"), game("Zed")),
                emptyList(),
            )
        val library = setOf("Amy", "Zed")
        val groups = activityGroups(summary, library, "").toMap()
        assertEquals("Zed", groups.getValue("Recently played").first().cartridgeId)
        assertEquals("Amy", groups.getValue("Most played").first().cartridgeId)
        assertEquals(listOf("Amy", "Zed"), groups.getValue("All games").map { it.cartridgeId })
        assertEquals("Zed", activityGroups(summary, library, "zeD").last().second.single().cartridgeId)
        assertTrue(activityGroups(summary, library, "absent").last().second.isEmpty())
        assertEquals(600L, summary.totalPlayMillis)
        assertEquals(3, summary.history.size)
    }
}
