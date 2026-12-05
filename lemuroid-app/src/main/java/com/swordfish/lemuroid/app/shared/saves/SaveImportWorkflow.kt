package com.swordfish.lemuroid.app.shared.saves

import java.security.MessageDigest

/**
 * PREP-04 foundation: universal native save-import workflow, distinct from .cartsave
 * backup restoration. This is the reusable workflow layer only — format detection,
 * compatibility, preview, mandatory backup, staged validation, explicit overwrite
 * confirmation and rollback. It performs no native import and claims none: a console
 * adapter performs the staged write and reports its checksum back for validation.
 */

enum class SaveImportStage {
    SELECTED,
    DETECTED,
    PREVIEWED,
    BACKED_UP,
    STAGED,
    VALIDATED,
    COMMITTED,
    ROLLED_BACK,
    REJECTED,
}

data class SaveFormat(
    val id: String,
    val consoleId: String,
    val extensions: Set<String>,
    val magicPrefix: ByteArray?,
) {
    override fun equals(other: Any?): Boolean = other is SaveFormat && id == other.id && consoleId == other.consoleId

    override fun hashCode(): Int = id.hashCode() * 31 + consoleId.hashCode()
}

data class SaveCandidate(
    val fileName: String,
    val sizeBytes: Long,
    val header: ByteArray,
    val sha256: String,
)

data class ImportPreview(
    val format: SaveFormat,
    val targetCartridgeId: String,
    val targetProfileId: String,
    val willOverwrite: Boolean,
    val candidateSha256: String,
)

class SaveFormatRegistry(
    private val formats: List<SaveFormat>,
) {
    fun detect(candidate: SaveCandidate): SaveFormat? {
        val extension = candidate.fileName.substringAfterLast('.', "").lowercase()
        return formats.firstOrNull { format ->
            extension in format.extensions &&
                (format.magicPrefix == null || candidate.header.startsWith(format.magicPrefix))
        }
    }
}

fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

class SaveImportWorkflow(
    private val registry: SaveFormatRegistry,
    private val existingSaveSha256: () -> String?,
    private val stageWrite: (SaveCandidate) -> String,
) {
    var stage: SaveImportStage = SaveImportStage.SELECTED
        private set

    private var candidate: SaveCandidate? = null
    private var preview: ImportPreview? = null
    private var backupSha256: String? = null
    private var stagedSha256: String? = null

    fun detect(candidate: SaveCandidate): SaveFormat? {
        this.candidate = candidate
        val format = registry.detect(candidate)
        if (format == null) {
            stage = SaveImportStage.REJECTED
            return null
        }
        detectedFormat = format
        stage = SaveImportStage.DETECTED
        return format
    }

    private var detectedFormat: SaveFormat? = null

    fun preview(
        targetCartridgeId: String,
        targetProfileId: String,
        targetConsoleId: String,
    ): ImportPreview? {
        val format = detectedFormat ?: return null
        if (format.consoleId != targetConsoleId) {
            stage = SaveImportStage.REJECTED
            return null
        }
        val current = candidate ?: return null
        val result =
            ImportPreview(
                format = format,
                targetCartridgeId = targetCartridgeId,
                targetProfileId = targetProfileId,
                willOverwrite = existingSaveSha256() != null,
                candidateSha256 = current.sha256,
            )
        preview = result
        stage = SaveImportStage.PREVIEWED
        return result
    }

    /** Backup is mandatory when an existing save would be overwritten. */
    fun backupExisting(): Boolean {
        val current = preview ?: return false
        if (!current.willOverwrite) {
            stage = SaveImportStage.BACKED_UP
            return true
        }
        backupSha256 = existingSaveSha256() ?: return false
        stage = SaveImportStage.BACKED_UP
        return true
    }

    fun stageImport(): Boolean {
        if (stage != SaveImportStage.BACKED_UP) return false
        val current = candidate ?: return false
        stagedSha256 = stageWrite(current)
        stage = SaveImportStage.STAGED
        return true
    }

    fun validateStaged(): Boolean {
        if (stage != SaveImportStage.STAGED) return false
        val current = candidate ?: return false
        if (stagedSha256 != current.sha256) return false
        stage = SaveImportStage.VALIDATED
        return true
    }

    /** Overwrite requires the exact confirmation token for this candidate; never implicit. */
    fun commit(confirmationToken: String): Boolean {
        if (stage != SaveImportStage.VALIDATED) return false
        preview ?: return false
        if (confirmationToken != expectedToken()) return false
        stage = SaveImportStage.COMMITTED
        return true
    }

    fun expectedToken(): String = "OVERWRITE-" + (candidate?.sha256?.take(8) ?: "NONE")

    /** Rollback is available any time after backup; it restores the pre-import descriptor. */
    fun rollback(): String? {
        if (backupSha256 == null && preview?.willOverwrite == true) return null
        stage = SaveImportStage.ROLLED_BACK
        return backupSha256
    }
}
