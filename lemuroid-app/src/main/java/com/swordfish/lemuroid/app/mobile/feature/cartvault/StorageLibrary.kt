package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal data class StorageGame(
    val game: Game,
    val files: Map<String, Long?>,
    val managed: Boolean,
    val offline: Boolean,
    val protected: Boolean,
    val source: String?,
    val installed: Long?,
    val played: Long?,
    val duration: Long,
    val shared: Boolean,
    val location: String,
) {
    val bytes get() = files.values.filterNotNull().sum()
    val ready get() = !offline && files.isNotEmpty() && files.values.all { it != null }
    val removable get() = managed && ready && !shared && !protected
    val recoverable get() = if (removable && source != null) bytes else 0L

    fun inactive(
        days: Int,
        now: Long,
    ) = days == 0 || (played ?: installed ?: Long.MAX_VALUE) <= now - days * 86400000L
}

internal enum class StorageOrder(val label: String, val order: Comparator<StorageGame>) {
    LARGE("Largest", compareByDescending { it.bytes }),
    SMALL("Smallest", compareBy { it.bytes }),
    RECENT("Recent", compareByDescending { it.played }),
    OLDEST("Least recent", compareBy { it.played }),
    LONG("Most played", compareByDescending { it.duration }),
    SHORT("Least played", compareBy { it.duration }),
    DATE("Installed", compareByDescending { it.installed }),
    NAME("A–Z", compareBy { it.game.displayName().lowercase() }),
}

internal fun storageResults(
    rows: List<StorageGame>,
    search: String,
    console: String,
    order: StorageOrder,
    days: Int,
    now: Long,
) = rows.filter {
    (console.isEmpty() || it.game.systemId == console) && it.inactive(days, now) &&
        (it.game.displayName() + " " + it.game.fileName + " " + it.game.systemId).contains(search.trim(), true)
}
    .sortedWith(order.order.thenBy { it.game.displayName().lowercase() })

internal data class StorageVolume(val name: String, val total: Long, val available: Long)

internal fun storageVolumes(context: Context): List<StorageVolume> {
    val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    return context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
        val volume = manager.getStorageVolume(dir) ?: return@mapNotNull null
        if (volume.isPrimary && android.os.Environment.isExternalStorageEmulated(dir)) return@mapNotNull null
        StorageVolume(volume.getDescription(context), dir.totalSpace, dir.usableSpace)
    }
}

internal suspend fun storageLibrary(
    context: Context,
    db: RetrogradeDatabase,
    games: List<Game>,
    titleBytes: Map<String, Long> = emptyMap(),
): List<StorageGame> {
    val policy = StoragePolicy(context)
    val receipts =
        GemActivityStats(context).receipts(GemRatingLocalStore.open(context).session.profileId).groupBy {
            it.cartridge
        }
    val parts = db.dataFileDao().selectAll().groupBy { it.gameId }
    val volumes = installVolumes(context)
    val measured = mutableMapOf<String, Long?>()

    fun key(value: String) = value.substringBefore('#')
    val paths =
        games.associateWith {
                g ->
            (listOf(g.fileUri) + parts[g.id].orEmpty().map { it.fileUri }).map(::key).distinct()
        }
    val refs = paths.values.flatten().groupingBy { it }.eachCount()
    return games.map { game ->
        currentCoroutineContext().ensureActive()
        val id = game.cartridgeId
        val dir = archiveDirectory(context, game, volumes)
        val offline = dir != null && policy.offline(id) && !dir.exists()
        val stats = receipts[id].orEmpty()
        val vita = VitaLaunchContract.titleId(game.systemId, game.fileUri)
        val files =
            if (vita != null && titleBytes.containsKey("vita/$vita/app")) {
                titleBytes.filterKeys { it.startsWith("vita/$vita/") }
            } else {
                paths.getValue(game).associateWith { path ->
                    if (path !in measured) {
                        val uri = Uri.parse(path)
                        measured[path] =
                            runCatching {
                                when (uri.scheme) {
                                    "file" ->
                                        File(requireNotNull(uri.path)).takeIf {
                                            it.isFile && it.canRead()
                                        }?.length()
                                    "content" -> DocumentFile.fromSingleUri(context, uri)?.length()?.takeIf { it > 0 }
                                    else -> null
                                }
                            }.getOrNull()
                    }
                    measured[path]
                }
            }
        val source = policy.source(id) ?: RetainedInstallers(policy).source(id)
        val location =
            when {
                vita != null -> "Vita · application, updates and DLC"
                dir != null ->
                    volumes.firstOrNull { it.folder == dir.parentFile?.parentFile }?.name
                        ?: "Installation storage"
                game.fileUri.contains("/cartvault-installed/") -> "Reconnect installation storage"
                game.fileUri.contains("/cartpatch/") -> "Internal · CARTPATCH"
                else -> Uri.parse(game.fileUri).authority?.takeIf { it.isNotBlank() } ?: "Console storage"
            }
        StorageGame(
            game, files, dir != null, offline, policy.protected(game),
            source?.lastPathSegment?.substringAfterLast('/'),
            policy.prefs.getLong("installed.$id", 0).takeIf { it > 0 }
                ?: game.lastIndexedAt.takeIf { dir != null },
            stats.maxOfOrNull { it.lastPlayed }, stats.sumOf { it.millis },
            files.keys.any { refs.getValue(it) > 1 }, location,
        )
    }
}
