package com.swordfish.lemuroid.lib.game

import java.io.FileNotFoundException

/** Use bounded categories in support receipts. Never echo a provider URI or local path. */
object MediaStageFailure {
    fun classify(error: Throwable): GameLoaderError.Staging {
        val detail = error.message.orEmpty()
        val (reason, guidance) =
            when {
                error is SecurityException -> "SOURCE_PERMISSION" to "Restore folder access and refresh the library."
                detail.startsWith("Archive member not found") ->
                    "ARCHIVE_MEMBER" to
                        "Missing archive member. Check the archive and refresh the library."
                error is FileNotFoundException -> "SOURCE_MISSING" to "Restore the game and refresh its folder."
                detail.contains("ENOSPC") || detail.startsWith("Insufficient free space") ->
                    "STAGE_SPACE" to "Free internal storage for the game copy and retry."
                detail.startsWith("Encrypted archive") -> "ARCHIVE_ENCRYPTED" to "Use an unencrypted ZIP or 7z archive."
                detail.startsWith(
                    "The 7z reader",
                ) -> "ARCHIVE_READER" to "The 7z reader is unavailable. Restore the app update."
                detail.startsWith("Incomplete ROM") || detail.startsWith("ROM file is empty") ->
                    "STAGE_LENGTH" to "The game copy was empty or incomplete. Check the original file and retry."
                else -> "MEDIA_STAGE" to "Check folder access, the game files and free space."
            }
        return GameLoaderError.Staging(reason, guidance)
    }
}
