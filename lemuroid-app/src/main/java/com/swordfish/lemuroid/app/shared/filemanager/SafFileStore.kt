package com.swordfish.lemuroid.app.shared.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * FM-01 Android storage layer: a [FileStore] over the Storage Access
 * Framework. CI-GATED: this file is written against the SAF/DocumentFile APIs
 * used elsewhere in this codebase (e.g. VaultSourceBrowser) but cannot be
 * compiled in the local lane environment (no Android SDK); it is verified by
 * the PR build, not by the local harness.
 *
 * Rules honoured here:
 * - Locations are user-granted tree URIs (persisted via
 *   takePersistableUriPermission by the hosting flow before registration) or
 *   the app-private directory. No unrestricted filesystem access and no
 *   hard-coded device paths: the core only ever sees opaque location ids and
 *   provider-relative paths.
 * - Engine-managed virtual storage is NOT exposed here; it reaches the File
 *   Manager only through engine adapters implementing [FileStore] themselves.
 * - Rename is same-directory only, which is exactly what the engine's staged
 *   commit (staging sibling -> final name) and rename operation require.
 */
class SafFileStore(
    context: Context,
) : FileStore {
    private val app = context.applicationContext
    private val roots = mutableMapOf<String, RootLocation>()

    private data class RootLocation(
        val info: StorageLocation,
        val root: DocumentFile,
        val backingFile: File?,
    )

    /** Registers a user-selected tree. The caller must already hold a persisted read (and, for writes, write) grant. */
    fun registerTree(
        locationId: String,
        displayName: String,
        treeUri: Uri,
        writable: Boolean,
    ) {
        val root = DocumentFile.fromTreeUri(app, treeUri) ?: return
        val persisted = app.contentResolver.persistedUriPermissions.firstOrNull { it.uri == treeUri }
        val readable = persisted?.isReadPermission == true && root.canRead()
        val canWrite = writable && persisted?.isWritePermission == true && root.canWrite()
        roots[locationId] =
            RootLocation(
                StorageLocation(locationId, displayName, StorageKind.USER_SELECTED, readable, canWrite),
                root,
                null,
            )
    }

    /** Registers the app-managed private storage root. */
    fun registerAppPrivate(
        locationId: String,
        displayName: String,
        directory: File,
    ) {
        val root = DocumentFile.fromFile(directory)
        roots[locationId] =
            RootLocation(
                StorageLocation(locationId, displayName, StorageKind.APP_PRIVATE, readable = true, writable = true),
                root,
                directory,
            )
    }

    override fun location(locationId: String): StorageLocation? {
        val entry = roots[locationId] ?: return null
        val available = entry.backingFile?.usableSpace?.takeIf { it > 0 }
        return entry.info.copy(availableBytes = available)
    }

    override fun list(
        locationId: String,
        path: String,
    ): List<FileNode>? {
        val dir = resolve(locationId, path) ?: return null
        if (!dir.isDirectory) return null
        return dir.listFiles().map { child ->
            FileNode(
                locationId = locationId,
                path = join(path, child.name ?: ""),
                name = child.name ?: "",
                isDirectory = child.isDirectory,
                sizeBytes = if (child.isDirectory) 0L else child.length(),
                lastModifiedMs = child.lastModified(),
            )
        }
    }

    override fun stat(
        locationId: String,
        path: String,
    ): FileNode? {
        val file = resolve(locationId, path) ?: return null
        if (!file.exists()) return null
        return FileNode(
            locationId = locationId,
            path = path,
            name = file.name ?: path.substringAfterLast('/'),
            isDirectory = file.isDirectory,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            lastModifiedMs = file.lastModified(),
        )
    }

    /** The selected source remains provider-owned; SafeSave reads and stages it itself. */
    fun selectedDocumentUri(node: FileNode): Uri? {
        if (location(node.locationId)?.kind != StorageKind.USER_SELECTED) return null
        val current = stat(node.locationId, node.path) ?: return null
        if (current != node || current.isDirectory) return null
        return resolve(node.locationId, node.path)?.takeIf { it.canRead() }?.uri
    }

    override fun openInput(
        locationId: String,
        path: String,
    ): InputStream? {
        val file = resolve(locationId, path) ?: return null
        if (!file.isFile) return null
        return app.contentResolver.openInputStream(file.uri)
    }

    override fun openOutput(
        locationId: String,
        path: String,
    ): OutputStream? {
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parent = resolve(locationId, parentPath) ?: return null
        val existing = parent.findFile(name)
        val target =
            existing ?: parent.createFile("application/octet-stream", name) ?: return null
        return app.contentResolver.openOutputStream(target.uri, "wt")
    }

    override fun createDirectory(
        locationId: String,
        path: String,
    ): Boolean {
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parent = resolve(locationId, parentPath) ?: return false
        if (parent.findFile(name) != null) return false
        return parent.createDirectory(name) != null
    }

    override fun delete(
        locationId: String,
        path: String,
    ): Boolean {
        val file = resolve(locationId, path) ?: return false
        return file.delete()
    }

    override fun rename(
        locationId: String,
        fromPath: String,
        toPath: String,
    ): Boolean {
        if (fromPath.substringBeforeLast('/', "") != toPath.substringBeforeLast('/', "")) return false
        val file = resolve(locationId, fromPath) ?: return false
        return file.renameTo(toPath.substringAfterLast('/'))
    }

    private fun resolve(
        locationId: String,
        path: String,
    ): DocumentFile? {
        var current = roots[locationId]?.root ?: return null
        if (path.isEmpty()) return current
        for (segment in path.split('/')) {
            if (segment.isEmpty()) continue
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    private fun join(
        parent: String,
        name: String,
    ): String = if (parent.isEmpty()) name else "$parent/$name"
}
