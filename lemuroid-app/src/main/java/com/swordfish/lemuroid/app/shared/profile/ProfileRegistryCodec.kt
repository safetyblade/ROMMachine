package com.swordfish.lemuroid.app.shared.profile

// B2-09 Profile Manager: the registry codec. A small line-based format (no JSON
// dependency in the pure core), versioned, with strict decoding: any malformed
// line, unknown version, duplicate id, dangling active id or invariant breach
// makes decode return null so the store can fall back instead of trusting a
// corrupt registry. Field values escape backslash, newline and the separators.

object ProfileRegistryCodec {
    const val VERSION = 1

    private const val HEADER = "cartdeck-profiles"
    private const val FIELD_SEPARATOR = '\t'
    private const val LIST_SEPARATOR = ','

    fun encode(state: ProfileRegistryState): String {
        val builder = StringBuilder()
        builder
            .append(HEADER)
            .append(FIELD_SEPARATOR)
            .append(VERSION)
            .append('\n')
        builder
            .append("active")
            .append(FIELD_SEPARATOR)
            .append(escape(state.activeProfileId ?: ""))
            .append('\n')
        for (profile in state.profiles) {
            builder
                .append("profile")
                .append(FIELD_SEPARATOR)
                .append(escape(profile.profileId))
                .append(FIELD_SEPARATOR)
                .append(escape(profile.displayName))
                .append(FIELD_SEPARATOR)
                .append(profile.kind.name)
                .append(FIELD_SEPARATOR)
                .append(if (profile.archived) "1" else "0")
                .append(FIELD_SEPARATOR)
                .append(profile.createdAt)
                .append(FIELD_SEPARATOR)
                .append(profile.dataRefs.sorted().joinToString(LIST_SEPARATOR.toString()) { escape(it) })
                .append('\n')
        }
        return builder.toString()
    }

    /** Returns null on any corruption; never returns a partially trusted state. */
    fun decode(text: String): ProfileRegistryState? {
        val lines = text.split('\n').filter { it.isNotEmpty() }
        if (lines.size < 2) return null
        val header = lines[0].split(FIELD_SEPARATOR)
        if (header.size != 2 || header[0] != HEADER || header[1].toIntOrNull() != VERSION) return null
        val activeFields = lines[1].split(FIELD_SEPARATOR)
        if (activeFields.size != 2 || activeFields[0] != "active") return null
        val activeId = unescape(activeFields[1]).takeIf { it.isNotEmpty() }
        val profiles = mutableListOf<ManagedProfile>()
        for (line in lines.drop(2)) {
            val fields = line.split(FIELD_SEPARATOR)
            if (fields.size != 7 || fields[0] != "profile") return null
            val kind = runCatching { ProfileKind.valueOf(fields[3]) }.getOrNull() ?: return null
            val archived =
                when (fields[4]) {
                    "0" -> false
                    "1" -> true
                    else -> return null
                }
            val createdAt = fields[5].toLongOrNull() ?: return null
            val refs =
                if (fields[6].isEmpty()) {
                    emptySet()
                } else {
                    splitEscaped(fields[6]).map { unescape(it) }.toSet()
                }
            profiles +=
                ManagedProfile(
                    profileId = unescape(fields[1]),
                    displayName = unescape(fields[2]),
                    kind = kind,
                    archived = archived,
                    dataRefs = refs,
                    createdAt = createdAt,
                )
        }
        if (profiles.isEmpty()) return null
        if (profiles.map { it.profileId }.toSet().size != profiles.size) return null
        if (profiles.any { it.profileId.isBlank() || it.displayName.isBlank() }) return null
        val active = activeId?.let { id -> profiles.firstOrNull { it.profileId == id } } ?: return null
        if (active.archived) return null
        return ProfileRegistryState(profiles, activeId)
    }

    /** Splits on [LIST_SEPARATOR] occurrences that are not backslash-escaped, keeping escapes for [unescape]. */
    private fun splitEscaped(value: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0
        while (index < value.length) {
            val char = value[index]
            when {
                char == '\\' && index + 1 < value.length -> {
                    current.append(char).append(value[index + 1])
                    index += 2
                }
                char == LIST_SEPARATOR -> {
                    parts += current.toString()
                    current.clear()
                    index++
                }
                else -> {
                    current.append(char)
                    index++
                }
            }
        }
        parts += current.toString()
        return parts
    }

    private fun escape(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\t", "\\t")
            .replace(",", "\\,")

    private fun unescape(value: String): String {
        val builder = StringBuilder()
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '\\' && index + 1 < value.length) {
                builder.append(
                    when (value[index + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        ',' -> ','
                        '\\' -> '\\'
                        else -> value[index + 1]
                    },
                )
                index += 2
            } else {
                builder.append(char)
                index++
            }
        }
        return builder.toString()
    }
}
