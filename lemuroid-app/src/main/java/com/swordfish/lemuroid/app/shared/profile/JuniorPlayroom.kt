package com.swordfish.lemuroid.app.shared.profile

// B2-11 JUNIOR Playroom: the playroom surface LOGIC over PREP-08's
// JuniorAccessPolicy. This file owns no UI and no local approval list: every
// visibility decision is evaluated through a real JuniorAccessPolicy instance,
// so the playroom can never drift from the policy the rest of the app enforces.
//
// Activity input: B2-07's Player Activity summary lives on a sibling branch that
// is not in this tree, so activity arrives as input records keyed by cartridgeId
// mirroring that summary's per-cartridge shape (sessions, play time, last
// played, favourite). The projection below is a pure filter over those records;
// when B2-07 lands in this tree the service boundary maps its summary into
// these records without changing the projection.
//
// HARD HOLD (owner policy, non-negotiable): session-limit / playtime
// ENFORCEMENT stays disabled. JuniorPolicyConfig.sessionLimitEnforcementEnabled
// stays false, this layer never calls sessionAllowed to gate anything, and no
// timer or limit check here can deny play. A configured limit value is surfaced
// as information only, exactly as the foundation exposes it.

/** Per-cartridge activity input, mirroring B2-07's Player Activity per-cartridge summary shape. */
data class PlayroomActivityRecord(
    val cartridgeId: String,
    val sessions: Int,
    val playMillis: Long,
    val lastPlayedAt: Long?,
    val isFavorite: Boolean,
)

/**
 * The playroom surface model. For a non-Junior profile [available] is false and
 * every list is empty: the surface simply does not exist for that profile. For a
 * Junior profile, [shelf] holds only policy-approved cartridge ids, and
 * [managerAffordancesVisible] is true only when the policy itself allows the
 * manager-gated actions (a verified manager credential) — in the locked state
 * the model carries the curated shelf and nothing else.
 */
data class PlayroomSurface(
    val available: Boolean,
    val reason: String,
    val shelf: List<String>,
    val recentlyPlayed: List<PlayroomActivityRecord>,
    val favourites: List<PlayroomActivityRecord>,
    val managerAffordancesVisible: Boolean,
    /** Information only — never enforced by this layer (see the hard hold above). */
    val sessionLimitMinutesInfo: Int?,
)

class JuniorPlayroom(
    private val config: JuniorPolicyConfig,
    private val managerAuthenticated: () -> Boolean,
) {
    fun surface(
        profileKind: ProfileKind,
        candidateCartridgeIds: List<String>,
        activity: List<PlayroomActivityRecord>,
        recentLimit: Int = DEFAULT_RECENT_LIMIT,
    ): PlayroomSurface {
        if (profileKind != ProfileKind.JUNIOR) {
            return PlayroomSurface(
                available = false,
                reason = "The Playroom is a Junior-profile surface",
                shelf = emptyList(),
                recentlyPlayed = emptyList(),
                favourites = emptyList(),
                managerAffordancesVisible = false,
                sessionLimitMinutesInfo = null,
            )
        }
        val policy = JuniorAccessPolicy(ProfileKind.JUNIOR, config, managerAuthenticated)
        // Curation is the policy's own visibility rule (default deny), evaluated
        // here — never a copied allowlist.
        val shelf = policy.visibleContent(candidateCartridgeIds).distinct()
        val approved = shelf.toSet()
        val visibleActivity = activity.filter { it.cartridgeId in approved }
        val recentlyPlayed =
            visibleActivity
                .filter { it.lastPlayedAt != null }
                .sortedByDescending { it.lastPlayedAt }
                .take(recentLimit)
        val favourites =
            visibleActivity
                .filter { it.isFavorite }
                .sortedByDescending { it.lastPlayedAt ?: Long.MIN_VALUE }
        return PlayroomSurface(
            available = true,
            reason = "Curated shelf for this Junior profile",
            shelf = shelf,
            recentlyPlayed = recentlyPlayed,
            favourites = favourites,
            // Settings/manager affordances exist in the model only when the
            // policy's own manager-credential decision allows them.
            managerAffordancesVisible = policy.decide(GuardedAction.OPEN_SETTINGS).allowed,
            sessionLimitMinutesInfo = config.sessionLimitMinutes,
        )
    }

    companion object {
        const val DEFAULT_RECENT_LIMIT = 10
    }
}
