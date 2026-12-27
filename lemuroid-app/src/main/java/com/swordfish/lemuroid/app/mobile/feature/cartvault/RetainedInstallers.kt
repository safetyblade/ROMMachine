package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

internal data class InstallerCopy(val file: File, val bytes: Long, val ids: List<String>)

// The archive digest is computed during the existing input pass. A package can serve many cartridges.
internal class RetainedInstallers(private val policy: StoragePolicy) {
    private val folder = File(policy.context.noBackupFilesDir, "retained-installers")
    private val prefs = policy.prefs

    fun retain(
        staged: File,
        hash: String,
        ids: List<String>,
    ) {
        require(hash.matches(Regex("[0-9a-f]{64}")))
        check(folder.canonicalFile == folder.absoluteFile)
        folder.mkdirs()
        val dest = File(folder, hash + "." + staged.extension)
        check(dest.canonicalFile == dest.absoluteFile)
        if (!dest.exists()) check(staged.renameTo(dest))
        val edit = prefs.edit()
        ids.forEach { edit.putString("installer.$it", dest.name) }
        check(edit.commit())
    }

    fun list(): List<InstallerCopy> {
        val links = prefs.all.filterKeys { it.startsWith("installer.") }
        return folder.listFiles().orEmpty().filter {
            it.name.matches(Regex("[0-9a-f]{64}\\.(zip|7z)")) && it.isFile && it.canonicalFile == it.absoluteFile
        }.map {
                f ->
            InstallerCopy(f, f.length(), links.filterValues { it == f.name }.keys.map { it.removePrefix("installer.") })
        }
    }

    fun source(id: String): Uri? {
        val name = prefs.getString("installer.$id", null) ?: return null
        if (!name.matches(Regex("[0-9a-f]{64}\\.(zip|7z) ")))return null
        val file = File(folder, name)
        return if (file.isFile && file.canonicalFile == file.absoluteFile) Uri.fromFile(file) else null
    }

    private suspend fun digest(stream: InputStream): String =
        stream.use {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(262144)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = it.read(buffer)
                if (count < 0) break
                check(count > 0)
                hash.update(buffer, 0, count)
            }
            hash.digest().joinToString("") { byte -> "%02x".format(byte) }
        }

    suspend fun removeDuplicate(
        item: InstallerCopy,
        db: RetrogradeDatabase,
    ) {
        check(
            GameProcessLock.withIdleAccess(policy.context) {
                val current = list().single { it.file == item.file }
                check(current == item && current.ids.isNotEmpty()) { "Installer changed. Refresh first." }
                val error = "Original missing or different. Kept the recovery copy."
                val expected = current.file.name.substringBefore('.')
                val seen = mutableSetOf<Uri>()
                for (id in current.ids) {
                    val row = db.gameDao().selectByCartridgeId(id)
                    check(
                        !policy.offline(id) && (row == null || !policy.protected(row)),
                    ) { "Protected or offloaded game uses this copy." }
                    val original = checkNotNull(policy.source(id)) { error }
                    check(original != Uri.fromFile(current.file)) { error }
                    if (seen.add(original)) {
                        val stream =
                            checkNotNull(policy.context.contentResolver.openInputStream(original)) { error }
                        check(digest(stream) == expected) { error }
                    }
                }
                check(digest(current.file.inputStream()) == expected) { error }
                currentCoroutineContext().ensureActive()
                check(current.file.delete())
                val edit = prefs.edit()
                current.ids.forEach { edit.remove("installer.$it") }
                check(edit.commit())
            },
        ) { "Close gameplay and retry." }
    }
}
