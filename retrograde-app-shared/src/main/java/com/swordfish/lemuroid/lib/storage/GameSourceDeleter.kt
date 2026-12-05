package com.swordfish.lemuroid.lib.storage

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import timber.log.Timber
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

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

/** Deletes one regular file or one writable SAF document, without recursive removal. */
class AndroidGameSourceDeleter(
    context: Context,
    private val safDelete: (Uri) -> Boolean = { uri ->
        runCatching {
            if (!DocumentsContract.isDocumentUri(context, uri)) return@runCatching false
            val allowed =
                context.checkUriPermission(
                    uri,
                    Process.myPid(),
                    Process.myUid(),
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            if (allowed != PackageManager.PERMISSION_GRANTED) return@runCatching false
            val columns = arrayOf(DocumentsContract.Document.COLUMN_FLAGS, DocumentsContract.Document.COLUMN_MIME_TYPE)
            val deletable =
                context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                    cursor.moveToFirst() && cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0 &&
                        cursor.getString(1) != DocumentsContract.Document.MIME_TYPE_DIR
                } == true
            deletable && DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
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
        return runCatching {
            if (target.absoluteFile != target.canonicalFile) return@runCatching false
            val source = target.toPath()
            if (Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) return@runCatching true
            Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) &&
                target.delete() && Files.notExists(source, LinkOption.NOFOLLOW_LINKS)
        }.getOrDefault(false)
    }
}
