package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.content.Context
import androidx.core.content.FileProvider
import com.swordfish.lemuroid.app.shared.game.vita.VitaGameData
import com.swordfish.lemuroid.app.shared.game.vita.VitaPortBundle
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal suspend fun inspectInstallSet(
    context: Context,
    files: List<VitaDocument>,
    progress: (String) -> Unit,
): Pair<VitaDocument, List<VitaDocument>> {
    val doc = files.singleOrNull()?.takeIf { ArchiveReader.isArchiveName(it.name) } ?: return selectInstallSet(files)
    val cache = File(context.cacheDir, "vita-install")
    check(cache.isDirectory || cache.mkdir())
    cache.listFiles()?.filter {
        it.lastModified() < System.currentTimeMillis() - 86400000L
    }?.forEach { it.deleteRecursively() }
    val dir = File(cache, java.util.UUID.randomUUID().toString())
    check(dir.mkdir())
    val job = currentCoroutineContext()

    fun update(
        stage: String,
        n: Long,
    ) {
        job.ensureActive()
        if (n % 4194304 < 131072)progress("$stage · ${n / 1048576} MiB")
    }

    fun document(file: File) =
        VitaDocument(
            file.name,
            FileProvider.getUriForFile(context, context.packageName + ".support", file),
        )
    var keep = false
    try {
        val seven = doc.name.endsWith(".7z", true)
        val source = File(dir, if (seven) "source.7z" else "source.zip")
        val limit = minOf(16L shl 30, dir.usableSpace - VitaGameData.RESERVE)
        requireNotNull(context.contentResolver.openInputStream(doc.uri)).use { input ->
            source.outputStream().use { output ->
                val buffer = ByteArray(131072)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= limit) { "Insufficient staging space or archive over 16 GiB." }
                    output.write(buffer, 0, n)
                    update("Reading package", total)
                }
            }
        }
        val zip =
            if (seven) {
                File(dir, "source.zip").also { target ->
                    ArchiveReader.stageSevenZip(
                        source,
                        target,
                        minOf(8L shl 30, dir.usableSpace - VitaGameData.RESERVE),
                    ) {
                        update("Checking 7z", it)
                    }
                    source.delete()
                }
            } else {
                source
            }
        val bundle = VitaPortBundle.split(zip, dir) { update("Checking installation set", it) }
        if (bundle == null) {
            if (!seven) return doc to emptyList()
            return (document(zip) to emptyList<VitaDocument>()).also { keep = true }
        }
        zip.delete()
        return (document(bundle.first) to bundle.second.map(::document)).also { keep = true }
    } finally {
        if (!keep) dir.deleteRecursively()
    }
}

internal suspend fun packLoose(
    context: Context,
    files: List<android.net.Uri>,
    target: File,
    limit: Long,
    progress: (Long) -> Unit,
) {
    require(files.size in 1..512) { "Choose up to 512 files or select the containing folder." }
    var bytes = 0L
    val buffer = ByteArray(131072)
    java.util.zip.ZipOutputStream(target.outputStream().buffered()).use { out ->
        out.setLevel(0)
        for (uri in files) {
            val doc = requireNotNull(androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri))
            val name = VitaGameData.segment(requireNotNull(doc.name))
            out.putNextEntry(java.util.zip.ZipEntry(name))
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                var size = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    bytes += n
                    require(bytes <= limit) { "Insufficient storage to stage these files." }
                    out.write(buffer, 0, n)
                    if (bytes % 4194304 < 131072)progress(bytes)
                }
                require(doc.length() == 0L || size == doc.length()) { "Incomplete selection. Choose the files again." }
            }
            out.closeEntry()
        }
    }
}
