package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import java.io.File

/** Unassigned bytes are deliberately outside all live save roots. No cartridge association is inferred. */
internal object UnassignedNativeSaves {
    private val fileName = Regex("[0-9a-f]{64}\\.(raw|zip)")

    private fun root(context: Context) = File(context.noBackupFilesDir.canonicalFile, "safesave/unassigned-native")

    fun list(context: Context): List<File> {
        LegacySafeSaveAccess.requireOwner(context)
        val directory = root(context)
        require(directory == directory.canonicalFile)
        return directory.listFiles().orEmpty()
            .filter { it.isFile && it == it.canonicalFile && fileName.matches(it.name) }
            .sortedByDescending { it.lastModified() }
    }

    fun label(file: File): String {
        val meta = File(file.parentFile, "${file.name}.meta")
        val saved =
            runCatching {
                if (meta.isFile && meta == meta.canonicalFile) meta.readText().trim() else ""
            }.getOrDefault("")
        return saved.ifBlank { file.name.take(12) }
    }

    fun delete(
        context: Context,
        file: File,
    ): Boolean {
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
        return lease.use {
            LegacySafeSaveAccess.requireOwner(context)
            val directory = root(context)
            require(directory == directory.canonicalFile)
            val canonical = file.canonicalFile
            require(canonical.parentFile == directory && fileName.matches(canonical.name))
            File(directory, "${canonical.name}.meta").delete()
            canonical.delete()
        }
    }

    fun retain(
        context: Context,
        selection: SafeSaveFileSelection,
    ): File {
        require(selection.kind != SafeSaveFileKind.ARCHIVE)
        val lease = checkNotNull(SaveStorageLease.acquire(context)) { "Close games and save sync first" }
        return lease.use {
            LegacySafeSaveAccess.requireOwner(context)
            val directory = root(context)
            require(directory == directory.canonicalFile)
            check(directory.isDirectory || directory.mkdirs())
            val staged = File.createTempFile("unassigned-", ".pending", directory)
            try {
                requireNotNull(context.contentResolver.openInputStream(selection.uri)).use {
                    ModFiles.copyBounded(it, staged, NativeStorageImports.LIMIT)
                }
                require(staged.length() > 0)
                val hash = ModFiles.sha256(staged)
                val suffix = if (selection.name.endsWith(".zip", true)) "zip" else "raw"
                val target = File(directory, "$hash.$suffix")
                require(target == target.canonicalFile)
                if (target.exists()) {
                    check(target.isFile && ModFiles.sha256(target) == hash)
                } else {
                    check(staged.renameTo(target))
                }
                val cleanLabel = selection.name.trim().take(120)
                if (cleanLabel.isNotEmpty()) {
                    runCatching { File(directory, "${target.name}.meta").writeText(cleanLabel) }
                }
                target
            } finally {
                staged.delete()
            }
        }
    }
}
