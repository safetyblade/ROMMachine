package com.swordfish.lemuroid.app.shared.profile

/*
 * B3-05f: pure screen core for the JUNIOR Playroom screen, over the B2-11
 * [JuniorPlayroom] surface. The surface decides everything (availability,
 * the policy-approved shelf, manager affordances, the session-limit info);
 * this core only resolves cartridge ids to titles through the injected
 * [PlayroomTitleLookup] seam and turns the surface into renderable rows.
 *
 * HARD HOLD (owner policy): session-limit enforcement stays OFF. When the
 * surface carries a session limit, the screen shows it as information with
 * the explicit "play is not stopped" copy — there is no countdown, no timer
 * and no blocking state anywhere in this model.
 *
 * Activity arrives as B2-07-shaped inputs (per-cartridge sessions, play time,
 * last played, favourite) and is mapped to [PlayroomActivityRecord] here, at
 * the screen boundary, exactly as B2-11's service boundary anticipated.
 */

/** Host seam resolving a cartridge id to its display title. */
fun interface PlayroomTitleLookup {
    fun titleFor(cartridgeId: String): String?
}

/** B2-07-shaped per-cartridge activity input (Player Activity's CartridgeActivity shape). */
data class PlayroomActivityInput(
    val cartridgeId: String,
    val sessions: Int,
    val playMillis: Long,
    val lastPlayedAt: Long?,
    val isFavorite: Boolean,
) {
    fun toRecord(): PlayroomActivityRecord =
        PlayroomActivityRecord(
            cartridgeId = cartridgeId,
            sessions = sessions,
            playMillis = playMillis,
            lastPlayedAt = lastPlayedAt,
            isFavorite = isFavorite,
        )
}

/** One playroom row: a cartridge id plus its resolved title (id shown when no title is known). */
data class PlayroomItemModel(
    val cartridgeId: String,
    val title: String,
)

data class JuniorPlayroomScreenModel(
    val available: Boolean,
    val unavailableText: String?,
    val shelf: List<PlayroomItemModel>,
    val recentlyPlayed: List<PlayroomItemModel>,
    val favourites: List<PlayroomItemModel>,
    val showManagerAffordances: Boolean,
    val sessionLimitText: String?,
    val firstUseNote: String?,
)

class JuniorPlayroomScreenCore(
    private val playroom: JuniorPlayroom,
    private val titles: PlayroomTitleLookup,
) {
    private var firstUseNoteDismissed = false

    fun dismissFirstUseNote() {
        firstUseNoteDismissed = true
    }

    fun model(
        profileKind: ProfileKind,
        candidateCartridgeIds: List<String>,
        activity: List<PlayroomActivityInput>,
        recentLimit: Int = JuniorPlayroom.DEFAULT_RECENT_LIMIT,
    ): JuniorPlayroomScreenModel {
        val surface =
            playroom.surface(
                profileKind = profileKind,
                candidateCartridgeIds = candidateCartridgeIds,
                activity = activity.map { it.toRecord() },
                recentLimit = recentLimit,
            )
        if (!surface.available) {
            return JuniorPlayroomScreenModel(
                available = false,
                unavailableText = surface.reason,
                shelf = emptyList(),
                recentlyPlayed = emptyList(),
                favourites = emptyList(),
                showManagerAffordances = false,
                sessionLimitText = null,
                firstUseNote = null,
            )
        }
        return JuniorPlayroomScreenModel(
            available = true,
            unavailableText = null,
            shelf = surface.shelf.map(::item),
            recentlyPlayed = surface.recentlyPlayed.map { item(it.cartridgeId) },
            favourites = surface.favourites.map { item(it.cartridgeId) },
            showManagerAffordances = surface.managerAffordancesVisible,
            sessionLimitText =
                surface.sessionLimitMinutesInfo?.let { minutes ->
                    "Session limit: $minutes minutes — for information only. " +
                        "Play is not stopped when it is reached."
                },
            firstUseNote =
                if (firstUseNoteDismissed) {
                    null
                } else {
                    "This Playroom shows only the games a manager has approved for this profile."
                },
        )
    }

    private fun item(cartridgeId: String): PlayroomItemModel =
        PlayroomItemModel(cartridgeId = cartridgeId, title = titles.titleFor(cartridgeId) ?: cartridgeId)
}
