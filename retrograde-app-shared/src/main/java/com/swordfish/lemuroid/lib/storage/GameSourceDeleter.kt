package com.swordfish.lemuroid.lib.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import timber.log.Timber
import java.io.File

/**
 * Deletes the actual source file behind a library game URI.
 *
 * A permanent library delete must remove the source first: deleting only the
 * database row leaves the file in place and the next library scan re-adds the
 * game. Implementations return true only when the source is verifiably gone,
 * so callers can abort the rest of the delete when storage refuses.
 */
fun interface GameSourceDeleter {
    fun delete(uri: Uri): Boolean
}

/**
 * Platform route: plain files are deleted directly (recursively for the rare
 * directory-based game); SAF documents go through [DocumentsContract], which
 * succeeds only where the provider and the persisted grant allow writing.
 * Any refusal is reported as false — never as a partial success.
 */
class AndroidGameSourceDeleter(
    context: Context,
    private val safDelete: (Uri) -> Boolean = { uri ->
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            .getOrDefault(false)
    },
) : GameSourceDeleter {
    override fun delete(uri: Uri): Boolean =
        when (uri.scheme) {
            "file" -> deletePlainFile(uri)
            "content" -> safDelete(uri)
            else -> {
                Timber.w("Refusing to delete game source with unsupported scheme: %s", uri.scheme)
                false
            }
        }

    private fun deletePlainFile(uri: Uri): Boolean {
        val path = uri.path ?: return false
        val target = File(path)
        if (!target.exists()) return true
        // Never follow a symlink into deleting someone else's file or tree:
        // refuse when the game entry itself, or anything inside a
        // directory-based game, is a symbolic link.
        if (java.nio.file.Files
                .isSymbolicLink(target.toPath())
        ) {
            return false
        }
        if (target.isDirectory) {
            val containsSymlink =
                target.walkTopDown().any {
                    java.nio.file.Files
                        .isSymbolicLink(it.toPath())
                }
            if (containsSymlink) return false
            return target.deleteRecursively() && !target.exists()
        }
        return target.delete() && !target.exists()
    }
}
