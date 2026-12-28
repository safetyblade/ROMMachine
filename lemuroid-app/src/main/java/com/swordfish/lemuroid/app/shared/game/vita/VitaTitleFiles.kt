package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.ZipFile

/** Operate only under the Vita storage lease. Never move ux0:user, licences or other applications. */
internal object VitaTitleFiles {
    private fun checked(path: File): File {
        require(path.canonicalFile == path.absoluteFile && !Files.isSymbolicLink(path.toPath()))
        return path
    }

    private fun title(
        root: File,
        id: String,
    ): File {
        requireNotNull(VitaLaunchContract.installedTitleUri(id))
        return checked(File(root, "cartdeck/vita-owner/vita/ux0/app/$id"))
    }

    private fun stage(root: File) = checked(File(root, "cartdeck/vita-title-maintenance"))

    private fun safeTree(tree: File) {
        tree.walkTopDown().onFail { _, e -> throw e }.forEach { checked(it) }
    }

    private fun save(
        root: File,
        id: String,
        user: String,
    ): File {
        requireNotNull(VitaLaunchContract.installedTitleUri(id))
        require(user.matches(Regex("[0-9]{2}")))
        return checked(File(root, "cartdeck/vita-owner/vita/ux0/user/$user/savedata/$id"))
    }

    fun saveUsers(
        root: File,
        id: String,
    ): List<String> =
        checked(File(root, "cartdeck/vita-owner/vita/ux0/user")).list().orEmpty()
            .filter { it.matches(Regex("[0-9]{2}")) && save(root, id, it).isDirectory }.sorted()

    private val extras = listOf("patch", "addcont", "appmeta")

    private fun extra(
        root: File,
        kind: String,
        id: String,
    ): File {
        requireNotNull(VitaLaunchContract.installedTitleUri(id))
        return checked(File(root, "cartdeck/vita-owner/vita/ux0/$kind/$id"))
    }

    fun recover(root: File) {
        val stage = stage(root)
        if (!stage.exists()) return
        if (!File(stage, "committed").isFile) {
            for (kind in extras) {
                val previous = checked(File(stage, kind))
                if (!previous.exists()) continue
                val destination = extra(root, kind, checked(File(stage, "title")).readText())
                check(!destination.exists() && previous.renameTo(destination)) { "Cannot restore Vita $kind." }
            }
        }
        val saved = checked(File(stage, "saved"))
        if (saved.exists() && !File(stage, "committed").isFile) {
            val destination =
                save(root, checked(File(stage, "title")).readText(), checked(File(stage, "user")).readText())
            check(!destination.exists() && saved.renameTo(destination)) { "Cannot restore Vita saves. Check storage." }
        }
        val old = checked(File(stage, "previous"))
        if (old.exists() && !File(stage, "committed").isFile) {
            val app = title(root, checked(File(stage, "title")).readText())
            if (app.exists()) check(app.renameTo(File(stage, "incomplete")))
            check(old.renameTo(app)) { "Cannot restore the previous installation. Check storage." }
        }
        safeTree(stage)
        check(stage.deleteRecursively()) { "Cannot clean Vita staging storage. Free space and retry." }
    }

    private fun begin(
        root: File,
        id: String,
    ): File {
        recover(root)
        val app = title(root, id)
        VitaGameData.recover(root, id)
        check(app.isDirectory) { "Application missing. Refresh installed Vita titles." }
        safeTree(app)
        val stage = stage(root)
        check(stage.mkdirs())
        File(stage, "title").outputStream().use {
            it.write(id.toByteArray())
            it.fd.sync()
        }
        check(app.renameTo(File(stage, "previous"))) { "Cannot stage this title. Check Vita storage." }
        return stage
    }

    suspend fun remove(
        root: File,
        id: String,
        removeSaveFor: String? = null,
        removeExtras: Boolean = false,
        retire: suspend () -> Unit,
    ) {
        val stage = begin(root, id)
        try {
            VitaGameData.retainLocal(root, id, File(stage, "previous"))
            if (removeSaveFor != null) {
                val source = save(root, id, removeSaveFor)
                check(source.isDirectory) { "Vita save no longer available. Review the selected user." }
                safeTree(source)
                File(stage, "user").outputStream().use {
                    it.write(removeSaveFor.toByteArray())
                    it.fd.sync()
                }
                check(source.renameTo(File(stage, "saved"))) { "Cannot stage Vita saves." }
            }
            if (removeExtras) {
                for (kind in extras) {
                    val source = extra(root, kind, id)
                    if (!source.exists()) continue
                    check(source.isDirectory)
                    safeTree(source)
                    check(source.renameTo(File(stage, kind))) { "Could not stage $kind for removal." }
                }
            }
            check(!title(root, id).exists())
            retire()
            check(File(stage, "committed").createNewFile())
        } finally {
            recover(root)
        }
    }

    fun replace(
        root: File,
        id: String,
        install: () -> Boolean,
    ): Boolean {
        val stage = begin(root, id)
        try {
            if (!install()) return false
            val app = title(root, id)
            if (!checked(File(app, "eboot.bin")).isFile) return false
            safeTree(app)
            val prior = File(stage, "previous")
            // Keep additional content and local configuration absent from the replacement package.
            prior.walkTopDown().onFail { _, e -> throw e }.forEach { file ->
                if (file == prior) return@forEach
                val destination = checked(File(app, file.relativeTo(prior).path))
                if (file.isDirectory) {
                    check(destination.isDirectory || destination.mkdir())
                } else if (!destination.exists()) {
                    Files.createLink(destination.toPath(), file.toPath())
                }
            }
            check(File(stage, "committed").createNewFile())
            return true
        } finally {
            recover(root)
        }
    }

    fun archiveIssue(file: File): String? =
        try {
            ZipFile(file).use { zip ->
                var metadata = false
                var executable = false
                for (entry in zip.entries()) {
                    val path = entry.name
                    if (path.contains(
                            "sce_module/steroid.suprx",
                        )
                    ) {
                        return "Vitamin dumps are unsupported. Use a supported dump."
                    }
                    if (path.endsWith("sce_sys/param.sfo")) metadata = true
                    if (path.substringAfterLast('/') == "eboot.bin" && entry.size > 0) executable = true
                }
                when {
                    !metadata -> "Missing sce_sys/param.sfo. Use Add game data for supplementary archives."
                    !executable -> "Missing eboot.bin. Choose a complete application package."
                    else -> null
                }
            }
        } catch (_: java.util.zip.ZipException) {
            "Damaged ZIP or VPK. Check the source archive."
        }

    fun packageId(
        file: File,
        pkg: Boolean,
    ): String? =
        runCatching {
            if (pkg) {
                RandomAccessFile(file, "r").use {
                    require(it.readInt() == 0x7f504b47)
                    it.seek(0x30)
                    val bytes = ByteArray(36)
                    it.readFully(bytes)
                    bytes.decodeToString().substringAfter('-').substringBefore('_')
                }
            } else {
                ZipFile(file).use { zip ->
                    val all = zip.entries().asSequence().toList()
                    require(all.size in 1..100000)
                    val paths = mutableSetOf<String>()
                    for (entry in all) {
                        val path = entry.name.removeSuffix("/")
                        require(paths.add(path.lowercase()))
                        path.split('/').forEach { VitaGameData.segment(it) }
                    }
                    val entry = all.single { it.name.endsWith("sce_sys/param.sfo", true) }
                    val prefix = entry.name.dropLast("sce_sys/param.sfo".length)
                    require(prefix.isEmpty() || prefix.endsWith('/'))
                    require(
                        all.all { it.name.startsWith(prefix) } && paths.contains((prefix + "eboot.bin").lowercase()),
                    )
                    require(entry.size in 20..1048576)
                    val bytes = ByteArray(entry.size.toInt())
                    java.io.DataInputStream(zip.getInputStream(entry)).use { it.readFully(bytes) }
                    val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    require(data.getInt(0) == 0x46535000)
                    val keys = data.getInt(8)
                    val values = data.getInt(12)
                    val count = data.getInt(16)
                    require(count in 1..2048)

                    fun text(
                        start: Int,
                        length: Int,
                    ): String {
                        require(start >= 0 && length in 1..256 && start <= bytes.size - length)
                        return bytes.decodeToString(start, start + length).substringBefore('\u0000')
                    }
                    val index =
                        (0 until count).single {
                            text(keys + (data.getShort(20 + 16 * it).toInt() and 65535), 9) == "TITLE_ID"
                        }
                    val offset = 20 + index * 16
                    text(values + data.getInt(offset + 12), data.getInt(offset + 4))
                }
            }
        }.getOrNull()?.takeIf { VitaLaunchContract.installedTitleUri(it) != null }
}
