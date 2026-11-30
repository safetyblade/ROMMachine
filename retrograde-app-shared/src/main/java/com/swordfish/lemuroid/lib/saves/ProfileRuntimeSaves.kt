package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

/** One explicit binding shared by the common loader and future host write/preview handlers. */
class ProfileRuntimeSaves(
    val storage: ProfileSaveStorage,
    directories: DirectoriesManager,
    val engineSha256: String,
) {
    init {
        require(Regex("[a-f0-9]{64}").matches(engineSha256))
    }

    val ram = SavesManager(directories, profileStorage = storage)
    val states = StatesManager(directories, profileStorage = storage)
    val previews = StatesPreviewManager(directories, profileStorage = storage)
    val coherency = SavesCoherencyEngine(ram, states)

    fun validate(
        game: Game,
        config: SystemCoreConfig,
    ) {
        require(game.cartridgeId == storage.cartridgeId && game.systemId == storage.systemId.dbname)
        require(config.coreID == storage.core && config.stateNamespace == storage.core.coreName)
    }

    /** Source-level candidate; a digest does not certify native isolation. */
    fun verifyEngine(binary: File) {
        require(binary.isFile)
        require(com.swordfish.lemuroid.lib.mods.ModFiles.sha256(binary) == engineSha256)
        storage.bindEngineVersion(engineSha256)
    }
}
