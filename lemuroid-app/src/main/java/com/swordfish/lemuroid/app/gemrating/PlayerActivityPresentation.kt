package com.swordfish.lemuroid.app.gemrating

// B3-02 Player Activity screen: pure presentation core over the B2-07 summary.
// No Android or Compose imports, so the formatting, bucketing, section building
// and empty-state decisions harness cleanly on a plain JVM. This layer is
// display-only: it never calls GemAchievementLedger or GemMilestones write
// paths, and it never reconciles anything — the summary it renders is the
// read-only one PlayerActivityService.load produced.

/** Which section of the Player Activity screen a model belongs to. */
enum class PlayerActivitySectionKind {
    RECENTLY_PLAYED,
    FAVOURITES,
    ALL_GAMES,
    ACHIEVEMENTS,
}

/** One cartridge row, fully formatted for display. */
data class PlayerActivityRow(
    val cartridgeId: String,
    val title: String,
    val systemId: String,
    val sessionsLabel: String,
    val playTimeLabel: String,
    val lastPlayedLabel: String,
    val isFavorite: Boolean,
)

/** One achievement row, fully formatted for display. */
data class PlayerActivityAchievementRow(
    val id: String,
    val title: String,
    val unlocked: Boolean,
    val statusLabel: String,
)

/**
 * One screen section. Sections with no rows are never built, so a section in
 * this list always has something truthful to show. [summaryLine] is used by
 * the achievements section for its unlocked count line.
 */
data class PlayerActivitySection(
    val kind: PlayerActivitySectionKind,
    val heading: String,
    val summaryLine: String?,
    val rows: List<PlayerActivityRow>,
    val achievementRows: List<PlayerActivityAchievementRow>,
)

/**
 * The whole screen model. When [isEmpty] is true the player is brand-new and
 * the screen shows only [emptyMessage]; [sections] is empty in that case.
 */
data class PlayerActivityScreenModel(
    val isEmpty: Boolean,
    val emptyMessage: String?,
    val sessionsLabel: String,
    val totalPlayTimeLabel: String,
    val sections: List<PlayerActivitySection>,
)

object PlayerActivityPresentation {
    const val EMPTY_MESSAGE = "No play activity yet — games you play will appear here"
    const val REMOVED_GAME_TITLE = "Removed game"
    const val NOT_PLAYED_YET = "Not played yet"

    private const val MILLIS_PER_MINUTE = 60_000L

    private const val MINUTES_PER_HOUR = 60L

    /**
     * Formats a play duration. Zero (or negative) means no duration was
     * recorded, which is reported truthfully as [NOT_PLAYED_YET] rather than
     * as "0 min". Under an hour only minutes are shown; at an hour or more
     * both hours and the remaining minutes are shown.
     */
    fun formatPlayTime(playMillis: Long): String {
        if (playMillis <= 0L) return NOT_PLAYED_YET
        val totalMinutes = playMillis / MILLIS_PER_MINUTE
        if (totalMinutes == 0L) return "Less than 1 min"
        if (totalMinutes < MINUTES_PER_HOUR) return "$totalMinutes min"
        val hours = totalMinutes / MINUTES_PER_HOUR
        val minutes = totalMinutes % MINUTES_PER_HOUR
        return "$hours h $minutes min"
    }

    /** "1 session" / "N sessions" — a count of zero reads as no sessions yet. */
    fun formatSessions(sessions: Int): String =
        when {
            sessions <= 0 -> "No sessions yet"
            sessions == 1 -> "1 session"
            else -> "$sessions sessions"
        }

    /** A cartridge removed from the library keeps its history under a plain label. */
    fun displayTitle(activity: CartridgeActivity): String {
        val name = activity.title?.substringAfterLast('/')?.substringAfterLast('\\') ?: return REMOVED_GAME_TITLE
        return name.replace(
            Regex(
                """(?i)\.(iso|cso|chd|bin|cue|zip|7z|rom|nes|sfc|smc|gba?|gbc|n64|z64|nds|3ds|rvz|wbfs|""" +
                    """ciso|gcm|pbp|xci|nsp|vpk|md|gen|gdi|cdi|m3u|wua|wux|wud|xex|pkg)$""",
            ),
            "",
        ).replace('_', ' ').trim().ifEmpty { "Untitled game" }
    }

    private fun localDay(ms: Long) =
        java.util.Calendar.getInstance().apply {
            timeInMillis = ms
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }

    fun formatLastPlayed(
        lastPlayedAt: Long,
        nowMs: Long,
    ): String {
        if (lastPlayedAt <= 0L) return NOT_PLAYED_YET
        val today = localDay(nowMs)
        if (lastPlayedAt >= today.timeInMillis) return "Today"
        today.add(java.util.Calendar.DAY_OF_MONTH, -1)
        if (lastPlayedAt >= today.timeInMillis) return "Yesterday"
        return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(lastPlayedAt))
    }

    fun dailyTotals(history: List<PlaySession>) =
        history.filter { it.lastPlayedAt > 0 && it.playMillis > 0 }
            .groupBy { localDay(it.lastPlayedAt).timeInMillis }
            .mapValues { entry -> entry.value.sumOf { it.playMillis } }
            .toSortedMap(reverseOrder()).entries.take(7)

    fun mostPlayed(summary: PlayerActivitySummary) =
        summary.perCartridge.filter { it.playMillis > 0 }.sortedByDescending { it.playMillis }.take(5)

    /** The achievements count line, e.g. "3 of 8 unlocked". */
    fun achievementsSummaryLine(summary: PlayerActivitySummary): String =
        "${summary.achievementsUnlocked} of ${summary.achievementsTotal} unlocked"

    /**
     * Builds the screen model from a loaded [summary]. Recently Played,
     * Favourites and All Games come from the summary's own lists; Achievements
     * appears only when the summary carries achievements. Sections with no
     * rows are omitted, not shown empty. When nothing can be shown at all the
     * player is brand-new (no sessions and no achievements) and the model is
     * the single empty state.
     */
    fun build(
        summary: PlayerActivitySummary,
        nowMs: Long,
    ): PlayerActivityScreenModel {
        val sections = mutableListOf<PlayerActivitySection>()
        if (summary.recentlyPlayed.isNotEmpty()) {
            sections +=
                PlayerActivitySection(
                    kind = PlayerActivitySectionKind.RECENTLY_PLAYED,
                    heading = "Recently Played",
                    summaryLine = null,
                    rows = summary.recentlyPlayed.map { row(it, nowMs) },
                    achievementRows = emptyList(),
                )
        }
        if (summary.favourites.isNotEmpty()) {
            sections +=
                PlayerActivitySection(
                    kind = PlayerActivitySectionKind.FAVOURITES,
                    heading = "Favourites",
                    summaryLine = null,
                    rows = summary.favourites.map { row(it, nowMs) },
                    achievementRows = emptyList(),
                )
        }
        if (summary.perCartridge.isNotEmpty()) {
            sections +=
                PlayerActivitySection(
                    kind = PlayerActivitySectionKind.ALL_GAMES,
                    heading = "All Games",
                    summaryLine = null,
                    rows = summary.perCartridge.map { row(it, nowMs) },
                    achievementRows = emptyList(),
                )
        }
        if (summary.achievements.isNotEmpty()) {
            sections +=
                PlayerActivitySection(
                    kind = PlayerActivitySectionKind.ACHIEVEMENTS,
                    heading = "Achievements",
                    summaryLine = achievementsSummaryLine(summary),
                    rows = emptyList(),
                    achievementRows =
                        summary.achievements.map { achievement ->
                            PlayerActivityAchievementRow(
                                id = achievement.id,
                                title = achievement.title,
                                unlocked = achievement.unlocked,
                                statusLabel = if (achievement.unlocked) "Unlocked" else "Locked",
                            )
                        },
                )
        }
        val isEmpty = sections.isEmpty()
        return PlayerActivityScreenModel(
            isEmpty = isEmpty,
            emptyMessage = if (isEmpty) EMPTY_MESSAGE else null,
            sessionsLabel = formatSessions(summary.totalSessions),
            totalPlayTimeLabel = formatPlayTime(summary.totalPlayMillis),
            sections = sections,
        )
    }

    private fun row(
        activity: CartridgeActivity,
        nowMs: Long,
    ): PlayerActivityRow =
        PlayerActivityRow(
            cartridgeId = activity.cartridgeId,
            title = displayTitle(activity),
            systemId = activity.systemId,
            sessionsLabel = formatSessions(activity.sessions),
            playTimeLabel = formatPlayTime(activity.playMillis),
            lastPlayedLabel = formatLastPlayed(activity.lastPlayedAt, nowMs),
            isFavorite = activity.isFavorite,
        )
}
