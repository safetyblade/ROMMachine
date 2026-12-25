package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.util.UUID

/** One private snapshot per selection. A transient document grant is only needed during capture. */
internal class PatchSession(
    context: Context,
    private val open: (Uri) -> InputStream = {
        context.contentResolver.openInputStream(it) ?: throw java.io.FileNotFoundException()
    },
) : AutoCloseable {
    private val root = File(context.cacheDir, "cartpatch-inputs")
    private var original: File? = null
    private var packageDir: File? = null
    private var source: Uri? = null
    private var modification: Uri? = null
    private var entries = emptyList<PatchChoice>()
    private var reviewed: PatchBase? = null

    // Reclaim only this feature's abandoned cache after process death.
    private fun fresh(): File {
        val dir = File(root, UUID.randomUUID().toString())
        synchronized(active) {
            root.listFiles()?.filter { it !in active }?.forEach { it.deleteRecursively() }
            check(dir.mkdirs()) { "Cannot reserve private storage. Free space and retry." }
            active.add(dir)
        }
        return dir
    }

    private fun discard(dir: File?) {
        if (dir == null) return
        dir.deleteRecursively()
        synchronized(active) { active.remove(dir) }
    }

    fun stageBase(
        uri: Uri,
        name: String,
        validate: (PatchBase) -> Unit = {},
        tick: (Long) -> Unit,
    ): PatchBase {
        val dir = fresh()
        val file = File(dir, "original")
        try {
            val result =
                open(uri).use { input ->
                    file.outputStream().buffered().use { output ->
                        PatchInputs.base(name, input, output) { size ->
                            if (size % MB < 131072) check(dir.usableSpace > 65 * MB) { "Free space to stage $name." }
                            tick(size)
                        }
                    }
                }
            validate(result)
            discard(original?.parentFile)
            original = file
            reviewed = result
            source = uri
            return result
        } finally {
            if (original != file) discard(dir)
        }
    }

    fun stagePackage(
        uri: Uri,
        name: String,
        tick: (String, Long) -> Unit,
    ): List<PatchChoice> {
        val dir = fresh()
        try {
            val list =
                open(uri).use { input ->
                    PatchInputs.read(input, name, dir, retain = { choice, file ->
                        val target = File(dir, choice.hash)
                        check(file.renameTo(target)) { "Cannot retain ${choice.label}. Check available space." }
                    }, tick = tick)
                }
            discard(packageDir)
            packageDir = dir
            entries = list
            modification = uri
            return list
        } finally {
            if (packageDir != dir) discard(dir)
        }
    }

    fun inputs(
        gameUri: Uri,
        patchUri: Uri,
        base: PatchBase,
        choice: PatchChoice,
    ): Pair<File, File> {
        check(source == gameUri && reviewed == base) { "Select the original ${base.name} again." }
        check(modification == patchUri && choice in entries) { "Select the package containing ${choice.label} again." }
        return checkNotNull(original) to File(checkNotNull(packageDir), choice.hash)
    }

    override fun close() {
        discard(original?.parentFile)
        discard(packageDir)
        original = null
        packageDir = null
        reviewed = null
        entries = emptyList()
    }

    private companion object {
        val active = mutableSetOf<File>()
    }
}
