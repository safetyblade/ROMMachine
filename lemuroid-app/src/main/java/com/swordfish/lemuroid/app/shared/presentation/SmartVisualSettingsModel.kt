package com.swordfish.lemuroid.app.shared.presentation

/*
 * B3-05b: pure editing core for the SmartVisual presentation settings screen.
 *
 * The screen edits STORED choices only. Nothing here applies a choice to a
 * running game or a host: saving writes the [GamePresentationProfiles] back
 * through the caller's save function (the host binds
 * [GamePresentationProfileStore.save]), and a field the user never chose
 * stays null at every layer — UNSET is never materialised into a value.
 * Per-field provenance comes from B2-05's [PresentationProfileResolver] and
 * [FieldSource], so the source label beside every field is the resolver's
 * own answer, not a screen-side guess.
 */

/** Which stored layer the screen is editing. */
enum class PresentationScopeKind { GLOBAL, SYSTEM, GAME }

data class PresentationScope(
    val kind: PresentationScopeKind,
    val systemId: String? = null,
    val cartridgeId: String? = null,
) {
    val label: String
        get() =
            when (kind) {
                PresentationScopeKind.GLOBAL -> "Global"
                PresentationScopeKind.SYSTEM -> "Per-system: ${systemId.orEmpty()}"
                PresentationScopeKind.GAME -> "Per-game: ${cartridgeId.orEmpty()}"
            }
}

/** One field row: the value stored at the edited layer plus its resolved source. */
data class PresentationFieldRow(
    val field: String,
    val label: String,
    val storedValueLabel: String,
    val sourceLabel: String,
    val isSetHere: Boolean,
)

data class SmartVisualScreenModel(
    val scope: PresentationScope,
    val rows: List<PresentationFieldRow>,
    val recovered: Boolean,
    val recoveryText: String?,
    val choicesHere: PresentationProfileChoices,
)

class SmartVisualSettingsCore(
    initial: GamePresentationProfiles,
    private val recovered: Boolean = false,
) {
    var profiles: GamePresentationProfiles = initial
        private set

    fun choicesFor(scope: PresentationScope): PresentationProfileChoices =
        when (scope.kind) {
            PresentationScopeKind.GLOBAL -> profiles.global
            PresentationScopeKind.SYSTEM -> profiles.perSystem[scope.systemId] ?: PresentationProfileChoices()
            PresentationScopeKind.GAME -> profiles.perGame[scope.cartridgeId] ?: PresentationProfileChoices()
        }

    /** Replaces exactly one layer's choices; every other layer is carried over untouched. */
    fun update(
        scope: PresentationScope,
        choices: PresentationProfileChoices,
    ) {
        profiles =
            when (scope.kind) {
                PresentationScopeKind.GLOBAL -> profiles.copy(global = choices)
                PresentationScopeKind.SYSTEM ->
                    profiles.copy(perSystem = profiles.perSystem + (scope.systemId.orEmpty() to choices))
                PresentationScopeKind.GAME ->
                    profiles.copy(perGame = profiles.perGame + (scope.cartridgeId.orEmpty() to choices))
            }
    }

    /** Reset to defaults: every layer empty, every field UNSET again. Only the store changes on save. */
    fun resetToDefaults() {
        profiles = GamePresentationProfiles()
    }

    /** Persists the edited choices through the host's save function; reports its result verbatim. */
    fun save(saveFn: (GamePresentationProfiles) -> Boolean): Boolean = saveFn(profiles)

    fun model(scope: PresentationScope): SmartVisualScreenModel {
        val here = choicesFor(scope)
        val resolved =
            PresentationProfileResolver.resolve(
                profiles = profiles,
                cartridgeId = scope.cartridgeId ?: "",
                systemId = scope.systemId ?: "",
            )
        val rows =
            listOf(
                row(
                    field = ResolvedPresentation.FIELD_IMAGE_QUALITY,
                    label = "Image quality",
                    stored = here.imageQuality?.name,
                    resolved = resolved,
                ),
                row(
                    field = ResolvedPresentation.FIELD_LANDSCAPE_BORDER,
                    label = "Landscape border",
                    stored = here.landscapeBorder?.name,
                    resolved = resolved,
                ),
                row(
                    field = ResolvedPresentation.FIELD_PORTRAIT_BORDER,
                    label = "Portrait border",
                    stored = here.portraitBorder?.name,
                    resolved = resolved,
                ),
                row(
                    field = ResolvedPresentation.FIELD_VOLUME,
                    label = "Volume",
                    stored = here.volumePercent?.let { "$it%" },
                    resolved = resolved,
                ),
                row(
                    field = ResolvedPresentation.FIELD_MUTED,
                    label = "Muted",
                    stored = here.muted?.toString(),
                    resolved = resolved,
                ),
                row(
                    field = ResolvedPresentation.FIELD_CONTROLLER_PROFILE,
                    label = "Controller profile",
                    stored = here.controllerProfileId,
                    resolved = resolved,
                ),
            )
        return SmartVisualScreenModel(
            scope = scope,
            rows = rows,
            recovered = recovered,
            recoveryText = if (recovered) RECOVERY_TEXT else null,
            choicesHere = here,
        )
    }

    private fun row(
        field: String,
        label: String,
        stored: String?,
        resolved: ResolvedPresentation,
    ): PresentationFieldRow =
        PresentationFieldRow(
            field = field,
            label = label,
            storedValueLabel = stored?.let { pretty(it) } ?: NOT_SET_LABEL,
            sourceLabel =
                when (resolved.sourceOf(field)) {
                    FieldSource.GAME -> "Set for this game"
                    FieldSource.SYSTEM -> "Set for this system"
                    FieldSource.GLOBAL -> "Set globally"
                    FieldSource.UNSET -> "Not set anywhere"
                },
            isSetHere = stored != null,
        )

    private fun pretty(enumName: String): String =
        enumName.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    companion object {
        const val NOT_SET_LABEL = "Not set — uses the level above"

        const val RECOVERY_TEXT =
            "Your saved presentation settings could not be read, so the defaults are shown. " +
                "Nothing was applied or changed. Choose Reset to defaults and Save to replace " +
                "the unreadable data, or edit and Save to store new choices."

        /** Builds the core from a B2-05 load outcome, carrying the recovered flag through. */
        fun fromLoad(load: PresentationProfileLoad): SmartVisualSettingsCore =
            when (load) {
                is PresentationProfileLoad.Loaded -> SmartVisualSettingsCore(load.profiles)
                is PresentationProfileLoad.Recovered -> SmartVisualSettingsCore(load.profiles, recovered = true)
            }
    }
}
