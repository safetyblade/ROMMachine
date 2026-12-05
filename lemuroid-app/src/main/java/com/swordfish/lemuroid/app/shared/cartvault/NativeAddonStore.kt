package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.util.AtomicFile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID

/**
 * Private transaction store for engine-specific content only. Payloads are staged
 * on the same volume. Never overwrite an existing title/package; archive it first.
 * All callers must hold the app's storage/game lock and verify the Manager.
 */
internal class NativeAddonStore(
    context: Context,
    private val citra: Boolean = false,
) {
    private val files =
        if (citra) DirectoriesManager(context).getSavesDirectory().canonicalFile else context.filesDir.canonicalFile
    private val root = File(files, "cartdeck/native-addons")

    enum class Phase { INSTALLING, INSTALLED, ARCHIVING, ARCHIVED, RESTORING }

    data class Receipt(
        val id: String,
        val engine: String,
        val title: String,
        val kind: String,
        val paths: List<String>,
        val hashes: List<String>,
        val phase: Phase,
    )

    fun workspace(): File {
        require(root == root.canonicalFile)
        check(root.isDirectory || root.mkdirs())
        return File(root, UUID.randomUUID().toString()).apply { check(mkdir()) }
    }

    private fun directory(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(root, id).also { require(it == it.canonicalFile) }
    }

    private fun target(
        engine: String,
        path: String,
    ): File {
        val xenia =
            Regex(
                "native/xbox360/content/0000000000000000/[0-9A-F]{8}/" +
                    "(?:(?:00000002|000B0000)/[A-Za-z0-9_-]{1,80}|" +
                    "Headers/(?:00000002|000B0000)/[A-Za-z0-9_-]{1,80}\\.header)",
            )
        val cemu =
            Regex(
                "native/wiiu/cartridges/[0-9a-f-]{36}/saves/Cemu/mlc01/usr/title/" +
                    "(?:0005000e|0005000c)/[0-9a-f]{8}",
            )
        val ctr =
            Regex(
                "Citra/sdmc/Nintendo 3DS/0{32}/0{32}/title/(?:00040000|0004000e|0004008c)/[0-9a-f]{8}/content",
            )
        require(
            when (engine) {
                "xenia" -> !citra && xenia.matches(path)
                "cemu" -> !citra && cemu.matches(path)
                "citra" -> citra && ctr.matches(path)
                else -> false
            },
        ) { "Not a supported add-on destination" }
        return File(files, path).also { require(it == it.canonicalFile) }
    }

    private fun slot(
        receipt: Receipt,
        index: Int,
    ) = File(directory(receipt.id), "payload-$index")

    private fun journal(id: String) = AtomicFile(File(directory(id), "record.properties"))

    private fun write(receipt: Receipt) {
        val properties =
            Properties().apply {
                setProperty("engine", receipt.engine)
                setProperty("title", receipt.title)
                setProperty("kind", receipt.kind)
                setProperty("phase", receipt.phase.name)
                setProperty("count", receipt.paths.size.toString())
                receipt.paths.forEachIndexed { index, path ->
                    setProperty("path.$index", path)
                    setProperty("hash.$index", receipt.hashes[index])
                }
            }
        val atomic = journal(receipt.id)
        val output = atomic.startWrite()
        try {
            properties.store(output, "CARTDECK verified native add-on")
            atomic.finishWrite(output)
        } catch (failure: Throwable) {
            atomic.failWrite(output)
            throw failure
        }
    }

    private fun read(id: String): Receipt {
        val properties = Properties().also { p -> journal(id).openRead().use(p::load) }
        val count = properties.getProperty("count").toInt()
        require(count in 1..2)
        val engine = properties.getProperty("engine")
        val paths = (0 until count).map { properties.getProperty("path.$it") }
        val hashes = (0 until count).map { properties.getProperty("hash.$it") }
        require(paths.distinct().size == count && hashes.all { it.matches(Regex("[0-9a-f]{64}")) })
        paths.forEach { target(engine, it) }
        return Receipt(
            id,
            engine,
            properties.getProperty("title"),
            properties.getProperty("kind"),
            paths,
            hashes,
            Phase.valueOf(properties.getProperty("phase")),
        )
    }

    fun receipts(): List<Receipt> {
        require(root == root.canonicalFile)
        return root.listFiles().orEmpty().filter { directory ->
            directory.isDirectory &&
                (File(directory, "record.properties").exists() || File(directory, "record.properties.bak").exists())
        }.map { read(it.name) }.sortedBy { it.id }
    }

    fun pending(engine: String): Boolean =
        receipts().any { it.engine == engine && it.phase !in setOf(Phase.INSTALLED, Phase.ARCHIVED) }

    /** Hash directory names, empty directories, file names and complete file bytes. */
    private fun fingerprint(file: File): String {
        require(file.exists() && file == file.canonicalFile)
        val digest = MessageDigest.getInstance("SHA-256")
        var examined = 0
        var bytes = 0L

        fun visit(
            node: File,
            depth: Int,
        ) {
            require(++examined <= 50000 && depth <= 32 && node == node.canonicalFile)
            val name = node.relativeTo(file).invariantSeparatorsPath
            require(name.none { it.code < 32 })
            digest.update(name.encodeToByteArray())
            digest.update(0.toByte())
            if (node.isDirectory) {
                digest.update(1.toByte())
                requireNotNull(node.listFiles()).sortedBy { it.name }.forEach { visit(it, depth + 1) }
            } else {
                require(node.isFile && node.length() <= LIMIT - bytes)
                bytes += node.length()
                digest.update(2.toByte())
                digest.update(ModFiles.sha256(node).encodeToByteArray())
            }
        }
        visit(file, 0)
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    /** Commit already verified staged native outputs, with no replacement of live content. */
    fun install(
        workspace: File,
        engine: String,
        title: String,
        kind: String,
        paths: List<String>,
    ): Receipt {
        require(workspace == directory(workspace.name))
        check(!pending(engine)) { "Recover the interrupted add-on operation first" }
        require(paths.isNotEmpty() && paths.size <= 2 && paths.distinct().size == paths.size)
        require(paths.none { target(engine, it).exists() }) { "Archive the existing add-on before installing another" }
        val hashes = paths.indices.map { fingerprint(File(workspace, "payload-$it")) }
        val receipt = Receipt(workspace.name, engine, title, kind, paths, hashes, Phase.INSTALLING)
        write(receipt)
        return transition(receipt, true)
    }

    private fun transition(
        receipt: Receipt,
        activate: Boolean,
    ): Receipt {
        receipt.paths.forEachIndexed { index, path ->
            val live = target(receipt.engine, path)
            val retained = slot(receipt, index)
            require(retained == retained.canonicalFile)
            val source = if (activate) retained else live
            val destination = if (activate) live else retained
            // A crash can leave either side active. Refuse any ambiguous or changed data.
            if (destination.exists()) {
                require(!source.exists() && fingerprint(destination) == receipt.hashes[index]) {
                    "Add-on destination conflicts or changed since verification"
                }
            } else {
                require(fingerprint(source) == receipt.hashes[index]) { "Add-on content changed; refusing mutation" }
                check(destination.parentFile!!.isDirectory || destination.parentFile!!.mkdirs())
                check(source.renameTo(destination)) { "Add-on transfer interrupted; recovery required" }
                check(!source.exists() && fingerprint(destination) == receipt.hashes[index])
            }
        }
        val complete = receipt.copy(phase = if (activate) Phase.INSTALLED else Phase.ARCHIVED)
        write(complete)
        return complete
    }

    fun archive(expected: Receipt): Receipt {
        val current = read(expected.id)
        require(current == expected && current.phase == Phase.INSTALLED)
        current.paths.forEachIndexed { index, path ->
            require(!slot(current, index).exists())
            require(fingerprint(target(current.engine, path)) == current.hashes[index])
        }
        val intent = current.copy(phase = Phase.ARCHIVING)
        write(intent)
        return transition(intent, false)
    }

    fun restore(expected: Receipt): Receipt {
        val current = read(expected.id)
        require(current == expected && current.phase == Phase.ARCHIVED)
        current.paths.forEachIndexed { index, path ->
            require(!target(current.engine, path).exists())
            require(fingerprint(slot(current, index)) == current.hashes[index])
        }
        val intent = current.copy(phase = Phase.RESTORING)
        write(intent)
        return transition(intent, true)
    }

    /** Recovery always retains the complete package outside live engine storage. */
    fun recover(expected: Receipt): Receipt {
        val current = read(expected.id)
        require(current == expected && current.phase !in setOf(Phase.INSTALLED, Phase.ARCHIVED))
        return transition(current, false)
    }

    fun discardUnrecorded(workspace: File) {
        require(workspace == directory(workspace.name))
        if (!File(workspace, "record.properties").exists() && !File(workspace, "record.properties.bak").exists()) {
            workspace.deleteRecursively()
        }
    }

    private companion object {
        const val LIMIT = 32L * 1024 * 1024 * 1024
    }
}
