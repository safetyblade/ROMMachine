package com.swordfish.lemuroid.app.shared.game.vita

import android.content.Context
import android.util.AtomicFile
import androidx.room.withTransaction
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.library.LibraryRefreshJournal
import com.swordfish.lemuroid.app.shared.library.repairManagedIdentities
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Native catalogue handoff from the private Vita process; never scan arbitrary ROM names. */
object VitaInstalledCatalogue {
    data class Title(val id: String, val name: String)

    private const val MAX_TITLES = 10000
    private const val MAX_BYTES = 4 * 1024 * 1024

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "cartdeck/vita-installed-catalogue.json"))

    private fun buildIdentity(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    fun validated(titles: List<Title>): List<Title> {
        require(titles.size <= MAX_TITLES)
        require(titles.map { it.id }.distinct().size == titles.size)
        return titles.map {
            requireNotNull(VitaLaunchContract.installedTitleUri(it.id))
            val name = it.name.filterNot(Char::isISOControl).trim().take(256).ifBlank { it.id }
            Title(it.id, name)
        }
    }

    fun publish(
        context: Context,
        titles: List<Title>,
    ) {
        val rows = JSONArray()
        validated(titles).forEach { rows.put(JSONObject().put("id", it.id).put("name", it.name)) }
        val bytes = JSONObject().put("build", buildIdentity(context)).put("titles", rows).toString().toByteArray()
        require(bytes.size <= MAX_BYTES)
        val target = file(context)
        target.baseFile.parentFile?.mkdirs()
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
    }

    fun read(context: Context): List<Title>? =
        runCatching {
            val target = file(context)
            if (target.baseFile.length() !in 1L..MAX_BYTES.toLong()) return null
            val document = JSONObject(target.readFully().decodeToString())
            if (document.getLong("build") != buildIdentity(context)) return null
            val rows = document.getJSONArray("titles")
            require(rows.length() <= MAX_TITLES)
            validated(
                List(rows.length()) { index ->
                    val row = rows.getJSONObject(index)
                    Title(row.getString("id"), row.getString("name"))
                },
            )
        }.getOrNull()

    internal suspend fun uninstall(
        context: Context,
        database: RetrogradeDatabase,
        id: String,
        removeSaveFor: String? = null,
        removeImportedMedia: Boolean = false,
        expectedCartridge: String? = null,
    ) {
        val result =
            com.swordfish.lemuroid.app.shared.game.GameProcessLock.withMaintenanceLease(
                context,
                com.swordfish.lemuroid.app.shared.game.StorageOperationKind.GAME_INSTALL,
            ) {
                LibraryIndexWork.refreshLock.withLock {
                    val uri = checkNotNull(VitaLaunchContract.installedTitleUri(id)) { "Invalid installed Vita title." }
                    val dao = database.gameDao()
                    val retired = database.retiredCartridgeDao()
                    val journal = LibraryRefreshJournal(context)
                    journal.reconcile(dao.selectShelfGames().first(), ShelfStore(context), retired.selectAll())
                    database.repairManagedIdentities(context)
                    val titles = read(context)
                    val row = dao.selectByFileUri(uri)
                    check(expectedCartridge == null || row?.cartridgeId == expectedCartridge) {
                        "Vita title changed. Refresh storage before removing it."
                    }
                    val selected = titles?.singleOrNull { it.id == id }
                    // The native catalogue expires on APK upgrades. Never admit stale titles or scan by name.
                    if (selected == null) {
                        check(
                            row != null && row.systemId == VitaLaunchContract.SYSTEM_ID && row.fileName == id &&
                                !removeImportedMedia && removeSaveFor == null,
                        ) {
                            "Refresh installed titles in CARTVAULT → PlayStation Vita before removing extra data."
                        }
                    }
                    val policy = com.swordfish.lemuroid.app.mobile.feature.cartvault.StoragePolicy(context)
                    check(
                        row == null || !policy.protected(row),
                    ) { "Remove protection in Storage Manager before uninstalling." }
                    check(row == null || retired.selectAll().none { it.cartridgeId == row.cartridgeId }) {
                        "Review ownership in CARTVAULT → Game Library before uninstalling."
                    }
                    journal.prepareProtected(dao.selectShelfGames().first(), retired.selectAll())
                    try {
                        if (removeImportedMedia) {
                            VitaTitleFiles.recover(context.filesDir.canonicalFile)
                            VitaGameData.removeSharedImports(
                                context.filesDir.canonicalFile,
                                id,
                                requireNotNull(selected).name,
                            )
                        }
                        VitaTitleFiles.remove(context.filesDir.canonicalFile, id, removeSaveFor, removeImportedMedia) {
                            database.withTransaction {
                                dao.selectByFileUri(uri)?.let { game ->
                                    val record =
                                        com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge
                                            .fromGame(game, System.currentTimeMillis())
                                    retired.insert(listOf(record))
                                    dao.delete(listOf(game))
                                }
                                if (titles != null) publish(context, titles.filterNot { it.id == id })
                            }
                        }
                    } catch (e: Exception) {
                        if (File(context.filesDir, "cartdeck/vita-owner/vita/ux0/app/$id").isDirectory) {
                            if (titles != null) publish(context, titles)
                        }
                        throw e
                    } finally {
                        journal.reconcile(dao.selectShelfGames().first(), ShelfStore(context), retired.selectAll())
                    }
                }
            }
        check(result == com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome.ACQUIRED) {
            "Finish the running game, install or SafeSave before uninstalling."
        }
    }

    /** Explicit installs are admitted even if automatic discovery is disabled. */
    suspend fun reconcileFromProduct(
        context: Context,
        database: RetrogradeDatabase,
        explicit: Boolean,
    ): Int =
        LibraryIndexWork.refreshLock.withLock {
            val journal = LibraryRefreshJournal(context)
            val shelf = ShelfStore(context)
            if (!journal.pending()) database.repairManagedIdentities(context)
            val games = database.gameDao().selectShelfGames().first()
            val retired = database.retiredCartridgeDao().selectAll()
            journal.reconcile(games, shelf, retired)
            journal.prepareProtected(games, retired)
            val admission =
                explicit || VitaLaunchContract.SYSTEM_ID !in
                    SystemExclusionStore.open(context).load().automaticImportExcluded
            val added = reconcile(context, database, admission)
            journal.reconcile(
                database.gameDao().selectShelfGames().first(),
                shelf,
                database.retiredCartridgeDao().selectAll(),
            )
            added
        }

    /** Additive reconciliation: missing or stale evidence never deletes a cartridge or its saves. */
    suspend fun reconcile(
        context: Context,
        database: RetrogradeDatabase,
        admitNew: Boolean,
    ): Int {
        if (VitaReadiness.runtimeUnavailable(context) != null) return 0
        val titles = read(context) ?: return 0
        return database.withTransaction {
            val dao = database.gameDao()
            val retired = database.retiredCartridgeDao()
            val old = retired.selectAll().filter { it.systemId == VitaLaunchContract.SYSTEM_ID }
            var added = 0
            for (title in titles) {
                val uri = requireNotNull(VitaLaunchContract.installedTitleUri(title.id))
                val existing = dao.selectByFileUri(uri)
                if (existing != null) continue
                val matches = old.filter { it.fileUri == uri }
                if (matches.any { it.removedFiles != null } ||
                    matches.size > 1 || (matches.isEmpty() && !admitNew)
                ) {
                    continue
                }
                val candidate =
                    Game(
                        fileName = title.id,
                        fileUri = uri,
                        title = title.name,
                        systemId = VitaLaunchContract.SYSTEM_ID,
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = System.currentTimeMillis(),
                    )
                val recovered = matches.singleOrNull()
                if (recovered != null && dao.selectByCartridgeId(recovered.cartridgeId) != null) continue
                dao.insert(listOf(recovered?.restore(candidate) ?: candidate))
                if (recovered != null) retired.delete(listOf(recovered))
                added++
            }
            added
        }
    }
}
