package com.swordfish.lemuroid.app.shared.game.cheats

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

internal data class CheatCapabilities(val format: String, val importable: Boolean, val liveReload: Boolean)

internal interface CheatAdapter {
    val capabilities: CheatCapabilities

    fun parse(
        text: String,
        disc: String,
        requireHeader: Boolean = false,
    ): List<CheatEntry>

    fun render(
        disc: String,
        entries: List<CheatEntry>,
    ): String
}

internal data class CheatEntry(
    val name: String,
    val enabled: Boolean,
    val lines: List<String>,
    val notes: List<String>,
) {
    // Only direct byte, halfword and word writes have a statically known destination.
    val writes by lazy {
        buildMap<Long, Int> {
            for (line in lines) {
                val parts = line.split(' ')
                val command = parts[1].removePrefix("0x").toLong(16)
                val kind = (command ushr 28).toInt()
                if (kind !in 0..2) continue
                val value = parts[2].removePrefix("0x").toLong(16)
                repeat(1 shl kind) { i -> put((command and 0x0fffffff) + i, ((value ushr (8 * i)) and 255).toInt()) }
            }
        }
    }

    fun conflicts(other: CheatEntry) =
        writes.any { (address, value) -> other.writes[address]?.let { it != value } == true }
}

internal object CwCheat : CheatAdapter {
    override val capabilities = CheatCapabilities("PPSSPP Modern · CWCheat INI", true, false)
    const val LIMIT = 1048576
    private val pair = Regex("""_L\s+(?:0[xX])?([0-9a-fA-F]{1,8})\s+(?:0[xX])?([0-9a-fA-F]{1,8})""")

    override fun parse(
        text: String,
        disc: String,
        requireHeader: Boolean,
    ): List<CheatEntry> {
        require(text.toByteArray().size in 1..LIMIT && '\u0000' !in text && '\uFFFD' !in text)
        val entries = mutableListOf<CheatEntry>()
        val names = mutableSetOf<String>()
        var header = false
        var name = ""
        var enabled = false
        val lines = mutableListOf<String>()
        val notes = mutableListOf<String>()

        fun finish() {
            if (name.isEmpty()) return
            // Distinct named options can use identical command blocks.
            require(
                lines.isNotEmpty() && names.add(name.lowercase()),
            ) { "Empty or duplicate cheat." }
            entries += CheatEntry(name, enabled, lines.toList(), notes.toList())
            lines.clear()
            notes.clear()
        }
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            require(raw.toByteArray().size <= 2000)
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("//") || line.startsWith("#") -> notes += line
                line.startsWith("_S ") -> {
                    val id = line.drop(3).trim()
                    require(
                        !header && name.isEmpty() &&
                            (
                                id == disc || (
                                    disc.matches(Regex("[A-Z]{4}[0-9]{5}")) &&
                                        id == disc.take(4) + "-" + disc.drop(4)
                                )
                            ),
                    ) {
                        "Wrong disc or multiple games."
                    }
                    header = true
                }
                line.startsWith("_G ") && name.isEmpty() -> Unit
                line.startsWith("_C0 ") || line.startsWith("_C1 ") -> {
                    finish()
                    enabled = line[2] == '1'
                    name = line.drop(4).trim()
                    require(name.isNotEmpty() && entries.size < 4096)
                }
                else -> {
                    val match = pair.matchEntire(line.substringBefore("//").trim())
                    require(name.isNotEmpty() && match != null) { "Unsupported CWCheat line." }
                    val (a, b) = match.destructured
                    lines += "_L 0x" + a.uppercase().padStart(8, '0') + " 0x" + b.uppercase().padStart(8, '0')
                }
            }
        }
        finish()
        require(entries.isNotEmpty() && (!requireHeader || header)) { "Choose a file with the matching disc ID." }
        return entries
    }

    override fun render(
        disc: String,
        entries: List<CheatEntry>,
    ) = buildString {
        appendLine("_S $disc")
        for (entry in entries) {
            appendLine("_C" + (if (entry.enabled) "1 " else "0 ") + entry.name)
            entry.notes.forEach { appendLine(it) }
            entry.lines.forEach { appendLine(it) }
        }
    }
}

internal fun File.readDefinitions(): String {
    require(isFile && canonicalFile == absoluteFile && length() in 0..CwCheat.LIMIT.toLong())
    return readText()
}

internal fun File.publish(text: String) {
    val folder = checkNotNull(parentFile)
    require(canonicalFile == absoluteFile && !Files.isSymbolicLink(toPath()) && (folder.isDirectory || folder.mkdirs()))
    val temp = File.createTempFile("selection-", ".tmp", folder)
    try {
        temp.outputStream().use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        Files.move(temp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temp.delete()
    }
}

/** Per player, cartridge and disc. Only the launch projection is shared by discs on the same stick. */
internal class CheatSelection(
    root: File,
    player: String,
    cartridge: String,
    val disc: String,
    val adapter: CheatAdapter = CwCheat,
    private val installed: String? = null,
) {
    private val file: File

    init {
        require(player.isNotBlank() && cartridge.isNotBlank() && disc.isNotBlank())
        val key =
            listOf(
                player,
                cartridge,
                disc,
                installed.orEmpty(),
            ).joinToString("/") { UUID.nameUUIDFromBytes(it.toByteArray()).toString() }
        file = File(root, "$key.ini")
    }

    val defaults by lazy { installed?.let { adapter.parse(it, disc) }.orEmpty() }

    fun read(): List<CheatEntry>? = if (file.exists()) adapter.parse(file.readDefinitions(), disc, true) else null

    fun save(items: List<CheatEntry>) {
        val data = adapter.render(disc, items)
        require(adapter.parse(data, disc, true).map { it.name to it.enabled } == items.map { it.name to it.enabled })
        file.publish(data)
    }

    fun append(
        items: List<CheatEntry>,
        text: String,
        header: Boolean,
    ): List<CheatEntry> {
        require(adapter.capabilities.importable)
        val imported = adapter.parse(text, disc, header).map { it.copy(enabled = false) }
        val combined = items + imported
        adapter.parse(adapter.render(disc, combined), disc, true)
        return combined
    }
}

/** A private working file is linked only at boot. Leave the original INI intact. */
internal class CheatProjection(root: File, disc: String, private val edition: Boolean) {
    private val folder = File(root, "PSP/Cheats")
    private val link = File(folder, "$disc.ini")
    private val active = File(root, ".cartdeck-cw/$disc.active")
    private val original = File(root, ".cartdeck-cw/$disc.original")
    private val local = File(root, "edition-cheats.ini")

    init {
        require(root.isAbsolute && root.canonicalFile == root && folder.canonicalFile == folder)
        require(disc.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _-]{0,63}")) && disc == disc.trim())
        require(listOf(active, original, local).all { it.canonicalFile == it && !Files.isSymbolicLink(it.toPath()) })
    }

    fun installed(): File? {
        if (Files.isSymbolicLink(link.toPath())) {
            val dest = Files.readSymbolicLink(link.toPath())
            require(dest == active.toPath() || (edition && dest == local.toPath()))
            if (edition && local.exists()) return local
            return original.takeIf { it.exists() }
        }
        if (link.exists()) {
            check(!original.exists() && link.isFile && link.canonicalFile == link)
            return link
        }
        return original.takeIf { it.exists() }
    }

    fun project(data: String?) {
        val source = installed()
        val path = link.toPath()
        if (data == null) {
            if (Files.isSymbolicLink(path) && Files.readSymbolicLink(path) == active.toPath()) Files.delete(path)
            if (source == original && !link.exists()) Files.move(original.toPath(), path)
            if (source == local && !Files.isSymbolicLink(path)) Files.createSymbolicLink(path, local.toPath())
            return
        }
        require(data.toByteArray().size in 1..CwCheat.LIMIT)
        check(folder.isDirectory || folder.mkdirs())
        active.publish(data)
        if (Files.isSymbolicLink(path) && Files.readSymbolicLink(path) == active.toPath()) return
        if (source == link) Files.move(path, original.toPath())
        try {
            if (Files.isSymbolicLink(path)) Files.delete(path)
            Files.createSymbolicLink(path, active.toPath())
        } catch (e: Exception) {
            if (!Files.isSymbolicLink(path) && !link.exists()) {
                if (source == link) Files.move(original.toPath(), path)
                if (source == local) Files.createSymbolicLink(path, local.toPath())
            }
            throw e
        }
    }
}
