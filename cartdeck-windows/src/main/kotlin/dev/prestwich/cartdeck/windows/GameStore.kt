package dev.prestwich.cartdeck.windows

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Properties

internal data class GameSelection(val rom: File, val digest: String) {
    val title get() = rom.nameWithoutExtension
}

internal class GameStore(val root: File = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "CARTDECK/WindowsDevelopment")) {
    private val saves = File(root, "saves").apply { mkdirs() }
    fun identify(rom: File): GameSelection {
        require(rom.isFile && rom.extension.equals("gba", true) && rom.length() in 1..(32L*1024*1024)) { "Select a valid .gba file" }
        val md = MessageDigest.getInstance("SHA-256")
        rom.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while(true) { val n = input.read(buffer); if(n < 0) break; md.update(buffer,0,n) }
        }
        return GameSelection(rom.canonicalFile, md.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
    }
    fun save(g: GameSelection) = File(saves, "${g.digest}.sav")
    fun state(g: GameSelection) = File(saves, "${g.digest}.sav.state")
    private fun notes(g: GameSelection) = File(root, "cartlink/${g.digest}.txt")
    private fun atomic(target: File, bytes: ByteArray) {
        target.parentFile.mkdirs()
        val tmp = Files.createTempFile(target.parentFile.toPath(), ".cartdeck-", ".tmp")
        try {
            Files.write(tmp, bytes)
            FileChannel.open(tmp,StandardOpenOption.WRITE).use { it.force(true) }
            Files.move(tmp,target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }
    fun <T> locked(g: GameSelection, action: () -> T): T {
        FileChannel.open(File(saves,"${g.digest}.lock").toPath(),StandardOpenOption.CREATE,StandardOpenOption.WRITE).use { channel ->
            val lock = channel.tryLock() ?: error("Game is already in use")
            lock.use { return action() }
        }
    }
    fun remember(g: GameSelection) {
        val p = Properties().apply { setProperty("path",g.rom.path);setProperty("digest",g.digest) }
        val output=java.io.ByteArrayOutputStream();p.store(output,null)
        atomic(File(root,"recent.properties"),output.toByteArray())
    }
    fun recent(): GameSelection? = runCatching {
        val p = Properties().apply { File(root,"recent.properties").inputStream().use { load(it) } }
        identify(File(p.getProperty("path"))).takeIf { it.digest == p.getProperty("digest") }
    }.getOrNull()
    fun export(g: GameSelection, destination: File) = locked(g) {
        val original=save(g)
        require(original.isFile && original.length() in 1..131072) { "No committed SRAM save" }
        require(destination.canonicalFile != original.canonicalFile) { "Choose a different destination" }
        require(!destination.exists()) { "Choose a new backup filename; existing file preserved" }
        atomic(destination.absoluteFile,original.readBytes())
    }
    fun restore(g: GameSelection, source: File) = locked(g) {
        val original=save(g)
        require(original.isFile && original.length() in 1..131072) { "Run this game and commit a save first" }
        require(source.isFile && source.length()==original.length()) { "Backup size does not match this game's committed save" }
        val backup=File(root,"safesave/${g.digest}/${java.util.UUID.randomUUID()}")
        atomic(File(backup,"previous.sav"),original.readBytes())
        val snapshot=state(g)
        // Invalidate old quick-resume state before installing different SRAM.
        if(snapshot.exists()) Files.move(snapshot.toPath(),File(backup,"previous.state").toPath(),StandardCopyOption.ATOMIC_MOVE)
        atomic(original,source.readBytes())
    }
    fun loadNotes(g: GameSelection): String = notes(g).takeIf { it.isFile }?.readText()?.take(16384) ?: ""
    fun saveNotes(g: GameSelection, text: String) = atomic(notes(g),text.take(16384).toByteArray(Charsets.UTF_8))
}
