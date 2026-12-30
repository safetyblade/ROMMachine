package com.swordfish.lemuroid.app.debug
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.game.NativeRendererAudit
import com.swordfish.lemuroid.app.mobile.feature.game.NativeViewportPolicy
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcLayout
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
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
import com.swordfish.lemuroid.app.shared.cartvault.CemuBaseEvidence
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.cartvault.NativeAddonStore
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.GameplayAudio
import com.swordfish.lemuroid.app.shared.game.GameplayAudioFocus
import com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.NativeReportCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeRuntimeEvidence
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuContent
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuEngine
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuLaunchStatus
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuPad
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuStorage
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuViewport
import com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360Pad
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Opt-in in-app Cemu host. The ordinary APK cannot select or launch this debug process. */
class WiiuVulkanRuntimeProbeActivity : ComponentActivity(), SurfaceHolder.Callback, AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !menuOpen
    private val companionState = com.swordfish.lemuroid.app.mobile.feature.main.CompanionState()
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { game },
            { renderSurface },
            { loaded && started && !menuOpen && hostForeground && !leaving },
        )
    }

    private lateinit var renderSurface: SurfaceView
    private var game: Game? = null
    private var selection: XboxEngineStore.Selection? = null
    private var media: File? = null
    private var sandbox: File? = null
    private var loaded = false
    private var started = false
    private var hostForeground = false
    private val preparation = com.swordfish.lemuroid.app.shared.game.LaunchPreparation()
    private var leaving = false
    private var failed = false
    private var vmThread: Thread? = null
    private var beforeMenu: String? = null
    private var menuOpen by mutableStateOf(false)
    private val gemStats by lazy {
        com.swordfish.lemuroid.app.gemrating.GemNativeStatsTracker(this, lifecycleScope)
    }
    private val audioSettings by lazy { GameplayAudioSettings(this) }
    private val audioFocus by lazy { GameplayAudioFocus(this, ::applyFocusedAudio) }
    private val audioSession = android.os.SystemClock.elapsedRealtimeNanos().coerceAtLeast(1)
    private var gameplayAudio by mutableStateOf(GameplayAudio())
    private var audioControlAvailable by mutableStateOf(false)
    private val pauseGate = GameMenuPauseGate()
    private val menuHost by lazy {
        GameplayMenuHostAdapter(
            GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.CEMU),
            pause = { nativePause(true) },
            resume = { nativePause(false) },
        )
    }
    private var menuPauseFeedback by mutableStateOf("Menu open. Engine pause is not confirmed.")
    private val viewportAudit = NativeRendererAudit.Tracker(NativeViewportPolicy.Host.CEMU)
    private var physicalConnected by mutableStateOf(false)
    private var proController by mutableStateOf(false)
    private var frameAspect by mutableStateOf(NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.CEMU))
    private var message by mutableStateOf("Preparing Wii U content…")
    private var showLoadingScreen by mutableStateOf(true)
    private var presentationRecorded = false
    private var loadedCoreSha256 = "UNVERIFIED"
    private var report = "WIIU_PREPARING; gameplay=UNVERIFIED"
    private val reportCheckpoint = NativeReportCheckpoint()
    private var gamePadPointerId: Int? = null
    private var appliedControllerDevice: Int? = null
    private var screenSelection by mutableStateOf(WiiuScreenSelection())
    private var presentedScreens by mutableStateOf(0)
    private val touch = XboxPadState()
    private val pivotGate =
        PivotArcHeldInputGate { action, code ->
            touch.key(WiiuPad.touchKey(code), action == KeyEvent.ACTION_DOWN)
            sendInput()
        }
    private val motionArc =
        MotionArcNativeSession(
            pivotGate,
            canBegin = {
                loaded && started && hostForeground && !menuOpen && !leaving && !failed &&
                    appliedControllerDevice == if (proController) 513 else 1
            },
        ) { stick, x, down ->
            val source =
                if (stick == MotionArcCapabilityRegistry.Stick.LEFT) {
                    ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK
                } else {
                    ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK
                }
            touch.direction(source, x, -down)
            sendInput()
        }

    init {
        pivotGate.onNeutralized = motionArc::gateCleared
    }

    private val pads = Array(4) { XboxPadState() }
    private val hardware get() = pads[0]
    private val grip = XboxPadState()
    private val gripSlots = mutableMapOf<Int, Set<Int>>()
    private val presence by lazy { GameplayControllerPresence(this, maxPorts = 4) }

    // Reuse the established Nintendo Classic controls without changing Wii preferences.
    private val settings by lazy {
        TouchControllerSettingsManager(getSharedPreferences("wiiu-controller-layout", MODE_PRIVATE))
    }

    private external fun nativeRun(
        surface: Surface,
        sandbox: String,
        game: String,
        maxFrames: Int,
        coreLibrary: String,
        mediaDirectory: String,
    ): String

    private external fun nativeSurface(surface: Surface?)

    private external fun nativeResolution(choice: Int)

    private external fun nativePrepare()

    private external fun nativeGameplayAudio(
        session: Long,
        percent: Int,
        begin: Boolean,
    ): Boolean

    private external fun nativeStop()

    private external fun nativePause(paused: Boolean)

    private external fun nativeReport(): String

    private external fun nativeController(pro: Boolean)

    private external fun nativeToggleScreen()

    private external fun nativeButton(
        retroId: Int,
        down: Boolean,
    )

    private external fun nativeAxis(
        axis: Int,
        value: Int,
    )

    private external fun nativePointer(
        x: Int,
        y: Int,
        down: Boolean,
    )

    private val importResources =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                lifecycleScope.launch {
                    if (started && !failed) {
                        message = "Import resources after a failed launch, then reopen from Shelf."
                        return@launch
                    }
                    val job = coroutineContext
                    runCatching {
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.game.wiiu.WiiuResources.import(
                                this@WiiuVulkanRuntimeProbeActivity,
                                uri,
                                requireNotNull(sandbox),
                            ) { job.ensureActive() }
                        }
                    }.onSuccess { message = "User resources imported. Return to Shelf and reopen this cartridge." }
                        .onFailure { message = "Resource import failed. Cartridge NAND and game saves were retained." }
                }
            }
        }

    private val importKeys =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                lifecycleScope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val root = requireNotNull(sandbox)
                            val target = File(root, "system/Cemu/keys.txt")
                            check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
                            val bytes =
                                contentResolver.openInputStream(uri)?.use { input ->
                                    val output = java.io.ByteArrayOutputStream()
                                    val buffer = ByteArray(8192)
                                    while (output.size() <= 1024 * 1024) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        output.write(buffer, 0, count)
                                    }
                                    output.toByteArray()
                                }
                                    ?: error("Cannot read the selected key file")
                            check(
                                bytes.isNotEmpty() && bytes.size <= 1024 * 1024,
                            ) { "The selected key file is empty or too large" }
                            val pending = File(target.parentFile, ".keys.pending")
                            FileOutputStream(pending).use {
                                it.write(bytes)
                                it.fd.sync()
                            }
                            check(pending.renameTo(target)) { "Cannot store Wii U keys" }
                        }
                    }.onSuccess { message = "User keys imported. Return to Shelf and reopen this cartridge." }
                        .onFailure { message = "Key import failed. Existing game saves were retained." }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeControllerMenuEdges(this, menuEdge)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        game = intent.getSerializableExtra("cartdeck.game") as? Game
        proController = getSharedPreferences("wiiu-runtime", MODE_PRIVATE).getBoolean("pro.${game?.cartridgeId}", false)
        renderSurface = SurfaceView(this).also { it.holder.addCallback(this) }
        renderSurface.setOnTouchListener { view, event ->
            if (!loaded || !started || !hostForeground || menuOpen || leaving ||
                screenSelection.target != 0 || proController ||
                appliedControllerDevice != 1 || presentedScreens and 2 == 0
            ) {
                return@setOnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    clearGamePadPointer()
                    val point = WiiuViewport.pointer(event.x, event.y, view.width, view.height, frameAspect)
                    if (!point.inside) return@setOnTouchListener false
                    gamePadPointerId = event.getPointerId(0)
                    nativePointer(point.x, point.y, true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = gamePadPointerId?.let(event::findPointerIndex) ?: -1
                    if (index < 0) {
                        clearGamePadPointer()
                    } else {
                        val point =
                            WiiuViewport.pointer(
                                event.getX(index),
                                event.getY(index),
                                view.width,
                                view.height,
                                frameAspect,
                            )
                        if (point.inside) nativePointer(point.x, point.y, true) else clearGamePadPointer()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> clearGamePadPointer()
                MotionEvent.ACTION_POINTER_UP -> {
                    if (gamePadPointerId == event.getPointerId(event.actionIndex)) clearGamePadPointer()
                }
            }
            if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
            true
        }
        val root = FrameLayout(this)
        root.addView(renderSurface, FrameLayout.LayoutParams(-1, -1))
        root.addView(
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                            this@WiiuVulkanRuntimeProbeActivity,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            val play: @androidx.compose.runtime.Composable () -> Unit = {
                                XboxGameControls(
                                    ::touchInput,
                                    settings,
                                    TouchControllerID.WII_CLASSIC,
                                    pivotSystem = SystemID.WII_U,
                                    pivotGate = pivotGate,
                                    onTogglePivotHold = { code ->
                                        if (loaded && started && !menuOpen && hostForeground && !leaving) {
                                            pivotGate.toggleHold(code)
                                        }
                                    },
                                    physicalControllerConnected = physicalConnected,
                                    combinedDisplay = presentedScreens == 3,
                                    presentationAspect =
                                    frameAspect,
                                    game = game,
                                    canUseGrip = { loaded && started && !menuOpen && hostForeground && !leaving },
                                    onGripMenu = ::openMenu,
                                    wiiuPro = proController,
                                    nativeMotionArc = motionArc,
                                    nativeMotionArcHost = MotionArcCapabilityRegistry.cemuHost(proController),
                                ) { viewport ->
                                    viewportAudit.request(viewport.width(), viewport.height())
                                    if (viewport.width() > 0 && viewport.height() > 0) {
                                        val old = renderSurface.layoutParams as FrameLayout.LayoutParams
                                        if (old.width != viewport.width() || old.height != viewport.height() ||
                                            old.leftMargin != viewport.left || old.topMargin != viewport.top
                                        ) {
                                            clearGamePadPointer()
                                            renderSurface.layoutParams =
                                                FrameLayout.LayoutParams(viewport.width(), viewport.height()).apply {
                                                    leftMargin = viewport.left
                                                    topMargin = viewport.top
                                                }
                                        }
                                    }
                                }
                            }
                            val current = game
                            if (current == null) {
                                play()
                            } else {
                                com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay(
                                    current,
                                    companionState,
                                    enabled =
                                        com.swordfish.lemuroid.app.mobile.feature.main.eligible(
                                            this@WiiuVulkanRuntimeProbeActivity,
                                            current,
                                        ),
                                    combinedScreens = presentedScreens == 3,
                                    play = play,
                                    open = {
                                        companionState.consult = true
                                        openMenu()
                                    },
                                )
                            }
                            if (!menuOpen && showLoadingScreen && !failed) {
                                CartdeckLoadingScreen(message, title = game?.displayName(), onCancel = {
                                    leave()
                                }, cancelling = preparation.cancelling.collectAsState().value)
                            }
                            if (menuOpen) {
                                XboxGameMenu(
                                    screenOptions = {
                                        androidx.compose.material3.Text("Current output · ${presentedScreenLabel()}")
                                        if (screenSelection.unavailable) {
                                            androidx.compose.material3.Text(
                                                "Screen switch unavailable. Retry after gameplay resumes.",
                                            )
                                        } else if (screenSelection.target != 0) {
                                            androidx.compose.material3.Text("Pending · resume to apply")
                                        }
                                        for ((index, label) in listOf(
                                            "TV screen",
                                            "GamePad screen",
                                            "Both screens",
                                        ).withIndex()) {
                                            val mask = index + 1
                                            val status =
                                                when (mask) {
                                                    screenSelection.target -> " · requested"
                                                    presentedScreens -> " · applied"
                                                    else -> ""
                                                }
                                            GameMenuLink(label + status) {
                                                clearGamePadPointer()
                                                screenSelection = WiiuScreenSelection(mask)
                                            }
                                        }
                                    },
                                    openCompanion = companionState.consult,
                                    onPin = {
                                        companionState.reference = it
                                        companionState.hidden = false
                                    },
                                    game = game,
                                    title = game?.displayName() ?: "Wii U",
                                    engineInfo = selection?.id ?: "Engine unavailable",
                                    capabilities =
                                        XboxMenuCapabilities(
                                            false,
                                            false,
                                            selection != null && WiiuEngine.store(filesDir).canRollback(),
                                        ),
                                    pauseFeedback = menuPauseFeedback,
                                    canResume = !failed && !leaving,
                                    onResume = ::closeMenu,
                                    onRestart = {
                                        restartRequested = true
                                        leave()
                                    },
                                    onReturnToShelf = ::leave,
                                    supportDiagnostic = {
                                        if (loaded && started) report = engineReport(nativeReport())
                                        report + "\n" + viewportAudit.summary()
                                    },
                                    onCopyReport = ::copyReport,
                                    onProbe = {},
                                    onPreviousEngine = { if (WiiuEngine.store(filesDir).rollback()) leave() },
                                    console = "Wii U",
                                    audio =
                                        if (audioControlAvailable && game != null && !failed && !leaving) {
                                            {
                                                GameplayAudioPanel(
                                                    gameplayAudio,
                                                    system = SystemID.WII_U,
                                                    onChange = ::updateGameplayAudio,
                                                    onReset = { updateGameplayAudio(null) },
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    storageHelp =
                                        message.ifEmpty {
                                            "Saves persist in this cartridge's NAND. " +
                                                "Resume uses in-game saves; save states are unavailable."
                                        },
                                ) {
                                    val controllerLabel =
                                        if (proController) "Pro Controller" else "GamePad"
                                    GameMenuLink("Controller: $controllerLabel (next frame)") {
                                        releaseInput()
                                        clearGamePadPointer()
                                        proController = !proController
                                        getSharedPreferences(
                                            "wiiu-runtime",
                                            MODE_PRIVATE,
                                        ).edit().putBoolean("pro.${game?.cartridgeId}", proController).apply()
                                        if (loaded) nativeController(proController)
                                    }
                                    GameMenuLink(
                                        "Import user-owned Cemu resources folder",
                                    ) { importResources.launch(null) }
                                    GameMenuLink(
                                        "Import user-owned keys.txt for next launch",
                                    ) { importKeys.launch(arrayOf("*/*")) }
                                    XboxMenuControls(
                                        settings,
                                        TouchControllerID.WII_CLASSIC,
                                        physicalMapping = { physicalMapping.Panel() },
                                        motionArcHost = MotionArcCapabilityRegistry.cemuHost(proController),
                                        game = game,
                                    ) { orientation, edited ->
                                        lifecycleScope.launch {
                                            settings.storeSettings(
                                                TouchControllerID.WII_CLASSIC,
                                                orientation,
                                                edited,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            FrameLayout.LayoutParams(-1, -1),
        )
        setContentView(root)
        gameplayCapture.mount()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Compose handles Back within a submenu. This is the Activity
                    // fallback for opening or dismissing the top-level menu.
                    if (showLoadingScreen) {
                        leave()
                    } else if (menuOpen) {
                        closeMenu()
                    } else {
                        openMenu()
                    }
                }
            },
        )
        preparation.start(lifecycleScope) launch@{
            try {
                GameProcessLock.acquireExclusive(this@WiiuVulkanRuntimeProbeActivity)
                check(!NativeAddonStore(applicationContext).pending("cemu")) {
                    "Recover interrupted Cemu content management from CARTVAULT first."
                }
                val current = requireNotNull(game) { "Open a Wii U cartridge from the shelf" }
                val job = coroutineContext
                val prepared =
                    withContext(Dispatchers.IO) {
                        val data = WiiuStorage.cartridgeRoot(filesDir, current.cartridgeId)
                        sandbox = data
                        val engine = WiiuEngine.install(this@WiiuVulkanRuntimeProbeActivity)
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        engine.core.inputStream().use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                digest.update(buffer, 0, count)
                            }
                        }
                        loadedCoreSha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                        check(loadedCoreSha256 == engine.properties.getProperty("core.sha256")) {
                            "Selected Cemu engine checksum mismatch; saves retained"
                        }
                        SessionDiagnostics.selectedEngine(
                            applicationContext,
                            "Cemu Vulkan",
                            engine.id,
                            loadedCoreSha256,
                            engine.properties.getProperty("native.build_id"),
                        )
                        check(data.isDirectory || data.mkdirs())
                        val image =
                            WiiuContent.stage(
                                this@WiiuVulkanRuntimeProbeActivity,
                                Uri.parse(current.fileUri),
                                current.cartridgeId,
                            ) {
                                job.ensureActive()
                            }
                        Triple(engine, data, image)
                    }
                selection = prepared.first
                sandbox = prepared.second
                media = prepared.third
                com.swordfish.lemuroid.app.shared.game.NativeSessionJournal.begin(
                    this@WiiuVulkanRuntimeProbeActivity,
                    "Wii U",
                    prepared.second,
                )
                System.load(File(prepared.first.directory, WiiuEngine.HOST).absolutePath)
                loaded = true
                startIfReady()
                var recordedBaseIdentity = false
                while (!leaving) {
                    if (loaded && started) {
                        report = engineReport(nativeReport())
                        val applied =
                            report.lineSequence()
                                .firstOrNull { it.startsWith("controller_device_applied=") }
                                ?.substringAfter('=')?.toIntOrNull()
                        val screens =
                            report.lineSequence().firstOrNull { it.startsWith("presented_screens=") }
                                ?.substringAfter('=')?.toIntOrNull()?.takeIf { it in 0..3 } ?: 0
                        if (presentedScreens != screens) {
                            clearGamePadPointer()
                            presentedScreens = screens
                        }
                        if (screenSelection.target != 0 && !menuOpen && loaded && started && hostForeground) {
                            val settled = report.contains("screen_switch_pending=0")
                            screenSelection =
                                screenSelection.observe(if (settled) screens else 0) {
                                    clearGamePadPointer()
                                    nativeToggleScreen()
                                }
                            if (screenSelection.target == 0) {
                                val feedback =
                                    if (screenSelection.unavailable) {
                                        "Screen switch unavailable · ${presentedScreenLabel()}"
                                    } else {
                                        "Applied · ${presentedScreenLabel()}"
                                    }
                                android.widget.Toast.makeText(
                                    this@WiiuVulkanRuntimeProbeActivity,
                                    feedback,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        if (appliedControllerDevice != applied) {
                            clearGamePadPointer()
                            appliedControllerDevice = applied
                        }
                        if (menuOpen && report.contains("session_state=paused") &&
                            report.contains("pause_acknowledged=1")
                        ) {
                            menuPauseFeedback = "Game paused."
                        }
                        val width = Regex("image_width=(\\d+)").find(report)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        val height = Regex("image_height=(\\d+)").find(report)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        if (width > 0 && height > 0) {
                            val nextAspect =
                                NativeViewportPolicy.presentationAspect(
                                    NativeViewportPolicy.Host.CEMU,
                                    width.toFloat() / height,
                                )
                            if (frameAspect != nextAspect) {
                                clearGamePadPointer()
                                frameAspect = nextAspect
                            }
                            viewportAudit.nativeImage(width, height)
                        }
                        val frames =
                            Regex("presented_image_callbacks=(\\d+)").find(report)
                                ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                        val status = WiiuLaunchStatus.parse(report)
                        showLoadingScreen = status.showLoadingScreen
                        gemStats.sample(
                            frames,
                            hostForeground && !menuOpen && !leaving && !failed &&
                                !showLoadingScreen && status.error.isEmpty() && screens != 0,
                        )
                        if (status.error.isNotEmpty() && !failed) {
                            failed = true
                            message = "Wii U graphics/startup failed: ${status.error}. Saves were retained."
                            SessionDiagnostics.persistFailureReport(
                                applicationContext,
                                SessionDiagnostics.failureReport(
                                    context = applicationContext,
                                    title = current.displayName(),
                                    system = "Wii U",
                                    requestedEngine = selection?.id ?: "Cemu",
                                    failureReason = message,
                                    launchStage = "ERROR:${status.error}",
                                    diagnostic = report,
                                    game = current,
                                ),
                            )
                            openMenu()
                        }
                        if (frames > 0 && !failed) {
                            message = ""
                            if (!presentationRecorded) {
                                withContext(Dispatchers.IO) {
                                    com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences(
                                        this@WiiuVulkanRuntimeProbeActivity,
                                    ).recordPresentation(current)
                                }
                                presentationRecorded = true
                            }
                        }
                        val stage =
                            when {
                                status.error.isNotEmpty() -> "ERROR:${status.error}"
                                frames > 0 -> "PRESENTED"
                                showLoadingScreen -> "LOADING"
                                else -> "WAITING_FOR_PRESENTATION"
                            }
                        if (reportCheckpoint.due(android.os.SystemClock.elapsedRealtime(), stage)) {
                            val snapshot = (report + "\n" + viewportAudit.summary()).take(16384)
                            val dataRoot = requireNotNull(sandbox)
                            withContext(Dispatchers.IO) {
                                File(dataRoot, "last-report.txt").writeText(snapshot)
                                val current = game
                                val image = media
                                val title =
                                    snapshot.lineSequence()
                                        .firstOrNull { it.startsWith("foreground_title_id=") }
                                        ?.substringAfter('=')?.toLongOrNull()
                                if (!recordedBaseIdentity &&
                                    frames > 0 &&
                                    current != null &&
                                    image != null &&
                                    image.extension.lowercase() in CemuBaseEvidence.formats &&
                                    title != null &&
                                    title > 0
                                ) {
                                    recordedBaseIdentity = true
                                    runCatching {
                                        CemuBaseEvidence.record(
                                            applicationContext,
                                            current,
                                            image,
                                            title,
                                            loadedCoreSha256,
                                        )
                                    }
                                }
                                GameSessionCheckpoint(applicationContext).observe(
                                    if (frames > 0) "IMAGE_CALLBACK" else "NATIVE_HOST_START",
                                    NativeRuntimeEvidence.cemu(snapshot) +
                                        mapOf(
                                            "actualEngine" to "Cemu",
                                            "selectedEngineVersion" to (selection?.id ?: "UNKNOWN"),
                                            "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                                        ),
                                )
                            }
                        }
                    }
                    // Release the opaque loader before the first bounded WSI acquire wait.
                    delay(
                        if (showLoadingScreen) {
                            50
                        } else if (presentedScreens == 0 || (!menuOpen && screenSelection.target != 0)) {
                            100
                        } else {
                            1000
                        },
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                failed = true
                message = "Wii U could not start (${error.javaClass.simpleName}). " +
                    "Check media, resources and storage. Saves were retained."
                report = "$message\n${error.stackTraceToString()}"
                SessionDiagnostics.hostFailure(applicationContext, "CEMU_STARTUP_${error.javaClass.simpleName}")
                SessionDiagnostics.persistFailureReport(
                    applicationContext,
                    SessionDiagnostics.failureReport(
                        context = applicationContext,
                        title = game?.displayName() ?: "Wii U",
                        system = "Wii U",
                        requestedEngine = selection?.id ?: "Cemu",
                        failureReason = message,
                        launchStage = "CEMU_STARTUP",
                        diagnostic = report,
                        game = game,
                    ),
                )
                openMenu()
            }
        }
    }

    private fun engineReport(native: String): String {
        val properties = selection?.properties
        val buildId = properties?.getProperty("library.libcemu_libretro_android.so.build_id", "UNKNOWN")
        val source = properties?.getProperty("upstream.revision", "UNKNOWN")
        return "apk_version_code=${com.swordfish.lemuroid.BuildConfig.VERSION_CODE}\nengine=${selection?.id}\n" +
            "core_sha256=$loadedCoreSha256\ncore_build_id=$buildId\ncore_source=$source\n" +
            presence.report(if (proController) "Pro/Pro" else "GamePad/Pro", "started=$started") +
            "\nbefore_menu=$beforeMenu\n$native"
    }

    private fun startIfReady() {
        val engine = selection ?: return
        val image = media ?: return
        val root = sandbox ?: return
        if (!loaded || started || leaving || !hostForeground || menuOpen ||
            !renderSurface.holder.surface.isValid
        ) {
            return
        }
        gameplayAudio = audioSettings.read(SystemID.WII_U, game?.cartridgeId)
        nativePrepare()
        val resolution =
            com.swordfish.lemuroid.app.shared.game.NativeSmartVisual.saved(
                this,
                game?.cartridgeId,
                com.swordfish.lemuroid.app.shared.game.NativeSmartVisual.cemuResolution,
            )
        val resolutionChoice = listOf("native", "0.75x", "1.5x", "2x").indexOf(resolution).coerceAtLeast(0)
        if (resolutionChoice != 0) {
            // Older rollback hosts may lack this additive JNI entry point.
            runCatching { nativeResolution(resolutionChoice) }
        }
        audioControlAvailable =
            try {
                nativeGameplayAudio(audioSession, 0, begin = true)
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        nativeController(proController)
        started = true
        if (audioControlAvailable) audioFocus.acquire(gameplayAudio.behaviour)
        // Publish state after native preparation, before the VM can sample it.
        sendInput()
        vmThread =
            Thread({
                val result =
                    runCatching {
                        nativeRun(
                            renderSurface.holder.surface, root.absolutePath, image.absolutePath, 0,
                            engine.core.absolutePath, image.parentFile!!.canonicalPath,
                        )
                    }.getOrElse { "WIIU_NATIVE_FAILED:${it.javaClass.simpleName}" }
                runOnUiThread {
                    if (audioControlAvailable) audioFocus.release()
                    val terminal = runCatching { engineReport(nativeReport()) }.getOrDefault("")
                    report = terminal + "\nnative_run_result=$result"
                    if (!leaving) {
                        val error = WiiuLaunchStatus.parse(terminal).error
                        GameSessionCheckpoint(applicationContext).observe(
                            fields =
                                NativeRuntimeEvidence.cemu(terminal) +
                                    NativeRuntimeEvidence.nativeFailure(error) +
                                    mapOf(
                                        "nativeState" to "CEMU_VM_RETURNED",
                                        "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                                    ),
                        )
                        failed = true
                        message = "Wii U session ended. Copy the engine report or return to the shelf."
                        openMenu()
                    }
                }
            }, "cartdeck-wiiu-vm").also { it.start() }
    }

    private fun applyFocusedAudio() {
        if (audioControlAvailable) {
            val gain = audioFocus.effectivePercent(gameplayAudio)
            val acknowledged = nativeGameplayAudio(audioSession, gain, begin = false)
            SessionDiagnostics.audio(applicationContext, gain, acknowledged)
        }
    }

    private fun updateGameplayAudio(settingsOverride: GameplayAudio?) {
        val cartridge = game?.cartridgeId ?: return
        if (!audioControlAvailable || failed || leaving) return
        val next = settingsOverride ?: audioSettings.inherited(SystemID.WII_U)
        if (next == gameplayAudio && settingsOverride != null) return
        audioFocus.updateBehaviour(next.behaviour)
        val gain = audioFocus.effectivePercent(next)
        val acknowledged = nativeGameplayAudio(audioSession, gain, begin = false)
        SessionDiagnostics.audio(applicationContext, gain, acknowledged)
        if (acknowledged) {
            gameplayAudio = next
            audioSettings.save(cartridge, settingsOverride)
        } else {
            audioFocus.updateBehaviour(gameplayAudio.behaviour)
        }
    }

    private fun touchInput(events: List<InputEvent>) {
        if (leaving || menuOpen || !hostForeground) return
        events.forEach { event ->
            when (event) {
                is InputEvent.Button ->
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!event.pressed) openMenu()
                    } else if (event.id == StandaloneGripArcLayout.WIIU_SCREEN_ACTION) {
                        if (!event.pressed) switchScreen()
                    } else if (!pivotGate.setSource(event.id, "native-touch", event.pressed)) {
                        touch.key(WiiuPad.touchKey(event.id), event.pressed)
                        // A batch may contain both edges of a short tap.
                        sendInput()
                    }
                is InputEvent.DiscreteDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
                is InputEvent.ContinuousDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
            }
        }
        sendInput()
    }

    private fun physicalPad(deviceId: Int): XboxPadState? = presence.port(deviceId)?.let { pads[it] }

    private fun sendInput() {
        if (!loaded || !started) return
        val base = Xbox360Pad.merged(hardware, touch)
        val accessory = Xbox360Pad.values(grip)
        val merged =
            IntArray(
                24,
            ) { if (kotlin.math.abs(base[it]) >= kotlin.math.abs(accessory[it])) base[it] else accessory[it] }
        sendPort(0, merged)
        for (port in 1..3) {
            if (presence.mask and (1 shl port) != 0) {
                if (port >= 2) nativeButton(64 + port, true)
                sendPort(port, Xbox360Pad.values(pads[port]))
            }
        }
    }

    private fun sendPort(
        port: Int,
        merged: IntArray,
    ) {
        WiiuPad.retroToXenia.forEachIndexed { retro, source -> nativeButton(port * 16 + retro, merged[source] != 0) }
        WiiuPad.analog(merged).forEachIndexed {
                index,
                value,
            ->
            nativeAxis(port * 4 + index, value.coerceIn(-32767, 32767))
        }
    }

    private fun releaseInput() {
        pivotGate.clear()
        touch.clear()
        pads.forEach { it.clear() }
        grip.clear()
        gripSlots.clear()
        clearGamePadPointer()
        if (loaded && started) {
            sendInput()
            // Reset pending native pulses; the older host ignores this sentinel.
            nativeButton(-1, false)
        }
    }

    private fun presentedScreenLabel(): String =
        when (presentedScreens) {
            1 -> "TV"
            2 -> "GamePad"
            3 -> "TV + GamePad"
            else -> "Awaiting presented frame"
        }

    private fun switchScreen() {
        clearGamePadPointer()
        screenSelection = WiiuScreenSelection()
        presentedScreens = 0
        if (loaded && started) nativeToggleScreen()
    }

    private fun clearGamePadPointer() {
        gamePadPointerId = null
        if (loaded) nativePointer(0, 0, false)
    }

    private fun syncPause() {
        if (!loaded) return
        if (!hostForeground || menuOpen || failed || leaving || !renderSurface.holder.surface.isValid) gemStats.reset()
        pauseGate.transition(
            hostForeground && renderSurface.holder.surface.isValid,
            menuOpen,
            failed,
            leaving,
        )?.let { shouldPause ->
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

    private fun openMenu() {
        if (showLoadingScreen && !failed) {
            leave()
            return
        }
        if (menuOpen || leaving) return
        beforeMenu =
            if (loaded && started) {
                runCatching {
                    NativeRuntimeEvidence.beforeCemuMenu(
                        nativeReport(), hostForeground, renderSurface.holder.surface.isValid,
                    )
                }.getOrNull()
            } else {
                null
            }
        menuOpen = true
        releaseInput()
        syncPause()
    }

    private fun closeMenu() {
        companionState.consult = false
        physicalMapping.discard()
        if (!menuOpen || failed || leaving) return
        menuOpen = false
        beforeMenu = null
        syncPause()
        startIfReady()
    }

    private val physicalMapping by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            TouchControllerID.WII_CLASSIC,
            cartridge = game?.cartridgeId,
            console = game?.systemId,
            portCapacity = 4,
        ) { device ->
            presence.port(device.id)?.takeIf {
                it in pads.indices
            }
        }
    }

    private val menuEdge = ControllerMenuEdge()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.isCanceled) {
            menuEdge.clear()
            physicalMapping.cancelInput()
            presence.port(event.deviceId)?.let { port ->
                pads[port].clear()
                if (loaded && started) nativeButton(-2 - port, false)
                sendInput()
            }
            return true
        }
        if (physicalMapping.shortcut(event, {
                if (menuOpen) closeMenu() else openMenu()
            }, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (showLoadingScreen && !failed && (!started || physicalPad(event.deviceId) == null)) {
            if (event.keyCode in setOf(KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE)) {
                if (menuEdge.handle(event)) leave()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        val mappedKey = physicalMapping.gameplayKey(event)
        if (event.keyCode in setOf(KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_MENU) ||
            mappedKey == KeyEvent.KEYCODE_BUTTON_MODE
        ) {
            if (menuEdge.handle(event)) {
                if (menuOpen) closeMenu() else openMenu()
            }
            return true
        }
        if (menuOpen && physicalMapping.captureKey(event)) return true
        if (!menuOpen && !physicalMapping.acceptsGameplay(event)) return true
        if (!menuOpen && hostForeground &&
            physicalPad(event.deviceId)?.let { physicalMapping.translate(event, it) } == true
        ) {
            sendInput()
            return true
        }
        if (!menuOpen && hostForeground && event.action in setOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP) &&
            physicalPad(event.deviceId)?.key(mappedKey, event.action == KeyEvent.ACTION_DOWN) == true
        ) {
            sendInput()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (menuOpen) {
            physicalMapping.observeMotion(event)
            return true
        }
        if (!physicalMapping.acceptsMotion(event)) return true
        if (!menuOpen && hostForeground && event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            physicalPad(event.deviceId)?.let { pad ->
                if (!physicalMapping.translate(event, pad))pad.motion({ physicalMapping.axis(event, it) }, event.device)
            }
            sendInput()
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (loaded && started) nativeSurface(holder.surface)
        syncPause()
        startIfReady()
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        viewportAudit.observe(width, height)
        if (loaded && started) nativeSurface(holder.surface)
        syncPause()
        startIfReady()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        screenSelection = WiiuScreenSelection()
        presentedScreens = 0
        viewportAudit.observe(0, 0)
        releaseInput()
        if (loaded && started) nativeSurface(null)
    }

    override fun onResume() {
        super.onResume()
        physicalMapping.start()
        hostForeground = true
        if (audioControlAvailable) audioFocus.acquire(gameplayAudio.behaviour)
        presence.start { devices ->
            menuEdge.retainDevices(devices.map { it.id }.toSet())
            physicalMapping.retainDevices(devices.map { it.id }.toSet())
            presence.changedPorts.forEach { port ->
                pads[port].clear()
                if (loaded && started) nativeButton(-2 - port, false)
            }
            if (0 in presence.changedPorts) {
                touch.clear()
                pivotGate.clear()
                grip.clear()
                gripSlots.clear()
                clearGamePadPointer()
            }
            physicalConnected = devices.any { presence.port(it.id) == 0 }
            sendInput()
        }
        syncPause()
        startIfReady()
    }

    override fun onPause() {
        physicalMapping.stop()
        menuEdge.clear()
        hostForeground = false
        if (audioControlAvailable) audioFocus.release()
        presence.stop()
        releaseInput()
        syncPause()
        super.onPause()
    }

    private fun copyReport() {
        if (loaded && started) report = engineReport(nativeReport())
        (
            getSystemService(
                CLIPBOARD_SERVICE,
            ) as ClipboardManager
        ).setPrimaryClip(
            ClipData.newPlainText(
                "CARTDECK Wii U",
                (report + "\n" + viewportAudit.summary()).take(16384),
            ),
        )
    }

    private var restartRequested = false

    private fun leave() {
        if (leaving) return
        leaving = true
        if (audioControlAvailable) audioFocus.release()
        EngineShutdownDeadline.arm(applicationContext)
        preparation.requestCancellation()
        releaseInput()
        lifecycleScope.launch {
            preparation.awaitCleanup()
            if (loaded) nativeStop()
            val stopped =
                withContext(Dispatchers.IO) {
                    vmThread?.join(8000)
                    vmThread?.isAlive != true
                }
            if (!stopped) {
                failed = true
                report += "\nWIIU_SHUTDOWN_TIMED_OUT"
            }
            if (loaded && started) report = engineReport(nativeReport())
            withContext(Dispatchers.IO) {
                sandbox?.let { File(it, "last-report.txt").writeText(report.take(16384)) }
            }
            if (stopped) {
                com.swordfish.lemuroid.app.shared.game.NativeSessionJournal.finish(
                    this@WiiuVulkanRuntimeProbeActivity,
                )
            }
            setResult(
                if (failed) BaseGameActivity.RESULT_ERROR else Activity.RESULT_OK,
                Intent().putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, report)
                    .putExtra("cartdeck.reopen", restartRequested && !failed)
                    .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, game)
                    .putExtra(
                        BaseGameActivity.PLAY_GAME_RESULT_LEANBACK,
                        intent.getBooleanExtra("cartdeck.leanback", false),
                    )
                    .putExtra(
                        BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION,
                        SystemClock.elapsedRealtime() -
                            intent.getLongExtra("cartdeck.startTime", SystemClock.elapsedRealtime()),
                    ),
            )
            finish()
        }
    }

    override fun onDestroy() {
        if (audioControlAvailable) audioFocus.release()
        if (loaded) nativeStop()
        presence.stop()
        super.onDestroy()
        Thread({
            vmThread?.join(8000)
            Process.killProcess(Process.myPid())
        }, "cartdeck-wiiu-shutdown").start()
    }
}
