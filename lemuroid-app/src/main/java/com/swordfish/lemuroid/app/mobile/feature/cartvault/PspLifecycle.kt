package com.swordfish.lemuroid.app.mobile.feature.cartvault
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files

internal suspend fun verifyPsp(dir: File): String {
    val receipt = File(dir, "psp-receipt")
    if (!receipt.exists()) return ""
    val task = currentCoroutineContext()
    val textures = mutableSetOf<String>()
    var config: File? = null
    receipt.bufferedReader().use { input ->
        check(input.readLine() == "PSP-1")
        val id = input.readLine()
        check(!id.isNullOrBlank() && input.readLine() != null)
        val prefix = "TEXTURES/$id/"
        input.forEachLine { line ->
            task.ensureActive()
            val (hash, bytes, path) = line.split(" ", limit = 3)
            val file = File(dir, "psp-content/PSP/$path")
            require(
                file.absoluteFile == file.canonicalFile && file.isFile && file.length() == bytes.toLong() &&
                    file.inputStream().use { it.digestTo(null) { task.ensureActive() } } == hash,
            ) { "PSP resources changed. Repair this edition." }
            if (path.startsWith(prefix)) {
                val name = path.removePrefix(prefix)
                textures += name
                if (name == "textures.ini") config = file
            }
        }
    }
    if (textures.isEmpty()) return ""
    return textureSummary(textures, config)
}

// Compare only against verified receipt entries. Never open paths supplied by a texture mapping.
private suspend fun textureSummary(
    files: Set<String>,
    config: File?,
): String {
    val rootName = Regex("(?i)[0-9a-f]{24}(_[0-9]{1,2})?[.](png|dds|ktx2|zim)")
    val roots = files.count { rootName.matches(it) }
    val summary = "\nHash-named textures at root · $roots"
    if (config == null) {
        val hint =
            if (files.any { it.equals("textures.ini", true) }) "Check textures.ini case" else "No root textures.ini"
        return "$summary\n$hint"
    }
    if (config.length() > 4 * MB) return "$summary\nTexture index too large to compare"
    val task = currentCoroutineContext()
    val key = Regex("(?i)[0-9a-f]{24}(_[0-9]{1,2})?")
    val targets = mutableMapOf<String, String>()
    var hashes = false
    config.bufferedReader().useLines { lines ->
        for (raw in lines) {
            task.ensureActive()
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.startsWith("[")) hashes = line.equals("[hashes]", true)
            if (!hashes || '=' !in line) continue
            val hash = line.substringBefore('=').trim()
            if (!key.matches(hash)) continue
            val path = line.substringAfter('=').trim().replace('\\', '/')
            if (targets.size >= 50000 || path.length > 768) return "$summary\nTexture index too large to compare"
            targets[hash.lowercase().removeSuffix("_0")] = path
        }
    }
    val paths = targets.values.filter { it.isNotEmpty() }.toSet()
    val folded = files.mapTo(mutableSetOf()) { it.lowercase() }
    val exact = paths.count { it in files }
    val casing = paths.count { it !in files && it.lowercase() in folded }
    val missing = paths.size - exact - casing
    return "$summary\nMain texture index · $exact exact · $casing case differences · $missing missing paths"
}

/** The recovery document is supplied by the user. Only exact, independently held images qualify. */
internal suspend fun transferPspImage(
    image: File,
    restoring: Boolean,
    open: () -> java.io.InputStream,
    report: (Long) -> Unit,
) {
    val dir = checkNotNull(image.parentFile)
    require(image.extension != PspDirectory.EXT) { "Folder cartridges cannot be offloaded as images." }
    val expected = File(dir, "receipt").readLines()
    val marker = File(dir, "psp-offloaded")
    require(File(dir, "psp-receipt").isFile && expected.size == 4 && expected.first() == "psp")
    require(image.absoluteFile == image.canonicalFile && !java.nio.file.Files.isSymbolicLink(image.toPath()))
    val task = currentCoroutineContext()
    val scratch = File(dir, "restoring-image")
    check(!scratch.exists() || scratch.delete())
    try {
        val digest =
            open().use {
                it.digestTo(if (restoring)scratch else null) { n ->
                    task.ensureActive()
                    report(n)
                }
            }
        require(digest == expected.last()) { "Select a separate copy of this exact edition image. No files changed." }
        if (restoring) {
            require(marker.isFile && !image.exists())
            require(scratch.inputStream().use { it.digestTo(null) { task.ensureActive() } } == digest)
            task.ensureActive()
            check(scratch.renameTo(image))
            marker.delete()
        } else {
            check(image.isFile && image.inputStream().use { it.digestTo(null) { task.ensureActive() } } == digest)
            task.ensureActive()
            check(marker.createNewFile() || marker.isFile)
            check(image.delete())
        }
    } finally {
        scratch.delete()
    }
}

// The ownership receipt stays PSP-1. This optional index only records component boundaries.
internal data class DlcInventory(
    val directory: File,
    val receipt: List<String>,
    val index: List<String>,
    val saveApprovals: List<String> = emptyList(),
) {
    companion object {
        fun read(directory: File): DlcInventory {
            fun lines(name: String): List<String> {
                val file = File(directory, name)
                require(file.canonicalFile == file && file.length() <= 64 * MB)
                return if (file.exists()) file.readLines() else emptyList()
            }
            return DlcInventory(directory, lines("psp-receipt"), lines("psp-components"), lines("psp-save-names"))
        }
    }

    fun checkCurrent(
        dir: File,
        hash: String,
    ) {
        require(directory == dir && this == read(dir) && File(dir, "receipt").readLines().last() == hash) {
            "Edition changed. Reopen Manage DLC."
        }
        val owned = receipt.drop(3).map { it.split(" ", limit = 3).last() }.toSet()
        val root = File(dir, "psp-content/PSP")
        require(root.canonicalFile == root)
        Files.walk(root.toPath()).use { paths ->
            val iterator = paths.iterator()
            while (iterator.hasNext()) {
                val path = iterator.next()
                require(
                    !Files.isSymbolicLink(path) &&
                        (Files.isDirectory(path) || path.toFile().relativeTo(root).invariantSeparatorsPath in owned),
                ) {
                    "Untracked resources found. Keep this edition and create a separate cartridge."
                }
            }
        }
    }

    fun combine(plan: PspPlan): PspPlan {
        require(receipt.size >= 3 && receipt[0] == "PSP-1" && receipt[1] == plan.disc.id)
        require(
            plan.image == null && plan.overlayCount == 0 && plan.patches.all { it.format == "PSP" } &&
                plan.parts.all { it.path.startsWith("GAME/") },
        ) {
            "Select only DLC here. Use Repair or update for a complete package."
        }
        val labels = index.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        val installed =
            receipt.drop(3).map { line ->
                val (sha, size, path) = line.split(" ", limit = 3)
                require(
                    path.substringBefore('/') in setOf("GAME", "TEXTURES", "SAVEDATA", "Cheats") &&
                        path.split('/').all { it.isNotBlank() && it != "." && it != ".." && !it.contains('\\') },
                )
                val file = File(directory, "psp-content/PSP/$path")
                require(file.canonicalFile == file && sha.matches(Regex("[a-f0-9]{64}")))
                val game = path.startsWith("GAME/")
                val label = labels[path] ?: path.substringBeforeLast('/')
                PspPart(
                    path,
                    file,
                    sha,
                    size.toLong(),
                    installedGroup = if (game)"Installed · $label" else null,
                    slot = if (game && file.isFile) dlcSlot(file) else null,
                )
            }
        val parts = installed + plan.parts
        require(parts.size <= 65536 && parts.sumOf { it.bytes } <= 8192 * MB)
        return plan.copy(
            parts = parts,
            enabled = installed.map { it.group }.toSet(),
            copyGroup = receipt[2],
            includeSave = true,
            inventory = this,
        )
    }
}

internal fun dlcSlot(file: File): String? {
    if (file.length() < 64) return null
    val bytes = ByteArray(minOf(file.length(), 128L).toInt())
    java.io.DataInputStream(file.inputStream()).use { it.readFully(bytes) }
    val header = String(bytes, Charsets.ISO_8859_1)
    if (!header.startsWith("\u0000PSPEDAT")) return null
    return Regex("[A-Z]{2}[0-9]{4}-[A-Z]{4}[0-9]{5}_[0-9]{2}-[A-Za-z0-9_-]{16}").find(header)?.value
}
