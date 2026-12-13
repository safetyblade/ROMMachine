package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.game.pc.PcManagedSession
import com.swordfish.lemuroid.app.shared.game.ps2next.Ps2Onboarding
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuEngine
import com.swordfish.lemuroid.app.shared.gamecrash.GameCrashActivity
import com.swordfish.lemuroid.app.shared.main.GameLaunchTaskHandler
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.common.displayToast
import com.swordfish.lemuroid.lib.core.CoresSelection
import com.swordfish.lemuroid.lib.core.NativeCoreProvisioner
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcWineCartridges
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class GameLauncher(
    private val coresSelection: CoresSelection,
    private val gameLaunchTaskHandler: GameLaunchTaskHandler,
) {
    /** Reopen only after the isolated runtime has released the shared game lock. */
    suspend fun reopenNativeGame(
        activity: Activity,
        data: Intent?,
    ): Boolean {
        if (data?.getBooleanExtra("cartdeck.reopen", false) != true) return false
        val game = data.getSerializableExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME) as? Game ?: return false
        // Android caches SharedPreferences per process. Apply the recovery choice
        // in the shelf process before asking it to select the next engine.
        if (!applyRecoveryChoice(activity.applicationContext, data, game)) {
            gameLaunchTaskHandler.handleGameFinish(
                false,
                activity,
                BaseGameActivity.RESULT_ERROR,
                Intent().putExtra(
                    BaseGameActivity.PLAY_GAME_RESULT_ERROR,
                    "Could not select the recovery engine. Saves were retained.",
                ),
            )
            return true
        }
        var attempts = 0
        while (GameProcessLock.isHeldByAnotherProcess(activity) && attempts++ < 100) {
            kotlinx.coroutines.delay(100)
        }
        if (!launchGameAsync(
                activity,
                game,
                false,
                data.getBooleanExtra(BaseGameActivity.PLAY_GAME_RESULT_LEANBACK, false),
            )
        ) {
            gameLaunchTaskHandler.handleGameFinish(
                false,
                activity,
                BaseGameActivity.RESULT_ERROR,
                Intent().putExtra(
                    BaseGameActivity.PLAY_GAME_RESULT_ERROR,
                    "The previous game process has not stopped. Return to Shelf and retry.",
                ),
            )
        }
        return true
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun launchGameAsync(
        activity: Activity,
        game: Game,
        loadSave: Boolean,
        leanback: Boolean,
        recommendation: String? = null,
    ): Boolean {
        if (GameProcessLock.isHeldByAnotherProcess(activity.applicationContext)) {
            activity.displayToast(R.string.game_process_another_game_running)
            return false
        }

        GlobalScope.launch(Dispatchers.Main) {
            var engineId: String? = null
            try {
                check(withContext(Dispatchers.IO) { ProfileRuntimeResolver.canPlay(activity, game) }) {
                    "This cartridge is not approved for the active player."
                }
                if (game.systemId == VitaLaunchContract.SYSTEM_ID) {
                    engineId = VitaLaunchContract.ENGINE_ID
                    check(
                        BuildConfig.DEBUG && BuildConfig.VITA_HOST_ENABLED && android.os.Build.VERSION.SDK_INT >= 28,
                    ) {
                        "The embedded Vita runtime is unavailable in this build."
                    }
                    val titleId =
                        requireNotNull(VitaLaunchContract.titleId(game.systemId, game.fileUri)) {
                            "The Vita cartridge is not bound to an installed title."
                        }
                    val identity =
                        withContext(Dispatchers.IO) {
                            ProfileRuntimeResolver.activeIdentity(activity.applicationContext)
                        }
                    if (identity !is ProfileRuntimeResolver.ActiveIdentity.LegacyOwner) {
                        Toast.makeText(activity, "Using shared Vita saves", Toast.LENGTH_LONG).show()
                    }
                    GameSessionCheckpoint.launch(
                        activity,
                        Intent().setClassName(activity, VitaLaunchContract.ACTIVITY)
                            .putExtra("cartdeck.game", game)
                            .putExtra("cartdeck.leanback", leanback)
                            .putExtra("cartdeck.gemOrigin", recommendation)
                            .putExtra(VitaLaunchContract.EXTRA_TITLE_ID, titleId),
                        game,
                        VitaLaunchContract.ENGINE_ID,
                    )
                    gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    return@launch
                }
                val system = GameSystem.findById(game.systemId)
                if (system.id == SystemID.DOS) {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val managed =
                        withContext(Dispatchers.IO) {
                            PcManagedSession.resolve(activity, game)
                        }
                    if (managed != null) {
                        val wine = withContext(Dispatchers.IO) { PcWineCartridges.isWine(managed) }
                        if (wine && !BuildConfig.PC_WINE_NATIVE_ENABLED) {
                            Toast.makeText(
                                activity,
                                "The Windows runtime is unavailable in this build. " +
                                    "Your cartridge and saves are preserved.",
                                Toast.LENGTH_LONG,
                            ).show()
                            return@launch
                        }
                        if (BuildConfig.PC_INTEGRATION_ENABLED) {
                            val host =
                                if (wine) {
                                    "org.winehq.wine.WineActivity"
                                } else {
                                    "com.swordfish.lemuroid.app.pc.PcIntegratedActivity"
                                }
                            val pcSystemLabel = if (wine) "Windows PC" else "DOS PC"
                            val pcEngineLabel = if (wine) "Wine 10 ARM64" else "DOSBox Pure"
                            val target =
                                Intent().setClassName(activity, host)
                                    .putExtra("cartdeck.game", game)
                                    .putExtra("cartdeck.leanback", leanback)
                                    .putExtra("cartdeck.gemOrigin", recommendation)
                                    .putExtra("cartdeck.pcSystemLabel", pcSystemLabel)
                            GameSessionCheckpoint.launch(activity, target, game, pcEngineLabel)
                            gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                            return@launch
                        }
                    }
                }
                // The Wii U catalogue is independently searchable before Cemu's
                // Vulkan host passes physical gameplay QA. Never try to launch
                // a catalogue-only cartridge via the existing GLES frontend.
                if (system.id == SystemID.WII_U &&
                    WiiuEngine.engineeringBuild
                ) {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val engine = NativeEngineRegistry.engines(system).single()
                    engineId = engine.id
                    val eligibility = NativeEngineRegistry.eligibility(activity, engine)
                    check(eligibility.eligible) { eligibility.reason ?: "Cemu is unavailable" }
                    EngineSelectionPreferences(activity.applicationContext).beginLaunch(game, engine)
                    GameSessionCheckpoint.launch(
                        activity,
                        Intent().setClassName(
                            activity,
                            "com.swordfish.lemuroid.app.debug.WiiuVulkanRuntimeProbeActivity",
                        )
                            .putExtra("cartdeck.game", game)
                            .putExtra("cartdeck.leanback", leanback)
                            .putExtra("cartdeck.startTime", android.os.SystemClock.elapsedRealtime())
                            .putExtra("cartdeck.gemOrigin", recommendation),
                        game,
                        engine.id,
                    )
                    gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    return@launch
                }
                if (system.id == SystemID.WII_U) {
                    Toast.makeText(
                        activity,
                        "Wii U cartridges are indexed. The in-app Vulkan engine is not yet approved for gameplay.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@launch
                }
                val screenClass =
                    CartdeckScreenPolicy.screenClass(
                        isTvHardware =
                            activity.packageManager.hasSystemFeature("android.hardware.type.television") ||
                                activity.packageManager.hasSystemFeature("android.software.leanback"),
                        explicitTvMode = leanback,
                        smallestWidthDp = activity.resources.configuration.smallestScreenWidthDp,
                    )
                val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                if (
                    CartdeckScreenPolicy.eligibility(system.id, screenClass, landscape) ==
                    CartdeckScreenEligibility.REQUIRES_PORTRAIT_DUAL_SCREEN
                ) {
                    Toast.makeText(
                        activity,
                        "DS dual-screen games require portrait handheld/tablet mode. " +
                            "They are unavailable in TV and landscape modes.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@launch
                }
                // Asset readiness must not depend on opening the optional Setup UI.
                if (system.id in setOf(SystemID.PSX, SystemID.PSP)) {
                    EmulatorModernAssetsProvisioner.installIfBundled(activity.applicationContext)
                }
                val enginePreferences = EngineSelectionPreferences(activity.applicationContext)
                if (system.id == SystemID.PLAYSTATION_2 &&
                    Ps2Onboarding.showIfNeeded(activity, game, enginePreferences) {
                        launchGameAsync(activity, game, loadSave, leanback, recommendation)
                    }
                ) {
                    return@launch
                }
                val legacyCoreConfig =
                    if (system.nativeBackend == null) {
                        coresSelection.getCoreConfigForSystem(
                            system,
                        )
                    } else {
                        null
                    }
                val selection = withContext(Dispatchers.IO) { enginePreferences.select(game, legacyCoreConfig) }
                engineId = selection.engine.id
                if (system.id == SystemID.PLAYSTATION_3) {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val id = selection.engine.id
                    val missing =
                        withContext(Dispatchers.IO) {
                            val storage = com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage(activity.filesDir, id)
                            if (storage.firmwareInstalled() || storage.stagedFirmware() != null ||
                                storage.firmwareInstallInterrupted()
                            ) {
                                null
                            } else {
                                storage.firmwareStatus()
                            }
                        }
                    if (missing != null) {
                        Toast.makeText(
                            activity,
                            "$id · $missing. Install PS3 firmware for this engine.",
                            Toast.LENGTH_LONG,
                        ).show()
                        activity.startActivity(
                            Intent().setClassName(
                                activity,
                                "com.swordfish.lemuroid.app.debug.ps3.Ps3ManagementActivity",
                            ).putExtra("engine", id),
                        )
                        return@launch
                    }
                    enginePreferences.beginLaunch(game, selection.engine)
                    GameSessionCheckpoint.launch(
                        activity,
                        Intent().setClassName(activity, com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine.ACTIVITY)
                            .putExtra("cartdeck.game", game).putExtra("cartdeck.engine", selection.engine.id)
                            .putExtra("cartdeck.leanback", leanback)
                            .putExtra("cartdeck.gemOrigin", recommendation),
                        game,
                        selection.engine.id,
                    )
                    gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    return@launch
                }
                if (selection.engine.host == NativeEngineRegistry.Host.ARMSX2_ANDROID) {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    enginePreferences.beginLaunch(game, selection.engine)
                    GameSessionCheckpoint.launch(
                        activity,
                        Intent().setClassName(activity, "com.swordfish.lemuroid.app.debug.Armsx2RuntimeProbeActivity")
                            .putExtra("cartdeck.game", game).putExtra("cartdeck.leanback", leanback)
                            .putExtra("cartdeck.startTime", android.os.SystemClock.elapsedRealtime())
                            .putExtra("cartdeck.gemOrigin", recommendation),
                        game,
                        selection.engine.id,
                    )
                    gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    return@launch
                }
                if (system.nativeBackend == "hakux") {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    if (com.swordfish.lemuroid.app.shared.game.xbox.XboxGameLauncher.launch(
                            activity,
                            game,
                            leanback,
                            recommendation,
                        )
                    ) {
                        runCatching { enginePreferences.beginLaunch(game, selection.engine) }
                        gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    }
                    return@launch
                }
                if (system.nativeBackend == "xenia") {
                    val isolationBlock =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                                .checkNativeEngineAccess(activity.applicationContext, system)
                        }
                    if (isolationBlock != null) {
                        Toast.makeText(activity, isolationBlock, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360GameLauncher.launch(
                        activity,
                        game,
                        leanback,
                        recommendation,
                    )
                    enginePreferences.beginLaunch(game, selection.engine)
                    gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                    return@launch
                }
                val selectedCoreConfig =
                    PSPModernCoreConfig.configure(
                        PlayStationModernCoreConfig.configure(
                            requireNotNull(selection.engine.config),
                        ),
                    )
                val coreConfig =
                    if (
                        selectedCoreConfig.coreID in
                        setOf(
                            CoreID.FLYCAST_MODERN,
                            CoreID.DOLPHIN_MODERN,
                            CoreID.PLAY_MODERN,
                        )
                    ) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                selectedCoreConfig.copy(
                                    statesVersion =
                                        NativeCoreProvisioner.stateVersion(
                                            activity.applicationContext,
                                            selectedCoreConfig.coreID,
                                        ),
                                )
                            }.getOrThrow()
                        }
                    } else {
                        selectedCoreConfig
                    }
                val blockedReason =
                    withContext(Dispatchers.IO) {
                        com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.blockedReasonOrNull(
                            activity.applicationContext,
                            game,
                            coreConfig,
                        )
                    }
                if (blockedReason != null) {
                    Toast.makeText(activity, blockedReason, Toast.LENGTH_LONG).show()
                    return@launch
                }
                enginePreferences.beginLaunch(game, selection.engine)
                gameLaunchTaskHandler.handleGameStart(activity.applicationContext)
                BaseGameActivity.launchGame(
                    activity,
                    coreConfig,
                    game,
                    loadSave && !selection.changedEngine,
                    leanback,
                    recommendation,
                )
            } catch (error: Exception) {
                // A failure before GameActivity starts was previously lost in an
                // unhandled launch coroutine. Show a safe diagnostic without
                // exposing ROM paths or ContentResolver URIs.
                Timber.e(error, "CARTDECK game launch setup failed")
                if (!activity.isFinishing && !activity.isDestroyed) {
                    val selectionError = error as? EngineSelectionPreferences.SelectionException
                    GameCrashActivity.launch(
                        activity,
                        if (error is EngineSelectionPreferences.SelectionException) {
                            "Check the cartridge's compatibility settings before trying again."
                        } else {
                            "The game could not start."
                        },
                        if (error is EngineSelectionPreferences.SelectionException) {
                            error.message
                        } else {
                            error.javaClass.simpleName
                        },
                        cartridge = game,
                        engineId = selectionError?.engineId ?: engineId,
                        launchStage = selectionError?.stage ?: "Launch setup",
                    )
                }
            }
        }

        return true
    }

    companion object {
        internal fun applyRecoveryChoice(
            context: Context,
            data: Intent,
            game: Game,
        ): Boolean {
            val engine = data.getStringExtra("cartdeck.reopen.engine") ?: return true
            return EngineSelectionPreferences(context).setPreferred(GameSystem.findById(game.systemId), engine, game)
        }
    }
}
