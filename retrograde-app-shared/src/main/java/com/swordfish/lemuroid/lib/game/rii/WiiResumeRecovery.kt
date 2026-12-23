package com.swordfish.lemuroid.lib.game.rii

import java.io.File
import java.util.UUID

/** Called only for an explicit modified-cartridge restart under the game process lease. */
object WiiResumeRecovery {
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
