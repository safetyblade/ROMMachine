package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES20
import android.view.MotionEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemPlayInterval
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.app.shared.game.CoreOptionRefresh
import com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.DolphinPresentation
import com.swordfish.lemuroid.app.shared.game.DolphinWidePatch
import com.swordfish.lemuroid.app.shared.game.DualGlass
import com.swordfish.lemuroid.app.shared.game.DualScreen
import com.swordfish.lemuroid.app.shared.game.FrameProgressMonitor
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.LibretroEngineReport
import com.swordfish.lemuroid.app.shared.game.LibretroReportSession
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.PS2LaunchJournal
import com.swordfish.lemuroid.app.shared.game.PspSaveTrace
import com.swordfish.lemuroid.app.shared.game.ShaderChooser
import com.swordfish.lemuroid.app.shared.game.TrilogyShaders
import com.swordfish.lemuroid.app.shared.game.cheats.PspCheats
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.rumble.RumbleManager
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.app.utils.android.getGLSLVersion
import com.swordfish.lemuroid.common.coroutines.MutableStateProperty
import com.swordfish.lemuroid.common.coroutines.launchOnState
import com.swordfish.lemuroid.common.view.disableTouchEvents
import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.core.NativeCoreProvisioner
import com.swordfish.lemuroid.lib.game.GameLoader
import com.swordfish.lemuroid.lib.game.GameLoaderError
import com.swordfish.lemuroid.lib.game.GameLoaderException
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.RomFiles
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.ViewportAlignment
import com.swordfish.libretrodroid.VirtualFile
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private const val WII_POINTER_KEY = "dolphin_ir_mode"
private const val PCE_PAD_KEY = "pce_fast_default_joypad_type_p1"

@OptIn(FlowPreview::class)
class GameViewModelRetroGameView(
    private val appContext: Context,
    private val system: GameSystem,
    private val systemCoreConfig: SystemCoreConfig,
    private val settingsManager: SettingsManager,
    private val coreVariablesManager: CoreVariablesManager,
    private val sideEffects: GameViewModelSideEffects,
    private val rumbleManager: RumbleManager,
    private val controllerConfigsManager: ControllerConfigsManager,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {
    sealed interface GameState {
        data object Uninitialized : GameState

        data class Loading(val message: String) : GameState

        data class Loaded(
            val gameData: GameLoader.GameData,
            val retroViewData: GLRetroViewData,
            val wideCode: String? = null,
        ) : GameState

        data object Ready : GameState
    }

    private var pspOptions = emptyList<CoreVariable>()
    private var launchedGame: Game? = null
    private var reportSession: LibretroReportSession? = null

    @Volatile
    private var reportGraphics: String? = null

    @Volatile
    private var reportCoreFrameObserved = false

    @Volatile
    private var isViewResumed = false

    @Volatile
    private var timingCount = 0

    @Volatile
    private var timingFirst = 0L

    @Volatile
    private var timingLast = 0L

    @Volatile
    private var timingLongestGap = 0L

    @Volatile
    private var resetTiming = true
    private var launchStarted = 0L
    private var attachedMs: Long? = null
    private var coreFrameMs: Long? = null
    private var portChanges = 0
    private var padCount = 0
    private var firstKeyDispatchMs: Long? = null

    // Android event to host submission only. No guest or display latency is inferred.
    fun recordKeyDispatch(eventTime: Long) {
        if (firstKeyDispatchMs != null || eventTime <= 0) return
        firstKeyDispatchMs = (android.os.SystemClock.uptimeMillis() - eventTime).takeIf { it >= 0 }
    }

    private var bootLayout: String? = null

    @Volatile private var resumeRoute = "unknown"

    @Volatile private var flycastMount: String? = null

    fun recordResume(route: String) {
        resumeRoute = route
    }

    @Volatile var controllerBindings = "pending"
    var controllerDevices = "none"

    fun recordPortChange(
        count: Int,
        change: Boolean,
    ) {
        firstKeyDispatchMs = null
        padCount = count
        if (change) portChanges++
    }

    private var directionEvents = 0
    private var directionNeutral = 0
    private var lastDirection = "none"

    internal fun recordDirection(
        port: Int,
        stick: Boolean,
        x: Float,
        y: Float,
    ) {
        directionEvents++
        if (x == 0f && y == 0f) directionNeutral++
        lastDirection = "P${port + 1} ${if (stick) "main-stick" else "dpad"}"
    }

    private fun launchEvidence(): String {
        val view = retroGameView
        val glass = dualGlass.value
        val viewport = glass?.let { "${it.width.toInt()}x${it.height.toInt()} landscape=${it.landscape}" }
        val opening =
            view?.takeIf { it.width > 0 && it.height > 0 }?.let {
                val r = it.viewport
                val left = (r.left * it.width).roundToInt()
                val top = (r.top * it.height).roundToInt()
                "${(r.width() * it.width).roundToInt()}x${(r.height() * it.height).roundToInt()}@$left,$top"
            }
        return "mode=$resumeRoute attachedMs=${attachedMs ?: "unknown"} coreFrameMs=${coreFrameMs ?: "unknown"} " +
            "view=${view?.width}x${view?.height} pads=$padCount portChanges=$portChanges " +
            "keySubmitMs=${firstKeyDispatchMs ?: "unknown"} layout=${bootLayout ?: "default"} " +
            "viewport=${viewport ?: "unknown"} aperture_px=${opening ?: "unknown"}" +
            flycastMount?.let { " $it" }.orEmpty()
    }

    @Volatile private var matchedCode: String? = null

    @Volatile private var patchRequested = false

    @Volatile private var submitted = false

    @Volatile private var bootScale = "default"

    internal fun submitProjection(view: GLRetroView) {
        val code = matchedCode ?: return
        view.queueEvent {
            if (matchedCode == code) {
                view.setCheat(0, true, code, false)
                submitted = true
            }
        }
    }

    @Volatile private var patchIdentity = "unchecked"

    @Volatile private var preferenceEvidence = ""

    private fun updateEvidence(
        snapshot: DisplaySettingsStore.Snapshot,
        namespace: String,
    ) {
        if (systemCoreConfig.coreID != CoreID.DOLPHIN_MODERN) return

        fun source(key: String): String {
            val id = "$namespace:$key"
            return when (id) {
                in snapshot.own.engineOptions -> "game"
                in snapshot.effective.engineOptions -> "inherited"
                else -> "default"
            }
        }
        val requested = snapshot.effective.engineOptions["$namespace:${DolphinPresentation.SCALE}"]
        val pending = requested != null && requested != bootScale
        val change = (snapshot.own.engineOptions[DolphinPresentation.PATCH] == "on") != patchRequested
        preferenceEvidence =
            "scale_request=${requested ?: "default"} scale_source=${source(DolphinPresentation.SCALE)} " +
            "aspect_source=${source(DolphinPresentation.ASPECT)} hack_source=${source(DolphinPresentation.HACK)} " +
            "reopen_scale=$pending reopen_patch=$change"
    }

    private fun displayReport(): String? {
        if (systemCoreConfig.coreID != CoreID.DOLPHIN_MODERN) return null
        val bounds = retroGameView?.viewport
        val aperture = bounds?.let { "${it.width()}x${it.height()}" } ?: "unknown"
        return "boot_scale=$bootScale aperture_fraction=$aperture $preferenceEvidence"
    }

    private fun patchReport(): String? {
        if (systemCoreConfig.coreID != CoreID.DOLPHIN_MODERN) return null
        val match =
            if (!patchRequested) {
                "unchecked"
            } else if (matchedCode == null) {
                "none"
            } else {
                "verified_group"
            }
        val frame = if (matchedCode != null) "16:9_hack_off" else "preferences"
        return "disc=$patchIdentity launch_request=$patchRequested match=$match submitted=$submitted " +
            "frame_policy=$frame visual=unknown"
    }

    // A quick state can contain guest RAM written by a previous code. Never delete
    // the snapshot. Reboot if its recorded projection differs from this launch.
    private var receiptKey: String? = null

    internal fun recordProjection() {
        val key = receiptKey ?: return
        appContext.getSharedPreferences("dolphin-projection", 0).edit()
            .putBoolean(key, matchedCode != null)
            .putString("$key.disc", patchIdentity.takeIf { matchedCode != null }).apply()
    }

    private val observesPerformance =
        systemCoreConfig.coreID in
            setOf(CoreID.DOLPHIN_MODERN, CoreID.PLAY_MODERN, CoreID.PPSSPP_MODERN)
    private val perfProbe = com.swordfish.lemuroid.app.shared.game.GameplayPerformanceProbe()

    /** Snapshot only on menu invocation. Counters describe host delivery, not guest speed or display presentation. */
    fun engineReportSession(options: List<CoreVariable>): LibretroReportSession? =
        reportSession?.copy(
            coreFrameObserved = reportCoreFrameObserved,
            graphics = reportGraphics,
            launchEvidence = launchEvidence(),
            displayEvidence = displayReport(),
            geometryEvidence =
                if (systemCoreConfig.coreID == CoreID.DOLPHIN_MODERN) DolphinPresentation.hostReport() else null,
            patchEvidence = patchReport(),
            controllerEvidence = "$controllerDevices $controllerBindings",
            directionEvidence =
                if (directionEvents == 0 &&
                    com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.owner?.definition?.normalizePad != true
                ) {
                    null
                } else {
                    "submitted=$directionEvents neutral=$directionNeutral last=$lastDirection"
                },
            reportedOptions = LibretroEngineReport.safeOptions(options.map { it.key to it.value }),
            coreVideoTiming =
                if (timingCount > 1) {
                    "Core video events: $timingCount over ${timingLast - timingFirst} ms, " +
                        "longest gap $timingLongestGap ms (host events, not guest speed)"
                } else {
                    null
                },
            audioPerformance = if (observesPerformance) audioPerformanceSnapshot() else null,
        )

    private fun audioPerformanceSnapshot(): String? {
        val view = retroGameView ?: return null
        val method = audioCountersMethod(view.javaClass) ?: return null
        // An older isolated host may not expose the new diagnostics interface.
        val counters =
            runCatching { method.invoke(view) as? LongArray }
                .getOrNull() ?: return null
        if (counters.size != 4 || counters.any { it < 0L } || counters[3] == 0L) return null
        return "offered=${counters[0]}, accepted=${counters[1]}, FIFO missing stereo frames=${counters[2]}, " +
            "callbacks=${counters[3]} (session totals; device xruns unavailable)"
    }

    private var wiiTouchContact: ((Boolean) -> Unit)? = null
    private var wiiTouchId: Int? = null

    internal fun configureWiiTouchPointer(contact: ((Boolean) -> Unit)?) {
        if (wiiTouchId != null) {
            retroGameView?.let { view ->
                val up = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 0f, 0f, 0)
                try {
                    view.onTouchEvent(up)
                } finally {
                    up.recycle()
                }
            }
            wiiTouchContact?.invoke(false)
            wiiTouchId = null
        }
        wiiTouchContact = contact
    }

    /** Forward only the actual captured IR contact, including its own UP event. */
    private fun dispatchWiiPointer(
        view: GLRetroView,
        event: MotionEvent,
        index: Int,
        action: Int,
    ) {
        val properties = MotionEvent.PointerProperties().also { event.getPointerProperties(index, it) }
        val coordinates = MotionEvent.PointerCoords().also { event.getPointerCoords(index, it) }
        val single =
            MotionEvent.obtain(
                event.downTime,
                event.eventTime,
                action,
                1,
                arrayOf(properties),
                arrayOf(coordinates),
                event.metaState,
                event.buttonState,
                event.xPrecision,
                event.yPrecision,
                event.deviceId,
                event.edgeFlags,
                event.source,
                event.flags,
            )
        try {
            view.onTouchEvent(single)
        } finally {
            single.recycle()
        }
    }

    private fun routeWiiTouch(
        view: GLRetroView,
        event: MotionEvent,
    ): Boolean {
        val contact = wiiTouchContact ?: return false
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (wiiTouchId != null) return true
            val index = event.actionIndex
            val area = view.viewport
            if (view.width <= 0 || view.height <= 0 ||
                !area.contains(event.getX(index) / view.width, event.getY(index) / view.height)
            ) {
                return true
            }
            wiiTouchId = event.getPointerId(index)
            dispatchWiiPointer(view, event, index, MotionEvent.ACTION_DOWN)
            contact(true)
            return true
        }
        val id = wiiTouchId ?: return true
        val index = event.findPointerIndex(id)
        if (action == MotionEvent.ACTION_CANCEL || index < 0) {
            configureWiiTouchPointer(contact)
        } else if (
            action in setOf(MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP) &&
            event.getPointerId(event.actionIndex) == id
        ) {
            dispatchWiiPointer(view, event, index, MotionEvent.ACTION_UP)
            wiiTouchId = null
            contact(false)
        } else if (action == MotionEvent.ACTION_MOVE) {
            val area = view.viewport
            if (view.width <= 0 || view.height <= 0 ||
                !area.contains(event.getX(index) / view.width, event.getY(index) / view.height)
            ) {
                configureWiiTouchPointer(contact)
            } else {
                dispatchWiiPointer(view, event, index, MotionEvent.ACTION_MOVE)
            }
        }
        return true
    }

    internal val dualGlass = MutableStateFlow<DualGlass?>(null)

    private val wiiPointerMode = MutableStateFlow("2")
    val activeWiiPointerMode: StateFlow<String> = wiiPointerMode

    private val gameState: MutableStateFlow<GameState> = MutableStateFlow(GameState.Uninitialized)

    private val reactiveLightingSession = CartdeckReactiveLightingSession(scope)
    val reactiveLightingStrength: StateFlow<Float> = reactiveLightingSession.strength

    private val controllerLightingSession = CartdeckReactiveLightingSession(scope)
    val controllerActivityStrength: StateFlow<Float> = controllerLightingSession.strength
    internal val cartlinkInput = com.swordfish.lemuroid.app.mobile.feature.main.CartlinkRuntimeInput()
    private val mappedButtonActivity =
        CartdeckMappedInputActivityGate { controllerLightingSession.onControllerActivity() }

    fun setReactiveLightingSources(
        coreFeedback: Boolean,
        controllerActivity: Boolean,
    ) {
        reactiveLightingSession.configure(coreFeedback)
        controllerLightingSession.configure(controllerActivity)
        mappedButtonActivity.configure(controllerActivity)
    }

    /**
     * Cosmetic observation ONLY after a mapped game button has been
     * forwarded. Never alters the existing key-action result or port.
     */
    fun onAcceptedMappedButton(
        source: String,
        mappedKey: Int,
        action: Int,
        eventTimeMs: Long? = null,
        port: Int = 0,
    ) {
        if (eventTimeMs != null) {
            perfProbe.recordInputDispatchLatency(android.os.SystemClock.uptimeMillis() - eventTimeMs)
        }
        mappedButtonActivity.observe(source, mappedKey, action)
        cartlinkInput.button(port, mappedKey, action)
    }

    private val mountedAxis = MountedAxis()

    internal fun mountedMotion(point: androidx.compose.ui.geometry.Offset?) {
        val motion = mountedAxis.touch(point)
        submitMotion(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, motion.x, motion.y, 0)
    }

    fun forwardObservedMotion(
        source: Int,
        x: Float,
        y: Float,
        port: Int = 0,
    ) {
        if (port == 0 && source == GLRetroView.MOTION_SOURCE_ANALOG_LEFT && !mountedAxis.accept(x, y)) return
        submitMotion(source, x, y, port)
    }

    private fun submitMotion(
        source: Int,
        x: Float,
        y: Float,
        port: Int,
    ) {
        retroGameView?.let { view ->
            view.sendMotionEvent(source, x, y, port)
            cartlinkInput.motion(port, source, x, y)
        }
    }

    private val retroGameViewFlow = MutableStateFlow<GLRetroView?>(null)
    var retroGameView: GLRetroView? by MutableStateProperty(retroGameViewFlow)

    fun getGameState(): Flow<GameState> {
        return gameState.debounce { state ->
            when (state) {
                is GameState.Loading -> 120L
                else -> 0L
            }
        }
    }

    fun isPreparing(): Boolean = gameState.value is GameState.Uninitialized || gameState.value is GameState.Loading

    suspend fun initialize(
        applicationContext: Context,
        game: Game,
        systemCoreConfig: SystemCoreConfig,
        gameLoader: GameLoader,
        requestLoadSave: Boolean,
        profileRuntime: com.swordfish.lemuroid.lib.saves.ProfileRuntimeSaves? = null,
    ) {
        val currentState = gameState.value
        if (currentState != GameState.Uninitialized) return
        launchedGame = game

        launchStarted = android.os.SystemClock.elapsedRealtime()
        val autoSaveEnabled = settingsManager.autoSave()
        val launchDisplay =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DisplaySettingsStore(
                    applicationContext,
                ).readSafely(
                    game.cartridgeId.takeIf {
                        it.isNotBlank()
                    },
                )
            }
        val display = launchDisplay.effective
        val alignment = display.alignment ?: settingsManager.viewportAlignment()
        val lowLatencyAudio = settingsManager.lowLatencyAudio()
        val enableRumble = settingsManager.enableRumble()
        val directLoad = settingsManager.allowDirectGameLoad()

        val hasMicrophonePermission =
            ContextCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED

        val enableMicrophone = systemCoreConfig.supportsMicrophone && hasMicrophonePermission

        val loadingStatesFlow =
            flow {
                // Fail closed if a background cleanup acquired the launch lock first.
                GameProcessLock.acquireExclusive(applicationContext)
                emitAll(
                    gameLoader.load(
                        applicationContext,
                        game,
                        requestLoadSave && autoSaveEnabled,
                        systemCoreConfig,
                        directLoad,
                        profileRuntime = profileRuntime,
                        explicitRestart = !requestLoadSave,
                    ),
                )
            }

        loadingStatesFlow
            .onEach { state ->
                val observedStage =
                    when (state) {
                        is GameLoader.LoadingState.LoadingCore -> "CORE_PROVISION"
                        is GameLoader.LoadingState.LoadingGame -> "ROM_STAGE"
                        is GameLoader.LoadingState.Ready -> "HOST_INIT"
                    }
                GameSessionCheckpoint(applicationContext).observe(observedStage)
                if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                    val stage =
                        when (state) {
                            is GameLoader.LoadingState.LoadingCore -> PS2LaunchJournal.Stage.CORE_PROVISION
                            is GameLoader.LoadingState.LoadingGame -> PS2LaunchJournal.Stage.ROM_STAGE
                            is GameLoader.LoadingState.Ready -> PS2LaunchJournal.Stage.HOST_INIT
                        }
                    PS2LaunchJournal(applicationContext).stage(stage)
                }
            }
            .flowOn(Dispatchers.IO)
            .catch {
                val message =
                    if (it is GameLoaderException) {
                        getErrorMessage(it.error)
                    } else {
                        ""
                    }
                val failure = (it as? GameLoaderException)?.error
                val code =
                    (failure as? GameLoaderError.Staging)?.reason ?: failure?.javaClass?.simpleName
                        ?: it.javaClass.simpleName
                GameSessionCheckpoint(applicationContext).observe(fields = mapOf("nativeState" to "LOAD_FAILURE_$code"))
                if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                    PS2LaunchJournal(applicationContext).failure(code)
                }
                sideEffects.requestFailureFinish(message)
            }
            .debounce { loadingState ->
                if (loadingState is GameLoader.LoadingState.Ready) 0L else 120L
            }
            .collect { loadingState ->
                gameState.value =
                    if (loadingState is GameLoader.LoadingState.Ready) {
                        Timber.i("Setting state to loaded")
                        val gameData = loadingState.gameData
                        val controllerMode =
                            if (systemCoreConfig.coreID == CoreID.MEDNAFEN_PCE_FAST) {
                                val controller =
                                    controllerConfigsManager.getControllerConfigs(system.id, systemCoreConfig, game)[0]
                                val six = controller?.touchControllerID == TouchControllerID.PCE_SIX
                                CoreVariable(PCE_PAD_KEY, if (six) "6 Buttons" else "2 Buttons")
                            } else {
                                null
                            }
                        val displayNamespace =
                            DisplayEngineOptions.namespace(
                                system.id.dbname,
                                systemCoreConfig,
                            )
                        val requestWide =
                            systemCoreConfig.coreID == CoreID.DOLPHIN_MODERN &&
                                !Riivolution.installed(gameData.game) &&
                                launchDisplay.own.engineOptions[DolphinPresentation.PATCH] == "on"
                        val group =
                            if (requestWide) {
                                withContext(Dispatchers.IO) {
                                    DolphinWidePatch.lookup(applicationContext, gameData.gameFiles)
                                }
                            } else {
                                null
                            }
                        val wideCode = group?.code
                        patchIdentity = group?.let { "${it.disc}_rev${it.revision}" } ?: "unchecked"
                        patchRequested = requestWide
                        matchedCode = wideCode
                        submitted = false
                        val dolphin = systemCoreConfig.coreID == CoreID.DOLPHIN_MODERN
                        val projectionKey =
                            if (dolphin && !Riivolution.installed(gameData.game)) {
                                "${gameData.game.cartridgeId}:${gameData.savesDirectory.absolutePath}"
                            } else {
                                null
                            }
                        receiptKey = projectionKey
                        val changedProjection =
                            projectionKey != null && gameData.quickSaveData != null &&
                                run {
                                    val saved = applicationContext.getSharedPreferences("dolphin-projection", 0)
                                    val prior = saved.all[projectionKey] as? Boolean
                                    val priorDisc = saved.getString("$projectionKey.disc", null)
                                    val choice = launchDisplay.own.engineOptions[DolphinPresentation.PATCH]
                                    DolphinPresentation.skipResume(prior, choice, wideCode != null) ||
                                        (wideCode != null && priorDisc != patchIdentity)
                                }
                        if (requestWide && wideCode == null) {
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(
                                    applicationContext,
                                    "No matching disc code. Check the region and use a raw ISO, GCM or Nintendo CISO.",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                        val smartVisualStartup =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    DisplayEngineOptions(applicationContext)
                                        .startupOverrides(displayNamespace, systemCoreConfig, display)
                                }.getOrDefault(emptyList())
                            }
                        val dual =
                            if (system.id == SystemID.NDS || system.id == SystemID.NINTENDO_3DS) {
                                // The renderer may start before Compose measures the panels.
                                val screen = applicationContext.resources.configuration
                                val glass =
                                    dualGlass.value ?: DualGlass(
                                        screen.screenWidthDp > screen.screenHeightDp,
                                        virtual = true,
                                        width = screen.screenWidthDp.toFloat(),
                                        height = screen.screenHeightDp.toFloat(),
                                        controlsFit = false,
                                    )
                                withContext(Dispatchers.IO) {
                                    val catalogue = DisplayEngineOptions(applicationContext)
                                    DualScreen.variable(
                                        launchDisplay, system.id.dbname, systemCoreConfig,
                                        catalogue.readEffective(displayNamespace, systemCoreConfig), glass,
                                    )
                                }
                            } else {
                                null
                            }
                        bootLayout = dual?.value?.replace('/', '-')
                        resumeRoute =
                            when {
                                changedProjection -> "cold-projection-change"
                                !requestLoadSave -> "restart"
                                gameData.quickSaveData != null -> "auto-available"
                                else -> "cold"
                            }
                        val trilogy =
                            if (dolphin && system.id == SystemID.WII &&
                                !Riivolution.installed(gameData.game)
                            ) {
                                withContext(Dispatchers.IO) { TrilogyShaders.revision(gameData.gameFiles) }
                            } else {
                                null
                            }
                        if (trilogy != null && group == null) patchIdentity = "R3ME01_rev$trilogy"
                        val priorityOverrides =
                            listOfNotNull(
                                wiiPointerOverride(display, systemCoreConfig),
                                dual,
                                controllerMode,
                                CoreOptionRefresh.recoveryOverride(system.id)?.takeIf { trilogy == null },
                                wideCode?.let { CoreVariable("dolphin_cheats_enabled", "enabled") },
                                wideCode?.let { CoreVariable("dolphin_cheats_import", "enabled") },
                            )
                        val projectionOptions =
                            if (dolphin) {
                                DolphinPresentation.options(
                                    system.id, display.engineOptions, displayNamespace, wideCode != null,
                                )
                            } else {
                                emptyList()
                            }
                        val shaderOptions =
                            if (trilogy != null) {
                                TrilogyShaders.options(gameData.coreVariables.toList())
                            } else {
                                emptyList()
                            }
                        val texture =
                            gameData.pspTextures?.let {
                                CoreVariable("ppsspp_texture_replacement", if (it)"enabled" else "disabled")
                            }
                        val individual =
                            if (systemCoreConfig.coreID == CoreID.PPSSPP_MODERN) {
                                withContext(Dispatchers.IO) {
                                    try {
                                        PspCheats.prepare(applicationContext, gameData)
                                    } catch (failure: Exception) {
                                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                                        PspCheats.unavailable(failure)
                                        if (gameData.editionCheats) null else false
                                    }
                                }
                            } else {
                                null
                            }
                        pspOptions =
                            listOfNotNull(
                                texture,
                                when (individual) {
                                    true -> CoreVariable("ppsspp_cheats", "enabled")
                                    false -> CoreVariable("ppsspp_cheats", "disabled")
                                    null ->
                                        if (gameData.editionCheats) CoreVariable("ppsspp_cheats", "enabled") else null
                                },
                                systemCoreConfig.defaultSettings.firstOrNull {
                                    it.key == "ppsspp_memstick_inserted" &&
                                        systemCoreConfig.coreID == CoreID.PPSSPP_MODERN
                                },
                                systemCoreConfig.defaultSettings.firstOrNull {
                                    it.key == "ppsspp_fast_memory" && it.value == "disabled" &&
                                        systemCoreConfig.coreID == CoreID.PPSSPP_MODERN
                                },
                            )
                        val priorityKeys =
                            (priorityOverrides + projectionOptions + shaderOptions + pspOptions)
                                .map { it.key }.toSet()
                        val startupOverrides =
                            smartVisualStartup.filterNot { it.key in priorityKeys } +
                                priorityOverrides + projectionOptions + shaderOptions + pspOptions
                        val launchData =
                            if (startupOverrides.isEmpty() && !changedProjection) {
                                gameData
                            } else {
                                val keys = startupOverrides.map { it.key }.toSet()
                                gameData.copy(
                                    quickSaveData = if (changedProjection) null else gameData.quickSaveData,
                                    coreVariables =
                                        (gameData.coreVariables.filterNot { it.key in keys } + startupOverrides)
                                            .toTypedArray(),
                                )
                            }
                        bootScale =
                            launchData.coreVariables.firstOrNull { it.key == DolphinPresentation.SCALE }?.value
                                ?: "default"
                        updateEvidence(launchDisplay, displayNamespace)
                        val retroViewData =
                            buildRetroViewData(
                                applicationContext,
                                systemCoreConfig,
                                launchData,
                                display,
                                alignment,
                                lowLatencyAudio,
                                enableRumble,
                                enableMicrophone,
                                trilogyAudio = trilogy == 0,
                            )
                        GameState.Loaded(
                            gameData = launchData,
                            wideCode = wideCode,
                            retroViewData = retroViewData,
                        )
                    } else {
                        GameState.Loading(getLoadingMessage(loadingState))
                    }
            }
    }

    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): Pair<GameLoader.GameData, GLRetroView> {
        val currentState = gameState.value
        if (currentState !is GameState.Loaded) throw IllegalStateException("Game is not loaded.")

        if (system.id == SystemID.WII) {
            wiiPointerMode.value =
                currentState.gameData.coreVariables.firstOrNull {
                    it.key == WII_POINTER_KEY
                }?.value ?: "2"
        }

        reportGraphics = null
        directionEvents = 0
        directionNeutral = 0
        reportCoreFrameObserved = false
        timingCount = 0
        timingFirst = 0L
        timingLast = 0L
        timingLongestGap = 0L
        resetTiming = true
        perfProbe.markSessionCreated(android.os.SystemClock.elapsedRealtime())
        val checkpoint = GameSessionCheckpoint(appContext)
        val checkpointRecord = checkpoint.current()
        val checkpointSession = checkpointRecord?.getProperty("session")
        val statsPlayer = checkpointRecord?.getProperty("statsPlayer")
        val statsCartridge = checkpointRecord?.getProperty("cartridgeId")
        val statsOrigin = checkpointRecord?.getProperty("gemOrigin")
        val playJournal =
            if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) PS2LaunchJournal(appContext) else null
        val playSession = playJournal?.read()?.getProperty("session")
        val mod = currentState.gameData.game.takeIf(Riivolution::installed)
        val mediaRoute =
            when (val gameFiles = currentState.gameData.gameFiles) {
                is RomFiles.Standard -> {
                    when {
                        mod != null -> "Riivolution v1 • isolated NAND • $resumeRoute"
                        systemCoreConfig.coreID == CoreID.PPSSPP_MODERN && gameFiles.files.first().isDirectory ->
                            "PSP extracted disc folder"
                        else -> "standard file path"
                    }
                }
                is RomFiles.Virtual -> "virtual file descriptors"
            }
        reportSession =
            LibretroReportSession(
                coreFilePath = currentState.gameData.coreLibrary,
                sessionId = playSession ?: checkpointSession ?: java.util.UUID.randomUUID().toString(),
                mediaRoute = mediaRoute,
                pspEvidence = currentState.gameData.pspEvidence,
                tracePage =
                    if (systemCoreConfig.coreID == CoreID.PPSSPP_MODERN) {
                        PspSaveTrace.start(appContext, currentState.gameData.savesDirectory)
                    } else {
                        null
                    },
                pspStickRoot =
                    currentState.gameData.pspEvidence?.let {
                        currentState.gameData.savesDirectory.absolutePath
                    },
                lowLatencyAudioRequested = currentState.retroViewData.preferLowLatencyAudio,
                skipDuplicateFrames = systemCoreConfig.skipDuplicateFrames,
            )

        val selectedVersion =
            java.io.File(currentState.gameData.coreLibrary).parentFile?.name
                ?.takeIf { it.matches(Regex("[a-fA-F0-9]{12}-[a-fA-F0-9]{12}")) }
        checkpoint.observe(
            "HOST_INIT",
            mapOf(
                "mediaRoute" to mediaRoute,
                "selectedEngineVersion" to (selectedVersion ?: "NOT_CAPTURED"),
                "host" to "LibretroDroid",
                "hostBuild" to com.swordfish.lemuroid.lib.BuildConfig.NATIVE_HOST_VERSION,
            ),
            checkpointSession,
        )
        // Hash the selected core once on I/O, never on the render thread or per frame.
        if (checkpointSession != null) {
            val selectedCore = java.io.File(currentState.gameData.coreLibrary)
            scope.launch(Dispatchers.IO) {
                val digest =
                    selectedCore.takeIf {
                        LibretroEngineReport.isSelectedCorePath(
                            it,
                            appContext.filesDir,
                            systemCoreConfig.coreID.coreName,
                            systemCoreConfig.coreID.libretroFileName,
                        )
                    }?.let(LibretroEngineReport::sha256)
                checkpoint.observe(
                    fields = mapOf("selectedEngineSHA256" to (digest ?: "NOT_CAPTURED")),
                    expectedSession = checkpointSession,
                )
            }
        }
        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(appContext).selectedCore(currentState.gameData.coreLibrary)
        }
        val result =
            GLRetroView(context, currentState.retroViewData)
                .apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                }

        if (!system.hasTouchScreen) {
            result.disableTouchEvents()
        } else if (system.id == SystemID.WII) {
            // Touch mode uses GLRetroView's viewport-relative native pointer.
            // Both stick modes own the right analogue axes, including relative movement in Dolphin.
            result.setOnTouchListener { _, event ->
                wiiPointerMode.value != "2" || routeWiiTouch(result, event)
            }
        }

        result.addOnAttachStateChangeListener(
            object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    if (attachedMs == null) attachedMs = android.os.SystemClock.elapsedRealtime() - launchStarted
                }

                override fun onViewDetachedFromWindow(v: android.view.View) = Unit
            },
        )
        lifecycle.lifecycle.addObserver(result)
        if (systemCoreConfig.coreID == CoreID.FLYCAST_MODERN) {
            // GLRetroView creates the core in ON_CREATE and loads content on surface attachment.
            // Register after its own observer and before handing the view to the layout.
            lifecycle.lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onCreate(owner: LifecycleOwner) {
                        owner.lifecycle.removeObserver(this)
                        val ports = result.getControllers()
                        if (ports.size >= 4 && ports[0].any { it.id == 1 }) {
                            ControllerPlan.initializeFlycast(result::setControllerType)
                        }
                    }
                },
            )
        }

        if (BuildConfig.DEBUG && system.id != SystemID.NDS) {
            runCatching {
                printRetroVariables(result)
            }
        }

        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            // This event proves a frontend draw, not a core video-refresh or gameplay.
            scope.launch {
                result.getGLRetroEvents()
                    .filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>()
                    .first()
                playJournal?.stage(PS2LaunchJournal.Stage.FRONTEND_FRAME)
                result.queueEvent {
                    val vendor = GLES20.glGetString(GLES20.GL_VENDOR)
                    val renderer = GLES20.glGetString(GLES20.GL_RENDERER)
                    val version = GLES20.glGetString(GLES20.GL_VERSION)
                    // AtomicFile synchronisation belongs on the I/O dispatcher, not the GL thread.
                    if (playSession != null) {
                        scope.launch(Dispatchers.IO) {
                            playJournal?.graphics(vendor, renderer, version, playSession)
                        }
                    }
                }
            }
        }
        // The additive host3 event requires a real core video-refresh callback.
        // It establishes frame submission, not correct gameplay, sound or saves.
        scope.launch {
            result.getGLRetroEvents()
                .filter { it.javaClass.simpleName == "CoreFrameRendered" }
                .first()
            submitProjection(result)
            coreFrameMs = android.os.SystemClock.elapsedRealtime() - launchStarted
            reportCoreFrameObserved = true
            val vmuOptions =
                if (systemCoreConfig.coreID == CoreID.FLYCAST_MODERN) {
                    runCatching {
                        val variables = result.getVariables().associate { it.key to it.value }
                        val mode =
                            when (variables["reicast_per_content_vmus"]) {
                                "All VMUs" -> "all per-content"
                                "VMU A1" -> "A1 per-content"
                                "disabled" -> "shared"
                                else -> "unknown"
                            }
                        val slot =
                            variables["reicast_device_port1_slot1"]?.takeIf {
                                it in setOf("None", "VMU", "Purupuru", "DreamPotato")
                            } ?: "unknown"
                        val data = currentState.gameData
                        val mounted =
                            withContext(Dispatchers.IO) {
                                FlycastVmuReceipt.mounted(data.savesDirectory, data.systemDirectory)
                            }
                        "Flycast $mode A1=$slot · $mounted"
                    }.getOrDefault("VMU mount unknown")
                } else {
                    null
                }
            val firstFrameFields =
                buildMap {
                    put("actualEngine", systemCoreConfig.coreID.coreName)
                    if (currentState.wideCode != null) put("widescreenPatch", "requested")
                    if (system.id == SystemID.NDS) put("runtimeReceipt", launchEvidence())
                    vmuOptions?.let {
                        flycastMount = it
                        put("runtimeReceipt", it)
                    }
                }
            withContext(Dispatchers.IO) {
                if (mod != null) {
                    Riivolution.report(
                        appContext.noBackupFilesDir,
                        mod,
                        "Dolphin $selectedVersion • descriptor v1 • isolated NAND • $resumeRoute • first frame. " +
                            "Verify modified content in game.",
                    )
                }
                checkpointSession?.let {
                    checkpoint.observe("CORE_FRAME", firstFrameFields, it)
                }
            }
            // One GL-thread snapshot after the existing core-frame event. No per-frame sampling.
            result.queueEvent {
                val graphics =
                    runCatching {
                        mapOf(
                            "GL_VENDOR" to (GLES20.glGetString(GLES20.GL_VENDOR) ?: "unavailable"),
                            "GL_RENDERER" to (GLES20.glGetString(GLES20.GL_RENDERER) ?: "unavailable"),
                            "GL_VERSION" to (GLES20.glGetString(GLES20.GL_VERSION) ?: "unavailable"),
                        )
                    }.getOrNull()
                reportGraphics = graphics?.values?.joinToString(" | ")
                if (checkpointSession != null && graphics != null) {
                    scope.launch(Dispatchers.IO) {
                        checkpoint.observe(
                            fields = graphics + ("renderer" to "OpenGL ES"),
                            expectedSession = checkpointSession,
                        )
                    }
                }
            }
            if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                PS2LaunchJournal(appContext).stage(PS2LaunchJournal.Stage.CORE_FRAME)
            }
            launchedGame?.let { runCatching { EngineSelectionPreferences(appContext).recordSuccess(it) } }
        }
        // Observe progress separately from the core callback so a stalled core
        // does not prevent the diagnostic sampler from reporting callback absence.
        val progress = FrameProgressMonitor()
        val playInterval = GemPlayInterval()
        lifecycle.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onPause(owner: LifecycleOwner) {
                    playInterval.reset()
                    perfProbe.onPause()
                }
            },
        )
        val supportsCoreSignal =
            runCatching {
                Class.forName(
                    "com.swordfish.libretrodroid.GLRetroView\$GLRetroEvents\$CoreFrameRendered",
                    false,
                    result.javaClass.classLoader,
                )
            }.isSuccess
        scope.launch(Dispatchers.IO) {
            result.getGLRetroEvents()
                .filter { it.javaClass.simpleName == "CoreFrameRendered" }
                .collect {
                    progress.callback(System.currentTimeMillis())
                    if (isViewResumed) {
                        perfProbe.recordCoreFrame(android.os.SystemClock.elapsedRealtime())
                    }
                }
        }
        scope.launch(Dispatchers.Main.immediate) {
            while (lifecycle.lifecycle.currentState != androidx.lifecycle.Lifecycle.State.DESTROYED) {
                val now = android.os.SystemClock.elapsedRealtime()
                val resumed = lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                val sample = progress.sample(now, resumed, supportsCoreSignal)
                val interval = playInterval.sample(now, sample.count, resumed && supportsCoreSignal)
                val audio = if (observesPerformance) audioPerformanceSnapshot() else null
                val settings =
                    if (resumed && reportCoreFrameObserved) {
                        runCatching {
                            val allowed =
                                (systemCoreConfig.exposedSettings + systemCoreConfig.exposedAdvancedSettings)
                                    .map { it.key }.toSet()
                            val pairs =
                                result.getVariables().mapNotNull { variable ->
                                    variable.key?.let { key ->
                                        variable.value?.let { value -> key to value }
                                    }
                                }.filter { (key, value) ->
                                    key in allowed && value.matches(Regex("[A-Za-z0-9_. +%-]{1,64}"))
                                }
                            LibretroEngineReport.safeOptions(pairs).joinToString(" | ").take(160)
                                .takeIf { it.isNotBlank() }?.let { "frontend_reported=$it" }
                        }.getOrNull()
                    } else {
                        null
                    }
                withContext(Dispatchers.IO) {
                    val thermal =
                        com.swordfish.lemuroid.app.shared.game.ThermalStatusMonitor.read(appContext)
                    if (interval != null && checkpointSession != null && statsPlayer != null &&
                        statsCartridge != null && checkpoint.current()?.getProperty("session") == checkpointSession
                    ) {
                        runCatching {
                            GemActivityStats(appContext).record(
                                statsPlayer,
                                statsCartridge,
                                system.id.dbname,
                                checkpointSession,
                                interval,
                                statsOrigin,
                            )
                        }
                    }
                    val perfSummary = perfProbe.snapshot().summary().takeIf { it.isNotBlank() }
                    val fields =
                        buildMap {
                            put("coreFrameCount", if (supportsCoreSignal) sample.count.toString() else "NOT_SUPPORTED")
                            put("lastCoreFrameAt", sample.lastAt?.toString() ?: "NOT_CAPTURED")
                            put("frameProgress", sample.status)
                            perfSummary?.let { put("perfProbe", it) }
                            thermal?.let { put("thermalStatus", it.summary()) }
                        }
                    val perfTail = perfSummary?.let { "perf=$it" }
                    val thermalTail = thermal?.let { "thermal=${it.summary()}" }
                    val tail = listOfNotNull(settings, audio, perfTail, thermalTail).joinToString(" | ").take(400)
                    val runtimeFields =
                        fields + if (tail.isNotBlank()) mapOf("diagnosticTail" to tail) else emptyMap()
                    checkpointSession?.let { checkpoint.observe(fields = runtimeFields, expectedSession = it) }
                    if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                        PS2LaunchJournal(appContext).progress(runtimeFields)
                    }
                }
                delay(10_000)
            }
        }
        if (observesPerformance) {
            // Existing host events are delivery observations, not guest speed or presentation timing.
            // Collect off the main thread so 60Hz callbacks do not add UI-thread dispatch overhead.
            scope.launch(Dispatchers.Default) {
                result.getGLRetroEvents()
                    .filter { it.javaClass.simpleName == "CoreFrameRendered" }
                    .collect {
                        if (!isViewResumed) {
                            return@collect
                        }
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (resetTiming || now - timingFirst >= 10_000L) {
                            resetTiming = false
                            timingCount = 0
                            timingFirst = now
                            timingLast = 0L
                            timingLongestGap = 0L
                        }
                        if (timingLast != 0L) {
                            timingLongestGap = maxOf(timingLongestGap, now - timingLast)
                        }
                        timingLast = now
                        timingCount++
                    }
            }
        }
        retroGameViewFlow.value = result
        gameState.value = GameState.Ready

        return currentState.gameData to result
    }

    suspend fun retroGameViewFlow() =
        retroGameViewFlow
            .filterNotNull()
            .first()

    suspend fun waitRetroGameViewInitialized() {
        retroGameViewFlow()
    }

    suspend inline fun <reified T> waitGLEvent() {
        val retroView = retroGameViewFlow()
        retroView.getGLRetroEvents()
            .filterIsInstance<T>()
            .first()
    }

    private fun buildRetroViewData(
        appContext: Context,
        systemCoreConfig: SystemCoreConfig,
        gameData: GameLoader.GameData,
        display: DisplaySettingsStore.Choices,
        alignment: String,
        lowLatencyAudio: Boolean,
        requestRumble: Boolean,
        requestMicrophone: Boolean,
        trilogyAudio: Boolean,
    ): GLRetroViewData {
        return GLRetroViewData(appContext).apply {
            coreFilePath = gameData.coreLibrary

            when (val gameFiles = gameData.gameFiles) {
                is RomFiles.Standard -> {
                    gameFilePath = gameFiles.files.first().absolutePath
                }

                is RomFiles.Virtual -> {
                    gameVirtualFiles = gameFiles.files.map { VirtualFile(it.filePath, it.fd) }
                }
            }

            systemDirectory = gameData.systemDirectory.absolutePath
            savesDirectory = gameData.savesDirectory.absolutePath
            // Private launch signal consumed by the host, never persisted as an engine preference.
            val coreOptions = gameData.coreVariables.map { Variable(it.key, it.value) }
            variables =
                if (trilogyAudio) {
                    (coreOptions + Variable("cartdeck_host_trilogy", "R3ME01r0")).toTypedArray()
                } else {
                    coreOptions.toTypedArray()
                }
            saveRAMState = gameData.saveRAMData
            shader =
                ShaderChooser.getShaderForSystem(
                    appContext.getGLSLVersion(),
                    display,
                    GameSystem.findById(gameData.game.systemId),
                )
            viewportAlignment =
                when (alignment) {
                    "top" -> ViewportAlignment.TOP
                    "bottom" -> ViewportAlignment.BOTTOM
                    else -> ViewportAlignment.CENTER
                }
            preferLowLatencyAudio = lowLatencyAudio
            rumbleEventsEnabled = requestRumble
            skipDuplicateFrames = systemCoreConfig.skipDuplicateFrames
            enableMicrophone = requestMicrophone
            immersiveMode = null
        }
    }

    private fun getLoadingMessage(loadingState: GameLoader.LoadingState): String {
        return when (loadingState) {
            is GameLoader.LoadingState.LoadingCore -> {
                appContext.getString(com.swordfish.lemuroid.ext.R.string.game_loading_download_core)
            }

            is GameLoader.LoadingState.LoadingGame -> {
                appContext.getString(R.string.game_loading_preparing_game)
            }

            else -> ""
        }
    }

    private fun printRetroVariables(retroGameView: GLRetroView) {
        scope.launch {
            // Some cores do not immediately call SET_VARIABLES so poll briefly before retrying.
            delay(350)
            var variables = retroGameView.getVariables()
            if (variables.isEmpty()) {
                delay(1.seconds)
                variables = retroGameView.getVariables()
            }
            variables.forEach {
                Timber.i("Libretro variable: $it")
            }
            if (variables.isNotEmpty()) {
                applyCoreVariablesFromRuntime(variables)
            }
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.launchOnState(Lifecycle.State.STARTED) {
            initializeRetroGameViewErrorsFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeCoreVariablesFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeRumbleFlow()
        }

        if (ShaderChooser.usesLiveShaderUpdates(system.id)) {
            owner.launchOnState(Lifecycle.State.RESUMED) {
                applyDisplayShader()
            }
        }
    }

    private suspend fun applyDisplayShader() {
        val view = retroGameViewFlow()
        val glEsMajor = appContext.getGLSLVersion()
        DisplaySettingsStore(appContext).observe(launchedGame?.cartridgeId)
            .map { snapshot -> ShaderChooser.getShaderForSystem(glEsMajor, snapshot.effective, system) }
            .distinctUntilChanged()
            .catch { error -> Timber.w(error, "Could not observe gameplay shader settings") }
            .collect { shader ->
                view.queueEvent {
                    if (view.shader != shader) view.shader = shader
                }
            }
    }

    private suspend fun wiiPointerOverride(
        display: DisplaySettingsStore.Choices,
        config: SystemCoreConfig,
    ): CoreVariable? {
        if (system.id != SystemID.WII) return null
        val namespace = DisplayEngineOptions.namespace(system.id.dbname, config)
        val selection = MotionArcSettings(appContext).read(launchedGame?.cartridgeId)
        val controllers = controllerConfigsManager.getControllerConfigs(system.id, config, launchedGame)
        val controller = controllers[0]?.touchControllerID
        val mode =
            if (selection.active(system.id, controller)) "0" else display.engineOptions["$namespace:$WII_POINTER_KEY"]
        if (mode == null) return null
        return mode.takeIf { value ->
            config.exposedSettings.any { it.key == WII_POINTER_KEY && it.values.any { it.key == value } }
        }?.let { CoreVariable(WII_POINTER_KEY, it) }
    }

    private suspend fun initializeCoreVariablesFlow() {
        try {
            waitRetroGameViewInitialized()
            val view = retroGameViewFlow()
            if (system.id == SystemID.NDS) {
                // A direct landscape launch can publish the view before the first
                // measured panel. Never apply the unmeasured fallback a second time.
                dualGlass.filterNotNull().filter { it.measured }
                    .collect { applyCoreVariablesFromRuntime(view.getVariables()) }
            } else if (system.id == SystemID.NINTENDO_3DS) {
                dualGlass.collect { applyCoreVariablesFromRuntime(view.getVariables()) }
            } else {
                applyCoreVariablesFromRuntime(view.getVariables())
            }
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    private suspend fun applyCoreVariablesFromRuntime(variables: Array<Variable>) {
        val options = coreVariablesManager.getOptionsForCore(system.id, systemCoreConfig)
        val namespace =
            DisplayEngineOptions.namespace(
                system.id.dbname,
                systemCoreConfig,
            )
        val catalogue = DisplayEngineOptions(appContext)
        val reported =
            withContext(Dispatchers.IO) {
                runCatching {
                    val recorded = catalogue.record(namespace, systemCoreConfig, variables)
                    recorded.ifEmpty { catalogue.readEffective(namespace, systemCoreConfig) }
                }.getOrDefault(emptyList())
            }
        val snapshot =
            withContext(Dispatchers.IO) {
                DisplaySettingsStore(appContext).readSafely(launchedGame?.cartridgeId)
            }
        if (system.id == SystemID.NDS && dualGlass.value?.measured != true) return
        updateEvidence(snapshot, namespace)
        val display = snapshot.effective
        val dual =
            dualGlass.value?.let {
                DualScreen.variable(snapshot, system.id.dbname, systemCoreConfig, reported, it)
            }
        val current =
            variables.mapNotNull { variable ->
                variable.key?.let { key -> variable.value?.let { key to it } }
            }.toMap()
        val overrides =
            reported.mapNotNull { option ->
                val existing = options.firstOrNull { it.key == option.key }?.value
                val chosen =
                    dual?.takeIf { it.key == option.key }?.value
                        ?: display.engineOptions["$namespace:${option.key}"] ?: existing ?: current[option.key]
                chosen?.takeIf { it in option.values }?.let { CoreVariable(option.key, it) }
            }
        val keys = overrides.map { it.key }.toSet()
        val pointerOverride = wiiPointerOverride(display, systemCoreConfig)
        val desired =
            options.filterNot { it.key in keys || it.key == pointerOverride?.key } +
                overrides.filterNot { it.key == pointerOverride?.key } + listOfNotNull(pointerOverride)
        val refresh =
            CoreOptionRefresh.recoveryRefresh(
                system.id,
                desired.filterNot {
                    pspOptions.any { option -> option.key == it.key }
                } + pspOptions,
            )
        val live =
            if (systemCoreConfig.coreID == CoreID.DOLPHIN_MODERN) {
                val projection =
                    DolphinPresentation.options(
                        system.id,
                        display.engineOptions,
                        namespace,
                        matchedCode != null,
                    )
                DolphinPresentation.refresh(system.id, DolphinPresentation.reconcile(refresh, projection))
            } else {
                refresh
            }
        updateCoreVariables(CoreOptionRefresh.changed(live, current))
        if (system.id == SystemID.WII) {
            wiiPointerMode.value =
                desired.firstOrNull {
                    it.key == WII_POINTER_KEY
                }?.value ?: current[WII_POINTER_KEY] ?: "2"
        }
    }

    private suspend fun initializeRumbleFlow() {
        val retroGameView = retroGameViewFlow()
        val rumbleEvents = retroGameView.getRumbleEvents()
        // Reuse the existing RESUMED-only rumble collector. Do not enable
        // host rumble when the player has disabled vibration in Settings.
        rumbleManager.collectAndProcessRumbleEvents(systemCoreConfig, rumbleEvents) { event ->
            reactiveLightingSession.onCoreRumble(event.strengthStrong, event.strengthWeak)
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        isViewResumed = true
        super.onResume(owner)
    }

    override fun onPause(owner: LifecycleOwner) {
        if (mountedAxis.reset()) mountedMotion(null)
        isViewResumed = false
        cartlinkInput.configure(false)
        resetTiming = true
        perfProbe.onPause()
        setReactiveLightingSources(coreFeedback = false, controllerActivity = false)
        super.onPause(owner)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        isViewResumed = false
        cartlinkInput.configure(false)
        setReactiveLightingSources(coreFeedback = false, controllerActivity = false)
        super.onDestroy(owner)
    }

    private suspend fun initializeRetroGameViewErrorsFlow() {
        retroGameViewFlow().getGLRetroErrors()
            .catch { Timber.e(it, "Exception in GLRetroErrors. Ironic.") }
            .collect { handleRetroViewError(it) }
    }

    private fun updateCoreVariables(options: List<CoreVariable>) {
        if (options.isEmpty()) return
        val updatedVariables =
            options.map { Variable(it.key, it.value) }
                .toTypedArray()

        updatedVariables.forEach {
            Timber.i("Updating core variable: ${it.key} ${it.value}")
        }

        retroGameView?.updateVariables(*updatedVariables)
    }

    private fun handleRetroViewError(errorCode: Int) {
        Timber.e("Error in GLRetroView $errorCode")
        val nativeError = "LIBRETRO_HOST_ERROR_$errorCode"
        GameSessionCheckpoint(appContext).observe(fields = mapOf("nativeError" to nativeError))
        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
            PS2LaunchJournal(appContext).failure(nativeError)
        }
        val gameLoaderError =
            when (errorCode) {
                GLRetroView.ERROR_GL_NOT_COMPATIBLE -> GameLoaderError.GLIncompatible
                GLRetroView.ERROR_LOAD_GAME -> GameLoaderError.LoadGame
                GLRetroView.ERROR_LOAD_LIBRARY -> GameLoaderError.LoadCore
                GLRetroView.ERROR_SERIALIZATION -> GameLoaderError.Saves
                else -> GameLoaderError.Generic
            }

        // A device/host graphics mismatch is not evidence that the immutable engine is corrupt.
        // Blacklisting it hid the real error on every subsequent Open, including after a host fix.
        if (errorCode == GLRetroView.ERROR_LOAD_LIBRARY) {
            if (systemCoreConfig.coreID in setOf(CoreID.FLYCAST_MODERN, CoreID.DOLPHIN_MODERN, CoreID.PLAY_MODERN)) {
                runCatching { NativeCoreProvisioner.rollback(appContext, systemCoreConfig.coreID) }
                    .onFailure { Timber.e(it, "Unable to record native engine failure") }
            }
        }
        val mod = launchedGame?.takeIf(Riivolution::installed)
        if (mod != null && errorCode == GLRetroView.ERROR_LOAD_GAME) {
            val reason =
                "Dolphin rejected the Riivolution launch ($nativeError). " +
                    "Check the disc, XML and selected resources before reimporting."
            Riivolution.report(appContext.noBackupFilesDir, mod, reason)
            sideEffects.requestFailureFinish(reason)
        } else {
            sideEffects.requestFailureFinish(getErrorMessage(gameLoaderError))
        }
    }

    private fun getErrorMessage(gameError: GameLoaderError): String {
        val message =
            when (gameError) {
                is GameLoaderError.GLIncompatible -> {
                    val message =
                        if (systemCoreConfig.coreID == CoreID.PLAY_MODERN) {
                            R.string.game_loader_error_ps2_gl_incompatible
                        } else {
                            R.string.game_loader_error_gl_incompatible
                        }
                    appContext.getString(message)
                }
                is GameLoaderError.Staging -> gameError.recovery
                is GameLoaderError.DiscFamily -> gameError.recovery
                is GameLoaderError.Generic -> {
                    appContext.getString(R.string.game_loader_error_generic)
                }
                is GameLoaderError.LoadCore -> {
                    appContext.getString(com.swordfish.lemuroid.ext.R.string.game_loader_error_load_core)
                }
                is GameLoaderError.NativeEngineDisabled -> {
                    appContext.getString(R.string.game_loader_error_native_disabled)
                }
                is GameLoaderError.LoadGame -> {
                    appContext.getString(R.string.game_loader_error_load_game)
                }
                is GameLoaderError.Saves -> {
                    appContext.getString(R.string.game_loader_error_save)
                }
                is GameLoaderError.UnsupportedArchitecture -> {
                    appContext.getString(R.string.game_loader_error_unsupported_architecture)
                }
                is GameLoaderError.MissingBiosFiles -> {
                    appContext.getString(R.string.game_loader_error_missing_bios, gameError.missingFiles)
                }
            }

        return message
    }

    companion object {
        @Volatile
        private var cachedAudioCountersClass: Class<*>? = null

        @Volatile
        private var cachedAudioCountersMethod: java.lang.reflect.Method? = null

        private fun audioCountersMethod(clazz: Class<*>): java.lang.reflect.Method? {
            if (cachedAudioCountersClass === clazz) {
                return cachedAudioCountersMethod
            }
            val resolved = runCatching { clazz.getMethod("audioPerformanceCounters") }.getOrNull()
            cachedAudioCountersMethod = resolved
            cachedAudioCountersClass = clazz
            return resolved
        }
    }
}
