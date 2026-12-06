package com.swordfish.lemuroid.app.shared.input

/**
 * Named profiles are explicit templates for the existing physical mapping transaction.
 * Never read the global active-profile marker as runtime device authority.
 */
internal object MappingProfileTemplates {
    private const val PREFIX = "android-key:"

    fun snapshot(
        bindings: Map<Int, Int>,
        available: Set<Int>,
        targets: Set<Int>,
    ): List<InputAssignment> =
        bindings.entries
            .filter { (source, target) -> source in available && target in targets }
            .sortedBy { it.key }
            .map { (source, target) -> InputAssignment("$PREFIX$target", "$PREFIX$source") }

    /**
     * A template is only offered for the current scope and proven button inventory.
     * Preserve mappings outside the template. Refuse ambiguous keys or collisions;
     * the canonical editor remains the place to review and resolve assignments.
     */
    fun preview(
        profile: MappingProfile,
        scope: MappingScope,
        current: Map<Int, Int>,
        available: Set<Int>,
        targets: Set<Int>,
    ): Map<Int, Int>? {
        if (profile.scope != scope || profile.assignments.isEmpty()) return null
        val next = linkedMapOf<Int, Int>()
        for (assignment in profile.assignments) {
            val source = decode(assignment.physicalInput) ?: return null
            val target = decode(assignment.consoleControl) ?: return null
            if (source !in available || target !in targets) return null
            if (source in next || target in next.values) return null
            next[source] = target
        }
        val result = current + next
        if (next.values.any { target -> result.values.count { it == target } > 1 }) return null
        return result
    }

    private fun decode(value: String): Int? =
        value.takeIf { it.startsWith(PREFIX) }
            ?.removePrefix(PREFIX)?.toIntOrNull()
            ?.takeIf { "$PREFIX$it" == value }
}
