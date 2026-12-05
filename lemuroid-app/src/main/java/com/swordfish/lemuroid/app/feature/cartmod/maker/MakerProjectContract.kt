package com.swordfish.lemuroid.app.feature.cartmod.maker

/** Compatibility input only; never used as a second executable project schema. */
data class LegacyMakerProject(
    val name: String?,
    val boardWidth: Int?,
    val boardHeight: Int?,
    val ruleConditions: List<Any>?,
    val ruleTargets: List<String>?,
)

object MakerProjectContract {
    const val SCHEMA_VERSION = MakerProject.CONTRACT_VERSION
    const val MAX_GRID_DIMENSION = MakerProject.MAX_GRID_DIMENSION
    const val MAX_RULES = MakerProject.MAX_RULES

    private val uuidPattern =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun validate(project: MakerProject): List<String> =
        buildList {
            if (!uuidPattern.matches(project.uuid)) add("uuid: missing or not a UUID")
            addAll(MakerProjectValidator.validate(project))
        }

    fun newProject(
        uuid: String,
        title: String,
        width: Int,
        height: Int,
    ): MakerProject =
        MakerProject(
            schemaVersion = SCHEMA_VERSION,
            title = title,
            grid = MakerGrid(width, height),
            start = MakerPoint(0, 0),
            uuid = uuid,
        )

    /**
     * The old reduced model did not contain rule triggers, variable names or typed effects.
     * Do not fabricate runnable rules or silently discard them; retain the legacy input
     * for an explicit migration decision.
     */
    fun migrate(
        legacy: LegacyMakerProject,
        newUuid: String,
    ): MigrationResult {
        val project = newProject(newUuid, legacy.name.orEmpty(), legacy.boardWidth ?: 0, legacy.boardHeight ?: 0)
        val unresolved =
            if (legacy.ruleConditions.orEmpty().isNotEmpty() || legacy.ruleTargets.orEmpty().isNotEmpty()) {
                listOf("Legacy rules require explicit trigger, condition and effect mapping")
            } else {
                emptyList()
            }
        return MigrationResult(project, validate(project) + unresolved, emptyList(), legacy)
    }
}

data class MigrationResult(
    val project: MakerProject,
    val validationErrors: List<String>,
    val dropped: List<String>,
    val legacy: LegacyMakerProject? = null,
)
