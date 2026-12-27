package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

internal data class InstallVolume(val key: String, val name: String, val folder: File)

// Only Android's own mounted app directories. A preference never supplies a filesystem path.
internal fun installVolumes(context: Context): List<InstallVolume> {
    val internal = InstallVolume("internal", "Internal storage", context.filesDir.canonicalFile)
    val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    return listOf(internal) +
        runCatching { context.getExternalFilesDirs(null).filterNotNull() }.getOrDefault(emptyList()).mapNotNull {
                folder ->
            runCatching {
                val volume = manager.getStorageVolume(folder) ?: return@runCatching null
                val uuid = volume.uuid ?: return@runCatching null
                if (volume.isPrimary || volume.state != Environment.MEDIA_MOUNTED ||
                    folder.canonicalFile != folder.absoluteFile ||
                    !folder.canWrite()
                ) {
                    return@runCatching null
                }
                InstallVolume(uuid, volume.getDescription(context) + " · " + uuid.takeLast(4), folder.canonicalFile)
            }.getOrNull()
        }
}

internal fun StoragePolicy.destination(systems: Collection<String>): InstallVolume {
    val choices = systems.map { prefs.getString("location.$it", "internal") }.distinct()
    check(choices.size == 1) { "Select games with the same destination or install separately." }
    return checkNotNull(installVolumes(context).singleOrNull { it.key == choices.first() }) {
        "Reconnect preferred storage or change it in Storage Manager."
    }
}
