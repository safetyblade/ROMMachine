package com.swordfish.lemuroid.app.shared.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.lemuroid.lib.storage.cache.CacheCleaner
import com.swordfish.lemuroid.lib.storage.cache.RomCachePruner
import java.io.File

internal enum class StorageCategoryId(
    val title: String,
    val description: String,
    val protectedReason: String?,
    val safeCleanupEligible: Boolean,
) {
    STAGED_ROM_COPIES(
        title = "Staged ROM copies",
        description = "Temporary unpacked or cached copies created to launch external ROMs.",
        protectedReason = null,
        safeCleanupEligible = true,
    ),
    ENGINES_AND_RUNTIMES(
        title = "Installed engines & runtimes",
        description = "Emulator cores, native host libraries, shaders, and runtime assets.",
        protectedReason = "Protected: required to launch games across installed consoles.",
        safeCleanupEligible = false,
    ),
    IN_GAME_SAVES(
        title = "In-game saves",
        description = "Battery RAM saves (.srm/.sav) and console memory cards.",
        protectedReason = "Protected: active player game progress. Manage via SafeSave.",
        safeCleanupEligible = false,
    ),
    SAVE_STATES(
        title = "Emulator save states",
        description = "Manual save slots, automatic resume states, and state previews.",
        protectedReason = "Protected: saved progress and quick-resume snapshots.",
        safeCleanupEligible = false,
    ),
    BACKUP_SNAPSHOTS(
        title = "Backup snapshots",
        description = "SafeSave recovery copies, unassigned backups, and migration archives.",
        protectedReason = "Protected: rollback and recovery backups. Manage via SafeSave.",
        safeCleanupEligible = false,
    ),
    NATIVE_CONSOLE_CONTENT(
        title = "Native console HDD, NAND & content",
        description = "Per-console virtual storage (PS2, Wii, Wii U, 3DS, Xbox, Xbox 360, GameCube).",
        protectedReason = "Protected: installed console titles, DLC, updates, and system NAND.",
        safeCleanupEligible = false,
    ),
    FIRMWARE_AND_BIOS(
        title = "Firmware & BIOS",
        description = "Console system firmware and BIOS files required by emulators.",
        protectedReason = "Protected: required system firmware. Removing breaks affected consoles.",
        safeCleanupEligible = false,
    ),
    ARTWORK_AND_IMAGES(
        title = "Artwork & imported images",
        description = "Custom cartridge covers, imported surround artwork, and cover image cache.",
        protectedReason = "Custom covers and surrounds are protected; only cached thumbnails can be cleared.",
        safeCleanupEligible = false,
    ),
    APP_CACHE(
        title = "Disposable cache",
        description = "Temporary thumbnail and extraction cache safe to rebuild on demand.",
        protectedReason = null,
        safeCleanupEligible = true,
    ),
    INSTALLATIONS(
        title = "Managed installations and packages",
        description = "Installed archive games, patched editions and retained recovery packages.",
        protectedReason = "Use Storage Manager to verify ownership before removal.",
        safeCleanupEligible = false,
    ),
    SHARED_AND_OTHER(
        title = "Shared and unidentified files",
        description = "Settings, other app files and content without exclusive ownership.",
        protectedReason = "Shared or unknown ownership. Keep these files in place.",
        safeCleanupEligible = false,
    ),
    TEMP_AND_INTERRUPTED(
        title = "Temporary files & interrupted operations",
        description = "Staged partial transfers and temporary import scratch files.",
        protectedReason = "Review interrupted operations below before discarding partial copies.",
        safeCleanupEligible = false,
    ),
}

internal data class StorageBreakdownEntry(
    val label: String,
    val bytes: Long,
    val reclaimableBytes: Long = 0L,
    val pathHint: String? = null,
)

internal data class StorageCategorySummary(
    val category: StorageCategoryId,
    val bytes: Long,
    val reclaimableBytes: Long,
    val entries: List<StorageBreakdownEntry>,
)

internal data class ExternalRomLocationSummary(
    val locationId: String,
    val displayName: String,
    val readable: Boolean,
    val writable: Boolean,
    val note: String,
)

internal data class StorageManagementSnapshot(
    val totalManagedBytes: Long,
    val totalReclaimableBytes: Long,
    val freeDeviceBytes: Long,
    val totalDeviceBytes: Long = 0L,
    val categories: List<StorageCategorySummary>,
    val externalLocations: List<ExternalRomLocationSummary>,
    val inaccessibleCount: Int,
    val interruptedOperationCount: Int,
    val titleBytes: Map<String, Long> = emptyMap(),
    val separateManagedBytes: Long = 0L,
)

/**
 * Single-pass, non-double-counting storage accounting across CARTDECK's app-managed directories
 * plus read-only metadata for externally referenced SAF ROM folders (Stage 3B.05).
 *
 * Every canonical file under `filesDir`, `noBackupFilesDir`, `cacheDir`, and optional
 * `externalFilesDir` is classified into at most ONE [StorageCategoryId] — shared parents
 * are never double-counted, and symlink/inaccessible paths are counted in [inaccessibleCount]
 * without ever throwing.
 */
internal object StorageManagementInventory {
    const val SHADERS = "Xbox 360 · shader and runtime cache"

    suspend fun clearShaderCache(context: Context): String {
        val result =
            runCatching {
                GameProcessLock.withMaintenanceLease(
                    context,
                    com.swordfish.lemuroid.app.shared.game.StorageOperationKind.MAINTENANCE,
                ) {
                    val root = File(context.filesDir.canonicalFile, "native/xbox360/cache")
                    check(root.canonicalFile == root)
                    if (root.exists()) {
                        check(root.isDirectory)
                        root.walkTopDown().onFail { _, error -> throw error }.forEach {
                            check(it.canonicalFile == it)
                        }
                        root.listFiles()!!.forEach { check(it.deleteRecursively()) }
                    }
                }
            }.getOrNull()
        return when (result) {
            com.swordfish.lemuroid.app.shared.game.MaintenanceLeaseOutcome.ACQUIRED -> "Xbox 360 cache cleared."
            null -> "Could not clear the cache completely."
            else -> "Finish gameplay, installations and backups before clearing cache."
        }
    }

    fun inspect(
        context: Context,
        externalLocations: List<StorageLocation>,
        interruptedOperationCount: Int,
        checkCancelled: () -> Unit = {},
    ): StorageManagementSnapshot {
        val app = context.applicationContext
        val visited = HashSet<String>()
        val entriesByCategory = StorageCategoryId.entries.associateWith { mutableListOf<StorageBreakdownEntry>() }
        var inaccessible = 0

        val filesRoot = runCatching { app.filesDir.canonicalFile }.getOrNull()
        val noBackupRoot = runCatching { app.noBackupFilesDir.canonicalFile }.getOrNull()
        val cacheRoot = runCatching { app.cacheDir.canonicalFile }.getOrNull()
        val externalFilesRoot = runCatching { app.getExternalFilesDir(null)?.canonicalFile }.getOrNull()
        val externalCacheRoot = runCatching { app.externalCacheDir?.canonicalFile }.getOrNull()

        val stagedRoots =
            runCatching {
                if (cacheRoot != null && filesRoot != null) {
                    RomCachePruner.roots(cacheRoot, filesRoot).mapNotNull { root ->
                        runCatching { root.directory.canonicalFile to root }.getOrNull()
                    }
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())

        val titleBytes = mutableMapOf<String, Long>()
        val mods = noBackupRoot?.resolve("riivolution")
        val vitaRoot = filesRoot?.resolve("cartdeck/vita-owner/vita/ux0")
        val titleFolders = listOf("app", "patch", "addcont").map { File(vitaRoot, it) }.toSet()

        fun measureDir(
            dir: File,
            depth: Int = 0,
        ): Long {
            checkCancelled()
            if (depth > 48) {
                inaccessible++
                return 0L
            }
            val canonical = runCatching { dir.canonicalFile }.getOrNull()
            if (canonical == null || canonical != dir.absoluteFile) {
                inaccessible++
                return 0L
            }
            if (!visited.add(canonical.path)) return 0L
            if (canonical.isFile) return canonical.length().coerceAtLeast(0L)
            if (!canonical.isDirectory) return 0L
            val failures = inaccessible
            val children = runCatching { canonical.listFiles() }.getOrNull()
            if (children == null) {
                inaccessible++
                return 0L
            }
            var total = 0L
            for (child in children) {
                total += measureDir(child, depth + 1)
            }
            if (mods != null && canonical.parentFile == mods && failures == inaccessible) {
                titleBytes["rii/" + canonical.name] = total
            }
            if (canonical.parentFile?.let { it in titleFolders } == true) {
                titleBytes["vita/" + canonical.name + "/" + canonical.parentFile!!.name] = total
            }
            return total
        }

        var separate = 0L

        fun record(
            category: StorageCategoryId,
            label: String,
            dir: File?,
            reclaimable: Long? = null,
            pathHint: String? = null,
        ) {
            if (dir == null) return
            val canonical = runCatching { dir.canonicalFile }.getOrNull() ?: return
            if (canonical != dir.absoluteFile) {
                inaccessible++
                return
            }
            if (!canonical.exists()) return
            val bytes = measureDir(canonical)
            if (listOfNotNull(externalFilesRoot, externalCacheRoot).any { canonical.startsWith(it) } &&
                !runCatching { android.os.Environment.isExternalStorageEmulated(canonical) }.getOrDefault(false)
            ) {
                separate += bytes
            }
            if (bytes > 0L) {
                val safeReclaim = (reclaimable ?: if (category.safeCleanupEligible) bytes else 0L).coerceIn(0L, bytes)
                entriesByCategory.getValue(category) +=
                    StorageBreakdownEntry(
                        label = label,
                        bytes = bytes,
                        reclaimableBytes = safeReclaim,
                        pathHint = pathHint ?: canonical.name,
                    )
            }
        }

        // 1. Staged ROM copies first (so they are never double-counted under cacheDir or filesDir)
        for ((canonicalDir, mediaRoot) in stagedRoots) {
            if (!canonicalDir.exists()) continue
            val reclaimable =
                runCatching {
                    RomCachePruner.reclaimableBytes(
                        mediaRoot,
                        checkCancelled,
                    )
                }.getOrDefault(0L)
            record(
                category = StorageCategoryId.STAGED_ROM_COPIES,
                label = mediaRoot.label,
                dir = canonicalDir,
                reclaimable = reclaimable,
                pathHint = canonicalDir.name,
            )
        }

        // Attribute the actual private install trees before measuring their shared parents.
        val native = StorageCategoryId.NATIVE_CONSOLE_CONTENT
        val temporary = StorageCategoryId.TEMP_AND_INTERRUPTED
        val saves = StorageCategoryId.IN_GAME_SAVES
        val firmware = StorageCategoryId.FIRMWARE_AND_BIOS
        noBackupRoot?.let { record(native, "Wii · Riivolution installations", File(it, "riivolution")) }
        filesRoot?.let { files ->
            val vita = File(files, "cartdeck/vita-owner/vita")
            record(native, "Vita · installed games", File(vita, "ux0/app"))
            for (kind in listOf("data", "patch", "addcont", "appmeta")) {
                record(native, "Vita · supplementary data ($kind)", File(vita, "ux0/$kind"))
            }
            // ux0/data is already included in the device total. Attribute only exclusive receipt files.
            val owners = File(files, "cartdeck/vita-assets")
            if (owners.absoluteFile == owners.canonicalFile) {
                for (owner in owners.listFiles().orEmpty()) {
                    checkCancelled()
                    val id = owner.name
                    if ("vita/$id/app" !in titleBytes) continue
                    val dir = File(owner, "data")
                    if (dir.absoluteFile != dir.canonicalFile) continue
                    for (index in dir.listFiles().orEmpty()) {
                        if (!index.isFile || index.absoluteFile != index.canonicalFile) continue
                        if (index.length() > 67108864L) continue
                        val data = File(vita, "ux0/data/" + index.name)
                        if (data.absoluteFile != data.canonicalFile || !data.isDirectory) continue
                        val bytes =
                            runCatching {
                                if (!com.swordfish.lemuroid.app.shared.game.vita.VitaPort.exclusive(
                                        files,
                                        id,
                                        index.name,
                                    )
                                ) {
                                    return@runCatching 0L
                                }
                                var amount = 0L
                                index.forEachLine { row ->
                                    checkCancelled()
                                    val file = File(data, row.substringAfter('\t'))
                                    if (file.isFile && file.path in visited) {
                                        if (file.absoluteFile == file.canonicalFile) amount += file.length()
                                    }
                                }
                                amount
                            }.getOrElse {
                                checkCancelled()
                                0L
                            }
                        val key = "vita/$id/resources"
                        if (bytes > 0) titleBytes[key] = (titleBytes[key] ?: 0L) + bytes
                    }
                }
            }
            record(saves, "Vita · retained port files", File(files, "cartdeck/vita-retained"))
            record(saves, "Vita · profiles and saves", File(vita, "ux0/user"))
            for (partition in listOf("vs0", "sa0", "os0", "pd0")) {
                record(firmware, "Vita · firmware ($partition)", File(vita, partition))
            }
            record(native, "Vita · retained system content", vita)
            record(temporary, "Vita · pending data installation", File(files, "cartdeck/vita-data-install"))
            for (engine in listOf("armsx3", "rpcs3-libretro")) {
                val storage = com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage(files, engine)
                record(native, "PS3 · installed packages ($engine)", File(storage.guest, "dev_hdd0/game"))
                record(saves, "PS3 · profiles and saves ($engine)", File(storage.guest, "dev_hdd0/home"))
                record(firmware, "PS3 · firmware ($engine)", File(storage.guest, "dev_flash"))
                record(native, "PS3 · engine cache ($engine)", storage.cache)
            }
            record(native, SHADERS, File(files, "native/xbox360/cache"))
        }
        cacheRoot?.listFiles().orEmpty().filter { file ->
            listOf("rii-", "vita-import-", "ps3-package-").any { file.name.startsWith(it) }
        }.forEach { record(temporary, "Temporary installation files", it) }

        // 2. Saves, states, backups, firmware, artwork, engines, native console storage
        if (filesRoot != null && filesRoot.isDirectory) {
            record(StorageCategoryId.IN_GAME_SAVES, "Cartridge & battery saves", File(filesRoot, "saves"))
            record(StorageCategoryId.IN_GAME_SAVES, "Memory cards", File(filesRoot, "memcards"))
            record(StorageCategoryId.SAVE_STATES, "Manual & auto save states", File(filesRoot, "states"))
            record(StorageCategoryId.SAVE_STATES, "Save state previews", File(filesRoot, "state-previews"))
            record(StorageCategoryId.BACKUP_SNAPSHOTS, "SafeSave recovery backups", File(filesRoot, "backups"))
            record(
                StorageCategoryId.BACKUP_SNAPSHOTS,
                "Engine migration backups",
                File(filesRoot, "emulator-baseline-backups"),
            )
            record(
                StorageCategoryId.IN_GAME_SAVES,
                "Per-profile isolated saves & states",
                File(filesRoot, "cartdeck/player-saves-v1"),
            )
            record(StorageCategoryId.FIRMWARE_AND_BIOS, "Console BIOS & firmware", File(filesRoot, "system"))
            record(StorageCategoryId.FIRMWARE_AND_BIOS, "BIOS directory", File(filesRoot, "bios"))
            record(StorageCategoryId.ARTWORK_AND_IMAGES, "Custom cartridge covers", File(filesRoot, "custom-covers"))
            record(
                StorageCategoryId.ARTWORK_AND_IMAGES,
                "Imported surround artwork",
                File(filesRoot, "smartvisual-surrounds"),
            )

            listOf(
                "native-engines" to "Native emulator engines",
                "native-engine-versions" to "Native engine versions",
                "native-engine-assets" to "Native engine assets",
                "system-engines" to "System engine resources",
                "cores" to "Installed Libretro cores",
            ).forEach { (dirName, label) ->
                record(StorageCategoryId.ENGINES_AND_RUNTIMES, label, File(filesRoot, dirName))
            }

            // Per-console breakdown under files/native/<console>
            val nativeDir = File(filesRoot, "native")
            if (nativeDir.isDirectory) {
                visited.add(nativeDir.canonicalPath)
                val consoles = runCatching { nativeDir.listFiles() }.getOrNull().orEmpty()
                for (consoleDir in consoles.sortedBy { it.name }) {
                    val niceName =
                        when (consoleDir.name.lowercase()) {
                            "ps2" -> "PlayStation 2 (ARMSX2 / Play!)"
                            "ps3" -> if (NativeGameSystems.ps3Active) "PlayStation 3" else "Retained console data"
                            "wiiu" -> "Wii U (Cemu)"
                            "xbox360" -> "Xbox 360 (Xenia)"
                            "xbox" -> "Original Xbox (hakuX)"
                            "gc", "wii", "dolphin" -> "GameCube & Wii (Dolphin)"
                            "3ds", "citra" -> "Nintendo 3DS (Citra)"
                            "psp" -> "PSP (PPSSPP)"
                            "dc", "dreamcast" -> "Dreamcast (Flycast)"
                            else -> "Console · ${consoleDir.name.uppercase()}"
                        }
                    record(StorageCategoryId.NATIVE_CONSOLE_CONTENT, niceName, consoleDir)
                }
            }

            record(
                StorageCategoryId.TEMP_AND_INTERRUPTED,
                "Managed File Manager workspace",
                File(filesRoot, "file-manager"),
            )
        }

        // 3. No-backup SafeSave snapshots & journals
        if (noBackupRoot != null && noBackupRoot.isDirectory) {
            record(StorageCategoryId.BACKUP_SNAPSHOTS, "SafeSave snapshots & journals", File(noBackupRoot, "safesave"))
            record(
                StorageCategoryId.TEMP_AND_INTERRUPTED,
                "File Manager recovery journal",
                File(noBackupRoot, "file-manager"),
            )
        }

        // 4. App-specific external directory (saves/states/roms if placed there)
        if (externalFilesRoot != null && externalFilesRoot.isDirectory && externalFilesRoot != filesRoot) {
            record(StorageCategoryId.IN_GAME_SAVES, "External app saves", File(externalFilesRoot, "saves"))
            record(StorageCategoryId.SAVE_STATES, "External app states", File(externalFilesRoot, "states"))
            record(StorageCategoryId.FIRMWARE_AND_BIOS, "External app BIOS", File(externalFilesRoot, "system"))
            record(
                StorageCategoryId.NATIVE_CONSOLE_CONTENT,
                "External app console storage",
                File(externalFilesRoot, "native"),
            )
        }

        cacheRoot?.let {
            record(temporary, "Archive extraction and review", File(it, "archive-review"), 0L)
            record(temporary, "Patch preparation", File(it, "cartpatch-inputs"), 0L)
        }
        // 5. Image cache & remaining disposable cache (anything not already visited!)
        if (cacheRoot != null && cacheRoot.isDirectory) {
            // Measured below; explicitly mark cache reclaimable afterwards.
            record(
                StorageCategoryId.ARTWORK_AND_IMAGES,
                "Artwork thumbnail cache",
                File(cacheRoot, "image_cache"),
                reclaimable = null,
            )
            // Make artwork thumbnail cache reclaimable safely
            val imgCacheEntries = entriesByCategory.getValue(StorageCategoryId.ARTWORK_AND_IMAGES)
            val idx = imgCacheEntries.indexOfFirst { it.label == "Artwork thumbnail cache" }
            if (idx >= 0) {
                val item = imgCacheEntries[idx]
                imgCacheEntries[idx] = item.copy(reclaimableBytes = item.bytes)
            }
            record(StorageCategoryId.APP_CACHE, "Disposable ROM cache", File(cacheRoot, "roms"))
            record(StorageCategoryId.APP_CACHE, "Other temporary cache", cacheRoot, reclaimable = 0L)
        }
        if (externalCacheRoot != null && externalCacheRoot.isDirectory && externalCacheRoot != cacheRoot) {
            record(StorageCategoryId.APP_CACHE, "External app cache", externalCacheRoot, reclaimable = 0L)
        }

        // 6. External SAF folders (never added to app-managed byte totals — externally referenced storage)
        val externalSummaries =
            externalLocations.filter { it.kind == StorageKind.USER_SELECTED }.map { loc ->
                ExternalRomLocationSummary(
                    locationId = loc.id,
                    displayName = loc.displayName,
                    readable = loc.readable,
                    writable = loc.writable,
                    note =
                        when {
                            !loc.readable ->
                                "Permission revoked or folder unavailable. " +
                                    "Re-grant folder access in Settings or add again."
                            loc.writable ->
                                "Externally referenced folder (read & write granted; " +
                                    "not counted as app bloat)."
                            else ->
                                "Externally referenced folder (read-only; " +
                                    "files live outside app storage)."
                        },
                )
            }

        // Account for the remainder only after specific owners. Unknown files are never cleanup candidates.
        val owned = StorageCategoryId.INSTALLATIONS
        val other = StorageCategoryId.SHARED_AND_OTHER
        filesRoot?.let {
            record(owned, "Installed from archives", File(it, "cartvault-installed"))
            record(owned, "Texture packs", File(it, "textures"))
            record(owned, "Shader files", File(it, "shaders"))
            record(owned, "Modifications", File(it, "mods"))
            record(other, "Shared and unidentified files", it, 0L)
        }
        noBackupRoot?.let {
            record(owned, "Retained ZIP and 7z installers", File(it, "retained-installers"))
            record(owned, "CARTPATCH editions", File(it, "cartpatch"))
            record(other, "Private settings and shared files", it, 0L)
        }
        runCatching { app.getExternalFilesDirs(null).filterNotNull() }.getOrDefault(emptyList()).forEach { folder ->
            val external = runCatching { folder.canonicalFile }.getOrNull() ?: return@forEach
            if (external != folder.absoluteFile) return@forEach
            record(owned, "Installed from archives · removable", File(external, "cartvault-installed"))
            record(other, "Other app files · ${external.path.substringBefore("/Android")}", external, 0L)
        }
        val summaries =
            StorageCategoryId.entries.map { cat ->
                val list = entriesByCategory.getValue(cat).sortedByDescending { it.bytes }
                StorageCategorySummary(
                    category = cat,
                    bytes = list.sumOf { it.bytes },
                    reclaimableBytes = list.sumOf { it.reclaimableBytes },
                    entries = list,
                )
            }.sortedWith(compareByDescending<StorageCategorySummary> { it.bytes }.thenBy { it.category.ordinal })

        val statTarget = filesRoot ?: app.filesDir
        val (freeBytes, totalBytes) =
            runCatching {
                val statFs = android.os.StatFs(statTarget.path)
                val avail = statFs.availableBytes
                val total = statFs.totalBytes
                if (total > 0L) avail to total else statTarget.usableSpace to statTarget.totalSpace
            }.getOrElse {
                runCatching { statTarget.usableSpace to statTarget.totalSpace }.getOrDefault(0L to 0L)
            }
        return StorageManagementSnapshot(
            totalManagedBytes = summaries.sumOf { it.bytes },
            separateManagedBytes = separate,
            totalReclaimableBytes = summaries.sumOf { it.reclaimableBytes },
            freeDeviceBytes = freeBytes.coerceAtLeast(0L),
            totalDeviceBytes = totalBytes.coerceAtLeast(0L),
            categories = summaries,
            externalLocations = externalSummaries,
            inaccessibleCount = inaccessible,
            interruptedOperationCount = interruptedOperationCount,
            titleBytes = titleBytes,
        )
    }

    /**
     * Safely clears ONLY verified disposable cache and staged ROM copies while no game or save
     * sync is active. Never touches ROMs, saves, states, backups, firmware, or installed consoles.
     */
    suspend fun cleanDisposableStorage(context: Context): Result<Long> =
        runCatching {
            val app = context.applicationContext
            check(!GameProcessLock.isHeldByAnotherProcess(app)) {
                "Close the running game before clearing cache."
            }
            val lease =
                checkNotNull(SaveStorageLease.acquire(app)) {
                    "Wait for active save or backup operations to finish."
                }
            lease.use {
                val before =
                    runCatching {
                        val cacheBytes =
                            app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        val extCacheBytes =
                            app.externalCacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                        cacheBytes + extCacheBytes
                    }.getOrDefault(0L)

                CacheCleaner.cleanAll(app)
                // Clean safe artwork thumbnail cache & disposable staged ROM scratch copies (never custom-covers!)
                val disposableCacheDirs =
                    listOf(
                        File(app.cacheDir, "image_cache"),
                        File(app.cacheDir, "roms"),
                    )
                disposableCacheDirs.forEach { dir ->
                    if (dir.isDirectory) {
                        runCatching { dir.deleteRecursively() }
                    }
                }

                val after =
                    runCatching {
                        val cacheBytes =
                            app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        val extCacheBytes =
                            app.externalCacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                        cacheBytes + extCacheBytes
                    }.getOrDefault(0L)
                (before - after).coerceAtLeast(0L)
            }
        }

    fun safeTreeDisplayName(
        context: Context,
        uri: Uri,
    ): String =
        runCatching {
            DocumentFile.fromTreeUri(context.applicationContext, uri)?.name?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: "External folder"
}
