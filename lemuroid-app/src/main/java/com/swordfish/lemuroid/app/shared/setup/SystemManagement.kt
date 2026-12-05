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
        return ExclusionOutcome.Updated(SystemExclusionState(state.excluded + systemId))
    }

    /** Restoring is idempotent: restoring a visible system succeeds without change. */
    fun restore(
        state: SystemExclusionState,
        systemId: String,
    ): ExclusionOutcome {
        if (systemId.isBlank()) return ExclusionOutcome.Rejected("System id is blank")
        return ExclusionOutcome.Updated(SystemExclusionState(state.excluded - systemId))
    }

    fun restoreAll(state: SystemExclusionState): SystemExclusionState = SystemExclusionState(emptySet())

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
    private const val VERSION = "v1"

    fun encode(state: SystemExclusionState): String =
        (listOf("version=$VERSION") + state.excluded.sorted().map { "excluded=$it" }).joinToString("\n")

    fun decode(text: String?): SystemExclusionState? {
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        if (lines.firstOrNull() != "version=$VERSION") return null
        val excluded = mutableSetOf<String>()
        for (line in lines.drop(1)) {
            if (!line.startsWith("excluded=")) return null
            val value = line.removePrefix("excluded=")
            if (value.isBlank()) return null
            excluded += value
        }
        return SystemExclusionState(excluded)
    }
}
