package com.swordfish.lemuroid.app.shared.library

import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

/**
 * Safe, actionable failure details for the library refresh snackbar.
 * Never display a raw SAF URI, ROM path, game title or provider exception.
 */
internal object LibraryRefreshFailure {
    const val FOLDER_ACCESS = "folder_access"
    const val FILE_READ = "file_read"
    const val SCAN_FAILURE = "scan_failure"

    fun code(
        error: Throwable,
        phase: String? = null,
    ): String {
        val causes = generateSequence(error) { it.cause }.take(8).toList()
        // A missing or denied individual disc is not evidence that the parent grant was revoked.
        if (phase in setOf("archive_expansion", "disc_identification", "metadata", "bios_import") &&
            causes.any { it is FileNotFoundException || it is SecurityException }
        ) {
            return FILE_READ
        }
        if (causes.any { it is SecurityException || it is FileNotFoundException }) return FOLDER_ACCESS

        val messages = causes.map { it.message.orEmpty().lowercase(Locale.US) }
        val folderError =
            messages.any { it.contains("rom folder") } ||
                messages.any { it.contains("permission denied") } ||
                messages.any { it.contains("document tree") } ||
                messages.any { it.contains("persisted permission") } ||
                messages.any { it.contains("cannot read the selected") }
        if (folderError) return FOLDER_ACCESS
        if (causes.any { it is IOException }) return FILE_READ
        return SCAN_FAILURE
    }

    fun protectedReport(
        runId: String,
        pairs: List<OwnershipPair>,
    ): String =
        "CARTDECK refresh report v2\nRun: $runId\nPhase: ownership_review\n" +
            "Protected: ${pairs.size}\nSources: ${pairs.classification()}\n" +
            "Recovery: Review matching cartridges in CARTVAULT → Game Library. Other games refreshed."

    fun report(
        runId: String,
        phase: String,
        error: Throwable,
    ): String =
        "CARTDECK refresh report v1\nRun: $runId\nPhase: $phase\nCategory: ${code(error, phase)}\n" +
            "Failure type: ${failureType(error)}\n" +
            ((error as? JournalFailure)?.conflicts?.takeIf { it.isNotBlank() }?.let { "Conflicts: $it\n" } ?: "") +
            "Recovery: ${recovery(error)}\n" +
            "No ROM names, paths, titles or provider messages included."

    private fun recovery(error: Throwable): String =
        when ((error as? JournalFailure)?.problem) {
            JournalProblem.LIVE_DUPLICATE, JournalProblem.RETIRED_CONFLICT, JournalProblem.DETACHED_CONFLICT ->
                "Indexing stopped before a new journal was written. Review ownership in CARTVAULT → Game Library."
            JournalProblem.OWNERSHIP_CHANGED -> "Protected registration changed. Keep the journal and contact Support."
            JournalProblem.DIRECTORY, JournalProblem.WRITE, JournalProblem.COMMIT ->
                "Check available internal storage before retrying refresh."
            else -> "Pending operations replay from committed database on next startup/refresh."
        }

    private fun failureType(error: Throwable): String {
        val causes = generateSequence(error) { it.cause }.take(8).toList()
        return when {
            error is JournalFailure -> "journal_" + error.problem.name.lowercase(Locale.US)
            causes.any { it is android.database.sqlite.SQLiteFullException } -> "database_full"
            causes.any { it is android.database.sqlite.SQLiteConstraintException } -> "database_constraint"
            causes.any { it is android.database.sqlite.SQLiteDatabaseCorruptException } -> "database_corrupt"
            causes.any { it is android.database.sqlite.SQLiteException } -> "database_access"
            causes.any { it is IllegalStateException } -> "invalid_state"
            causes.any { it is IllegalArgumentException } -> "invalid_record"
            causes.any { it is org.json.JSONException } -> "invalid_json"
            causes.any { it is SecurityException } -> "access_denied"
            causes.any { it is FileNotFoundException } -> "file_not_found"
            causes.any { it is IOException } -> "io_failure"
            else -> "other"
        }
    }

    fun userMessage(
        error: Throwable,
        phase: String? = null,
    ): String =
        if (error is JournalFailure) {
            when (error.problem) {
                JournalProblem.PENDING_REPLAY -> "An earlier refresh is pending. Restart CARTDECK and retry."
                JournalProblem.DIRECTORY, JournalProblem.WRITE, JournalProblem.COMMIT ->
                    "Could not save the refresh journal. Check free internal storage and retry."
                JournalProblem.OWNERSHIP_CHANGED -> "Ownership changed. Keep your files and send this report."
                else -> "Review cartridge ownership in CARTVAULT → Game Library. Keep both sources."
            }
        } else {
            when (code(error, phase)) {
                FOLDER_ACCESS ->
                    "ROM folder access changed. Re-select the parent ROMS folder in Settings and refresh."
                FILE_READ ->
                    "A ROM or disc could not be read. Existing entries are protected. Check the media and retry."
                else ->
                    "Library scan failed. Saved progress is protected; shelf recovery will retry. Check issue #115."
            }
        }
}
