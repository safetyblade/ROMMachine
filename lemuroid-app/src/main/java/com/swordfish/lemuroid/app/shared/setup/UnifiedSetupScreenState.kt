package com.swordfish.lemuroid.app.shared.setup

import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind

/*
 * B3-01 screen-state coordinator for Unified Setup: the pure (no Android, no Compose)
 * state holder the Compose step bodies bind to. It wraps a [UnifiedSetupSession],
 * holds the working selection for the step on screen plus the last rejection reason,
 * and persists the draft through an injected text seam ([UnifiedSetupCodec] over a
 * load/save/clear triple) so the whole flow is testable with an in-memory store.
 *
 * Persistence contract: every successful advance saves the draft; finishing produces
 * the [SetupRecord] and clears the draft; a rejection changes nothing and only sets
 * [error]. Cancelling discards the in-memory session only — no record is produced,
 * and any previously persisted draft stays for the resume-vs-restart choice.
 */

/** One console offered on the CONSOLES step, with its setup identity pre-built. */
data class ConsoleOption(
    val consoleId: String,
    val displayName: String,
    val persistentId: String,
)

/**
 * Console identity defaults for setup. PREP-03 defines [ConsoleIdentity] but no
 * persistent-id derivation convention exists in CartVaultStorage/CartVaultAccess, so
 * setup uses the stable derivation below. Materialising real storage volumes from
 * these ids is an integration remainder — this layer never writes Room/storage.
 */
object UnifiedSetupConsoleDefaults {
    fun persistentIdFor(consoleId: String): String = "cartdeck-console-$consoleId"

    fun option(
        consoleId: String,
        displayName: String,
    ): ConsoleOption = ConsoleOption(consoleId, displayName, persistentIdFor(consoleId))

    fun choice(option: ConsoleOption): ConsoleSetupChoice =
        ConsoleSetupChoice(
            console = ConsoleIdentity(option.consoleId, option.persistentId, option.displayName),
            volumeKinds = emptyList(),
        )
}

/** First-launch gate: whether setup must be presented, and whether a draft can resume. */
sealed interface SetupLaunchDecision {
    data class ShowSetup(
        val resumeAvailable: Boolean,
    ) : SetupLaunchDecision

    data object SkipSetup : SetupLaunchDecision
}

/** Pure launch-gate decision from durable state: a completed record skips setup. */
fun setupLaunchDecision(
    recordExists: Boolean,
    draftExists: Boolean,
): SetupLaunchDecision =
    if (recordExists) {
        SetupLaunchDecision.SkipSetup
    } else {
        SetupLaunchDecision.ShowSetup(resumeAvailable = draftExists)
    }

/** Start a new setup review from the current configuration, never from stale exclusions. */
fun setupInitialDraft(
    record: SetupRecord?,
    excludedSystems: Set<String>,
    baseRevision: String? = null,
    manualChoices: Map<String, String> = emptyMap(),
): SetupDraft =
    SetupDraft(
        consoles = record?.consoles.orEmpty(),
        excludedSystems = excludedSystems,
        baseRevision = baseRevision,
        manualChoices = manualChoices,
    )

class UnifiedSetupScreenState(
    private val loadDraftText: () -> String?,
    private val saveDraftText: (String) -> Unit,
    private val clearDraftText: () -> Unit,
    private val initialDraft: SetupDraft = SetupDraft(),
    private val currentInitialDraft: () -> SetupDraft = { initialDraft },
    private val clearOnCompletion: Boolean = true,
) {
    private val restored = restoredDraft()
    private var session: UnifiedSetupSession =
        UnifiedSetupSession(
            restored?.let {
                if (it.baseRevision == null) {
                    it.copy(baseRevision = initialDraft.baseRevision, manualChoices = initialDraft.manualChoices)
                } else {
                    it
                }
            } ?: initialDraft,
        )

    /** True when this state was built from a persisted draft (a resume, not a fresh start). */
    val resumedFromDraft: Boolean = restored != null

    var error: String? = null
        private set

    var completedRecord: SetupRecord? = null
        private set

    var cancelled: Boolean = false
        private set

    private var selected: MutableList<ConsoleSetupChoice> = session.draft().consoles.toMutableList()

    private var excluded: MutableSet<String> = session.draft().excludedSystems.toMutableSet()

    /** Set by the host when the player has viewed the DEVICE_FIT step. */
    var deviceFitAcknowledged: Boolean = session.draft().deviceFitAcknowledged

    val draft: SetupDraft
        get() = session.draft()

    val currentStep: SetupStep
        get() = session.draft().currentStep

    val selectedConsoles: List<ConsoleSetupChoice>
        get() = selected.toList()

    val excludedSystems: Set<String>
        get() = excluded.toSet()

    fun setManualChoice(
        systemId: String,
        engineId: String?,
    ) {
        if (cancelled) return
        val choices = draft.manualChoices
        val updated = if (engineId == null) choices - systemId else choices + (systemId to engineId)
        session.updateWorkingDraft(draft.copy(manualChoices = updated))
        persistWorkingState()
    }

    fun persistForNavigation() = persistWorkingState()

    private fun persistWorkingState() {
        if (cancelled) return
        session.updateWorkingDraft(
            draft.copy(consoles = selected.toList(), excludedSystems = excluded.toSet()),
        )
        saveDraftText(UnifiedSetupCodec.encodeDraft(draft))
    }

    fun isSelected(consoleId: String): Boolean = selected.any { it.console.consoleId == consoleId }

    /** Toggles one console in the working selection. */
    fun toggleConsole(
        systemId: String,
        displayName: String,
        persistentId: String,
    ) {
        val existing = selected.firstOrNull { it.console.consoleId == systemId }
        if (existing != null) {
            selected.remove(existing)
        } else {
            selected +=
                ConsoleSetupChoice(
                    console = ConsoleIdentity(systemId, persistentId, displayName),
                    volumeKinds =
                        currentInitialDraft().consoles
                            .firstOrNull { it.console.consoleId == systemId }?.volumeKinds.orEmpty(),
                )
        }
        persistWorkingState()
    }

    fun toggleConsole(option: ConsoleOption) = toggleConsole(option.consoleId, option.displayName, option.persistentId)

    /** Replaces the volume kinds of one chosen console (STORAGE step working state). */
    fun setVolumeKinds(
        consoleId: String,
        kinds: List<VolumeKind>,
    ) {
        val index = selected.indexOfFirst { it.console.consoleId == consoleId }
        if (index < 0) return
        selected[index] = selected[index].copy(volumeKinds = kinds.distinct())
        persistWorkingState()
    }

    fun excludeSystem(systemId: String) {
        if (systemId.isNotBlank()) {
            excluded += systemId
            persistWorkingState()
        }
    }

    fun restoreSystem(systemId: String) {
        excluded -= systemId
        persistWorkingState()
    }

    fun restoreAllSystems() {
        excluded.clear()
        persistWorkingState()
    }

    fun setExcludedSystems(systems: Set<String>) {
        excluded = systems.filter { it.isNotBlank() }.toMutableSet()
        persistWorkingState()
    }

    fun acknowledgeDeviceFit() {
        deviceFitAcknowledged = true
    }

    /**
     * Advances the flow from the current step, mapping it to the matching session call.
     * On [SetupOutcome.Advanced] the new draft is persisted; on Completed the record is
     * exposed via [completedRecord] and the draft is cleared; on Rejected the state is
     * kept and [error] carries the reason.
     */
    fun continueStep(nowEpochMs: Long = System.currentTimeMillis()): SetupOutcome {
        if (cancelled) return rejectCancelled()
        if (currentStep == SetupStep.REVIEW && draft.baseRevision != currentInitialDraft().baseRevision) {
            val outcome = SetupOutcome.Rejected("Setup preferences changed. Restart setup to review current choices.")
            error = outcome.reason
            return outcome
        }
        val outcome =
            when (currentStep) {
                SetupStep.CONSOLES -> session.completeConsoles(selected.toList())
                SetupStep.STORAGE -> advanceStorage()
                SetupStep.DEVICE_FIT -> session.completeDeviceFit(deviceFitAcknowledged)
                SetupStep.SYSTEMS -> session.completeSystems(excluded.toSet())
                SetupStep.REVIEW -> session.finish(nowEpochMs)
            }
        return applyOutcome(outcome)
    }

    /** Cancels the session: no record is produced and nothing new is persisted. */
    fun cancel(): SetupOutcome {
        val outcome = session.cancel()
        cancelled = true
        return outcome
    }

    /** Restart discards uncommitted choices and returns to the current configuration. */
    fun restart() {
        clearDraftText()
        session = UnifiedSetupSession(currentInitialDraft())
        syncWorkingState()
        completedRecord = null
        cancelled = false
        error = null
    }

    /** Whether a decodable draft is currently persisted behind the seam. */
    fun persistedDraftExists(): Boolean = UnifiedSetupCodec.decodeDraft(loadDraftText()) != null

    private fun advanceStorage(): SetupOutcome {
        // The session validates storage against its own draft, so first re-commit the
        // console choices carrying the volume kinds picked on this step. Re-completing
        // an already completed step updates the choices and stays on STORAGE.
        val recommit = session.completeConsoles(selected.toList())
        if (recommit !is SetupOutcome.Advanced) return recommit
        return session.completeStorage()
    }

    private fun applyOutcome(outcome: SetupOutcome): SetupOutcome =
        when (outcome) {
            is SetupOutcome.Advanced -> {
                error = null
                syncWorkingState()
                saveDraftText(UnifiedSetupCodec.encodeDraft(session.draft()))
                outcome
            }
            is SetupOutcome.Completed -> {
                error = null
                completedRecord = outcome.record
                if (clearOnCompletion) clearDraftText()
                outcome
            }
            is SetupOutcome.Rejected -> {
                error = outcome.reason
                outcome
            }
            is SetupOutcome.Incomplete -> {
                error = "Still to complete: ${outcome.missing.joinToString { it.name }}"
                outcome
            }
            SetupOutcome.Cancelled -> {
                cancelled = true
                outcome
            }
        }

    private fun rejectCancelled(): SetupOutcome {
        error = "Setup was cancelled"
        return SetupOutcome.Cancelled
    }

    private fun syncWorkingState() {
        selected = session.draft().consoles.toMutableList()
        excluded = session.draft().excludedSystems.toMutableSet()
        deviceFitAcknowledged = session.draft().deviceFitAcknowledged
    }

    private fun restoredDraft(): SetupDraft? = UnifiedSetupCodec.decodeDraft(loadDraftText())
}
