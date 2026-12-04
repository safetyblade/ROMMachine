package com.swordfish.lemuroid.app.shared.devicefit

/**
 * DF-03 unified CARTDECK Setup session. One journey over the existing services:
 * Welcome -> Profiles -> DeviceFit -> System Selection -> BIOS/Firmware ->
 * Visual Preferences -> Controller Preferences -> Game Sources -> Review -> Shelf.
 * The session works on a draft only; nothing is committed until Review applies it,
 * and Cancel discards only uncommitted choices. A rerun pre-populates from the
 * committed record — it is never a factory reset.
 */
enum class SetupEntry {
    RECOMMENDED,
    CUSTOM,
    SKIP,
}

enum class UnifiedStage(
    val setupStage: SetupStage?,
    val skippable: Boolean,
) {
    WELCOME(SetupStage.WELCOME, false),
    PROFILES(SetupStage.PLAYER, true),
    DEVICE_FIT(SetupStage.DEVICE_FIT, true),
    SYSTEM_SELECTION(SetupStage.SYSTEMS, true),
    BIOS_FIRMWARE(SetupStage.FIRMWARE, true),
    VISUAL_PREFERENCES(SetupStage.VISUALS, true),
    CONTROLLER_PREFERENCES(SetupStage.CONTROLS, true),
    GAME_SOURCES(SetupStage.SOURCES, true),
    REVIEW(SetupStage.REVIEW, false),
    SHELF(SetupStage.SHELF, false),
    ;

    companion object {
        val journey: List<UnifiedStage> = entries.toList()
    }
}

data class SetupRecord(
    val completedAtMillis: Long,
    val entry: SetupEntry,
    val appliedKeys: Set<String>,
    val version: Int = CURRENT_VERSION,
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/**
 * Immutable resumable draft. [choices] holds uncommitted per-stage values keyed by
 * stage name; [committed] is the snapshot the draft started from (empty on first
 * install, the previous record's values on a rerun).
 */
data class UnifiedSetupDraft(
    val entry: SetupEntry,
    val currentStage: UnifiedStage = UnifiedStage.WELCOME,
    val completedStages: Set<UnifiedStage> = emptySet(),
    val skippedStages: Set<UnifiedStage> = emptySet(),
    val choices: Map<String, String> = emptyMap(),
    val committed: Map<String, String> = emptyMap(),
    /** Revision of the committed settings this draft was started from; Review must still match it. */
    val baselineRevision: String = "",
    val version: Int = CURRENT_VERSION,
) {
    companion object {
        const val CURRENT_VERSION = 1

        fun firstInstall(
            entry: SetupEntry,
            baselineRevision: String = "",
        ): UnifiedSetupDraft = UnifiedSetupDraft(entry = entry, baselineRevision = baselineRevision)

        /** Upgrade / rerun: existing users keep every committed value as the starting point. */
        fun rerun(
            entry: SetupEntry,
            committed: Map<String, String>,
            baselineRevision: String = "",
        ): UnifiedSetupDraft =
            UnifiedSetupDraft(
                entry = entry,
                choices = committed,
                committed = committed,
                baselineRevision = baselineRevision,
            )

        /** Skip setup and play: a finished record with no applied changes. */
        fun skippedRecord(completedAtMillis: Long): SetupRecord =
            SetupRecord(completedAtMillis, SetupEntry.SKIP, emptySet())
    }

    val isFinished: Boolean get() = UnifiedStage.SHELF in completedStages

    /** First stage that is neither completed nor skipped — where a resume lands. */
    fun resumeStage(): UnifiedStage =
        UnifiedStage.journey.firstOrNull { it !in completedStages && it !in skippedStages }
            ?: UnifiedStage.SHELF

    fun complete(
        stage: UnifiedStage,
        stageChoices: Map<String, String> = emptyMap(),
    ): UnifiedSetupDraft {
        val next =
            copy(
                completedStages = completedStages + stage,
                skippedStages = skippedStages - stage,
                choices = choices + stageChoices,
            )
        return next.copy(currentStage = next.resumeStage())
    }

    fun skip(stage: UnifiedStage): UnifiedSetupDraft {
        require(stage.skippable) { "Stage $stage cannot be skipped" }
        val next = copy(skippedStages = skippedStages + stage, completedStages = completedStages - stage)
        return next.copy(currentStage = next.resumeStage())
    }

    /** Revisit a single stage without disturbing the rest of the draft. */
    fun revisit(stage: UnifiedStage): UnifiedSetupDraft = copy(currentStage = stage)

    /** Keys whose uncommitted value differs from the committed snapshot — the Review list. */
    fun changedKeys(): Set<String> =
        (choices.keys + committed.keys).filterTo(mutableSetOf()) { key -> choices[key] != committed[key] }

    fun toReviewDraft(): SetupDraft =
        SetupDraft(
            baselineRevision = baselineRevision,
            dispositions =
                UnifiedStage.journey
                    .mapNotNull { stage ->
                        val key = stage.setupStage ?: return@mapNotNull null
                        val disposition =
                            when {
                                stage in skippedStages -> StageDisposition.SKIP
                                stage in completedStages && stageChoicesChanged(stage) -> StageDisposition.CHANGE
                                stage in completedStages -> StageDisposition.KEEP
                                else -> return@mapNotNull null
                            }
                        key to disposition
                    }.toMap(),
        )

    private fun stageChoicesChanged(stage: UnifiedStage): Boolean =
        changedKeys().any { it.startsWith(stage.name + ".") }

    /**
     * Apply at Review. Requires caller-supplied authorisation and a matching
     * baseline revision; returns the record to persist, or null when not reviewable.
     * Applying only returns the merged values — canonical handlers own the writes.
     */
    fun apply(
        currentRevision: String,
        authorised: Boolean,
        completedAtMillis: Long,
    ): Pair<SetupRecord, Map<String, String>>? {
        if (!toReviewDraft().reviewable(currentRevision, authorised)) return null
        if (UnifiedStage.REVIEW !in completedStages) return null
        val merged = committed + choices
        return SetupRecord(completedAtMillis, entry, changedKeys()) to merged
    }

    /** Cancel discards only uncommitted choices; the committed snapshot survives untouched. */
    fun cancel(): Map<String, String> = committed
}

/** Line-based codec in the family of the app's properties persistence. Malformed input decodes to null. */
object UnifiedSetupCodec {
    private const val SEPARATOR = "|"
    private const val ESCAPE = "%"

    private fun escape(value: String): String =
        value
            .replace(ESCAPE, "%25")
            .replace(SEPARATOR, "%7C")
            .replace("\n", "%0A")
            .replace("=", "%3D")

    private fun unescape(value: String): String =
        value
            .replace("%0A", "\n")
            .replace("%3D", "=")
            .replace("%7C", SEPARATOR)
            .replace("%25", ESCAPE)

    private fun encodeMap(map: Map<String, String>): String =
        map.entries.sortedBy { it.key }.joinToString(",") { "${escape(it.key)}=${escape(it.value)}" }

    private fun decodeMap(raw: String): Map<String, String>? {
        if (raw.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (part in raw.split(",")) {
            val eq = part.indexOf('=')
            if (eq <= 0) return null
            result[unescape(part.substring(0, eq))] = unescape(part.substring(eq + 1))
        }
        return result
    }

    fun encodeDraft(draft: UnifiedSetupDraft): String =
        listOf(
            "v=${draft.version}",
            "entry=${draft.entry.name}",
            "stage=${draft.currentStage.name}",
            "done=${draft.completedStages.joinToString(",") { it.name }}",
            "skipped=${draft.skippedStages.joinToString(",") { it.name }}",
            "choices=${encodeMap(draft.choices)}",
            "committed=${encodeMap(draft.committed)}",
            "baseline=${escape(draft.baselineRevision)}",
        ).joinToString("\n")

    fun decodeDraft(raw: String?): UnifiedSetupDraft? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val fields =
                raw.lineSequence().filter { it.isNotBlank() }.associate { line ->
                    line.substringBefore('=') to line.substringAfter('=', "")
                }
            if (fields["v"]?.toIntOrNull() != UnifiedSetupDraft.CURRENT_VERSION) return null
            val entry = SetupEntry.valueOf(fields.getValue("entry"))
            val stage = UnifiedStage.valueOf(fields.getValue("stage"))

            fun stages(key: String): Set<UnifiedStage> =
                fields[key]
                    .orEmpty()
                    .split(",")
                    .filter { it.isNotBlank() }
                    .map { UnifiedStage.valueOf(it) }
                    .toSet()
            UnifiedSetupDraft(
                entry = entry,
                currentStage = stage,
                completedStages = stages("done"),
                skippedStages = stages("skipped"),
                choices = decodeMap(fields["choices"].orEmpty()) ?: return null,
                committed = decodeMap(fields["committed"].orEmpty()) ?: return null,
                baselineRevision = unescape(fields["baseline"].orEmpty()),
            )
        }.getOrNull()
    }

    fun encodeRecord(record: SetupRecord): String =
        listOf(
            "v=${record.version}",
            "entry=${record.entry.name}",
            "at=${record.completedAtMillis}",
            "applied=${record.appliedKeys.sorted().joinToString(",") { escape(it) }}",
        ).joinToString("\n")

    fun decodeRecord(raw: String?): SetupRecord? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val fields =
                raw.lineSequence().filter { it.isNotBlank() }.associate { line ->
                    line.substringBefore('=') to line.substringAfter('=', "")
                }
            if (fields["v"]?.toIntOrNull() != SetupRecord.CURRENT_VERSION) return null
            SetupRecord(
                completedAtMillis = fields.getValue("at").toLong(),
                entry = SetupEntry.valueOf(fields.getValue("entry")),
                appliedKeys =
                    fields["applied"]
                        .orEmpty()
                        .split(",")
                        .filter { it.isNotBlank() }
                        .map { unescape(it) }
                        .toSet(),
            )
        }.getOrNull()
    }
}
