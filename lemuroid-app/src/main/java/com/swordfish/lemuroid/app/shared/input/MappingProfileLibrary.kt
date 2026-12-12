package com.swordfish.lemuroid.app.shared.input

/**
 * B2-04: named controller-mapping profiles on top of the PREP-01 [MappingEditorSession].
 *
 * A [MappingProfile] is a named, scoped set of assignments. The [MappingProfileLibrary]
 * owns the collection rules (create / rename / duplicate / delete / activate) as pure
 * logic over an immutable [MappingProfileLibraryState]; persistence is a separate layer
 * ([MappingProfileCodec] here, [MappingProfileStore] on Android) so a failed write can
 * never leave a half-updated library behind: callers swap state only after a successful
 * persist. Guards: profile names are unique (case-insensitive), names and ids are never
 * blank, and the active profile can never be deleted.
 */

data class MappingProfile(
    val id: String,
    val name: String,
    val scope: MappingScope,
    val assignments: List<InputAssignment>,
)

data class MappingProfileLibraryState(
    val profiles: List<MappingProfile>,
    val activeProfileId: String?,
) {
    fun profile(id: String): MappingProfile? = profiles.firstOrNull { it.id == id }

    fun activeProfile(): MappingProfile? = activeProfileId?.let { profile(it) }

    /** Copy with one profile's assignments replaced, or null when the profile is absent. */
    fun withAssignments(
        id: String,
        assignments: List<InputAssignment>,
    ): MappingProfileLibraryState? {
        if (profile(id) == null) return null
        return copy(
            profiles = profiles.map { if (it.id == id) it.copy(assignments = assignments.toList()) else it },
        )
    }

    companion object {
        /** Safe fallback used when persisted state is missing or corrupt. */
        fun default(defaults: List<InputAssignment> = emptyList()): MappingProfileLibraryState =
            MappingProfileLibraryState(
                profiles =
                    listOf(
                        MappingProfile(
                            id = DEFAULT_PROFILE_ID,
                            name = "Default",
                            scope = MappingScope.PHYSICAL_DEVICE_DEFAULT,
                            assignments = defaults.toList(),
                        ),
                    ),
                activeProfileId = DEFAULT_PROFILE_ID,
            )

        const val DEFAULT_PROFILE_ID = "default"
    }
}

sealed interface MappingLibraryOutcome {
    data class Updated(
        val state: MappingProfileLibraryState,
    ) : MappingLibraryOutcome

    data class Rejected(
        val reason: String,
    ) : MappingLibraryOutcome
}

/** Pure collection rules for named mapping profiles. Ids come from the injected factory. */
class MappingProfileLibrary(
    initial: MappingProfileLibraryState,
    private val idFactory: () -> String,
) {
    var state: MappingProfileLibraryState = initial
        private set

    fun create(
        name: String,
        scope: MappingScope,
        assignments: List<InputAssignment> = emptyList(),
    ): MappingLibraryOutcome {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return MappingLibraryOutcome.Rejected("Profile name is blank")
        if (nameTaken(trimmed, excludingId = null)) {
            return MappingLibraryOutcome.Rejected("A profile named \"$trimmed\" already exists")
        }
        val id = idFactory()
        if (id.isBlank() || state.profile(id) != null) {
            return MappingLibraryOutcome.Rejected("Profile id is unavailable")
        }
        val profile = MappingProfile(id, trimmed, scope, assignments.toList())
        return updated(state.copy(profiles = state.profiles + profile))
    }

    fun rename(
        id: String,
        newName: String,
    ): MappingLibraryOutcome {
        val profile = state.profile(id) ?: return MappingLibraryOutcome.Rejected("Profile not found")
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return MappingLibraryOutcome.Rejected("Profile name is blank")
        if (nameTaken(trimmed, excludingId = id)) {
            return MappingLibraryOutcome.Rejected("A profile named \"$trimmed\" already exists")
        }
        return updated(
            state.copy(
                profiles =
                    state.profiles.map {
                        if (it.id ==
                            id
                        ) {
                            profile.copy(name = trimmed)
                        } else {
                            it
                        }
                    },
            ),
        )
    }

    fun duplicate(id: String): MappingLibraryOutcome {
        val profile = state.profile(id) ?: return MappingLibraryOutcome.Rejected("Profile not found")
        val newId = idFactory()
        if (newId.isBlank() || state.profile(newId) != null) {
            return MappingLibraryOutcome.Rejected("Profile id is unavailable")
        }
        val copy =
            profile.copy(
                id = newId,
                name = uniqueCopyName(profile.name),
                assignments = profile.assignments.toList(),
            )
        return updated(state.copy(profiles = state.profiles + copy))
    }

    /** The active profile is protected: deleting it is rejected, never silently re-pointed. */
    fun delete(id: String): MappingLibraryOutcome {
        if (state.profile(id) == null) return MappingLibraryOutcome.Rejected("Profile not found")
        if (state.activeProfileId == id) {
            return MappingLibraryOutcome.Rejected("The active profile cannot be deleted")
        }
        return updated(state.copy(profiles = state.profiles.filterNot { it.id == id }))
    }

    fun activate(id: String): MappingLibraryOutcome {
        if (state.profile(id) == null) return MappingLibraryOutcome.Rejected("Profile not found")
        return updated(state.copy(activeProfileId = id))
    }

    /** Replaces one profile's assignments (the editor apply path); identity fields stay put. */
    fun replaceAssignments(
        id: String,
        assignments: List<InputAssignment>,
    ): MappingLibraryOutcome {
        val profile = state.profile(id) ?: return MappingLibraryOutcome.Rejected("Profile not found")
        return updated(
            state.copy(
                profiles =
                    state.profiles.map {
                        if (it.id ==
                            id
                        ) {
                            profile.copy(assignments = assignments.toList())
                        } else {
                            it
                        }
                    },
            ),
        )
    }

    /** Adopts [next] as the current state. Used by the editor flow after a successful persist. */
    fun adopt(next: MappingProfileLibraryState) {
        state = next
    }

    private fun updated(next: MappingProfileLibraryState): MappingLibraryOutcome {
        state = next
        return MappingLibraryOutcome.Updated(next)
    }

    private fun nameTaken(
        name: String,
        excludingId: String?,
    ): Boolean = state.profiles.any { it.id != excludingId && it.name.equals(name, ignoreCase = true) }

    private fun uniqueCopyName(name: String): String {
        var candidate = "$name copy"
        var suffix = 2
        while (nameTaken(candidate, excludingId = null)) {
            candidate = "$name copy $suffix"
            suffix++
        }
        return candidate
    }
}

/**
 * Line-based codec for [MappingProfileLibraryState], in the same family as
 * UnifiedSetupCodec: `key=value` lines, list values stay escaped until after the raw
 * separator split, and decoding is total — malformed content returns null and the
 * caller falls back to [MappingProfileLibraryState.default] (recovery, never a crash).
 */
object MappingProfileCodec {
    private const val VERSION = "v1"

    fun encode(state: MappingProfileLibraryState): String {
        val lines = mutableListOf("version=$VERSION", "kind=mapping-profiles")
        state.activeProfileId?.let { lines += "active=${escape(it)}" }
        state.profiles.forEach { profile ->
            lines += "profile=${escape(profile.id)}|${escape(profile.name)}|${profile.scope.name}"
            profile.assignments.sortedBy { it.consoleControl }.forEach { assignment ->
                lines +=
                    "assign=${escape(
                        profile.id,
                    )}|${escape(assignment.consoleControl)}|${escape(assignment.physicalInput)}"
            }
        }
        return lines.joinToString("\n")
    }

    fun decode(text: String?): MappingProfileLibraryState? {
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        if (lines.firstOrNull() != "version=$VERSION") return null
        var kind: String? = null
        var activeId: String? = null
        val profileOrder = mutableListOf<String>()
        val profiles = mutableMapOf<String, MappingProfile>()
        val assignments = mutableMapOf<String, MutableList<InputAssignment>>()
        for (line in lines.drop(1)) {
            val separator = line.indexOf('=')
            if (separator <= 0) return null
            val key = line.substring(0, separator)
            val raw = line.substring(separator + 1)
            when (key) {
                "kind" -> kind = unescape(raw)
                "active" -> activeId = unescape(raw)
                "profile" -> {
                    val parts = raw.split("|")
                    if (parts.size != 3) return null
                    val id = unescape(parts[0])
                    val scope = runCatching { MappingScope.valueOf(parts[2]) }.getOrNull() ?: return null
                    if (id.isBlank() || profiles.containsKey(id)) return null
                    profiles[id] = MappingProfile(id, unescape(parts[1]), scope, emptyList())
                    profileOrder += id
                }
                "assign" -> {
                    val parts = raw.split("|")
                    if (parts.size != 3) return null
                    val profileId = unescape(parts[0])
                    if (profileId !in profiles) return null
                    assignments.getOrPut(profileId) { mutableListOf() } +=
                        InputAssignment(unescape(parts[1]), unescape(parts[2]))
                }
                else -> return null
            }
        }
        if (kind != "mapping-profiles" || profiles.isEmpty()) return null
        if (activeId != null && activeId !in profiles) return null
        val decoded =
            profileOrder.map { id ->
                val profile = profiles.getValue(id)
                profile.copy(assignments = assignments[id].orEmpty().sortedBy { it.consoleControl })
            }
        return MappingProfileLibraryState(decoded, activeId)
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
