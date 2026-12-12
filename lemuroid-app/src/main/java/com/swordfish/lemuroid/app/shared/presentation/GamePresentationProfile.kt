package com.swordfish.lemuroid.app.shared.presentation

/**
 * B2-05: per-game presentation profiles on the PREP-02 [PresentationScaffold].
 *
 * Three layers of stored user choices — per-game override, per-system default, global
 * default — resolved by [PresentationProfileResolver]. Every field is nullable at
 * every layer: null means "the user never chose this here", and the resolver only ever
 * reports what the user's stored choices produce. It never invents a value, never
 * auto-applies a change, and never mutates the stored profiles; a field the user has
 * not chosen anywhere stays unset ([FieldSource.UNSET]) so the host keeps whatever
 * behaviour it already had. Enum names in this file mirror the existing SmartVisual
 * ImageQuality and DisplaySettingsStore.Border choices so stored values stay aligned
 * with the settings the hosts already consume.
 */
enum class ProfileImageQuality {
    AUTOMATIC,
    ORIGINAL,
    ENHANCED,
    ENHANCED_PLUS,
    SHARP_PIXELS,
    CRT,
    LCD,
}

/** Viewport border the user can pick; names mirror DisplaySettingsStore.Border. */
enum class ProfileBorder {
    OFF,
    STANDARD,
    MINIMAL,
}

/**
 * The choices stored at one layer. Null fields are unchosen at this layer and fall
 * through to the next one during resolution.
 */
data class PresentationProfileChoices(
    val imageQuality: ProfileImageQuality? = null,
    val landscapeBorder: ProfileBorder? = null,
    val portraitBorder: ProfileBorder? = null,
    val volumePercent: Int? = null,
    val muted: Boolean? = null,
    val controllerProfileId: String? = null,
) {
    init {
        require(volumePercent == null || volumePercent in 0..100) { "Volume must be within 0..100" }
        require(controllerProfileId == null || controllerProfileId.isNotBlank()) {
            "Controller profile id must not be blank"
        }
    }
}

/** The full stored profile set: one global default, per-system defaults, per-game overrides. */
data class GamePresentationProfiles(
    val global: PresentationProfileChoices = PresentationProfileChoices(),
    val perSystem: Map<String, PresentationProfileChoices> = emptyMap(),
    val perGame: Map<String, PresentationProfileChoices> = emptyMap(),
)

/** Which layer a resolved value came from — the traceability record for every field. */
enum class FieldSource {
    GAME,
    SYSTEM,
    GLOBAL,
    UNSET,
}

/** A resolved profile plus, for every field, the layer the user's choice came from. */
data class ResolvedPresentation(
    val choices: PresentationProfileChoices,
    val sources: Map<String, FieldSource>,
) {
    fun sourceOf(field: String): FieldSource = sources[field] ?: FieldSource.UNSET

    companion object {
        const val FIELD_IMAGE_QUALITY = "imageQuality"
        const val FIELD_LANDSCAPE_BORDER = "landscapeBorder"
        const val FIELD_PORTRAIT_BORDER = "portraitBorder"
        const val FIELD_VOLUME = "volumePercent"
        const val FIELD_MUTED = "muted"
        const val FIELD_CONTROLLER_PROFILE = "controllerProfileId"

        val FIELDS =
            listOf(
                FIELD_IMAGE_QUALITY,
                FIELD_LANDSCAPE_BORDER,
                FIELD_PORTRAIT_BORDER,
                FIELD_VOLUME,
                FIELD_MUTED,
                FIELD_CONTROLLER_PROFILE,
            )
    }
}

/**
 * Pure resolution: per-game override → per-system default → global default, field by
 * field. Read-only by construction — resolving a profile cannot change any stored
 * choice, and there is no code path here that applies anything to a host.
 */
object PresentationProfileResolver {
    fun resolve(
        profiles: GamePresentationProfiles,
        cartridgeId: String,
        systemId: String,
    ): ResolvedPresentation {
        val game = profiles.perGame[cartridgeId] ?: PresentationProfileChoices()
        val system = profiles.perSystem[systemId] ?: PresentationProfileChoices()
        val global = profiles.global

        fun <T> pick(
            field: String,
            fromGame: T?,
            fromSystem: T?,
            fromGlobal: T?,
            sources: MutableMap<String, FieldSource>,
        ): T? =
            when {
                fromGame != null -> {
                    sources[field] = FieldSource.GAME
                    fromGame
                }
                fromSystem != null -> {
                    sources[field] = FieldSource.SYSTEM
                    fromSystem
                }
                fromGlobal != null -> {
                    sources[field] = FieldSource.GLOBAL
                    fromGlobal
                }
                else -> {
                    sources[field] = FieldSource.UNSET
                    null
                }
            }

        val sources = mutableMapOf<String, FieldSource>()
        val choices =
            PresentationProfileChoices(
                imageQuality =
                    pick(
                        ResolvedPresentation.FIELD_IMAGE_QUALITY,
                        game.imageQuality,
                        system.imageQuality,
                        global.imageQuality,
                        sources,
                    ),
                landscapeBorder =
                    pick(
                        ResolvedPresentation.FIELD_LANDSCAPE_BORDER,
                        game.landscapeBorder,
                        system.landscapeBorder,
                        global.landscapeBorder,
                        sources,
                    ),
                portraitBorder =
                    pick(
                        ResolvedPresentation.FIELD_PORTRAIT_BORDER,
                        game.portraitBorder,
                        system.portraitBorder,
                        global.portraitBorder,
                        sources,
                    ),
                volumePercent =
                    pick(
                        ResolvedPresentation.FIELD_VOLUME,
                        game.volumePercent,
                        system.volumePercent,
                        global.volumePercent,
                        sources,
                    ),
                muted = pick(ResolvedPresentation.FIELD_MUTED, game.muted, system.muted, global.muted, sources),
                controllerProfileId =
                    pick(
                        ResolvedPresentation.FIELD_CONTROLLER_PROFILE,
                        game.controllerProfileId,
                        system.controllerProfileId,
                        global.controllerProfileId,
                        sources,
                    ),
            )
        return ResolvedPresentation(choices, sources)
    }
}

/**
 * Line-based codec for [GamePresentationProfiles], in the same family as
 * UnifiedSetupCodec: `key=value` lines, values stay escaped until after the raw
 * separator split, and decoding is total — malformed content returns null and the
 * caller falls back to the global default with a recovery state (never a crash).
 */
object PresentationProfileCodec {
    private const val VERSION = "v1"

    fun encode(profiles: GamePresentationProfiles): String {
        val lines = mutableListOf("version=$VERSION", "kind=presentation-profiles")
        lines += encodeLayer("global", "", profiles.global)
        profiles.perSystem.keys.sorted().forEach { systemId ->
            lines += encodeLayer("system", systemId, profiles.perSystem.getValue(systemId))
        }
        profiles.perGame.keys.sorted().forEach { cartridgeId ->
            lines += encodeLayer("game", cartridgeId, profiles.perGame.getValue(cartridgeId))
        }
        return lines.joinToString("\n")
    }

    fun decode(text: String?): GamePresentationProfiles? {
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        if (lines.firstOrNull() != "version=$VERSION") return null
        var kind: String? = null
        var global = PresentationProfileChoices()
        val perSystem = mutableMapOf<String, PresentationProfileChoices>()
        val perGame = mutableMapOf<String, PresentationProfileChoices>()
        for (line in lines.drop(1)) {
            val separator = line.indexOf('=')
            if (separator <= 0) return null
            val key = line.substring(0, separator)
            val raw = line.substring(separator + 1)
            when (key) {
                "kind" -> kind = unescape(raw)
                "choice" -> {
                    val parts = raw.split("|")
                    if (parts.size != 4) return null
                    val layer = parts[0]
                    val owner = unescape(parts[1])
                    val updated =
                        applyField(
                            when (layer) {
                                "global" -> global
                                "system" -> perSystem[owner] ?: return null
                                "game" -> perGame[owner] ?: return null
                                else -> return null
                            },
                            parts[2],
                            unescape(parts[3]),
                        ) ?: return null
                    when (layer) {
                        "global" -> global = updated
                        "system" -> perSystem[owner] = updated
                        "game" -> perGame[owner] = updated
                    }
                }
                "system", "game" -> {
                    val owner = unescape(raw)
                    if (owner.isBlank()) return null
                    val target = if (key == "system") perSystem else perGame
                    if (target.containsKey(owner)) return null
                    target[owner] = PresentationProfileChoices()
                }
                else -> return null
            }
        }
        if (kind != "presentation-profiles") return null
        return GamePresentationProfiles(global, perSystem, perGame)
    }

    private fun encodeLayer(
        layer: String,
        owner: String,
        choices: PresentationProfileChoices,
    ): List<String> {
        val lines = mutableListOf<String>()
        if (layer != "global") lines += "$layer=${escape(owner)}"

        fun field(
            name: String,
            value: String?,
        ) {
            if (value != null) lines += "choice=$layer|${escape(owner)}|$name|${escape(value)}"
        }
        field(ResolvedPresentation.FIELD_IMAGE_QUALITY, choices.imageQuality?.name)
        field(ResolvedPresentation.FIELD_LANDSCAPE_BORDER, choices.landscapeBorder?.name)
        field(ResolvedPresentation.FIELD_PORTRAIT_BORDER, choices.portraitBorder?.name)
        field(ResolvedPresentation.FIELD_VOLUME, choices.volumePercent?.toString())
        field(ResolvedPresentation.FIELD_MUTED, choices.muted?.toString())
        field(ResolvedPresentation.FIELD_CONTROLLER_PROFILE, choices.controllerProfileId)
        return lines
    }

    private fun applyField(
        choices: PresentationProfileChoices,
        field: String,
        value: String,
    ): PresentationProfileChoices? =
        when (field) {
            ResolvedPresentation.FIELD_IMAGE_QUALITY ->
                runCatching { choices.copy(imageQuality = ProfileImageQuality.valueOf(value)) }.getOrNull()
            ResolvedPresentation.FIELD_LANDSCAPE_BORDER ->
                runCatching { choices.copy(landscapeBorder = ProfileBorder.valueOf(value)) }.getOrNull()
            ResolvedPresentation.FIELD_PORTRAIT_BORDER ->
                runCatching { choices.copy(portraitBorder = ProfileBorder.valueOf(value)) }.getOrNull()
            ResolvedPresentation.FIELD_VOLUME ->
                value.toIntOrNull()?.takeIf { it in 0..100 }?.let { choices.copy(volumePercent = it) }
            ResolvedPresentation.FIELD_MUTED ->
                when (value) {
                    "true" -> choices.copy(muted = true)
                    "false" -> choices.copy(muted = false)
                    else -> null
                }
            ResolvedPresentation.FIELD_CONTROLLER_PROFILE ->
                value.takeIf { it.isNotBlank() }?.let { choices.copy(controllerProfileId = it) }
            else -> null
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
}
