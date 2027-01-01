package com.swordfish.lemuroid.app.shared.profile

// B2-09 Profile Manager: the pure lifecycle core over the profile patterns the
// baseline already established (PlayerProfile rows, ProfileSessionCoordinator's
// session authority, PlayerPresentationStore's per-profile data). This file owns
// no storage and no Android types: it transforms an immutable registry state and
// either returns the next state or a refusal with the reason. An invariant is
// never silently violated — every breach is a refused operation, and a refused
// operation returns the caller's state untouched, which is what makes switching
// atomic here: validation completes before any new state exists.
//
// Junior interop: a profile whose kind is JUNIOR is governed by PREP-08's
// JuniorAccessPolicy. Operations the policy covers (profile switching) are
// decided through a real JuniorAccessPolicy instance built from the injected
// config and manager-authentication provider, never through a local copy of its
// rules. The junior flag itself is cleared only on the manager-credential path:
// the caller must present a verified manager credential, which is exactly the
// policy's manager-authenticated state.

/** One managed profile. [dataRefs] are opaque references to the profile's own data (presentation, saves). */
data class ManagedProfile(
    val profileId: String,
    val displayName: String,
    val kind: ProfileKind,
    val archived: Boolean = false,
    val dataRefs: Set<String> = emptySet(),
    val createdAt: Long = 0L,
    val identityRecipe: String? = null,
)

/** The whole registry. [activeProfileId] always names a non-archived profile in [profiles]. */
data class ProfileRegistryState(
    val profiles: List<ManagedProfile> = emptyList(),
    val activeProfileId: String? = null,
) {
    fun profile(profileId: String): ManagedProfile? = profiles.firstOrNull { it.profileId == profileId }

    fun active(): ManagedProfile? = activeProfileId?.let(::profile)
}

/** Outcome of a lifecycle operation: the next state, or a refusal that changed nothing. */
sealed interface ProfileOperation {
    data class Applied(
        val state: ProfileRegistryState,
    ) : ProfileOperation

    data class Refused(
        val state: ProfileRegistryState,
        val reason: String,
    ) : ProfileOperation
}

class ProfileLifecycleManager(
    private val juniorConfig: JuniorPolicyConfig,
    private val managerAuthenticated: () -> Boolean,
) {
    private fun policyFor(profile: ManagedProfile): JuniorAccessPolicy =
        JuniorAccessPolicy(profile.kind, juniorConfig, managerAuthenticated)

    fun create(
        state: ProfileRegistryState,
        profile: ManagedProfile,
    ): ProfileOperation {
        if (profile.displayName.isBlank()) return refused(state, "Profile name must not be blank")
        if (profile.profileId.isBlank()) return refused(state, "Profile id must not be blank")
        if (state.profile(profile.profileId) != null) {
            return refused(state, "A profile with id ${profile.profileId} already exists")
        }
        if (profile.archived) return refused(state, "A new profile cannot start archived")
        val profiles = state.profiles + profile
        // The first profile becomes active so the at-least-one / always-an-active
        // invariant holds from the moment the registry is non-empty.
        val active = state.activeProfileId ?: profile.profileId
        return ProfileOperation.Applied(ProfileRegistryState(profiles, active))
    }

    fun switch(
        state: ProfileRegistryState,
        targetProfileId: String,
    ): ProfileOperation {
        val current = state.active() ?: return refused(state, "No active profile to switch from")
        val target = state.profile(targetProfileId) ?: return refused(state, "No profile with id $targetProfileId")
        if (target.archived) return refused(state, "Archived profiles cannot be made active")
        if (target.profileId == current.profileId) return ProfileOperation.Applied(state)
        // JuniorAccessPolicy covers SWITCH_PROFILE: leaving a Junior profile (to any
        // other profile) is a manager decision in the policy, so it is decided here
        // through the policy, not re-implemented.
        if (current.kind == ProfileKind.JUNIOR) {
            val decision = policyFor(current).decide(GuardedAction.SWITCH_PROFILE)
            if (!decision.allowed) return refused(state, decision.reason)
        }
        // Atomic: every check above ran against the old state; only now is the new
        // state built. A refused switch leaves the previous active profile in place.
        return ProfileOperation.Applied(state.copy(activeProfileId = target.profileId))
    }

    fun rename(
        state: ProfileRegistryState,
        profileId: String,
        newName: String,
    ): ProfileOperation {
        val target = state.profile(profileId) ?: return refused(state, "No profile with id $profileId")
        if (newName.isBlank()) return refused(state, "Profile name must not be blank")
        return ProfileOperation.Applied(
            state.copy(profiles = state.profiles.map { if (it === target) it.copy(displayName = newName) else it }),
        )
    }

    /** Cosmetic self-service has no profile ID or arbitrary recipe input. */
    internal fun chooseOwnCarty(
        state: ProfileRegistryState,
        expected: ManagedProfile,
        preset: JuniorCartPreset,
    ): ProfileOperation {
        if (expected.kind != ProfileKind.JUNIOR || expected.archived || state.active() != expected) {
            return refused(state, "Return to your Playroom and try again.")
        }
        val recipe = CartProfileIdentity(preset.identity).encode()
        return ProfileOperation.Applied(
            state.copy(
                profiles =
                    state.profiles.map {
                        if (it == expected) it.copy(identityRecipe = recipe) else it
                    },
            ),
        )
    }

    /** A one-use parent check approves only the selected preset for the current child. */
    internal fun setJuniorPreset(
        state: ProfileRegistryState,
        expected: ManagedProfile,
        preset: JuniorCartPreset,
    ): ProfileOperation {
        if (expected.kind != ProfileKind.JUNIOR || expected.archived || state.active() != expected ||
            !managerAuthenticated()
        ) {
            return refused(state, "Ask a grown-up to approve this CARTY.")
        }
        return chooseOwnCarty(state, expected, preset)
    }

    /** Identity-only updates never alter profile ID, permissions or data references. */
    internal fun setIdentity(
        state: ProfileRegistryState,
        profileId: String,
        identity: CartProfileIdentity,
    ): ProfileOperation {
        val target = state.profile(profileId) ?: return refused(state, "Profile not found")
        if (target.archived) return refused(state, "Archived profile cannot be edited")
        if (state.active()?.kind == ProfileKind.JUNIOR) return refused(state, "Manager verification required")
        val ownAppearance = state.active() == target && target.kind != ProfileKind.JUNIOR
        if (!ownAppearance && !managerAuthenticated()) return refused(state, "Manager verification required")
        return ProfileOperation.Applied(
            state.copy(
                profiles =
                    state.profiles.map {
                        if (it.profileId == profileId) it.copy(identityRecipe = identity.encode()) else it
                    },
            ),
        )
    }

    /** Removes only the registry row. Data references are opaque and never file deletion authority. */
    internal fun deleteIdentity(
        state: ProfileRegistryState,
        expected: ManagedProfile,
    ): ProfileOperation {
        val id = expected.profileId
        if (!managerAuthenticated() || state.active()?.kind == ProfileKind.JUNIOR ||
            state.active()?.archived != false
        ) {
            return refused(state, "Manager verification required.")
        }
        if (state.profiles.singleOrNull { it.profileId == id } != expected ||
            id == state.activeProfileId ||
            id == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID ||
            runCatching { java.util.UUID.fromString(id).toString() }.getOrNull() != id
        ) {
            return refused(state, "This player is protected or has changed.")
        }
        val remaining = state.profiles.filterNot { it.profileId == id }
        if (remaining.none { it.kind == ProfileKind.MANAGER && !it.archived }) {
            return refused(state, "Keep at least one active Manager.")
        }
        return ProfileOperation.Applied(state.copy(profiles = remaining))
    }

    fun archive(
        state: ProfileRegistryState,
        profileId: String,
    ): ProfileOperation {
        val target = state.profile(profileId) ?: return refused(state, "No profile with id $profileId")
        if (profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID) {
            return refused(state, "The Owner profile is protected")
        }
        if (target.archived) return refused(state, "Profile $profileId is already archived")
        if (profileId == state.activeProfileId) {
            return refused(state, "The active profile cannot be archived; switch first")
        }
        if (state.profiles.count { !it.archived } <= 1) {
            return refused(state, "At least one profile must remain unarchived")
        }
        if (target.kind == ProfileKind.MANAGER &&
            state.profiles.count { !it.archived && it.kind == ProfileKind.MANAGER } <= 1
        ) {
            return refused(state, "At least one active Manager profile must remain unarchived")
        }
        // Archive is not delete: identity and data references are retained verbatim.
        return ProfileOperation.Applied(
            state.copy(profiles = state.profiles.map { if (it === target) it.copy(archived = true) else it }),
        )
    }

    fun unarchive(
        state: ProfileRegistryState,
        profileId: String,
    ): ProfileOperation {
        val target = state.profile(profileId) ?: return refused(state, "No profile with id $profileId")
        if (!target.archived) return refused(state, "Profile $profileId is not archived")
        return ProfileOperation.Applied(
            state.copy(profiles = state.profiles.map { if (it === target) it.copy(archived = false) else it }),
        )
    }

    /**
     * Clears the junior flag (JUNIOR -> STANDARD). This is the one operation that
     * can remove Junior governance, so it runs only on the manager-credential
     * path the policy defines: the injected manager authentication must hold.
     * Setting the flag (STANDARD -> JUNIOR) needs no credential — it only ever
     * adds restriction. The sole active Manager profile can never be converted
     * to Junior so the device owner is never locked out of SafeSave or Profiles.
     */
    fun setJunior(
        state: ProfileRegistryState,
        profileId: String,
        junior: Boolean,
    ): ProfileOperation {
        val target = state.profile(profileId) ?: return refused(state, "No profile with id $profileId")
        if (junior && profileId == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID) {
            return refused(state, "The Owner profile is protected")
        }
        val isJunior = target.kind == ProfileKind.JUNIOR
        if (junior == isJunior) return ProfileOperation.Applied(state)
        if (junior &&
            target.kind == ProfileKind.MANAGER &&
            state.profiles.count { !it.archived && it.kind == ProfileKind.MANAGER } <= 1
        ) {
            return refused(
                state,
                "The Owner (Manager) profile cannot be turned into Junior. Create a separate Junior profile instead.",
            )
        }
        if (!junior && !managerAuthenticated()) {
            return refused(state, "Clearing the Junior flag requires a verified manager credential")
        }
        val kind = if (junior) ProfileKind.JUNIOR else ProfileKind.STANDARD
        return ProfileOperation.Applied(
            state.copy(profiles = state.profiles.map { if (it === target) it.copy(kind = kind) else it }),
        )
    }

    private fun refused(
        state: ProfileRegistryState,
        reason: String,
    ): ProfileOperation = ProfileOperation.Refused(state, reason)
}
