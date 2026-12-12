package com.swordfish.lemuroid.app.shared.setup

/**
 * B2-03 System Management: exclusion of systems from the visible library as a
 * state-only, fully recoverable operation.
 *
 * Exclusion is deliberately not a library operation: this layer holds only system
 * ids. It never receives write access to games, saves or cartridge identities, so
 * excluding and later restoring a system cannot lose ROMs, saves or identities by
 * construction. [SystemManagement.recoveryCheck] proves the property against
 * library evidence snapshots taken before and after an exclude/restore cycle.
 */
data class SystemExclusionState(
    val excluded: Set<String> = emptySet(),
    val automaticImportExcluded: Set<String> = emptySet(),
)

/** Read-only library evidence used to prove exclusion changed nothing durable. */
data class LibraryEvidence(
    val gamesPerSystem: Map<String, Int>,
    val savesPerSystem: Map<String, Int>,
    val identitiesPerSystem: Map<String, Int>,
)

sealed interface ExclusionOutcome {
    data class Updated(
        val state: SystemExclusionState,
    ) : ExclusionOutcome

    data class Rejected(
        val reason: String,
    ) : ExclusionOutcome
}

object SystemManagement {
    /** Systems still visible: every known system that is not excluded. */
    fun visibleSystems(
        allSystems: Collection<String>,
        state: SystemExclusionState,
    ): List<String> = allSystems.filter { it !in state.excluded }.sorted()

    /** Automatic admission is independent of visibility and never grants player authorisation. */
    fun admitsAutomaticImport(
        state: SystemExclusionState,
        systemId: String,
        authorised: Boolean,
    ): Boolean = authorised && systemId !in state.automaticImportExcluded

    /** Systems currently excluded, sorted for display in the recovery surface. */
    fun excludedSystems(state: SystemExclusionState): List<String> = state.excluded.sorted()

    fun exclude(
        state: SystemExclusionState,
        systemId: String,
        knownSystems: Collection<String>,
    ): ExclusionOutcome {
        if (systemId.isBlank()) return ExclusionOutcome.Rejected("System id is blank")
        if (systemId !in knownSystems) return ExclusionOutcome.Rejected("Unknown system: $systemId")
        if (systemId in state.excluded) return ExclusionOutcome.Updated(state)
        return ExclusionOutcome.Updated(state.copy(excluded = state.excluded + systemId))
    }

    /** Restoring is idempotent: restoring a visible system succeeds without change. */
    fun restore(
        state: SystemExclusionState,
        systemId: String,
    ): ExclusionOutcome {
        if (systemId.isBlank()) return ExclusionOutcome.Rejected("System id is blank")
        return ExclusionOutcome.Updated(state.copy(excluded = state.excluded - systemId))
    }

    fun restoreAll(state: SystemExclusionState): SystemExclusionState = state.copy(excluded = emptySet())

    /**
     * Recovery check: after any sequence of exclusions and restores, the library
     * evidence must be identical. Returns false (with the cycle treated as failed)
     * if any game, save or identity count moved — exclusion is presentation state,
     * so any difference is a defect, never an expected side effect.
     */
    fun recoveryCheck(
        before: LibraryEvidence,
        after: LibraryEvidence,
    ): Boolean = before == after
}

/**
 * Codec for [SystemExclusionState] in the same line-based format as UnifiedSetup,
 * so the exclusion state persists in the app's SharedPreferences pattern.
 * Malformed content decodes to null and the caller falls back to no exclusions:
 * a corrupted exclusion value must never hide systems permanently.
 */
object SystemExclusionCodec {
    private const val VERSION = "v2"

    fun encode(state: SystemExclusionState): String =
        (
            listOf("version=$VERSION") + state.excluded.sorted().map { "excluded=$it" } +
                state.automaticImportExcluded.sorted().map { "importExcluded=$it" }
        ).joinToString("\n")

    fun decode(text: String?): SystemExclusionState? {
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        val version = lines.firstOrNull()
        if (version != "version=v1" && version != "version=$VERSION") return null
        val excluded = mutableSetOf<String>()
        val importExcluded = mutableSetOf<String>()
        for (line in lines.drop(1)) {
            val value = line.substringAfter("=", "")
            if (value.isBlank()) return null
            when {
                line.startsWith("excluded=") -> excluded += value
                version == "version=$VERSION" && line.startsWith("importExcluded=") -> importExcluded += value
                else -> return null
            }
        }
        return SystemExclusionState(excluded, importExcluded)
    }
}
