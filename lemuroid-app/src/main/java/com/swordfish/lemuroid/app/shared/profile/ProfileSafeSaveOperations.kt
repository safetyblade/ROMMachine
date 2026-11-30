package com.swordfish.lemuroid.app.shared.profile

import android.content.Context
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.saves.safesave.ProfileSaveRoundtrip
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Private same-player archive operations. No cross-player copy, SAF, or production route yet. */
internal class ProfileSafeSaveOperations(
    private val context: Context,
    private val database: RetrogradeDatabase,
    private val sessions: ProfileSessionCoordinator,
    private val fence: ProfileSwitchFence = ProfileSessionAdapters.idleFence(context),
) {
    suspend fun export(
        epoch: UUID,
        cartridgeId: String,
        core: CoreID,
    ): UUID {
        val id = UUID.randomUUID()
        operate(epoch, cartridgeId, core) { service, directory ->
            service.export(File(directory, "$id.cartsave"))
        }
        return id
    }

    suspend fun preview(
        epoch: UUID,
        cartridgeId: String,
        core: CoreID,
        archiveId: UUID,
    ): ProfileSaveRoundtrip.Preview =
        operate(epoch, cartridgeId, core) { service, directory ->
            service.preview(archive(directory, archiveId))
        }

    suspend fun restore(
        epoch: UUID,
        cartridgeId: String,
        core: CoreID,
        archiveId: UUID,
        approved: ProfileSaveRoundtrip.Preview,
    ) {
        operate(epoch, cartridgeId, core) { service, directory ->
            service.restore(archive(directory, archiveId), approved, directory)
        }
    }

    private fun archive(
        directory: File,
        id: UUID,
    ): File {
        val file = File(directory, "$id.cartsave")
        require(file == file.canonicalFile && file.isFile)
        return file
    }

    private suspend fun <T : Any> operate(
        epoch: UUID,
        cartridgeId: String,
        core: CoreID,
        action: (ProfileSaveRoundtrip, File) -> T,
    ): T =
        checkNotNull(
            sessions.withCurrentSession(epoch) { actor ->
                require(actor.role != PlayerProfile.Role.JUNIOR)
                require(actor.profileId != PlayerProfile.LEGACY_OWNER_ID)
                var result: T? = null
                val acquired =
                    fence.whileIdle {
                        result =
                            withContext(Dispatchers.IO) {
                                val game = checkNotNull(database.gameDao().selectByCartridgeId(cartridgeId))
                                val system = SystemID.entries.single { it.dbname == game.systemId }
                                val binary = File(context.applicationInfo.nativeLibraryDir, core.libretroFileName)
                                require(binary.isFile)
                                val storage =
                                    ProfileSaveStorage(context.filesDir, actor.profileId, cartridgeId, system, core)
                                val runtime =
                                    ProfileRuntimeSaves(storage, DirectoriesManager(context), ModFiles.sha256(binary))
                                // Backup never creates a new save binding or accepts a caller's version declaration.
                                storage.requireEngineVersion(runtime.engineSha256)
                                val root = context.noBackupFilesDir.canonicalFile
                                val directory = File(root, "safesave/profile-archives/${actor.profileId}")
                                require(directory == directory.canonicalFile)
                                check(directory.mkdirs() || directory.isDirectory)
                                action(ProfileSaveRoundtrip(context, runtime, game), directory)
                            }
                    }
                check(acquired) { "Game or save storage is busy" }
                checkNotNull(result)
            },
        ) { "Current authenticated player required" }
}
