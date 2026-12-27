package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal enum class StorageOrigin(val status: String) {
    ARCHIVE("Installed from archive"),
    PATCH("CARTPATCH edition"),
    RII("Riivolution installation"),
    VITA("Installed Vita title"),
    LINK("Linked file"),
    OTHER("Console content"),
}

internal fun storageOrigin(
    game: Game,
    editions: Editions,
): StorageOrigin {
    val uri = Uri.parse(game.fileUri)
    return when {
        VitaLaunchContract.titleId(game.systemId, game.fileUri) != null -> StorageOrigin.VITA
        Riivolution.installed(game) -> StorageOrigin.RII
        editions.owns(game) -> StorageOrigin.PATCH
        uri.scheme == "file" && "/cartvault-installed/" in game.fileUri -> StorageOrigin.ARCHIVE
        uri.scheme == "file" && "/cartpatch/" in game.fileUri -> StorageOrigin.OTHER
        uri.scheme in setOf("content", "file") -> StorageOrigin.LINK
        else -> StorageOrigin.OTHER
    }
}

internal fun consoleTitle(
    context: Context,
    id: String,
): String = runCatching { context.getString(GameSystem.findById(id).titleResId) }.getOrDefault(id.uppercase())

private fun linkedLocation(
    context: Context,
    uri: Uri,
): String {
    if (uri.scheme == "file") return "Device storage"
    val authority = uri.authority ?: return "Console storage"
    if (authority == "com.android.externalstorage.documents") {
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        return if (id?.startsWith("primary:") == true) "Internal storage" else "External storage"
    }
    return runCatching {
        val pm = context.packageManager
        pm.resolveContentProvider(authority, 0)?.loadLabel(pm)?.toString()?.takeIf {
            it.isNotBlank() && it != authority
        }
    }.getOrNull() ?: "Linked folder"
}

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
    val recovery: String? = null,
    val missingFolder: Boolean = false,
    val origin: StorageOrigin = StorageOrigin.LINK,
) {
    val bytes get() = files.values.filterNotNull().sum()
    val ready get() = recovery == null && !offline && files.isNotEmpty() && files.values.all { it != null }
    val removable get() = managed && ready && !shared && !protected
    val recoverable get() = if (removable && source != null) bytes else 0L

    fun inactive(
        days: Int,
        now: Long,
    ) = days == 0 || (played ?: installed ?: Long.MAX_VALUE) <= now - days * 86400000L
}

internal fun storageIdentity(path: String): String {
    if (!path.startsWith("content://")) return path
    val uri = Uri.parse(path)
    return runCatching { "document:" + uri.authority + "/" + DocumentsContract.getDocumentId(uri) }.getOrDefault(path)
}

internal fun mediaBytes(rows: List<StorageGame>) =
    rows.flatMap { it.files.entries }
        .groupBy { storageIdentity(it.key) }.values.sumOf { files -> files.mapNotNull { it.value }.maxOrNull() ?: 0L }

internal enum class InventoryFilter(val title: String, val matches: (StorageGame) -> Boolean) {
    ALL("All games", { true }),
    NEVER("Never played", { it.played == null && it.duration == 0L }),
    LARGE("Large · under 1 hour", { it.ready && it.bytes >= 512L * 1024 * 1024 && it.duration < 3600000L }),
    LOST("Unavailable or unknown size", { !it.ready && !it.offline }),
    LOCKED("Protected", { it.protected || it.shared }),
    OFFLINE("Offloaded", { it.offline }),
    INSTALLED("Archive installations", { it.origin == StorageOrigin.ARCHIVE && !it.offline }),
    LINKED("Linked games", { it.origin == StorageOrigin.LINK }),
    PATCH("CARTPATCH", { it.origin == StorageOrigin.PATCH }),
    RII("Riivolution", { it.origin == StorageOrigin.RII }),
    VITA("Vita installations", { it.origin == StorageOrigin.VITA }),
    OTHER("Console content", { it.origin == StorageOrigin.OTHER }),
}

internal enum class StorageOrder(val label: String, val order: Comparator<StorageGame>) {
    LARGE("Largest", compareByDescending { it.bytes }),
    SMALL("Smallest", compareBy { it.bytes }),
    RECENT("Recent", compareByDescending { it.played }),
    OLDEST("Least recent", compareBy { it.played }),
    LONG("Most played", compareByDescending { it.duration }),
    SHORT("Least played", compareBy { it.duration }),
    DATE("Recently installed", compareByDescending { it.installed }),
    NAME("A–Z", compareBy { it.game.displayName().lowercase() }),
}

internal fun storageResults(
    rows: List<StorageGame>,
    search: String,
    console: String,
    order: StorageOrder,
    days: Int,
    now: Long,
    kind: InventoryFilter = InventoryFilter.ALL,
) = rows.filter {
    kind.matches(it) &&
        (console.isEmpty() || it.game.systemId == console) && it.inactive(days, now) &&
        (it.game.displayName() + " " + it.game.fileName + " " + it.game.systemId).contains(search.trim(), true)
}
    .sortedWith(order.order.thenBy { it.game.displayName().lowercase() })

internal data class StorageVolume(val name: String, val total: Long, val available: Long)

internal fun storageVolumes(context: Context): List<StorageVolume> {
    val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    val roots = runCatching { context.getExternalFilesDirs(null).filterNotNull() }.getOrDefault(emptyList())
    return roots.mapNotNull { dir ->
        runCatching {
            val volume = manager.getStorageVolume(dir) ?: return@runCatching null
            if (volume.isPrimary && android.os.Environment.isExternalStorageEmulated(dir)) return@runCatching null
            StorageVolume(volume.getDescription(context), dir.totalSpace, dir.usableSpace)
        }.getOrNull()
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
    val editions = Editions(context, db)
    val measured = mutableMapOf<String, Long?>()

    fun key(value: String): String {
        val raw = value.substringBefore('#')
        val uri = Uri.parse(raw)
        if (uri.scheme != "file" || !uri.authority.isNullOrEmpty()) return raw
        val path = uri.path ?: return raw
        return runCatching { Uri.fromFile(File(path).canonicalFile).toString() }.getOrDefault(raw)
    }
    // Count owners in the same namespace used to measure bytes, including native
    // Vita title components. Never probe a synthetic component as a document URI.
    val nativeSizes = titleBytes.keys.groupBy { it.substringBeforeLast('/') }
    val paths =
        games.map { game ->
            currentCoroutineContext().ensureActive()
            val title = VitaLaunchContract.titleId(game.systemId, game.fileUri)
            val native = title?.let { nativeSizes["vita/$it"] }
            if (native != null) {
                native
            } else {
                (listOf(game.fileUri) + parts[game.id].orEmpty().map { it.fileUri }).map(::key).distinct()
            }
        }
    val refs = paths.asSequence().flatten().groupingBy { storageIdentity(it) }.eachCount()
    return games.mapIndexed { index, game ->
        currentCoroutineContext().ensureActive()
        val id = game.cartridgeId
        val origin = storageOrigin(game, editions)
        val access = if (origin == StorageOrigin.ARCHIVE) installationAccess(game, volumes) else null
        val dir = access?.directory
        val absent = dir != null && java.nio.file.Files.notExists(dir.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
        val offline = absent && policy.offline(id)
        val stats = receipts[id].orEmpty()
        val vita = VitaLaunchContract.titleId(game.systemId, game.fileUri)
        val files =
            if (vita != null && nativeSizes.containsKey("vita/$vita")) {
                paths[index].associateWith { titleBytes.getValue(it) }
            } else {
                paths[index].associateWith { path ->
                    currentCoroutineContext().ensureActive()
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
        val recovery =
            when {
                vita != null && "vita/$vita/app" !in titleBytes ->
                    "Vita application unavailable. Check installed titles in CARTVAULT. Updates and saves are kept."
                access == null || offline -> null
                dir == null -> access.guidance
                absent -> "Folder missing. Choose the original archive to verify and recover."
                files.values.any {
                    it == null
                } -> "Installation incomplete or unreadable. Check the original drive. Existing files are protected."
                else -> null
            }
        val location =
            when {
                vita != null -> "Vita · application, updates and DLC"
                dir != null ->
                    volumes.firstOrNull { it.folder == dir.parentFile?.parentFile }?.name
                        ?: "Installation storage"
                access != null -> "Installation needs review"
                origin == StorageOrigin.PATCH -> "Internal storage · Modified games"
                origin == StorageOrigin.RII -> "Internal storage · Wii modifications"
                origin == StorageOrigin.OTHER -> "Console storage"
                else -> linkedLocation(context, Uri.parse(game.fileUri))
            }
        StorageGame(
            game, files, dir != null, offline, policy.protected(game),
            source?.lastPathSegment?.substringAfterLast('/'),
            policy.prefs.getLong("installed.$id", 0).takeIf { it > 0 }
                ?: game.lastIndexedAt.takeIf { dir != null },
            stats.maxOfOrNull { it.lastPlayed }, stats.sumOf { it.millis },
            files.keys.any { refs.getValue(storageIdentity(it)) > 1 }, location, recovery, absent && !offline, origin,
        )
    }
}
