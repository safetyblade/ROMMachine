package com.swordfish.lemuroid.app.feature.cartmod.maker

/**
 * B2-14 persistence for studio state: a deterministic line codec plus a small key/value
 * store, following the repo's bounded codec pattern (format header, schema version,
 * strict decode). The canonical project encoding here is also what the packaging flow
 * feeds to [MakerDeterministicPacker], so a project's package hash is stable across
 * save / load and across repeated packaging of unchanged content.
 */
object MakerStudioCodec {
    const val FORMAT_HEADER = "cartdeck.maker.studio/1"

    fun encodeProject(project: MakerProject): ByteArray {
        val lines =
            listOf(
                "project",
                project.uuid,
                escape(project.title),
                project.gridWidth.toString(),
                project.gridHeight.toString(),
            )
        return lines.joinToString("\n").encodeToByteArray()
    }

    fun encodeRules(rules: List<MakerRule>): ByteArray =
        rules
            .joinToString("\n") { rule -> "${escape(rule.id)}\t${rule.condition}\t${escape(rule.effectTarget)}" }
            .encodeToByteArray()

    fun encode(projects: List<MakerStudioProject>): String {
        val lines = mutableListOf(FORMAT_HEADER)
        for (studioProject in projects.sortedBy { it.project.uuid }) {
            val project = studioProject.project
            lines +=
                listOf(
                    "project",
                    project.uuid,
                    escape(project.title),
                    project.gridWidth.toString(),
                    project.gridHeight.toString(),
                    escape(studioProject.targetSystem),
                    studioProject.createdAtMillis.toString(),
                    studioProject.updatedAtMillis.toString(),
                    if (studioProject.archived) "1" else "0",
                    if (studioProject.deletePending) "1" else "0",
                ).joinToString("\t")
            for (rule in project.rules) {
                lines += "rule\t${escape(rule.id)}\t${rule.condition}\t${escape(rule.effectTarget)}"
            }
            for (receipt in studioProject.packageHistory) {
                lines +=
                    listOf(
                        "receipt",
                        receipt.packageHash,
                        receipt.packagedAtMillis.toString(),
                        escape(receipt.gameIdentity),
                        receipt.entryCount.toString(),
                        receipt.totalBytes.toString(),
                    ).joinToString("\t")
            }
        }
        lines += "end"
        return lines.joinToString("\n")
    }

    fun decode(text: String): List<MakerStudioProject> {
        val lines = text.split("\n")
        require(lines.firstOrNull() == FORMAT_HEADER) { "Unknown maker studio format" }
        require(lines.lastOrNull() == "end") { "Truncated maker studio data" }
        val projects = mutableListOf<MakerStudioProject>()
        var rules = mutableListOf<MakerRule>()
        var receipts = mutableListOf<MakerPackageReceipt>()
        var pending: MakerStudioProject? = null

        fun flush() {
            pending?.let { projects += it.copy(project = it.project.copy(rules = rules), packageHistory = receipts) }
            rules = mutableListOf()
            receipts = mutableListOf()
        }

        for (line in lines.subList(1, lines.size - 1)) {
            val fields = line.split("\t")
            when (fields.firstOrNull()) {
                "project" -> {
                    flush()
                    require(fields.size == 10) { "Malformed project line" }
                    pending =
                        MakerStudioProject(
                            project =
                                MakerProject(
                                    uuid = fields[1],
                                    title = unescape(fields[2]),
                                    gridWidth = fields[3].toInt(),
                                    gridHeight = fields[4].toInt(),
                                    rules = emptyList(),
                                ),
                            targetSystem = unescape(fields[5]),
                            createdAtMillis = fields[6].toLong(),
                            updatedAtMillis = fields[7].toLong(),
                            archived = fields[8] == "1",
                            deletePending = fields[9] == "1",
                        )
                }
                "rule" -> {
                    require(fields.size == 4 && pending != null) { "Malformed rule line" }
                    rules += MakerRule(unescape(fields[1]), fields[2].toInt(), unescape(fields[3]))
                }
                "receipt" -> {
                    require(fields.size == 6 && pending != null) { "Malformed receipt line" }
                    receipts +=
                        MakerPackageReceipt(
                            projectUuid = pending!!.project.uuid,
                            packageHash = fields[1],
                            packagedAtMillis = fields[2].toLong(),
                            gameIdentity = unescape(fields[3]),
                            entryCount = fields[4].toInt(),
                            totalBytes = fields[5].toInt(),
                        )
                }
                else -> throw IllegalArgumentException("Unknown maker studio line: ${fields.firstOrNull()}")
            }
        }
        flush()
        return projects
    }

    private fun escape(value: String): String =
        value
            .replace("%", "%25")
            .replace("\t", "%09")
            .replace("\n", "%0A")
            .replace("\r", "%0D")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < value.length) {
            if (value[index] == '%' && index + 2 <= value.lastIndex) {
                when (value.substring(index + 1, index + 3)) {
                    "25" -> out.append('%')
                    "09" -> out.append('\t')
                    "0A" -> out.append('\n')
                    "0D" -> out.append('\r')
                    else -> out.append(value[index])
                }
                index += 3
            } else {
                out.append(value[index])
                index++
            }
        }
        return out.toString()
    }
}

interface MakerStudioStorage {
    fun read(key: String): String?

    fun write(
        key: String,
        value: String?,
    )
}

class InMemoryMakerStudioStorage : MakerStudioStorage {
    private val values = mutableMapOf<String, String>()

    override fun read(key: String): String? = values[key]

    override fun write(
        key: String,
        value: String?,
    ) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

class MakerStudioStore(
    private val storage: MakerStudioStorage,
) {
    fun load(): List<MakerStudioProject> {
        val text = storage.read(KEY) ?: return emptyList()
        return MakerStudioCodec.decode(text)
    }

    fun save(projects: List<MakerStudioProject>) {
        storage.write(KEY, MakerStudioCodec.encode(projects))
    }

    companion object {
        const val KEY = "maker.studio.v1"
    }
}
