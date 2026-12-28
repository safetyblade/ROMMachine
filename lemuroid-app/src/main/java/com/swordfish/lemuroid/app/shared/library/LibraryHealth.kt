package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StoragePolicy
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.CartridgeSourceMatch
import com.swordfish.lemuroid.lib.library.DiscReferences
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleteProbe
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter
import com.swordfish.lemuroid.lib.storage.SourceRemoval
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

internal object LibraryHealth {
    private val notes = setOf("txt", "md", "nfo", "rtf", "pdf", "url", "sfv", "sha1", "sha256", "md5")

    fun ignored(item: Pair<String, String>) =
        item.second.startsWith("No supported cartridge") &&
            (
                item.first.substringAfterLast('.').lowercase() in notes ||
                    item.first.lowercase() in setOf("readme", "license", "thumbs.db", ".ds_store")
            )

    fun needsAttention(item: Pair<String, String>) =
        !ignored(item) && !item.second.startsWith("Automatic import disabled") &&
            !item.second.startsWith("Firmware candidate") &&
            !item.second.contains(" candidate ·")

    fun group(item: Pair<String, String>): String =
        when {
            ignored(item) -> "Ignored information files"
            item.second.startsWith("Disc family") || item.second.startsWith("Incomplete disc") -> "Incomplete discs"
            item.second.startsWith("Protected") -> "Protected records"
            item.second.startsWith("Automatic") -> "Excluded by settings"
            item.second.startsWith("Firmware") || item.second.startsWith("Dependency") -> "System dependencies"
            item.second.startsWith("Save candidate") -> "Save files and backups"
            item.second.startsWith("Modification") -> "Modifications"
            item.second.startsWith("Installation package") -> "Installation packages"
            "document access" in item.second -> "Folder access needed"
            "source unavailable" in item.second -> "Storage unavailable"
            item.second.startsWith("Archive") -> "Deferred archives"
            else -> "Unrecognised media"
        }

    fun summary(
        ignored: Int,
        attention: Int,
    ): String =
        buildString {
            append("Library refreshed successfully")
            if (ignored > 0) append(" · $ignored non-game file" + (if (ignored == 1) "" else "s") + " ignored")
            if (attention > 0) {
                append(
                    " · $attention " + if (attention == 1) "item needs attention" else "items need attention",
                )
            }
        }

    private fun prefs(context: Context) = context.getSharedPreferences("library-health-v1", Context.MODE_PRIVATE)

    @Volatile
    private var keys: Map<Pair<String, String>, String> = emptyMap()

    private fun approved(context: Context) = prefs(context).getStringSet("ack", emptySet()).orEmpty()

    fun canReview(item: Pair<String, String>) = item in keys

    fun reviewed(
        context: Context,
        item: Pair<String, String>,
    ) = keys[item]?.let { it in approved(context) } == true

    fun attention(
        context: Context,
        items: List<Pair<String, String>>,
    ) = items.count { needsAttention(it) && !reviewed(context, it) }

    @Synchronized
    fun toggle(
        context: Context,
        item: Pair<String, String>,
        items: List<Pair<String, String>>,
    ) {
        val id = keys[item] ?: return
        val next = approved(context).toMutableSet()
        if (!next.add(id)) next.remove(id)
        val count = items.count { needsAttention(it) && keys[it] !in next }
        prefs(context).edit().putStringSet("ack", next)
            .putString("status", summary(items.count(::ignored), count)).apply()
    }

    @Synchronized
    fun record(
        context: Context,
        items: List<Pair<String, String>>,
        added: Int,
        removed: Int,
        evidence: Map<Pair<String, String>, List<String>>,
    ) {
        val grants =
            runCatching { context.contentResolver.persistedUriPermissions }.getOrNull().orEmpty().map {
                "${it.uri}|${it.isReadPermission}|${it.isWritePermission}"
            }.sorted()
        keys =
            evidence.filterValues { it.size == 1 }.mapValues {
                java.util.UUID.nameUUIDFromBytes((it.value.single() + grants).toByteArray()).toString()
            }
        val valid = approved(context).intersect(keys.values.toSet())
        prefs(context).edit().putStringSet("ack", valid).putLong("when", System.currentTimeMillis())
            .putString("status", summary(items.count(::ignored), attention(context, items)))
            .putString("counts", "$added added · $removed removed").apply()
    }

    fun failed(
        context: Context,
        code: String,
    ) {
        keys = emptyMap()
        prefs(context).edit().remove("ack").apply()
        val guidance =
            when (code) {
                LibraryRefreshFailure.FOLDER_ACCESS -> "Reconnect the drive or choose the original folder."
                LibraryRefreshFailure.FILE_READ -> "Media read failed. Check your drive and retry."
                else -> "Indexing stopped. Retry refresh and review the refresh report."
            }
        prefs(context).edit().putLong("when", System.currentTimeMillis())
            .putString("status", guidance).remove("counts").apply()
    }

    fun latest(context: Context): String {
        val stored = prefs(context)
        val time = stored.getLong("when", 0)
        if (time == 0L) return "Refresh your library to check game files."
        return stored.getString("status", "").orEmpty() + "\n" +
            java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(time)) +
            " " + stored.getString("counts", "").orEmpty()
    }
}

internal data class DiscReview(val uri: Uri, val name: String, val text: String, val missing: List<String>)

// Only a current scan result can be inspected. Never derive a deletion target from a displayed name.
internal suspend fun inspectOrphan(
    context: Context,
    db: RetrogradeDatabase,
    source: String,
): DiscReview {
    val name = checkNotNull(LibraryIndexWork.lastDiscs[source]) { "Refresh to inspect this disc again." }
    val uri = Uri.parse(source)
    check(uri.fragment == null && uri.scheme == "content" && DiscReferences.safeName(name)) {
        "Inspect this source in Files. Packaged and private installations are protected."
    }
    val policy = StoragePolicy(context)
    check(
        !policy.prefs.getBoolean(policy.folderKey(source), false) &&
            policy.prefs.all.none {
                it.key.startsWith("system.") && it.value == true
            },
    ) {
        "Review protected folders and consoles before cleaning an unidentified descriptor."
    }
    val retired = db.retiredCartridgeDao().selectAll()
    val owners =
        db.gameDao().selectShelfGames().first().map { it.fileUri } +
            db.dataFileDao().selectAll().map { it.fileUri } + retired.map { it.fileUri } +
            retired.filter { it.removedFiles != null }.flatMap { GameDeleter.parts(it, 0).map { file -> file.fileUri } }
    check(owners.none { CartridgeSourceMatch.sameDocument(it.substringBefore('#'), source) }) {
        "This descriptor has a cartridge owner. Review that cartridge or restore its missing tracks."
    }
    val folder = DiscFolder.inspect(context, uri, name)
    val text = DiscFolder.readDescriptor(context, uri)
    val tracks = checkNotNull(DiscReferences.parse(name, text)) { "Invalid descriptor. Inspect it in Files." }
    check(
        tracks.isNotEmpty() &&
            tracks.all { track ->
                DiscReferences.safeName(track) && folder.entries.none { it.first.equals(track, true) }
            },
    ) { "Tracks remain in this folder. Restore the complete disc before removal." }
    folder.checkOtherOwners(context, uri, listOf(name))
    check(AndroidGameSourceDeleteProbe(context).canDelete(uri)) { "Restore write access to the original folder." }
    return DiscReview(uri, name, text, tracks)
}

internal suspend fun removeOrphan(
    context: Context,
    db: RetrogradeDatabase,
    plan: DiscReview,
) {
    LibraryIndexWork.refreshLock.withLock {
        check(
            GameProcessLock.withIdleAccess(context) {
                checkNotNull(SaveStorageLease.acquire(context)) { "Wait for SafeSave." }.use {
                    check(inspectOrphan(context, db, plan.uri.toString()) == plan) { "Disc changed. Inspect it again." }
                    val result = AndroidGameSourceDeleter(context).remove(plan.uri)
                    check(result == SourceRemoval.VERIFIED) { result.guidance }
                }
            },
        ) { "Close gameplay to continue." }
    }
}
