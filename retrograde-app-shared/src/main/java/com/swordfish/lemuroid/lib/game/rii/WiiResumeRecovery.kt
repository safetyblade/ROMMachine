package com.swordfish.lemuroid.lib.game.rii

import java.io.File
import java.util.UUID

/** Recovery is opt-in and scoped to one installed modification. No NAND files are changed. */
object WiiResumeRecovery {
    private fun marker(
        root: File,
        id: String,
    ): File {
        require(UUID.fromString(id).toString() == id)
        return File(root.canonicalFile, "rii-cold-$id")
    }

    fun coldOnly(
        root: File,
        id: String,
    ): Boolean = marker(root, id).isFile

    fun setColdOnly(
        root: File,
        id: String,
        enabled: Boolean,
    ) {
        val file = marker(root, id)
        check(file.canonicalFile == file)
        if (enabled) {
            check(file.createNewFile() || file.isFile)
        } else if (file.exists()) {
            check(file.delete())
        }
    }

    fun preserve(
        state: File,
        cartridgeId: String,
    ): Boolean {
        require(UUID.fromString(cartridgeId).toString() == cartridgeId)
        require(state.name == "rii-$cartridgeId.wiimod.state")
        val parent = requireNotNull(state.parentFile).canonicalFile
        val files =
            listOf("", ".metadata").flatMap { suffix ->
                listOf(".new", ".bak", "").map { File(parent, state.name + suffix + it) }
            }.filter { it.exists() }
        if (files.isEmpty()) return false
        require(files.all { it.isFile && it.canonicalFile == it })
        val recovery = File(parent, ".recovery-$cartridgeId-${UUID.randomUUID()}")
        check(recovery.mkdir()) { "Cannot preserve automatic state" }
        val moved = mutableListOf<File>()
        try {
            for (file in files) {
                check(file.renameTo(File(recovery, file.name))) { "Cannot move automatic state" }
                moved += file
            }
        } catch (error: Exception) {
            moved.asReversed().forEach { file ->
                if (!file.exists()) File(recovery, file.name).renameTo(file)
            }
            throw error
        }
        return true
    }
}
