package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import java.io.File
import java.util.Properties
import java.util.UUID

/**
 * Explicit package-only ARMSX3 install. The native engine owns decryption and
 * acceptance. Header evidence is not entitlement or guest recognition.
 * Caller must own GameProcessLock throughout. Only the package title directory
 * is checkpointed; the native installer remains responsible for other writes.
 */
internal object Ps3PackageInstall {
    private const val LIMIT = 32L * 1024 * 1024 * 1024
    private val titleId = Regex("[A-Z]{4}[0-9]{5}")

    data class Result(val titleId: String, val packageSha256: String, val installedTitleObserved: Boolean)

    private fun record(storage: Ps3Storage) = File(storage.root, "package-recovery.properties")

    fun pending(storage: Ps3Storage): Boolean = record(storage).let { it.exists() || File(it.path + ".bak").exists() }

    private fun title(
        storage: Ps3Storage,
        id: String,
    ): File {
        require(titleId.matches(id))
        val target = File(storage.guest, "dev_hdd0/game/$id")
        require(target == target.canonicalFile)
        return target
    }

    private fun backupRoot(storage: Ps3Storage): File =
        File(storage.backups, "package-recovery").also {
            require(it == it.canonicalFile)
            check(it.isDirectory || it.mkdirs())
        }

    private fun manifest(root: File): Map<String, String> {
        require(root.isDirectory && root == root.canonicalFile)
        val entries = linkedMapOf<String, String>()
        var examined = 0
        var total = 0L
        root.walkTopDown().onEnter {
            require(it == it.canonicalFile)
            require(it.relativeTo(root).invariantSeparatorsPath.split('/').size <= 32)
            true
        }.forEach {
            require(++examined <= 50000 && it == it.canonicalFile)
            require(it.isFile || it.isDirectory)
            if (it != root) {
                val name = it.relativeTo(root).invariantSeparatorsPath
                if (it.isDirectory) {
                    entries["$name/"] = "directory"
                } else {
                    require(it.length() <= LIMIT - total)
                    total += it.length()
                    entries[name] = ModFiles.sha256(it)
                }
            }
        }
        return entries
    }

    private fun fingerprint(entries: Map<String, String>): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        entries.toSortedMap().forEach { (name, hash) ->
            digest.update(name.encodeToByteArray())
            digest.update(0.toByte())
            digest.update(hash.encodeToByteArray())
            digest.update(0.toByte())
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun writeRecord(
        storage: Ps3Storage,
        properties: Properties,
    ) {
        val file = record(storage)
        require(file == file.canonicalFile)
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            properties.store(output, "CARTDECK native package transaction")
            atomic.finishWrite(output)
        } catch (failure: Throwable) {
            atomic.failWrite(output)
            throw failure
        }
    }

    /** Explicit recovery after interrupted native installation. Never discard the verified original. */
    fun recover(storage: Ps3Storage) {
        if (!pending(storage)) return
        val atomic = AtomicFile(record(storage))
        val properties = Properties().also { p -> atomic.openRead().use(p::load) }
        val id = properties.getProperty("title")
        val token = properties.getProperty("token")
        require(UUID.fromString(token).toString() == token)
        val target = title(storage, id)
        val root = backupRoot(storage)
        val original = File(root, "$token-original")
        val rejected = File(root, "$token-rejected")
        val sha = properties.getProperty("packageSha256")
        require(sha.matches(Regex("[0-9a-f]{64}")))
        if (properties.getProperty("hadReceipt") == "false") {
            AtomicFile(File(storage.root, "installed-packages/$sha")).delete()
        }
        val expected = properties.getProperty("original")
        require(expected == "absent" || expected.matches(Regex("[0-9a-f]{64}")))
        if (expected == "absent") {
            if (target.exists()) {
                require(!rejected.exists())
                check(target.renameTo(rejected))
            }
        } else {
            // An interruption after restoring the original is safe to replay.
            if (target.isDirectory && fingerprint(manifest(target)) == expected && !original.exists()) {
                atomic.delete()
                return
            }
            require(fingerprint(manifest(original)) == expected) { "Retained original failed verification" }
            if (target.exists()) {
                require(!rejected.exists())
                check(target.renameTo(rejected))
            }
            check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
            check(original.renameTo(target))
            check(fingerprint(manifest(target)) == expected)
        }
        atomic.delete()
        check(!pending(storage))
    }

    fun install(
        context: Context,
        storage: Ps3Storage,
        source: Uri,
        expectedTitle: String,
        nativeInstall: (File) -> Boolean,
    ): Result {
        check(!pending(storage)) { "Recover the interrupted package installation first" }
        check(!storage.hasPendingFirmwareReplacement() && storage.firmwareInstalled())
        require(titleId.matches(expectedTitle))
        val staged = File.createTempFile("ps3-package-", ".pkg", context.cacheDir.canonicalFile)
        try {
            requireNotNull(context.contentResolver.openInputStream(source)).use {
                ModFiles.copyBounded(it, staged, LIMIT)
            }
            val header = ByteArray(128)
            java.io.DataInputStream(staged.inputStream()).use { it.readFully(header) }
            val id = Ps3Metadata.pkg(header, staged.length()) ?: error("Invalid PS3 package header")
            require(id == expectedTitle) { "Package title identity does not match the selected title" }
            val sha = ModFiles.sha256(staged)
            val target = title(storage, id)
            val token = UUID.randomUUID().toString()
            val original = File(backupRoot(storage), "$token-original")
            val previous =
                if (target.exists()) {
                    val before = manifest(target)
                    val sfo = File(target, "PARAM.SFO")
                    require(sfo.length() in 20L..1048576L && Ps3Metadata.sfo(sfo.readBytes())?.id == id)
                    val fingerprint = fingerprint(before)
                    check(target.copyRecursively(original, overwrite = false))
                    check(fingerprint(manifest(original)) == fingerprint)
                    check(fingerprint(manifest(target)) == fingerprint)
                    fingerprint
                } else {
                    "absent"
                }
            val properties =
                Properties().apply {
                    setProperty("title", id)
                    setProperty("token", token)
                    setProperty("original", previous)
                    setProperty("packageSha256", sha)
                    setProperty("hadReceipt", File(storage.root, "installed-packages/$sha").isFile.toString())
                }
            writeRecord(storage, properties)
            try {
                check(nativeInstall(staged)) { "Native PS3 package installation refused" }
                val sfo = File(target, "PARAM.SFO")
                val observed =
                    sfo.isFile && sfo.length() in 20L..1048576L &&
                        Ps3Metadata.sfo(sfo.readBytes())?.id == id
                check(observed) { "Native installer did not expose the expected installed title" }
                val receipts = File(storage.root, "installed-packages")
                require(receipts == receipts.canonicalFile)
                check(receipts.isDirectory || receipts.mkdirs())
                val receipt = AtomicFile(File(receipts, sha))
                val output = receipt.startWrite()
                try {
                    output.write("native_package_install=SUCCESS\ntitle=$id\n".encodeToByteArray())
                    receipt.finishWrite(output)
                } catch (failure: Throwable) {
                    receipt.failWrite(output)
                    throw failure
                }
                AtomicFile(record(storage)).delete()
                check(!pending(storage))
                return Result(id, sha, observed)
            } catch (failure: Throwable) {
                runCatching { recover(storage) }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
        } finally {
            staged.delete()
        }
    }
}
