package com.swordfish.lemuroid.app.shared.saves

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.CartSaveArchive
import com.swordfish.lemuroid.lib.saves.safesave.NativeStorageImports
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveVerificationState
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

/**
 * Canonical classification of every supported CARTDECK save artifact across
 * portable cartridge battery saves, engine-bound save states, memory cards,
 * virtual console storage, PC persistent data, and RTC files.
 */
enum class UnifiedSaveKind(
    val label: String,
    val portableAcrossEngines: Boolean,
) {
    BATTERY_SAVE("Battery save", portableAcrossEngines = true),
    SAVE_STATE("Save state", portableAcrossEngines = false),
    AUTOSAVE_STATE("Autosave state", portableAcrossEngines = false),
    MEMORY_CARD("Memory card", portableAcrossEngines = false),
    NATIVE_CONSOLE_STORAGE("Native console storage", portableAcrossEngines = false),
    PSP_SAVEDATA_SNAPSHOT("PSP SafeSave snapshot", portableAcrossEngines = false),
    PC_PERSISTENT_DATA("PC persistent data", portableAcrossEngines = false),
    RTC_DATA("Real-time clock", portableAcrossEngines = true),
}

enum class UnifiedSaveIntegrity(val label: String) {
    VERIFIED("Verified"),
    UNVERIFIED_LIVE("Live (unhashed)"),
    MISSING("Missing"),
    CORRUPT("Integrity failed"),
}

/**
 * One canonical save inventory record combining stable cartridge identity,
 * console, save type, owner profile, timestamp, integrity status, and exact
 * engine/format compatibility. Payloads remain in their protected files.
 */
data class UnifiedSaveRecord(
    val recordId: String,
    val cartridgeId: String?,
    val gameTitle: String,
    val consoleId: String,
    val saveKind: UnifiedSaveKind,
    val ownerProfileId: String,
    val timestampMillis: Long,
    val sizeBytes: Long,
    val integrity: UnifiedSaveIntegrity,
    val engineCompatibility: String,
    val locationLabel: String,
    val sha256: String? = null,
    val nativeUserRef: String? = null,
) {
    val portable: Boolean get() = saveKind.portableAcrossEngines
}

data class UnifiedSaveSummary(
    val records: List<UnifiedSaveRecord>,
    val ownerProfileId: String,
    val capturedAtMillis: Long,
) {
    val totalBytes: Long get() = records.sumOf { it.sizeBytes }
    val batteryCount: Int get() = records.count { it.saveKind == UnifiedSaveKind.BATTERY_SAVE }
    val stateCount: Int
        get() =
            records.count {
                it.saveKind == UnifiedSaveKind.SAVE_STATE || it.saveKind == UnifiedSaveKind.AUTOSAVE_STATE
            }
    val memoryCardCount: Int get() = records.count { it.saveKind == UnifiedSaveKind.MEMORY_CARD }
    val nativeStorageCount: Int
        get() =
            records.count {
                it.saveKind == UnifiedSaveKind.NATIVE_CONSOLE_STORAGE ||
                    it.saveKind == UnifiedSaveKind.PSP_SAVEDATA_SNAPSHOT ||
                    it.saveKind == UnifiedSaveKind.PC_PERSISTENT_DATA
            }
}

/**
 * Unified read-only save inventory aggregating:
 * 1. App-managed cartridge battery saves, save states, autosaves, and memory cards ([CartridgeSaveBinding])
 * 2. SafeSave Room database snapshots ([SafeSaveDatabase])
 * 3. Engine-native virtual storage across Dreamcast, GameCube, Wii, Wii U, 3DS, Xbox, Xbox 360, PS3, and PC
 *    ([NativeStorageImports])
 *
 * Never fabricates compatibility: non-portable states and engine-specific memory cards
 * explicitly reject cross-engine restore attempts.
 */
object UnifiedSaveInventoryService {
    fun compatibilityRefusal(
        record: UnifiedSaveRecord,
        targetEngineId: String,
    ): String? {
        if (record.portable) return null
        if (record.engineCompatibility.equals(targetEngineId, ignoreCase = true)) return null
        return "${record.saveKind.label} for ${record.gameTitle} requires engine " +
            "'${record.engineCompatibility}' and cannot be restored into '$targetEngineId'."
    }

    fun collect(
        context: Context,
        binding: CartridgeSaveBinding,
        games: List<Game>,
        ownerProfileId: String = PlayerProfile.LEGACY_OWNER_ID,
        includeSafeSaveDb: Boolean = true,
        includeNativeStorage: Boolean = true,
    ): UnifiedSaveSummary {
        val records = mutableListOf<UnifiedSaveRecord>()
        val gamesByCartridge = games.associateBy { it.cartridgeId }
        val directories = DirectoriesManager(context)

        // 1. Cartridge-bound saves, states, autosaves, memory cards (including ARMSX2), and RTC sidecars.
        games.forEach { game ->
            val system =
                com.swordfish.lemuroid.lib.library.GameSystem.all().firstOrNull {
                    it.id.dbname == game.systemId
                }
            val boundGroups =
                runCatching {
                    val managed =
                        binding.inspectBoundSaves(
                            game,
                            system?.systemCoreConfigs.orEmpty(),
                            includeMissing = false,
                        )
                    if (game.systemId == com.swordfish.lemuroid.lib.library.SystemID.PLAYSTATION_2.dbname) {
                        val cards =
                            com.swordfish.lemuroid.lib.saves.safesave.Armsx2FileCards.discover(
                                context.filesDir,
                                game.cartridgeId,
                                includeMissing = false,
                            )
                        if (cards.isNotEmpty()) {
                            managed +
                                CartridgeSaveBinding.BoundSaveGroup(
                                    com.swordfish.lemuroid.lib.saves.safesave.Armsx2FileCards.ENGINE_ID,
                                    null,
                                    cards.map {
                                        CartridgeSaveBinding.BoundSaveFile(
                                            it,
                                            CartSaveArchive.Kind.MEMORY_CARD,
                                            it.name,
                                        )
                                    },
                                )
                        } else {
                            managed
                        }
                    } else {
                        managed
                    }
                }.getOrDefault(emptyList())
            boundGroups.forEach { group ->
                group.files.filter { it.file.isFile }.forEach { artifact ->
                    val kind =
                        when {
                            artifact.logicalName.endsWith(".rtc", ignoreCase = true) -> UnifiedSaveKind.RTC_DATA
                            artifact.kind == CartSaveArchive.Kind.GAME_SAVE -> UnifiedSaveKind.BATTERY_SAVE
                            artifact.kind == CartSaveArchive.Kind.AUTOSAVE -> UnifiedSaveKind.AUTOSAVE_STATE
                            artifact.kind == CartSaveArchive.Kind.MANUAL_STATE -> UnifiedSaveKind.SAVE_STATE
                            artifact.kind == CartSaveArchive.Kind.MEMORY_CARD -> UnifiedSaveKind.MEMORY_CARD
                            else -> UnifiedSaveKind.BATTERY_SAVE
                        }
                    records +=
                        UnifiedSaveRecord(
                            recordId = "bound:${game.cartridgeId}:${group.engineId}:${artifact.logicalName}",
                            cartridgeId = game.cartridgeId,
                            gameTitle = game.displayName(),
                            consoleId = game.systemId,
                            saveKind = kind,
                            ownerProfileId = ownerProfileId,
                            timestampMillis = artifact.file.lastModified(),
                            sizeBytes = artifact.file.length(),
                            integrity = UnifiedSaveIntegrity.UNVERIFIED_LIVE,
                            engineCompatibility =
                                if (kind.portableAcrossEngines) "portable-battery" else group.engineId,
                            locationLabel = artifact.logicalName,
                        )
                }
            }
        }

        // 2. Recorded SafeSave database snapshots (verified SHA-256 metadata).
        if (includeSafeSaveDb) {
            runCatching {
                val database = SafeSaveDatabase.create(context.applicationContext)
                try {
                    val index = RoomSafeSaveIndex(database.safeSaveDao())
                    index.allSnapshots().forEach { snapshot ->
                        val game = gamesByCartridge[snapshot.cartridgeUuid]
                        records +=
                            UnifiedSaveRecord(
                                recordId = "snapshot:${snapshot.snapshotId}",
                                cartridgeId = snapshot.cartridgeUuid,
                                gameTitle = game?.displayName() ?: snapshot.groupName,
                                consoleId = snapshot.platform.lowercase(),
                                saveKind = UnifiedSaveKind.PSP_SAVEDATA_SNAPSHOT,
                                ownerProfileId = ownerProfileId,
                                timestampMillis = snapshot.captureTime,
                                sizeBytes = snapshot.totalBytes,
                                integrity =
                                    when (snapshot.verificationState) {
                                        SafeSaveVerificationState.VERIFIED -> UnifiedSaveIntegrity.VERIFIED
                                        else -> UnifiedSaveIntegrity.CORRUPT
                                    },
                                engineCompatibility = snapshot.engineId,
                                locationLabel = "${snapshot.groupName} (${snapshot.fileCount} files)",
                                sha256 = snapshot.aggregateSha256,
                            )
                    }
                } finally {
                    database.close()
                }
            }
        }

        // 3. Live engine-native virtual storage targets (including PS3 HDD savedata & PC progress).
        if (includeNativeStorage) {
            val filesRoot = context.filesDir.canonicalFile
            val savesRoot = directories.getSavesDirectory().canonicalFile
            val systemRoot = directories.getSystemDirectory().canonicalFile
            NativeStorageImports.Family.entries.forEach { family ->
                val targets =
                    if (family.requiresCartridge) {
                        games.flatMap { game ->
                            runCatching {
                                NativeStorageImports.discover(context, family, game.cartridgeId)
                            }.getOrDefault(emptyList())
                        }
                    } else {
                        runCatching {
                            NativeStorageImports.discover(context, family, null)
                        }.getOrDefault(emptyList())
                    }
                targets.forEach { target ->
                    val baseDir =
                        when {
                            target.family.privateRoot -> filesRoot
                            target.systemRoot -> systemRoot
                            else -> savesRoot
                        }
                    val file = File(baseDir, target.relativePath)
                    val bytes =
                        if (file.isFile) {
                            file.length()
                        } else if (file.isDirectory) {
                            runCatching {
                                file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                            }.getOrDefault(0L)
                        } else {
                            0L
                        }
                    val game = target.cartridgeId?.let(gamesByCartridge::get)
                    records +=
                        UnifiedSaveRecord(
                            recordId = "native:${family.name}:${target.relativePath}",
                            cartridgeId = target.cartridgeId,
                            gameTitle = game?.displayName() ?: family.label,
                            consoleId = familyConsoleId(family),
                            saveKind =
                                if (family == NativeStorageImports.Family.PC) {
                                    UnifiedSaveKind.PC_PERSISTENT_DATA
                                } else {
                                    UnifiedSaveKind.NATIVE_CONSOLE_STORAGE
                                },
                            ownerProfileId = ownerProfileId,
                            timestampMillis = file.lastModified(),
                            sizeBytes = bytes,
                            integrity =
                                if (file.exists()) {
                                    UnifiedSaveIntegrity.UNVERIFIED_LIVE
                                } else {
                                    UnifiedSaveIntegrity.MISSING
                                },
                            engineCompatibility = familyEngineId(family),
                            locationLabel = target.relativePath,
                            nativeUserRef =
                                if (family == NativeStorageImports.Family.VITA ||
                                    family == NativeStorageImports.Family.PS3
                                ) {
                                    target.relativePath.substringBeforeLast("/savedata/").substringAfterLast('/')
                                } else {
                                    null
                                },
                        )
                }
            }
        }

        return UnifiedSaveSummary(
            records = records.sortedByDescending { it.timestampMillis },
            ownerProfileId = ownerProfileId,
            capturedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun familyConsoleId(family: NativeStorageImports.Family): String =
        when (family) {
            NativeStorageImports.Family.DREAMCAST -> "dc"
            NativeStorageImports.Family.GAMECUBE -> "gc"
            NativeStorageImports.Family.WII -> "wii"
            NativeStorageImports.Family.WII_U -> "wiiu"
            NativeStorageImports.Family.THREE_DS -> "3ds"
            NativeStorageImports.Family.XBOX -> "xbox"
            NativeStorageImports.Family.XBOX_360 -> "xbox360"
            NativeStorageImports.Family.PS3 -> "ps3"
            NativeStorageImports.Family.VITA -> "vita"
            NativeStorageImports.Family.PC -> "dos"
        }

    private fun familyEngineId(family: NativeStorageImports.Family): String =
        when (family) {
            NativeStorageImports.Family.DREAMCAST -> "flycast_modern"
            NativeStorageImports.Family.GAMECUBE -> "dolphin_modern"
            NativeStorageImports.Family.WII -> "dolphin_modern"
            NativeStorageImports.Family.WII_U -> "cemu_vulkan"
            NativeStorageImports.Family.THREE_DS -> "citra"
            NativeStorageImports.Family.XBOX -> "hakux_sdl3"
            NativeStorageImports.Family.XBOX_360 -> "xenia_android"
            NativeStorageImports.Family.PS3 -> "ps3_native"
            NativeStorageImports.Family.VITA -> "vita3k"
            NativeStorageImports.Family.PC -> "pc_dos_wine"
        }
}
