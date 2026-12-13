package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.library.pc.PcWineExecution
import com.swordfish.lemuroid.lib.library.pc.PcWineFolderBundle
import java.io.IOException
import java.util.Locale

/** Read-only SAF snapshot; all files are copied before publishing the cartridge. */
internal object PcWineFolderTree {
    enum class FailureReason {
        PERMISSION_DENIED,
        NOT_A_DIRECTORY,
        EMPTY_FOLDER,
        NO_EXECUTABLES,
        TOO_MANY_FILES,
        TOO_DEEP,
        CASE_COLLISION,
        UNSAFE_FILENAME,
        SIZE_LIMIT,
        IO_ERROR,
    }

    class ScanException(
        val reason: FailureReason,
        override val message: String,
        cause: Throwable? = null,
    ) : IllegalStateException(message, cause)

    data class ExecutableCandidate(
        val path: String,
        val format: PcWineExecution.ExecutableFormat,
        val sizeBytes: Long,
    ) {
        val supportedForWine: Boolean
            get() = format.supportedByWinePe32
    }

    data class ScanProgress(
        val scannedFiles: Int,
        val discoveredExes: Int,
        val currentFolder: String,
    )

    data class Selection(
        val title: String,
        val files: List<PcWineFolderBundle.Source>,
        val exePaths: List<String>,
        val exeCandidates: List<ExecutableCandidate> =
            exePaths.map { ExecutableCandidate(it, PcWineExecution.ExecutableFormat.PE32, 0L) },
        val totalBytes: Long = 0L,
        val skippedMetadataCount: Int = 0,
        val sourceTreeUri: Uri? = null,
        val depth: Int = 0,
        val freeBytes: Long = 0,
        val multipleRoots: Boolean = false,
    )

    private val ignoredMetadataNames = setOf(".ds_store", "thumbs.db", "desktop.ini")
    private val ignoredMetadataDirs = setOf("__macosx", ".spotlight-v100", ".trashes")
    private const val MAX_DEPTH = 12

    /** Bound wide trees, duplicate rows and long provider IDs independently of payload size. */
    internal class ScanBudget {
        private var remaining = 12_000_000L
        private var rows = 0
        private val documents = HashMap<String, String>()
        private val paths = HashSet<String>()

        fun accept(
            id: String,
            name: String,
            prefix: String,
        ): Boolean {
            val path = prefix + name
            remaining -= id.length + path.length * 2L
            if (++rows > 80_000 || remaining < 0) {
                throw ScanException(
                    FailureReason.TOO_MANY_FILES,
                    "This tree contains too many entries or long paths. Choose one game's install folder.",
                )
            }
            if (name.isBlank() || '/' in name || id.isBlank()) {
                throw ScanException(FailureReason.UNSAFE_FILENAME, "Invalid folder entry. Check the source folder.")
            }
            val previous = documents.put(id, path)
            if (previous == path) return false
            if (previous != null || !paths.add(path.lowercase(Locale.ROOT))) {
                throw ScanException(
                    FailureReason.CASE_COLLISION,
                    "Repeated file, folder or conflicting Windows path: $path. Choose a narrower folder.",
                )
            }
            return true
        }
    }

    fun scan(
        context: Context,
        uri: Uri,
        onProgress: (ScanProgress) -> Unit = {},
        checkCancellation: () -> Unit = {},
    ): Selection {
        checkCancellation()
        if (uri.scheme == "content" && DocumentsContract.isTreeUri(uri)) {
            val fast =
                runCatching { scanWithDocumentsContract(context, uri, onProgress, checkCancellation) }
            if (fast.isSuccess) return fast.getOrThrow()
            val failure = fast.exceptionOrNull()
            if (failure is ScanException || failure is kotlinx.coroutines.CancellationException) {
                throw failure
            }
        }
        val root =
            runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
                ?: throw ScanException(
                    FailureReason.PERMISSION_DENIED,
                    "Folder access was denied or revoked by Android storage. Re-select the game folder to " +
                        "grant access.",
                )
        return scan(context, root, onProgress, checkCancellation).copy(sourceTreeUri = uri)
    }

    private fun scanWithDocumentsContract(
        context: Context,
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit,
        checkCancellation: () -> Unit,
    ): Selection {
        val resolver = context.contentResolver
        val rootDocId =
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: throw ScanException(
                    FailureReason.PERMISSION_DENIED,
                    "Android did not return a valid folder grant. Choose the specific game folder again.",
                )
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val rootTitle =
            try {
                resolver.query(
                    rootDocUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) null else cursor.getString(0)
                }
            } catch (sec: SecurityException) {
                throw ScanException(
                    FailureReason.PERMISSION_DENIED,
                    "Permission to read this folder was denied or revoked. Choose the game folder again.",
                    sec,
                )
            } ?: DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Windows game"

        val candidates = mutableListOf<PcWineFolderBundle.Source>()
        val exeSizes = linkedMapOf<String, Long>()
        val budget = ScanBudget()
        val visitedDocIds = hashSetOf<String>()
        var totalBytes = 0L
        var skippedMetadata = 0

        val projection =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )

        fun walk(
            dirDocId: String,
            prefix: String,
            depth: Int,
        ) {
            checkCancellation()
            if (depth > MAX_DEPTH || !visitedDocIds.add(dirDocId)) {
                throw ScanException(
                    FailureReason.TOO_DEEP,
                    "Folder structure is recursive or deeper than $MAX_DEPTH levels. Select the specific " +
                        "game subfolder.",
                )
            }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
            val cursor =
                try {
                    resolver.query(childrenUri, projection, null, null, null)
                } catch (sec: SecurityException) {
                    throw ScanException(
                        FailureReason.PERMISSION_DENIED,
                        "Storage permission was denied while reading ${prefix.ifEmpty { rootTitle }}. " +
                            "Re-select the game folder.",
                        sec,
                    )
                }
                    ?: throw ScanException(
                        FailureReason.PERMISSION_DENIED,
                        "Storage provider refused to list ${prefix.ifEmpty { rootTitle }}. Move the game " +
                            "folder to Internal storage and retry.",
                    )

            val subdirs = mutableListOf<Pair<String, String>>()
            cursor.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (c.moveToNext()) {
                    checkCancellation()
                    val childId = if (idIdx >= 0) c.getString(idIdx) else null
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                    if (childId == null || name == null) {
                        throw ScanException(
                            FailureReason.IO_ERROR,
                            "Provider returned incomplete file details. Re-select the folder.",
                        )
                    }
                    if (!budget.accept(childId, name, prefix)) continue
                    val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val lowerName = name.lowercase(Locale.ROOT)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir && lowerName in ignoredMetadataDirs) {
                        skippedMetadata++
                        continue
                    }
                    if (!isDir && lowerName in ignoredMetadataNames) {
                        skippedMetadata++
                        continue
                    }
                    val relative =
                        try {
                            PcWineFolderBundle.validPath(prefix + name)
                        } catch (error: IllegalArgumentException) {
                            throw ScanException(
                                FailureReason.UNSAFE_FILENAME,
                                "Unsupported filename in folder: $prefix$name (${error.message}). Rename " +
                                    "or remove it and retry.",
                                error,
                            )
                        }
                    if (isDir) {
                        subdirs += childId to "$relative/"
                    } else {
                        if (candidates.size >= PcWineFolderBundle.MAX_FILES) {
                            throw ScanException(
                                FailureReason.TOO_MANY_FILES,
                                "Game folder has more than ${PcWineFolderBundle.MAX_FILES} files. Select " +
                                    "the specific game subfolder instead of a parent PC folder.",
                            )
                        }
                        if (size > PcWineFolderBundle.MAX_SINGLE) {
                            throw ScanException(
                                FailureReason.SIZE_LIMIT,
                                "File $relative exceeds the 512 MiB single-file import limit.",
                            )
                        }
                        totalBytes += size
                        if (totalBytes > PcWineFolderBundle.MAX_TOTAL) {
                            throw ScanException(
                                FailureReason.SIZE_LIMIT,
                                "Game folder exceeds the 2 GiB total import limit.",
                            )
                        }
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        candidates +=
                            PcWineFolderBundle.Source(relative) {
                                resolver.openInputStream(docUri)
                                    ?: throw IOException("Game folder file no longer available: $relative")
                            }
                        if (relative.endsWith(".exe", ignoreCase = true)) {
                            exeSizes[relative] = size
                        }
                        if (candidates.size == 1 || candidates.size % 24 == 0) {
                            onProgress(
                                ScanProgress(
                                    scannedFiles = candidates.size,
                                    discoveredExes = exeSizes.size,
                                    currentFolder = prefix.removeSuffix("/").ifBlank { rootTitle },
                                ),
                            )
                        }
                    }
                }
            }
            for ((subId, subPrefix) in subdirs) {
                walk(subId, subPrefix, depth + 1)
            }
        }

        walk(rootDocId, "", 0)
        return finalizeSelection(
            context = context,
            title = rootTitle,
            candidates = candidates,
            exeSizes = exeSizes,
            totalBytes = totalBytes,
            skippedMetadata = skippedMetadata,
            sourceTreeUri = treeUri,
            onProgress = onProgress,
            checkCancellation = checkCancellation,
        )
    }

    fun scan(
        context: Context,
        root: DocumentFile,
        onProgress: (ScanProgress) -> Unit = {},
        checkCancellation: () -> Unit = {},
    ): Selection {
        checkCancellation()
        if (!root.isDirectory) {
            throw ScanException(
                FailureReason.NOT_A_DIRECTORY,
                "Selected item is not a readable folder. Choose a game folder.",
            )
        }
        val rootTitle = root.name?.take(120)?.ifBlank { "Windows game" } ?: "Windows game"
        val candidates = mutableListOf<PcWineFolderBundle.Source>()
        val exeSizes = linkedMapOf<String, Long>()
        val budget = ScanBudget()
        val visited = hashSetOf<Uri>()
        var totalBytes = 0L
        var skippedMetadata = 0

        fun walk(
            directory: DocumentFile,
            prefix: String,
            depth: Int,
        ) {
            checkCancellation()
            if (depth > MAX_DEPTH || !visited.add(directory.uri)) {
                throw ScanException(
                    FailureReason.TOO_DEEP,
                    "Folder structure is recursive or deeper than $MAX_DEPTH levels. Select the specific " +
                        "game subfolder.",
                )
            }
            val children =
                try {
                    directory.listFiles()
                } catch (sec: SecurityException) {
                    throw ScanException(
                        FailureReason.PERMISSION_DENIED,
                        "Permission to read this folder was denied or revoked. Re-select the game folder.",
                        sec,
                    )
                }
            for (child in children) {
                checkCancellation()
                val name = child.name ?: throw ScanException(FailureReason.IO_ERROR, "Missing file name.")
                if (!budget.accept(child.uri.toString(), name, prefix)) continue
                val lowerName = name.lowercase(Locale.ROOT)
                if (child.isDirectory && lowerName in ignoredMetadataDirs) {
                    skippedMetadata++
                    continue
                }
                if (child.isFile && lowerName in ignoredMetadataNames) {
                    skippedMetadata++
                    continue
                }
                val relative =
                    try {
                        PcWineFolderBundle.validPath(prefix + name)
                    } catch (error: IllegalArgumentException) {
                        throw ScanException(
                            FailureReason.UNSAFE_FILENAME,
                            "Unsupported filename in folder: $prefix$name (${error.message}).",
                            error,
                        )
                    }
                when {
                    child.isDirectory -> walk(child, "$relative/", depth + 1)
                    child.isFile -> {
                        if (candidates.size >= PcWineFolderBundle.MAX_FILES) {
                            throw ScanException(
                                FailureReason.TOO_MANY_FILES,
                                "Game folder has more than ${PcWineFolderBundle.MAX_FILES} files. Select " +
                                    "the specific game subfolder.",
                            )
                        }
                        val size = child.length().coerceAtLeast(0L)
                        if (size > PcWineFolderBundle.MAX_SINGLE) {
                            throw ScanException(
                                FailureReason.SIZE_LIMIT,
                                "File $relative exceeds the 512 MiB single-file import limit.",
                            )
                        }
                        totalBytes += size
                        if (totalBytes > PcWineFolderBundle.MAX_TOTAL) {
                            throw ScanException(
                                FailureReason.SIZE_LIMIT,
                                "Game folder exceeds the 2 GiB total import limit.",
                            )
                        }
                        val sourceUri = child.uri
                        candidates +=
                            PcWineFolderBundle.Source(relative) {
                                context.contentResolver.openInputStream(sourceUri)
                                    ?: throw IOException("Game folder file no longer available: $relative")
                            }
                        if (relative.endsWith(".exe", ignoreCase = true)) {
                            exeSizes[relative] = size
                        }
                        if (candidates.size == 1 || candidates.size % 24 == 0) {
                            onProgress(
                                ScanProgress(
                                    scannedFiles = candidates.size,
                                    discoveredExes = exeSizes.size,
                                    currentFolder = prefix.removeSuffix("/").ifBlank { rootTitle },
                                ),
                            )
                        }
                    }
                    else -> {
                        throw ScanException(
                            FailureReason.IO_ERROR,
                            "Unsupported entry inside folder: $relative",
                        )
                    }
                }
            }
        }

        walk(root, "", 0)
        return finalizeSelection(
            context = context,
            title = rootTitle,
            candidates = candidates,
            exeSizes = exeSizes,
            totalBytes = totalBytes,
            skippedMetadata = skippedMetadata,
            sourceTreeUri = root.uri,
            onProgress = onProgress,
            checkCancellation = checkCancellation,
        )
    }

    private fun finalizeSelection(
        context: Context,
        title: String,
        candidates: List<PcWineFolderBundle.Source>,
        exeSizes: Map<String, Long>,
        totalBytes: Long,
        skippedMetadata: Int,
        sourceTreeUri: Uri?,
        onProgress: (ScanProgress) -> Unit,
        checkCancellation: () -> Unit,
    ): Selection {
        if (candidates.isEmpty()) {
            throw ScanException(
                FailureReason.EMPTY_FOLDER,
                "The selected folder is empty. Choose the folder containing the game's files and .exe.",
            )
        }
        val sortedExePaths = exeSizes.keys.sorted()
        if (sortedExePaths.isEmpty()) {
            throw ScanException(
                FailureReason.NO_EXECUTABLES,
                "Scanned ${candidates.size} files in \"$title\" but found no .exe files. Choose the " +
                    "game's install folder.",
            )
        }
        val free = context.filesDir.usableSpace
        if (free > 0 && totalBytes * 2 + PcWineFolderBundle.RESERVE > free) {
            throw ScanException(
                FailureReason.SIZE_LIMIT,
                "Free space for both the cartridge and its writable game files, then select the folder again.",
            )
        }
        val sourceByPath = candidates.filter { it.path in exeSizes }.associateBy { it.path }
        val exeCandidates =
            sortedExePaths.map { exePath ->
                checkCancellation()
                val format =
                    try {
                        sourceByPath.getValue(exePath).open().use(PcWineExecution::classifyExecutable)
                    } catch (_: IOException) {
                        PcWineExecution.ExecutableFormat.UNKNOWN
                    } catch (_: SecurityException) {
                        PcWineExecution.ExecutableFormat.UNKNOWN
                    }
                ExecutableCandidate(
                    path = exePath,
                    format = format,
                    sizeBytes = exeSizes[exePath] ?: 0L,
                )
            }
        onProgress(
            ScanProgress(
                scannedFiles = candidates.size,
                discoveredExes = exeCandidates.size,
                currentFolder = title,
            ),
        )
        return Selection(
            depth = candidates.maxOf { it.path.count { c -> c == '/' } },
            freeBytes = free,
            multipleRoots =
                sortedExePaths.none { '/' !in it } &&
                    sortedExePaths.map { it.substringBefore('/') }.distinct().size > 1,
            title = title.take(120).ifBlank { "Windows game" },
            files = candidates,
            exePaths = sortedExePaths,
            exeCandidates = exeCandidates,
            totalBytes = totalBytes,
            skippedMetadataCount = skippedMetadata,
            sourceTreeUri = sourceTreeUri,
        )
    }
}
