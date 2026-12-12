package com.swordfish.lemuroid.app.shared.input

/**
 * CTRL-UX-01C foundation (PREP-01): dedicated mapping-editor session logic, reusing the
 * concepts of the existing ControllerMappingDraft / NativeControllerMappingSession without
 * touching native adapters. A session edits a draft; nothing is committed until [save].
 * Drafts survive section collapse because the session outlives section state by design.
 */

enum class MappingScope {
    CARTRIDGE_OVERRIDE,
    CONSOLE_DEFAULT,
    PHYSICAL_DEVICE_DEFAULT,
}

data class InputAssignment(
    val consoleControl: String,
    val physicalInput: String,
)

data class MappingConflict(
    val physicalInput: String,
    val consoleControls: List<String>,
)

class MappingEditorSession(
    initial: List<InputAssignment>,
    private val supportedScopes: Set<MappingScope>,
    val scope: MappingScope,
) {
    init {
        require(scope in supportedScopes) { "Scope $scope is not supported by this host" }
    }

    private var committed: List<InputAssignment> = initial.toList()
    private val draft = initial.associateBy { it.consoleControl }.toMutableMap()
    private val undoStack = ArrayDeque<List<InputAssignment>>()
    private var captureTarget: String? = null

    fun assignments(): List<InputAssignment> = draft.values.sortedBy { it.consoleControl }

    fun isDirty(): Boolean = assignments() != committed.sortedBy { it.consoleControl }

    /** Guided assignment step 1: tap the console control to map. */
    fun beginCapture(consoleControl: String) {
        captureTarget = consoleControl
    }

    fun captureTarget(): String? = captureTarget

    /** Guided assignment step 2: the next physical input press is assigned to the target. */
    fun onPhysicalInput(physicalInput: String): Boolean {
        val target = captureTarget ?: return false
        pushUndo()
        draft[target] = InputAssignment(target, physicalInput)
        captureTarget = null
        return true
    }

    fun cancelCapture() {
        captureTarget = null
    }

    /** Quick swap: exchange the physical inputs of two console controls. */
    fun quickSwap(
        firstControl: String,
        secondControl: String,
    ) {
        val first = draft[firstControl] ?: return
        val second = draft[secondControl] ?: return
        pushUndo()
        draft[firstControl] = first.copy(physicalInput = second.physicalInput)
        draft[secondControl] = second.copy(physicalInput = first.physicalInput)
    }

    /** Live-test helper: which console control a physical input currently drives, if any. */
    fun controlForInput(physicalInput: String): String? =
        draft.values.firstOrNull { it.physicalInput == physicalInput }?.consoleControl

    fun conflicts(): List<MappingConflict> =
        draft.values
            .groupBy { it.physicalInput }
            .filterValues { it.size > 1 }
            .map { (input, group) -> MappingConflict(input, group.map { it.consoleControl }.sorted()) }
            .sortedBy { it.physicalInput }

    fun save(): List<InputAssignment> {
        check(conflicts().isEmpty()) { "Resolve mapping conflicts before saving" }
        committed = assignments()
        undoStack.clear()
        return committed
    }

    fun undo(): Boolean {
        val previous = undoStack.removeLastOrNull() ?: return false
        draft.clear()
        previous.forEach { draft[it.consoleControl] = it }
        return true
    }

    fun discard() {
        draft.clear()
        committed.forEach { draft[it.consoleControl] = it }
        undoStack.clear()
        captureTarget = null
    }

    /** Reset to [defaults]; only proceeds when the caller confirmed ([confirmed] = true). */
    fun resetToDefaults(
        defaults: List<InputAssignment>,
        confirmed: Boolean,
    ): Boolean {
        if (!confirmed) return false
        pushUndo()
        draft.clear()
        defaults.forEach { draft[it.consoleControl] = it }
        return true
    }

    private fun pushUndo() {
        undoStack.addLast(assignments())
    }
}
