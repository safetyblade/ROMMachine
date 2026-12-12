package com.swordfish.lemuroid.app.shared.profile

/**
 * PREP-08 foundation: CARTDECK JUNIOR access policy, enforced at the action/data layer.
 * Hiding UI is never the enforcement mechanism — every guarded action asks this policy.
 * Policy *values* (age bands, default limits) are Elliot's decisions; this engine only
 * evaluates the configuration it is given and defaults to deny for Junior content access.
 */

enum class ProfileKind { MANAGER, STANDARD, JUNIOR }

enum class GuardedAction {
    PLAY_CONTENT,
    OPEN_SETTINGS,
    DELETE_CONTENT,
    IMPORT_CONTENT,
    PURCHASE,
    SWITCH_PROFILE,
    EDIT_LIBRARY_APPROVALS,
}

data class PolicyDecision(
    val allowed: Boolean,
    val reason: String,
)

data class JuniorPolicyConfig(
    val approvedContentIds: Set<String>,
    val sessionLimitMinutes: Int?,
    /**
     * HARD HOLD (owner policy, 5 Dec): playtime/session-limit enforcement is NOT
     * approved. It stays disabled by default; only an explicit owner policy approval
     * may set this to true. All other restrictions in this policy are unaffected.
     */
    val sessionLimitEnforcementEnabled: Boolean = false,
)

class JuniorAccessPolicy(
    private val profileKind: ProfileKind,
    private val config: JuniorPolicyConfig,
    private val managerAuthenticated: () -> Boolean,
) {
    fun decide(
        action: GuardedAction,
        contentId: String? = null,
    ): PolicyDecision {
        if (profileKind != ProfileKind.JUNIOR) return PolicyDecision(true, "Not a Junior profile")
        return when (action) {
            GuardedAction.PLAY_CONTENT -> decidePlay(contentId)
            GuardedAction.EDIT_LIBRARY_APPROVALS -> managerDecision("Library approvals are manager-only")
            GuardedAction.OPEN_SETTINGS -> managerDecision("Settings are manager-only for Junior profiles")
            GuardedAction.SWITCH_PROFILE -> managerDecision("Profile switching requires a manager")
            GuardedAction.DELETE_CONTENT -> PolicyDecision(false, "Junior profiles cannot delete content")
            GuardedAction.IMPORT_CONTENT -> PolicyDecision(false, "Junior profiles cannot import content")
            GuardedAction.PURCHASE -> PolicyDecision(false, "Junior profiles cannot purchase")
        }
    }

    /** Discovery/Shelf visibility uses the same default-deny rule as playback. */
    fun isContentVisible(contentId: String): Boolean = decidePlay(contentId).allowed

    fun visibleContent(contentIds: Collection<String>): List<String> = contentIds.filter(::isContentVisible)

    /**
     * Session limit evaluation. HARD HOLD: while [JuniorPolicyConfig.sessionLimitEnforcementEnabled]
     * is false (the default), no limit is enforced regardless of the configured value.
     * A null limit means the manager configured no limit.
     */
    fun sessionAllowed(elapsedMinutes: Int): PolicyDecision {
        if (!config.sessionLimitEnforcementEnabled) {
            return PolicyDecision(true, "Session limit enforcement is on owner-policy hold")
        }
        val limit = config.sessionLimitMinutes ?: return PolicyDecision(true, "No session limit configured")
        return if (elapsedMinutes < limit) {
            PolicyDecision(true, "Within session limit")
        } else {
            PolicyDecision(false, "Session limit of $limit minutes reached")
        }
    }

    private fun decidePlay(contentId: String?): PolicyDecision =
        when {
            contentId == null -> PolicyDecision(false, "No content specified")
            contentId in config.approvedContentIds -> PolicyDecision(true, "Manager-approved content")
            else -> PolicyDecision(false, "Content is not manager-approved (default deny)")
        }

    private fun managerDecision(reason: String): PolicyDecision =
        if (managerAuthenticated()) PolicyDecision(true, "Manager authenticated") else PolicyDecision(false, reason)
}
