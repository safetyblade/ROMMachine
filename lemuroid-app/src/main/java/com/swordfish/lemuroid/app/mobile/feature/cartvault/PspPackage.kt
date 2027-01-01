package com.swordfish.lemuroid.app.mobile.feature.cartvault

import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.storage.local.ArchiveReader
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipFile

internal data class PspPart(
    val path: String,
    val file: File,
    val hash: String,
    val bytes: Long,
    val variant: String? = null,
    val targetId: String? = null,
    val installedGroup: String? = null,
    val slot: String? = null,
    val additions: Int = 0,
    val retained: Int = 0,
    val required: Long = 0,
    val available: Long = 0,
) {
    val group get() = installedGroup ?: variant?.let { "DLC/$it" } ?: path.split('/').take(2).joinToString("/")
}

internal const val EMPTY_SHA = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

internal fun PspPart.verifyDiscInput() {
    val relative = path.removePrefix("DISC/root/")
    require(file.isFile && file.length() == bytes && bytes in 0 until PSP_IMAGE_LIMIT) {
        "Incomplete or unsupported disc entry. Check $relative."
    }
    if (bytes == 0L) {
        require(hash == EMPTY_SHA) { "Unverified empty disc entry. Check $relative." }
        require(relative.uppercase() !in setOf("UMD_DATA.BIN", "PSP_GAME/PARAM.SFO", "PSP_GAME/SYSDIR/EBOOT.BIN")) {
            "Required PSP file is empty. Restore $relative."
        }
    }
}

private val standardId = Regex("[A-Z]{4}[0-9]{5}")

private fun otherRegion(
    group: String,
    disc: String,
): Boolean {
    if (!standardId.matches(disc) || !group.startsWith("SAVEDATA/") && !group.startsWith("GAME/"))return false
    val code = group.substringAfter('/').take(9)
    return standardId.matches(code) && code != disc
}

private fun destinationKey(path: String) = Normalizer.normalize(path, Normalizer.Form.NFC).lowercase()

internal enum class DiscMethod(val label: String) {
    DIRECTORY("Launch extracted folder with PPSSPP Modern"),
    ASSEMBLE("Build from supplied disc files"),
    OVERLAY("Apply replacements to a copy of the game"),
    IMAGE("Install supplied game image"),
    BINARY("Apply binary patch"),
    RESOURCES("Install Memory Stick resources"),
}

internal suspend fun choosePspLaunch(
    previousFile: String?,
    ask: suspend () -> DiscMethod,
): DiscMethod = if (previousFile?.endsWith(".${PspDirectory.EXT}") == true) DiscMethod.DIRECTORY else ask()

internal fun PspPlan.needsSeparateFolder(previousFile: String?) =
    inspection.method == DiscMethod.DIRECTORY && previousFile != null && !previousFile.endsWith(".${PspDirectory.EXT}")

internal fun PspPlan.separateTitle() = (disc.title?.takeIf { it.isNotBlank() } ?: "PSP").take(78) + " · New progress"

internal data class PspInspection(
    val method: DiscMethod = DiscMethod.RESOURCES,
    val original: PspDisc? = null,
    val input: Long = 0,
    val staged: Long = 0,
    val empty: Int = 0,
    val skipped: Map<String, Int> = emptyMap(),
    val evidence: String = "existing",
    val skippedBytes: Long = 0,
)

internal data class PspPlan(
    val disc: PspDisc,
    val parts: List<PspPart>,
    val patches: List<PatchChoice>,
    val image: PspPart?,
    val ignored: Int,
    val inspection: PspInspection = PspInspection(),
    val includeSave: Boolean = false,
    val saveAliases: Map<String, String> = emptyMap(),
    val namesApproved: Boolean = false,
    val overlayCount: Int = 0,
    val assembledCount: Int = 0,
    val completeConfirmed: Boolean = false,
    val copyGroup: String = "",
    val enabled: Set<String> =
        parts.groupBy { it.group }.filter { (group, files) ->
            !group.startsWith("DLC/") && !otherRegion(group, disc.id) &&
                files.none { it.targetId != null && it.targetId != disc.id }
        }.keys,
    val inventory: DlcInventory? = null,
    val replaceApproved: Boolean = false,
    val instructions: Map<String, String> = emptyMap(),
) {
    val additions get() = image?.additions ?: 0
    val groups by lazy { parts.groupBy { it.group } }
    val excluded by lazy {
        groups.filter { (group, files) ->
            otherRegion(group, disc.id) || files.any { it.targetId != null && it.targetId != disc.id }
        }.keys
    }
    private val alternatives by lazy {
        val owners = mutableMapOf<String, MutableSet<String>>()
        for (file in parts) if (file.path.startsWith("GAME/") || file.path.startsWith("SAVEDATA/")) {
            file.slot?.let { owners.getOrPut("slot:$it") { mutableSetOf() }.add(file.group) }
            owners.getOrPut(destinationKey(file.path)) { mutableSetOf() }.add(file.group)
        }
        owners.values.filter { it.size > 1 }.distinct()
    }

    fun conflicts(group: String) = alternatives.filter { group in it }.flatten().toSet() - group

    val removed get() = groups.keys.filter { it.startsWith("Installed · ") && it !in enabled }

    val availableSaves get() = groups.keys.filter { it.startsWith("SAVEDATA/") && it !in excluded }

    val saveChoices get() = alternatives.filter { set -> set.any { it in availableSaves } }
    val needsSaveChoice get() = includeSave && saveChoices.any { set -> set.count { it in enabled } != 1 }
    private val multipleChoices get() =
        alternatives.any { set ->
            set.count { it in enabled && (includeSave || !it.startsWith("SAVEDATA/")) } > 1
        }

    fun newCartridge(): PspPlan {
        if (inventory != null || availableSaves.isEmpty()) return this
        val bundled = image != null || "TEXTURES/${disc.id}" in groups || "Cheats/${disc.id}.ini" in groups
        val matching =
            availableSaves.filter {
                val slot = groups.getValue(it).first().path.split('/')[1]
                if (standardId.matches(disc.id)) {
                    slot.startsWith(disc.id)
                } else {
                    !standardId.matches(slot.take(9)) &&
                        (bundled || it in saveAliases || slot.startsWith(disc.id))
                }
            }
        if (matching.isEmpty()) return this
        return copy(
            enabled = (enabled - availableSaves.toSet() + matching) - saveChoices.flatten().toSet(),
            includeSave = true,
        )
    }

    fun useBundledSaves(): PspPlan {
        require(inventory == null && availableSaves.isNotEmpty())
        return copy(
            enabled = enabled + (availableSaves - saveChoices.flatten().toSet()),
            includeSave = true,
            copyGroup = "",
            replaceApproved = false,
            namesApproved = false,
        )
    }

    fun toggle(group: String): PspPlan {
        require(group in groups && group !in excluded)
        require(inventory == null || groups.getValue(group).first().path.startsWith("GAME/"))
        val save = group.startsWith("SAVEDATA/")
        val next =
            if (save && !includeSave) {
                enabled.filterNot { it.startsWith("SAVEDATA/") }.toSet() + group
            } else if (group in enabled) {
                enabled - group
            } else {
                val collisions = alternatives.filter { group in it }.flatten().toSet()
                enabled - collisions + group
            }
        return copy(
            enabled = next,
            namesApproved = namesApproved && !save,
            replaceApproved = false,
            copyGroup = if (save) "" else copyGroup,
            includeSave =
                (save || includeSave) &&
                    next.any {
                        it.startsWith("SAVEDATA/")
                    },
        )
    }

    val selectedAliases get() = saveAliases.filterKeys { includeSave && it in enabled }
    val namesReady get() = selectedAliases.isEmpty() || namesApproved

    val ready get() =
        namesReady && !needsSaveChoice &&
            (assembledCount == 0 || completeConfirmed) &&
            enabled.none { it in excluded } &&
            !multipleChoices &&
            (copyGroup.isEmpty() || copyGroup.startsWith(disc.id)) &&
            (removed.isNotEmpty() || resources.isNotEmpty() || image != null || patches.any { it.format != "PSP" }) &&
            mismatch.isEmpty()

    val resources by lazy {
        groups.filterKeys {
            it in enabled && (includeSave || !it.startsWith("SAVEDATA/"))
        }.values.flatten()
    }
    val bytes by lazy { resources.sumOf { it.bytes } }
    val mismatch get() = enabled.filter { it.startsWith("TEXTURES/") && it.substringAfter('/') != disc.id }

    fun fingerprint(patch: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("PSP-1\n$patch\n".toByteArray())
        resources.sortedBy { it.path }.forEach { digest.update("${it.hash} ${it.path}\n".toByteArray()) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun validate(actual: PspDisc) {
        require(assembledCount == 0 || completeConfirmed) { "Confirm the complete disc or select the base ISO first." }
        require(namesReady && (selectedAliases.isEmpty() || actual.id == disc.id && !standardId.matches(actual.id))) {
            "Review custom save names for this modified game."
        }
        val selected = resources
        require(!needsSaveChoice) { "Choose a bundled save variant or Fresh progress." }
        require(!multipleChoices) { "Choose one variant per slot." }
        require(
            selected.all {
                it.targetId == null || it.targetId == actual.id
            },
        ) { "A selected PSP resource targets another game." }
        require(selected.none { it.variant != null } || actual.id == disc.id) { "Review DLC against the patched game." }
        require(selected.map { destinationKey(it.path) }.distinct().size == selected.size) {
            "Choose one version of each overlapping DLC file."
        }
        val standard = Regex("[A-Z]{4}[0-9]{5}")
        require(
            copyGroup.isEmpty() ||
                (copyGroup.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) && copyGroup.startsWith(actual.id)),
        ) {
            "Choose an existing save group for ${actual.id}."
        }
        require(
            removed.isNotEmpty() || resources.isNotEmpty() || image != null ||
                patches.any {
                    it.format != "PSP"
                },
        ) { "Select game resources or a save to install." }
        for (group in enabled) {
            val id = group.substringAfter('/')
            if (group.startsWith("Cheats/")) {
                require(id == "${actual.id}.ini") { "Cheat configuration targets another game." }
            }
            if (group.startsWith("TEXTURES/")) {
                require(id == actual.id) {
                    "Select a base with disc ID $id or deselect this texture pack."
                }
            }
            if (group.startsWith("SAVEDATA/") && !includeSave) continue
            if (standard.matches(actual.id) && standard.matches(id.take(9))) {
                require(id.startsWith(actual.id)) {
                    "Different regional content: $id. Select the matching variant."
                }
            }
        }
    }

    fun writeVerification(
        work: File,
        actual: PspDisc,
        output: File,
        digest: String,
        free: Long,
        required: Long,
    ) {
        fun identity(value: PspDisc?): String {
            val id = value?.id?.takeIf(standardId::matches) ?: if (value == null)"none" else "custom"
            val revision = value?.version?.takeIf { it.matches(Regex("[0-9.]{1,10}")) } ?: "unknown"
            return "$id@$revision"
        }
        val checked = assembledCount + overlayCount
        val retained = image?.retained ?: 0
        val groups = resources.groupingBy { it.path.substringBefore('/') }.eachCount()
        File(work, "psp-install-v2").writeText(
            listOf(
                "PSP-2 verified method=${inspection.method} evidence=${inspection.evidence}",
                "base=${identity(inspection.original)} output=${identity(actual)}",
                "inputBytes=${inspection.input} stagedBytes=${inspection.staged}",
                "discRequired=${image?.required ?: 0} discAvailable=${image?.available ?: 0}",
                "publishRequired=$required publishAvailable=$free",
                "replaced=${overlayCount - additions} added=$additions empty=${inspection.empty} retained=$retained",
                "checked=$checked manifestFiles=${if (checked > 0) (checked + retained).toString() else "unknown"}",
                "ignored=$ignored skippedBytes=${inspection.skippedBytes}",
                "reasons=${inspection.skipped} excludedGroups=${excluded.size}",
                if (output.extension == PspDirectory.EXT) {
                    "media=folder descriptorSha256=$digest"
                } else {
                    "imageBytes=${output.length()} sha256=$digest"
                },
                "found=${parts.groupingBy { it.path.substringBefore('/') }.eachCount()} includeSave=$includeSave",
                "resources=$groups bytes=$bytes",
            ).joinToString("\n"),
        )
    }

    fun deploy(
        work: File,
        actual: PspDisc,
        tick: (String, Long) -> Unit,
    ) {
        validate(actual)
        val root = File(work, "psp-content/PSP")
        check(root.mkdirs())
        var total = 0L
        val receipt = mutableListOf("PSP-1", actual.id, copyGroup)
        for (part in resources) {
            val dest = File(root, part.path)
            check(dest.canonicalFile == dest.absoluteFile && !dest.exists())
            check(dest.parentFile!!.isDirectory || dest.parentFile!!.mkdirs())
            check(
                part.file.length() == part.bytes && part.file.inputStream().use {
                    it.digestTo(dest) { n -> tick("Installing PSP components", total + n) }
                } == part.hash,
            )
            check(
                dest.inputStream().use { it.digestTo(null) { n -> tick("Verifying", total + n) } } == part.hash,
            )
            total += part.bytes
            receipt += "${part.hash} ${part.bytes} ${part.path}"
        }
        val approvals =
            inventory?.saveApprovals ?: selectedAliases.map { (group, declared) ->
                val metadata = groups.getValue(group).single { it.path.endsWith("/PARAM.SFO") }
                "${metadata.hash} ${metadata.path.split('/')[1]} $declared"
            }
        if (approvals.isNotEmpty()) File(work, "psp-save-names").writeText(approvals.joinToString("\n"))
        val code = actual.id.takeIf { it.matches(Regex("[A-Z]{4}[0-9]{5}")) } ?: "custom"
        val version = actual.version?.takeIf { it.matches(Regex("[0-9.]{1,10}")) } ?: "unknown"
        val components = resources.filter { it.path.startsWith("GAME/") }
        if (components.isNotEmpty()) {
            val used = mutableSetOf<String>()
            File(work, "psp-components").bufferedWriter().use { index ->
                for ((group, files) in components.groupBy { it.group }) {
                    val prefix = group.removePrefix("Installed · ")
                    var name = prefix
                    var suffix = 1
                    while (!used.add(name)) name = "$prefix (${++suffix})"
                    for (part in files) index.write(part.path + "\t" + name + "\n")
                }
            }
        }
        val oldDisc = inventory?.directory?.let { File(it, "psp-disc") }
        val info = File(work, "psp-disc")
        if (oldDisc != null && oldDisc.isFile && oldDisc.canonicalFile == oldDisc && oldDisc.length() <= 256) {
            oldDisc.copyTo(info)
        } else {
            val mode =
                when {
                    overlayCount > 0 -> "overlay"
                    inspection.method == DiscMethod.DIRECTORY -> "folder"
                    assembledCount > 0 -> "assembled"
                    patches.any { it.format != "PSP" } -> "binary"
                    image != null -> "image"
                    else -> "resources"
                }
            val checked = overlayCount + assembledCount
            val counts = "replacements=${overlayCount - additions} verifiedFiles=$checked"
            val added = if (additions > 0)" added=$additions" else ""
            info.writeText("disc=$code revision=$version mode=$mode $counts$added")
        }
        File(work, "psp-receipt").writeText(receipt.joinToString("\n") + "\n")
    }
}

/** Never unpack archive paths directly. Each staged entry has an opaque local name. */
internal class PspPackage(private val root: File, private val tick: (String, Long) -> Unit) {
    private var textureDisc: String? = null
    private val addonParts = mutableListOf<PspPart>()

    fun textureImport(disc: String) {
        require(count == 0 && PspEdition.validCheatId(disc))
        textureDisc = disc
    }

    fun textureGroups(): Map<String, Map<String, File>> {
        val disc = requireNotNull(textureDisc)
        require(addonParts.isNotEmpty()) { "Choose a texture pack with supported images." }
        val result = linkedMapOf<String, MutableMap<String, File>>()
        val hashes = Regex("[a-fA-F0-9]{16,32}(?:_[0-9]+)?")
        for (part in addonParts) {
            val nodes = path(part.path)
            val index = nodes.indexOfFirst { it.equals("TEXTURES", true) }
            val owner = nodes.getOrNull(index + 1)
            if (index >= 0 && owner != null && standardId.matches(owner.uppercase())) {
                require(
                    owner.equals(disc, true),
                ) {
                    "Texture pack targets a different game."
                }
            }
            val game = nodes.indexOfFirst { it.equals(disc, true) }
            val relative = nodes.drop(if (game >= 0) game + 1 else index + 1)
            val hashed = hashes.matches(nodes.last().substringBeforeLast('.'))
            val label = if (hashed) relative.dropLast(1).joinToString("/") else ""
            val dest = if (hashed) nodes.last() else relative.joinToString("/")
            val group = result.getOrPut(label) { linkedMapOf() }
            require(group.put(dest, part.file) == null) { "Duplicate texture path. Choose one variant." }
        }
        return result
    }

    private val saveSources = mutableMapOf<String, MutableSet<String>>()
    private val parts = linkedMapOf<String, PspPart>()
    private val dlc = mutableListOf<PspPart>()
    private val instructions = mutableMapOf<String, String>()
    private val loose = mutableListOf<PspPart>()
    private val patches = mutableListOf<PatchChoice>()
    private var image: PspPart? = null
    private var ignored = 0
    private val reasons = mutableMapOf<String, Int>()
    private var entryDetail = "awaiting_input"

    fun diagnostics(): String = "entries=$count selected=$inputBytes unpacked=$stagedBytes $entryDetail"

    private var inputBytes = 0L
    private var stagedBytes = 0L

    private var skippedBytes = 0L

    private fun skip(
        reason: String,
        bytes: Long = 0,
    ) {
        skippedBytes += bytes
        ignored += 1
        val bucket = if (reasons.size < 16 || reason in reasons) reason else "other"
        reasons[bucket] = (reasons[bucket] ?: 0) + 1
    }

    private var count = 0
    private var total = 0L
    private val images = setOf("png", "ktx2", "dds", "zim", "jpg", "webp", "basis")
    private val excluded =
        setOf(
            "exe", "cmd", "bat", "sh", "dll", "prx", "elf", "pbp", "ps1",
            "py", "js", "so", "apk", "iso", "cso", "ppst", "vbs", "lnk", "com", "zip", "rar", "7z",
        )

    private fun path(name: String): List<String> {
        val nodes = name.removeSuffix("/").split('/')
        require(
            name.length in 1..768 && nodes.size <= 32 &&
                nodes.all {
                    it.isNotBlank() && it != "." && it != ".." && it.length <= 240 &&
                        it.none {
                                c ->
                            c.isISOControl() || c in "\\:"
                        }
                },
        ) { "Unsafe PSP component path" }
        return nodes
    }

    private fun key(value: String) = Normalizer.normalize(value, Normalizer.Form.NFC).lowercase()

    private val directories = linkedSetOf<String>()
    private var wrapper: String? = null

    private fun checkRoot(
        nodes: List<String>,
        anchor: Int,
    ) {
        val prefix = key(nodes.take(anchor).joinToString("/"))
        require(wrapper == null || wrapper == prefix) { "Multiple PSP disc roots. Select just one game folder." }
        wrapper = prefix
    }

    fun directory(name: String) {
        val nodes = path(name)
        val anchor = nodes.indexOfFirst { it.equals("PSP_GAME", true) }
        if (anchor < 0) return
        checkRoot(nodes, anchor)
        directories += (listOf("PSP_GAME") + nodes.drop(anchor + 1)).joinToString("/")
        require(directories.size <= 8192) { "Too many disc directories." }
    }

    private fun stage(
        name: String,
        input: InputStream,
        size: Long? = null,
        crc: Long? = null,
        depth: Int = 0,
        confirmedEmpty: () -> Boolean = { false },
    ) {
        entryDetail = "index=${count + 1} bytes=${size ?: -1} crc=${crc ?: -1}"
        val nodes = path(name)
        require(!nodes.last().equals(".ppsspp-index.lst", true) || nodes.any { it.equals("PSP_GAME", true) }) {
            "Custom PPSSPP sector indexes require a compatible prebuilt ISO."
        }
        require(++count <= 50000) { "More than 50,000 files in this installation." }
        tick("Inspecting PSP files", total)
        val anchor = nodes.indexOfFirst { it.equals("PSP_GAME", true) }
        if (anchor >= 0) checkRoot(nodes, anchor)
        val bare = nodes.indexOfFirst { it.uppercase() in setOf("SYSDIR", "USRDIR") }
        val discPath =
            when {
                anchor >= 0 -> "PSP_GAME/" + nodes.drop(anchor + 1).joinToString("/")
                bare >= 0 && nodes.take(bare).none { it.uppercase() in setOf("TEXTURES", "GAME", "SAVEDATA") } ->
                    "PSP_GAME/" + nodes.drop(bare).joinToString("/")
                nodes.last().equals("UMD_DATA.BIN", true) -> "UMD_DATA.BIN"
                else -> null
            }
        if (size != null) {
            require(size >= 0 && size <= root.usableSpace - 70 * MB) {
                "Insufficient space for the next PSP file. Free storage and retry."
            }
        }
        val stream = input.buffered()
        stream.mark(8)
        val empty = stream.read() < 0
        if (empty && discPath == null) {
            require(size == null || size == 0L) { "Truncated ZIP entry. Download a complete archive." }
            skip("emptyNonDisc")
            return
        }
        stream.reset()
        val file = File(root, "part-$count")
        val checked = CheckedInputStream(stream, CRC32())
        require(file.parentFile!!.usableSpace > 70 * MB) { "Insufficient staging space." }
        val hash =
            if (empty) {
                require((size == 0L && (crc == null || crc == 0L)) || (size == null && confirmedEmpty())) {
                    "Empty disc resource. Select the full archive."
                }
                check(file.createNewFile())
                MessageDigest.getInstance("SHA-256").digest().joinToString("") { "%02x".format(it) }
            } else {
                checked.digestTo(file) { n ->
                    require(total + n <= (12L shl 30) && (size == null || n <= size)) { "PSP staging limit exceeded." }
                    if (n % MB < 131072) tick("Inspecting PSP files", total + n)
                }
            }
        total += file.length()
        require(size == null || (size == file.length() && (crc == null || checked.checksum.value == crc))) {
            "Incomplete PSP file or failed CRC. Select the complete package."
        }
        if (depth == 0) inputBytes += file.length()
        val part = PspPart(name, file, hash, file.length())
        val magic = if (part.bytes < 4) 0 else RandomAccessFile(file, "r").use { it.readInt() }
        if (discPath != null || magic !in setOf(0x504b0304, 0x377abcaf)) stagedBytes += file.length()
        val index = nodes.indexOfFirst { it.uppercase() in setOf("TEXTURES", "GAME", "SAVEDATA") }
        when {
            textureDisc != null && discPath != null -> error("Choose a texture add-on without a game image.")
            discPath != null -> {
                require(!discPath.endsWith("/")) { "Select a file inside PSP_GAME." }
                val dest = "DISC/root/$discPath"
                require(parts.put(key(dest), part.copy(path = dest)) == null) { "Duplicate disc path" }
            }
            magic == 0x52617221 -> error("RAR is unsupported. Select the extracted folder or ZIP.")
            magic == 0x504b0304 || magic == 0x377abcaf -> {
                require(
                    depth == 0 || (
                        depth == 1 && nodes.last().equals("textures.zip", true) &&
                            (index < 0 || nodes[index].equals("TEXTURES", true))
                    ),
                ) {
                    "Select nested archives separately."
                }
                val packed =
                    if (magic == 0x377abcaf) {
                        val zip = File(root, "archive-$count.zip")
                        ArchiveReader.stageSevenZip(
                            file,
                            zip,
                            minOf(file.usableSpace - 70 * MB, (12L shl 30) - total),
                            onDirectory = ::directory,
                        ) {
                            tick("Opening 7z", it)
                        }
                        check(file.delete())
                        zip
                    } else {
                        file
                    }
                val prefix = if (depth == 1 && index >= 0) nodes.dropLast(1).joinToString("/") + "/" else ""
                checkZip(packed)
                ZipFile(packed).use { zip ->
                    var expanded = 0L
                    for (entry in zip.entries().asSequence()) {
                        if (entry.isDirectory) continue
                        require(entry.size in 0..PSP_IMAGE_LIMIT) { "Invalid ZIP size or file above 4 GiB." }
                        expanded += entry.size
                        require(expanded + total <= (12L shl 30)) { "Expanded package exceeds the staging limit." }
                    }
                    entryDetail = "archiveBytes=${packed.length()} expandedBytes=$expanded free=${root.usableSpace}"
                    require(expanded + 70 * MB <= root.usableSpace) {
                        "Free space to unpack ${(expanded + MB - 1) / MB} MiB, plus room for the game."
                    }
                    val names = mutableSetOf<String>()
                    for (e in zip.entries().asSequence()) {
                        path(e.name)
                        require(names.add(key(e.name.removeSuffix("/")))) { "Duplicate archive path" }
                        if (e.isDirectory) {
                            directory(prefix + e.name)
                            continue
                        }
                        require(
                            e.size in 0..(4L shl 30) && e.size <= root.usableSpace - 70 * MB,
                        ) { "Oversized entry or insufficient storage" }
                        zip.getInputStream(e).use { stage(prefix + e.name, it, e.size, e.crc, depth + 1) }
                    }
                }
                check(packed.delete())
            }
            textureDisc != null -> {
                val ext = nodes.last().substringAfterLast('.', "").lowercase()
                if (ext in images && nodes.none { it.startsWith(".") || it == "__MACOSX" }) {
                    require(part.bytes > 0 && magic !in setOf(0x7f454c46, 0x00504250, 0x7e505350))
                    if (ext == "png") require(magic == 0x89504e47.toInt()) { "Invalid PNG texture." }
                    addonParts += part
                } else {
                    check(file.delete())
                }
            }
            else -> {
                // A document provider can prefix the selected disc folder with GAME/<name>.
                // Wait for PSP_GAME to establish the exact wrapper, regardless of traversal order.
                if (index >= 0 && nodes[index].equals("GAME", true) &&
                    nodes.drop(index + 1).any { it.uppercase() in companionRoots }
                ) {
                    pending += part to magic
                } else {
                    classify(part, magic, nodes)
                }
            }
        }
    }

    private val companionRoots = setOf("TEXTURES", "SAVEDATA", "CHEATS")
    private val pending = mutableListOf<Pair<PspPart, Int>>()

    // Limit receipt cardinality and never copy user filenames or arbitrary suffixes into support reports.
    private val reportedExtensions =
        setOf(
            "txt", "json", "xml", "bin", "ktx", "jpeg", "gif", "bmp", "tga", "psd", "dat", "db",
            "tmp", "bak", "jpg", "png", "ini", "webp", "zip", "exe", "dll", "dds", "zst", "mp3", "wav",
        )

    private fun suffix(ext: String) =
        when {
            ext.isEmpty() -> "-noExtension"
            ext in reportedExtensions -> "-$ext"
            else -> "-other"
        }

    private fun classify(
        part: PspPart,
        magic: Int,
        nodes: List<String>,
    ) {
        val name = part.path
        val file = part.file
        val hash = part.hash
        val ext = nodes.last().substringAfterLast('.', "").lowercase()
        val index = nodes.indexOfFirst { it.uppercase() in setOf("TEXTURES", "GAME", "SAVEDATA") }
        when {
            index < 0 && magic in PatchInputs.signatures -> {
                require(patches.size < 64)
                patches += PatchInputs.inspect(file, nodes.last(), name, hash, 0L)
                check(!File(root, hash).exists() && file.renameTo(File(root, hash)))
            }
            index < 0 && ext in setOf("iso", "cso") -> {
                require(image == null) { "Choose a single PSP image." }
                image = part
            }
            index < 0 && ext == "ini" && (
                nodes.dropLast(1).lastOrNull().equals("Cheats", true) ||
                    standardId.matches(nodes.last().dropLast(4).uppercase())
            ) -> {
                val stem = nodes.last().dropLast(4)
                val id = if (standardId.matches(stem.uppercase()))stem.uppercase() else stem
                require(PspEdition.validCheatId(id) && part.bytes in 1..MB) {
                    "Choose a PPSSPP cheat INI named for its disc ID, up to 1 MiB."
                }
                val text = file.readText().removePrefix("\uFEFF")
                val lines = text.lineSequence().map { it.trim() }
                require(
                    '\u0000' !in text &&
                        lines.filter { it.startsWith("_S") }.all {
                            val target = it.drop(2).trim()
                            target == id || (standardId.matches(id) && target.replace("-", "") == id)
                        } &&
                        lines.any { it.startsWith("_C0 ") || it.startsWith("_C1 ") } &&
                        lines.any { it.startsWith("_L ") },
                ) { "Check the cheat configuration format and its game ID." }
                val dest = "Cheats/$id.ini"
                require(parts.put(key(dest), part.copy(path = dest, targetId = id)) == null) {
                    "Choose only one cheat configuration per game."
                }
            }
            index < 0 && ext == "edat" && nodes.none { it.startsWith(".") || it == "__MACOSX" } -> {
                require(magic !in setOf(0x7f454c46, 0x00504250, 0x7e505350)) { "Executable in place of DLC" }
                dlc += part
            }
            index < 0 && nodes.last().equals("readme.txt", true) -> {
                if (instructions.size < 32 && file.length() <= 32768) {
                    instructions[name.substringBeforeLast('/', "")] =
                        file.readText().filter {
                            it == '\n' || !it.isISOControl() && it !in '\u202a'..'\u202e'
                        }.take(2048)
                }
                skip("readme", part.bytes)
            }
            else -> {
                if (index < 0 && ext !in excluded && nodes.none { it.startsWith(".") || it == "__MACOSX" } &&
                    magic !in setOf(0x7f454c46, 0x00504250, 0x7e505350)
                ) {
                    loose += part
                    if (ext !in images && ext != "ini")return
                }
                val relative =
                    when {
                        index >= 0 && index + 2 < nodes.size -> listOf(nodes[index].uppercase()) + nodes.drop(index + 1)
                        nodes.last().equals("textures.ini", true) || ext in images ->
                            listOf("TEXTURES", "@disc") + nodes
                        else -> emptyList()
                    }
                // A texture index may reference images under dot-prefixed asset directories.
                // Keep hidden leaves and wrappers out. path() already rejects traversal components.
                val nestedTexture =
                    index >= 0 && relative.firstOrNull() == "TEXTURES" &&
                        ext in images && nodes.size > index + 3 && nodes.take(index + 2).none { it.startsWith(".") }
                val reason =
                    when {
                        "__MACOSX" in nodes || nodes.last().startsWith(".") -> "hidden"
                        !nestedTexture && nodes.any { it.startsWith(".") } -> "hidden"
                        nodes.last().equals("readme.txt", true) -> "readme"
                        ext in excluded -> "blockedType"
                        magic in setOf(0x7f454c46, 0x00504250, 0x7e505350) -> "executable"
                        relative.isEmpty() -> "unmapped"
                        relative.first() == "TEXTURES" && ext !in images && ext != "ini" -> "texture"
                        else -> null
                    }
                if (reason != null) {
                    check(file.delete())
                    skip(reason + suffix(ext), part.bytes)
                    return
                }
                if (relative.first() == "TEXTURES" && ext == "ini") {
                    require(file.length() <= 16 * MB) { "Texture configuration too large" }
                    file.useLines { lines ->
                        lines.forEach { line ->
                            val value = line.substringAfter('=', "").trim().replace('\\', '/')
                            require(
                                !value.startsWith("/") && ':' !in value && ".." !in value.split('/'),
                            ) { "Unsafe external texture reference" }
                        }
                    }
                }
                val dest = relative.joinToString("/")
                if (relative.first() == "SAVEDATA") {
                    val prefix = nodes.take(index).joinToString("/").ifBlank { "Root" }
                    val group = relative.take(2).joinToString("/")
                    saveSources.getOrPut(key(group)) { mutableSetOf() }.add(prefix)
                    require(
                        parts.put(
                            "save:" + key(part.path),
                            part.copy(path = dest, installedGroup = group + " · " + prefix),
                        ) == null,
                    ) {
                        "Duplicate save file"
                    }
                    return
                }
                val target = if (relative.first() == "GAME" && ext == "edat") contentId(part) else null
                val slot = if (target != null) dlcSlot(file) else null
                require(
                    parts.put(key(dest), part.copy(path = dest, targetId = target, slot = slot)) == null,
                ) { "Conflicting PSP component $dest" }
            }
        }
    }

    fun add(
        name: String,
        input: InputStream,
        declared: Long? = null,
        confirmedEmpty: () -> Boolean = { false },
    ) = stage(name, input, size = declared, confirmedEmpty = confirmedEmpty)

    private fun bareSaves() {
        val groups = mutableMapOf<String, String>()
        for (item in loose.filter { it.path.substringAfterLast('/').equals("PARAM.SFO", true) }) {
            require(item.bytes in 20..1048576) { "Invalid save metadata." }
            val fields = Ps3Metadata.fields(item.file.readBytes())
            require(fields?.get("CATEGORY") == "MS") { "Choose a native PSP save folder or the complete PSP_GAME." }
            val id = requireNotNull(fields?.get("SAVEDATA_DIRECTORY"))
            require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")))
            val parent = item.path.substringBeforeLast('/', "")
            require(
                parent.isEmpty() || parent.substringAfterLast('/') == id,
            ) { "Save directory and metadata disagree." }
            require(groups.put(parent, id) == null)
        }
        for (item in loose) {
            val parent = item.path.substringBeforeLast('/', "")
            val id = groups[parent]
            if (id == null) {
                if (item.file.isFile && key("TEXTURES/@disc/" + item.path) !in parts)skip("unrecognised", item.bytes)
                continue
            }
            val leaf = item.path.substringAfterLast('/')
            if (!item.file.isFile || leaf.endsWith(".txt", true))continue
            parts.remove(key("TEXTURES/@disc/" + item.path))
            val group = "SAVEDATA/$id"
            val prefix = parent.substringBeforeLast('/', "")
            saveSources.getOrPut(key(group)) { mutableSetOf() }.add(prefix)
            val saved = item.copy(path = "$group/$leaf", installedGroup = "$group · $prefix")
            require(parts.put("save:" + key(item.path), saved) == null) { "Duplicate native save file." }
        }
    }

    // Only inspect public content IDs. Preserve the resource bytes for the guest and its licence checks.
    private fun dlcPart(
        file: PspPart,
        disc: PspDisc,
    ): PspPart {
        require(standardId.matches(disc.id)) { "For a custom ID supply the author's PSP/GAME directory." }
        val parent = file.path.substringBeforeLast('/', "")
        val leaf = file.path.substringAfterLast('/')
        val folderId = parent.substringAfterLast('/').takeIf(standardId::matches)
        val embedded = contentId(file)
        require(folderId == null || embedded == null || folderId == embedded) { "Conflicting DLC game IDs." }
        return file.copy(
            path = "GAME/${disc.id}/$leaf",
            variant =
                parent.ifEmpty {
                    "Loose files"
                },
            targetId = embedded ?: folderId,
            slot = dlcSlot(file.file),
        )
    }

    private fun contentId(file: PspPart): String? {
        val header =
            file.file.inputStream().use { stream ->
                val bytes = ByteArray(minOf(file.bytes, 128L).toInt())
                java.io.DataInputStream(stream).readFully(bytes)
                String(bytes, Charsets.ISO_8859_1)
            }
        return if (header.startsWith("\u0000PSPEDAT")) {
            require(header.length >= 64) { "Incomplete EDAT metadata." }
            Regex("[A-Z]{2}[0-9]{4}-([A-Z]{4}[0-9]{5})_[0-9]{2}-").find(header)?.groupValues?.get(1)
        } else {
            null
        }
    }

    private fun discEntry(path: String) = parts[key("DISC/root/$path")]

    private fun hasBootPair() =
        discEntry("PSP_GAME/SYSDIR/EBOOT.BIN") != null &&
            discEntry("PSP_GAME/PARAM.SFO") != null

    private fun hasPayload() =
        parts.values.any {
            it.path.startsWith("DISC/root/PSP_GAME/USRDIR/", true) && it.bytes > 0
        }

    fun canLaunchDirectory() =
        image == null && patches.isEmpty() && hasBootPair() && hasPayload() &&
            discEntry("UMD_DATA.BIN") != null &&
            listOf("PSP_GAME/PARAM.SFO", "PSP_GAME/SYSDIR/EBOOT.BIN").all {
                    path ->
                discEntry(path)?.path == "DISC/root/$path"
            }

    fun needsChoice(base: File?) =
        (base != null || image != null) && hasBootPair() &&
            (image != null || discEntry("UMD_DATA.BIN") == null || !hasPayload())

    fun finish(
        base: File?,
        choice: DiscMethod? = null,
    ): PspPlan {
        pending.forEachIndexed { index, (part, magic) ->
            if (index % 256 == 0) tick("Checking PSP components", stagedBytes)
            val nodes = path(part.path)
            val start =
                nodes.indices.firstOrNull {
                    nodes[it].uppercase() in companionRoots && key(nodes.take(it).joinToString("/")) == wrapper
                } ?: 0
            val relative = nodes.drop(start)
            if (relative.first().equals("Cheats", true) &&
                (relative.size != 2 || !relative.last().endsWith(".ini", true))
            ) {
                skip("cheatLayout", part.bytes)
            } else {
                classify(part, magic, relative)
            }
        }
        pending.clear()
        bareSaves()
        parts.replaceAll { _, part ->
            val group = part.path.split('/').take(2).joinToString("/")
            if (part.path.startsWith("SAVEDATA/") && saveSources[key(group)]?.size == 1) {
                part.copy(installedGroup = null)
            } else {
                part
            }
        }
        tick("Checking PSP saves", 0L)
        val aliases = mutableMapOf<String, String>()
        for ((group, files) in parts.values.filter { it.path.startsWith("SAVEDATA/") }.groupBy { it.group }) {
            entryDetail = "saveFiles=${files.size}"
            val id = files.first().path.split('/')[1]
            require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")))
            val sfo = files.singleOrNull { it.path == "SAVEDATA/$id/PARAM.SFO" }?.file
            require(
                sfo != null && sfo.length() in 20..1048576 && files.size in 2..4096 && files.sumOf {
                    it.bytes
                } <= 512 * MB,
            ) { "Select the complete native save folder for $id." }
            val fields = Ps3Metadata.fields(sfo.readBytes())
            require(fields?.get("CATEGORY") == "MS") { "Unreadable PSP save metadata in $id." }
            val declared = fields?.get("SAVEDATA_DIRECTORY").orEmpty()
            require(declared.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}"))) {
                "Missing or unsafe save identifier in $id."
            }
            if (declared != id) {
                require(!standardId.matches(id.take(9)) && !standardId.matches(declared.take(9))) {
                    "Save folder $id disagrees with the PSP game ID in its metadata."
                }
                aliases[group] = declared
            }
        }
        val extracted = parts.values.filter { it.path.startsWith("DISC/") }
        tick("Checking PSP compatibility", stagedBytes)
        extracted.forEach {
            entryDetail = "entry=${it.file.name} bytes=${it.bytes}"
            it.verifyDiscInput()
        }
        entryDetail = "metadata_check"
        val original = image?.file ?: base
        val sourceDisc = base?.let { PspDisc.read(it) }
        val supplied = image?.let { PspDisc.read(it.file) }
        val baseline = supplied ?: sourceDisc
        if (sourceDisc != null && supplied != null) {
            require(sourceDisc.id == supplied.id && sourceDisc.version == supplied.version) {
                "Image mismatch. Check the game and revision or select the image separately."
            }
        }
        val meta =
            discEntry("PSP_GAME/PARAM.SFO")?.let {
                require(it.bytes in 1..MB) { "Invalid PSP disc metadata size." }
                PspDisc.fromSfo(it.file.readBytes())
            }
        val ambiguous = needsChoice(base)
        if (base?.extension == PspDirectory.EXT) {
            require(extracted.isEmpty() && patches.isEmpty() && image == null) {
                "Add Memory Stick resources here. For disc patches choose the matching ISO."
            }
        }
        val method =
            when {
                choice == DiscMethod.DIRECTORY -> {
                    require(base == null && canLaunchDirectory()) { "Select a complete extracted PSP disc." }
                    DiscMethod.DIRECTORY
                }
                extracted.isEmpty() && patches.isNotEmpty() -> DiscMethod.BINARY
                extracted.isEmpty() && image != null -> DiscMethod.IMAGE
                extracted.isEmpty() -> DiscMethod.RESOURCES
                !hasBootPair() -> DiscMethod.OVERLAY
                ambiguous -> requireNotNull(choice) { "Choose whether to build a full disc or apply replacements." }
                else -> DiscMethod.ASSEMBLE
            }
        entryDetail = "method=$method files=${extracted.size} empty=${extracted.count { it.bytes == 0L }} " +
            "discBytes=${extracted.sumOf { it.bytes }} free=${root.usableSpace}"
        val overlay = method == DiscMethod.OVERLAY
        if (extracted.isNotEmpty()) {
            require(overlay || method == DiscMethod.ASSEMBLE || method == DiscMethod.DIRECTORY)
            require(patches.isEmpty()) { "Apply a binary patch separately before using disc replacements." }
            require(!overlay || original != null) {
                "Partial disc. Select the original PSP ISO first, then choose these replacements."
            }
            if (meta != null && baseline != null) {
                require(
                    meta.id == baseline.id && (
                        meta.version == baseline.version ||
                            (!overlay && (meta.version == null || baseline.version == null))
                    ),
                ) {
                    "Game or revision mismatch. Select the right base or open the full package separately."
                }
            }
            discEntry("UMD_DATA.BIN")?.let { metadata ->
                val id =
                    metadata.file.inputStream().use { input ->
                        val bytes = ByteArray(10)
                        if (input.read(bytes) == 10) String(bytes, Charsets.US_ASCII) else ""
                    }
                val expected = meta ?: baseline
                if (id.matches(Regex("[A-Z]{4}-[0-9]{5}")) && expected != null && standardId.matches(expected.id)) {
                    require(
                        id.replace("-", "") == expected.id,
                    ) { "UMD metadata belongs to another game or region." }
                }
            }
            tick("Planning PSP disc", extracted.sumOf { it.bytes })
            image =
                if (method == DiscMethod.DIRECTORY) {
                    PspDirectory.prepare(root, extracted, directories, tick)
                } else if (overlay) {
                    PspOverlay.apply(root, requireNotNull(original), extracted, tick)
                } else {
                    buildPspImage(root, extracted, extraDirectories = directories, tick = tick)
                }
        }
        val source = requireNotNull(image?.file ?: base) { "Select the compatible PSP game first." }
        val disc = PspDisc.read(source)
        require(aliases.isEmpty() || !standardId.matches(disc.id)) {
            "Custom save names do not match this standard PSP game. Select the matching save package."
        }
        val evidence =
            when {
                method == DiscMethod.DIRECTORY -> "verified_folder"
                ambiguous -> "user_choice"
                method == DiscMethod.ASSEMBLE && discEntry("UMD_DATA.BIN") != null && hasPayload() ->
                    "boot_sfo_umd_payload"
                method == DiscMethod.ASSEMBLE -> "boot_sfo_confirmation"
                overlay -> "partial_tree"
                supplied != null -> "image_sfo"
                else -> "base_sfo"
            }
        val prefix =
            parts.values.singleOrNull {
                it.path.startsWith("TEXTURES/@disc/") && it.path.endsWith("/textures.ini", true)
            }?.path?.substringBeforeLast('/')?.plus("/")
        val resolved =
            parts.values.filterNot { it.path.startsWith("DISC/") }.map {
                if (it.path.startsWith(
                        "TEXTURES/@disc/",
                    )
                ) {
                    it.copy(
                        path =
                            "TEXTURES/${disc.id}/" +
                                it.path.removePrefix(prefix ?: "TEXTURES/@disc/").removePrefix("TEXTURES/@disc/"),
                    )
                } else {
                    it
                }
            }
        require(
            resolved.map {
                it.installedGroup to key(it.path)
            }.distinct().size == resolved.size,
        ) { "Conflicting texture destinations" }
        val variants = dlc.map { dlcPart(it, disc) }
        require(variants.distinctBy { key(it.group) to key(it.path) }.size == variants.size) { "Duplicate DLC file." }
        val matching = resolved.map { it.group }.distinct().filterNot { otherRegion(it, disc.id) }
        val onlySave =
            matching.singleOrNull()?.startsWith("SAVEDATA/" + disc.id) == true &&
                patches.isEmpty() && variants.isEmpty()
        val plan =
            PspPlan(
                disc,
                resolved + variants,
                patches,
                image,
                ignored,
                inspection =
                    PspInspection(
                        method,
                        baseline,
                        inputBytes,
                        stagedBytes,
                        extracted.count { it.bytes == 0L },
                        reasons.toMap(),
                        evidence,
                        skippedBytes,
                    ),
                includeSave = onlySave,
                saveAliases = aliases,
                instructions = instructions.toMap(),
                overlayCount = if (overlay) extracted.size else 0,
                assembledCount = if (overlay)0 else extracted.size,
            )
        for ((group, files) in plan.groups) {
            if (group.startsWith("TEXTURES/")) {
                require(
                    files.any {
                        it.file.length() > 0 &&
                            it.path.substringAfterLast('.').lowercase() in (images + "ini")
                    },
                ) { "No texture resources found in $group." }
            }
        }
        require(plan.parts.isNotEmpty() || patches.isNotEmpty() || image != null) {
            "No supported PSP content. Include PSP/TEXTURES, SAVEDATA or GAME folders."
        }
        // Only private part snapshots. The complete image has passed manifest and digest verification.
        if (method != DiscMethod.DIRECTORY) {
            for (part in extracted) check(part.file.delete()) {
                "Cannot clear PSP staging. Retry installation."
            }
        }
        return plan
    }

    // ZipFile does not expose Unix file types. Check the central directory before extraction.
    private fun checkZip(file: File) =
        RandomAccessFile(file, "r").use { f ->
            fun read(n: Int) = ByteBuffer.wrap(ByteArray(n).also(f::readFully)).order(ByteOrder.LITTLE_ENDIAN)
            val tail = minOf(f.length(), 65557L).toInt()
            f.seek(f.length() - tail)
            val b = read(tail)
            val end =
                (tail - 22 downTo 0).firstOrNull {
                    b.getInt(it) == 0x06054b50 && it + 22 + (b.getShort(it + 20).toInt() and 65535) == tail
                }
            require(end != null && b.getInt(end + 4) == 0 && b.getShort(end + 8) == b.getShort(end + 10)) {
                "Split or incomplete ZIP"
            }
            val entries = b.getShort(end + 10).toInt() and 65535
            val offset = b.getInt(end + 16).toLong() and 0xffffffffL
            require(
                entries in 1..50000 &&
                    offset + (b.getInt(end + 12).toLong() and 0xffffffffL) == f.length() - tail + end,
            ) {
                "Unsupported ZIP64 or invalid directory"
            }
            f.seek(offset)
            repeat(entries) {
                val header = read(46)
                val mode = header.getInt(38) ushr 28
                require(header.int == 0x02014b50 && header.getShort(8).toInt() and 1 == 0 && mode in setOf(0, 4, 8)) {
                    "Encrypted or linked ZIP entry"
                }
                f.seek(f.filePointer + listOf(28, 30, 32).sumOf { header.getShort(it).toInt() and 65535 })
            }
            require(f.filePointer == f.length() - tail + end)
        }
}
