package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/** Private PNGs shared by the gameplay process and CARTVAULT, outside saves and support reports. */
internal class ScreenshotLibrary(root: File, profileId: String) {
    data class Shot(val file: File, val title: String, val takenAt: Long)

    private val directory =
        File(
            root,
            MessageDigest.getInstance("SHA-256")
                .digest(profileId.toByteArray()).joinToString("") { "%02x".format(it) },
        )

    fun save(
        title: String,
        takenAt: Long,
        encode: (OutputStream) -> Boolean,
    ): Shot {
        check(directory.isDirectory || directory.mkdirs())
        val name = title.replace(Regex("[^\\p{L}\\p{N} ._'()-]"), " ").trim().take(48).ifBlank { "Game" }
        val target = File(directory, "${takenAt}_${UUID.randomUUID()}_$name.png")
        val pending = File.createTempFile("capture-", ".pending", directory)
        try {
            check(pending.outputStream().buffered().use(encode))
            check(pending.length() > 0 && pending.renameTo(target))
            return Shot(target, name, takenAt)
        } finally {
            pending.delete()
        }
    }

    fun shots(): List<Shot> {
        if (!directory.exists()) return emptyList()
        return checkNotNull(directory.listFiles()).mapNotNull { file ->
            if (!file.isFile || file.extension != "png") return@mapNotNull null
            val parts = file.nameWithoutExtension.split('_', limit = 3)
            if (parts.size != 3) return@mapNotNull null
            Shot(file, parts[2], parts[0].toLongOrNull() ?: return@mapNotNull null)
        }.sortedByDescending { it.takenAt }
    }

    fun delete(shot: Shot): Boolean =
        shot.file.parentFile == directory && shot.file.extension == "png" && shot.file.delete()

    companion object {
        fun active(context: Context) =
            ScreenshotLibrary(
                File(context.noBackupFilesDir, "cartvault/screenshots"),
                ProfileRuntimeResolver.activeIdentity(context).profileId,
            )
    }
}
