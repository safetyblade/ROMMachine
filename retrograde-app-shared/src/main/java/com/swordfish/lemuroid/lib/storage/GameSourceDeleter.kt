package com.swordfish.lemuroid.lib.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.FileNotFoundException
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
                            Document.COLUMN_MIME_TYPE,
                            Document.COLUMN_DOCUMENT_ID,
                        )
                    context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                        if (cursor.count != 1 || !cursor.moveToFirst()) return@use false
                        val flags = cursor.getInt(cursor.getColumnIndexOrThrow(Document.COLUMN_FLAGS))
                        val type = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE))
                        val id = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID))
                        flags and Document.FLAG_SUPPORTS_DELETE != 0 &&
                            type != null && type != Document.MIME_TYPE_DIR && id == DocumentsContract.getDocumentId(uri)
                    } == true
                }.getOrDefault(false)
            else -> false
        }
}

enum class SourceRemoval(val guidance: String) {
    VERIFIED("Removed"),
    PERMISSION("Restore write access to the original folder in Storage Manager, then retry."),
    REFUSED("The provider refused deletion. Check file permissions or use Remove from library to keep the file."),
    PRESENT("The file is still listed. Check it in Files before retrying."),
    UNKNOWN("Deletion could not be verified. Check Files and refresh before trying again."),
}

/** Deletes one regular file or one writable SAF document, without recursive removal. */
class AndroidGameSourceDeleter(
    private val context: Context,
    private val safDelete: ((Uri) -> Boolean)? = null,
) : GameSourceDeleter {
    override fun delete(uri: Uri): Boolean = remove(uri) == SourceRemoval.VERIFIED

    fun remove(uri: Uri): SourceRemoval {
        if (uri.scheme == "content" && safDelete == null) {
            if (!AndroidGameSourceDeleteProbe(context).canDelete(uri)) return SourceRemoval.PERMISSION
            return verifyDocumentRemoval(context.contentResolver, uri)
        }
        val gone =
            when (uri.scheme) {
                "file" -> deletePlainFile(uri)
                "content" -> safDelete?.invoke(uri) == true
                else -> false
            }
        return if (gone) SourceRemoval.VERIFIED else SourceRemoval.REFUSED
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

// Some DocumentsProviders return a null cursor or revoke the leaf grant on deletion.
// A null result alone never proves absence. Verify the exact opaque ID, never its display name.
private fun membership(
    resolver: ContentResolver,
    children: Uri,
    id: String,
): Boolean? =
    runCatching {
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.isNull(column)) return@use null
                if (cursor.getString(column) == id) found = true
            }
            val extras = cursor.extras
            when {
                extras.getBoolean(DocumentsContract.EXTRA_LOADING) -> null
                extras.containsKey(DocumentsContract.EXTRA_ERROR) -> null
                cursor.position != cursor.count -> null
                else -> found
            }
        }
    }.getOrNull()

private fun verifiedParent(
    resolver: ContentResolver,
    uri: Uri,
    id: String,
): Uri? {
    if (!DocumentsContract.isTreeUri(uri)) return null
    val root = DocumentsContract.getTreeDocumentId(uri)
    val path =
        runCatching {
            DocumentsContract.findDocumentPath(resolver, uri)?.path
        }.getOrNull()
    val parent =
        if (path != null && path.size >= 2 && path.first() == root && path.last() == id) {
            path[path.lastIndex - 1]
        } else if (uri.authority == "com.android.externalstorage.documents" && id.startsWith("$root/")) {
            id.substringBeforeLast('/')
        } else {
            root
        }
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, parent)
    return children.takeIf { membership(resolver, it, id) == true }
}

internal fun verifyDocumentRemoval(
    resolver: ContentResolver,
    uri: Uri,
): SourceRemoval {
    val id = DocumentsContract.getDocumentId(uri)
    val children = verifiedParent(resolver, uri, id)
    val accepted =
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: SecurityException) {
            return SourceRemoval.PERMISSION
        } catch (_: Exception) {
            return SourceRemoval.UNKNOWN
        }
    if (!accepted) return SourceRemoval.REFUSED
    val present =
        try {
            resolver.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { cursor ->
                val extras = cursor.extras
                when {
                    cursor.moveToFirst() -> true
                    extras.getBoolean(DocumentsContract.EXTRA_LOADING) -> null
                    extras.containsKey(DocumentsContract.EXTRA_ERROR) -> null
                    else -> false
                }
            }
        } catch (_: FileNotFoundException) {
            false
        } catch (_: Exception) {
            null
        }
    if (present == true) return SourceRemoval.PRESENT
    if (children != null) {
        when (membership(resolver, children, id)) {
            true -> return SourceRemoval.PRESENT
            false -> return SourceRemoval.VERIFIED
            null -> return SourceRemoval.UNKNOWN
        }
    }
    return if (present == false) SourceRemoval.VERIFIED else SourceRemoval.UNKNOWN
}
