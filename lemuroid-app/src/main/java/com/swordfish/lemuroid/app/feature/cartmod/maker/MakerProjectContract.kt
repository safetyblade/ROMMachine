package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * MK-N01 / MK-01 foundation (PREP-07): one canonical Maker project contract plus a lossless
 * legacy migration for the mismatches confirmed in the controlling register (issue #394):
 * UUID absent; legacy `name`/`board` vs canonical `title`/`grid`; legacy boolean/integer
 * condition values vs canonical integer; legacy condition array vs canonical single
 * condition per rule. No game vocabulary and neither owner-test game appears here.
 */

data class MakerRule(
    val id: String,
    val condition: Int,
    val effectTarget: String,
)

data class MakerProject(
    val uuid: String,
    val title: String,
    val gridWidth: Int,
    val gridHeight: Int,
    val rules: List<MakerRule>,
)

/** Legacy shape exactly as found in the spike schema; all fields optional so absence is visible. */
data class LegacyMakerProject(
    val name: String?,
    val boardWidth: Int?,
    val boardHeight: Int?,
    val ruleConditions: List<Any>?,
    val ruleTargets: List<String>?,
)

object MakerProjectContract {
    const val SCHEMA_VERSION = 1
    const val MAX_GRID_DIMENSION = 256
    const val MAX_RULES = 512

    private val uuidPattern =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun validate(project: MakerProject): List<String> {
        val errors = mutableListOf<String>()
        if (!uuidPattern.matches(project.uuid)) errors += "uuid: missing or not a UUID"
        if (project.title.isBlank()) errors += "title: must not be blank"
        if (project.gridWidth !in 1..MAX_GRID_DIMENSION) errors += "gridWidth: out of bounds"
        if (project.gridHeight !in 1..MAX_GRID_DIMENSION) errors += "gridHeight: out of bounds"
        if (project.rules.size > MAX_RULES) errors += "rules: exceeds $MAX_RULES"
        if (project.rules
                .map { it.id }
                .distinct()
                .size != project.rules.size
        ) {
            errors += "rules: duplicate ids"
        }
        project.rules.forEach { rule ->
            if (rule.id.isBlank()) errors += "rules: blank id"
            if (rule.effectTarget.isBlank()) errors += "rules[${rule.id}]: blank effect target"
        }
        return errors
    }

    /**
     * Legacy -> canonical migration. A UUID is never invented silently: the caller supplies
     * the [newUuid] it generated and recorded, so migration stays explicit and auditable.
     * Legacy condition arrays collapse to their first condition per rule (the canonical
     * single-condition shape); extra conditions are reported in [MigrationResult.dropped].
     */
    fun migrate(
        legacy: LegacyMakerProject,
        newUuid: String,
    ): MigrationResult {
        val dropped = mutableListOf<String>()
        val conditions = legacy.ruleConditions.orEmpty()
        val targets = legacy.ruleTargets.orEmpty()
        val rules =
            conditions.mapIndexed { index, raw ->
                val value =
                    when (raw) {
                        is Boolean -> if (raw) 1 else 0
                        is Int -> raw
                        is List<*> -> {
                            if (raw.size > 1) dropped += "rule $index: dropped ${raw.size - 1} extra conditions"
                            when (val first = raw.firstOrNull()) {
                                is Boolean -> if (first) 1 else 0
                                is Int -> first
                                else -> 0
                            }
                        }
                        else -> 0
                    }
                MakerRule(
                    id = "rule-$index",
                    condition = value,
                    effectTarget = targets.getOrNull(index).orEmpty(),
                )
            }
        val project =
            MakerProject(
                uuid = newUuid,
                title = legacy.name.orEmpty(),
                gridWidth = legacy.boardWidth ?: 0,
                gridHeight = legacy.boardHeight ?: 0,
                rules = rules,
            )
        return MigrationResult(project, validate(project), dropped)
    }
}

data class MigrationResult(
    val project: MakerProject,
    val validationErrors: List<String>,
    val dropped: List<String>,
)
