/* hakuX JNI ABI adapter for CARTDECK. GPL-3.0-or-later.
 * The class name is retained for the pinned upstream JNI exports; no hakuX frontend is imported. */
@file:Suppress("ktlint:standard:package-name") // Exact upstream JNI ABI namespace.

package com.rfandango.haku_x
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.mobile.feature.game.NativeRendererAudit
import com.swordfish.lemuroid.app.mobile.feature.game.NativeViewportPolicy
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPauseGate
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayAudioPanel
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuCommand
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuHostAdapter
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuHostKind
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayMenuHostProfiles
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.NativeControllerMappingSession
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.XboxGameMenu
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.XboxMenuCapabilities
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.XboxMenuControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.menuFeedback
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.resumeFailureFeedback
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.NativeGameplayAudio
import com.swordfish.lemuroid.app.shared.game.NativeReportCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeRuntimeEvidence
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.xbox.FramePixelSummary
import com.swordfish.lemuroid.app.shared.game.xbox.XboxButtonBindingStore
import com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore
import com.swordfish.lemuroid.app.shared.game.xbox.XboxHardwareKeyRouter
import com.swordfish.lemuroid.app.shared.game.xbox.XboxLaunchWatchdog
import com.swordfish.lemuroid.app.shared.game.xbox.XboxOrientation
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPixelProbeCapture
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerInputProbe
import com.swordfish.lemuroid.app.shared.input.ControllerMappingDraft
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.launch
import org.libsdl.app.SDLActivity
import java.io.File

/** SDL owns the Vulkan surface and audio. A dedicated same-package process contains native crashes. */
class NativeCoreActivity : SDLActivity(), AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !menuOpen
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { registryGame() },
            { mSurface },
            { ready && !leaving && !paused && !menuShowing && !awaitingFirstFrame },
        )
    }

    private var disc = ""
    private lateinit var engine: XboxEngineStore.Selection
    private var startupFailure: Throwable? = null
    private var ready = false
    private var leaving by mutableStateOf(false)
    private var awaitingFirstFrame by mutableStateOf(true)
    private var paused = true
    private var recoveryDialog: AlertDialog? = null
    private var menuOpen by mutableStateOf(false)
    private val companionState = com.swordfish.lemuroid.app.mobile.feature.main.CompanionState()
    private val pauseGate = GameMenuPauseGate()
    private val menuHost by lazy {
        GameplayMenuHostAdapter(
            GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.XBOX_SDL),
            pause = { nativeSetPaused(true) },
            resume = { nativeSetPaused(false) },
        )
    }
    private var menuPauseFeedback by mutableStateOf("Menu open. Engine pause is not confirmed.")
    private val viewportAudit = NativeRendererAudit.Tracker(NativeViewportPolicy.Host.XBOX)
    private val settingsManager by lazy {
        TouchControllerSettingsManager(SharedPreferencesHelper.getSharedPreferences(this))
    }
    private val menuShowing get() = menuOpen || recoveryDialog?.isShowing == true
    private val main = Handler(Looper.getMainLooper())
    private val pads = Array(4) { XboxPadState(stickDeadzone = 0f) }
    private val physicalMapping: NativeControllerMappingSession by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            TouchControllerID.XBOX,
            registryGame()?.cartridgeId,
            console = "xbox",
            legacyBindings = { device, perCartridge ->
                val cartridge = if (perCartridge) registryGame()?.fileUri?.toString() else null
                val romCustom = perCartridge && xboxBindings.hasCustom(device, cartridge)
                if (romCustom || (!physicalMapping.hasDeviceBinding(device) && xboxBindings.hasCustom(device, null))) {
                    XboxButtonBindingStore.editableKeys.associateWith { source ->
                        com.swordfish.lemuroid.app.shared.input.NativeControllerKeyMapping.output(
                            source,
                            xboxBindings.output(device, source, cartridge),
                        )
                    }
                } else {
                    null
                }
            },
            clearLegacyOverride = { device ->
                check(xboxBindings.reset(device, registryGame()?.fileUri?.toString()))
            },
            portCapacity = 4,
        ) { device -> gameplayControllers.port(device.id) }
    }
    private val gameplayControllers by lazy { GameplayControllerPresence(this, maxPorts = 4) }
    private val xboxBindings by lazy { XboxButtonBindingStore(this) }
    private val routers = Array(4) { XboxHardwareKeyRouter() }
    private var physicalPadConnected by mutableStateOf(false)
    private var controllerDevices by mutableStateOf<List<android.view.InputDevice>>(emptyList())
    private var captureMappingTarget by mutableStateOf<Int?>(null)
    private var mappingPerCartridge by mutableStateOf(true)
    private var lastPhysicalInput by mutableStateOf("None")
    private var mappingRevision by mutableStateOf(0)
    private var nativeMappingDraft: ControllerMappingDraft? = null
    private var nativeMappingDevice: android.view.InputDevice? = null
    private val mappingCaptureEdge = ControllerMenuEdge()
    private val mappingProbe = ControllerInputProbe()
    private var selectedMappingId by mutableStateOf(-1)
    private var mappingNotice by mutableStateOf<String?>(null)
    private val gameplayAudio by lazy {
        NativeGameplayAudio(this, SystemID.XBOX, registryGame()?.cartridgeId, ::nativeSetGameplayVolume)
    }

    private external fun nativeSetGameplayVolume(percent: Int)

    private val touch = XboxPadState(stickDeadzone = 0f)
    private val pivotGate =
        PivotArcHeldInputGate { action, code ->
            touch.key(code, action == KeyEvent.ACTION_DOWN)
            if (ready) sendTouch()
        }
    private val motionArc =
        MotionArcNativeSession(
            pivotGate,
            pressure = { code, level ->
                touch.motionArcTrigger(code, level)
                if (ready) sendTouch()
            },
            canBegin = { ready && !leaving && !paused && !menuShowing },
        ) { stick, x, down ->
            val source =
                if (stick == MotionArcCapabilityRegistry.Stick.LEFT) {
                    com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK
                } else {
                    com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK
                }
            touch.direction(source, x, -down)
            if (ready) sendTouch()
        }

    init {
        pivotGate.onNeutralized = motionArc::gateCleared
    }

    private val watchdog = XboxLaunchWatchdog()
    private var lastPoll = 0L

    // Host-only process baseline. Never infer completed guest frames from polling.
    private val sessionStartedElapsedMs = android.os.SystemClock.elapsedRealtime()
    private val sessionStartedCpuMs = android.os.Process.getElapsedCpuTime()
    private var presentationRecorded = false
    private val supportCheckpoint = NativeReportCheckpoint(10_000L)
    private val gemStats by lazy {
        com.swordfish.lemuroid.app.gemrating.GemNativeStatsTracker(this, lifecycleScope)
    }
    private var lastGemStatsPoll = 0L
    private var pixelProbeRequested = false
    private var surfacePixelReport = "surface_pixel_probe=disabled"
    private var controlOverlay: ComposeView? = null
    private var pixelCapture: XboxPixelProbeCapture? = null
    private var pixelCaptureStarted = 0L
    private val finishPixelCapture =
        object : Runnable {
            override fun run() {
                val capture = pixelCapture ?: return
                if (leaving || paused || isFinishing) {
                    capture.cancel()
                    pixelCapture = null
                    surfacePixelReport += "\ncapture_status=CANCELED"
                    return
                }
                // This reads bounded CPU diagnostic text; it schedules no new GPU readbacks.
                val native = gpuReport()
                val elapsed = android.os.SystemClock.elapsedRealtime() - pixelCaptureStarted
                val result = capture.observe(elapsed, native)
                if (result == null) {
                    main.postDelayed(this, 250)
                } else {
                    surfacePixelReport += "\ncapture_status=${result.status}; native_pairs=${result.nativePairs}/3; " +
                        "samples do not establish gameplay"
                    pixelCapture = null
                    copyDiagnosticSnapshot(native)
                }
            }
        }
    private val poll =
        object : Runnable {
            override fun run() {
                if (!ready || leaving) return
                if (menuShowing) {
                    gemStats.reset()
                    lastGemStatsPoll = 0L
                    lastPoll = 0L
                    main.postDelayed(this, 400)
                    return
                }
                val now = android.os.SystemClock.elapsedRealtime()
                val elapsed =
                    if (lastPoll == 0L || menuShowing) {
                        0L
                    } else {
                        (now - lastPoll).coerceIn(
                            0L,
                            2000L,
                        )
                    }
                lastPoll = now
                val shown = nativeGetFrameShown()
                awaitingFirstFrame = !shown
                val bootState = runCatching { nativeGetBootState() }.getOrDefault(0)
                val relaunch = nativeGetRelaunch()
                val quit = nativeGetQuit()
                val verified = engine.properties.getProperty("cartdeck.presentation") == "vk-present-guest-v1"
                val timeout =
                    watchdog.poll(
                        elapsed,
                        if (relaunch || quit) 0 else bootState,
                        shown && verified,
                        shown && !verified,
                    )
                if (watchdog.presented && !presentationRecorded) {
                    registryGame()?.let { game ->
                        runCatching { EngineSelectionPreferences(applicationContext).recordPresentation(game) }
                    }
                    presentationRecorded = true
                }
                if (supportCheckpoint.due(now, watchdog.stage)) {
                    val checkpoint = GameSessionCheckpoint(applicationContext)
                    val fields =
                        mutableMapOf(
                            "selectedEngineVersion" to engine.id,
                            "nativeState" to bootState.toString(),
                            "nativePresentation" to if (watchdog.presented) "VERIFIED" else "NOT_OBSERVED",
                            "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                        )
                    if (bootState > 0 || watchdog.presented) fields["actualEngine"] = "hakuX"
                    fields.putAll(NativeRuntimeEvidence.hakuGpu(gpuReport()))
                    checkpoint.observe(watchdog.stage, fields)
                }
                val nativeFatal = nativeGetFatal()
                val fatal = nativeFatal ?: timeout
                if (fatal != null) {
                    val fields =
                        NativeRuntimeEvidence.hakuGpu(gpuReport()) +
                            mapOf("lastNativeSampleAt" to System.currentTimeMillis().toString()) +
                            if (nativeFatal != null) {
                                mapOf("nativeError" to "HAKUX_FATAL_KIND_${nativeGetFatalKind()}")
                            } else {
                                mapOf("nativeState" to "HOST_TIMEOUT")
                            }
                    GameSessionCheckpoint(applicationContext).observe(watchdog.stage, fields)
                    showFailure(fatal)
                    return
                }
                when {
                    relaunch -> {
                        val now = android.os.SystemClock.elapsedRealtime()
                        val window = intent.getLongExtra("cartdeck.relaunchWindow", now)
                        val count = if (now - window < 30000) intent.getIntExtra("cartdeck.relaunchCount", 0) else 0
                        if (count >= 5) {
                            recoveryDialog =
                                AlertDialog.Builder(this@NativeCoreActivity)
                                    .setTitle("CARTDECK · Xbox")
                                    .setMessage(
                                        "This title is repeatedly restarting. " +
                                            "Return to the shelf before trying another engine.",
                                    )
                                    .setPositiveButton("Return to shelf") { _, _ ->
                                        leave("Repeated Xbox title restarts")
                                    }
                                    .setCancelable(false).show()
                            syncPause()
                            return
                        }
                        startActivity(
                            Intent(
                                this@NativeCoreActivity,
                                XboxRelaunchActivity::class.java,
                            ).putExtras(intent)
                                .putExtra("cartdeck.relaunchWindow", if (count == 0) now else window)
                                .putExtra("cartdeck.relaunchCount", count + 1)
                                .putExtra("cartdeck.relaunch", true)
                                .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT),
                        )
                        leave(forwarded = true)
                        return
                    }
                    quit -> {
                        leave()
                        return
                    }
                }
                if (!paused && !menuShowing && watchdog.presented && verified && shown &&
                    (lastGemStatsPoll == 0L || now - lastGemStatsPoll >= 10_000L)
                ) {
                    lastGemStatsPoll = now
                    val count =
                        runCatching {
                            Regex("distinct_guest_presents=(\\d+)").find(nativeGetGpuReport())
                                ?.groupValues?.get(1)?.toLongOrNull()
                        }.getOrNull()
                    if (count != null) gemStats.sample(count, true) else gemStats.reset()
                }
                main.postDelayed(this, if (watchdog.presented) 1000 else 400)
            }
        }

    override fun loadLibraries() {
        startupFailure?.let { throw IllegalStateException(it.message, it) }
        System.load(engine.sdl.absolutePath)
        System.load(engine.core.absolutePath)
        gameplayAudio.start(inForeground = false)
    }

    override fun getMainSharedObject(): String = engine.core.absolutePath

    override fun getLibraries(): Array<String> = arrayOf("SDL3", "hakuxcore")

    override fun getArguments(): Array<String> =
        arrayOf(
            disc, File(filesDir, "native/xbox/hdd").absolutePath,
            "aspect=auto", "scale=1", "pads=${gameplayControllers.mask.toString(16)}", "asyncpipe=1",
        ) + com.swordfish.lemuroid.app.shared.game.NativeSmartVisual.hakuxArgs(this, registryGame()?.cartridgeId) +
            if (intent.getBooleanExtra("cartdeck.relaunch", false)) {
                arrayOf("relaunch")
            } else {
                emptyArray()
            }

    private var layoutEpoch by androidx.compose.runtime.mutableStateOf(0)

    override fun setOrientationBis(
        w: Int,
        h: Int,
        resizable: Boolean,
        hint: String?,
    ) {
        runOnUiThread { XboxOrientation.apply(this) }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        layoutEpoch++
        releaseTouch()
        pads.forEach { it.clear() }
        routers.forEach { it.clear() }
        if (ready) sendHardware()
        mSurface?.requestLayout()
        super.onConfigurationChanged(newConfig)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val preparation =
            runCatching {
                GameProcessLock.acquireExclusive(applicationContext)
                engine =
                    requireNotNull(XboxEngineStore(File(filesDir, "native-engines/xbox")).selected()) {
                        "No verified Xbox engine is installed"
                    }
                SessionDiagnostics.selectedEngine(
                    applicationContext,
                    "hakuX SDL3",
                    engine.id,
                    engine.properties.getProperty("core.sha256"),
                    engine.properties.getProperty("native.build_id"),
                )
                registryGame()?.let { game ->
                    runCatching {
                        val system = GameSystem.findById(game.systemId)
                        val descriptor = NativeEngineRegistry.engines(system).single()
                        EngineSelectionPreferences(applicationContext).beginLaunch(game, descriptor)
                    }
                }
                val uri = Uri.parse(requireNotNull(intent.getStringExtra("cartdeck.gameUri")))
                require(uri.scheme == "content" || uri.scheme == "file") { "Invalid Xbox disc location" }
                val descriptor =
                    requireNotNull(contentResolver.openFileDescriptor(uri, "r")) { "Xbox disc access was lost" }
                disc = "fd:${descriptor.detachFd()}"
                check(File(filesDir, "native/xbox/hdd").isDirectory) { "Xbox data storage is unavailable" }
            }
        startupFailure = preparation.exceptionOrNull()
        super.onCreate(savedInstanceState)
        XboxOrientation.apply(this)
        observeControllerMenuEdges(this, menuEdge, mappingCaptureEdge)
        if (SDLActivity.mBrokenLibraries) {
            if (startupFailure == null) {
                startupFailure = IllegalStateException("Xbox native runtime could not load on this device")
            }
            return
        }
        if (preparation.isFailure) {
            AlertDialog.Builder(this).setTitle("CARTDECK · Xbox")
                .setMessage(preparation.exceptionOrNull()?.message ?: "Cannot open game")
                .setPositiveButton("Return to shelf") { _, _ -> leave() }.setCancelable(false).show()
            return
        }
        mLayout?.setBackgroundColor(Color.BLACK)
        ready = true
        GameSessionCheckpoint(applicationContext).observe("NATIVE_HOST_START")
        // Observe already-paired and hot-plugged gameplay pads; a TV remote does not qualify.
        gameplayControllers.start { devices ->
            controllerDevices = devices
            val activeIds = devices.map { it.id }.toSet()
            menuEdge.retainDevices(activeIds)
            mappingCaptureEdge.retainDevices(activeIds)
            physicalMapping.retainDevices(activeIds)
            if (nativeMappingDevice?.id !in activeIds) {
                nativeMappingDraft?.cancel()
                nativeMappingDevice = null
                captureMappingTarget = null
                mappingProbe.clear()
            }
            gameplayControllers.changedPorts.forEach { port ->
                routers[port].clear()
                pads[port].clear()
                if (ready) sendHardware(port)
            }
            val connected = devices.any { gameplayControllers.port(it.id) == 0 }
            if (physicalPadConnected != connected) {
                physicalPadConnected = connected
                releaseTouch()
            }
            if (ready) nativeSetPads(gameplayControllers.mask)
        }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (awaitingFirstFrame && startupFailure == null) {
                        leave()
                    } else if (menuOpen) {
                        closeMenu()
                    } else {
                        showMenu()
                    }
                }
            },
        )
        nativeSetPads(gameplayControllers.mask)
        val controls =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                            this@NativeCoreActivity,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            val activeGame = registryGame()
                            val controls: @androidx.compose.runtime.Composable () -> Unit = {
                                val epoch = layoutEpoch
                                key(epoch) {
                                    XboxGameControls(
                                        game = registryGame(),
                                        onInput = { events -> if (epoch == layoutEpoch) onTouchInput(events) },
                                        nativeMotionArc = motionArc,
                                        nativeMotionArcHost = MotionArcCapabilityRegistry.Host.HAKUX,
                                        canUseGrip = { ready && !leaving && !paused && !menuShowing },
                                        onGripMenu = ::showMenu,
                                        pivotGate = pivotGate,
                                        onTogglePivotHold = { code ->
                                            if (ready && !leaving && !paused && !menuShowing) pivotGate.toggleHold(code)
                                        },
                                        settingsManager = settingsManager,
                                        physicalControllerConnected = physicalPadConnected,
                                        presentationAspect =
                                            NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.XBOX),
                                        onViewport = { viewport ->
                                            if (epoch != layoutEpoch) return@XboxGameControls
                                            viewportAudit.request(viewport.width(), viewport.height())
                                            val current = mSurface?.layoutParams as? RelativeLayout.LayoutParams
                                            if (
                                                viewport.width() > 0 && viewport.height() > 0 &&
                                                (
                                                    current == null || current.width != viewport.width() ||
                                                        current.height != viewport.height() ||
                                                        current.leftMargin != viewport.left ||
                                                        current.topMargin != viewport.top
                                                )
                                            ) {
                                                mSurface?.layoutParams =
                                                    RelativeLayout.LayoutParams(
                                                        viewport.width(),
                                                        viewport.height(),
                                                    ).apply {
                                                        leftMargin = viewport.left
                                                        topMargin = viewport.top
                                                    }
                                            }
                                        },
                                    )
                                }
                            }
                            if (activeGame != null) {
                                com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay(
                                    activeGame,
                                    companionState,
                                    enabled =
                                        com.swordfish.lemuroid.app.mobile.feature.main.eligible(
                                            this@NativeCoreActivity,
                                            activeGame,
                                        ),
                                    mappedButtons = {
                                        val pad = controllerDevices.firstOrNull { gameplayControllers.port(it.id) == 0 }
                                        referenceButtons(pad, activeGame.fileUri.toString())
                                    },
                                    play = controls,
                                    open = {
                                        companionState.consult = true
                                        showMenu()
                                    },
                                )
                            } else {
                                controls()
                            }
                            if (awaitingFirstFrame && !menuOpen && startupFailure == null) {
                                com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen(
                                    "Starting Xbox game",
                                    title = registryGame()?.displayName(),
                                    onCancel = { leave() },
                                    cancelling = leaving,
                                )
                            }
                            if (menuOpen) {
                                XboxGameMenu(
                                    game = registryGame(),
                                    title =
                                        registryGame()?.displayName()
                                            ?: intent.getStringExtra("cartdeck.gameTitle").orEmpty(),
                                    engineInfo = engine.id,
                                    capabilities =
                                        XboxMenuCapabilities(
                                            BuildConfig.DEBUG,
                                            !pixelProbeRequested &&
                                                engine.properties.getProperty("cartdeck.pixelProbe") ==
                                                "async-edges-outer-inner-v1",
                                            runCatching {
                                                XboxEngineStore(File(filesDir, "native-engines/xbox")).canRollback()
                                            }.getOrDefault(false),
                                        ),
                                    pauseFeedback = menuPauseFeedback,
                                    onResume = ::closeMenu,
                                    openCompanion = companionState.consult,
                                    onPin = {
                                        companionState.reference = it
                                        companionState.hidden = false
                                    },
                                    onRestart = {
                                        restartRequested = true
                                        leave()
                                    },
                                    onReturnToShelf = { leave() },
                                    onCopyReport = { copyDiagnosticSnapshot() },
                                    supportDiagnostic = { diagnosticReport("Manual diagnostic snapshot", null) },
                                    onProbe = ::requestPixelStageProbe,
                                    onPreviousEngine = ::rollbackEngine,
                                    audio =
                                        if (gameplayAudio.available && registryGame() != null && !leaving) {
                                            {
                                                GameplayAudioPanel(
                                                    gameplayAudio.selection,
                                                    system = SystemID.XBOX,
                                                    onChange = { gameplayAudio.update(it) },
                                                    onReset = { gameplayAudio.update(null) },
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                ) {
                                    XboxMenuControls(
                                        manager = settingsManager,
                                        motionArcHost = MotionArcCapabilityRegistry.Host.HAKUX,
                                        onSave = { orientation, settings ->
                                            lifecycleScope.launch {
                                                settingsManager.storeSettings(
                                                    TouchControllerID.XBOX,
                                                    orientation,
                                                    settings,
                                                )
                                            }
                                        },
                                        physicalMapping = { physicalMapping.Panel() },
                                        game = registryGame(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        controlOverlay = controls
        mLayout?.addView(
            controls,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        main.postDelayed(poll, 400)
        gameplayCapture.mount()
    }

    override fun onResume() {
        super.onResume()
        XboxOrientation.apply(this)
        loadTriggerPressure()
        physicalMapping.start()
        paused = false
        gameplayAudio.foreground()
        lastPoll = 0L
        if (ready) {
            syncPause()
            main.removeCallbacks(poll)
            main.postDelayed(poll, 400)
        }
    }

    override fun onPause() {
        gameplayAudio.background()
        physicalMapping.stop()
        backEdge.clear()
        menuEdge.clear()
        mappingCaptureEdge.clear()
        nativeMappingDraft?.cancel()
        mappingProbe.clear()
        cancelPixelCapture()
        paused = true
        lastPoll = 0L
        main.removeCallbacks(poll)
        releaseTouch()
        pads.forEach { it.clear() }
        routers.forEach { it.clear() }
        captureMappingTarget = null
        if (ready) {
            sendHardware()
            syncPause()
        }
        super.onPause()
    }

    private fun registryGame(): Game? = intent.getSerializableExtra("cartdeck.game") as? Game

    private fun gpuReport(): String =
        runCatching { nativeGetGpuReport() }.getOrDefault("GPU report unavailable in previous engine")

    private fun presentationContract(): String =
        engine.properties.getProperty("cartdeck.presentation", "legacy acquired image")

    /** Sampled only when a user explicitly copies a report or requests recovery. */
    private fun hostPerformanceSnapshot(): String {
        val wallMs = (android.os.SystemClock.elapsedRealtime() - sessionStartedElapsedMs).coerceAtLeast(0L)
        val cpuMs = (android.os.Process.getElapsedCpuTime() - sessionStartedCpuMs).coerceAtLeast(0L)
        val pssKib = runCatching { android.os.Debug.getPss() }.getOrDefault(-1L)
        return "xbox_host_perf_schema=1 scope=PROCESS wall_ms=$wallMs cpu_ms=$cpuMs " +
            "pss_kib=$pssKib native_fps=UNAVAILABLE guest_simulation_rate=UNAVAILABLE " +
            "gpu_execution_time=UNAVAILABLE scene_integrity=UNVERIFIED"
    }

    private fun diagnosticReport(
        reason: String,
        capturedGpuReport: String? = null,
    ): String {
        var safeReason = reason.take(2000).replace(filesDir.absolutePath, "[app storage]")
        listOf(disc, intent.getStringExtra("cartdeck.gameUri"), intent.getStringExtra("cartdeck.gameTitle"))
            .filterNotNull().filter { it.isNotBlank() }.forEach { safeReason = safeReason.replace(it, "[content]") }
        viewportAudit.observe(mSurface?.width ?: 0, mSurface?.height ?: 0)
        return "Xbox launch: $safeReason\n" +
            gameplayControllers.report("Xbox", "ready=$ready mask=${gameplayControllers.mask}") + "\n" +
            "Engine: ${engine.id}\n" +
            "Device: ${android.os.Build.MODEL}; Android ${android.os.Build.VERSION.SDK_INT}\n" +
            "Stage: ${watchdog.stage}; guest frame presented: ${watchdog.presented}\n" +
            "Native failure category: ${nativeGetFatalKind()}\n" +
            "${hostPerformanceSnapshot()}\n" +
            "${capturedGpuReport ?: gpuReport()}\n" +
            "Presentation probe: ${presentationContract()}\n" +
            "${viewportAudit.summary()}\n" +
            "$surfacePixelReport\n" +
            "HDD and saves retained. No automatic relaunch was attempted."
    }

    private fun copyDiagnosticSnapshot(capturedGpuReport: String? = null) {
        val report = diagnosticReport("Manual diagnostic snapshot; not an engine failure", capturedGpuReport)
        runCatching { File(filesDir, "native/xbox/last-launch-report.txt").writeText(report) }
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("CARTDECK Xbox diagnostic", report))
        android.widget.Toast.makeText(this, "Engine/GPU report copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    /** One explicit debug action; no continuous readback or image file export. */
    private fun requestPixelStageProbe() {
        if (!BuildConfig.DEBUG || pixelProbeRequested || leaving) return
        if (engine.properties.getProperty("cartdeck.pixelProbe") != "async-edges-outer-inner-v1") return
        pixelProbeRequested = true
        surfacePixelReport = "surface_pixel_probe=requested"
        if (runCatching { nativeRequestPixelProbe() }.isFailure) {
            surfacePixelReport = "surface_pixel_probe=native probe unavailable in this engine"
            copyDiagnosticSnapshot()
            return
        }
        pixelCapture = XboxPixelProbeCapture()
        pixelCaptureStarted = android.os.SystemClock.elapsedRealtime()
        closeMenu() // Resume the same guest before the existing bounded probe.
        main.post(finishPixelCapture)
        main.postDelayed({ captureSurfacePixels() }, 1800)
    }

    private fun captureSurfacePixels() {
        if (leaving || isFinishing || paused || pixelCapture == null) return
        val surface = mSurface
        if (Build.VERSION.SDK_INT < 24 || surface == null || !surface.holder.surface.isValid) {
            surfacePixelReport = "surface_pixel_probe=surface unavailable"
            pixelCapture?.surfaceResult(false)
            return
        }
        val visible = android.graphics.Rect()
        val clipped = surface.getGlobalVisibleRect(visible)
        val overlay = controlOverlay
        val layers =
            "surface=${surface.width}x${surface.height} shown=${surface.isShown} " +
                "alpha=${surface.alpha} z=${surface.z} visible=$clipped:$visible; " +
                "controls=${overlay?.width}x${overlay?.height} alpha=${overlay?.alpha} opaque=${overlay?.isOpaque}"
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        var completed = false
        main.postDelayed({
            if (!completed && !leaving) {
                completed = true
                if (pixelCapture?.surfaceResult(false) == true) {
                    surfacePixelReport = "surface_pixel_probe=callback timeout; $layers"
                }
            }
        }, 3000)
        try {
            PixelCopy.request(surface, bitmap, { result ->
                try {
                    if (completed || pixelCapture?.surfaceResult(result == PixelCopy.SUCCESS) != true) return@request
                    completed = true
                    surfacePixelReport =
                        if (result == PixelCopy.SUCCESS) {
                            val pixels = IntArray(32 * 32)
                            bitmap.getPixels(pixels, 0, 32, 0, 0, 32, 32)
                            "surface_pixel_probe={${FramePixelSummary.argb(pixels)}}; $layers"
                        } else {
                            "surface_pixel_probe=PixelCopy result $result; $layers"
                        }
                } finally {
                    bitmap.recycle()
                }
            }, main)
        } catch (error: Exception) {
            completed = true
            bitmap.recycle()
            if (pixelCapture?.surfaceResult(false) == true) {
                surfacePixelReport = "surface_pixel_probe=request unavailable; $layers"
            }
        }
    }

    private fun cancelPixelCapture() {
        pixelCapture?.cancel()
        if (pixelCapture != null) surfacePixelReport += "\ncapture_status=CANCELED"
        pixelCapture = null
        main.removeCallbacks(finishPixelCapture)
    }

    private fun showFailure(reason: String) {
        cancelPixelCapture()
        val failedGame = registryGame()
        failedGame?.let { game ->
            runCatching { EngineSelectionPreferences(applicationContext).recordFailure(game, watchdog.stage) }
        }
        menuOpen = false
        val report = diagnosticReport(reason)
        runCatching { File(filesDir, "native/xbox/last-launch-report.txt").writeText(report) }
        val supportReport =
            SessionDiagnostics.persistFailureReport(
                this,
                SessionDiagnostics.failureReport(
                    context = this,
                    title = failedGame?.displayName() ?: "Xbox",
                    system = "Xbox",
                    requestedEngine = "Haku-X",
                    failureReason = reason,
                    launchStage = watchdog.stage,
                    diagnostic = report,
                    game = failedGame,
                ),
            )
        android.util.Log.e("CARTDECK-Xbox", report)
        val canRollback =
            runCatching { XboxEngineStore(File(filesDir, "native-engines/xbox")).canRollback() }.getOrDefault(false)
        val actions =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                val pad = (16 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
                addView(
                    android.widget.TextView(context).apply {
                        text = report
                    },
                )
                addView(
                    android.widget.Button(context).apply {
                        text = "Report a Problem"
                        setOnClickListener {
                            startActivity(
                                com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(
                                    this@NativeCoreActivity,
                                    supportReport,
                                    failedGame,
                                ),
                            )
                        }
                    },
                )
            }
        val scroll = android.widget.ScrollView(this).apply { addView(actions) }
        recoveryDialog =
            AlertDialog.Builder(this)
                .setTitle(if (watchdog.presented) "CARTDECK · Xbox stopped" else "CARTDECK · Xbox not launched")
                .setView(scroll)
                .setCancelable(false)
                .setNeutralButton("Copy report") { _, _ ->
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("CARTDECK Xbox launch", report))
                    showFailure(reason)
                }
                .setNegativeButton("Previous engine") { _, _ -> rollbackEngine() }
                .setPositiveButton("Return to shelf") { _, _ -> leave(report) }
                .show()
        syncPause()
        recoveryDialog?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = canRollback
    }

    private fun syncPause() {
        if (paused || menuShowing || leaving) {
            gemStats.reset()
            lastGemStatsPoll = 0L
        }
        if (!ready) return
        pauseGate.transition(!paused, menuOpen, recoveryDialog?.isShowing == true, leaving)?.let { shouldPause ->
            val outcome =
                menuHost.dispatch(
                    if (shouldPause) GameplayMenuCommand.PAUSE else GameplayMenuCommand.RESUME,
                )
            if (shouldPause) {
                menuPauseFeedback = outcome.menuFeedback()
            } else {
                val failure = outcome.resumeFailureFeedback()
                if (failure != null && !leaving) {
                    // Keep the same guest session visible for retry or recovery.
                    menuPauseFeedback = failure
                    menuOpen = true
                    pauseGate.retryResumeAfterFailure()
                }
            }
        }
    }

    private fun showMenu() {
        if (!ready || leaving || menuShowing) return
        releaseTouch()
        routers.forEach { it.clear() }
        physicalMapping.cancelInput()
        pads.forEach { it.clear() }
        sendHardware()
        captureMappingTarget = null
        menuOpen = true
        syncPause()
    }

    private fun loadTriggerPressure() {
        val pressure = TriggerPressureSettings(this, registryGame()?.cartridgeId, TriggerPressureSettings.Host.HAKUX)
        val left = pressure.limit(KeyEvent.KEYCODE_BUTTON_L2)
        val right = pressure.limit(KeyEvent.KEYCODE_BUTTON_R2)
        touch.setTriggerLimits(left.touch, right.touch, left.modifier, right.modifier)
        pads.forEach { it.setTriggerLimits(left.physical, right.physical, left.modifier, right.modifier) }
    }

    private fun closeMenu() {
        companionState.consult = false
        XboxOrientation.apply(this)
        nativeMappingDraft?.cancel()
        mappingCaptureEdge.clear()
        mappingProbe.clear()
        mappingRevision++
        if (!menuOpen) return
        loadTriggerPressure()
        captureMappingTarget = null
        menuOpen = false
        syncPause()
    }

    private fun rollbackEngine() {
        val store = XboxEngineStore(File(filesDir, "native-engines/xbox"))
        if (!store.rollback()) return
        // Resume in a fresh process; do not load a second FEX runtime in this process.
        startActivity(
            Intent(this, XboxRelaunchActivity::class.java).putExtras(intent)
                .putExtra("cartdeck.relaunch", false)
                .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT),
        )
        leave(forwarded = true)
    }

    @Deprecated("Android back opens the CARTDECK pause menu")
    override fun onBackPressed() {
        onBackPressedDispatcher.onBackPressed()
    }

    private val backEdge = ControllerMenuEdge()
    private val menuEdge = ControllerMenuEdge()

    private fun referenceButtons(
        device: android.view.InputDevice?,
        cartridge: String,
    ): Map<String, String> {
        val shared =
            device != null && (
                physicalMapping.hasCanonicalBinding(device, cartridgeOnly = true) ||
                    (!xboxBindings.hasCustom(device, cartridge) && physicalMapping.hasCanonicalBinding(device))
            )
        val outputs =
            XboxButtonBindingStore.editableKeys.groupBy { source ->
                if (shared && device != null) {
                    physicalMapping.referenceKey(device, source)
                } else {
                    xboxBindings.output(device, source, cartridge)
                }
            }

        fun label(code: Int) = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_")
        return listOf(
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
        ).associate { key ->
            label(key) to (outputs[key]?.firstOrNull()?.let(::label) ?: "Unbound")
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!ready) return super.dispatchKeyEvent(event)
        if (physicalMapping.shortcut(event, {
                if (menuOpen) closeMenu() else showMenu()
            }, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (menuOpen && physicalMapping.captureKey(event)) return true
        val systemBack =
            event.keyCode == KeyEvent.KEYCODE_BACK &&
                !ControllerHardwareProfile.isGamepadBack(event)
        if (systemBack || event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE || event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (menuEdge.handle(event)) {
                if (awaitingFirstFrame && startupFailure == null) {
                    leave()
                    return true
                }
                if (menuOpen) {
                    if (systemBack && captureMappingTarget != null) {
                        captureMappingTarget = null
                        mappingCaptureEdge.clear()
                    } else if (systemBack) {
                        onBackPressedDispatcher.onBackPressed()
                    } else {
                        closeMenu()
                    }
                } else {
                    showMenu()
                }
            }
            return true
        }
        if (awaitingFirstFrame && !menuOpen && startupFailure == null) {
            return controlOverlay?.dispatchKeyEvent(event) ?: super.dispatchKeyEvent(event)
        }
        if (menuOpen && event.device?.let(ControllerHardwareProfile::isGameplayPad) == true) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                lastPhysicalInput = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_BUTTON_")
            }
            mappingProbe.key(event.keyCode, event.action == KeyEvent.ACTION_DOWN)
            lastPhysicalInput = "${mappingProbe.lastEvent}; held: ${mappingProbe.held.joinToString(" + ")}"
            val requested = captureMappingTarget
            if (requested != null) {
                if (event.isCanceled) {
                    captureMappingTarget = null
                    mappingCaptureEdge.clear()
                    mappingProbe.clear()
                } else if (event.deviceId == nativeMappingDevice?.id &&
                    event.keyCode in XboxButtonBindingStore.editableKeys && mappingCaptureEdge.handle(event)
                ) {
                    nativeMappingDraft?.assign(event.keyCode, requested)
                    mappingRevision++
                    captureMappingTarget = null
                }
                return true
            }
        }

        if (menuShowing || paused || leaving) {
            if (menuOpen) {
                if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
                    if (backEdge.handle(event)) onBackPressedDispatcher.onBackPressed()
                } else {
                    val routed =
                        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                            KeyEvent(
                                event.downTime,
                                event.eventTime,
                                event.action,
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                event.repeatCount,
                            )
                        } else {
                            event
                        }
                    controlOverlay?.dispatchKeyEvent(routed)
                }
            }
            return true
        }
        if (event.device?.let(ControllerHardwareProfile::isGameplayPad) == true &&
            (controllerDevices.none { it.id == event.deviceId } || gameplayControllers.port(event.deviceId) == null)
        ) {
            return true
        }
        val port = gameplayControllers.port(event.deviceId) ?: 0
        val source = ControllerHardwareProfile.normalizeBindableKey(event)
        if (event.isCanceled) {
            routers[port].clear()
            pads[port].clear()
            sendHardware(port)
            return true
        }
        val hardware = pads[port]
        if (translateHardware(event, port))return true
        if (event.device?.let(ControllerHardwareProfile::isGameplayPad) == true &&
            source in XboxButtonBindingStore.editableKeys
        ) {
            val cartridge = registryGame()?.fileUri?.toString()
            val useShared =
                physicalMapping.hasCanonicalBinding(event.device, cartridgeOnly = true) ||
                    (
                        !xboxBindings.hasCustom(event.device, cartridge) &&
                            physicalMapping.hasCanonicalBinding(event.device)
                    )
            val mapped =
                if (useShared) {
                    physicalMapping.gameplayKey(event)
                } else {
                    xboxBindings.output(event.device, source, cartridge)
                }
            val emitted =
                routers[port].route(
                    event.deviceId,
                    source,
                    event.action == KeyEvent.ACTION_DOWN,
                    mapped,
                )
            if (emitted != null && hardware.key(emitted.first, emitted.second)) sendHardware(port)
            return true
        }
        if (hardware.key(source, event.action == KeyEvent.ACTION_DOWN)) {
            sendHardware(port)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun translateHardware(
        event: android.view.InputEvent,
        port: Int,
    ): Boolean {
        if (!physicalMapping.hasCanonicalBinding(event.device, true) &&
            xboxBindings.hasCustom(event.device, registryGame()?.fileUri?.toString())
        ) {
            return false
        }
        if (!physicalMapping.translate(event, pads[port]))return false
        sendHardware(port)
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (menuOpen) physicalMapping.observeMotion(event)
        if (menuOpen && event.deviceId == nativeMappingDevice?.id) {
            event.device?.motionRanges?.forEach { mappingProbe.axis(it.axis, event.getAxisValue(it.axis)) }
            lastPhysicalInput =
                mappingProbe.axes.entries.joinToString { (axis, value) ->
                    "${MotionEvent.axisToString(axis)}=${value.value} [${value.minimum}, ${value.maximum}]"
                }
        }
        if (menuShowing || paused || leaving) return true
        if (event.device?.let(ControllerHardwareProfile::isGameplayPad) == true &&
            (controllerDevices.none { it.id == event.deviceId } || gameplayControllers.port(event.deviceId) == null)
        ) {
            return true
        }
        val port = gameplayControllers.port(event.deviceId) ?: 0
        val hardware = pads[port]
        if (ready && event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) &&
            event.device?.let(ControllerHardwareProfile::isGameplayPad) == true
        ) {
            if (translateHardware(event, port))return true
            hardware.motion({ axis -> physicalMapping.axis(event, axis) }, event.device)
            sendHardware(port)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun onTouchInput(events: List<InputEvent>) {
        if (!ready || leaving || paused || menuShowing) return
        events.forEach { event ->
            if (menuShowing) return@forEach
            when (event) {
                is InputEvent.Button -> {
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!event.pressed) showMenu()
                    } else if (!pivotGate.setSource(event.id, "native-touch", event.pressed)) {
                        touch.key(event.id, event.pressed)
                    }
                }
                is InputEvent.DiscreteDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
                is InputEvent.ContinuousDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
            }
        }
        sendTouch()
    }

    private fun releaseTouch() {
        pivotGate.clear()
        touch.clear()
        if (ready) sendTouch()
    }

    private fun sendTouch() {
        var faceMask = 0
        for (index in 0..5) if (((touch.analog ushr (index * 8)) and 255) != 0L) faceMask = faceMask or (1 shl index)
        nativeSetOverlayPad(
            touch.buttons,
            faceMask,
            touch.lx / 32767f,
            -touch.ly / 32767f,
            touch.rx / 32767f,
            -touch.ry / 32767f,
            ((touch.analog ushr 48) and 255) / 255f,
            ((touch.analog ushr 56) and 255) / 255f,
        )
    }

    private fun sendHardware() = pads.indices.forEach { sendHardware(it) }

    private fun sendHardware(port: Int) {
        val hardware = pads[port]
        nativeSetPad(
            port,
            hardware.buttons,
            hardware.analog,
            hardware.lx,
            hardware.ly,
            hardware.rx,
            hardware.ry,
        )
    }

    private var restartRequested = false

    private fun leave(
        error: String? = null,
        forwarded: Boolean = false,
    ) {
        if (leaving) return
        leaving = true
        gameplayAudio.close()
        EngineShutdownDeadline.arm(applicationContext)
        syncPause()
        main.removeCallbacksAndMessages(null)
        if (!forwarded) {
            val result =
                Intent()
                    .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, intent.getSerializableExtra("cartdeck.game"))
                    .putExtra(
                        BaseGameActivity.PLAY_GAME_RESULT_LEANBACK,
                        intent.getBooleanExtra("cartdeck.leanback", false),
                    )
                    .putExtra(
                        BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION,
                        android.os.SystemClock.elapsedRealtime() -
                            intent.getLongExtra(
                                "cartdeck.startTime", android.os.SystemClock.elapsedRealtime(),
                            ),
                    )
            if (error == null) {
                setResult(Activity.RESULT_OK, result.putExtra("cartdeck.reopen", restartRequested))
            } else {
                setResult(
                    BaseGameActivity.RESULT_ERROR,
                    result.putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, error),
                )
            }
        }
        finish()
    }

    override fun finish() {
        if (!leaving) {
            leave(startupFailure?.message ?: "The Xbox native runtime stopped unexpectedly")
        } else {
            super.finish()
        }
    }

    override fun onDestroy() {
        gameplayAudio.close()
        gameplayControllers.stop()
        routers.forEach { it.clear() }
        main.removeCallbacksAndMessages(null)
        releaseTouch()
        // SDL sends QUIT; upstream currently terminates its dedicated process rather than draining the core thread.
        super.onDestroy()
        // Upstream FEX/native state is single-run. Never kill CARTDECK's library process.
        Process.killProcess(Process.myPid())
    }

    companion object {
        @JvmStatic external fun nativeGetFatal(): String?

        @JvmStatic external fun nativeGetFatalKind(): Int

        @JvmStatic external fun nativeGetFrameShown(): Boolean

        @JvmStatic external fun nativeGetBootState(): Int

        @JvmStatic external fun nativeGetGpuReport(): String

        @JvmStatic external fun nativeRequestPixelProbe()

        @JvmStatic external fun nativeGetRelaunch(): Boolean

        @JvmStatic external fun nativeGetQuit(): Boolean

        @JvmStatic external fun nativeSetPads(mask: Int)

        @JvmStatic external fun nativeSetPaused(paused: Boolean)

        @JvmStatic external fun nativeSetOverlayPad(
            buttons: Int,
            analogMask: Int,
            lx: Float,
            ly: Float,
            rx: Float,
            ry: Float,
            lt: Float,
            rt: Float,
        )

        @JvmStatic external fun nativeSetPad(
            player: Int,
            buttons: Int,
            analog: Long,
            lx: Int,
            ly: Int,
            rx: Int,
            ry: Int,
        )
    }
}
