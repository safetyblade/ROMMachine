package com.swordfish.lemuroid.app.shared.input

/*
 * B3-05a: pure presentation core for the controller-mapping editor screen.
 *
 * This core is the body [MappingProfilePanel] was missing: it turns the B2-04
 * [MappingEditorFlow] session (draft assignments, capture target, conflicts,
 * dirty flag) and the [MappingProfileLibrary] collection rules into plain
 * rows and text the Compose renderer draws verbatim. It owns no new rules:
 * capture, swap and conflict detection stay in the PREP-01 session, apply
 * stays in the flow, and create / rename / duplicate / delete stay in the
 * library — a rejection reason from any of them is surfaced exactly as given,
 * never paraphrased and never silently resolved.
 */

/** One profile in the library list, with its active marker. */
data class MappingLibraryRow(
    val profileId: String,
    val name: String,
    val isActive: Boolean,
)

/** One console-control assignment row in the open editor. */
data class MappingEditorRow(
    val consoleControl: String,
    val physicalInput: String,
    val isCaptureTarget: Boolean,
    val isSwapSelected: Boolean,
)

/** Everything the editor screen renders, derived in one place. */
data class ControllerMappingEditorModel(
    val libraryRows: List<MappingLibraryRow>,
    val editingProfileName: String?,
    val rows: List<MappingEditorRow>,
    val capturePrompt: String?,
    val conflictTexts: List<String>,
    val swapHint: String?,
    val dirty: Boolean,
    val canApply: Boolean,
    val libraryError: String?,
)

/**
 * Screen state over the B2-04 library + flow pair. The host owns persistence
 * (the flow's persist callback) and navigation; this core owns only what the
 * screen shows and the swap selection the screen carries between taps.
 */
class ControllerMappingScreenCore(
    private val library: MappingProfileLibrary,
    private val flow: MappingEditorFlow,
) {
    var libraryError: String? = null
        private set

    private var swapSelection: String? = null

    fun model(): ControllerMappingEditorModel {
        val session = flow.session()
        val editing = flow.editingProfile()
        val captureTarget = session?.captureTarget()
        val conflicts = flow.conflicts()
        return ControllerMappingEditorModel(
            libraryRows =
                library.state.profiles.map { profile ->
                    MappingLibraryRow(
                        profileId = profile.id,
                        name = profile.name,
                        isActive = profile.id == library.state.activeProfileId,
                    )
                },
            editingProfileName = editing?.name,
            rows =
                session?.assignments().orEmpty().map { assignment ->
                    MappingEditorRow(
                        consoleControl = assignment.consoleControl,
                        physicalInput = assignment.physicalInput,
                        isCaptureTarget = assignment.consoleControl == captureTarget,
                        isSwapSelected = assignment.consoleControl == swapSelection,
                    )
                },
            capturePrompt = captureTarget?.let { "Press a button for $it" },
            conflictTexts =
                conflicts.map { conflict ->
                    "${conflict.physicalInput} is assigned to more than one control: " +
                        conflict.consoleControls.joinToString(", ")
                },
            swapHint =
                swapSelection?.let { "Tap another control to swap it with $it" },
            dirty = flow.isDirty(),
            canApply = session != null && conflicts.isEmpty(),
            libraryError = libraryError,
        )
    }

    fun createProfile(
        name: String,
        scope: MappingScope,
    ) {
        libraryError = outcomeError(library.create(name, scope))
    }

    fun renameProfile(
        profileId: String,
        newName: String,
    ) {
        libraryError = outcomeError(library.rename(profileId, newName))
    }

    fun duplicateProfile(profileId: String) {
        libraryError = outcomeError(library.duplicate(profileId))
    }

    fun deleteProfile(profileId: String) {
        libraryError = outcomeError(library.delete(profileId))
    }

    fun beginCapture(consoleControl: String): Boolean = flow.beginCapture(consoleControl)

    fun cancelCapture() = flow.cancelCapture()

    /** First tap selects the swap source; the second tap performs the flow's quick swap. */
    fun tapSwap(consoleControl: String) {
        val selected = swapSelection
        if (selected == null || selected == consoleControl) {
            swapSelection = if (selected == null) consoleControl else null
            return
        }
        flow.quickSwap(selected, consoleControl)
        swapSelection = null
    }

    private fun outcomeError(outcome: MappingLibraryOutcome): String? =
        when (outcome) {
            is MappingLibraryOutcome.Updated -> null
            is MappingLibraryOutcome.Rejected -> outcome.reason
        }
}
