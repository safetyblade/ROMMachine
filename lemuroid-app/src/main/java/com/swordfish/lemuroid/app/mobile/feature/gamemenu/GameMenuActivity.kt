@file:Suppress("UNUSED", "INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.swordfish.lemuroid.app.mobile.feature.gamemenu
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.coreoptions.GameMenuControllerOptions
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.coreoptions.GameMenuCoreOptionsScreen
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.coreoptions.GameMenuCoreOptionsViewModel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.states.GameMenuStatesScreen
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.states.GameMenuStatesViewModel
import com.swordfish.lemuroid.app.shared.GameMenuContract
import com.swordfish.lemuroid.app.shared.coreoptions.LemuroidCoreOption
import com.swordfish.lemuroid.app.shared.game.LibretroReportSession
import com.swordfish.lemuroid.app.shared.input.ControllerCaptureWindow
import com.swordfish.lemuroid.app.shared.input.ControllerChordGate
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerHatEdges
import com.swordfish.lemuroid.app.shared.input.ControllerInputProbe
import com.swordfish.lemuroid.app.shared.input.ControllerMappingDraft
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.ControllerPressAssignment
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.app.shared.settings.GameShortcutType
import com.swordfish.lemuroid.common.kotlin.serializable
import com.swordfish.lemuroid.lib.android.RetrogradeComponentActivity
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import kotlinx.coroutines.launch
import java.security.InvalidParameterException
import javax.inject.Inject

class GameMenuActivity : RetrogradeComponentActivity(), ControllerCaptureWindow {
    @Inject
    lateinit var inputDeviceManager: InputDeviceManager

    /** Capture only while the user explicitly chooses Map; never steal normal gamepad menus. */
    private var pendingBinding by mutableStateOf<Pair<Int, Int>?>(null)
    private var lastPhysicalKey by mutableStateOf<Int?>(null)
    private var mappingRevision by mutableStateOf(0)
    private var mappingDraft by mutableStateOf<ControllerMappingDraft?>(null)
    private var mappingDevice: InputDevice? = null
    private val captureEdge = ControllerMenuEdge()
    private val pressAssignment = ControllerPressAssignment()
    private val probe = ControllerInputProbe()
    private val hatEdges = ControllerHatEdges()
    private var probeRevision by mutableStateOf(0)
    private var mappingMessage by mutableStateOf<String?>(null)
    private var mappingCartridge: String? = null
    private var perCartridge by mutableStateOf(true)
    private var mappingGeneration by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        mappingGeneration++
    }

    private fun cancelCapture() {
        pressAssignment.clear()
        pendingBinding = null
        captureEdge.clear()
        probe.clear()
        probeRevision++
    }

    private fun selectMappingDevice(device: InputDevice?) {
        cancelCapture()
        mappingDraft?.cancel()
        mappingDraft = null
        mappingDevice = device
        hatEdges.clear()
        mappingMessage = null
        if (device != null) {
            lifecycleScope.launch {
                val initial =
                    inputDeviceManager.getCurrentBindings(
                        device,
                        if (perCartridge) mappingCartridge else null,
                    )
                if (mappingDevice?.id == device.id) {
                    mappingDraft =
                        ControllerMappingDraft(
                            initial.mapKeys { it.key.keyCode }.mapValues { it.value.keyCode },
                        )
                }
            }
        }
    }

    private val closeChord = ControllerChordGate(invokeOnRelease = true)
    private var menuBindings = emptyMap<Int, Set<Int>>()
    private val navigation = mutableMapOf<Int, ControllerHatEdges>()

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.deviceId == mappingDevice?.id) {
            probe.motion(event, inputDeviceManager.calibration(event.device))
            event.device?.motionRanges?.forEach { probe.axis(it.axis, event.getAxisValue(it.axis)) }
            hatEdges.update(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
                .forEach { (code, down) ->
                    probe.key(code, down)
                    if (pressAssignment.waiting) pressAssignment.captureHat(event.deviceId, code, down)
                    val capture = pendingBinding
                    if (capture?.first == event.deviceId && captureEdge.handle(event.deviceId, code, down)) {
                        mappingDraft?.assign(code, capture.second)
                        pendingBinding = null
                        mappingRevision++
                    }
                }
            probeRevision++
        }
        if (pressAssignment.waiting || pendingBinding != null) return true
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            navigation.getOrPut(event.deviceId) { ControllerHatEdges() }.navigation(
                event.getAxisValue(MotionEvent.AXIS_HAT_X),
                event.getAxisValue(MotionEvent.AXIS_HAT_Y),
                event.getAxisValue(MotionEvent.AXIS_X),
                event.getAxisValue(MotionEvent.AXIS_Y),
            ).forEach { (code, down) ->
                super.dispatchKeyEvent(
                    KeyEvent(
                        event.downTime, event.eventTime,
                        if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                        code, 0, 0, event.deviceId, 0, 0, InputDevice.SOURCE_DPAD,
                    ),
                )
            }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private val menuEdge = ControllerMenuEdge()

    override fun onPause() {
        closeChord.clear()
        navigation.clear()
        menuEdge.clear()
        cancelCapture()
        mappingDraft?.cancel()
        mappingDraft = null
        mappingDevice = null
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (menuEdge.handle(event)) {
                cancelCapture()
                finish()
            }
            return true
        }
        val mappingGamepadBack =
            event.deviceId == mappingDevice?.id && ControllerHardwareProfile.isGamepadBack(event)
        val normalizedKey = ControllerHardwareProfile.normalizeBindableKey(event)
        if (event.deviceId == mappingDevice?.id &&
            event.device?.let(ControllerHardwareProfile::isGameplayPad) == true
        ) {
            if (event.isCanceled) {
                cancelCapture()
                return true
            }
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                lastPhysicalKey = normalizedKey
                probe.key(normalizedKey, event.action == KeyEvent.ACTION_DOWN)
                probeRevision++
            }
        }
        if (pressAssignment.active && event.keyCode == KeyEvent.KEYCODE_BACK && !mappingGamepadBack) {
            if (menuEdge.handle(event)) cancelCapture()
            return true
        }
        if (pressAssignment.capture(event)) return true
        val capture = pendingBinding
        if (capture != null) {
            val captureGamepadBack =
                event.deviceId == capture.first && ControllerHardwareProfile.isGamepadBack(event)
            if (event.keyCode == KeyEvent.KEYCODE_BACK && !captureGamepadBack) {
                if (menuEdge.handle(event)) cancelCapture()
                return true
            }
            if (event.deviceId == capture.first && captureEdge.handle(event) &&
                InputDeviceManager.OUTPUT_KEYS.any { it.keyCode == normalizedKey } &&
                normalizedKey != KeyEvent.KEYCODE_UNKNOWN
            ) {
                pendingBinding = null
                mappingDraft?.assign(normalizedKey, capture.second)
                mappingRevision++
            }
            return true
        }
        if (mappingGamepadBack) return true
        // A separate menu Activity never saw the opening presses. Swallow their orphan
        // releases, then accept the next complete shortcut from that device on release.
        val keys = menuBindings[event.deviceId]
        if (keys != null && event.keyCode in keys) {
            if (event.repeatCount != 0) return true
            val edge =
                closeChord.route(
                    event.deviceId,
                    event.keyCode,
                    event.action == KeyEvent.ACTION_DOWN,
                    keys,
                    event.isCanceled,
                )
            if (edge.invoke) onResult {}
            edge.replay.forEach {
                super.dispatchKeyEvent(
                    KeyEvent.changeAction(event, if (it.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP),
                )
            }
            if (edge.consumed) return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Inject
    lateinit var statesManager: StatesManager

    @Inject
    lateinit var statesPreviewManager: StatesPreviewManager

    data class GameMenuRequest(
        val coreOptions: List<LemuroidCoreOption>,
        val advancedCoreOptions: List<LemuroidCoreOption>,
        val game: Game,
        val coreConfig: SystemCoreConfig,
        val currentControllerName: String?,
        val audioEnabled: Boolean,
        val fastForwardSupported: Boolean,
        val fastForwardEnabled: Boolean,
        val numDisks: Int,
        val currentDisk: Int,
        val currentTiltConfiguration: TiltConfiguration,
        val allTiltConfigurations: List<TiltConfiguration>,
        val engineReportSession: LibretroReportSession? = null,
        val gameplayAudio: Boolean = false,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeControllerMenuEdges(this, menuEdge, captureEdge)
        lifecycleScope.launch {
            inputDeviceManager.getGameShortcutsObservable().collect { devices ->
                val bindings =
                    devices.entries.associate { (device, shortcuts) ->
                        device.id to shortcuts.firstOrNull { it.type == GameShortcutType.MENU }?.keys.orEmpty()
                    }
                if (bindings != menuBindings) closeChord.clear()
                menuBindings = bindings
                navigation.keys.retainAll(bindings.keys)
            }
        }

        enableEdgeToEdge(
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val extras = intent.extras

        val gameMenuRequest =
            GameMenuRequest(
                coreOptions =
                    intent.serializable<Array<LemuroidCoreOption>>(GameMenuContract.EXTRA_CORE_OPTIONS)
                        ?.toList()
                        ?: throw InvalidParameterException("Missing EXTRA_CORE_OPTIONS"),
                advancedCoreOptions =
                    intent.serializable<Array<LemuroidCoreOption>>(GameMenuContract.EXTRA_ADVANCED_CORE_OPTIONS)
                        ?.toList()
                        ?: throw InvalidParameterException("Missing EXTRA_ADVANCED_CORE_OPTIONS"),
                game =
                    intent.serializable<Game>(GameMenuContract.EXTRA_GAME)
                        ?: throw InvalidParameterException("Missing EXTRA_GAME"),
                coreConfig =
                    intent.serializable<SystemCoreConfig>(GameMenuContract.EXTRA_SYSTEM_CORE_CONFIG)
                        ?: throw InvalidParameterException("Missing EXTRA_SYSTEM_CORE_CONFIG"),
                currentControllerName =
                    extras?.getString(GameMenuContract.EXTRA_CURRENT_CONTROLLER_NAME),
                gameplayAudio = intent.getBooleanExtra(GameMenuContract.EXTRA_GAMEPLAY_AUDIO, false),
                audioEnabled =
                    extras?.getBoolean(GameMenuContract.EXTRA_AUDIO_ENABLED, false) ?: false,
                fastForwardSupported =
                    extras?.getBoolean(GameMenuContract.EXTRA_FAST_FORWARD_SUPPORTED, false) ?: false,
                fastForwardEnabled =
                    extras?.getBoolean(GameMenuContract.EXTRA_FAST_FORWARD, false) ?: false,
                numDisks =
                    extras?.getInt(GameMenuContract.EXTRA_DISKS, 0) ?: 0,
                currentDisk =
                    extras?.getInt(GameMenuContract.EXTRA_CURRENT_DISK, 0) ?: 0,
                currentTiltConfiguration =
                    intent.serializable<TiltConfiguration>(GameMenuContract.EXTRA_CURRENT_TILT_CONFIG)
                        ?: TiltConfiguration.Disabled,
                allTiltConfigurations =
                    intent.serializable<Array<TiltConfiguration>>(GameMenuContract.EXTRA_TILT_ALL_CONFIGS)
                        ?.toList()
                        ?: emptyList(),
                engineReportSession =
                    intent.serializable<LibretroReportSession>(GameMenuContract.EXTRA_ENGINE_REPORT_SESSION),
            )

        mappingCartridge = gameMenuRequest.game.cartridgeId
        setContent {
            GameMenuScreen(gameMenuRequest)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun GameMenuScreen(gameMenuRequest: GameMenuRequest) {
        GameMenuTheme {
            val hostCapabilities =
                GameplayMenuHostProfiles.capabilities(
                    GameplayMenuHostKind.LIBRETRO,
                    gameMenuRequest.coreConfig.statesSupported,
                )
            val navController = rememberNavController()
            val entry = navController.currentBackStackEntryAsState().value
            val route = entry?.destination?.route?.let { GameMenuRoute.findByRoute(it) } ?: GameMenuRoute.HOME
            val page =
                when (route) {
                    // The active engine has not acknowledged a pause here. Do not claim one.
                    GameMenuRoute.HOME -> "Game menu"
                    GameMenuRoute.CONTROLS -> "Controls"
                    GameMenuRoute.DISPLAY -> "Display"
                    GameMenuRoute.GRAPHICS -> "Graphics"
                    GameMenuRoute.APPEARANCE -> "Appearance"
                    GameMenuRoute.AUDIO -> "Audio"
                    GameMenuRoute.STATES -> "Save & Load"
                    GameMenuRoute.OPTIONS -> "Game Settings"
                    GameMenuRoute.ADVANCED -> "Advanced"
                    GameMenuRoute.DIAGNOSTICS -> "Diagnostics"
                    GameMenuRoute.ENGINE_REPORT -> "Engine Report"
                    GameMenuRoute.GRIPARC -> "GripArc"
                    GameMenuRoute.PIVOTARC -> "PivotArc"
                    else -> stringResource(route.titleId)
                }
            val consultFullScreen =
                androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(false)
                }
            GameMenuPanel(
                gameMenuRequest.game.displayName(),
                com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(gameMenuRequest.game.systemId),
                page,
                route.canGoBack(),
                onBack = { if (!navController.popBackStack()) onResult { } },
                onResume = { onResult { } },
                statusMessage = null,
                fullScreen = consultFullScreen.value,
            ) {
                NavHost(
                    modifier =
                        Modifier
                            .fillMaxSize(),
                    navController = navController,
                    startDestination = GameMenuRoute.HOME.route,
                    enterTransition = { fadeIn() },
                    exitTransition = { fadeOut() },
                ) {
                    composable(GameMenuRoute.HOME) {
                        GameMenuHomeScreen(
                            navController = navController,
                            gameMenuRequest = gameMenuRequest,
                            onResult = ::onResult,
                            onConsultChanged = { active -> if (!active) consultFullScreen.value = false },
                            companionFullScreen = consultFullScreen.value,
                            onCompanionFullScreenChanged = { consultFullScreen.value = it },
                        )
                    }
                    for ((destination, label) in listOf(
                        GameMenuRoute.DISPLAY to "Display",
                        GameMenuRoute.GRAPHICS to "Graphics",
                        GameMenuRoute.APPEARANCE to "Appearance",
                    )) {
                        composable(destination) {
                            DisplaySettingsScreen(
                                gameMenuRequest.game,
                                libretroHost = true,
                                coreConfig = gameMenuRequest.coreConfig,
                                initialSection = label,
                            )
                        }
                    }
                    if (gameMenuRequest.gameplayAudio) {
                        composable(GameMenuRoute.AUDIO) { LibretroGameplayAudioSettings(gameMenuRequest.game) }
                    }
                    composable(GameMenuRoute.STATES) { GameMenuStatesHome(navController, gameMenuRequest) }
                    composable(GameMenuRoute.ADVANCED) {
                        GameMenuAdvancedScreen(gameMenuRequest, ::onResult) {
                            navController.navigateToRoute(GameMenuRoute.DIAGNOSTICS)
                        }
                    }
                    composable(GameMenuRoute.DIAGNOSTICS) {
                        androidx.compose.foundation.layout.Column(
                            Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp),
                        ) {
                            GameMenuLink("Engine Report") {
                                navController.navigateToRoute(GameMenuRoute.ENGINE_REPORT)
                            }
                            androidx.compose.material3.Text("Detailed engine settings")
                            androidx.compose.material3.Text("Pause acknowledgement is provided by the active engine.")
                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.coreoptions
                                .GameMenuTechnicalOptions(gameMenuRequest)
                        }
                    }
                    composable(GameMenuRoute.ENGINE_REPORT) {
                        LibretroEngineReportScreen(gameMenuRequest)
                    }
                    composable(GameMenuRoute.PIVOTARC) {
                        com.swordfish.lemuroid.app.mobile.feature.settings.layout.PivotArcSettingsScreen()
                    }
                    composable(GameMenuRoute.SAVE) {
                        val isolated =
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.isolatedRuntimeOrNull(
                                applicationContext,
                                gameMenuRequest.game,
                                gameMenuRequest.coreConfig,
                            )
                        GameMenuStatesScreen(
                            viewModel(
                                factory =
                                    GameMenuStatesViewModel.Factory(
                                        application,
                                        gameMenuRequest,
                                        isolated?.states ?: statesManager,
                                        false,
                                        isolated?.previews ?: statesPreviewManager,
                                    ),
                            ),
                            onStateClicked = {
                                onResult { putExtra(GameMenuContract.RESULT_SAVE, it) }
                            },
                        )
                    }
                    composable(GameMenuRoute.LOAD) {
                        val isolated =
                            com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.isolatedRuntimeOrNull(
                                applicationContext,
                                gameMenuRequest.game,
                                gameMenuRequest.coreConfig,
                            )
                        GameMenuStatesScreen(
                            viewModel(
                                factory =
                                    GameMenuStatesViewModel.Factory(
                                        application,
                                        gameMenuRequest,
                                        isolated?.states ?: statesManager,
                                        true,
                                        isolated?.previews ?: statesPreviewManager,
                                    ),
                            ),
                            onStateClicked = {
                                onResult { putExtra(GameMenuContract.RESULT_LOAD, it) }
                            },
                        )
                    }
                    composable(GameMenuRoute.CONTROLS) {
                        GameMenuControlsScreen(
                            navController = navController,
                            gameMenuRequest = gameMenuRequest,
                            onResult = ::onResult,
                            controllerOptions = {
                                GameMenuControllerOptions(
                                    viewModel(factory = GameMenuCoreOptionsViewModel.Factory(inputDeviceManager)),
                                    gameMenuRequest,
                                )
                            },
                            physicalControllerOptions = {
                                GameMenuLink("Open full-screen controller mapping") {
                                    startActivity(
                                        Intent(this@GameMenuActivity, ControllerSettingsActivity::class.java)
                                            .putExtra("cartdeck.game", gameMenuRequest.game)
                                            .putExtra("cartdeck.mapping_only", true),
                                    )
                                }
                            },
                        )
                    }
                    composable(GameMenuRoute.GRIPARC) {
                        GripArcEditorScreen(gameMenuRequest.game)
                    }
                    composable(GameMenuRoute.OPTIONS) {
                        GameMenuCoreOptionsScreen(gameMenuRequest)
                    }
                }
            }
        }
    }

    private fun onResult(block: Intent.() -> Unit) {
        val resultIntent = Intent()
        resultIntent.block()
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    @dagger.Module
    abstract class Module
}
