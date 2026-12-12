package com.swordfish.lemuroid.app.shared.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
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
    private val roots = java.util.concurrent.ConcurrentHashMap<String, RootLocation>()

    @Volatile
    private var protectedSources: Set<String> = emptySet()

    /** Set from the current Room inventory under the library refresh lock. */
    fun protectIndexedSources(sources: Set<String>) {
        protectedSources = sources.toSet()
    }

    fun containsIndexedSource(node: FileNode): Boolean {
        val file = resolve(node.locationId, node.path) ?: return true
        return protectedTree(file)
    }

    private fun protectedTree(file: DocumentFile): Boolean {
        if (protectedSources.isEmpty()) return false
        val queue = ArrayDeque<DocumentFile>()
        queue.add(file)
        var examined = 0
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (++examined > 10000) return true
            if (protectedSources.any { CartridgeSourceMatch.sameDocument(it, current.uri.toString()) }) return true
            if (current.isDirectory) {
                val children = runCatching { current.listFiles() }.getOrNull() ?: return true
                if (children.size > 10000 - queue.size) return true
                children.forEach { queue.add(it) }
            }
        }
        return false
    }

    private data class RootLocation(
        val info: StorageLocation,
        val root: DocumentFile,
        val backingFile: File?,
        val treeUri: Uri? = null,
    )

    /** Registers a user-selected tree. The caller must already hold a persisted read (and, for writes, write) grant. */
    fun registerTree(
        locationId: String,
        displayName: String,
        treeUri: Uri,
        writable: Boolean,
    ) {
        val root = runCatching { DocumentFile.fromTreeUri(app, treeUri) }.getOrNull() ?: return
        val persisted =
            runCatching { app.contentResolver.persistedUriPermissions.firstOrNull { it.uri == treeUri } }.getOrNull()
        val readable = persisted?.isReadPermission == true && runCatching { root.canRead() }.getOrDefault(false)
        val canWrite =
            writable && persisted?.isWritePermission == true && runCatching { root.canWrite() }.getOrDefault(false)
        roots[locationId] =
            RootLocation(
                StorageLocation(locationId, displayName, StorageKind.USER_SELECTED, readable, canWrite),
                root,
                null,
                treeUri,
            )
    }

    /** Registers the app-managed private storage root. */
    fun registerAppPrivate(
        locationId: String,
        displayName: String,
        directory: File,
    ) {
        val canonical =
            runCatching {
                if (!directory.exists()) directory.mkdirs()
                directory.canonicalFile
            }.getOrNull()
        require(canonical != null && canonical.isDirectory) {
            "App-private file workspace is unavailable"
        }
        val root = DocumentFile.fromFile(canonical)
        roots[locationId] =
            RootLocation(
                StorageLocation(locationId, displayName, StorageKind.APP_PRIVATE, readable = true, writable = true),
                root,
                canonical,
            )
    }

    /** Removes a File Manager entry without revoking a grant used by the library scanner. */
    fun forgetLocation(locationId: String): Boolean {
        val entry = roots[locationId] ?: return false
        if (entry.treeUri == null) return false
        return roots.remove(locationId, entry)
    }

    fun locations(): List<StorageLocation> =
        roots.keys.mapNotNull(::location).sortedWith(
            compareBy({ it.kind != StorageKind.APP_PRIVATE }, { it.displayName }),
        )

    override fun location(locationId: String): StorageLocation? {
        val entry = roots[locationId] ?: return null
        val available = runCatching { entry.backingFile?.usableSpace?.takeIf { it > 0 } }.getOrNull()
        val tree = entry.treeUri ?: return entry.info.copy(availableBytes = available)
        val grant =
            runCatching { app.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree } }.getOrNull()
        val readable = grant?.isReadPermission == true && runCatching { entry.root.canRead() }.getOrDefault(false)
        val writable =
            readable && grant?.isWritePermission == true && entry.info.writable &&
                runCatching { entry.root.canWrite() }.getOrDefault(false)
        return entry.info.copy(
            readable = readable,
            writable = writable,
            availableBytes = available,
        )
    }

    override fun sameFile(
        firstLocation: String,
        firstPath: String,
        secondLocation: String,
        secondPath: String,
    ): Boolean {
        if (firstLocation == secondLocation && firstPath == secondPath) return true
        val first = resolve(firstLocation, firstPath) ?: return false
        val second = resolve(secondLocation, secondPath) ?: return false

        fun identity(file: DocumentFile): String =
            if (file.uri.scheme == "content") {
                file.uri.authority + ":" + android.provider.DocumentsContract.getDocumentId(file.uri)
            } else {
                file.uri.path.orEmpty()
            }
        return runCatching { identity(first) == identity(second) }.getOrDefault(false)
    }

    override fun list(
        locationId: String,
        path: String,
    ): List<FileNode>? {
        val dir = resolve(locationId, path) ?: return null
        if (!runCatching { dir.isDirectory }.getOrDefault(false)) return null
        val children = runCatching { dir.listFiles().toList() }.getOrNull() ?: return null
        val duplicates = children.groupingBy { runCatching { it.name }.getOrNull() }.eachCount()
        val localRoot = roots[locationId]?.backingFile
        return children.filter { child ->
            val name = runCatching { child.name }.getOrNull() ?: return@filter false
            if (!validSegment(name) || duplicates[name] != 1) return@filter false
            if (localRoot == null) return@filter true
            val local = File(localRoot, join(path, name))
            runCatching { local == local.canonicalFile }.getOrDefault(false)
        }.map { child ->
            val name = runCatching { child.name }.getOrNull().orEmpty()
            val isDir = runCatching { child.isDirectory }.getOrDefault(false)
            FileNode(
                locationId = locationId,
                path = join(path, name),
                name = name,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else runCatching { child.length() }.getOrDefault(0L),
                lastModifiedMs = runCatching { child.lastModified() }.getOrDefault(0L),
            )
        }
    }

    override fun stat(
        locationId: String,
        path: String,
    ): FileNode? {
        val file = resolve(locationId, path) ?: return null
        if (!runCatching { file.exists() }.getOrDefault(false)) return null
        val isDir = runCatching { file.isDirectory }.getOrDefault(false)
        return FileNode(
            locationId = locationId,
            path = path,
            name = runCatching { file.name }.getOrNull() ?: path.substringAfterLast('/'),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else runCatching { file.length() }.getOrDefault(0L),
            lastModifiedMs = runCatching { file.lastModified() }.getOrDefault(0L),
        )
    }

    /** The selected source remains provider-owned; SafeSave reads and stages it itself. */
    fun selectedDocumentUri(node: FileNode): Uri? {
        val info = location(node.locationId) ?: return null
        if (info.kind != StorageKind.USER_SELECTED || !info.readable) return null
        val current = stat(node.locationId, node.path) ?: return null
        if (current != node || current.isDirectory) return null
        return resolve(node.locationId, node.path)
            ?.takeIf { runCatching { it.canRead() }.getOrDefault(false) }
            ?.uri
    }

    override fun openInput(
        locationId: String,
        path: String,
    ): InputStream? {
        val file = resolve(locationId, path) ?: return null
        if (!runCatching { file.isFile }.getOrDefault(false)) return null
        return runCatching { app.contentResolver.openInputStream(file.uri) }.getOrNull()
    }

    override fun openOutput(
        locationId: String,
        path: String,
    ): OutputStream? {
        if (location(locationId)?.destinationAllowed != true || !validPath(path) || path.isEmpty()) return null
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parent = resolve(locationId, parentPath) ?: return null
        val existing = runCatching { parent.findFile(name) }.getOrNull()
        if (existing != null && (resolve(locationId, path) == null || protectedTree(existing))) return null
        val target =
            existing ?: runCatching { parent.createFile("application/octet-stream", name) }.getOrNull() ?: return null
        return runCatching { app.contentResolver.openOutputStream(target.uri, "wt") }.getOrNull()
    }

    override fun createDirectory(
        locationId: String,
        path: String,
    ): Boolean {
        if (location(locationId)?.destinationAllowed != true || !validPath(path) || path.isEmpty()) return false
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parent = resolve(locationId, parentPath) ?: return false
        if (runCatching { parent.findFile(name) }.getOrNull() != null) return false
        return runCatching { parent.createDirectory(name) != null }.getOrDefault(false)
    }

    override fun delete(
        locationId: String,
        path: String,
    ): Boolean {
        if (location(locationId)?.destinationAllowed != true || path.isEmpty()) return false
        val file = resolve(locationId, path) ?: return false
        if (protectedTree(file)) return false
        val isDir = runCatching { file.isDirectory }.getOrDefault(false)
        if (isDir && runCatching { file.listFiles().isNotEmpty() }.getOrDefault(true)) return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    override fun rename(
        locationId: String,
        fromPath: String,
        toPath: String,
    ): Boolean {
        if (location(locationId)?.destinationAllowed != true || fromPath.isEmpty() || toPath.isEmpty()) return false
        if (!validPath(fromPath) || !validPath(toPath)) return false
        if (fromPath.substringBeforeLast('/', "") != toPath.substringBeforeLast('/', "")) return false
        if (stat(locationId, toPath) != null) return false
        val file = resolve(locationId, fromPath) ?: return false
        if (protectedTree(file)) return false
        return runCatching { file.renameTo(toPath.substringAfterLast('/')) }.getOrDefault(false)
    }

    private fun resolve(
        locationId: String,
        path: String,
    ): DocumentFile? {
        val entry = roots[locationId] ?: return null
        if (location(locationId)?.readable != true || !validPath(path)) return null
        var current = entry.root
        if (path.isEmpty()) return current
        var local = entry.backingFile
        for (segment in path.split('/')) {
            if (local != null) {
                val child = File(local, segment)
                if (!runCatching { child == child.canonicalFile }.getOrDefault(false)) return null
                local = child
            }
            val children = runCatching { current.listFiles() }.getOrNull() ?: return null
            current = children.singleOrNull { runCatching { it.name }.getOrNull() == segment } ?: return null
        }
        return current
    }

    private fun validPath(path: String): Boolean =
        path.isEmpty() || (path.length <= 4096 && path.split('/').all { validSegment(it) })

    private fun validSegment(segment: String): Boolean =
        segment.isNotEmpty() && segment != "." && segment != ".." &&
            '/' !in segment && '\\' !in segment && '\u0000' !in segment

    private fun join(
        parent: String,
        name: String,
    ): String = if (parent.isEmpty()) name else "$parent/$name"
}
