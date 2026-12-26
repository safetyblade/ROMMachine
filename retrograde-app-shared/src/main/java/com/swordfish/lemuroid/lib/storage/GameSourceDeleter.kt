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

/**
 * PREP-10 Step 2 (re-scoped): non-destructive pre-flight for [GameSourceDeleter].
 * Answers "could delete(uri) succeed right now?" without mutating anything, so the
 * delete flow can explain a refusal (grouped media, missing SAF write grant) before
 * any attempt. The probe never weakens the verified-gone contract of delete().
 */
fun interface GameSourceDeleteProbe {
    fun canDelete(uri: Uri): Boolean
}

/** Android probe mirroring the SAF/plain-file checks in [AndroidGameSourceDeleter]. */
class AndroidGameSourceDeleteProbe(
    private val context: Context,
) : GameSourceDeleteProbe {
    override fun canDelete(uri: Uri): Boolean =
        when (uri.scheme) {
            "file" -> {
                val path = uri.path ?: return false
                val target = File(path)
                runCatching {
                    if (target.absoluteFile != target.canonicalFile) return@runCatching false
                    val source = target.toPath()
                    Files.notExists(source, LinkOption.NOFOLLOW_LINKS) ||
                        Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)
                }.getOrDefault(false)
            }
            "content" ->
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
                    val columns =
                        arrayOf(
                            DocumentsContract.Document.COLUMN_FLAGS,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                        )
                    context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                        cursor.moveToFirst() &&
                            cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0 &&
                            cursor.getString(1) != DocumentsContract.Document.MIME_TYPE_DIR
                    } == true
                }.getOrDefault(false)
            else -> false
        }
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
                    cursor.moveToFirst() &&
                        cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0 &&
                        cursor.getString(1) != DocumentsContract.Document.MIME_TYPE_DIR
                } == true
            deletable && DocumentsContract.deleteDocument(context.contentResolver, uri) &&
                try {
                    context.contentResolver.query(
                        uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                        null, null, null,
                    )?.use { !it.moveToFirst() } == true
                } catch (_: java.io.FileNotFoundException) {
                    true
                }
        }.getOrDefault(false)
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
                target.delete() &&
                Files.notExists(source, LinkOption.NOFOLLOW_LINKS)
        }.getOrDefault(false)
    }
}
