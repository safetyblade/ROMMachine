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
    private val app = context
    private val root = File(context.cacheDir.canonicalFile, "cartpatch-inputs")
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
        stage: (String) -> Unit = {},
        tick: (Long) -> Unit,
    ): PatchBase {
        val dir = fresh()
        val folder = name.endsWith(".pspdir")
        val file = File(dir, if (folder)"original.pspdir" else "original")
        try {
            val result =
                open(uri).use { input ->
                    DiscPreparation.stage(name, input, file, stage) { size ->
                        if (size % MB < 131072) check(dir.usableSpace > 65 * MB) { "Free space to stage $name." }
                        tick(size)
                    }
                }
            val disc =
                if (folder) {
                    require(uri.scheme == "file")
                    val marker = File(requireNotNull(uri.path)).canonicalFile
                    val owner = marker.parentFile!!
                    require(
                        owner.parentFile == File(app.noBackupFilesDir.canonicalFile, "cartpatch") &&
                            marker.name == "edition-${owner.name}.pspdir" && File(owner, "psp-receipt").isFile,
                    )
                    PspDirectory.verify(marker, file) { _, n -> tick(n) }
                    PspDisc.read(file)
                } else if (result.detected == null && File(name).extension.lowercase() in setOf("iso", "cso")) {
                    runCatching { PspDisc.read(file) }.getOrNull()
                } else {
                    null
                }
            require(!name.endsWith(".cso", true) || disc != null) { "Choose a complete PSP CSO image." }
            val identified =
                if (disc != null) {
                    result.copy(
                        detected = "psp",
                        discId = disc.id,
                        revision = listOfNotNull(disc.id, disc.version).joinToString(" · "),
                    )
                } else {
                    result
                }
            validate(identified)
            discard(original?.parentFile)
            original = file
            reviewed = identified
            source = uri
            return identified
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

    var inspectionDetail = ""
        private set

    suspend fun stagePsp(
        uri: Uri,
        items: Sequence<Pair<String, Uri>>,
        useCurrent: Boolean,
        sizeHint: () -> Long? = { null },
        folderChoice: (suspend () -> DiscMethod)? = null,
        decide: suspend () -> DiscMethod = { error("Select how to prepare the PSP disc.") },
        tick: (String, Long) -> Unit,
    ): Pair<PspPlan, PatchBase> {
        inspectionDetail = ""
        val dir = fresh()
        val contents = PspPackage(dir, tick)
        try {
            val plan =
                try {
                    for ((name, item) in items) {
                        if (name.endsWith("/")) {
                            contents.directory(name)
                        } else {
                            open(item).use { input ->
                                contents.add(name, input, sizeHint()) {
                                    app.contentResolver.query(item, arrayOf("_size"), null, null, null)?.use {
                                        it.moveToFirst() && !it.isNull(0) && it.getLong(0) == 0L
                                    } == true
                                }
                            }
                        }
                    }
                    val current = if (useCurrent) original else null
                    val choice =
                        when {
                            contents.needsChoice(current) -> decide()
                            !useCurrent && contents.canLaunchDirectory() -> folderChoice?.invoke()
                            else -> null
                        }
                    contents.finish(current, choice)
                } catch (e: IllegalArgumentException) {
                    if (e.message?.startsWith("Failed requirement") == false) throw e
                    val frame = e.stackTrace.firstOrNull { it.fileName?.startsWith("Psp") == true }
                    val code = frame?.let { "${it.fileName}-${it.lineNumber}" } ?: "folder"
                    throw IllegalArgumentException(
                        "Check the PSP folder and disc metadata or retry the original ZIP. ($code)",
                        e,
                    )
                }
            val base =
                plan.image?.let { image ->
                    image.file.inputStream().use {
                            input ->
                        PatchInputs.base(image.path, input) { tick("Reading PSP image", it) }
                    }
                        .copy(detected = "psp", discId = plan.disc.id, revision = plan.disc.version)
                } ?: checkNotNull(reviewed)
            require(
                plan.image == null || plan.image.hash == base.sha256,
            ) { "The prepared PSP image changed. Select it again." }
            require(!base.name.endsWith(".cso", true) || plan.patches.isEmpty()) {
                "Binary patches need an uncompressed ISO. CSO supports resources only."
            }
            val list =
                plan.patches.ifEmpty {
                    listOf(
                        PatchChoice(
                            null,
                            "PSP modification",
                            "PSP",
                            plan.fingerprint("resources"),
                            plan.bytes,
                            0,
                            base.size,
                        ),
                    )
                }
            if (plan.image != null) {
                val holder = fresh()
                val folder = plan.image.file.extension == PspDirectory.EXT
                val image = File(holder, if (folder)"original.pspdir" else "original")
                if (!plan.image.file.renameTo(image) ||
                    (folder && !File(dir, "psp-content").renameTo(File(holder, "psp-content")))
                ) {
                    discard(holder)
                    error("Cannot stage image")
                }
                discard(original?.parentFile)
                original = image
                reviewed = base
                source = uri
            }
            discard(packageDir)
            packageDir = dir
            entries = list
            modification = uri
            return plan.copy(patches = list) to base
        } catch (failure: Exception) {
            inspectionDetail = contents.diagnostics()
            throw failure
        } finally {
            if (packageDir != dir)discard(dir)
        }
    }

    fun installedDlc(inventory: DlcInventory): PspPlan {
        val disc = PspDisc.read(checkNotNull(original))
        val base = checkNotNull(reviewed)
        val plan = inventory.combine(PspPlan(disc, emptyList(), emptyList(), null, 0))
        discard(packageDir)
        packageDir = fresh()
        modification = Uri.EMPTY
        entries = listOf(PatchChoice(null, "Installed DLC", "PSP", plan.fingerprint("resources"), 0L, 0, base.size))
        return plan.copy(patches = entries)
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
