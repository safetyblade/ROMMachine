package com.swordfish.lemuroid.app.shared.setup

import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind

/**
 * B2-01 Unified Setup: one first-launch flow that walks console identity and storage
 * (PREP-03 / CARTVAULT models), the DeviceFit step (B2-02) and the system-management
 * step (B2-03) as a single session with staged, cancellable semantics.
 *
 * The session works on a draft copy. Nothing in a session mutates durable state:
 * [UnifiedSetupSession.finish] is the only path that produces a [SetupRecord], and a
 * cancelled session leaves whatever was previously persisted exactly as it was.
 * Step payloads for DEVICE_FIT and SYSTEMS are supplied by their owning layers; this
 * flow only records that the step completed and carries the resulting choices.
 */
enum class SetupStep {
    CONSOLES,
    STORAGE,
    DEVICE_FIT,
    SYSTEMS,
    REVIEW,
}

/** One console chosen during setup, with the virtual volume kinds it should own. */
data class ConsoleSetupChoice(
    val console: ConsoleIdentity,
    val volumeKinds: List<VolumeKind>,
)

/** Mutable-by-copy working state of one setup session. */
data class SetupDraft(
    val completedSteps: Set<SetupStep> = emptySet(),
    val consoles: List<ConsoleSetupChoice> = emptyList(),
    val deviceFitAcknowledged: Boolean = false,
    val excludedSystems: Set<String> = emptySet(),
    val currentStep: SetupStep = SetupStep.CONSOLES,
    val baseRevision: String? = null,
    val manualChoices: Map<String, String> = emptyMap(),
) {
    fun missingSteps(): List<SetupStep> = SetupStep.entries.filter { it !in completedSteps }
}

/** Durable outcome of a completed unified setup. */
data class SetupRecord(
    val consoles: List<ConsoleSetupChoice>,
    val deviceFitAcknowledged: Boolean,
    val excludedSystems: Set<String>,
    val completedAtEpochMs: Long,
)

sealed interface SetupOutcome {
    data class Advanced(
        val draft: SetupDraft,
    ) : SetupOutcome

    data class Rejected(
        val reason: String,
    ) : SetupOutcome

    data class Completed(
        val record: SetupRecord,
    ) : SetupOutcome

    data class Incomplete(
        val missing: List<SetupStep>,
    ) : SetupOutcome

    data object Cancelled : SetupOutcome
}

class UnifiedSetupSession(
    initial: SetupDraft = SetupDraft(),
) {
    private var draft: SetupDraft = initial
    private var cancelled = false

    fun draft(): SetupDraft = draft

    internal fun updateWorkingDraft(updated: SetupDraft) {
        check(!cancelled)
        draft = updated
    }

    /**
     * Completes the console step. Rejected (session unchanged) when the selection is
     * empty, carries a blank identity field, or repeats a console id.
     */
    fun completeConsoles(consoles: List<ConsoleSetupChoice>): SetupOutcome {
        if (cancelled) return SetupOutcome.Cancelled
        if (consoles.isEmpty()) return SetupOutcome.Rejected("Select at least one console")
        val ids = consoles.map { it.console.consoleId }
        if (ids.size != ids.distinct().size) return SetupOutcome.Rejected("Duplicate console selection")
        val invalid =
            consoles.any {
                it.console.consoleId.isBlank() || it.console.persistentId.isBlank() || it.console.displayName.isBlank()
            }
        if (invalid) return SetupOutcome.Rejected("Console identity is incomplete")
        return advance(draft.copy(consoles = consoles), SetupStep.CONSOLES)
    }

    /** Completes the storage step: every chosen console must own at least one volume kind. */
    fun completeStorage(): SetupOutcome {
        if (cancelled) return SetupOutcome.Cancelled
        if (SetupStep.CONSOLES !in draft.completedSteps) return SetupOutcome.Rejected("Complete consoles first")
        if (draft.consoles.any { it.volumeKinds.isEmpty() }) {
            return SetupOutcome.Rejected("Every console needs a storage volume")
        }
        return advance(draft, SetupStep.STORAGE)
    }

    /** Records the DeviceFit step outcome supplied by the B2-02 layer. */
    fun completeDeviceFit(acknowledged: Boolean): SetupOutcome {
        if (cancelled) return SetupOutcome.Cancelled
        if (SetupStep.STORAGE !in draft.completedSteps) return SetupOutcome.Rejected("Complete storage first")
        return advance(draft.copy(deviceFitAcknowledged = acknowledged), SetupStep.DEVICE_FIT)
    }

    /** Records the excluded-system set supplied by the B2-03 system-management layer. */
    fun completeSystems(excludedSystems: Set<String>): SetupOutcome {
        if (cancelled) return SetupOutcome.Cancelled
        if (SetupStep.DEVICE_FIT !in draft.completedSteps) return SetupOutcome.Rejected("Complete DeviceFit first")
        if (excludedSystems.any { it.isBlank() }) return SetupOutcome.Rejected("System id is blank")
        return advance(draft.copy(excludedSystems = excludedSystems.toSet()), SetupStep.SYSTEMS)
    }

    /** Cancels the session. The draft is discarded; nothing was ever persisted by the session. */
    fun cancel(): SetupOutcome {
        cancelled = true
        return SetupOutcome.Cancelled
    }

    /**
     * Finishes the flow. Succeeds only when every step is complete; the REVIEW step is
     * completed by this call itself once all payload steps are done.
     */
    fun finish(nowEpochMs: Long): SetupOutcome {
        if (cancelled) return SetupOutcome.Cancelled
        val payloadSteps = SetupStep.entries - SetupStep.REVIEW
        val missing = payloadSteps.filter { it !in draft.completedSteps }
        if (missing.isNotEmpty()) return SetupOutcome.Incomplete(missing)
        return SetupOutcome.Completed(
            SetupRecord(
                consoles = draft.consoles,
                deviceFitAcknowledged = draft.deviceFitAcknowledged,
                excludedSystems = draft.excludedSystems,
                completedAtEpochMs = nowEpochMs,
            ),
        )
    }

    private fun advance(
        updated: SetupDraft,
        step: SetupStep,
    ): SetupOutcome {
        val completed = updated.completedSteps + step
        val next = SetupStep.entries.firstOrNull { it !in completed } ?: SetupStep.REVIEW
        draft = updated.copy(completedSteps = completed, currentStep = next)
        return SetupOutcome.Advanced(draft)
    }
}

/**
 * Line-based codec for [SetupRecord] and [SetupDraft], so setup state survives in the
 * app's existing SharedPreferences pattern without a schema migration. Decoding is
 * total: malformed content returns null and the caller treats setup as not completed,
 * which is the recovery path for a corrupted persisted value (never a crash).
 */
object UnifiedSetupCodec {
    private const val VERSION = "v1"

    fun encodeRecord(record: SetupRecord): String {
        val lines = mutableListOf("version=$VERSION", "kind=record", "completedAt=${record.completedAtEpochMs}")
        lines += "deviceFitAcknowledged=${record.deviceFitAcknowledged}"
        lines += encodeConsoles(record.consoles)
        record.excludedSystems.sorted().forEach { lines += "excluded=${escape(it)}" }
        return lines.joinToString("\n")
    }

    fun decodeRecord(text: String?): SetupRecord? {
        val fields = parse(text) ?: return null
        if (fields["kind"] != "record") return null
        val completedAt = fields["completedAt"]?.toLongOrNull() ?: return null
        return SetupRecord(
            consoles = decodeConsoles(fields),
            deviceFitAcknowledged = fields["deviceFitAcknowledged"] == "true",
            excludedSystems = fields.list("excluded").map(::unescape).toSet(),
            completedAtEpochMs = completedAt,
        )
    }

    fun encodeDraft(draft: SetupDraft): String {
        val lines = mutableListOf("version=$VERSION", "kind=draft", "currentStep=${draft.currentStep.name}")
        draft.completedSteps.sortedBy { it.ordinal }.forEach { lines += "step=${it.name}" }
        lines += "deviceFitAcknowledged=${draft.deviceFitAcknowledged}"
        draft.baseRevision?.let { lines += "baseRevision=${escape(it)}" }
        draft.manualChoices.toSortedMap().forEach { (system, engine) ->
            lines += "manualChoice=${escape(system)}|${escape(engine)}"
        }
        lines += encodeConsoles(draft.consoles)
        draft.excludedSystems.sorted().forEach { lines += "excluded=${escape(it)}" }
        return lines.joinToString("\n")
    }

    fun decodeDraft(text: String?): SetupDraft? {
        val fields = parse(text) ?: return null
        if (fields["kind"] != "draft") return null
        val current = runCatching { SetupStep.valueOf(fields["currentStep"] ?: "") }.getOrNull() ?: return null
        val steps =
            fields
                .list("step")
                .mapNotNull { name -> runCatching { SetupStep.valueOf(unescape(name)) }.getOrNull() }
                .toSet()
        return SetupDraft(
            completedSteps = steps,
            consoles = decodeConsoles(fields),
            deviceFitAcknowledged = fields["deviceFitAcknowledged"] == "true",
            excludedSystems = fields.list("excluded").map(::unescape).toSet(),
            currentStep = current,
            baseRevision = fields["baseRevision"],
            manualChoices =
                fields.list("manualChoice").mapNotNull { raw ->
                    val parts = raw.split("|")
                    if (parts.size == 2) unescape(parts[0]) to unescape(parts[1]) else null
                }.toMap(),
        )
    }

    private fun encodeConsoles(consoles: List<ConsoleSetupChoice>): List<String> =
        consoles.map { choice ->
            val kinds = choice.volumeKinds.joinToString(",") { it.name }
            "console=${escape(choice.console.consoleId)}|${escape(choice.console.persistentId)}|" +
                "${escape(choice.console.displayName)}|$kinds"
        }

    private fun decodeConsoles(fields: Fields): List<ConsoleSetupChoice> =
        fields.list("console").mapNotNull { raw ->
            // List values stay escaped at this point: split on the raw separator
            // first, then unescape each field, so escaped separators in names
            // cannot corrupt the split.
            val parts = raw.split("|")
            if (parts.size != 4) return@mapNotNull null
            val kinds =
                parts[3]
                    .split(",")
                    .filter { it.isNotBlank() }
                    .mapNotNull { name -> runCatching { VolumeKind.valueOf(name) }.getOrNull() }
            ConsoleSetupChoice(
                console = ConsoleIdentity(unescape(parts[0]), unescape(parts[1]), unescape(parts[2])),
                volumeKinds = kinds,
            )
        }

    private fun parse(text: String?): Fields? {
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        if (lines.firstOrNull() != "version=$VERSION") return null
        val singles = mutableMapOf<String, String>()
        val lists = mutableMapOf<String, MutableList<String>>()
        for (line in lines.drop(1)) {
            val separator = line.indexOf('=')
            if (separator <= 0) return null
            val key = line.substring(0, separator)
            val raw = line.substring(separator + 1)
            when (key) {
                // List values are stored raw (still escaped); consumers unescape
                // per field after splitting, see decodeConsoles.
                "console", "excluded", "step", "manualChoice" -> lists.getOrPut(key) { mutableListOf() } += raw
                else -> singles[key] = unescape(raw)
            }
        }
        return Fields(singles, lists)
    }

    private fun escape(value: String): String =
        value
            .replace("%", "%25")
            .replace("|", "%7C")
            .replace("\n", "%0A")
            .replace("=", "%3D")

    private fun unescape(value: String): String =
        value
            .replace("%3D", "=")
            .replace("%0A", "\n")
            .replace("%7C", "|")
            .replace("%25", "%")

    private class Fields(
        private val singles: Map<String, String>,
        private val lists: Map<String, List<String>>,
    ) {
        operator fun get(key: String): String? = singles[key]

        fun list(key: String): List<String> = lists[key].orEmpty()
    }
}
