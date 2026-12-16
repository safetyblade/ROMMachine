package com.swordfish.lemuroid.app.shared.profile

/*
 * B3-05e: pure screen core for the Profile Manager screen, over the B2-09
 * [ProfileLifecycleManager]. Every invariant stays in the lifecycle manager —
 * this core only holds the current registry state, applies operations through
 * the manager, and maps [ProfileOperation] outcomes to screen text: a refusal
 * reason is surfaced verbatim, and a refused operation leaves the state the
 * screen shows exactly as it was (the manager guarantees it; the core does
 * not second-guess it).
 *
 * Junior interop: the lifecycle manager is constructed with the manager
 * authentication provider fed by [ManagerCredentialGate]. The host binds the
 * gate to the in-tree credential path — ProfileSessionCoordinator's
 * ParentCredentialVerifier, implemented by DeviceParentCredentialVerifier —
 * so clearing a Junior flag goes THROUGH that verified-credential path,
 * never around it. While no credential is verified, a Junior profile's row
 * shows the locked state and the manager refuses the clear itself.
 */

/** Host seam: has a manager credential been verified through the device credential path? */
fun interface ManagerCredentialGate {
    fun isManagerVerified(): Boolean
}

/** One profile row: identity, kind, active/archived markers and the junior lock state. */
data class ProfileRowModel(
    val profileId: String,
    val displayName: String,
    val kindLabel: String,
    val isActive: Boolean,
    val isArchived: Boolean,
    val isJunior: Boolean,
    val juniorLocked: Boolean,
)

data class ProfileManagerScreenModel(
    val rows: List<ProfileRowModel>,
    val managerVerified: Boolean,
    val lockedNote: String?,
    val lastResultText: String?,
)

class ProfileManagerScreenCore(
    juniorConfig: JuniorPolicyConfig,
    private val credentialGate: ManagerCredentialGate,
    initialState: ProfileRegistryState = ProfileRegistryState(),
) {
    private val lifecycle = ProfileLifecycleManager(juniorConfig) { credentialGate.isManagerVerified() }

    var state: ProfileRegistryState = initialState
        private set

    var lastResultText: String? = null
        private set

    fun create(profile: ManagedProfile) = apply(lifecycle.create(state, profile))

    fun switch(targetProfileId: String) = apply(lifecycle.switch(state, targetProfileId))

    fun rename(
        profileId: String,
        newName: String,
    ) = apply(lifecycle.rename(state, profileId, newName))

    fun archive(profileId: String) = apply(lifecycle.archive(state, profileId))

    fun unarchive(profileId: String) = apply(lifecycle.unarchive(state, profileId))

    fun setJunior(
        profileId: String,
        junior: Boolean,
    ) = apply(lifecycle.setJunior(state, profileId, junior))

    fun model(): ProfileManagerScreenModel {
        val verified = credentialGate.isManagerVerified()
        val rows =
            state.profiles.map { profile ->
                ProfileRowModel(
                    profileId = profile.profileId,
                    displayName = profile.displayName,
                    kindLabel = profile.kind.name,
                    isActive = profile.profileId == state.activeProfileId,
                    isArchived = profile.archived,
                    isJunior = profile.kind == ProfileKind.JUNIOR,
                    juniorLocked = profile.kind == ProfileKind.JUNIOR && !verified,
                )
            }
        return ProfileManagerScreenModel(
            rows = rows,
            managerVerified = verified,
            lockedNote =
                if (rows.any { it.juniorLocked }) {
                    "Junior profiles are locked: clearing the Junior flag requires a verified manager credential."
                } else {
                    null
                },
            lastResultText = lastResultText,
        )
    }

    private fun apply(operation: ProfileOperation) {
        when (operation) {
            is ProfileOperation.Applied -> {
                state = operation.state
                lastResultText = null
            }
            is ProfileOperation.Refused -> {
                state = operation.state
                lastResultText = operation.reason
            }
        }
    }
}
