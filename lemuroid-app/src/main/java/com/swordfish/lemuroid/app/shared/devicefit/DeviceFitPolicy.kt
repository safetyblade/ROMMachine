package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID

/** Pure policy foundation. Adapters collect verified evidence; this class never probes hardware or grants access. */
enum class Suitability {
    COMFORTABLE,
    VARIABLE,
    DEMANDING,
    NOT_VERIFIED,
}

enum class EvidenceKind {
    /** Read directly from the device or runtime at assessment time. */
    DETECTED,

    /** Derived conservatively from detected prerequisites; no measurement was taken. */
    ESTIMATED,

    /** Backed by verified on-device performance evidence. */
    MEASURED,

    /** No usable evidence exists, so no claim is made. */
    UNKNOWN,
}

enum class RuntimeReadiness {
    AVAILABLE,
    UNAVAILABLE,
    INCOMPATIBLE,
    UNKNOWN,
}

/** Local evidence version, not an Android ID, serial, account ID or raw file path. */
data class AssessmentContext(
    val deviceEvidenceVersion: String,
    val engineVersion: String,
    val settingsVersion: String,
)

data class SystemAssessment(
    val system: SystemID,
    val context: AssessmentContext,
    val observedAtMillis: Long,
    val evidence: EvidenceKind,
    val suitability: Suitability,
    val readiness: RuntimeReadiness,
    /** Human-readable reasons for the classification; never a device-name score. */
    val reasons: List<String> = emptyList(),
    /** Engine and renderer context the assessment was made against, for staleness checks. */
    val engineIds: List<String> = emptyList(),
    val renderer: String? = null,
) {
    /** A stale or unavailable result cannot provide a performance classification. */
    fun currentSuitability(current: AssessmentContext): Suitability =
        if (context == current && readiness == RuntimeReadiness.AVAILABLE) {
            suitability
        } else {
            Suitability.NOT_VERIFIED
        }

    fun isStale(current: AssessmentContext): Boolean = context != current

    /** DeviceFit is advisory: an authorised adult may always attempt a launch. */
    fun blocksAuthorisedLaunch(): Boolean = false
}

enum class SystemSelection {
    ALL,
    COMFORTABLE,
    COMFORTABLE_AND_VARIABLE,
    CUSTOM,
}

/** A suggested set is a snapshot; callers must present it for explicit review before persisting it. */
object DeviceFitSelection {
    fun suggest(
        selection: SystemSelection,
        systems: Set<SystemID>,
        suitability: Map<SystemID, Suitability>,
        custom: Set<SystemID> = emptySet(),
    ): Set<SystemID> =
        when (selection) {
            SystemSelection.ALL -> systems.toSet()
            SystemSelection.COMFORTABLE ->
                systems.filterTo(
                    mutableSetOf(),
                ) { suitability[it] == Suitability.COMFORTABLE }
            SystemSelection.COMFORTABLE_AND_VARIABLE ->
                systems.filterTo(mutableSetOf()) {
                    suitability[it] == Suitability.COMFORTABLE || suitability[it] == Suitability.VARIABLE
                }
            SystemSelection.CUSTOM -> systems.intersect(custom)
        }
}

/**
 * Null means unrestricted by DeviceFit, empty means explicitly no systems.
 * These preferences do not decide ownership or authorisation; the caller must supply the existing policy verdict.
 * Filtering never authorises deletion, pruning or a manual launch.
 */
data class SystemPreferences(
    val visibleSystems: Set<SystemID>? = null,
    val automaticImportSystems: Set<SystemID>? = null,
) {
    fun isVisible(
        system: SystemID,
        authorised: Boolean,
    ): Boolean = authorised && (visibleSystems?.contains(system) ?: true)

    fun admitsAutomaticImport(
        system: SystemID,
        authorised: Boolean,
    ): Boolean = authorised && (automaticImportSystems?.contains(system) ?: true)
}

enum class SetupStage {
    WELCOME,
    PLAYER,
    DEVICE_FIT,
    SYSTEMS,
    FIRMWARE,
    VISUALS,
    CONTROLS,
    SOURCES,
    REVIEW,
    SHELF,
}

enum class StageDisposition {
    KEEP,
    CHANGE,
    SKIP,
}

/**
 * Review-only draft. Actual values and external operations stay in their canonical feature handlers.
 * The caller owns persistence, session authorisation, revision validation and confirmation.
 * This model deliberately has no apply/reset/delete method.
 */
data class SetupDraft(
    val baselineRevision: String,
    val dispositions: Map<SetupStage, StageDisposition> = emptyMap(),
) {
    fun withDisposition(
        stage: SetupStage,
        disposition: StageDisposition,
    ): SetupDraft = copy(dispositions = dispositions + (stage to disposition))

    fun changedStages(): Set<SetupStage> = dispositions.filterValues { it == StageDisposition.CHANGE }.keys.toSet()

    fun reviewable(
        currentRevision: String,
        authorised: Boolean,
    ): Boolean = authorised && baselineRevision == currentRevision
}
