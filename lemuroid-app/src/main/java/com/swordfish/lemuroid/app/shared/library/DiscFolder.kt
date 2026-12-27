package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.storage.verifiedParent
import java.io.File

/** A complete, fresh sibling enumeration. An empty provider response is never proof of absence. */
internal class DiscFolder private constructor(val entries: List<Pair<String, Uri>>) {
    fun track(
        name: String,
        expected: Uri,
    ): Boolean {
        val matches = entries.filter { it.first.equals(name, true) }
        if (matches.isEmpty()) {
            check(entries.none { same(it.second, expected) }) { "Track renamed. Refresh before deleting." }
            return false
        }
        check(matches.size == 1 && matches.single().first == name && same(matches.single().second, expected)) {
            "Track identity changed. Inspect the disc folder before retrying."
        }
        return true
    }

    fun checkOtherOwners(
        context: Context,
        source: Uri,
        targets: List<String>,
    ) {
        for ((name, uri) in entries) {
            if (same(uri, source) || name.substringAfterLast('.').lowercase() !in setOf("cue", "gdi", "m3u")) continue
            val refs = DiscReferences.parse(name, readDescriptor(context, uri))
            check(refs != null && refs.none { ref -> targets.any { it.equals(ref, true) } }) {
                "Another disc or playlist may use these files. Keep the files and remove only the library entry."
            }
        }
    }

    companion object {
        private fun same(
            a: Uri,
            b: Uri,
        ) = CartridgeSourceMatch.sameDocument(a.toString(), b.toString())

        fun inspect(
            context: Context,
            source: Uri,
            name: String,
        ): DiscFolder {
            val message = "Cannot verify the full disc folder. Restore access or reconnect the drive."
            val files = mutableListOf<Pair<String, Uri>>()
            if (source.scheme == "file") {
                val file = File(requireNotNull(source.path))
                check(file.canonicalFile == file && file.isFile) { message }
                val children = checkNotNull(file.parentFile?.listFiles()) { message }
                for (child in children) files += child.name to Uri.fromFile(child)
            } else {
                check(source.scheme == "content" && DocumentsContract.isTreeUri(source)) { message }
                val resolver = context.contentResolver
                val id = DocumentsContract.getDocumentId(source)
                val parent = checkNotNull(verifiedParent(resolver, source, id)) { message }
                val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID)
                checkNotNull(resolver.query(parent, columns, null, null, null)) { message }.use { cursor ->
                    val title = cursor.getColumnIndexOrThrow(columns[0])
                    val key = cursor.getColumnIndexOrThrow(columns[1])
                    while (cursor.moveToNext()) {
                        val child = DocumentsContract.buildDocumentUriUsingTree(source, cursor.getString(key))
                        files += checkNotNull(cursor.getString(title)) { message } to child
                    }
                    check(
                        cursor.position == cursor.count && !cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING) &&
                            !cursor.extras.containsKey(DocumentsContract.EXTRA_ERROR),
                    ) { message }
                }
            }
            return DiscFolder(files).also { check(it.track(name, source)) { message } }
        }

        fun readDescriptor(
            context: Context,
            uri: Uri,
        ): String {
            val stream = checkNotNull(context.contentResolver.openInputStream(uri)) { "Disc descriptor unavailable." }
            return stream.bufferedReader().use { reader ->
                val buffer = CharArray(65537)
                var size = 0
                while (size < buffer.size) {
                    val count = reader.read(buffer, size, buffer.size - size)
                    if (count < 0) break
                    check(count > 0)
                    size += count
                }
                check(size in 1..65536) { "Invalid disc descriptor size. No files removed." }
                String(buffer, 0, size)
            }
        }
    }
}
