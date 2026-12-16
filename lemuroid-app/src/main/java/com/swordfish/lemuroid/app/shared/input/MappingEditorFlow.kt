package com.swordfish.lemuroid.app.shared.input

/**
 * B2-04: the editor flow that drives one full mapping session over a profile.
 *
 * Begin an edit from a stored profile, capture / swap / conflict through the PREP-01
 * [MappingEditorSession], then apply (persist), discard, or reset with confirmation.
 * The session itself never writes; this flow is the only write path, and it is
 * failure-safe: the candidate library state is persisted FIRST and adopted only when
 * [persist] reports success, so a failed persist leaves the previous profile — in the
 * library and on disk — exactly as it was, with the session still open and dirty.
 */
sealed interface MappingApplyOutcome {
    data object Applied : MappingApplyOutcome

    data class ConflictUnresolved(
        val conflicts: List<MappingConflict>,
    ) : MappingApplyOutcome

    data object PersistFailed : MappingApplyOutcome

    data object NoSession : MappingApplyOutcome
}

class MappingEditorFlow(
    private val library: MappingProfileLibrary,
    private val supportedScopes: Set<MappingScope>,
    private val defaultsForScope: (MappingScope) -> List<InputAssignment>,
    private val persist: (MappingProfileLibraryState) -> Boolean,
) {
    private var session: MappingEditorSession? = null
    private var editingProfileId: String? = null

    fun editingProfile(): MappingProfile? = editingProfileId?.let { library.state.profile(it) }

    fun session(): MappingEditorSession? = session

    fun isEditing(): Boolean = session != null

    /** Begins an edit session from a stored profile. Rejected when a session is already open. */
    fun beginEdit(profileId: String): Boolean {
        if (session != null) return false
        val profile = library.state.profile(profileId) ?: return false
        if (profile.scope !in supportedScopes) return false
        session = MappingEditorSession(profile.assignments, supportedScopes, profile.scope)
        editingProfileId = profileId
        return true
    }

    /** Guided capture step 1: choose the console control to map. */
    fun beginCapture(consoleControl: String): Boolean {
        val current = session ?: return false
        current.beginCapture(consoleControl)
        return true
    }

    /** Guided capture step 2: the next physical input press is assigned to the target. */
    fun onPhysicalInput(physicalInput: String): Boolean = session?.onPhysicalInput(physicalInput) == true

    fun cancelCapture() {
        session?.cancelCapture()
    }

    fun quickSwap(
        firstControl: String,
        secondControl: String,
    ): Boolean {
        val current = session ?: return false
        current.quickSwap(firstControl, secondControl)
        return true
    }

    fun conflicts(): List<MappingConflict> = session?.conflicts().orEmpty()

    fun isDirty(): Boolean = session?.isDirty() == true

    /**
     * Applies the session: conflicts block the apply; the candidate library state is
     * persisted first, and only on success is the session committed through
     * [MappingEditorSession.save] and the candidate adopted. On persist failure
     * nothing is adopted or committed and the session stays open, still dirty.
     */
    fun apply(): MappingApplyOutcome {
        val current = session ?: return MappingApplyOutcome.NoSession
        val profileId = editingProfileId ?: return MappingApplyOutcome.NoSession
        val conflicts = current.conflicts()
        if (conflicts.isNotEmpty()) return MappingApplyOutcome.ConflictUnresolved(conflicts)
        // The session is committed only AFTER a successful persist: calling save()
        // first would move the session's own baseline to the un-persisted draft, so a
        // failed persist would silently break discard for the still-open session.
        val candidate =
            library.state.withAssignments(profileId, current.assignments())
                ?: return MappingApplyOutcome.NoSession
        val persisted =
            try {
                persist(candidate)
            } catch (error: Exception) {
                false
            }
        if (!persisted) return MappingApplyOutcome.PersistFailed
        current.save()
        library.adopt(candidate)
        session = null
        editingProfileId = null
        return MappingApplyOutcome.Applied
    }

    /** Discards the session's draft and closes the edit. The stored profile is untouched. */
    fun discard() {
        session?.discard()
        session = null
        editingProfileId = null
    }

    /**
     * Resets the session draft to the scope defaults. Only proceeds when the caller
     * confirmed ([confirmed] = true), matching the PREP-01 session contract; the reset
     * is still only a draft change until [apply].
     */
    fun resetWithConfirmation(confirmed: Boolean): Boolean {
        val current = session ?: return false
        val profile = editingProfile() ?: return false
        return current.resetToDefaults(defaultsForScope(profile.scope), confirmed)
    }
}
