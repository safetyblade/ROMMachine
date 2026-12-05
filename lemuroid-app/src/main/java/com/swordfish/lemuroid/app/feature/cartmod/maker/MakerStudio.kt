package com.swordfish.lemuroid.app.feature.cartmod.maker

import kotlinx.serialization.Serializable

/**
 * B2-14 Maker Project Studio: the host-side studio layer over the MK-N01 contract
 * ([MakerProjectContract]) and the deterministic packer ([MakerDeterministicPacker]).
 * One genre-neutral product: project lifecycle, packaging at host level, and a package
 * receipt history per project. No native runtime or packer compilation lives here —
 * playable output is Codex ENG-05; the studio never waits on it.
 */

@Serializable
data class MakerPackageReceipt(
    val projectUuid: String,
    val packageHash: String,
    val packagedAtMillis: Long,
    val gameIdentity: String,
    val entryCount: Int,
    val totalBytes: Int,
)

@Serializable
data class MakerStudioProject(
    val project: MakerProject,
    val targetSystem: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val archived: Boolean = false,
    val deletePending: Boolean = false,
    val packageHistory: List<MakerPackageReceipt> = emptyList(),
)

data class MakerStudioOutcome(
    val project: MakerStudioProject?,
    val errors: List<String>,
) {
    val succeeded: Boolean get() = errors.isEmpty()
}

data class MakerPackageOutcome(
    val receipt: MakerPackageReceipt?,
    val errors: List<String>,
) {
    val succeeded: Boolean get() = errors.isEmpty()
}

class MakerStudio(
    initial: List<MakerStudioProject> = emptyList(),
) {
    private val projectsByUuid = initial.associateBy { it.project.uuid }.toMutableMap()

    fun projects(): List<MakerStudioProject> = projectsByUuid.values.sortedBy { it.createdAtMillis }

    fun open(uuid: String): MakerStudioProject? = projectsByUuid[uuid]

    fun create(
        title: String,
        gridWidth: Int,
        gridHeight: Int,
        targetSystem: String,
        newUuid: String,
        nowMillis: Long,
    ): MakerStudioOutcome {
        if (newUuid in projectsByUuid) return MakerStudioOutcome(null, listOf("uuid: already in use"))
        val candidate =
            MakerProjectContract.newProject(newUuid, title, gridWidth, gridHeight).copy(targets = listOf(targetSystem))
        val errors = MakerProjectContract.validate(candidate)
        if (errors.isNotEmpty()) return MakerStudioOutcome(null, errors)
        val created =
            MakerStudioProject(
                project = candidate,
                targetSystem = targetSystem,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis,
            )
        projectsByUuid[newUuid] = created
        return MakerStudioOutcome(created, emptyList())
    }

    fun rename(
        uuid: String,
        newTitle: String,
        nowMillis: Long,
    ): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        val candidate = current.project.copy(title = newTitle)
        val errors = MakerProjectContract.validate(candidate)
        if (errors.isNotEmpty()) return MakerStudioOutcome(null, errors)
        val renamed = current.copy(project = candidate, updatedAtMillis = nowMillis)
        projectsByUuid[uuid] = renamed
        return MakerStudioOutcome(renamed, emptyList())
    }

    /** A duplicate always receives the caller-supplied fresh identity; receipts stay with the original. */
    fun duplicate(
        uuid: String,
        newUuid: String,
        nowMillis: Long,
    ): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        if (newUuid in projectsByUuid) return MakerStudioOutcome(null, listOf("uuid: already in use"))
        val copy =
            MakerStudioProject(
                project = current.project.copy(uuid = newUuid),
                targetSystem = current.targetSystem,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis,
            )
        val errors = MakerProjectContract.validate(copy.project)
        if (errors.isNotEmpty()) return MakerStudioOutcome(null, errors)
        projectsByUuid[newUuid] = copy
        return MakerStudioOutcome(copy, emptyList())
    }

    fun setArchived(
        uuid: String,
        archived: Boolean,
        nowMillis: Long,
    ): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        val updated = current.copy(archived = archived, updatedAtMillis = nowMillis)
        projectsByUuid[uuid] = updated
        return MakerStudioOutcome(updated, emptyList())
    }

    /** Delete is two-step: the model must carry the explicit confirmation state first. */
    fun requestDelete(uuid: String): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        val updated = current.copy(deletePending = true)
        projectsByUuid[uuid] = updated
        return MakerStudioOutcome(updated, emptyList())
    }

    fun cancelDelete(uuid: String): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        val updated = current.copy(deletePending = false)
        projectsByUuid[uuid] = updated
        return MakerStudioOutcome(updated, emptyList())
    }

    /** Removes only this project and its own receipts; other projects are never touched. */
    fun delete(uuid: String): MakerStudioOutcome {
        val current = projectsByUuid[uuid] ?: return MakerStudioOutcome(null, listOf(NOT_FOUND))
        if (!current.deletePending) return MakerStudioOutcome(null, listOf("delete: not confirmed"))
        projectsByUuid.remove(uuid)
        return MakerStudioOutcome(current, emptyList())
    }

    /**
     * Host-level packaging flow: contract validation first — a failing project cannot be
     * packaged and the contract's failures are surfaced verbatim — then the deterministic
     * packer over the project's canonical encoding, then a receipt in the project's history.
     */
    fun packageProject(
        uuid: String,
        gameIdentity: String,
        nowMillis: Long,
    ): MakerPackageOutcome {
        val current = projectsByUuid[uuid] ?: return MakerPackageOutcome(null, listOf(NOT_FOUND))
        val errors = MakerProjectContract.validate(current.project)
        if (errors.isNotEmpty()) return MakerPackageOutcome(null, errors)
        val entries =
            listOf(
                PackEntry(ENTRY_PROJECT, MakerStudioCodec.encodeProject(current.project)),
                PackEntry(ENTRY_RULES, MakerStudioCodec.encodeRules(current.project.rules)),
            )
        val (_, manifest) = MakerDeterministicPacker.pack(entries)
        val receipt =
            MakerPackageReceipt(
                projectUuid = uuid,
                packageHash = manifest.payloadSha256,
                packagedAtMillis = nowMillis,
                gameIdentity = gameIdentity,
                entryCount = manifest.entries.size,
                totalBytes = manifest.totalBytes,
            )
        projectsByUuid[uuid] = current.copy(packageHistory = current.packageHistory + receipt)
        return MakerPackageOutcome(receipt, emptyList())
    }

    companion object {
        const val NOT_FOUND = "project: not found"
        const val ENTRY_PROJECT = "project.txt"
        const val ENTRY_RULES = "rules.txt"
    }
}
