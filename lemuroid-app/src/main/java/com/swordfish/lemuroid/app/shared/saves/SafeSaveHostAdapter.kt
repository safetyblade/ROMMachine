package com.swordfish.lemuroid.app.shared.saves

import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveCaptureOrigin
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveImportRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveJournalRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveSnapshotRecord
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveVerificationState
import java.io.File
import java.util.UUID

// B3-10 host adapter: implements the SafeSaveLibrarySource seam B3-03 shipped
// and wires the B3-03 restore flow to the real store. B3-03 could not build
// this mapping because the store records lacked origin, a source import id
// and a single aggregate hash; the B3-10 persistence extension (step 1)
// records all three, so the mapping below invents nothing:
//
// - origin maps by name from the recorded SafeSaveCaptureOrigin; a snapshot
//   recorded before the extension has none and maps to BackupOrigin.UNRECORDED.
// - sha256 is the recorded aggregate hash; a pre-extension snapshot recorded
//   none and maps to an empty string, which RecordedBackupValidator refuses —
//   the backup stays listed but cannot be planned for restore.
// - imports come from the recorded import runs (SafeSaveImportRecord); a run
//   whose stored outcome cannot be decoded is not surfaced at all rather
//   than being mislabelled.
//
// The restore executor below completes every host-side step for real — plan,
// PREP-04's mandatory safety backup (a registered PRE_RESTORE snapshot),
// recorded + on-disk validation — and stops at the native-commit seam: only
// a registered EngineSaveAdapter (Codex ENG-02) may report APPLY_BACKUP /
// VERIFY_RESTORED. With no adapter registered for the backup's engine the
// flow parks in AwaitingAdapter exactly as B3-03 designed, and the executor
// returns the precise missing capability per engine. Nothing here ever
// dispatches AdapterApplied on an adapter's behalf.
//
// FM-01 note (integration step, deliberately not a code dependency here):
// FM-01's ContentRecognition (app/shared/filemanager, branch
// fm-01-file-manager) classifies files into content kinds, including native
// saves and .cartsave archives. When FM-01 is integrated into this stack,
// the import run's candidate intake should consume FM-01's RecognitionResult
// for the save kinds and hand the file to SafeSaveImportService; until then
// PREP-04's SaveFormatRegistry remains the classifier, as it is in-tree.

/** Feeds the SafeSave screens a BackupLibrary built faithfully from the store's recorded data. */
class SafeSaveHostAdapter(
    private val index: SafeSaveIndex,
) : SafeSaveLibrarySource {
    override fun load(): BackupLibrary {
        val backups = index.allSnapshots().map { snapshot -> snapshot.toBackupRecord() }
        val imports = index.imports().mapNotNull { record -> record.toHistoryRecord() }
        return SafeSaveLibrary.build(backups, imports)
    }

    /** Only use the legacy installation's records until authenticated storage isolation is active. */
    fun loadLegacy(
        allowedCartridgeIds: Set<String>,
        legacyProfileId: String,
    ): BackupLibrary {
        val recordedImports = index.imports()
        val ownedImports =
            recordedImports.filter { it.cartridgeUuid in allowedCartridgeIds && it.targetProfileId == legacyProfileId }
        val ownedImportIds = ownedImports.map { it.importId }.toSet()
        val foreignSnapshotIds =
            recordedImports.filter { it.targetProfileId != legacyProfileId }.mapNotNull { it.safetySnapshotId }.toSet()
        val backups =
            index.allSnapshots()
                .filter { snapshot ->
                    snapshot.cartridgeUuid in allowedCartridgeIds && snapshot.snapshotId !in foreignSnapshotIds &&
                        (snapshot.sourceImportId == null || snapshot.sourceImportId in ownedImportIds)
                }.map { it.toBackupRecord() }
        val imports =
            ownedImports
                .mapNotNull { it.toHistoryRecord() }
        return SafeSaveLibrary.build(backups, imports)
    }

    private fun SafeSaveSnapshotRecord.toBackupRecord(): BackupRecord =
        BackupRecord(
            backupId = snapshotId,
            cartridgeId = cartridgeUuid,
            createdAt = captureTime,
            origin =
                when (origin) {
                    SafeSaveCaptureOrigin.IMPORT_SAFETY -> BackupOrigin.IMPORT_SAFETY
                    SafeSaveCaptureOrigin.MANUAL_CAPTURE -> BackupOrigin.MANUAL_CAPTURE
                    SafeSaveCaptureOrigin.PRE_RESTORE -> BackupOrigin.PRE_RESTORE
                    null -> BackupOrigin.UNRECORDED
                },
            sourceImportId = sourceImportId,
            sizeBytes = totalBytes,
            sha256 = aggregateSha256 ?: "",
            verified = verificationState == SafeSaveVerificationState.VERIFIED,
        )

    private fun SafeSaveImportRecord.toHistoryRecord(): ImportHistoryRecord? {
        val stage = SaveImportStage.entries.firstOrNull { it.name == outcome } ?: return null
        return ImportHistoryRecord(
            importId = importId,
            cartridgeId = cartridgeUuid,
            fileName = fileName,
            formatId = formatId,
            outcome = stage,
            completedAt = completedAt,
            safetyBackupId = safetySnapshotId,
        )
    }
}

/** Role of the profile performing a save operation. Names mirror PlayerProfile.Role (PROF-01D). */
enum class SaveActorRole {
    MANAGER,
    STANDARD,
    JUNIOR,
}

/** The profile on whose behalf a save operation runs. */
data class SaveActor(
    val profileId: String,
    val role: SaveActorRole,
)

/**
 * PROF-01D ownership isolation at the service layer: a profile may always
 * act on its own saves; acting on another profile's protected saves requires
 * the Manager path. A JUNIOR actor therefore never reaches another profile's
 * saves. Returns null when access is allowed, or the refusal reason.
 */
object SaveOwnershipGuard {
    fun refusal(
        actor: SaveActor,
        targetProfileId: String,
    ): String? =
        when {
            actor.profileId == targetProfileId -> null
            actor.role == SaveActorRole.MANAGER -> null
            else ->
                "Profile ${actor.profileId} (${actor.role}) cannot access saves owned by profile " +
                    "$targetProfileId: cross-profile save access requires the Manager path (PROF-01D)"
        }
}

/** What the native engine adapter (ENG-02) is asked to commit, once every host step has completed. */
data class NativeApplyRequest(
    val plan: RestorePlan,
    val backupSnapshotId: String,
    val safetySnapshotId: String,
    val targetProfileId: String,
    val engineId: String,
    val platform: String,
)

/** The adapter's verdict. Success is only honest after the engine committed AND the guest-visible save verified. */
data class EngineApplyResult(
    val success: Boolean,
    val message: String? = null,
)

/**
 * The ENG-02 seam: the per-engine native save adapter that executes
 * APPLY_BACKUP and VERIFY_RESTORED.
 */
fun interface EngineSaveAdapter {
    fun applyRestore(request: NativeApplyRequest): EngineApplyResult
}

/** Production ENG-02 native save adapters backed by verified storage stores. */
object SafeSaveRestoreAdapters {
    /**
     * Production adapter for PPSSPP Modern (PSP/SAVEDATA): commits the verified snapshot
     * into [modernSaveRoot] via [SafeSaveStore.restore] (atomic staging, live swap, and
     * post-activation SHA-256 verification). Caller must hold the storage lease with the
     * engine quiesced.
     */
    fun pspModern(
        store: SafeSaveStore,
        modernSaveRoot: File,
    ): EngineSaveAdapter =
        EngineSaveAdapter { request ->
            if (request.engineId != com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter.ENGINE_ID) {
                return@EngineSaveAdapter EngineApplyResult(
                    success = false,
                    message =
                        "PSP adapter cannot apply engine ${request.engineId} " +
                            "(expected ${com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter.ENGINE_ID})",
                )
            }
            runCatching {
                store.restore(request.backupSnapshotId, modernSaveRoot, engineQuiesced = true)
            }.fold(
                onSuccess = { EngineApplyResult(success = true) },
                onFailure = { error ->
                    EngineApplyResult(
                        success = false,
                        message = error.message ?: "PSP savedata restore failed",
                    )
                },
            )
        }

    /**
     * Production adapter for cartridge-bound battery saves and memory cards:
     * commits the verified [sourceFile] into [destinationFile] via [BoundSaveRestore]
     * (with atomic staging, backup retention, and SHA-256 verification).
     */
    fun boundFile(
        context: android.content.Context,
        expectedEngineId: String,
        destinationFile: File,
        saveKind: com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive.Kind,
        sourceFileProvider: (NativeApplyRequest) -> File?,
    ): EngineSaveAdapter =
        EngineSaveAdapter { request ->
            if (request.engineId != expectedEngineId) {
                return@EngineSaveAdapter EngineApplyResult(
                    success = false,
                    message = "Adapter for $expectedEngineId cannot apply engine ${request.engineId}",
                )
            }
            val source =
                sourceFileProvider(request)
                    ?: return@EngineSaveAdapter EngineApplyResult(
                        success = false,
                        message = "No verified source file available for backup ${request.backupSnapshotId}",
                    )
            if (!source.isFile) {
                return@EngineSaveAdapter EngineApplyResult(
                    success = false,
                    message = "Staged save source is missing on disk",
                )
            }
            runCatching {
                val canonicalSource = source.canonicalFile
                val canonicalDestination = destinationFile.canonicalFile
                val sha = com.swordfish.lemuroid.lib.mods.ModFiles.sha256(canonicalSource)
                val artifact =
                    com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive.Artifact(
                        artifactId = request.backupSnapshotId,
                        saveKind = saveKind,
                        path = canonicalSource.name,
                        byteLength = canonicalSource.length(),
                        sha256 = sha,
                        slot = null,
                        relativePath = canonicalDestination.name,
                    )
                com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore(context).restore(
                    listOf(
                        com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore.Replacement(
                            destination = canonicalDestination,
                            source = canonicalSource,
                            artifact = artifact,
                        ),
                    ),
                )
            }.fold(
                onSuccess = { EngineApplyResult(success = true) },
                onFailure = { error ->
                    EngineApplyResult(
                        success = false,
                        message = error.message ?: "Bound save restore failed",
                    )
                },
            )
        }
}

/** The precise native capability still missing per engine, named for ENG-02. Never a generic "unsupported". */
object NativeCommitRequirements {
    fun missingCapability(
        engineId: String,
        platform: String,
    ): String =
        when (engineId) {
            "ppsspp_modern" ->
                "PSP (ppsspp_modern): no native save adapter is registered to quiesce the running " +
                    "PPSSPP engine, commit the staged restore into the live PSP/SAVEDATA group and " +
                    "verify the guest-visible save afterwards (ENG-02, PSP savedata first adapter)"
            else ->
                "$platform ($engineId): no native save adapter is registered for this engine at all — " +
                    "there is no host store, staged restore or guest-visible verification for its " +
                    "save format (ENG-02)"
        }
}

/**
 * What the restore screen shows before commitment (owner directive): the
 * incoming save's identity and the target profile, side by side. An
 * unrecorded aggregate hash is shown as null ("not recorded"), never invented.
 */
data class RestoreConfirmation(
    val backupId: String,
    val cartridgeId: String,
    val origin: BackupOrigin,
    val sha256: String?,
    val sizeBytes: Long,
    val capturedAt: Long,
    val targetProfileId: String,
)

sealed interface BeginRestoreResult {
    data class Started(
        val session: SafeSaveRestoreSession,
    ) : BeginRestoreResult

    data class Refused(
        val flow: RestoreFlow,
        val reason: String,
    ) : BeginRestoreResult
}

sealed interface RestoreExecutionResult {
    /** Every host step completed; the flow is parked at the native-commit seam with the plan intact. */
    data class ParkedAtNativeCommit(
        val engineId: String,
        val platform: String,
        val missingCapability: String,
        val safetySnapshotId: String,
    ) : RestoreExecutionResult

    /** A registered adapter reported; the flow state (Restored or ApplyFailed) is the outcome. */
    data class AdapterCompleted(
        val state: RestoreFlowState,
    ) : RestoreExecutionResult

    /** A host step failed before the apply seam; the flow keeps the steps that genuinely completed. */
    data class HostStepFailed(
        val step: RestoreStep,
        val reason: String,
    ) : RestoreExecutionResult

    data class InvalidState(
        val state: RestoreFlowState,
    ) : RestoreExecutionResult
}

/** One restore in progress: its flow, plan, actor and the store record behind the plan. */
class SafeSaveRestoreSession internal constructor(
    val flow: RestoreFlow,
    val plan: RestorePlan,
    val actor: SaveActor,
    val targetProfileId: String,
    val confirmation: RestoreConfirmation,
    internal val snapshot: SafeSaveSnapshotRecord,
) {
    /** The registered PRE_RESTORE snapshot taken by the executor, once the safety step has run. */
    var safetySnapshotId: String? = null
        internal set
}

/**
 * Executes B3-03 restore plans against the real store. Journalling mirrors
 * each executed step into the SafeSave journal under kind "RESTORE".
 */
class SafeSaveRestoreExecutor(
    private val store: SafeSaveStore,
    private val index: SafeSaveIndex,
    private val adapters: Map<String, EngineSaveAdapter> = emptyMap(),
    private val planner: RestorePlanner = RestorePlanner(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    /**
     * Plan a restore for [actor] against [targetProfileId]'s saves. The
     * ownership guard runs before any planning, and a refusal is dispatched
     * into the flow so the screen shows it verbatim.
     */
    fun begin(
        library: BackupLibrary,
        backupId: String,
        actor: SaveActor,
        targetProfileId: String,
    ): BeginRestoreResult {
        val flow = RestoreFlow()
        SaveOwnershipGuard.refusal(actor, targetProfileId)?.let { reason ->
            flow.dispatch(RestoreFlowEvent.ChooseBackup(RestorePlanResult.Refused(reason)))
            return BeginRestoreResult.Refused(flow, reason)
        }
        val result = planner.plan(library, backupId)
        flow.dispatch(RestoreFlowEvent.ChooseBackup(result))
        if (result is RestorePlanResult.Refused) return BeginRestoreResult.Refused(flow, result.reason)
        val plan = (result as RestorePlanResult.Planned).plan
        val snapshot =
            index.snapshot(backupId)
                ?: run {
                    val reason = "Backup $backupId has no snapshot record in the SafeSave store"
                    flow.dispatch(RestoreFlowEvent.ChooseBackup(RestorePlanResult.Refused(reason)))
                    return BeginRestoreResult.Refused(flow, reason)
                }
        val confirmation =
            RestoreConfirmation(
                backupId = plan.backup.backupId,
                cartridgeId = plan.backup.cartridgeId,
                origin = plan.backup.origin,
                sha256 = plan.backup.sha256.ifEmpty { null },
                sizeBytes = plan.backup.sizeBytes,
                capturedAt = plan.backup.createdAt,
                targetProfileId = targetProfileId,
            )
        return BeginRestoreResult.Started(
            SafeSaveRestoreSession(flow, plan, actor, targetProfileId, confirmation, snapshot),
        )
    }

    /**
     * Confirm the session's plan and execute the host steps. [engineQuiesced]
     * is the caller's assertion, required by the store for both the safety
     * capture and any restore work.
     */
    fun execute(
        session: SafeSaveRestoreSession,
        modernSaveRoot: File,
        engineQuiesced: Boolean,
    ): RestoreExecutionResult {
        val flow = session.flow
        if (flow.state !is RestoreFlowState.BackupChosen) {
            return RestoreExecutionResult.InvalidState(flow.state)
        }
        flow.dispatch(RestoreFlowEvent.ConfirmPlan)
        val snapshot = session.snapshot
        val plan = session.plan

        // Step 1 (mandatory whenever a live save exists): snapshot the current live save
        // through the store, recorded as this restore's PRE_RESTORE safety backup.
        val liveGroupDir =
            if (snapshot.engineId == com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter.ENGINE_ID) {
                runCatching {
                    File(
                        com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter.savedataRoot(modernSaveRoot),
                        snapshot.groupName,
                    )
                }.getOrNull()
            } else {
                File(modernSaveRoot, snapshot.groupName)
            }
        val safetySnapshotId: String =
            if (liveGroupDir != null && liveGroupDir.exists()) {
                val safety =
                    try {
                        store.capture(
                            modernSaveRoot = modernSaveRoot,
                            groupName = snapshot.groupName,
                            cartridgeUuid = snapshot.cartridgeUuid,
                            engineVersion = snapshot.engineVersion,
                            engineQuiesced = engineQuiesced,
                            origin = SafeSaveCaptureOrigin.PRE_RESTORE,
                            sourceImportId = null,
                        )
                    } catch (error: Exception) {
                        return RestoreExecutionResult.HostStepFailed(
                            RestoreStep.SAFETY_BACKUP_CURRENT_STATE,
                            error.message ?: "Safety backup of current state failed",
                        )
                    }
                session.safetySnapshotId = safety.snapshot.snapshotId
                journal(plan.backup.backupId, "SAFETY_BACKUP_CURRENT_STATE", safety.snapshot.snapshotId)
                safety.snapshot.snapshotId
            } else {
                check(engineQuiesced) { "Engine must be closed/quiesced before SafeSave restore" }
                journal(plan.backup.backupId, "SAFETY_BACKUP_CURRENT_STATE", "NO_EXISTING_LIVE_SAVE")
                "NO_EXISTING_LIVE_SAVE"
            }
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.SAFETY_BACKUP_CURRENT_STATE))

        // Step 2: the backup must still validate against its recorded
        // evidence AND its on-disk bytes before anything is applied.
        RecordedBackupValidator.validate(plan.backup)?.let { reason ->
            return RestoreExecutionResult.HostStepFailed(RestoreStep.VALIDATE_BACKUP, reason)
        }
        if (!store.verify(plan.backup.backupId)) {
            return RestoreExecutionResult.HostStepFailed(
                RestoreStep.VALIDATE_BACKUP,
                "Backup ${plan.backup.backupId} failed on-disk verification",
            )
        }
        journal(plan.backup.backupId, "VALIDATE_BACKUP", "VERIFIED")
        flow.dispatch(RestoreFlowEvent.HostStepCompleted(RestoreStep.VALIDATE_BACKUP))

        // Step 3 is the native-commit seam. Without a registered adapter for
        // this engine the flow stays parked at AwaitingAdapter — the safety
        // backup above is real, and nothing has been overwritten.
        val adapter =
            adapters[snapshot.engineId]
                ?: run {
                    val missing = NativeCommitRequirements.missingCapability(snapshot.engineId, snapshot.platform)
                    journal(plan.backup.backupId, "APPLY_BACKUP", "PARKED: $missing")
                    return RestoreExecutionResult.ParkedAtNativeCommit(
                        engineId = snapshot.engineId,
                        platform = snapshot.platform,
                        missingCapability = missing,
                        safetySnapshotId = safetySnapshotId,
                    )
                }
        val applied =
            adapter.applyRestore(
                NativeApplyRequest(
                    plan = plan,
                    backupSnapshotId = plan.backup.backupId,
                    safetySnapshotId = safetySnapshotId,
                    targetProfileId = session.targetProfileId,
                    engineId = snapshot.engineId,
                    platform = snapshot.platform,
                ),
            )
        journal(
            plan.backup.backupId,
            "APPLY_BACKUP",
            if (applied.success) "COMMITTED" else "FAILED: ${applied.message ?: "adapter reported failure"}",
        )
        flow.dispatch(RestoreFlowEvent.AdapterApplied(applied.success, applied.message))
        return RestoreExecutionResult.AdapterCompleted(flow.state)
    }

    private fun journal(
        backupId: String,
        stage: String,
        result: String,
    ) {
        index.appendJournal(
            SafeSaveJournalRecord(UUID.randomUUID().toString(), "RESTORE", backupId, stage, result, clock()),
        )
    }
}

/** Live-save location and engine facts the import safety capture needs, supplied by the host per console. */
data class SafetyCaptureRequest(
    val modernSaveRoot: File,
    val groupName: String,
    val cartridgeUuid: String,
    val engineVersion: String,
    val engineQuiesced: Boolean,
)

/**
 * Host import service: drives PREP-04's SaveImportWorkflow and records every
 * completed run into the SafeSave index, so an import flows end-to-end —
 * import → record → library. Before an overwriting import commits, the
 * current save is captured through the store as an IMPORT_SAFETY snapshot
 * whose sourceImportId is this run's id; the completion record points at it,
 * which is what makes rollback availability in the library real.
 */
class SafeSaveImportService(
    private val index: SafeSaveIndex,
    private val store: SafeSaveStore,
    private val registry: SaveFormatRegistry,
    private val existingSaveSha256: () -> String?,
    private val stageWrite: (SaveCandidate) -> String,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    fun start(actor: SaveActor): SafeSaveImportRun =
        SafeSaveImportRun(
            actor = actor,
            importId = idGenerator(),
            workflow = SaveImportWorkflow(registry, existingSaveSha256, stageWrite),
            index = index,
            store = store,
            clock = clock,
        )
}

/** One import run. The workflow's ImportPreview is the pre-commitment display: incoming identity + target profile. */
class SafeSaveImportRun internal constructor(
    val actor: SaveActor,
    val importId: String,
    private val workflow: SaveImportWorkflow,
    private val index: SafeSaveIndex,
    private val store: SafeSaveStore,
    private val clock: () -> Long,
) {
    /** Set when the ownership guard refused this run; the run is dead afterwards. */
    var refusalReason: String? = null
        private set

    private var candidate: SaveCandidate? = null
    private var preview: ImportPreview? = null
    private var safetySnapshotId: String? = null

    val stage: SaveImportStage get() = workflow.stage

    fun detect(candidate: SaveCandidate): SaveFormat? {
        this.candidate = candidate
        // A detect-stage rejection has no chosen target, so there is no
        // per-cartridge history record to write; the rejection is the result.
        return workflow.detect(candidate)
    }

    fun preview(
        targetCartridgeId: String,
        targetProfileId: String,
        targetConsoleId: String,
    ): ImportPreview? {
        if (refusalReason != null) return null
        SaveOwnershipGuard.refusal(actor, targetProfileId)?.let { reason ->
            refusalReason = reason
            recordCompletion(SaveImportStage.REJECTED, targetCartridgeId, targetProfileId)
            return null
        }
        val result = workflow.preview(targetCartridgeId, targetProfileId, targetConsoleId)
        if (result == null) {
            if (workflow.stage == SaveImportStage.REJECTED) {
                recordCompletion(SaveImportStage.REJECTED, targetCartridgeId, targetProfileId)
            }
            return null
        }
        preview = result
        return result
    }

    /**
     * Take the mandatory safety backup (when the import overwrites), then
     * stage and validate through the workflow. [safetyCapture] is required
     * exactly when the preview says the import will overwrite.
     */
    fun backupStageValidate(safetyCapture: SafetyCaptureRequest?): Boolean {
        val current = preview ?: return false
        if (refusalReason != null) return false
        if (current.willOverwrite) {
            val capture = safetyCapture ?: return false
            // The safety snapshot must belong to the very cartridge the
            // preview targets; a mismatch means the host wired the wrong
            // live save, and proceeding would protect the wrong data.
            if (capture.cartridgeUuid != current.targetCartridgeId) return false
            val snapshot =
                try {
                    store.capture(
                        modernSaveRoot = capture.modernSaveRoot,
                        groupName = capture.groupName,
                        cartridgeUuid = capture.cartridgeUuid,
                        engineVersion = capture.engineVersion,
                        engineQuiesced = capture.engineQuiesced,
                        origin = SafeSaveCaptureOrigin.IMPORT_SAFETY,
                        sourceImportId = importId,
                    )
                } catch (error: Exception) {
                    return false
                }
            safetySnapshotId = snapshot.snapshot.snapshotId
        }
        return workflow.backupExisting() && workflow.stageImport() && workflow.validateStaged()
    }

    /** Commit with PREP-04's exact confirmation token; the completion is recorded only on a real commit. */
    fun commit(confirmationToken: String): Boolean {
        val current = preview ?: return false
        if (SaveOwnershipGuard.refusal(actor, current.targetProfileId) != null) return false
        if (!workflow.commit(confirmationToken)) return false
        recordCompletion(SaveImportStage.COMMITTED, current.targetCartridgeId, current.targetProfileId)
        return true
    }

    /** Roll back a committed (or backed-up) import; the recorded outcome follows the workflow. */
    fun rollback(): Boolean {
        val current = preview ?: return false
        workflow.rollback()
        if (workflow.stage != SaveImportStage.ROLLED_BACK) return false
        recordCompletion(SaveImportStage.ROLLED_BACK, current.targetCartridgeId, current.targetProfileId)
        return true
    }

    private fun recordCompletion(
        outcome: SaveImportStage,
        cartridgeId: String,
        targetProfileId: String,
    ) {
        val current = candidate ?: return
        index.registerImport(
            SafeSaveImportRecord(
                importId = importId,
                cartridgeUuid = cartridgeId,
                fileName = current.fileName,
                formatId = preview?.format?.id,
                outcome = outcome.name,
                completedAt = clock(),
                safetySnapshotId = safetySnapshotId,
                candidateSha256 = current.sha256,
                targetProfileId = targetProfileId,
            ),
        )
    }
}
