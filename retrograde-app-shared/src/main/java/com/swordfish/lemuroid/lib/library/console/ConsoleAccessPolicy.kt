package com.swordfish.lemuroid.lib.library.console

import java.util.UUID

/** Read-only planning contract. Not an authenticated session or an engine launch permit. */
object ConsoleAccessPolicy {
    enum class Role { MANAGER, STANDARD, JUNIOR }

    enum class Evidence { NOT_REQUIRED, VERIFIED, MISSING, UNKNOWN, UNSUPPORTED }

    enum class Readiness {
        READY,
        PROFILE_DENIED,
        ISOLATION_UNVERIFIED,
        IDENTITY_UNVERIFIED,
        IDENTITY_CONFLICT,
        STORAGE_UNVERIFIED,
        REQUIREMENTS_UNMET,
        ENTITLEMENT_UNVERIFIED,
    }

    data class Binding(
        val player: UUID,
        val cartridge: UUID,
        val engine: String,
    )

    data class Inspection(
        val requested: Binding,
        val nativeAccountPlayer: UUID?,
        val nativeAccountRequired: Boolean,
        val saveOwner: UUID?,
        val role: Role,
        val sessionAuthenticated: Boolean,
        val juniorAllowed: Boolean,
        val isolationVerified: Boolean,
        val requirements: List<Evidence>,
        val fullEditionEvidence: Evidence,
    )

    /** An adapter must supply observed evidence; caller declarations cannot authorize native writes. */
    fun assess(inspection: Inspection): Readiness {
        if (!inspection.sessionAuthenticated ||
            (inspection.role == Role.JUNIOR && !inspection.juniorAllowed)
        ) {
            return Readiness.PROFILE_DENIED
        }
        if (!inspection.isolationVerified) return Readiness.ISOLATION_UNVERIFIED
        if (inspection.nativeAccountRequired && inspection.nativeAccountPlayer == null) {
            return Readiness.IDENTITY_UNVERIFIED
        }
        if (inspection.nativeAccountPlayer != null &&
            inspection.nativeAccountPlayer != inspection.requested.player
        ) {
            return Readiness.IDENTITY_CONFLICT
        }
        if (inspection.saveOwner != inspection.requested.player) return Readiness.STORAGE_UNVERIFIED
        if (inspection.requirements.any { !satisfied(it) }) return Readiness.REQUIREMENTS_UNMET
        if (!satisfied(inspection.fullEditionEvidence)) return Readiness.ENTITLEMENT_UNVERIFIED
        return Readiness.READY
    }

    private fun satisfied(evidence: Evidence): Boolean =
        evidence == Evidence.NOT_REQUIRED || evidence == Evidence.VERIFIED
}
