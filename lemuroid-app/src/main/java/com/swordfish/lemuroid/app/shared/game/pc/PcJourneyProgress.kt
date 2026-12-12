package com.swordfish.lemuroid.app.shared.game.pc

// B2-13 PC-FINAL product layer over PREP-05's PcJourney: per-cartridge journey
// progress that survives process death, plus the host-layer resume contract.
// This file is pure state/check logic — it performs no Wine execution, no
// DOSBox guest work and no filesystem access (ENG-04 owns execution; the
// bundle contents arrive here as data). A failed resume check produces an
// explicit RECOVERY state: it never mutates the bundle and never resets the
// recorded progress.

/**
 * The durable record of one cartridge's journey: which PcJourney steps are
 * complete, where its working directory is, which executable was selected, and
 * the bundle-relative file paths the cartridge was created with (the
 * PcWineFolderBundle manifest set, as recorded at creation time).
 */
data class PcJourneyProgressState(
    val cartridgeId: String,
    val completedSteps: List<PcJourneyStep>,
    val workingDirectory: String? = null,
    val selectedExecutable: String? = null,
    val expectedFiles: List<String> = emptyList(),
)

/** The user-facing view of a cartridge's journey progress. */
data class PcJourneyProgress(
    val cartridgeId: String,
    val completedSteps: List<PcJourneyStep>,
    val currentStep: PcJourneyStep?,
    val nextAction: String,
) {
    val isComplete: Boolean get() = currentStep == null

    companion object {
        /** The next required action for [step], in user terms. */
        fun actionFor(step: PcJourneyStep?): String =
            when (step) {
                PcJourneyStep.CONTENT_SELECTED -> "Choose the game folder and its Windows program (EXE)"
                PcJourneyStep.CARTRIDGE_CREATED -> "Create the cartridge from the selected folder"
                PcJourneyStep.RUNTIME_PROVISIONED -> "Set up the Windows runtime"
                PcJourneyStep.WORKING_DIRECTORY_SET -> "Prepare the cartridge working folder"
                PcJourneyStep.EXECUTING -> "Start the game"
                PcJourneyStep.SAVE_PERSISTED -> "Play and save the game so your progress is kept"
                PcJourneyStep.COLD_REOPENED -> "Close and reopen the cartridge"
                PcJourneyStep.RESUMED -> "Continue playing from your saved game"
                null -> "Journey complete"
            }

        fun from(state: PcJourneyProgressState): PcJourneyProgress {
            val completed = state.completedSteps.distinct()
            val current = PcJourneyStep.entries.firstOrNull { it !in completed }
            return PcJourneyProgress(
                cartridgeId = state.cartridgeId,
                completedSteps = completed,
                currentStep = current,
                nextAction = actionFor(current),
            )
        }

        /** Snapshots a live PcJourney (PREP-05) into the durable state shape. */
        fun fromJourney(
            cartridgeId: String,
            journey: PcJourney,
            workingDirectory: String?,
            selectedExecutable: String?,
            expectedFiles: List<String>,
        ): PcJourneyProgressState =
            PcJourneyProgressState(
                cartridgeId = cartridgeId,
                completedSteps = journey.completedSteps(),
                workingDirectory = workingDirectory,
                selectedExecutable = selectedExecutable,
                expectedFiles = expectedFiles,
            )
    }
}

/**
 * Line-based codec for PcJourneyProgressState. Decode is strict: any malformed
 * or unknown content returns null rather than a partially-guessed state, so a
 * corrupt record surfaces as "no recorded progress" instead of wrong progress.
 */
object PcJourneyProgressCodec {
    private const val HEADER = "PCJOURNEY_V1"

    fun encode(state: PcJourneyProgressState): String {
        require(state.cartridgeId.isNotBlank() && state.cartridgeId.none { it.isISOControl() || it == '\t' })
        val lines = mutableListOf<String>()
        lines += HEADER
        lines += "cartridge\t${state.cartridgeId}"
        lines += "steps\t${state.completedSteps.joinToString(",") { it.name }}"
        state.workingDirectory?.let { lines += "workdir\t$it" }
        state.selectedExecutable?.let { lines += "exe\t$it" }
        for (file in state.expectedFiles) lines += "file\t$file"
        return lines.joinToString("\n")
    }

    fun decode(text: String): PcJourneyProgressState? {
        val lines = text.split('\n')
        if (lines.firstOrNull() != HEADER) return null
        var cartridgeId: String? = null
        var steps: List<PcJourneyStep> = emptyList()
        var workingDirectory: String? = null
        var selectedExecutable: String? = null
        val files = mutableListOf<String>()
        for (line in lines.drop(1)) {
            if (line.isEmpty()) continue
            val parts = line.split('\t', limit = 2)
            if (parts.size != 2) return null
            when (parts[0]) {
                "cartridge" -> cartridgeId = parts[1].ifBlank { return null }
                "steps" ->
                    steps =
                        if (parts[1].isEmpty()) {
                            emptyList()
                        } else {
                            parts[1].split(',').map { name ->
                                PcJourneyStep.entries.firstOrNull { it.name == name } ?: return null
                            }
                        }
                "workdir" -> workingDirectory = parts[1]
                "exe" -> selectedExecutable = parts[1]
                "file" -> files += parts[1]
                else -> return null
            }
        }
        // Steps must be a prefix of the journey order: PcJourney only ever
        // advances in order, so anything else is not a state it produced.
        if (steps != PcJourneyStep.entries.take(steps.size)) return null
        return PcJourneyProgressState(
            cartridgeId = cartridgeId ?: return null,
            completedSteps = steps,
            workingDirectory = workingDirectory,
            selectedExecutable = selectedExecutable,
            expectedFiles = files,
        )
    }
}

/** Storage boundary for journey progress; the Android adapter is PcJourneyProgressStore. */
interface PcJourneyProgressStorage {
    fun read(cartridgeId: String): String?

    fun write(
        cartridgeId: String,
        encoded: String,
    )

    fun remove(cartridgeId: String)
}

/** Loads, saves and clears per-cartridge journey progress over [storage]. */
class PcJourneyProgressRepository(
    private val storage: PcJourneyProgressStorage,
) {
    fun load(cartridgeId: String): PcJourneyProgressState? =
        storage.read(cartridgeId)?.let { PcJourneyProgressCodec.decode(it) }

    fun save(state: PcJourneyProgressState) {
        storage.write(state.cartridgeId, PcJourneyProgressCodec.encode(state))
    }

    fun clear(cartridgeId: String) {
        storage.remove(cartridgeId)
    }
}

/** The bundle contents as data: the bundle-relative paths actually present on resume. */
data class PcBundleListing(
    val presentPaths: Set<String>,
)

enum class PcResumeKind { RESUME, RECOVERY, NOT_STARTED }

data class PcResumeCheck(
    val kind: PcResumeKind,
    val resumeFromStep: PcJourneyStep?,
    val missingPaths: List<String>,
    val message: String,
)

/**
 * Host-layer resume-after-restart contract. Pure: it compares the recorded
 * journey state with the actual bundle listing and reports. On mismatch the
 * result is RECOVERY naming every missing path — the caller must surface it;
 * this check never mutates the bundle and never resets progress.
 */
object PcJourneyResumeChecker {
    fun check(
        state: PcJourneyProgressState?,
        bundle: PcBundleListing,
    ): PcResumeCheck {
        if (state == null || state.completedSteps.isEmpty()) {
            return PcResumeCheck(
                kind = PcResumeKind.NOT_STARTED,
                resumeFromStep = PcJourneyStep.CONTENT_SELECTED,
                missingPaths = emptyList(),
                message = "No journey progress recorded for this cartridge yet.",
            )
        }
        val progress = PcJourneyProgress.from(state)
        if (PcJourneyStep.CARTRIDGE_CREATED !in state.completedSteps) {
            return PcResumeCheck(
                kind = PcResumeKind.RESUME,
                resumeFromStep = progress.currentStep,
                missingPaths = emptyList(),
                message = "Resume: ${progress.nextAction}",
            )
        }
        val expected = state.expectedFiles.toMutableSet()
        state.selectedExecutable?.let { expected += it }
        val missing = expected.filter { it !in bundle.presentPaths }.sorted()
        return if (missing.isEmpty()) {
            PcResumeCheck(
                kind = PcResumeKind.RESUME,
                resumeFromStep = progress.currentStep,
                missingPaths = emptyList(),
                message = "Bundle verified. Resume: ${progress.nextAction}",
            )
        } else {
            PcResumeCheck(
                kind = PcResumeKind.RECOVERY,
                resumeFromStep = progress.currentStep,
                missingPaths = missing,
                message =
                    "Recovery needed: the cartridge folder is missing ${missing.joinToString(", ")}. " +
                        "Progress has been kept; restore the missing files or re-import the cartridge.",
            )
        }
    }
}
