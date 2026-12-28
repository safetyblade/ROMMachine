package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.content.Context
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.PS2LaunchJournal
import com.swordfish.lemuroid.common.graphics.GraphicsUtils
import com.swordfish.lemuroid.common.graphics.takeScreenshot
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.WiiResumeRecovery
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.IncompatibleStateException
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.libretrodroid.GLRetroView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.math.roundToInt

class GameViewModelSaves(
    private val appContext: Context,
    private val system: GameSystem,
    private val game: Game,
    private val systemCoreConfig: SystemCoreConfig,
    private val retroGameView: GameViewModelRetroGameView,
    private val settingsManager: SettingsManager,
    private val savesManager: SavesManager,
    private val statesManager: StatesManager,
    private val statesPreviewManager: StatesPreviewManager,
    private val sideEffects: GameViewModelSideEffects,
    private val onStateRestored: () -> Unit,
) {
    private var currentQuickSave: SaveState? = null

    @Volatile private var protectAutoState = false

    data class SaveSnapshot(
        val sram: ByteArray,
        val autoSave: SaveState?,
    )

    private suspend fun recordSave(
        result: String,
        scope: String,
    ) {
        withContext(Dispatchers.IO) {
            val at = System.currentTimeMillis().toString()
            GameSessionCheckpoint(
                appContext,
            ).observe(fields = mapOf("saveWrite" to result, "saveWriteAt" to at, "saveScope" to scope))
            if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                PS2LaunchJournal(appContext).saveResult(result, scope, at)
            }
        }
    }

    suspend fun saveSlot(index: Int) {
        getCurrentSaveState()?.let {
            try {
                statesManager.setSlotSave(game, it, systemCoreConfig.coreID, index, systemCoreConfig.stateNamespace)
                recordSave("WRITE_COMPLETED", "STATE_SLOT")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                recordSave("WRITE_FAILED", "STATE_SLOT")
                throw error
            }
            runCatching {
                takeScreenshotPreview(index)
            }
        }
    }

    suspend fun loadSlot(index: Int) {
        try {
            statesManager.getSlotSave(game, systemCoreConfig.coreID, index, systemCoreConfig.stateNamespace)?.let {
                val loaded =
                    withContext(Dispatchers.IO) {
                        loadSaveState(it)
                    }

                if (!loaded) {
                    sideEffects.showToast(appContext.getString(R.string.game_toast_load_state_failed))
                }
            }
        } catch (e: Throwable) {
            val errorMessageId =
                when (e) {
                    is IncompatibleStateException -> R.string.error_message_incompatible_state
                    else -> R.string.game_toast_load_state_failed
                }
            sideEffects.showToast(appContext.getString(errorMessageId))
        }
    }

    suspend fun captureSaveSnapshot(useEmulationThread: Boolean): SaveSnapshot? {
        val retroGameView = retroGameView.retroGameView ?: return null
        val sramState = retroGameView.serializeSRAM(useEmulationThread)
        val autoSaveState =
            if (!protectAutoState && isAutoSaveEnabled()) {
                getCurrentSaveState(
                    useEmulationThread,
                )
            } else {
                null
            }
        return SaveSnapshot(sramState, autoSaveState)
    }

    suspend fun writeSaveSnapshot(snapshot: SaveSnapshot?) {
        if (snapshot == null) return
        Timber.i(
            "GameViewModelSaves.write game=%s core=%s writingSram=%s writingAutoSave=%s",
            game.id,
            systemCoreConfig.coreID,
            true,
            snapshot.autoSave != null,
        )
        try {
            savesManager.setSaveRAM(game, snapshot.sram, systemCoreConfig.coreID)
            if (snapshot.sram.isNotEmpty()) recordSave("WRITE_COMPLETED", "SRAM")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            recordSave("WRITE_FAILED", "SRAM")
            throw error
        }
        snapshot.autoSave?.let {
            try {
                statesManager.setAutoSave(game, systemCoreConfig.coreID, it, systemCoreConfig.stateNamespace)
                retroGameView.recordProjection()
                recordSave("WRITE_COMPLETED", "AUTO_STATE")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                recordSave("WRITE_FAILED", "AUTO_STATE")
                throw error
            }
        }
    }

    // On some cores unserialize fails with no reason. So we need to try multiple times.
    suspend fun restoreAutoSaveAsync(
        saveState: SaveState,
        saveRoot: File,
        systemRoot: File,
    ) {
        // PPSSPP and Mupen64 initialize some state while rendering the first frame, so we have to wait before restoring
        // the autosave. Do not change thread here. Stick to the GL one to avoid issues with PPSSPP.
        if (!isAutoSaveEnabled()) return

        try {
            retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>()
            val flycast = systemCoreConfig.coreID == CoreID.FLYCAST_MODERN
            if (flycast) {
                protectAutoState = true
                val conflict =
                    withContext(Dispatchers.IO) {
                        FlycastVmuReceipt.conflict(saveRoot, systemRoot, saveState.state)
                    }
                if (conflict != null) {
                    retroGameView.recordResume("cold-$conflict")
                    withContext(Dispatchers.IO) {
                        statesManager.preserveFlycastResume(game, systemCoreConfig.stateNamespace)
                    }
                    protectAutoState = false
                    sideEffects.showToast(appContext.getString(R.string.game_flycast_resume_preserved))
                    return
                }
            }
            val modified = Riivolution.installed(game)
            if (modified) protectAutoState = true
            val restored = restoreQuickSave(saveState)
            if (modified) {
                protectAutoState = !restored
                retroGameView.recordResume(if (restored) "auto-restored" else "auto-rejected")
            }
            if (flycast && restored) protectAutoState = false
            if (flycast) retroGameView.recordResume(if (restored) "auto-restored" else "auto-rejected")
        } catch (e: Throwable) {
            Timber.e(e, "Error while loading auto-save")
        }
    }

    private fun getCurrentSaveState(useEmulationThread: Boolean = true): SaveState? {
        val retroGameView = retroGameView.retroGameView ?: return null
        val currentDisk =
            if (system.hasMultiDiskSupport) {
                retroGameView.getCurrentDisk(useEmulationThread)
            } else {
                0
            }
        return SaveState(
            retroGameView.serializeState(useEmulationThread),
            SaveState.Metadata(currentDisk, systemCoreConfig.statesVersion),
        )
    }

    private suspend fun isAutoSaveEnabled(): Boolean {
        if (!systemCoreConfig.statesSupported || !settingsManager.autoSave()) return false
        return !Riivolution.installed(game) ||
            !withContext(Dispatchers.IO) {
                WiiResumeRecovery.coldOnly(appContext.noBackupFilesDir, game.cartridgeId)
            }
    }

    private suspend fun takeScreenshotPreview(index: Int) {
        val sizeInDp = StatesPreviewManager.PREVIEW_SIZE_DP
        val previewSize = GraphicsUtils.convertDpToPixel(sizeInDp, appContext).roundToInt()
        val preview = retroGameView.retroGameView?.takeScreenshot(previewSize, 3)
        if (preview != null) {
            statesPreviewManager.setPreviewForSlot(
                game,
                preview,
                systemCoreConfig.coreID,
                index,
                systemCoreConfig.stateNamespace,
            )
        }
    }

    // Now that we wait for the first rendered frame this is probably no longer needed, but we'll keep it just to be sure
    private suspend fun restoreQuickSave(saveState: SaveState): Boolean {
        repeat(10) {
            if (loadSaveState(saveState)) return true
            delay(200)
        }
        return loadSaveState(saveState)
    }

    private fun loadSaveState(saveState: SaveState): Boolean {
        val retroGameView = retroGameView.retroGameView ?: return false

        if (systemCoreConfig.statesVersion != saveState.metadata.version) {
            throw IncompatibleStateException()
        }

        if (system.hasMultiDiskSupport &&
            retroGameView.getAvailableDisks() > 1 &&
            retroGameView.getCurrentDisk() != saveState.metadata.diskIndex
        ) {
            retroGameView.changeDisk(saveState.metadata.diskIndex)
        }

        val restored = retroGameView.unserializeState(saveState.state)
        if (restored && systemCoreConfig.coreID == CoreID.DOLPHIN_MODERN) {
            this.retroGameView.submitProjection(retroGameView)
            onStateRestored()
        }
        return restored
    }

    fun saveQuickSave() {
        currentQuickSave = getCurrentSaveState()
        sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_saved))
    }

    fun loadQuickSave() {
        loadSaveState(currentQuickSave ?: return)
        sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_loaded))
    }
}
