package com.swordfish.lemuroid.app.debug
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.game.NativeRendererAudit
import com.swordfish.lemuroid.app.mobile.feature.game.NativeViewportPolicy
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
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen
import com.swordfish.lemuroid.app.shared.game.DiscSpeedProfile
import com.swordfish.lemuroid.app.shared.game.DiscTimingPreferences
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.NativeGameplayAudio
import com.swordfish.lemuroid.app.shared.game.NativeReportCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeRuntimeEvidence
import com.swordfish.lemuroid.app.shared.game.NativeSmartVisual
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2BiosRecovery
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Content
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Engine
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2PadMapping
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Storage
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2WidePatch
import com.swordfish.lemuroid.app.shared.game.ps2next.Ps2BiosFolder
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360Pad
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.NativeDialogs
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.app.shared.support.SupportDesign
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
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
import kr.co.iefriends.pcsx2.NativeApp
import java.io.File
import java.io.FileOutputStream

/** CARTDECK's opt-in in-process ARMSX2 host; Play! remains independently selectable. */
class Armsx2RuntimeProbeActivity : ComponentActivity(), SurfaceHolder.Callback, AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !menu
    private val companionState = com.swordfish.lemuroid.app.mobile.feature.main.CompanionState()
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { game },
            { surface },
            { ready && started && !menu && hostForeground && !leaving },
        )
    }

    private lateinit var surface: SurfaceView
    private val refreshVote =
        com.armsx2.runtime.RefreshRateVote { hz ->
            if (Build.VERSION.SDK_INT < 31 || !surface.holder.surface.isValid) {
                false
            } else {
                runCatching {
                    surface.holder.surface.setFrameRate(
                        hz,
                        android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS,
                    )
                }.isSuccess
            }
        }
    private var reportedHz = 0f

    private fun updateDisplayTiming() {
        if (!hostForeground || menu || !surface.holder.surface.isValid) return refreshVote.clear()
        val screen = surface.display ?: return refreshVote.clear()
        if (reportedHz != screen.refreshRate) {
            reportedHz = screen.refreshRate
            NativeApp.setDisplayRefreshRate(reportedHz)
        }
        if (Build.VERSION.SDK_INT < 31) return
        val mode = screen.mode

        fun android.view.Display.Mode.asVote() =
            com.armsx2.runtime.RefreshRateVote.Mode(physicalWidth, physicalHeight, refreshRate)
        refreshVote.update(
            NativeApp.getNominalFrameRate(),
            screen.displayId,
            mode.asVote(),
            mode.alternativeRefreshRates,
            screen.supportedModes.map { it.asVote() },
        )
    }

    private var game: Game? = null
    private var paths: Armsx2Storage.Paths? = null
    private var engine: XboxEngineStore.Selection? = null
    private var image: File? = null
    private var loaded = false
    private var widescreen = false
    private var fastDisc = false
    private var measuredDisc: Pair<String, String>? = null
    private var requestedBlend = "1"
    private var effectiveBlend = "pending"
    private var effectiveDisc = "pending"
    private var wideMatch by mutableStateOf(false)
    private var checkedDisc: Pair<String, String>? = null
    private var ready = false
    private var started = false
    private var hostForeground = false
    private val preparation = com.swordfish.lemuroid.app.shared.game.LaunchPreparation()
    private var leaving = false
    private var failed = false
    private var missingBios = false
    private val biosSetupMode: Boolean get() = intent.getBooleanExtra(Armsx2BiosRecovery.SETUP, false)
    private var vm: Thread? = null
    private var menu by mutableStateOf(false)
    private val pauseGate = GameMenuPauseGate()
    private val menuHost by lazy {
        GameplayMenuHostAdapter(
            GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.ARMSX2),
            pause = { NativeApp.pause() },
            resume = { NativeApp.resume() },
        )
    }
    private var menuPauseFeedback by mutableStateOf("Menu open. Engine pause is not confirmed.")
    private var aperture = "unknown"
    private val viewportAudit = NativeRendererAudit.Tracker(NativeViewportPolicy.Host.ARMSX2)
    private var connected by mutableStateOf(false)
    private var message by mutableStateOf("Preparing PS2 cartridge…")
    private var report = "ARMSX2_PREPARING; gameplay=UNVERIFIED"
    private var presentationRecorded = false
    private val reportCheckpoint = NativeReportCheckpoint()
    private val gemStats by lazy {
        com.swordfish.lemuroid.app.gemrating.GemNativeStatsTracker(this, lifecycleScope)
    }
    private val gameplayAudio by lazy {
        NativeGameplayAudio(this, SystemID.PLAYSTATION_2, game?.cartridgeId, NativeApp::setAudioVolume)
    }
    private val pads = Array(8) { XboxPadState() }
    private val hardware get() = pads[0]
    private val touch = XboxPadState()
    private val pivotGate =
        PivotArcHeldInputGate { action, code ->
            touch.key(Armsx2PadMapping.touchKey(code), action == KeyEvent.ACTION_DOWN)
            sendInput()
        }
    private var coupledLeftTrigger = 0f
    private var coupledRightTrigger = 0f
    private val motionArc =
        MotionArcNativeSession(
            pivotGate,
            pressure = { code, level ->
                if (code == KeyEvent.KEYCODE_BUTTON_R2) coupledRightTrigger = level else coupledLeftTrigger = level
                sendInput()
            },
            canBegin = { ready && started && !menu && hostForeground && !leaving },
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

    private val grip = XboxPadState()
    private val slots = mutableMapOf<Int, Set<Int>>()
    private val presence by lazy { GameplayControllerPresence(this, maxPorts = 8) }
    private val settings by lazy {
        TouchControllerSettingsManager(getSharedPreferences("armsx2-controller-layout", MODE_PRIVATE))
    }

    private val importBios =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null && biosSetupMode) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        com.swordfish.lemuroid.app.shared.game.NativeSessionJournal.finish(
                            this@Armsx2RuntimeProbeActivity,
                        )
                    }
                    setResult(Activity.RESULT_CANCELED)
                    finish()
                }
            } else if (uri != null) {
                importBiosFrom(uri)
            }
        }

    private fun importBiosFrom(uri: Uri) {
        lifecycleScope.launch {
            if (started && !failed) return@launch
            runCatching {
                withContext(Dispatchers.IO) {
                    val root = requireNotNull(paths).bios
                    check(root.isDirectory || root.mkdirs())
                    val pending = File(root, ".bios.pending")
                    try {
                        var size = 0L
                        contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(pending).use { output ->
                                val buffer = ByteArray(8192)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    size += count
                                    check(size <= 16L * 1024 * 1024) { "BIOS file exceeds import limit" }
                                    output.write(buffer, 0, count)
                                }
                                check(size > 0) { "Empty BIOS file" }
                                output.fd.sync()
                            }
                        } ?: error("Cannot read selected BIOS")
                        check(loaded) { "Load the verified engine before BIOS validation" }
                        val fd =
                            android.os.ParcelFileDescriptor.open(
                                pending,
                                android.os.ParcelFileDescriptor.MODE_READ_ONLY,
                            ).detachFd()
                        check(
                            NativeApp.getBiosInfoFromFd(fd) != null,
                        ) { "The selected file is not a supported PS2 BIOS" }
                        val target = File(root, "bios.bin")
                        if (!target.isFile || XboxEngineStore.hash(pending) != XboxEngineStore.hash(target)) {
                            check(pending.renameTo(target))
                        }
                    } finally {
                        pending.delete()
                    }
                }
            }.onSuccess {
                message = "User BIOS imported. Return to Shelf and reopen this cartridge."
                missingBios = false
                if (biosSetupMode) {
                    failed = false
                    if (callingActivity == null) {
                        android.widget.Toast.makeText(
                            this@Armsx2RuntimeProbeActivity,
                            "PS2 BIOS imported. Automatic selection can now use ARMSX2.",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                    report = "PS2_BIOS_IMPORTED; native_validation=PASS; memory_cards=RETAINED"
                    leave()
                }
            }.onFailure {
                message = "BIOS import failed: ${it.message ?: it.javaClass.simpleName}. " +
                    "Memory cards were retained."
                report = message
                failed = true
                openMenu()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeControllerMenuEdges(this, menuEdge)
        game = intent.getSerializableExtra("cartdeck.game") as? Game
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        surface = SurfaceView(this).also { it.holder.addCallback(this) }
        val root = FrameLayout(this)
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                            this@Armsx2RuntimeProbeActivity,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            val play: @androidx.compose.runtime.Composable () -> Unit = {
                                XboxGameControls(
                                    ::touchInput,
                                    settings,
                                    TouchControllerID.PSX_DUALSHOCK,
                                    pivotSystem = SystemID.PLAYSTATION_2,
                                    pivotGate = pivotGate,
                                    nativeMotionArc = motionArc,
                                    nativeMotionArcHost = MotionArcCapabilityRegistry.Host.ARMSX2,
                                    onTogglePivotHold = { code ->
                                        if (ready && started && !menu && hostForeground && !leaving) {
                                            pivotGate.toggleHold(code)
                                        }
                                    },
                                    physicalControllerConnected = connected,
                                    presentationAspect =
                                        NativeViewportPolicy.presentationAspect(
                                            NativeViewportPolicy.Host.ARMSX2,
                                            if (wideMatch)16f / 9f else null,
                                        ),
                                    game = game,
                                    canUseGrip = { ready && started && !menu && hostForeground && !leaving },
                                    onGripMenu = ::openMenu,
                                ) { viewport ->
                                    viewportAudit.request(viewport.width(), viewport.height())
                                    aperture = "${viewport.width()}x${viewport.height()}@" +
                                        "${viewport.left},${viewport.top}"
                                    if (viewport.width() > 0 && viewport.height() > 0) {
                                        val old = surface.layoutParams as FrameLayout.LayoutParams
                                        if (old.width != viewport.width() || old.height != viewport.height() ||
                                            old.leftMargin != viewport.left || old.topMargin != viewport.top
                                        ) {
                                            surface.layoutParams =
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
                                            this@Armsx2RuntimeProbeActivity,
                                            current,
                                        ),
                                    play = play,
                                    open = {
                                        companionState.consult = true
                                        openMenu()
                                    },
                                )
                            }
                            if (!menu && message.isNotEmpty() && !failed) {
                                CartdeckLoadingScreen(message, title = game?.displayName(), onCancel = {
                                    leave()
                                }, cancelling = preparation.cancelling.collectAsState().value)
                            }
                            if (menu) {
                                XboxGameMenu(
                                    openCompanion = companionState.consult,
                                    onPin = {
                                        companionState.reference = it
                                        companionState.hidden = false
                                    },
                                    game = game,
                                    title = game?.displayName() ?: "PlayStation 2",
                                    engineInfo = engine?.let { "ARMSX2 ${it.id}" } ?: "ARMSX2 startup needs attention",
                                    capabilities =
                                        XboxMenuCapabilities(
                                            false,
                                            false,
                                            engine != null && Armsx2Engine.store(filesDir).canRollback(),
                                        ),
                                    pauseFeedback = menuPauseFeedback,
                                    canResume = !failed && !leaving,
                                    onResume = ::closeMenu,
                                    onRestart = {
                                        reopen = true
                                        leave()
                                    },
                                    onReturnToShelf = ::leave,
                                    supportDiagnostic = { report + "\n" + viewportAudit.summary() },
                                    onCopyReport = ::copyReport,
                                    onProbe = {},
                                    onPreviousEngine = { if (Armsx2Engine.store(filesDir).rollback()) leave() },
                                    recovery = {
                                        if (failed) {
                                            Text(message, Modifier.padding(16.dp))
                                            GameMenuLink("Import PS2 BIOS") { importBios.launch(arrayOf("*/*")) }
                                            GameMenuLink("Retry cartridge") { retryArmsx2() }
                                        }
                                        GameMenuLink("Use Play! fallback and reopen") { usePlay() }
                                        GameMenuLink("Capture GPU and driver diagnostics") {
                                            lifecycleScope.launch {
                                                if (loaded) {
                                                    withContext(Dispatchers.IO) {
                                                        val output =
                                                            File(requireNotNull(paths).gameRoot, "driver-report.json")
                                                        if (NativeApp.writeSystemReport(output.absolutePath)) {
                                                            report += "\n" + output.readText().take(16384)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    console = "PlayStation 2",
                                    audio =
                                        if (gameplayAudio.available && game != null && !failed && !leaving) {
                                            {
                                                GameplayAudioPanel(
                                                    gameplayAudio.selection,
                                                    system = SystemID.PLAYSTATION_2,
                                                    onChange = { gameplayAudio.update(it) },
                                                    onReset = { gameplayAudio.update(null) },
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    storageHelp =
                                        message.ifEmpty { "Independent ARMSX2 memory cards and in-game saves." },
                                ) {
                                    GameMenuLink("Use Play! on next Open (separate memory cards)") {
                                        game?.let { current ->
                                            if (EngineSelectionPreferences(this@Armsx2RuntimeProbeActivity)
                                                    .setPreferred(
                                                        GameSystem.findById(current.systemId),
                                                        CoreID.PLAY_MODERN.coreName,
                                                        current,
                                                    )
                                            ) {
                                                leave()
                                            }
                                        }
                                    }
                                    GameMenuLink(
                                        "Import user-owned PS2 BIOS after a failed launch",
                                    ) { importBios.launch(arrayOf("*/*")) }
                                    XboxMenuControls(
                                        settings,
                                        TouchControllerID.PSX_DUALSHOCK,
                                        physicalMapping = { physicalMapping.Panel() },
                                        motionArcHost = MotionArcCapabilityRegistry.Host.ARMSX2,
                                        game = game,
                                    ) { orientation, edited ->
                                        lifecycleScope.launch {
                                            settings.storeSettings(
                                                TouchControllerID.PSX_DUALSHOCK,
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
                    if (!loaded) {
                        leave()
                    } else if (menu) {
                        closeMenu()
                    } else {
                        openMenu()
                    }
                }
            },
        )
        preparation.start(lifecycleScope) launch@{
            try {
                if (biosSetupMode) {
                    var attempts = 0
                    while (withContext(Dispatchers.IO) {
                            GameProcessLock.isHeldByAnotherProcess(this@Armsx2RuntimeProbeActivity)
                        } && attempts++ < 100
                        ) delay(100)
                }
                GameProcessLock.acquireExclusive(this@Armsx2RuntimeProbeActivity)
                val current = game
                check(biosSetupMode || current != null) { "Open a PS2 cartridge from Shelf" }
                val job = coroutineContext
                withContext(Dispatchers.IO) {
                    val data =
                        if (biosSetupMode) {
                            Armsx2Storage.setupPaths(filesDir)
                        } else {
                            Armsx2Storage.paths(filesDir, requireNotNull(current).cartridgeId)
                        }
                    paths = data
                    Armsx2Storage.createPrivateDirectories(data)
                    val selected = Armsx2Engine.install(this@Armsx2RuntimeProbeActivity)
                    engine = selected
                    if (!biosSetupMode) {
                        SessionDiagnostics.selectedEngine(
                            applicationContext,
                            "ARMSX2 Android",
                            selected.id,
                            selected.properties.getProperty("core.sha256"),
                            selected.properties.getProperty("native.build_id"),
                        )
                        Armsx2Engine.resources(
                            this@Armsx2RuntimeProbeActivity,
                            data,
                            selected.properties,
                        )
                    }
                    if (!biosSetupMode) {
                        image =
                            Armsx2Content.stage(
                                this@Armsx2RuntimeProbeActivity,
                                Uri.parse(requireNotNull(current).fileUri),
                                current.cartridgeId,
                            ) {
                                job.ensureActive()
                            }
                    }
                    job.ensureActive()
                    com.swordfish.lemuroid.app.shared.game.NativeSessionJournal.begin(
                        this@Armsx2RuntimeProbeActivity,
                        "PS2",
                        data.gameRoot,
                    )
                    check(
                        NativeApp.loadSelected(selected.directory, Armsx2Engine.coreName()),
                    ) { NativeApp.loadStatus() }
                    loaded = true
                    if (biosSetupMode) return@withContext
                    val missing = Armsx2Storage.missingRequirements(data, requireNotNull(image))
                    missingBios = "BIOS" in missing
                    check(missing.isEmpty()) { "PS2 prerequisites missing: ${missing.joinToString()}" }
                    NativeApp.setupSdlHost(this@Armsx2RuntimeProbeActivity)
                    NativeApp.allowPrivateRoot(data.globalRoot)
                    NativeApp.setFreeSoftwareNotice(
                        getSharedPreferences(
                            "armsx2-runtime",
                            MODE_PRIVATE,
                        ).getBoolean("show_free_software_notice", false),
                    )
                    NativeApp.initialize(data.gameRoot.absolutePath, data.bios.absolutePath, Build.VERSION.SDK_INT)
                    job.ensureActive()
                    widescreen = NativeSmartVisual.saved(
                        this@Armsx2RuntimeProbeActivity, game?.cartridgeId, NativeSmartVisual.armsx2Widescreen,
                    ) == "on"
                    // Patch.cpp resolves the live serial and ELF CRC. Let gsAspectRatio select
                    // the game aspect only when a matching native patch requests it.
                    NativeApp.setSetting("EmuCore", "EnableWideScreenPatches", "bool", widescreen.toString())
                    fastDisc = game?.cartridgeId?.takeIf { it.isNotBlank() }?.let { id ->
                        DiscTimingPreferences(applicationContext).requested(SystemID.PLAYSTATION_2, id).timing ==
                            DiscSpeedProfile.FAST_LOADING
                    } == true
                    NativeApp.setSetting("EmuCore/Speedhacks", "fastCDVD", "bool", fastDisc.toString())
                    // Always submit the resolved level, including Basic on return to an unmodified game.
                    requestedBlend = NativeSmartVisual.blendLevel(this@Armsx2RuntimeProbeActivity, game?.cartridgeId)
                    NativeApp.setSetting("EmuCore/GS", NativeSmartVisual.armsx2Blending.key, "int", requestedBlend)
                    NativeApp.setFmvAspectRatio(if (widescreen)2 else 0)
                    NativeApp.setCustomVulkanDriver("", "", "", "")
                    val renderer = NativeSmartVisual.armsx2Renderer(this@Armsx2RuntimeProbeActivity, game?.cartridgeId)
                    if (renderer == "OpenGL") NativeApp.renderOpenGL() else NativeApp.renderVulkan()
                    NativeSmartVisual.saved(
                        this@Armsx2RuntimeProbeActivity,
                        game?.cartridgeId,
                        NativeSmartVisual.armsx2Resolution,
                    )?.toFloatOrNull()?.let { multiplier ->
                        try {
                            NativeApp.renderUpscalemultiplier(multiplier)
                        } catch (_: UnsatisfiedLinkError) {
                            // Retain the native default on older rollback hosts.
                        }
                    }
                    ready = true
                }
                if (biosSetupMode) {
                    message = "Select your user-owned PS2 BIOS. No game will be started."
                    val folderCandidate =
                        if (Armsx2Storage.hasUserBios(filesDir)) {
                            null
                        } else {
                            withContext(Dispatchers.IO) {
                                runCatching { Ps2BiosFolder.singleImportCandidate(applicationContext) }.getOrNull()
                            }
                        }
                    if (folderCandidate == null) {
                        importBios.launch(arrayOf("*/*"))
                    } else {
                        android.app.AlertDialog.Builder(this@Armsx2RuntimeProbeActivity)
                            .setTitle("PS2 BIOS found in the library folder")
                            .setMessage("Import a copy and check it for compatibility?")
                            .setPositiveButton("Validate and import") { _, _ -> importBiosFrom(folderCandidate) }
                            .setNegativeButton("Choose a different file") { _, _ -> importBios.launch(arrayOf("*/*")) }
                            .setOnCancelListener { leave() }
                            .show().also(SupportDesign::style).also(NativeDialogs::watch)
                    }
                    return@launch
                }
                startIfReady()
                while (!leaving) {
                    if (ready && started && !failed) {
                        runCatching { updateDisplayTiming() }.onFailure { refreshVote.clear() }
                        val frames = NativeApp.getPresentedFrameCount()
                        gemStats.sample(frames.toLong(), hostForeground && !menu && !failed && !leaving)
                        val driverStatus = NativeApp.getCustomDriverStatus()
                        val disc = NativeApp.getGameSerial() to NativeApp.getGameCRC()
                        if (frames > 0 && disc != measuredDisc && NativeApp.hasActiveVM()) {
                            val (actual, blend) =
                                withContext(Dispatchers.IO) {
                                    NativeApp.getDiscTiming() to NativeApp.getBlendingAccuracy()
                                }
                            effectiveBlend = NativeSmartVisual.armsx2Blending.values[blend.toString()] ?: "unavailable"
                            if (actual in 0..1) {
                                effectiveDisc = if (actual == 1) "accelerated" else "accurate"
                                measuredDisc = disc
                            }
                        }
                        if (widescreen && checkedDisc != disc) {
                            checkedDisc = disc
                            wideMatch =
                                withContext(Dispatchers.IO) {
                                    Armsx2WidePatch.matches(
                                        requireNotNull(paths).resources, disc.first, disc.second,
                                    )
                                }
                        }
                        report = "engine=${engine?.id}\ndriver_selection=STOCK\n" + driverStatus +
                            "\nblend_request=${NativeSmartVisual.armsx2Blending.values[requestedBlend]}" +
                            " blend_effective=$effectiveBlend" +
                            "\nfastCDVD_requested=$fastDisc timing_effective=$effectiveDisc read_ahead=engine" +
                            "\nps2_serial=${disc.first} crc=${disc.second}" +
                            "\nwide_patch_requested=$widescreen bundled_match=$wideMatch aperture_px=$aperture" +
                            "\npresented_frames=$frames\n" + NativeApp.getPerfSnapshot() +
                            "\ngameplay=UNVERIFIED"
                        val stage = if (frames > 0) "PRESENTED" else "STARTING"
                        if (reportCheckpoint.due(android.os.SystemClock.elapsedRealtime(), stage)) {
                            val snapshot = report.take(16384)
                            withContext(Dispatchers.IO) {
                                File(requireNotNull(paths).gameRoot, "last-report.txt").writeText(snapshot)
                                GameSessionCheckpoint(applicationContext).observe(
                                    stage,
                                    mapOf(
                                        "actualEngine" to "ARMSX2",
                                        "selectedEngineVersion" to (engine?.id ?: "UNKNOWN"),
                                        "presentedFrameCount" to frames.toString(),
                                        "nativePresentation" to "native presented-frame counter",
                                        "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                                    ) +
                                        NativeRuntimeEvidence.armsx2Driver(driverStatus) +
                                        NativeRuntimeEvidence.nativeAudio(snapshot)
                                            ?.let { mapOf("diagnosticTail" to it) }.orEmpty(),
                                )
                            }
                        }
                        if (frames > 0 && !presentationRecorded) {
                            message = ""
                            withContext(Dispatchers.IO) {
                                EngineSelectionPreferences(
                                    this@Armsx2RuntimeProbeActivity,
                                ).recordPresentation(requireNotNull(current))
                            }
                            presentationRecorded = true
                        }
                    }
                    delay(1000)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                failed = true
                message =
                    if (missingBios) {
                        "PS2 BIOS is missing. Use Import PS2 BIOS to select your own BIOS file."
                    } else {
                        "ARMSX2 could not start: ${error.message ?: error.javaClass.simpleName}"
                    }
                val bootError = if (loaded) runCatching { NativeApp.getLastBootError() }.getOrDefault("") else ""
                report = "$message\n$bootError"
                SessionDiagnostics.hostFailure(applicationContext, "ARMSX2_STARTUP_${error.javaClass.simpleName}")
                GameSessionCheckpoint(applicationContext).observe(
                    fields = NativeRuntimeEvidence.nativeFailure(bootError),
                )
                SessionDiagnostics.persistFailureReport(
                    applicationContext,
                    SessionDiagnostics.failureReport(
                        context = applicationContext,
                        title = game?.displayName() ?: "PlayStation 2",
                        system = "PlayStation 2",
                        requestedEngine = engine?.id ?: "ARMSX2",
                        failureReason = message,
                        launchStage = "ARMSX2_STARTUP",
                        diagnostic = report,
                        game = game,
                    ),
                )
                openMenu()
            }
        }
    }

    private fun retryArmsx2() {
        game?.let { current ->
            if (EngineSelectionPreferences(this).setPreferred(
                    GameSystem.findById(current.systemId),
                    "armsx2-android",
                    current,
                )
            ) {
                reopenEngine = "armsx2-android"
                restart()
            }
        }
    }

    private fun usePlay() {
        game?.let { current ->
            if (EngineSelectionPreferences(this).setPreferred(
                    GameSystem.findById(current.systemId),
                    CoreID.PLAY_MODERN.coreName,
                    current,
                )
            ) {
                reopenEngine = CoreID.PLAY_MODERN.coreName
                restart()
            }
        }
    }

    private fun restart() {
        reopen = true
        leave()
    }

    private var reopen = false
    private var reopenEngine: String? = null

    private fun startIfReady() {
        val disc = image ?: return
        if (!ready || started || leaving || !hostForeground || menu || !surface.holder.surface.isValid) return
        NativeApp.onNativeSurfaceCreated()
        surface.display?.refreshRate?.let { NativeApp.setDisplayRefreshRate(it) }
        NativeApp.onNativeSurfaceChanged(surface.holder.surface, surface.width, surface.height)
        gameplayAudio.start()
        started = true
        vm =
            Thread({
                val outcome = runCatching { NativeApp.runVMThread(disc.absolutePath) }
                runOnUiThread {
                    gameplayAudio.close()
                    if (!leaving) {
                        failed = true
                        val bootError = runCatching { NativeApp.getLastBootError() }.getOrNull()
                        report = "ARMSX2_VM_RETURNED=${outcome.getOrDefault(false)}\n" + bootError.orEmpty()
                        GameSessionCheckpoint(applicationContext).observe(
                            fields =
                                mapOf(
                                    "nativeState" to "ARMSX2_VM_RETURNED_${outcome.getOrDefault(false)}",
                                    "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                                ) + NativeRuntimeEvidence.nativeFailure(bootError),
                        )
                        message = "ARMSX2 session ended. Use Report a Problem or return to Shelf."
                        SessionDiagnostics.persistFailureReport(
                            applicationContext,
                            SessionDiagnostics.failureReport(
                                context = applicationContext,
                                title = game?.displayName() ?: "PlayStation 2",
                                system = "PlayStation 2",
                                requestedEngine = engine?.id ?: "ARMSX2",
                                failureReason = message,
                                launchStage = "ARMSX2_VM_EXIT",
                                diagnostic = report,
                                game = game,
                            ),
                        )
                        openMenu()
                    }
                }
            }, "cartdeck-armsx2-vm").also { it.start() }
        bindPorts()
    }

    private fun touchInput(events: List<InputEvent>) {
        if (menu || !hostForeground || leaving) return
        events.forEach {
            when (it) {
                is InputEvent.Button ->
                    if (it.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!it.pressed) openMenu()
                    } else if (!pivotGate.setSource(it.id, "native-touch", it.pressed)) {
                        touch.key(Armsx2PadMapping.touchKey(it.id), it.pressed)
                    }
                is InputEvent.DiscreteDirection -> touch.direction(it.id, it.direction.x, it.direction.y)
                is InputEvent.ContinuousDirection -> touch.direction(it.id, it.direction.x, it.direction.y)
            }
        }
        sendInput()
    }

    private var portJob: kotlinx.coroutines.Job? = null
    private var attached = 1
    private var submitted = false

    // The pinned implementation parks the EE before rebuilding SIO controllers.
    // Serialize topology changes and replay current values after the rebuild.
    private fun bindPorts() {
        if (!started || leaving || portJob?.isActive == true) return
        portJob =
            lifecycleScope.launch {
                while (!leaving && !failed && started && !NativeApp.hasActiveVM()) delay(100)
                while (!leaving && !failed && started && NativeApp.hasActiveVM()) {
                    val wanted = presence.mask
                    val old = attached
                    if (wanted == old) break
                    withContext(Dispatchers.IO) {
                        if (wanted and 2 != 0 && old and 2 == 0) NativeApp.enablePad2()
                        // PS2 direct slots 0/1. Multitap B/C/D use slots 2..4 and 5..7.
                        listOf(28, 224).forEachIndexed { port, group ->
                            if ((wanted and group != 0) != (old and group != 0)) {
                                NativeApp.setMultitap(port, wanted and group != 0)
                            }
                        }
                    }
                    attached = wanted
                }
                if (!leaving && !failed && started) sendInput()
            }
    }

    private fun sendInput() {
        if (!ready || !started) return
        val base = Xbox360Pad.merged(hardware, touch)
        val accessory = Xbox360Pad.values(grip)
        val pad =
            IntArray(
                24,
            ) { if (kotlin.math.abs(base[it]) >= kotlin.math.abs(accessory[it])) base[it] else accessory[it] }
        sendPort(0, pad)
        for (port in 1..7) {
            if ((attached or presence.mask) and (1 shl port) != 0) sendPort(port, Xbox360Pad.values(pads[port]))
        }
        submitted = true
    }

    private fun sendPort(
        port: Int,
        pad: IntArray,
    ) {
        val keys =
            intArrayOf(
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
            )
        keys.forEachIndexed { index, code ->
            Armsx2PadMapping.button(
                code,
                pad[index] != 0,
            )?.let { NativeApp.setPadButtonForPort(port, it.nativeCode, it.range, it.pressed) }
        }
        val left = Armsx2PadMapping.mergeTrigger(pad[14], if (port == 0) coupledLeftTrigger else 0f, false)
        val right = Armsx2PadMapping.mergeTrigger(pad[15], if (port == 0) coupledRightTrigger else 0f, true)
        val values =
            listOf(left, right) +
                Armsx2PadMapping.stick((pad[16] + pad[18]) / 32767f, -(pad[17] + pad[19]) / 32767f, false) +
                Armsx2PadMapping.stick((pad[20] + pad[22]) / 32767f, -(pad[21] + pad[23]) / 32767f, true)
        values.forEach { NativeApp.setPadButtonForPort(port, it.nativeCode, it.range, it.pressed) }
    }

    private fun releaseInput() {
        pivotGate.clear()
        pads.forEach { it.clear() }
        touch.clear()
        coupledLeftTrigger = 0f
        coupledRightTrigger = 0f
        grip.clear()
        slots.clear()
        sendInput()
    }

    private fun syncPause() {
        if (!hostForeground || menu || failed || leaving) gemStats.reset()
        if (!ready || !started) return
        pauseGate.transition(hostForeground, menu, failed, leaving)?.let { shouldPause ->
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
                    menu = true
                    pauseGate.retryResumeAfterFailure()
                }
            }
        }
    }

    private fun openMenu() {
        if (!loaded && !failed) {
            leave()
            return
        }
        if (menu || leaving) return
        menu = true
        releaseInput()
        syncPause()
    }

    private fun loadTriggerPressure() {
        val pressure = TriggerPressureSettings(this, game?.cartridgeId, TriggerPressureSettings.Host.ARMSX2)
        val left = pressure.limit(KeyEvent.KEYCODE_BUTTON_L2)
        val right = pressure.limit(KeyEvent.KEYCODE_BUTTON_R2)
        touch.setTriggerLimits(left.touch, right.touch, left.modifier, right.modifier)
        grip.setTriggerLimits(left.touch, right.touch, left.modifier, right.modifier)
        pads.forEach { it.setTriggerLimits(left.physical, right.physical, left.modifier, right.modifier) }
    }

    private fun closeMenu() {
        companionState.consult = false
        physicalMapping.discard()
        if (!menu || failed || leaving) return
        loadTriggerPressure()
        menu = false
        syncPause()
        startIfReady()
    }

    private val physicalMapping by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            TouchControllerID.PSX_DUALSHOCK,
            cartridge = game?.cartridgeId,
            console = game?.systemId,
            portCapacity = 8,
        ) { device -> presence.port(device.id) }
    }

    private val menuEdge = ControllerMenuEdge()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.isCanceled) {
            menuEdge.clear()
            physicalMapping.cancelInput()
            presence.port(event.deviceId)?.let { port ->
                pads[port].clear()

                sendInput()
            }
            return true
        }
        if (physicalMapping.shortcut(event, {
                if (menu) closeMenu() else openMenu()
            }, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (!loaded && !failed) {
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
                if (menu) closeMenu() else openMenu()
            }
            return true
        }
        if (menu && physicalMapping.captureKey(event)) return true
        if (!menu && !physicalMapping.acceptsGameplay(event)) return true
        if (!menu && hostForeground && physicalMapping.translate(event, pads[presence.port(event.deviceId) ?: 0])) {
            sendInput()
            return true
        }
        if (!menu && hostForeground && event.action in setOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP) &&
            pads[presence.port(event.deviceId) ?: 0].key(mappedKey, event.action == KeyEvent.ACTION_DOWN)
        ) {
            sendInput()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (menu) {
            physicalMapping.observeMotion(event)
            return true
        }
        if (!physicalMapping.acceptsMotion(event)) return true
        if (!menu && hostForeground && event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val pad = pads[presence.port(event.deviceId) ?: 0]
            if (!physicalMapping.translate(event, pad))pad.motion({ physicalMapping.axis(event, it) }, event.device)
            sendInput()
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (ready && started) NativeApp.onNativeSurfaceCreated()
        startIfReady()
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        viewportAudit.observe(width, height)
        if (ready && started && holder.surface.isValid) {
            surface.display?.refreshRate?.let { NativeApp.setDisplayRefreshRate(it) }
            NativeApp.onNativeSurfaceChanged(holder.surface, width, height)
        }
        startIfReady()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        refreshVote.surfaceDestroyed()
        reportedHz = 0f
        viewportAudit.observe(0, 0)
        releaseInput()
        if (ready) NativeApp.onNativeSurfaceDestroyed()
    }

    override fun onResume() {
        super.onResume()
        loadTriggerPressure()
        physicalMapping.start()
        hostForeground = true
        if (started) gameplayAudio.foreground()
        presence.start { devices ->
            menuEdge.retainDevices(devices.map { it.id }.toSet())
            physicalMapping.retainDevices(devices.map { it.id }.toSet())
            presence.changedPorts.forEach { pads[it].clear() }
            connected = devices.any { presence.port(it.id) == 0 }
            if (0 in presence.changedPorts) {
                pivotGate.clear()
                touch.clear()
            }
            bindPorts()
            sendInput()
        }
        syncPause()
        startIfReady()
    }

    override fun onPause() {
        refreshVote.clear()
        physicalMapping.stop()
        menuEdge.clear()
        hostForeground = false
        if (started) gameplayAudio.background()
        presence.stop()
        releaseInput()
        syncPause()
        super.onPause()
    }

    private fun copyReport() {
        (
            getSystemService(
                CLIPBOARD_SERVICE,
            ) as ClipboardManager
        ).setPrimaryClip(
            ClipData.newPlainText(
                "CARTDECK ARMSX2",
                (
                    presence.report("DualShock2", "submitted=$submitted requestedMask=$attached") +
                        "\n" + report + "\n" + viewportAudit.summary()
                ).take(
                    16384,
                ),
            ),
        )
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        if (started) gameplayAudio.close()
        EngineShutdownDeadline.arm(applicationContext)
        preparation.requestCancellation()
        releaseInput()
        lifecycleScope.launch {
            preparation.awaitCleanup()
            val shutdown =
                Thread(
                    { if (loaded && !biosSetupMode) runCatching { NativeApp.shutdown() } },
                    "cartdeck-armsx2-stop",
                ).also { it.start() }
            withContext(Dispatchers.IO) { shutdown.join(8000) }
            paths?.let { File(it.gameRoot, "last-report.txt").writeText(report.take(16384)) }
            if (!shutdown.isAlive) {
                com.swordfish.lemuroid.app.shared.game.NativeSessionJournal.finish(
                    this@Armsx2RuntimeProbeActivity,
                )
            }
            setResult(
                if (failed || shutdown.isAlive) BaseGameActivity.RESULT_ERROR else Activity.RESULT_OK,
                Intent().putExtra(Armsx2BiosRecovery.REQUIRED, missingBios)
                    .putExtra("cartdeck.reopen", reopen && !failed && !shutdown.isAlive)
                    .putExtra("cartdeck.reopen.engine", reopenEngine)
                    .putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, report)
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
        if (started) gameplayAudio.close()
        presence.stop()
        super.onDestroy()
        Thread(
            {
                val stop =
                    Thread({
                        if (!leaving && loaded && !biosSetupMode) runCatching { NativeApp.shutdown() }
                    }).also { it.start() }
                stop.join(8000)
                Process.killProcess(Process.myPid())
            },
            "cartdeck-armsx2-process-stop",
        ).start()
    }
}
