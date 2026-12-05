package com.swordfish.lemuroid.app.shared.presentation

/**
 * B2-05 application rules: turn a [ResolvedPresentation] into the section models the
 * display / audio / controller hosts render on the PREP-02 scaffold, and present a
 * failed profile load through the scaffold's unified error/recovery model.
 *
 * Application here means *describing* what the user's stored choices produce for each
 * host section. Nothing in this file writes settings or changes a running game: the
 * hosts consume the models and apply them through their own existing settings paths,
 * exactly as they already do for DisplaySettingsStore / GameplayAudioSettings.
 */

enum class PresentationHost {
    DISPLAY,
    AUDIO,
    CONTROLLER,
}

/** One host section on the scaffold: header text plus the effective choices it shows. */
data class PresentationSectionModel(
    val host: PresentationHost,
    val title: String,
    val summary: String,
    val choices: PresentationProfileChoices,
    val sources: Map<String, FieldSource>,
)

/** The outcome of loading stored profiles: usable profiles, or a surfaced recovery. */
sealed interface PresentationProfileLoad {
    data class Loaded(
        val profiles: GamePresentationProfiles,
    ) : PresentationProfileLoad

    /**
     * The persisted document could not be read. The effective profiles are the global
     * default (all layers empty, so every field resolves UNSET and hosts keep their
     * current behaviour), and [errorScreen] is the unified scaffold recovery surface
     * the host shows — a corrupt profile is a recoverable state, never a crash.
     */
    data class Recovered(
        val profiles: GamePresentationProfiles,
        val errorScreen: ErrorScreen,
    ) : PresentationProfileLoad
}

object PresentationProfileApplication {
    const val PROFILE_UNREADABLE_MESSAGE_KEY = "error.profile_unreadable"

    /** Classifies raw persisted content into a load outcome; corrupt → recovered. */
    fun load(raw: String?): PresentationProfileLoad {
        if (raw.isNullOrBlank()) return PresentationProfileLoad.Loaded(GamePresentationProfiles())
        val decoded = PresentationProfileCodec.decode(raw)
        return if (decoded != null) {
            PresentationProfileLoad.Loaded(decoded)
        } else {
            PresentationProfileLoad.Recovered(
                profiles = GamePresentationProfiles(),
                errorScreen =
                    errorScreenFor(PresentationError.UNKNOWN).copy(messageKey = PROFILE_UNREADABLE_MESSAGE_KEY),
            )
        }
    }

    /** The three host sections for one game, built from its resolved profile. */
    fun sections(resolved: ResolvedPresentation): List<PresentationSectionModel> =
        listOf(
            PresentationSectionModel(
                host = PresentationHost.DISPLAY,
                title = "Display",
                summary = displaySummary(resolved),
                choices =
                    PresentationProfileChoices(
                        imageQuality = resolved.choices.imageQuality,
                        landscapeBorder = resolved.choices.landscapeBorder,
                        portraitBorder = resolved.choices.portraitBorder,
                    ),
                sources = resolved.sources.filterKeys { it in DISPLAY_FIELDS },
            ),
            PresentationSectionModel(
                host = PresentationHost.AUDIO,
                title = "Audio",
                summary = audioSummary(resolved),
                choices =
                    PresentationProfileChoices(
                        volumePercent = resolved.choices.volumePercent,
                        muted = resolved.choices.muted,
                    ),
                sources = resolved.sources.filterKeys { it in AUDIO_FIELDS },
            ),
            PresentationSectionModel(
                host = PresentationHost.CONTROLLER,
                title = "Controller",
                summary = controllerSummary(resolved),
                choices = PresentationProfileChoices(controllerProfileId = resolved.choices.controllerProfileId),
                sources = resolved.sources.filterKeys { it in CONTROLLER_FIELDS },
            ),
        )

    private fun displaySummary(resolved: ResolvedPresentation): String {
        val parts = mutableListOf<String>()
        resolved.choices.imageQuality?.let {
            parts +=
                "Image ${label(it.name)} (${sourceLabel(resolved, ResolvedPresentation.FIELD_IMAGE_QUALITY)})"
        }
        resolved.choices.landscapeBorder?.let {
            parts +=
                "Landscape border ${label(
                    it.name,
                )} (${sourceLabel(resolved, ResolvedPresentation.FIELD_LANDSCAPE_BORDER)})"
        }
        resolved.choices.portraitBorder?.let {
            parts +=
                "Portrait border ${label(
                    it.name,
                )} (${sourceLabel(resolved, ResolvedPresentation.FIELD_PORTRAIT_BORDER)})"
        }
        return if (parts.isEmpty()) "No display choices set" else parts.joinToString(" · ")
    }

    private fun audioSummary(resolved: ResolvedPresentation): String {
        val parts = mutableListOf<String>()
        if (resolved.choices.muted == true) {
            parts += "Muted (${sourceLabel(resolved, ResolvedPresentation.FIELD_MUTED)})"
        } else {
            resolved.choices.volumePercent?.let {
                parts += "Volume $it% (${sourceLabel(resolved, ResolvedPresentation.FIELD_VOLUME)})"
            }
            if (resolved.choices.muted == false) {
                parts += "Not muted (${sourceLabel(resolved, ResolvedPresentation.FIELD_MUTED)})"
            }
        }
        return if (parts.isEmpty()) "No audio choices set" else parts.joinToString(" · ")
    }

    private fun controllerSummary(resolved: ResolvedPresentation): String =
        resolved.choices.controllerProfileId?.let {
            "Mapping profile $it (${sourceLabel(resolved, ResolvedPresentation.FIELD_CONTROLLER_PROFILE)})"
        } ?: "No controller choice set"

    private fun sourceLabel(
        resolved: ResolvedPresentation,
        field: String,
    ): String =
        when (resolved.sourceOf(field)) {
            FieldSource.GAME -> "this game"
            FieldSource.SYSTEM -> "system default"
            FieldSource.GLOBAL -> "global default"
            FieldSource.UNSET -> "not set"
        }

    private fun label(enumName: String): String =
        enumName.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    private val DISPLAY_FIELDS =
        setOf(
            ResolvedPresentation.FIELD_IMAGE_QUALITY,
            ResolvedPresentation.FIELD_LANDSCAPE_BORDER,
            ResolvedPresentation.FIELD_PORTRAIT_BORDER,
        )

    private val AUDIO_FIELDS =
        setOf(
            ResolvedPresentation.FIELD_VOLUME,
            ResolvedPresentation.FIELD_MUTED,
        )

    private val CONTROLLER_FIELDS = setOf(ResolvedPresentation.FIELD_CONTROLLER_PROFILE)
}
