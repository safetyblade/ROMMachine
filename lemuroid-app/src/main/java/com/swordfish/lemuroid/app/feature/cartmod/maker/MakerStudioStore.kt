package com.swordfish.lemuroid.app.feature.cartmod.maker

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Versioned deterministic studio encoding of the single full project model. */
object MakerStudioCodec {
    const val FORMAT_HEADER = "cartdeck.maker.studio/2"
    private val json =
        Json {
            allowStructuredMapKeys = true
            encodeDefaults = true
        }

    private fun canonical(project: MakerProject): MakerProject =
        project.copy(
            grid =
                project.grid.copy(
                    blocked =
                        project.grid.blocked
                            .sortedWith(compareBy({ it.y }, { it.x }))
                            .toCollection(linkedSetOf()),
                    interactive =
                        project.grid.interactive.entries
                            .sortedWith(compareBy({ it.key.y }, { it.key.x }))
                            .associate { it.key to it.value },
                ),
            variables = project.variables.toSortedMap(),
        )

    fun encodeProject(project: MakerProject): ByteArray = json.encodeToString(canonical(project)).encodeToByteArray()

    fun encodeRules(rules: List<MakerRule>): ByteArray = json.encodeToString(rules).encodeToByteArray()

    fun encode(projects: List<MakerStudioProject>): String =
        FORMAT_HEADER + "\n" +
            json.encodeToString(projects.sortedBy { it.project.uuid }.map { it.copy(project = canonical(it.project)) })

    fun decode(text: String): List<MakerStudioProject> {
        require(text.substringBefore('\n') == FORMAT_HEADER) { "Unknown studio format; explicit migration required" }
        val projects = json.decodeFromString<List<MakerStudioProject>>(text.substringAfter('\n'))
        require(projects.map { it.project.uuid }.distinct().size == projects.size)
        require(projects.all { MakerProjectContract.validate(it.project).isEmpty() })
        return projects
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

class FileMakerStudioStorage(
    private val directory: java.io.File,
) : MakerStudioStorage {
    private fun fileFor(key: String): java.io.File {
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return java.io.File(directory, "$safe.txt")
    }

    override fun read(key: String): String? {
        val file = fileFor(key)
        if (!file.exists()) return null
        return android.util.AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    override fun write(
        key: String,
        value: String?,
    ) {
        val file = fileFor(key)
        if (value == null) {
            file.delete()
            return
        }
        if (!directory.exists()) {
            check(directory.mkdirs() || directory.isDirectory) { "Cannot create Maker Studio directory" }
        }
        val atomic = android.util.AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(value.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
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
        storage.read(KEY)?.let(MakerStudioCodec::decode)
        storage.write(KEY, MakerStudioCodec.encode(projects))
    }

    companion object {
        const val KEY = "maker.studio.v1"

        fun open(context: android.content.Context): MakerStudioStore =
            MakerStudioStore(
                FileMakerStudioStorage(java.io.File(context.applicationContext.filesDir, "cartdeck/maker-studio")),
            )
    }
}
