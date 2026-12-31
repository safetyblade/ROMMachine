package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.game.GameActivity
import com.swordfish.lemuroid.app.mobile.feature.game.GameService
import com.swordfish.lemuroid.app.mobile.feature.main.CONSULT
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkFollowEncounter
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore
import com.swordfish.lemuroid.app.mobile.feature.main.CompanionState
import com.swordfish.lemuroid.app.mobile.feature.main.PIN_BODY
import com.swordfish.lemuroid.app.mobile.feature.main.PIN_TITLE
import com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay
import com.swordfish.lemuroid.app.mobile.feature.main.eligible
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.app.shared.GameMenuContract
import com.swordfish.lemuroid.app.shared.ImmersiveActivity
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.coreoptions.CoreOption
import com.swordfish.lemuroid.app.shared.coreoptions.LemuroidCoreOption
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelSideEffects
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.rumble.RumbleManager
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.app.tv.game.TVGameActivity
import com.swordfish.lemuroid.common.animationDuration
import com.swordfish.lemuroid.common.coroutines.launchOnState
import com.swordfish.lemuroid.common.displayToast
import com.swordfish.lemuroid.common.kotlin.serializable
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.game.GameLoader
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.ExposedSetting
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.lemuroid.lib.saves.safesave.SaveStorageLease
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import dagger.Lazy
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@OptIn(DelicateCoroutinesApi::class)
abstract class BaseGameActivity : ImmersiveActivity() {
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { game },
            { baseGameScreenViewModel.retroGameView.retroGameView },
            {
                !baseGameScreenViewModel.retroGameView.isPreparing() &&
                    baseGameScreenViewModel.retroGameView.retroGameView != null
            },
        )
    }

    private val companionState = CompanionState()
    private var cartlinkMenuOpening = false
    private var cartlinkFollowJob: Job? = null
    protected lateinit var game: Game
    private lateinit var system: GameSystem
    protected lateinit var systemCoreConfig: SystemCoreConfig

    @Inject
    lateinit var settingsManager: SettingsManager

    @Inject
    lateinit var statesManager: StatesManager

    @Inject
    lateinit var savesManager: SavesManager

    @Inject
    lateinit var statesPreviewManager: StatesPreviewManager

    @Inject
    lateinit var coreVariablesManager: CoreVariablesManager

    @Inject
    lateinit var inputDeviceManager: InputDeviceManager

    @Inject
    lateinit var gameLoader: GameLoader

    @Inject
    lateinit var controllerConfigsManager: ControllerConfigsManager

    @Inject
    lateinit var rumbleManager: RumbleManager

    @Inject
    lateinit var sharedPreferences: Lazy<SharedPreferences>

    private lateinit var baseGameScreenViewModel: BaseGameScreenViewModel

    private var gameplayAudio: LibretroGameplayAudio? = null

    private val startGameTime = System.currentTimeMillis()
    private var finishTriggered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requested = intent.getSerializableExtra(EXTRA_GAME) as? Game
        if (requested != null && !NativeGameSystems.active(requested.systemId)) {
            finish()
            return
        }
        setUpExceptionsHandler()
        if (!runCatching { SaveStorageLease.enterGameProcess(applicationContext) }.getOrDefault(false)) {
            setResult(
                RESULT_ERROR,
                Intent().putExtra(
                    PLAY_GAME_RESULT_ERROR,
                    "Save storage is busy. Try again when the operation finishes.",
                ),
            )
            finish()
            return
        }
        runCatching { GameSessionCheckpoint(applicationContext).bindProcess() }
        GameService.startService(applicationContext, intent)
        game = intent.getSerializableExtra(EXTRA_GAME) as Game
        systemCoreConfig = intent.getSerializableExtra(EXTRA_SYSTEM_CORE_CONFIG) as SystemCoreConfig
        system = GameSystem.findById(game.systemId)
        gameplayAudio = LibretroGameplayAudio(this, system.id, game.cartridgeId)
        runCatching {
            GameSessionCheckpoint(
                applicationContext,
            ).observe(
                "ACTIVITY_STARTED",
                mapOf(
                    "host" to "LibretroDroid",
                    "hostBuild" to com.swordfish.lemuroid.lib.BuildConfig.NATIVE_HOST_VERSION,
                ),
            )
        }
        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(applicationContext).stage(PS2LaunchJournal.Stage.ACTIVITY_STARTED)
        }

        val saveResolution =
            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.resolveForLibretro(
                applicationContext,
                game,
                systemCoreConfig,
                prepareEngineBinding = true,
            )
        val activeProfileRuntime =
            when (saveResolution) {
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                    .LaunchResolution.UseLegacyOwner,
                -> null
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                    .LaunchResolution.UseSharedSave,
                -> {
                    android.widget.Toast.makeText(
                        this,
                        "Using shared game saves",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                    null
                }
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                    .LaunchResolution.UseIsolatedProfile,
                -> saveResolution.runtime
                is com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
                    .LaunchResolution.BlockedUnsupportedIsolation,
                -> {
                    setResult(
                        RESULT_ERROR,
                        Intent().putExtra(PLAY_GAME_RESULT_ERROR, saveResolution.reason),
                    )
                    finish()
                    return
                }
            }
        val effectiveSavesManager = activeProfileRuntime?.ram ?: savesManager
        val effectiveStatesManager = activeProfileRuntime?.states ?: statesManager
        val effectiveStatesPreviewManager = activeProfileRuntime?.previews ?: statesPreviewManager

        val viewModel by viewModels<BaseGameScreenViewModel> {
            BaseGameScreenViewModel.Factory(
                applicationContext,
                game,
                settingsManager,
                inputDeviceManager,
                controllerConfigsManager,
                system,
                systemCoreConfig,
                sharedPreferences.get(),
                effectiveSavesManager,
                effectiveStatesManager,
                effectiveStatesPreviewManager,
                coreVariablesManager,
                rumbleManager,
            )
        }

        baseGameScreenViewModel = viewModel

        lifecycle.addObserver(baseGameScreenViewModel)

        val supportsCompanion = eligible(this, game)
        if (supportsCompanion) {
            val prefs =
                com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.load(this, game)
            companionState.quick = prefs.effectiveShortcutVisible
            savedInstanceState?.let { saved ->
                val savedJson = saved.getString("cartlink.saved.ref.json")
                val restored =
                    com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference.fromJson(savedJson)
                if (restored != null) {
                    companionState.reference = restored
                } else {
                    val savedTitle = saved.getString("cartlink.saved.title")
                    val savedBody = saved.getString("cartlink.saved.body")
                    if (savedTitle != null && savedBody != null) {
                        companionState.reference =
                            com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference(
                                title = savedTitle,
                                body = savedBody,
                            )
                    }
                }
                companionState.hidden = saved.getBoolean("cartlink.saved.hidden", false)
                companionState.fullyHidden = saved.getBoolean("cartlink.saved.fullyHidden", false)
                companionState.locked = saved.getBoolean("cartlink.saved.locked", false)
            }
        }
        setContent {
            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme {
                ReferenceOverlay(
                    game,
                    companionState,
                    supportsCompanion,
                    trainerInput = baseGameScreenViewModel.retroGameView.cartlinkInput,
                    play = {
                        BaseGameScreen(viewModel = baseGameScreenViewModel) { GameScreen(viewModel) }
                    },
                ) {
                    if (!baseGameScreenViewModel.retroGameView.isPreparing()) {
                        companionState.consult = requestGameMenuFromHardware()
                    }
                }
            }
        }

        lifecycleScope.launch {
            baseGameScreenViewModel.loadGame(
                applicationContext,
                game,
                systemCoreConfig,
                gameLoader,
                intent.getBooleanExtra(EXTRA_LOAD_SAVE, false),
                profileRuntime = activeProfileRuntime,
            )
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    baseGameScreenViewModel.requestFinish()
                }
            },
        )

        initialiseFlows()
        gameplayCapture.mount()
    }

    /** TV remote dedicated MENU key; never synthesize emulator gameplay input. */
    protected fun requestGameMenuFromHardware(): Boolean {
        if (!::baseGameScreenViewModel.isInitialized) return false
        return baseGameScreenViewModel.requestGameMenuFromHardware()
    }

    @Composable
    abstract fun GameScreen(viewModel: BaseGameScreenViewModel)

    private fun initialiseFlows() {
        launchOnState(Lifecycle.State.CREATED) {
            initializeViewModelsEffectsFlow()
        }
    }

    private fun setUpExceptionsHandler() {
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            if (::systemCoreConfig.isInitialized && systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                runOnUiThread { performUnexpectedErrorFinish(exception) }
            } else {
                performUnexpectedErrorFinish(exception)
            }
        }
    }

    private fun transformExposedSetting(
        exposedSetting: ExposedSetting,
        coreOptions: List<CoreOption>,
    ): LemuroidCoreOption? {
        return coreOptions
            .firstOrNull { it.variable.key == exposedSetting.key }
            ?.let { LemuroidCoreOption(exposedSetting, it) }
    }

    private fun displayOptionsDialog(
        currentTiltConfiguration: TiltConfiguration,
        tiltConfigurations: List<TiltConfiguration>,
    ) {
        if (baseGameScreenViewModel.loadingState.value || cartlinkMenuOpening) {
            return
        }

        val rawVariables = baseGameScreenViewModel.retroGameView.retroGameView?.getVariables() ?: emptyArray()
        if (rawVariables.isNotEmpty()) {
            val namespace =
                com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions.namespace(
                    system.id.dbname,
                    systemCoreConfig,
                )
            runCatching {
                com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions(applicationContext)
                    .record(namespace, systemCoreConfig, rawVariables)
            }
        }
        val coreOptions = getCoreOptions()

        val options =
            systemCoreConfig.exposedSettings
                .mapNotNull { transformExposedSetting(it, coreOptions) }

        val advancedOptions =
            systemCoreConfig.exposedAdvancedSettings
                .mapNotNull { transformExposedSetting(it, coreOptions) }

        val intent =
            Intent(this, getDialogClass()).apply {
                this.putExtra(GameMenuContract.EXTRA_CORE_OPTIONS, options.toTypedArray())
                this.putExtra(
                    GameMenuContract.EXTRA_ENGINE_REPORT_SESSION,
                    baseGameScreenViewModel.retroGameView.engineReportSession(coreOptions.map { it.variable }),
                )
                this.putExtra(GameMenuContract.EXTRA_ADVANCED_CORE_OPTIONS, advancedOptions.toTypedArray())
                this.putExtra(
                    GameMenuContract.EXTRA_CURRENT_DISK,
                    baseGameScreenViewModel.retroGameView.retroGameView?.getCurrentDisk() ?: 0,
                )
                this.putExtra(
                    GameMenuContract.EXTRA_DISKS,
                    baseGameScreenViewModel.retroGameView.retroGameView?.getAvailableDisks() ?: 0,
                )
                this.putExtra(GameMenuContract.EXTRA_GAME, game)
                this.putExtra(
                    GameMenuContract.EXTRA_CURRENT_CONTROLLER_NAME,
                    baseGameScreenViewModel.selectedWiiControllerName(),
                )
                this.putExtra(GameMenuContract.EXTRA_SYSTEM_CORE_CONFIG, systemCoreConfig)
                this.putExtra(
                    GameMenuContract.EXTRA_AUDIO_ENABLED,
                    gameplayAudio?.takeIf { it.available }?.let { !it.muted }
                        ?: baseGameScreenViewModel.retroGameView.retroGameView?.audioEnabled,
                )
                this.putExtra(GameMenuContract.EXTRA_GAMEPLAY_AUDIO, gameplayAudio?.available == true)
                this.putExtra(GameMenuContract.EXTRA_FAST_FORWARD_SUPPORTED, system.fastForwardSupport)
                this.putExtra(
                    GameMenuContract.EXTRA_FAST_FORWARD,
                    (baseGameScreenViewModel.retroGameView.retroGameView?.frameSpeed ?: 1) > 1,
                )
                this.putExtra(GameMenuContract.EXTRA_CURRENT_TILT_CONFIG, currentTiltConfiguration)
                // TODO PADS... Make sure to avoid passing this if a physical pad is connected.
                this.putExtra(GameMenuContract.EXTRA_TILT_ALL_CONFIGS, tiltConfigurations.toTypedArray())
            }
        val cartlinkPrefs = com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.load(this, game)
        if (cartlinkPrefs.assignedCompanionId == "pokedeck" &&
            cartlinkPrefs.setting("pokedeck", "saved-party") == "true" &&
            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(this).kind !=
            com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR &&
            eligible(this, game)
        ) {
            baseGameScreenViewModel.cartlinkSavedParty()?.let {
                intent.putExtra("cartlink.savedPartySnapshot", it)
            }
        }
        intent.putExtra(CONSULT, companionState.consult)
        intent.putExtra("cartlink.quick", companionState.quick)
        intent.putExtra("cartlink.pinned", companionState.reference != null)
        val wantsBattle =
            cartlinkPrefs.assignedCompanionId == "pokedeck" &&
                cartlinkPrefs.setting("pokedeck", "live-battle") == "true" &&
                eligible(this, game) &&
                com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(this).kind !=
                com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR

        fun openMenu() {
            stopCartlinkFollow()
            baseGameScreenViewModel.releaseForMenu()
            companionState.consult = false
            startActivityForResult(intent, DIALOG_REQUEST)
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
        if (!wantsBattle) {
            openMenu()
        } else {
            cartlinkMenuOpening = true
            lifecycleScope.launch {
                try {
                    baseGameScreenViewModel.cartlinkLiveBattle()?.let {
                        intent.putExtra("cartlink.liveBattleSnapshot", it)
                    }
                    if (!isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        openMenu()
                    }
                } finally {
                    cartlinkMenuOpening = false
                }
            }
        }
    }

    protected abstract fun getDialogClass(): Class<out Activity>

    private fun getCoreOptions(): List<CoreOption> {
        return baseGameScreenViewModel.retroGameView.retroGameView?.getVariables()
            ?.mapNotNull {
                val coreOptionResult =
                    runCatching {
                        CoreOption.fromLibretroDroidVariable(it)
                    }
                coreOptionResult.getOrNull()
            } ?: listOf()
    }

    private suspend fun initializeViewModelsEffectsFlow() {
        baseGameScreenViewModel.getSideEffects()
            .collect {
                when (it) {
                    is GameViewModelSideEffects.UiEffect.ShowMenu ->
                        displayOptionsDialog(
                            it.currentTiltConfiguration,
                            it.tiltConfigurations,
                        )
                    is GameViewModelSideEffects.UiEffect.ShowToast -> displayToast(it.message)
                    is GameViewModelSideEffects.UiEffect.SuccessfulFinish -> performSuccessfulActivityFinish()
                    is GameViewModelSideEffects.UiEffect.FailureFinish -> performErrorFinish(it.message)
                    is GameViewModelSideEffects.UiEffect.Capture -> gameplayCapture.capture()
                    is GameViewModelSideEffects.UiEffect.SaveQuickSave -> performSaveQuickSave()
                    is GameViewModelSideEffects.UiEffect.LoadQuickSave -> performLoadQuickSave()
                    is GameViewModelSideEffects.UiEffect.ToggleFastForward -> performToggleFastForward()
                }
            }
    }

    private fun performSaveQuickSave() {
        baseGameScreenViewModel.saveQuickSave()
    }

    private fun performLoadQuickSave() {
        baseGameScreenViewModel.loadQuickSave()
    }

    private fun performToggleFastForward() {
        baseGameScreenViewModel.toggleFastForward()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        return super.dispatchTouchEvent(event)
    }

    private val loadingEscape = com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::baseGameScreenViewModel.isInitialized && !baseGameScreenViewModel.isPreparingLaunch() &&
            !cartlinkMenuOpening && hasWindowFocus() &&
            event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT &&
            AdaptiveControllers.pad(event.deviceId)?.definition?.normalizePad == true
        ) {
            return baseGameScreenViewModel.sendKeyEvent(event.keyCode, event)
        }
        if (ControllerHardwareProfile.isGamepadBack(event)) {
            // Keep the original Android source and device identity for port routing.
            return super.dispatchKeyEvent(
                KeyEvent(
                    event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_BUTTON_SELECT,
                    event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
                ),
            )
        }
        if (::baseGameScreenViewModel.isInitialized && baseGameScreenViewModel.isPreparingLaunch() &&
            event.keyCode in
            setOf(
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE,
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B,
            )
        ) {
            if (loadingEscape.handle(event)) baseGameScreenViewModel.cancelLoading()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!::baseGameScreenViewModel.isInitialized || baseGameScreenViewModel.isPreparingLaunch()) {
            return super.onGenericMotionEvent(
                event,
            )
        }
        val handled = baseGameScreenViewModel.sendMotionEvent(event)
        if (handled) {
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (!::baseGameScreenViewModel.isInitialized || baseGameScreenViewModel.isPreparingLaunch()) {
            return super.onKeyDown(
                keyCode,
                event,
            )
        }
        val handled = baseGameScreenViewModel.sendKeyEvent(keyCode, event)
        if (handled) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (!::baseGameScreenViewModel.isInitialized || baseGameScreenViewModel.isPreparingLaunch()) {
            return super.onKeyUp(
                keyCode,
                event,
            )
        }
        val handled = baseGameScreenViewModel.sendKeyEvent(keyCode, event)
        if (handled) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun performSuccessfulActivityFinish() {
        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(applicationContext).stage(PS2LaunchJournal.Stage.CLEAN_EXIT)
        }
        val resultIntent =
            Intent().apply {
                putExtra(PLAY_GAME_RESULT_SESSION_DURATION, System.currentTimeMillis() - startGameTime)
                putExtra(PLAY_GAME_RESULT_GAME, intent.getSerializableExtra(EXTRA_GAME))
                putExtra(PLAY_GAME_RESULT_LEANBACK, intent.getBooleanExtra(EXTRA_LEANBACK, false))
            }

        setResult(RESULT_OK, resultIntent)
        finishAndExitProcess()
    }

    private fun performUnexpectedErrorFinish(exception: Throwable) {
        Timber.e(exception, "Handling java exception in BaseGameActivity")
        if (::systemCoreConfig.isInitialized && systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(applicationContext).failure(exception.javaClass.simpleName)
        }
        // A caught, real crash (unlike a slow game) is sufficient to offer the
        // old engine on the next deliberate game launch, never via a retry loop.
        if (::game.isInitialized) {
            EmulatorCompatibilityPreferences(applicationContext).recordConfirmedStartupFailure(game)
            runCatching { EngineSelectionPreferences(applicationContext).recordFailure(game, "NATIVE_STARTUP") }
        }
        val resultIntent =
            Intent().apply {
                putExtra(PLAY_GAME_RESULT_ERROR, exception.message)
            }

        GameSessionCheckpoint(applicationContext).shutdown("FAILURE_EXIT")
        setResult(RESULT_UNEXPECTED_ERROR, resultIntent)
        finishAndExitProcess()
    }

    private fun performErrorFinish(message: String) {
        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(applicationContext).failure("CONTAINED_LOAD_ERROR")
        }
        // Only a confirmed library/core-start failure triggers fallback; never infer
        // an emulator failure from a slow ROM load or an ordinary in-game freeze.
        val coreLoadMessage = getString(com.swordfish.lemuroid.ext.R.string.game_loader_error_load_core)
        if (message == coreLoadMessage) {
            EmulatorCompatibilityPreferences(applicationContext).recordConfirmedStartupFailure(game)
            runCatching { EngineSelectionPreferences(applicationContext).recordFailure(game, "NATIVE_STARTUP") }
        }
        val resultIntent =
            Intent().apply {
                putExtra(PLAY_GAME_RESULT_ERROR, message)
            }

        GameSessionCheckpoint(applicationContext).shutdown("FAILURE_EXIT")
        setResult(RESULT_ERROR, resultIntent)
        finishAndExitProcess()
    }

    private fun finishAndExitProcess() {
        EngineShutdownDeadline.arm(applicationContext)
        onFinishTriggered()
        GlobalScope.launch {
            delay(animationDuration().toLong())
            GameService.requestTermination()
        }
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    open fun onFinishTriggered() {
        finishTriggered = true
    }

    private fun stopCartlinkFollow() {
        cartlinkFollowJob?.cancel()
        cartlinkFollowJob = null
        companionState.clearFollow()
    }

    private fun startCartlinkFollow() {
        stopCartlinkFollow()
        val prefs = CartlinkPreferencesStore.load(this, game)
        val identity =
            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(this)
        val enabled =
            eligible(this, game) &&
                identity.kind != com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR &&
                prefs.assignedCompanionId == "pokedeck" &&
                prefs.setting("pokedeck", "live-battle") == "true" &&
                prefs.setting("pokedeck", "follow-encounter") == "true"
        companionState.configureFollow(enabled)
        if (!enabled || !companionState.followSampling) return
        cartlinkFollowJob =
            lifecycleScope.launch {
                while (isActive && companionState.followSampling) {
                    val current =
                        com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(
                            this@BaseGameActivity,
                        )
                    if (current.profileId != identity.profileId ||
                        current.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR
                    ) {
                        companionState.configureFollow(false)
                        break
                    }
                    if (cartlinkMenuOpening || baseGameScreenViewModel.loadingState.value) {
                        companionState.clearFollow()
                    } else {
                        val snapshot = baseGameScreenViewModel.cartlinkLiveBattle()
                        if (isActive && !cartlinkMenuOpening && !baseGameScreenViewModel.loadingState.value) {
                            companionState.updateFollow(CartlinkFollowEncounter.card(snapshot))
                        }
                    }
                    delay(CartlinkFollowEncounter.INTERVAL_MS)
                }
            }
    }

    override fun onResume() {
        super.onResume()
        gameplayAudio?.foreground()
        if (::baseGameScreenViewModel.isInitialized) {
            val active = CartlinkPreferencesStore.activeCompanion(this, game)
            startCartlinkFollow()
            baseGameScreenViewModel.retroGameView.cartlinkInput.configure(
                eligible(this, game) && (active?.id == "fightdex" || active?.id == "splitrecord") &&
                    com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(this).kind !=
                    com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR,
            )
        }
    }

    override fun onPause() {
        stopCartlinkFollow()
        gameplayAudio?.background()
        super.onPause()
    }

    override fun onStop() {
        if (::baseGameScreenViewModel.isInitialized && !finishTriggered && !isFinishing && !isChangingConfigurations) {
            baseGameScreenViewModel.requestBackgroundSave()
        }
        super.onStop()
    }

    override fun onDestroy() {
        stopCartlinkFollow()
        gameplayAudio?.close()
        if (!isChangingConfigurations) {
            GameService.requestTermination()
        }
        super.onDestroy()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == DIALOG_REQUEST) {
            val refreshedPrefs =
                com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.load(this, game)
            if (data?.hasExtra("cartlink.quick") == true) {
                val requestedQuick = data.getBooleanExtra("cartlink.quick", false)
                val updated = refreshedPrefs.copy(shortcutVisible = requestedQuick && refreshedPrefs.isActive)
                com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.save(this, game, updated)
                companionState.quick = updated.effectiveShortcutVisible
            } else {
                companionState.quick = refreshedPrefs.effectiveShortcutVisible
            }
            val assignedCompanion =
                com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore.activeCompanion(this, game)?.id
            if (assignedCompanion == null || data?.hasExtra("cartlink.clear") == true ||
                companionState.reference?.let { it.companionId != assignedCompanion } == true
            ) {
                companionState.reference = null
                companionState.clearFollow()
            }
            val refJson = data?.getStringExtra(com.swordfish.lemuroid.app.mobile.feature.main.PIN_REF_JSON)
            val parsedRef = com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference.fromJson(refJson)
            val title = data?.getStringExtra(PIN_TITLE)
            val body = data?.getStringExtra(PIN_BODY)
            if (parsedRef != null && parsedRef.companionId == assignedCompanion) {
                companionState.reference = parsedRef
            } else if (parsedRef == null && assignedCompanion == "pokedeck" && title != null && body != null) {
                companionState.reference =
                    com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference(
                        title = title,
                        body = body,
                    )
            }
            if (parsedRef != null || title != null || data?.hasExtra("cartlink.unlock") == true) {
                companionState.locked = false
                companionState.hidden = false
            }
            if (data?.getBooleanExtra(GameMenuContract.RESULT_RESET, false) == true) {
                GlobalScope.launch {
                    val resetOk = baseGameScreenViewModel.reset()
                    if (!resetOk) {
                        runOnUiThread {
                            val resultIntent =
                                Intent()
                                    .putExtra(PLAY_GAME_RESULT_GAME, game)
                                    .putExtra(
                                        PLAY_GAME_RESULT_LEANBACK,
                                        intent.getBooleanExtra(EXTRA_LEANBACK, false),
                                    )
                                    .putExtra("cartdeck.reopen", true)
                            setResult(Activity.RESULT_OK, resultIntent)
                            finish()
                        }
                    }
                }
            }
            if (data?.hasExtra(GameMenuContract.RESULT_SAVE) == true) {
                GlobalScope.launch {
                    baseGameScreenViewModel.saveSlot(data.getIntExtra(GameMenuContract.RESULT_SAVE, 0))
                }
            }
            if (data?.hasExtra(GameMenuContract.RESULT_LOAD) == true) {
                GlobalScope.launch {
                    baseGameScreenViewModel.loadSlot(data.getIntExtra(GameMenuContract.RESULT_LOAD, 0))
                }
            }
            if (data?.getBooleanExtra(GameMenuContract.RESULT_QUIT, false) == true) {
                baseGameScreenViewModel.requestFinish()
            }
            if (data?.getBooleanExtra(GameMenuContract.RESULT_RESET_CONNECTIONS, false) == true) {
                baseGameScreenViewModel.resetControllerConnections()
            }
            if (data?.hasExtra(GameMenuContract.RESULT_CHANGE_WII_CONTROLLER) == true) {
                data.getStringExtra(GameMenuContract.RESULT_CHANGE_WII_CONTROLLER)
                    ?.let(baseGameScreenViewModel::selectWiiController)
            }
            if (data?.hasExtra(GameMenuContract.RESULT_CHANGE_DISK) == true) {
                val index = data.getIntExtra(GameMenuContract.RESULT_CHANGE_DISK, 0)
                baseGameScreenViewModel.retroGameView.retroGameView?.changeDisk(index)
            }
            if (data?.hasExtra(GameMenuContract.RESULT_ENABLE_AUDIO) == true) {
                val enabled = data.getBooleanExtra(GameMenuContract.RESULT_ENABLE_AUDIO, true)
                val audio = gameplayAudio?.takeIf { it.available }
                if (audio != null) {
                    audio.setMuted(!enabled)
                } else {
                    baseGameScreenViewModel.retroGameView.retroGameView?.audioEnabled = enabled
                }
            }
            if (data?.hasExtra(GameMenuContract.RESULT_ENABLE_FAST_FORWARD) == true) {
                baseGameScreenViewModel.retroGameView.retroGameView?.apply {
                    val fastForwardEnabled =
                        data.getBooleanExtra(
                            GameMenuContract.RESULT_ENABLE_FAST_FORWARD,
                            false,
                        )
                    this.frameSpeed = if (fastForwardEnabled) 2 else 1
                }
            }
            if (data?.getBooleanExtra(GameMenuContract.RESULT_EDIT_TOUCH_CONTROLS, false) == true) {
                baseGameScreenViewModel.showEditControls(true)
            }
            if (data?.hasExtra(GameMenuContract.RESULT_CHANGE_TILT_CONFIG) == true) {
                val tiltConfig = data.serializable<TiltConfiguration>(GameMenuContract.RESULT_CHANGE_TILT_CONFIG)
                baseGameScreenViewModel.changeTiltConfiguration(tiltConfig!!)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        companionState.reference?.let { card ->
            outState.putString("cartlink.saved.ref.json", card.toJson())
            outState.putString("cartlink.saved.title", card.title)
            outState.putString("cartlink.saved.body", card.body)
        }
        outState.putBoolean("cartlink.saved.hidden", companionState.hidden)
        outState.putBoolean("cartlink.saved.fullyHidden", companionState.fullyHidden)
        outState.putBoolean("cartlink.saved.locked", companionState.locked)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val DIALOG_REQUEST = 100

        internal const val EXTRA_GAME = "GAME"
        private const val EXTRA_LOAD_SAVE = "LOAD_SAVE"
        private const val EXTRA_LEANBACK = "LEANBACK"
        private const val EXTRA_SYSTEM_CORE_CONFIG = "EXTRA_SYSTEM_CORE_CONFIG"

        const val REQUEST_PLAY_GAME = 1001
        const val PLAY_GAME_RESULT_SESSION_DURATION = "PLAY_GAME_RESULT_SESSION_DURATION"
        const val PLAY_GAME_RESULT_GAME = "PLAY_GAME_RESULT_GAME"
        const val PLAY_GAME_RESULT_LEANBACK = "PLAY_GAME_RESULT_LEANBACK"
        const val PLAY_GAME_RESULT_ERROR = "PLAY_GAME_RESULT_ERROR"

        const val RESULT_ERROR = Activity.RESULT_FIRST_USER + 2
        const val RESULT_UNEXPECTED_ERROR = Activity.RESULT_FIRST_USER + 3

        fun launchGame(
            activity: Activity,
            systemCoreConfig: SystemCoreConfig,
            game: Game,
            loadSave: Boolean,
            useLeanback: Boolean,
            recommendation: String? = null,
        ) {
            val gameActivity =
                if (useLeanback) {
                    TVGameActivity::class.java
                } else {
                    GameActivity::class.java
                }
            val gameIntent =
                Intent(activity, gameActivity).apply {
                    putExtra(EXTRA_GAME, game)
                    putExtra(EXTRA_LOAD_SAVE, loadSave)
                    putExtra(EXTRA_LEANBACK, useLeanback)
                    putExtra(EXTRA_SYSTEM_CORE_CONFIG, systemCoreConfig)
                    putExtra("cartdeck.gemOrigin", recommendation)
                }
            if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                activity.startActivityForResult(
                    Intent(activity, PS2RecoveryActivity::class.java)
                        .putExtra(PS2RecoveryActivity.EXTRA_TARGET, gameIntent),
                    REQUEST_PLAY_GAME,
                )
            } else {
                GameSessionCheckpoint.launch(activity, gameIntent, game, systemCoreConfig.coreID.coreName)
            }
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }
}
