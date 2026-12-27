package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.common.kotlin.readBytesUncompressedAtomic
import com.swordfish.lemuroid.common.kotlin.readTextAtomic
import com.swordfish.lemuroid.common.kotlin.runCatchingWithRetry
import com.swordfish.lemuroid.common.kotlin.writeBytesCompressedAtomic
import com.swordfish.lemuroid.common.kotlin.writeTextAtomic
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

class StatesManager(
    private val directoriesManager: DirectoriesManager,
    private val binding: CartridgeSaveBinding? = null,
    private val profileStorage: ProfileSaveStorage? = null,
) {
    suspend fun getSlotSave(
        game: Game,
        coreID: CoreID,
        index: Int,
        namespace: String = coreID.coreName,
    ): SaveState? =
        withContext(Dispatchers.IO) {
            assert(index in 0 until MAX_STATES)
            getSaveState(game, getSlotSaveFileName(game, index), namespace)
        }

    suspend fun setSlotSave(
        game: Game,
        saveState: SaveState,
        coreID: CoreID,
        index: Int,
        namespace: String = coreID.coreName,
    ) = withContext(Dispatchers.IO) {
        assert(index in 0 until MAX_STATES)
        setSaveState(game, getSlotSaveFileName(game, index), namespace, saveState)
    }

    suspend fun preserveFlycastResume(
        game: Game,
        namespace: String,
    ) {
        val prefix = CoreID.FLYCAST_MODERN.coreName + "/versions/"
        require(namespace.startsWith(prefix) && namespace.removePrefix(prefix).toIntOrNull() != null)
        val state = getStateFile(game, getAutoSaveFileName(game), namespace)
        val parent = requireNotNull(state.parentFile).canonicalFile
        require(state.isFile && state.canonicalFile == state)
        val backup = File(parent, ".recovery-flycast-${java.util.UUID.randomUUID()}")
        check(backup.mkdir())
        val metadata = File(parent, state.name + ".metadata")
        if (metadata.exists()) {
            require(metadata.isFile && metadata.canonicalFile == metadata)
            metadata.copyTo(File(backup, metadata.name))
        }
        // Same filesystem. The active snapshot survives any failure before this final rename.
        check(state.renameTo(File(backup, state.name)))
    }

    suspend fun preserveWiiResume(
        game: Game,
        namespace: String,
    ): Boolean {
        require(com.swordfish.lemuroid.lib.game.rii.Riivolution.installed(game))
        val state = getStateFile(game, getAutoSaveFileName(game), namespace)
        return com.swordfish.lemuroid.lib.game.rii.WiiResumeRecovery.preserve(state, game.cartridgeId)
    }

    suspend fun getAutoSaveInfo(
        game: Game,
        coreID: CoreID,
        namespace: String = coreID.coreName,
    ): SaveInfo =
        withContext(Dispatchers.IO) {
            val autoSaveFile = getStateFile(game, getAutoSaveFileName(game), namespace)
            val autoSaveHasData = autoSaveFile.length() > 0
            SaveInfo(autoSaveFile.exists() && autoSaveHasData, autoSaveFile.lastModified())
        }

    suspend fun getAutoSave(
        game: Game,
        coreID: CoreID,
        namespace: String = coreID.coreName,
    ) = withContext(Dispatchers.IO) {
        getSaveState(game, getAutoSaveFileName(game), namespace)
    }

    suspend fun setAutoSave(
        game: Game,
        coreID: CoreID,
        saveState: SaveState,
        namespace: String = coreID.coreName,
    ) = withContext(Dispatchers.IO) {
        setSaveState(game, getAutoSaveFileName(game), namespace, saveState)
    }

    suspend fun getSavedSlotsInfo(
        game: Game,
        coreID: CoreID,
        namespace: String = coreID.coreName,
    ): List<SaveInfo> =
        withContext(Dispatchers.IO) {
            (0 until MAX_STATES)
                .map { getStateFile(game, getSlotSaveFileName(game, it), namespace) }
                .map { SaveInfo(it.exists(), it.lastModified()) }
                .toList()
        }

    private suspend fun getSaveState(
        game: Game,
        fileName: String,
        coreName: String,
    ): SaveState? {
        return runCatchingWithRetry(FILE_ACCESS_RETRIES) {
            val saveFile = getStateFile(game, fileName, coreName)
            val metadataFile = getMetadataStateFile(game, fileName, coreName)
            if (saveFile.exists()) {
                val byteArray = saveFile.readBytesUncompressedAtomic()
                val stateMetadata =
                    runCatching {
                        Json.Default.decodeFromString(
                            SaveState.Metadata.serializer(),
                            metadataFile.readTextAtomic(),
                        )
                    }
                SaveState(byteArray, stateMetadata.getOrNull() ?: SaveState.Metadata())
            } else {
                null
            }
        }.getOrThrow()
    }

    private suspend fun setSaveState(
        game: Game,
        fileName: String,
        coreName: String,
        saveState: SaveState,
    ) {
        runCatchingWithRetry(FILE_ACCESS_RETRIES) {
            writeStateToDisk(game, fileName, coreName, saveState.state)
            writeMetadataToDisk(game, fileName, coreName, saveState.metadata)
        }.getOrThrow()
    }

    private suspend fun writeMetadataToDisk(
        game: Game,
        fileName: String,
        coreName: String,
        metadata: SaveState.Metadata,
    ) {
        val metadataFile = getMetadataStateFile(game, fileName, coreName)
        metadataFile.writeTextAtomic(Json.encodeToString(SaveState.Metadata.serializer(), metadata))
    }

    private suspend fun writeStateToDisk(
        game: Game,
        fileName: String,
        coreName: String,
        stateArray: ByteArray,
    ) {
        val saveFile = getStateFile(game, fileName, coreName)
        saveFile.writeBytesCompressedAtomic(stateArray)
    }

    private suspend fun getStateFile(
        game: Game,
        fileName: String,
        coreName: String,
    ): File {
        profileStorage?.let { return it.stateFile(game, coreName, fileName) }
        val directory =
            binding?.stateDirectory(game, coreName)
                ?: File(directoriesManager.getStatesDirectory(), coreName).apply { mkdirs() }
        return File(directory, fileName)
    }

    private suspend fun getMetadataStateFile(
        game: Game,
        stateFileName: String,
        coreName: String,
    ): File {
        profileStorage?.let { return it.stateFile(game, coreName, "$stateFileName.metadata") }
        val directory =
            binding?.stateDirectory(game, coreName)
                ?: File(directoriesManager.getStatesDirectory(), coreName).apply { mkdirs() }
        return File(directory, "$stateFileName.metadata")
    }

    private fun getAutoSaveFileName(game: Game) = "${game.saveFileName()}.state"

    private fun getSlotSaveFileName(
        game: Game,
        index: Int,
    ) = "${game.saveFileName()}.slot${index + 1}"

    companion object {
        const val MAX_STATES = 4
        private const val FILE_ACCESS_RETRIES = 3
    }
}
