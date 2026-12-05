package com.swordfish.lemuroid.app.feature.cartmod.maker

/** B2-14 project browser model: pure list / sort / search over studio contract metadata. */

enum class MakerProjectSort { NAME, UPDATED, TARGET_SYSTEM }

object MakerProjectBrowser {
    fun browse(
        projects: List<MakerStudioProject>,
        query: String = "",
        sort: MakerProjectSort = MakerProjectSort.UPDATED,
        includeArchived: Boolean = false,
    ): List<MakerStudioProject> {
        val needle = query.trim().lowercase()
        val visible =
            projects.filter { studioProject ->
                (includeArchived || !studioProject.archived) &&
                    (
                        needle.isEmpty() ||
                            studioProject.project.title
                                .lowercase()
                                .contains(needle) ||
                            studioProject.targetSystem.lowercase().contains(needle)
                    )
            }
        return when (sort) {
            MakerProjectSort.NAME ->
                visible.sortedWith(compareBy({ it.project.title.lowercase() }, { it.project.uuid }))
            MakerProjectSort.UPDATED ->
                visible.sortedWith(
                    compareByDescending<MakerStudioProject> { it.updatedAtMillis }.thenBy { it.project.uuid },
                )
            MakerProjectSort.TARGET_SYSTEM ->
                visible.sortedWith(compareBy({ it.targetSystem.lowercase() }, { it.project.title.lowercase() }))
        }
    }
}
