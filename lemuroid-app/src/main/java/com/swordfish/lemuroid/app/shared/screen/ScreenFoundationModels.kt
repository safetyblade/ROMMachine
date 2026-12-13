package com.swordfish.lemuroid.app.shared.screen

/**
 * W3-00 shared screen foundations: pure state models (no Android/Compose imports).
 *
 * Every Wave 3 screen consumes these models so loading/empty/error/unavailable,
 * transactional operations, Back behaviour, profile context, recommendation
 * provenance and first-use notes behave identically across the wave.
 *
 * Rules carried from the Wave 3 feedback: authorisation is enforced at the
 * service/action/data layer, never by hiding UI (locked states are expressed
 * WITH reasons, e.g. [ScreenState.Unavailable]); no screen-level databases —
 * persistence happens only through injected seams hosted by the app; no false
 * success (an operation succeeds only with a receipt string from the operation).
 *
 * ScreenState: the five states every screen must be able to express; no state is a dead end.
 */
sealed interface ScreenState<out T> {
    data object Loading : ScreenState<Nothing>

    data class Empty(
        val reason: String,
    ) : ScreenState<Nothing>

    data class Error(
        val message: String,
        val supportAvailable: Boolean,
    ) : ScreenState<Nothing>

    data class Unavailable(
        val reason: String,
    ) : ScreenState<Nothing>

    data class Content<T>(
        val value: T,
    ) : ScreenState<T>
}

/** A user-facing confirmation. Destructive requests are confirmed before anything runs. */
data class ConfirmationRequest(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val destructive: Boolean,
    val cancelLabel: String = "Cancel",
)

enum class InterruptCause {
    USER_CANCEL,
    PROCESS_LOST,
    INSUFFICIENT_STORAGE,
    UNKNOWN,
}

/**
 * Transactional operation state. [OperationState.Failed] and
 * [OperationState.Interrupted] always report `dataPreserved` from the operation's
 * own preservation contract, captured when the operation began — never from an
 * event arriving later.
 */
sealed interface OperationState {
    data object Idle : OperationState

    data class Running(
        val opId: String,
        val cancellable: Boolean,
        val dataPreservedOnFailure: Boolean = true,
        val destructive: Boolean = false,
    ) : OperationState

    data class AwaitingConfirmation(
        val request: ConfirmationRequest,
        val opId: String = "",
        val dataPreservedOnFailure: Boolean = true,
        val cancellable: Boolean = true,
    ) : OperationState

    data class Cancelled(
        val opId: String,
    ) : OperationState

    data class Interrupted(
        val opId: String,
        val cause: InterruptCause,
        val dataPreserved: Boolean,
        val recoveryHint: String? = null,
    ) : OperationState

    data class Failed(
        val opId: String,
        val message: String,
        val dataPreserved: Boolean,
    ) : OperationState

    data class Succeeded(
        val opId: String,
        val receipt: String,
    ) : OperationState
}

sealed interface OperationEvent {
    data class Begin(
        val opId: String,
        val destructive: Boolean,
        val dataPreservedOnFailure: Boolean,
        val cancellable: Boolean = true,
        val confirmationRequest: ConfirmationRequest? = null,
    ) : OperationEvent

    data class RequestConfirmation(
        val request: ConfirmationRequest,
        val opId: String = "",
        val dataPreservedOnFailure: Boolean = true,
        val cancellable: Boolean = true,
    ) : OperationEvent

    data object Confirm : OperationEvent

    data object Cancel : OperationEvent

    data class Interrupt(
        val cause: InterruptCause,
    ) : OperationEvent

    data class Fail(
        val message: String,
    ) : OperationEvent

    data class Complete(
        val receipt: String,
    ) : OperationEvent

    data object Reset : OperationEvent
}

/**
 * Pure operation transition machine. Refused transitions return the current
 * state unchanged. Invariants:
 * - a destructive operation cannot reach [OperationState.Running] without
 *   passing through [OperationState.AwaitingConfirmation] and [OperationEvent.Confirm];
 * - [OperationEvent.Complete] is refused after cancel/interrupt/failure and
 *   refused without a non-blank receipt (no false success);
 * - an insufficient-storage interruption carries a free-space recovery hint.
 */
object OperationMachine {
    const val FREE_SPACE_RECOVERY_HINT: String = "Free up storage space, then try again."

    fun transition(
        state: OperationState,
        event: OperationEvent,
    ): OperationState =
        when (event) {
            is OperationEvent.Reset -> OperationState.Idle
            is OperationEvent.Begin -> begin(state, event)
            is OperationEvent.RequestConfirmation ->
                if (state is OperationState.Idle) {
                    OperationState.AwaitingConfirmation(
                        request = event.request,
                        opId = event.opId,
                        dataPreservedOnFailure = event.dataPreservedOnFailure,
                        cancellable = event.cancellable,
                    )
                } else {
                    state
                }
            is OperationEvent.Confirm ->
                if (state is OperationState.AwaitingConfirmation && state.opId.isNotBlank()) {
                    OperationState.Running(
                        opId = state.opId,
                        cancellable = state.cancellable,
                        dataPreservedOnFailure = state.dataPreservedOnFailure,
                        destructive = state.request.destructive,
                    )
                } else {
                    state
                }
            is OperationEvent.Cancel ->
                when (state) {
                    is OperationState.AwaitingConfirmation -> OperationState.Cancelled(state.opId)
                    is OperationState.Running ->
                        if (state.cancellable) OperationState.Cancelled(state.opId) else state
                    else -> state
                }
            is OperationEvent.Interrupt ->
                when (state) {
                    is OperationState.Running ->
                        OperationState.Interrupted(
                            opId = state.opId,
                            cause = event.cause,
                            dataPreserved = state.dataPreservedOnFailure,
                            recoveryHint =
                                if (event.cause == InterruptCause.INSUFFICIENT_STORAGE) {
                                    FREE_SPACE_RECOVERY_HINT
                                } else {
                                    null
                                },
                        )
                    is OperationState.AwaitingConfirmation ->
                        OperationState.Interrupted(
                            opId = state.opId,
                            cause = event.cause,
                            dataPreserved = state.dataPreservedOnFailure,
                            recoveryHint =
                                if (event.cause == InterruptCause.INSUFFICIENT_STORAGE) {
                                    FREE_SPACE_RECOVERY_HINT
                                } else {
                                    null
                                },
                        )
                    else -> state
                }
            is OperationEvent.Fail ->
                if (state is OperationState.Running) {
                    OperationState.Failed(
                        opId = state.opId,
                        message = event.message,
                        dataPreserved = state.dataPreservedOnFailure,
                    )
                } else {
                    state
                }
            is OperationEvent.Complete ->
                if (state is OperationState.Running && event.receipt.isNotBlank()) {
                    OperationState.Succeeded(opId = state.opId, receipt = event.receipt)
                } else {
                    state
                }
        }

    private fun begin(
        state: OperationState,
        event: OperationEvent.Begin,
    ): OperationState {
        if (state is OperationState.Running || state is OperationState.AwaitingConfirmation) return state
        if (event.opId.isBlank()) return state
        return if (event.destructive) {
            val request = event.confirmationRequest ?: return state
            OperationState.AwaitingConfirmation(
                request = request,
                opId = event.opId,
                dataPreservedOnFailure = event.dataPreservedOnFailure,
                cancellable = event.cancellable,
            )
        } else {
            OperationState.Running(
                opId = event.opId,
                cancellable = event.cancellable,
                dataPreservedOnFailure = event.dataPreservedOnFailure,
                destructive = false,
            )
        }
    }
}

/**
 * Top-level navigation anchors. Mapping to the baseline `MainRoute` enum
 * (read-only for this package): SHELF -> HOME, GEM -> GEM, SAFESAVE -> SAFESAVE,
 * CARTVAULT -> CARTVAULT, CARTLINK -> CARTLINK, SETTINGS -> SETTINGS,
 * PROFILES -> the profile surface hosted under SETTINGS/HOME at integration.
 * SHELF is the central anchor every flow returns to.
 */
enum class Destination {
    SHELF,
    GEM,
    SAFESAVE,
    CARTVAULT,
    CARTLINK,
    SETTINGS,
    PROFILES,
}

sealed interface BackResolution {
    data object PopToParent : BackResolution

    data object ReturnToShelf : BackResolution

    data class ExitFlow(
        val resumeTarget: Destination,
        val draftPreserved: Boolean = false,
    ) : BackResolution

    /** Back would lose work: ask first. The draft itself is preserved, never silently dropped. */
    data class ConfirmBeforeLeaving(
        val draftPreserved: Boolean = true,
    ) : BackResolution
}

/**
 * Predictable Back for the whole wave: an unsaved draft always resolves to a
 * confirmation requirement; Back at a flow root returns to Shelf; Back on the
 * Shelf itself exits the flow with Shelf as the resume target; anything else
 * pops to the parent destination.
 */
fun resolveBack(
    current: Destination,
    isFlowRoot: Boolean,
    hasUnsavedDraft: Boolean,
): BackResolution =
    when {
        hasUnsavedDraft -> BackResolution.ConfirmBeforeLeaving(draftPreserved = true)
        current == Destination.SHELF -> BackResolution.ExitFlow(resumeTarget = Destination.SHELF)
        isFlowRoot -> BackResolution.ReturnToShelf
        else -> BackResolution.PopToParent
    }

/**
 * The foundation's own minimal profile kind. It intentionally does NOT import
 * B2-09's ProfileKind (this branch is stacked on the baseline); the names map
 * one-to-one onto B2-09's STANDARD / JUNIOR / MANAGER at integration.
 */
enum class FoundationProfileKind {
    STANDARD,
    JUNIOR,
    MANAGER,
}

data class ProfileContext(
    val profileId: String,
    val kind: FoundationProfileKind,
)

/** The ONE authoritative profile source. Screens read through this seam only. */
fun interface ProfileContextSource {
    fun current(): ProfileContext?
}

/** Why a recommendation is shown, labelled truthfully wherever it appears. */
enum class RecommendationBasis(
    val displayLabel: String,
) {
    PLAYER_CHOICE("Your choice"),
    MEASURED_EVIDENCE("Measured on this device"),
    CURATED_DEFAULT("CARTDECK default"),
    INFERRED("Suggested"),
}

/** Line codec for first-use note ids: total encode/decode, corrupt input decodes to empty. */
object FirstUseNotesCodec {
    private val validId = Regex("[A-Za-z0-9._-]+")

    fun encode(shownNoteIds: Set<String>): String =
        shownNoteIds.filter { validId.matches(it) }.sorted().joinToString("\n")

    fun decode(text: String?): Set<String> {
        if (text.isNullOrBlank()) return emptySet()
        val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { !validId.matches(it) }) return emptySet()
        return lines.toSet()
    }
}

/**
 * Explain-once first-use notes: "explain once, don't nag". Shown ids persist
 * through the injected text seam (hosted over the app's SharedPreferences
 * pattern by the integrating screen's owner — never an in-memory store
 * presented as production). Corrupt persisted text decodes to an empty set,
 * so notes may re-show once; it never crashes.
 */
class FirstUseNotes(
    loadText: () -> String?,
    private val saveText: (String) -> Unit,
) {
    private val shown: MutableSet<String> = FirstUseNotesCodec.decode(loadText()).toMutableSet()

    fun shouldShow(noteId: String): Boolean = noteId.isNotBlank() && noteId !in shown

    fun markShown(noteId: String) {
        if (noteId.isBlank() || !shown.add(noteId)) return
        saveText(FirstUseNotesCodec.encode(shown))
    }

    fun shownNoteIds(): Set<String> = shown.toSet()
}
