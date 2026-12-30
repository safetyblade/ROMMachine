package com.swordfish.lemuroid.app.debug.ps3
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Process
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.console.Ps3RecoveryCause
import com.swordfish.lemuroid.app.mobile.feature.game.NativeViewportPolicy
import com.swordfish.lemuroid.app.mobile.feature.game.XboxGameControls
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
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
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.cartvault.Ps3PackageInstall
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeGameplayAudio
import com.swordfish.lemuroid.app.shared.game.NativeReportCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeSessionJournal
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Content
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchReceipt
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3MemoryTrace
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3RuntimeSample
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3StartupEvidence
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3StartupWatch
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.app.shared.settings.GameShortcutType
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** One cartridge, one isolated process; native engine owns real Vulkan and Oboe execution. */
class Ps3RuntimeActivity : ComponentActivity(), SurfaceHolder.Callback, AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !menu
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { game },
            { surface },
            { operational && !menu && foreground && !leaving },
        )
    }

    private lateinit var surface: SurfaceView
    private lateinit var storage: Ps3Storage
    private var game: Game? = null

    @Volatile private var runActive = false

    @Volatile private var firmwareInstalling = false
    private var loaded = false
    private var ready = false
    private val lifecycleCommands = Mutex()
    private var commandGeneration = 0L
    private var surfaceGeneration = 0
    private var awaitingNewSurface = false
    private var probingSurface = false
    private var frameEvidence = "NOT_OBSERVED"
    private var lastState = "NOT_SAMPLED"

    @Volatile private var hostPhase = "NOT_STARTED"

    @Volatile private var rawBootResult = "NOT_RETURNED"

    @Volatile private var mediaKind = "UNKNOWN"

    private val lastProgressCheckpoint = java.util.concurrent.atomic.AtomicLong(0L)

    private fun persistGuestProgress(
        text: String,
        current: Long,
        maximum: Long,
    ) {
        if (text.isBlank() || leaving || failure) return
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = lastProgressCheckpoint.get()
        if (previous != 0L && now - previous < 1000L) return
        if (!lastProgressCheckpoint.compareAndSet(previous, now)) return
        GameSessionCheckpoint(applicationContext).observe(
            fields = mapOf("diagnosticTail" to "ARMSX3 callback: $text ($current/$maximum)"),
        )
    }

    private val launchMachine by lazy {
        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStateMachine(engine)
    }
    private var launchStage by mutableStateOf(
        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.LAUNCH_REQUESTED,
    )

    private fun advanceLaunchStage(stage: com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage) {
        launchMachine.advanceTo(stage)
        val current = launchMachine.stage
        runOnUiThread {
            launchStage = current
            if (::storage.isInitialized) checkpointSession()
        }
    }

    private val launchReceiptId = java.util.UUID.randomUUID().toString()
    private val launchReceiptStarted = System.currentTimeMillis()
    private var launchReceiptTerminal = false

    @Volatile private var presentationObserved = false

    @Synchronized
    private fun persistLaunchReceipt(outcome: String = "IN_PROGRESS") {
        if (game == null || !::storage.isInitialized || launchReceiptTerminal) return
        runCatching {
            Ps3LaunchReceipt.write(
                root = storage.root,
                attemptId = launchReceiptId,
                engine = engine,
                outcome = outcome,
                hostPhase = hostPhase,
                lastStage = launchMachine.lastVerifiedStage.diagnosticCode,
                bootResult = rawBootResult,
                mediaKind = mediaKind,
                presentationObserved = presentationObserved,
                sample = report,
                process =
                    if (android.os.Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName() else null,
                pid = android.os.Process.myPid(),
                started = launchReceiptStarted,
                session = GameSessionCheckpoint(applicationContext).current()?.getProperty("session"),
            )
            if (outcome != "IN_PROGRESS") launchReceiptTerminal = true
        }
    }

    @Volatile private var mainProcessorState = "NOT_STARTED"

    @Volatile private var compilationProcessorState = "NOT_STARTED"

    private fun startArmsx3Processor(compilation: Boolean) {
        val label = if (compilation) "compiler" else "main-processor"

        fun update(state: String) {
            if (compilation) compilationProcessorState = state else mainProcessorState = state
        }

        Thread(
            {
                update("ENTERED")
                val result = runCatching { Ps3Native.process(compilation) }
                update(if (result.isSuccess) "RETURNED_${result.getOrNull()}" else "THREW")
                runOnUiThread {
                    if (!leaving && !failure) {
                        val message = "ARMSX3 $label service exited unexpectedly"
                        fail(IllegalStateException(message, result.exceptionOrNull()))
                    }
                }
            },
            "cartdeck-ps3-$label",
        ).apply { isDaemon = true }.start()
    }

    private fun recordHostPhase(phase: String) {
        hostPhase = phase
        if (!::storage.isInitialized) return
        // A durable breadcrumb before each risky JNI call, including calls that never return.
        runCatching {
            val evidence =
                java.util.Properties().apply {
                    setProperty("engine", engine)
                    setProperty("revision", activeRevision)
                    setProperty("core.sha256", activeSha)
                    setProperty("host.phase", phase)
                    setProperty("launch.stage", launchMachine.stage.diagnosticCode)
                    setProperty("boot.result", rawBootResult)
                    setProperty("media.kind", mediaKind)
                    setProperty("timestamp", System.currentTimeMillis().toString())
                    setProperty("gameplay", "UNVERIFIED")
                }
            val stageFile = File(storage.root, "host-stage.properties")
            com.swordfish.lemuroid.lib.storage.FirmwareEvidence.write(stageFile, evidence)
        }
        persistLaunchReceipt()
    }

    private val startupWatch = Ps3StartupWatch()
    private var startupRecovery by mutableStateOf(false)
    private var startupLabel by mutableStateOf("")
    private var startupEvidence = ""
    private var firstThreadSample = ""
    private var logStart = 0L
    private var lastPresentCount = 0L
    private var surfacePresentFloor = 0L

    private fun keepWaiting() {
        startupWatch.continueWaiting()
        startupRecovery = false
    }

    private fun nativeLogTail(): String =
        Ps3StartupEvidence.logTail(storage.root, retro, launchReceiptStarted, logStart)

    private var operational by mutableStateOf(false)
    private var viewportWidth = 0
    private var viewportHeight = 0

    @Volatile private var bootAccepted = false
    private var surfaceAttached by mutableStateOf(false)
    private var activeSha = ""
    private var retryEngine: String? = null
    private var booting = false
    private val preparation = com.swordfish.lemuroid.app.shared.game.LaunchPreparation()
    private var leaving = false
    private var foreground = false
    private var failure = false
    private var menu by mutableStateOf(false)
    private var loading by mutableStateOf(true)
    private var connected by mutableStateOf(false)
    private var message by mutableStateOf("Opening game")
    private var coreLibrary: File? = null
    private var activeRevision = ""
    private var report by mutableStateOf("PS3_PREPARING; gameplay=UNVERIFIED")
    private val reportCheckpoint = NativeReportCheckpoint()
    private val touchKeys = mutableSetOf<Int>()
    private val pivotGate =
        PivotArcHeldInputGate { action, code ->
            if (action == KeyEvent.ACTION_DOWN) touchKeys.add(code) else touchKeys.remove(code)
            send(0)
        }
    private val touchSticks = intArrayOf(128, 128, 128, 128)
    private val gripSlots = mutableMapOf<Int, Set<Int>>()
    private val rawPressed = mutableMapOf<Int, MutableSet<Int>>()
    private val menuShortcuts = mutableMapOf<Int, Set<Int>>()
    private val inputManager by lazy {
        com.swordfish.lemuroid.app.shared.input.InputDeviceManager(
            this,
            dagger.Lazy { com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper.getSharedPreferences(this) },
        )
    }
    private val pressed = mutableMapOf<Int, MutableSet<Int>>()
    private val sticks = mutableMapOf<Int, IntArray>()
    private val presence by lazy { GameplayControllerPresence(this) }
    private val settings by lazy {
        TouchControllerSettingsManager(getSharedPreferences("ps3-controller-layout", MODE_PRIVATE))
    }
    private var engine = "armsx3"
    private val retro: Boolean get() = engine == "rpcs3-libretro"
    private var nativeAudio by mutableStateOf<NativeGameplayAudio?>(null)
    private var menuPauseFeedback by mutableStateOf("Menu open. Engine pause is not confirmed.")
    private val menuHost by lazy {
        GameplayMenuHostAdapter(
            GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.PS3),
            pause = { if (retro) Ps3Libretro.nativePause(true) else Ps3Native.pause(true) },
            resume = { if (retro) Ps3Libretro.nativePause(false) else Ps3Native.pause(false) },
        )
    }
    private val firmware =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && loaded && !booting && !firmwareInstalling && game == null) {
                lifecycleScope.launch {
                    firmwareInstalling = true
                    loading = true
                    menu = false
                    message = "Validating and installing PS3 firmware"
                    var companionStatus = ""
                    runCatching {
                        withContext(Dispatchers.IO) {
                            requireNotNull(contentResolver.openInputStream(uri)).use(storage::queueFirmware)
                            val other = if (retro) "armsx3" else "rpcs3-libretro"
                            val sibling = Ps3Storage(filesDir.canonicalFile, other)
                            companionStatus =
                                runCatching {
                                    if (sibling.firmwareInstalled() || sibling.hasPendingFirmwareReplacement() ||
                                        sibling.stagedFirmware() != null || sibling.queuedFirmware.exists()
                                    ) {
                                        "$other kept its existing firmware."
                                    } else {
                                        storage.queuedFirmware.inputStream().use(sibling::queueFirmware)
                                        "$other has a selected PUP. Open its BIOS setup to install."
                                    }
                                }.getOrElse { "$other could not stage firmware. Retry from BIOS." }
                            installSelectedFirmware()
                        }
                    }.onSuccess { receipt ->
                        ready = storage.firmwareReady()
                        message = "$engine · Firmware installed. $companionStatus"
                        report = receipt + "\n" + message
                    }
                        .onFailure { fail(it) }
                    firmwareInstalling = false
                    loading = false
                    menu = true
                }
            }
        }

    /** Run only in setup, with the exclusive native process lease held. */
    private fun installSelectedFirmware(): String {
        val queued = storage.queuedFirmware
        val selected = if (queued.isFile) queued else storage.stagedFirmware()
        val pup = requireNotNull(selected) { "Select the official PS3UPDAT.PUP first." }
        storage.beginFirmwareEvidence(pup, activeRevision, activeSha)
        if (!storage.hasPendingFirmwareReplacement()) storage.beginFirmwareReplacement()
        var accepted = false
        var outcome = "PS3_FIRMWARE_NATIVE_NOT_RUN"
        var nativeInput = pup
        try {
            if (retro && pup == queued) {
                nativeInput = File(storage.guest, "PS3UPDAT.PUP")
                val backupPup = File(storage.backups, "staged-PUP-${java.util.UUID.randomUUID()}.pup")
                check(!nativeInput.exists() || nativeInput.renameTo(backupPup)) {
                    "Could not preserve the previous staged PUP."
                }
                check(pup.renameTo(nativeInput)) { "Could not stage PS3UPDAT.PUP." }
            }
            storage.markFirmwareInstallStarted()
            if (retro) {
                runActive = true
                outcome =
                    Ps3Libretro.nativeInstallFirmware(
                        storage.root.path,
                        nativeInput.path,
                        requireNotNull(coreLibrary).path,
                    )
                check(outcome == "PS3_FIRMWARE_NATIVE_ACCEPTED") { outcome }
            } else {
                val result = Ps3Native.install(nativeInput.inputStream().fdCompat(), true)
                outcome = if (result) "PS3_FIRMWARE_NATIVE_ACCEPTED" else "PS3_FIRMWARE_NATIVE_REJECTED"
                check(result) { outcome }
            }
            check(storage.firmwareInstalled()) {
                "Native installer returned success but required liblv2.sprx is missing."
            }
            accepted = true
        } finally {
            try {
                storage.finishFirmwareReplacement(accepted)
                storage.finishFirmwareEvidence(outcome, accepted)
                if (nativeInput != queued && nativeInput.isFile) {
                    val archive = File(storage.backups, "firmware-PUP-${java.util.UUID.randomUUID()}.pup")
                    check(nativeInput.renameTo(archive)) { "Could not archive staged firmware; source retained." }
                } else if (accepted) {
                    queued.delete()
                }
            } finally {
                runActive = false
            }
        }
        return buildString {
            append("engine=$engine\n")
            append("revision=$activeRevision\n")
            append("core.sha256=$activeSha\n")
            append("$outcome\n")
            append("firmware=${storage.firmwareStatus()}\n")
            append("gameplay=UNVERIFIED")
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
        engine = intent.getStringExtra("cartdeck.engine") ?: "armsx3"
        storage = Ps3Storage(filesDir.canonicalFile, engine)
        surface =
            SurfaceView(this).also {
                it.holder.addCallback(this)
                it.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> boot() }
            }
        val root = FrameLayout(this)
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(
            ComposeView(this).apply {
                setContent {
                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                            this@Ps3RuntimeActivity,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            XboxGameControls(
                                ::touch,
                                settings,
                                Ps3Engine.CONTROLLER,
                                connected,
                                game,
                                presentationAspect =
                                    NativeViewportPolicy.presentationAspect(
                                        NativeViewportPolicy.Host.PS3,
                                    ),
                                pivotSystem = SystemID.PLAYSTATION_3,
                                pivotGate = pivotGate,
                                onTogglePivotHold = { code ->
                                    if (operational && !menu && this@Ps3RuntimeActivity.foreground && !leaving) {
                                        pivotGate.toggleHold(code)
                                    }
                                },
                                canUseGrip = {
                                    operational && !menu && this@Ps3RuntimeActivity.foreground && !leaving
                                },
                                onGripMenu = ::openMenu,
                            ) { viewport ->
                                if (viewport.width() > 0 && viewport.height() > 0) {
                                    viewportWidth = viewport.width()
                                    viewportHeight = viewport.height()
                                    if (surface.width == viewportWidth && surface.height == viewportHeight) {
                                        surface.post { boot() }
                                    }
                                    surface.layoutParams =
                                        FrameLayout.LayoutParams(viewport.width(), viewport.height()).apply {
                                            leftMargin = viewport.left
                                            topMargin = viewport.top
                                        }
                                }
                            }
                            if (loading && !menu && !startupRecovery) {
                                val isSetupLaunch = intent.getBooleanExtra("cartdeck.setup", false) && game == null
                                CartdeckLoadingScreen(
                                    message = message,
                                    title = game?.displayName() ?: "PlayStation 3 setup",
                                    operationKind = if (isSetupLaunch) "Firmware setup" else "PlayStation 3",
                                    stageLabel = startupLabel.ifBlank { launchStage.playerLabel },
                                    onCancel = { leave() },
                                    cancelling = preparation.cancelling.collectAsState().value,
                                )
                            }
                            if (!menu && operational && connected) {
                                androidx.compose.material3.TextButton(
                                    onClick = ::openMenu,
                                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd),
                                ) { androidx.compose.material3.Text("Menu") }
                            }
                            if (menu || startupRecovery) {
                                val engineName =
                                    com.swordfish.lemuroid.app.mobile.feature.console.ps3EngineDisplayName(engine)
                                val engineSummary = "PS3 · $engineName"
                                val hasOperationalGameplay = operational && surfaceAttached && !failure && game != null
                                val isSetupMode =
                                    game == null || intent.getBooleanExtra("cartdeck.setup", false)
                                if (!hasOperationalGameplay) {
                                    val alternateId =
                                        com.swordfish.lemuroid.app.mobile.feature.console.ps3AlternateEngineId(engine)
                                    val alternateAvailable by produceState(false, alternateId) {
                                        value =
                                            withContext(Dispatchers.IO) {
                                                Ps3Engine.readiness(this@Ps3RuntimeActivity, alternateId) == null
                                            }
                                    }
                                    val cause =
                                        if (startupRecovery) {
                                            Ps3RecoveryCause.STARTUP_WAIT
                                        } else {
                                            com.swordfish.lemuroid.app.mobile.feature.console.Ps3RecoveryClassifier
                                                .classify(
                                                    isSetupMode = isSetupMode,
                                                    setupSucceeded = isSetupMode && !failure && storage.firmwareReady(),
                                                    firmwareReady = storage.firmwareReady(),
                                                    message = message,
                                                    report = report,
                                                )
                                        }
                                    com.swordfish.lemuroid.app.mobile.feature.console.Ps3SetupAndRecoveryScreen(
                                        title = game?.displayName() ?: "PlayStation 3 setup",
                                        engineId = engine,
                                        isSetupMode = isSetupMode,
                                        cause = cause,
                                        message = message,
                                        diagnosticReport = report,
                                        canRetry = game != null && !leaving,
                                        canTryAlternateEngine = game != null && alternateAvailable && !leaving,
                                        canImportFirmware = loaded && !booting && game == null && !firmwareInstalling,
                                        onRetry = {
                                            retryEngine = engine
                                            leave(true)
                                        },
                                        onTryAlternateEngine = {
                                            retryEngine = alternateId
                                            leave(true)
                                        },
                                        onOpenSetup = {
                                            startActivity(
                                                Intent(
                                                    this@Ps3RuntimeActivity,
                                                    Ps3ManagementActivity::class.java,
                                                ).putExtra("engine", engine),
                                            )
                                        },
                                        onImportFirmware = { firmware.launch(arrayOf("*/*")) },
                                        onCopyReport = {
                                            (
                                                getSystemService(
                                                    CLIPBOARD_SERVICE,
                                                ) as ClipboardManager
                                            ).setPrimaryClip(ClipData.newPlainText("PS3 engine report", report))
                                        },
                                        onReportProblem = {
                                            checkpointSession()
                                            val supportReport =
                                                com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.report(
                                                    this@Ps3RuntimeActivity,
                                                    game?.displayName() ?: "PS3 setup",
                                                    "PlayStation 3",
                                                    engineName,
                                                    report,
                                                    game,
                                                )
                                            startActivity(
                                                com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(
                                                    this@Ps3RuntimeActivity,
                                                    report = supportReport,
                                                    game = game,
                                                ),
                                            )
                                        },
                                        onReturnToShelf = ::leave,
                                        onKeepWaiting = if (startupRecovery) ::keepWaiting else null,
                                    )
                                } else {
                                    XboxGameMenu(
                                        game = game,
                                        title = game?.displayName() ?: "PlayStation 3",
                                        engineInfo = engineSummary,
                                        capabilities =
                                            XboxMenuCapabilities(
                                                false,
                                                false,
                                                Ps3Engine.store(filesDir, engine).canRollback(),
                                                resume = true,
                                            ),
                                        pauseFeedback = menuPauseFeedback,
                                        canResume = !leaving,
                                        onResume = ::closeMenu,
                                        onRestart = { leave(reopen = true) },
                                        onReturnToShelf = ::leave,
                                        supportDiagnostic = { report },
                                        supportReportFactory = {
                                            checkpointSession()
                                            com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.report(
                                                this@Ps3RuntimeActivity,
                                                game?.displayName() ?: "PS3 gameplay",
                                                "PlayStation 3",
                                                engineName,
                                                report,
                                                game,
                                            )
                                        },
                                        onCopyReport = {
                                            (
                                                getSystemService(
                                                    CLIPBOARD_SERVICE,
                                                ) as ClipboardManager
                                            ).setPrimaryClip(ClipData.newPlainText("PS3 engine report", report))
                                        },
                                        onProbe = {},
                                        onPreviousEngine = {
                                            if (Ps3Engine.store(filesDir, engine).rollback()) {
                                                message = "Previous engine selected. Reopen from Shelf; saves retained."
                                            }
                                        },
                                        console = "PlayStation 3",
                                        audio =
                                            nativeAudio?.takeIf { it.available }?.let { audio ->
                                                {
                                                    GameplayAudioPanel(
                                                        audio.selection,
                                                        system = SystemID.PLAYSTATION_3,
                                                        onChange = audio::update,
                                                        onReset = { audio.update(null) },
                                                    )
                                                }
                                            },
                                        storageHelp =
                                            "PS3 saves use the selected virtual user's HDD. " +
                                                "Save states are unavailable. $message",
                                        recovery = {
                                            GameMenuLink("PS3 setup, profiles and save management") {
                                                startActivity(
                                                    Intent(
                                                        this@Ps3RuntimeActivity,
                                                        Ps3ManagementActivity::class.java,
                                                    ).putExtra("engine", engine),
                                                )
                                            }
                                        },
                                    ) {
                                        XboxMenuControls(
                                            settings,
                                            Ps3Engine.CONTROLLER,
                                            physicalMapping = { physicalMapping.Panel() },
                                            game = game,
                                        ) { orientation, edit ->
                                            lifecycleScope.launch {
                                                settings.storeSettings(
                                                    Ps3Engine.CONTROLLER,
                                                    orientation,
                                                    edit,
                                                )
                                            }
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
                    when {
                        startupRecovery -> keepWaiting()
                        !menu -> openMenu()
                        operational && surfaceAttached && !failure -> closeMenu()
                        else -> leave()
                    }
                }
            },
        )
        preparation.start(lifecycleScope) launch@{
            runCatching {
                withContext(Dispatchers.IO) {
                    GameProcessLock.acquireExclusive(this@Ps3RuntimeActivity)
                    advanceLaunchStage(
                        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.STORAGE_ACCESS_ACQUIRED,
                    )
                    if (intent.getBooleanExtra("cartdeck.package-only", false) ||
                        intent.getBooleanExtra("cartdeck.package-recover", false)
                    ) {
                        LegacySafeSaveAccess.requireOwner(this@Ps3RuntimeActivity)
                        require(engine in setOf("armsx3", "rpcs3-libretro"))
                    }
                    if (intent.getBooleanExtra("cartdeck.package-recover", false)) {
                        Ps3PackageInstall.recover(storage)
                        return@withContext
                    }
                    check(!Ps3PackageInstall.pending(storage)) {
                        "Recover the interrupted PS3 package installation from CARTVAULT first."
                    }
                    if (retro) logStart = File(storage.root, "native-core.log").length()
                    NativeSessionJournal.begin(this@Ps3RuntimeActivity, "PS3", storage.root)
                    recordHostPhase("ENGINE_READINESS")
                    Ps3Engine.readiness(this@Ps3RuntimeActivity, engine)?.let { error(it) }
                    recordHostPhase("ENGINE_INSTALL_AND_HASH")
                    val selected = Ps3Engine.install(this@Ps3RuntimeActivity, engine)
                    coreLibrary = selected.core
                    activeSha = selected.properties.getProperty("core.sha256")
                    activeRevision = selected.properties.getProperty("revision")
                    if (storage.profiles().isEmpty()) storage.create("Player 1")
                    val profile = storage.profiles().first { it.selected }
                    check(storage.guest.mkdirs() || storage.guest.isDirectory)
                    if (storage.firmwareInstallInterrupted()) {
                        storage.finishFirmwareReplacement(false)
                        storage.finishFirmwareEvidence("PS3_FIRMWARE_INTERRUPTED_ROLLED_BACK", false)
                        val pup = File(storage.guest, "PS3UPDAT.PUP")
                        if (pup.exists()) {
                            val backup = File(storage.backups, "interrupted-PUP-${java.util.UUID.randomUUID()}.pup")
                            check(pup.renameTo(backup))
                        }
                    }
                    val config = File(storage.guest, "config").apply { mkdirs() }
                    val path = storage.guest.canonicalPath.replace("'", "''") + "/"
                    File(config, "vfs.yml").writeText("\"$(EmulatorDir)\": '$path'\n")
                    recordHostPhase("NATIVE_LIBRARY_LOAD")
                    if (retro) {
                        File(storage.guest, "cartdeck-user.txt").writeText(profile.id)
                        Ps3Libretro.load()
                        recordHostPhase("LIBRETRO_HOST_PREPARE")
                        Ps3Libretro.nativePrepare()
                    } else {
                        Ps3Native.loadBridge()
                        check(Ps3Native.load(requireNotNull(coreLibrary).path))
                        recordHostPhase("ARMSX3_NATIVE_INITIALIZE")
                        val privateCache = File(cacheDir, "ps3/armsx3").apply { check(isDirectory || mkdirs()) }
                        val soc = "${android.os.Build.SOC_MANUFACTURER} ${android.os.Build.SOC_MODEL}"
                        check(Ps3Native.initialize(storage.guest.path, profile.id, privateCache.path, soc)) {
                            "PS3 initialization failed"
                        }
                        recordHostPhase("ARMSX3_PROCESSOR_THREADS_START")
                        startArmsx3Processor(false)
                        startArmsx3Processor(true)
                    }
                    loaded = true
                    if (game != null) {
                        withContext(Dispatchers.Main) {
                            nativeAudio =
                                NativeGameplayAudio(
                                    this@Ps3RuntimeActivity,
                                    SystemID.PLAYSTATION_3,
                                    game?.cartridgeId,
                                    if (retro) Ps3Libretro::nativeSetGain else Ps3Native::setGain,
                                ).also { it.start(foreground) }
                        }
                    }
                    advanceLaunchStage(
                        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.NATIVE_ENGINE_INITIALIZED,
                    )
                }
                ready = storage.firmwareReady()
                if (ready) {
                    advanceLaunchStage(com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.FIRMWARE_READY)
                }
                if (loaded) recordHostPhase(if (ready) "WAITING_FOR_GAME_SURFACE" else "FIRMWARE_NOT_READY")
                if (intent.getBooleanExtra("cartdeck.package-recover", false)) {
                    report = "Interrupted title installation recovered. Retained files were verified."
                    message = report
                    loading = false
                    menu = true
                    return@launch
                }
                if (intent.getBooleanExtra("cartdeck.package-only", false)) {
                    check(ready && storage.firmwareInstalled()) { "Installed PS3 firmware is required." }
                    val source = requireNotNull(intent.data)
                    val title = requireNotNull(intent.getStringExtra("cartdeck.package-title"))
                    message = "Installing PS3 game package"
                    val result =
                        withContext(Dispatchers.IO) {
                            LegacySafeSaveAccess.requireOwner(this@Ps3RuntimeActivity)
                            Ps3PackageInstall.install(this@Ps3RuntimeActivity, storage, source, title) { staged ->
                                if (retro) {
                                    runActive = true
                                    try {
                                        Ps3Libretro.nativeRun(
                                            surface.holder.surface,
                                            storage.root.path,
                                            staged.path,
                                            0,
                                            requireNotNull(coreLibrary).path,
                                            staged.parentFile!!.path,
                                        )
                                        Regex("(?m)^package_installed=1$").containsMatchIn(Ps3Libretro.nativeReport())
                                    } finally {
                                        runActive = false
                                    }
                                } else {
                                    Ps3Native.install(staged.inputStream().fdCompat(), false)
                                }
                            }
                        }
                    report = "Installed ${result.titleId}. Game metadata confirmed."
                    message = report
                    loading = false
                    menu = true
                    return@launch
                }
                if (intent.getBooleanExtra("cartdeck.setup", false) && game == null) {
                    if (storage.queuedFirmware.isFile || (!ready && storage.stagedFirmware() != null)) {
                        firmwareInstalling = true
                        message = "Installing PlayStation 3 firmware"
                        try {
                            report = withContext(Dispatchers.IO) { installSelectedFirmware() }
                            ready = storage.firmwareReady()
                            message =
                                "${com.swordfish.lemuroid.app.mobile.feature.console.ps3EngineDisplayName(engine)} · " +
                                "Firmware installed."
                        } finally {
                            firmwareInstalling = false
                        }
                    } else {
                        firmware.launch(arrayOf("*/*"))
                    }
                    loading = false
                    menu = true
                    return@launch
                }
                if (!ready) {
                    loading = false
                    message =
                        "${com.swordfish.lemuroid.app.mobile.feature.console.ps3EngineDisplayName(engine)} · " +
                        "${storage.firmwareStatus()}. Open PS3 Setup to install firmware."
                    report = message
                    menu = true
                    checkpointSession()
                    return@launch
                } else if (game != null) {
                    boot()
                } else {
                    loading = false
                    menu = true
                }
                val playInterval = com.swordfish.lemuroid.app.gemrating.GemPlayInterval()
                val checkpoint = GameSessionCheckpoint(applicationContext)
                val memoryTrace = Ps3MemoryTrace()
                val startupCheckpoint = NativeReportCheckpoint(1000L)
                var ps3TickCount = 0L
                while (!leaving && loaded && !failure) {
                    delay(500)
                    if (leaving || failure) break
                    val generation = surfaceGeneration
                    val acceptedAtSample = bootAccepted
                    val (state, framePeriod) =
                        withContext(Dispatchers.IO) {
                            if (retro) -1 to 0L else Ps3Native.state() to Ps3Native.framePeriod()
                        }
                    val nativeReport =
                        withContext(Dispatchers.IO) {
                            if (retro) Ps3Libretro.nativeReport() else Ps3Native.startupReport()
                        }
                    if (leaving || failure) break
                    val sample = Ps3RuntimeSample(nativeReport)
                    if (retro && runActive && sample.bootAccepted && !bootAccepted) {
                        bootAccepted = true
                        rawBootResult = "ACCEPTED_BY_CORE"
                        launchMachine.onBootAccepted(android.os.SystemClock.elapsedRealtime())
                        recordHostPhase("LIBRETRO_BOOT_ACCEPTED")
                    }
                    lastState =
                        if (retro) {
                            sample.guestState?.let { "${Ps3Engine.armsx3StateName(it)} ($it)" }
                                ?: "AWAITING_GUEST_STATE"
                        } else {
                            "${Ps3Engine.armsx3StateName(state)} ($state)"
                        }
                    val thermal =
                        withContext(Dispatchers.IO) {
                            com.swordfish.lemuroid.app.shared.game.ThermalStatusMonitor.read(applicationContext)
                        }
                    val memorySample = withContext(Dispatchers.IO) { memoryEvidence() }
                    val memoryHistory = memoryTrace.record(android.os.SystemClock.elapsedRealtime(), memorySample)
                    val armsNativeEvidence =
                        if (retro) {
                            null
                        } else {
                            withContext(Dispatchers.IO) {
                                Ps3Native.compileState() to Ps3Native.rsxThreadId()
                            }
                        }
                    if (generation != surfaceGeneration || leaving || failure) continue
                    val watchStartup =
                        game != null && booting && !presentationObserved &&
                            (runActive || bootAccepted || hostPhase == "ARMSX3_NATIVE_BOOT")
                    val timing =
                        if (watchStartup) {
                            startupWatch.observe(
                                nowMs = android.os.SystemClock.elapsedRealtime(),
                                step = "$lastState/${sample.step}",
                                work = sample.startupWork,
                                active = foreground && surfaceAttached && !menu && state != 4 && sample.guestState != 4,
                            )
                        } else {
                            null
                        }
                    if (timing != null && (timing.capture || timing.offerRecovery && !startupRecovery)) {
                        val rsxTid = armsNativeEvidence?.second?.toLong()
                        startupEvidence =
                            withContext(Dispatchers.IO) {
                                val ppu = Ps3StartupEvidence.threadState(sample.ppuTid)
                                val rsx = Ps3StartupEvidence.threadState(rsxTid)
                                if (timing.capture) firstThreadSample = "ppu=$ppu,rsx=$rsx"
                                buildString {
                                    appendLine("initial_thread_sample=$firstThreadSample")
                                    appendLine("startup_capture=${sample.step ?: lastState}@${timing.idleMs}ms")
                                    appendLine("ppu_thread_sample=$ppu")
                                    appendLine("rsx_thread_sample=$rsx")
                                    appendLine("startup_log=${nativeLogTail().ifBlank { "UNAVAILABLE" }}")
                                }
                            }
                    }
                    if (generation != surfaceGeneration || leaving || failure) continue
                    if (timing?.offerRecovery == true && !startupRecovery && foreground) {
                        release()
                        startupRecovery = true
                    }
                    if (timing?.idleMs == 0L) startupRecovery = false
                    report =
                        buildString {
                            appendLine("engine=$engine")
                            appendLine("engine_revision=$activeRevision")
                            appendLine("selectedEngineVersion=$activeRevision")
                            appendLine("selectedEngineSHA256=$activeSha")
                            appendLine("viewport=${surface.width}x${surface.height}")
                            appendLine("surface_attached=$surfaceAttached")
                            appendLine("frame_period_ns=$framePeriod")
                            appendLine("native_state=$lastState")
                            appendLine("launch_stage=${launchMachine.stage.diagnosticCode}")
                            if (!retro) {
                                val progress = com.armsx3.core.ProgressRepository
                                appendLine("guest_progress=${progress.message.take(240)}")
                                appendLine("guest_progress_count=${progress.value}/${progress.maximum}")
                                appendLine("main_processor=$mainProcessorState")
                                appendLine("compilation_processor=$compilationProcessorState")
                                val compile = armsNativeEvidence?.first ?: 0
                                appendLine("ppu_compile_state=$compile")
                                appendLine("rsx_thread_id=${armsNativeEvidence?.second ?: 0}")
                            }
                            appendLine("host_phase=$hostPhase")
                            appendLine("boot_result=$rawBootResult")
                            appendLine("media_kind=$mediaKind")
                            appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                            appendLine("android_api=${android.os.Build.VERSION.SDK_INT}")
                            appendLine("first_frame=$frameEvidence")
                            appendLine("firmware=${storage.firmwareInstalled()}")
                            appendLine("profile=${storage.profiles().firstOrNull { it.selected }?.id}")
                            appendLine("thermal=${thermal?.summary() ?: "UNAVAILABLE"}")
                            append(memorySample)
                            appendLine("trace_sec_rss_avail_heap_kib=$memoryHistory")
                            appendLine(nativeReport)
                            timing?.let {
                                appendLine("startup_idle_ms=${it.idleMs}")
                                appendLine("startup_step_ms=${it.stepMs}")
                            }
                            append(startupEvidence)
                            appendLine("gameplay=UNVERIFIED")
                        }
                    if (retro) {
                        withContext(Dispatchers.IO) { completeFirmwareInstall(report) }
                    }
                    if (!retro && sample.dispatchFailed) error("The native PS3 CPU startup callback failed.")
                    val rawProgress = com.armsx3.core.ProgressRepository.message
                    sample.guestPresents?.let { lastPresentCount = it }
                    val freshImage = sample.guestPresents?.let { it > surfacePresentFloor } ?: true
                    val presented = retro && (sample.presented || sample.legacyImage) && runActive
                    val activeFrame: Boolean
                    if (retro) {
                        activeFrame = presented && freshImage
                        if (!operational && runActive && sample.bootAccepted) {
                            val retroStage =
                                if (sample.running) {
                                    com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.GUEST_RUNNING
                                } else {
                                    com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.GUEST_INITIALIZATION
                                }
                            if (launchStage != retroStage) advanceLaunchStage(retroStage)
                            message = retroStage.playerLabel
                        }
                    } else if (booting && acceptedAtSample && !leaving) {
                        when (
                            val decision =
                                launchMachine.evaluateArmsx3Sample(
                                    state = state,
                                    framePeriodNs = framePeriod,
                                    progressMessage = rawProgress,
                                    nowMs = android.os.SystemClock.elapsedRealtime(),
                                )
                        ) {
                            is com.swordfish.lemuroid.app.shared.game.ps3.Armsx3SampleDecision.ConfirmedFailure ->
                                error(decision.reason)
                            is com.swordfish.lemuroid.app.shared.game.ps3.Armsx3SampleDecision.Continue -> {
                                if (launchStage != decision.stage) {
                                    launchStage = decision.stage
                                    checkpointSession()
                                }
                                if (!operational) {
                                    message =
                                        if (!surfaceAttached) {
                                            "Preparing display"
                                        } else {
                                            decision.playerStatus
                                        }
                                }
                                activeFrame = decision.hasFrameTiming && sample.armsQueueReady && freshImage
                            }
                        }
                    } else {
                        activeFrame =
                            sample.armsQueueReady && freshImage &&
                            Ps3Engine.hasFrameTiming(acceptedAtSample, state, framePeriod)
                        if (!operational && booting) {
                            message = rawProgress.ifBlank { launchStage.playerLabel }
                        }
                    }
                    if (generation != surfaceGeneration) continue
                    if (timing != null && foreground && surfaceAttached && !menu && state != 4) {
                        startupLabel = if (retro) launchStage.playerLabel else sample.operation()
                        val elapsed = "${timing.stepMs / 1000}s"
                        val work = if (retro) "" else sample.workLabel()
                        message = if (work.isBlank()) "Elapsed $elapsed" else "$work · $elapsed"
                        if (startupRecovery) message = "$startupLabel · $elapsed"
                    }
                    if (activeFrame && surfaceAttached && !operational && foreground && !leaving && !failure) {
                        if (retro && sample.presented && !awaitingNewSurface) {
                            frameEvidence = "NATIVE_PRESENT"
                        } else if (frameEvidence != "SURFACE_BUFFER") {
                            probeFirstBuffer()
                        }
                        operational = frameEvidence == "NATIVE_PRESENT" || frameEvidence == "SURFACE_BUFFER"
                        if (operational) {
                            startupRecovery = false
                            startupLabel = ""
                            presentationObserved = true
                            awaitingNewSurface = false
                            launchMachine.onFirstFramePresented()
                            launchStage = launchMachine.stage
                            recordHostPhase("FIRST_PRESENTATION_EVIDENCE")
                        }
                    }
                    if (activeFrame && surfaceAttached && foreground && !menu && booting) {
                        ps3TickCount++
                    }
                    val stage =
                        "$lastState:$launchStage:$activeFrame:${sample.step}:$startupRecovery:${timing?.capture}"
                    val now = android.os.SystemClock.elapsedRealtime()
                    val checkpointRate = if (presentationObserved) reportCheckpoint else startupCheckpoint
                    if (checkpointRate.due(now, stage)) {
                        val interval =
                            playInterval.sample(
                                now,
                                ps3TickCount,
                                foreground && !menu && booting && activeFrame,
                            )
                        val snapshot = report.take(16384)
                        withContext(Dispatchers.IO) {
                            File(storage.root, "last-report.txt").writeText(snapshot)
                            persistLaunchReceipt()
                            val checkpointRecord = checkpoint.current()
                            val checkpointSession = checkpointRecord?.getProperty("session")
                            val statsPlayer = checkpointRecord?.getProperty("statsPlayer")
                            val statsCartridge = checkpointRecord?.getProperty("cartridgeId") ?: game?.cartridgeId
                            val statsOrigin =
                                checkpointRecord?.getProperty("gemOrigin")
                                    ?: intent.getStringExtra("cartdeck.gemOrigin")
                            if (interval != null && checkpointSession != null &&
                                statsPlayer != null && !statsCartridge.isNullOrBlank()
                            ) {
                                runCatching {
                                    com.swordfish.lemuroid.app.gemrating.GemActivityStats(applicationContext).record(
                                        statsPlayer,
                                        statsCartridge,
                                        SystemID.PLAYSTATION_3.dbname,
                                        checkpointSession,
                                        interval,
                                        statsOrigin,
                                    )
                                }
                            }
                            val fields =
                                buildMap {
                                    putAll(sessionFields())
                                    put("selectedEngineVersion", activeRevision ?: "UNKNOWN")
                                    put("nativeState", lastState)
                                    put("lastNativeSampleAt", System.currentTimeMillis().toString())
                                    thermal?.let { put("thermalStatus", it.summary()) }
                                }
                            checkpoint.observe(
                                if (operational) "PRESENTED" else launchMachine.lastVerifiedStage.diagnosticCode,
                                fields,
                            )
                        }
                    }
                    if (operational) loading = false
                }
            }.onFailure(::fail)
        }
    }

    private fun completeFirmwareInstall(nativeReport: String) {
        if (!storage.hasPendingFirmwareReplacement()) return
        val status =
            Regex("(?m)^firmware_install_status=(-?[0-9]+)$")
                .find(nativeReport)?.groupValues?.get(1)?.toIntOrNull() ?: return
        if (status == 0) return
        val verified = status == 1 && storage.firmwareInstalled()
        storage.finishFirmwareReplacement(verified)
        if (!verified) {
            val pup = File(storage.guest, "PS3UPDAT.PUP")
            if (pup.exists()) check(pup.renameTo(File(storage.root, "rejected-PS3UPDAT.PUP")))
            error("Native PS3 firmware installation failed; previous firmware was restored")
        }
    }

    private fun boot() {
        if (game == null || !loaded || !ready || booting || !foreground || leaving || failure ||
            viewportWidth <= 0 || viewportHeight <= 0 ||
            surface.width != viewportWidth || surface.height != viewportHeight ||
            !surface.holder.surface.isValid || menu
        ) {
            return
        }
        booting = true
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (!retro) {
                        recordHostPhase("ARMSX3_SURFACE_ATTACH")
                        if (!surfaceAttached) {
                            check(Ps3Native.surface(surface.holder.surface, 0, surface.width, surface.height)) {
                                "Could not attach the PS3 display surface. Retry or try the other engine."
                            }
                            surfaceAttached = true
                        }
                    }
                    advanceLaunchStage(
                        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.RENDERING_SURFACE_PREPARED,
                    )
                    runOnUiThread { message = "Preparing game files" }
                    checkpointSession()
                    val current = game ?: error("Open a PS3 cartridge from Shelf")
                    recordHostPhase("MEDIA_STAGING")
                    var media = Ps3Content.stage(this@Ps3RuntimeActivity, current, storage.root)
                    mediaKind = if (media.isDirectory) "FOLDER" else media.extension.uppercase(java.util.Locale.ROOT)
                    recordHostPhase("MEDIA_STAGED")
                    advanceLaunchStage(com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.GAME_MEDIA_STAGED)
                    var packageTitle: String? = null
                    var packageReceipt: File? = null
                    if (media.extension.equals("pkg", true)) {
                        packageTitle = com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata.pkg(
                            media.inputStream().use { it.readNBytesCompat(128) }, media.length(),
                        ) ?: error("Invalid PS3 package")
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        media.inputStream().use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                digest.update(buffer, 0, count)
                            }
                        }
                        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                        packageReceipt = File(storage.root, "installed-packages/$hash")
                        val installed = File(storage.guest, "dev_hdd0/game/$packageTitle/PARAM.SFO")
                        if (packageReceipt.isFile && installed.isFile &&
                            File(installed.parentFile, "USRDIR/EBOOT.BIN").isFile
                        ) {
                            media = if (retro) installed else File(installed.parentFile, "USRDIR/EBOOT.BIN")
                        }
                    }
                    if (retro) {
                        if (media.isDirectory) {
                            val direct = File(media, "PARAM.SFO")
                            media = if (direct.isFile) direct else File(media, "PS3_GAME/PARAM.SFO")
                        }
                        check(media.isFile) { "PS3 executable metadata is missing" }
                        if (storage.hasPendingFirmwareReplacement()) storage.markFirmwareInstallStarted()
                        surfaceAttached = surface.holder.surface.isValid
                        runActive = true
                        advanceLaunchStage(
                            com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.NATIVE_BOOT_REQUESTED,
                        )
                        runOnUiThread { message = "Starting game" }
                        recordHostPhase("LIBRETRO_NATIVE_RUN")
                        val result =
                            try {
                                Ps3Libretro.nativeRun(
                                    surface.holder.surface,
                                    storage.root.path,
                                    media.path,
                                    0,
                                    requireNotNull(coreLibrary).path,
                                    media.parentFile!!.path,
                                )
                            } finally {
                                try {
                                    completeFirmwareInstall(Ps3Libretro.nativeReport())
                                } finally {
                                    runActive = false
                                }
                            }
                        if (!bootAccepted) rawBootResult = result
                        recordHostPhase("LIBRETRO_NATIVE_RETURN")
                        val pkgInstalled =
                            packageTitle != null &&
                                Regex("(?m)^package_installed=1$").containsMatchIn(Ps3Libretro.nativeReport())
                        when (
                            val decision =
                                launchMachine.evaluateLibretroReturn(
                                    result = result,
                                    leaving = leaving,
                                    packageInstalled = pkgInstalled,
                                )
                        ) {
                            com.swordfish.lemuroid.app.shared.game.ps3.LibretroReturnDecision.ControlledExit ->
                                return@withContext
                            com.swordfish.lemuroid.app.shared.game.ps3.LibretroReturnDecision.PackageInstalled -> {
                                val installed = File(storage.guest, "dev_hdd0/game/$packageTitle/PARAM.SFO")
                                check(installed.isFile && File(installed.parentFile, "USRDIR/EBOOT.BIN").isFile) {
                                    "Package installed additional content; open its base game cartridge."
                                }
                                packageReceipt?.let {
                                    check(it.parentFile!!.mkdirs() || it.parentFile!!.isDirectory)
                                    it.writeText("native_package_install=SUCCESS")
                                }
                                withContext(Dispatchers.Main) { leave(reopen = true) }
                                return@withContext
                            }
                            is com.swordfish.lemuroid.app.shared.game.ps3.LibretroReturnDecision.ConfirmedFailure ->
                                error(decision.reason)
                        }
                    }
                    if (media.extension.equals("pkg", true)) {
                        check(
                            Ps3Native.install(media.inputStream().fdCompat(), false),
                        ) { "PS3 package installation failed" }
                        packageReceipt?.let {
                            check(it.parentFile!!.mkdirs() || it.parentFile!!.isDirectory)
                            it.writeText("native_package_install=SUCCESS")
                        }
                        val id =
                            com.swordfish.lemuroid.lib.storage.ps3.Ps3Metadata.pkg(
                                media.inputStream().use {
                                    it.readNBytesCompat(128)
                                },
                                media.length(),
                            ) ?: error("Invalid PS3 package")
                        media = File(storage.guest, "dev_hdd0/game/$id/USRDIR/EBOOT.BIN")
                    }
                    media =
                        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStateMachine.validateArmsx3BootTarget(media)
                    advanceLaunchStage(
                        com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchStage.NATIVE_BOOT_REQUESTED,
                    )
                    runOnUiThread { message = "Starting game" }
                    recordHostPhase("ARMSX3_NATIVE_BOOT")
                    com.armsx3.core.ProgressRepository.evidenceListener = ::persistGuestProgress
                    val result = Ps3Native.boot(media.path)
                    rawBootResult = "${Ps3Engine.armsx3BootResultName(result)} ($result)"
                    // The pinned upstream frontend also accepts AlreadyAdded (15).
                    // Guest state and real presentation are still required before gameplay.
                    bootAccepted = result == 0 || result == 15
                    recordHostPhase(if (bootAccepted) "ARMSX3_BOOT_ACCEPTED" else "ARMSX3_BOOT_REJECTED")
                    check(bootAccepted) {
                        "Could not start PS3 game ($rawBootResult). " +
                            "Check firmware, disc files and required user licences."
                    }
                    launchMachine.onBootAccepted(android.os.SystemClock.elapsedRealtime())
                    runOnUiThread {
                        launchStage = launchMachine.stage
                        message = launchStage.playerLabel
                    }
                }
            }.onFailure(::fail)
        }
    }

    // RSX timing alone can advance without any image reaching the Android window.
    // Sample only the game SurfaceView. Never retain or report pixel data.
    private fun probeFirstBuffer() {
        if (probingSurface || !surface.holder.surface.isValid) return
        if (android.os.Build.VERSION.SDK_INT < 24) {
            error("PS3 display verification requires Android 7 or later.")
        }
        val generation = surfaceGeneration
        val pixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        probingSurface = true
        try {
            android.view.PixelCopy.request(surface, pixel, { result ->
                pixel.recycle()
                probingSurface = false
                if (generation == surfaceGeneration && surfaceAttached && foreground && !leaving && !failure) {
                    when (result) {
                        android.view.PixelCopy.SUCCESS -> frameEvidence = "SURFACE_BUFFER"
                        android.view.PixelCopy.ERROR_SOURCE_NO_DATA -> frameEvidence = "AWAITING_BUFFER"
                        else -> {
                            frameEvidence = "DISPLAY_CHECK_FAILED_$result"
                            fail(
                                IllegalStateException(
                                    "Cannot verify the PS3 display ($result). Retry or switch engines.",
                                ),
                            )
                        }
                    }
                }
            }, android.os.Handler(mainLooper))
        } catch (error: IllegalArgumentException) {
            probingSurface = false
            pixel.recycle()
            if (surface.holder.surface.isValid) throw error
        }
    }

    private fun stageName() =
        when {
            failure -> "FAILED"
            !ready -> "FIRMWARE_REQUIRED"
            !surfaceAttached -> "WAITING_FOR_SURFACE"
            operational -> if (frameEvidence == "NATIVE_PRESENT") "PRESENTED" else "SURFACE_BUFFER_OBSERVED"
            bootAccepted -> "WAITING_FOR_FRAME"
            runActive -> "WAITING_FOR_BOOT"
            else -> "PREPARING_MEDIA"
        }

    private fun memoryEvidence(): String =
        buildString {
            runCatching {
                val info = android.app.ActivityManager.MemoryInfo()
                getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
                appendLine("system_total_memory_kib=${info.totalMem / 1024}")
                appendLine("system_available_memory_kib=${info.availMem / 1024}")
                appendLine("system_low_memory=${info.lowMemory}")
                appendLine("system_low_threshold_kib=${info.threshold / 1024}")
                appendLine("native_heap_allocated_kib=${android.os.Debug.getNativeHeapAllocatedSize() / 1024}")
            }
            runCatching {
                File("/proc/self/status").useLines { lines ->
                    lines.forEach { line ->
                        val key =
                            when {
                                line.startsWith("RssAnon:") -> "process_rss_anon_kib"
                                line.startsWith("RssFile:") -> "process_rss_file_kib"
                                line.startsWith("RssShmem:") -> "process_rss_shmem_kib"
                                line.startsWith("VmSwap:") -> "process_swap_kib"
                                line.startsWith("VmRSS:") -> "process_rss_kib"
                                line.startsWith("VmHWM:") -> "process_peak_rss_kib"
                                else -> null
                            }
                        if (key != null) {
                            val value = line.substringAfter(':').trim().takeWhile(Char::isDigit)
                            value.toLongOrNull()?.let { appendLine("$key=$it") }
                        }
                    }
                }
            }
        }

    private fun sessionFields() =
        mapOf(
            "actualEngine" to engine,
            "selectedEngineVersion" to activeRevision,
            "selectedEngineSHA256" to activeSha,
            "host" to if (retro) "RPCS3 Libretro" else "ARMSX3 Android",
            "renderer" to if (surfaceAttached) "Vulkan surface attached" else "Surface unavailable",
            "nativePresentation" to stageName(),
            "nativeState" to lastState,
            "frameProgress" to frameEvidence,
            "runtimeReceipt" to "firmware=${storage.firmwareStatus()} | boot=$bootAccepted",
        )

    private fun checkpointSession() {
        val checkpoint = GameSessionCheckpoint(applicationContext)
        val record = checkpoint.current() ?: return
        if (game?.cartridgeId != record.getProperty("cartridgeId")) return
        val verifiedStage = if (operational) stageName() else launchMachine.lastVerifiedStage.diagnosticCode
        checkpoint.observe(verifiedStage, sessionFields(), record.getProperty("session"))
    }

    private fun fail(error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        val lastVerifiedStage = launchMachine.lastVerifiedStage.diagnosticCode
        launchMachine.onConfirmedFailure()
        launchStage = launchMachine.stage
        failure = true
        loading = false
        message = error.message?.take(1024) ?: "PS3 engine stopped; saves were kept."
        startupRecovery = false
        val nativeLogTail = if (::storage.isInitialized) nativeLogTail() else ""
        report =
            buildString {
                appendLine(message)
                appendLine("lastVerifiedStage=$lastVerifiedStage")
                appendLine("launch_stage=${launchMachine.stage.diagnosticCode}")
                appendLine("host_phase=$hostPhase")
                appendLine("boot_result=$rawBootResult")
                append(report)
                if (retro && loaded && hostPhase == "LIBRETRO_NATIVE_RETURN") {
                    val finalNativeReport = runCatching { Ps3Libretro.nativeReport() }.getOrNull()
                    if (!finalNativeReport.isNullOrBlank()) {
                        appendLine()
                        appendLine("final_native_report:")
                        append(finalNativeReport)
                    }
                }
                if (nativeLogTail.isNotBlank()) {
                    appendLine()
                    append("startup_log=")
                    append(nativeLogTail)
                }
            }
        if (::storage.isInitialized) {
            runCatching { File(storage.root, "last-report.txt").writeText(report.take(16384)) }
        }
        persistLaunchReceipt("FAILED")
        operational = false
        if (::storage.isInitialized) checkpointSession()
        menu = true
        val errorSummary = "${error.javaClass.simpleName}: ${message.take(200)}"
        val failureGame = game
        val failureEngine = engine
        val failureStage = lastVerifiedStage
        val failureMessage = message
        val failureReportText = report
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.persistFailureReport(
                    applicationContext,
                    com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.failureReport(
                        context = applicationContext,
                        title = failureGame?.displayName() ?: "PlayStation 3",
                        system = "PlayStation 3",
                        requestedEngine = failureEngine,
                        failureReason = failureMessage,
                        launchStage = failureStage,
                        diagnostic = failureReportText,
                        game = failureGame,
                    ),
                )
            }
            runCatching {
                GameSessionCheckpoint(applicationContext).observe(
                    "FAILED",
                    mapOf(
                        "actualEngine" to failureEngine,
                        "nativeError" to errorSummary,
                        "nativePresentation" to lastVerifiedStage,
                    ),
                )
            }
        }
    }

    private fun openMenu() {
        if (loading && !failure) {
            leave()
            return
        }
        menu = true
        release()
        pause(true)
    }

    private fun closeMenu() {
        physicalMapping.discard()
        if (!operational || !surfaceAttached || !menu || failure || game == null || leaving) return
        release()
        pause(false) {
            menu = false
            if (awaitingNewSurface) {
                operational = false
                loading = true
            }
            boot()
        }
    }

    private fun pause(
        value: Boolean,
        after: (() -> Unit)? = null,
    ) {
        if (!loaded || !booting || leaving) {
            after?.invoke()
            return
        }
        val request = ++commandGeneration
        lifecycleScope.launch {
            val result =
                lifecycleCommands.withLock {
                    if (request != commandGeneration || leaving || failure) return@launch
                    if (!value && (!foreground || !surfaceAttached)) return@launch
                    withContext(Dispatchers.IO) {
                        menuHost.dispatch(if (value) GameplayMenuCommand.PAUSE else GameplayMenuCommand.RESUME)
                    }
                }
            if (request != commandGeneration || leaving || failure) return@launch
            if (value) {
                menuPauseFeedback = result.menuFeedback()
            } else {
                val error = result.resumeFailureFeedback()
                if (error != null) {
                    menuPauseFeedback = error
                    menu = true
                } else {
                    after?.invoke()
                }
            }
        }
    }

    private fun release() {
        pivotGate.clear()
        pressed.clear()
        sticks.clear()
        touchKeys.clear()
        touchSticks.fill(128)
        gripSlots.clear()
        rawPressed.clear()
        if (loaded) {
            if (retro) {
                for (port in 0..6) for (id in 0..15) Ps3Libretro.nativeButton(port, id, false)
                for (port in 0..6) for (axis in 0..3) Ps3Libretro.nativeAxis(port, axis, 0)
            } else {
                for (port in 0..6) Ps3Native.pad(port, 0, 0, 128, 128, 128, 128)
            }
        }
    }

    private fun touch(events: List<InputEvent>) {
        if (menu || loading || startupRecovery || !foreground) return
        for (event in events) when (event) {
            is InputEvent.Button ->
                if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                    if (!event.pressed) openMenu()
                } else if (!pivotGate.setSource(event.id, "native-touch", event.pressed)) {
                    if (event.pressed) touchKeys.add(event.id) else touchKeys.remove(event.id)
                    send(0)
                }
            is InputEvent.ContinuousDirection -> touchDirection(event.id, event.direction.x, event.direction.y)
            is InputEvent.DiscreteDirection -> touchDirection(event.id, event.direction.x, event.direction.y)
        }
    }

    private fun touchDirection(
        source: Int,
        x: Float,
        y: Float,
    ) {
        if (source == 0) {
            val directions =
                mapOf(
                    KeyEvent.KEYCODE_DPAD_LEFT to (x < -.5f),
                    KeyEvent.KEYCODE_DPAD_RIGHT to (x > .5f),
                    KeyEvent.KEYCODE_DPAD_UP to (y > .5f),
                    KeyEvent.KEYCODE_DPAD_DOWN to (y < -.5f),
                )
            directions.forEach { (code, down) -> if (down) touchKeys.add(code) else touchKeys.remove(code) }
        } else if (source in 1..2) {
            touchSticks[(source - 1) * 2] = (128 + x * 127).toInt().coerceIn(0, 255)
            touchSticks[(source - 1) * 2 + 1] = (128 - y * 127).toInt().coerceIn(0, 255)
        }
        send(0)
    }

    private fun key(
        port: Int,
        code: Int,
        down: Boolean,
    ) {
        val keys = pressed.getOrPut(port) { mutableSetOf() }
        if (down) keys.add(code) else keys.remove(code)
        send(port)
    }

    private fun axis(
        port: Int,
        stick: Int,
        x: Float,
        y: Float,
    ) {
        if (stick !in 0..1) return
        val a = sticks.getOrPut(port) { intArrayOf(128, 128, 128, 128) }
        a[stick * 2] = (128 + x * 127).toInt().coerceIn(0, 255)
        a[stick * 2 + 1] = (128 - y * 127).toInt().coerceIn(0, 255)
        send(port)
    }

    private fun send(port: Int) {
        if (!loaded || !booting || menu) return
        val keys = pressed[port].orEmpty() + if (port == 0) touchKeys + gripSlots.values.flatten() else emptySet()
        val first = mapOf(109 to 1, 106 to 2, 107 to 4, 108 to 8, 19 to 16, 22 to 32, 20 to 64, 21 to 128)
        val second = mapOf(104 to 1, 105 to 2, 102 to 4, 103 to 8, 100 to 16, 97 to 32, 96 to 64, 99 to 128)
        val hardware = sticks[port] ?: intArrayOf(128, 128, 128, 128)
        val a =
            IntArray(4) { index ->
                if (port == 0 && kotlin.math.abs(touchSticks[index] - 128) > kotlin.math.abs(hardware[index] - 128)) {
                    touchSticks[index]
                } else {
                    hardware[index]
                }
            }
        if (retro) {
            val codes = intArrayOf(97, 99, 109, 108, 19, 20, 21, 22, 96, 100, 102, 103, 104, 105, 106, 107)
            codes.forEachIndexed { id, code -> Ps3Libretro.nativeButton(port, id, code in keys) }
            a.forEachIndexed { id, value ->
                Ps3Libretro.nativeAxis(port, id, ((value - 128) * 258).coerceIn(-32767, 32767))
            }
            return
        }
        Ps3Native.pad(
            port,
            keys.fold(0) { b, k -> b or (first[k] ?: 0) },
            keys.fold(0) { b, k -> b or (second[k] ?: 0) },
            a[0],
            a[1],
            a[2],
            a[3],
        )
    }

    private val physicalMapping by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            Ps3Engine.CONTROLLER,
            cartridge = game?.cartridgeId,
            console = game?.systemId,
            portCapacity = 7,
        ) { device -> presence.port(device.id) }
    }

    private val menuEdge = ControllerMenuEdge()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (startupRecovery) return super.dispatchKeyEvent(event)
        if (event.isCanceled) {
            menuEdge.clear()
            physicalMapping.cancelInput()
            release()
            return true
        }
        if (physicalMapping.shortcut(event, {
                if (menu) closeMenu() else openMenu()
            }, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (loading && !failure) {
            if (event.keyCode in setOf(KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE)) {
                if (menuEdge.handle(event)) leave()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        val mappedKey = physicalMapping.gameplayKey(event)
        if (event.keyCode in setOf(KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE) ||
            mappedKey == KeyEvent.KEYCODE_BUTTON_MODE
        ) {
            if (menuEdge.handle(event)) {
                if (menu) closeMenu() else openMenu()
            }
            return true
        }
        if (menu && physicalMapping.captureKey(event)) return true
        if (!menu && !physicalMapping.acceptsGameplay(event)) return true
        if (!menu && event.isFromSource(InputDevice.SOURCE_GAMEPAD)) {
            val port = presence.port(event.deviceId) ?: return super.dispatchKeyEvent(event)
            val raw = rawPressed.getOrPut(event.deviceId) { mutableSetOf() }
            val down = event.action == KeyEvent.ACTION_DOWN
            if (down) raw.add(event.keyCode) else raw.remove(event.keyCode)
            val combo = menuShortcuts[event.deviceId].orEmpty()
            if (combo.isNotEmpty() && raw.containsAll(combo)) {
                openMenu()
                return true
            }
            if (!translatedPad(event, port)) key(port, mappedKey, down)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun translatedPad(
        event: android.view.InputEvent,
        port: Int,
    ): Boolean {
        val frame = physicalMapping.translate(event, false) { code, down -> key(port, code, down) } ?: return false
        axis(port, 0, frame.lx, -frame.ly)
        axis(port, 1, frame.rx, -frame.ry)
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (startupRecovery) return super.onGenericMotionEvent(event)
        if (menu) {
            physicalMapping.observeMotion(event)
            return true
        }
        if (!physicalMapping.acceptsMotion(event)) return true
        if (!menu && event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val port = presence.port(event.deviceId) ?: return super.onGenericMotionEvent(event)
            if (translatedPad(event, port))return true
            axis(port, 0, event.getAxisValue(MotionEvent.AXIS_X), -event.getAxisValue(MotionEvent.AXIS_Y))
            val right = ControllerHardwareProfile.rightStickAxes(event.device)
            axis(port, 1, event.getAxisValue(right.first), -event.getAxisValue(right.second))
            key(port, KeyEvent.KEYCODE_DPAD_LEFT, event.getAxisValue(MotionEvent.AXIS_HAT_X) < -.5f)
            key(port, KeyEvent.KEYCODE_DPAD_RIGHT, event.getAxisValue(MotionEvent.AXIS_HAT_X) > .5f)
            key(port, KeyEvent.KEYCODE_DPAD_UP, event.getAxisValue(MotionEvent.AXIS_HAT_Y) < -.5f)
            key(port, KeyEvent.KEYCODE_DPAD_DOWN, event.getAxisValue(MotionEvent.AXIS_HAT_Y) > .5f)
            key(port, KeyEvent.KEYCODE_BUTTON_L2, event.getAxisValue(MotionEvent.AXIS_LTRIGGER) > .5f)
            key(port, KeyEvent.KEYCODE_BUTTON_R2, event.getAxisValue(MotionEvent.AXIS_RTRIGGER) > .5f)
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onResume() {
        super.onResume()
        physicalMapping.start()
        foreground = true
        nativeAudio?.foreground()
        presence.start { devices ->
            menuEdge.retainDevices(devices.map { it.id }.toSet())
            physicalMapping.retainDevices(devices.map { it.id }.toSet())
            connected = devices.isNotEmpty()
            release()
            lifecycleScope.launch {
                menuShortcuts.clear()
                for (device in devices) {
                    menuShortcuts[device.id] =
                        inputManager.getCurrentShortcuts(device).firstOrNull {
                            it.type == GameShortcutType.MENU
                        }?.keys.orEmpty()
                }
            }
        }
        if (surfaceAttached) pause(menu)
        boot()
    }

    override fun onPause() {
        startupWatch.suspendClock()
        physicalMapping.stop()
        menuEdge.clear()
        foreground = false
        nativeAudio?.background()
        release()
        pause(true)
        presence.stop()
        super.onPause()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (loaded) {
            if (retro) {
                Ps3Libretro.nativeSurface(holder.surface)
                surfaceAttached = holder.surface.isValid
            } else {
                surfaceAttached = Ps3Native.surface(holder.surface, 0, surface.width, surface.height)
            }
        }
        if (foreground && surfaceAttached && !menu) pause(false)
        boot()
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        val wasAttached = surfaceAttached
        if (loaded) {
            if (retro) {
                Ps3Libretro.nativeSurface(holder.surface)
                surfaceAttached = holder.surface.isValid
            } else {
                surfaceAttached = Ps3Native.surface(holder.surface, 1, width, height)
            }
        }
        if (!wasAttached && foreground && surfaceAttached && !menu) pause(false)
        boot()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        startupWatch.suspendClock()
        surfacePresentFloor = lastPresentCount
        surfaceGeneration++
        // The old swapchain's callbacks cannot establish presentation on a replacement surface.
        awaitingNewSurface = booting
        frameEvidence = "NOT_OBSERVED"
        surfaceAttached = false
        if (!menu && operational) {
            operational = false
            loading = true
        }
        if (foreground) pause(true)
        release()
        if (loaded) {
            if (retro) {
                Ps3Libretro.nativeSurface(null)
            } else {
                Ps3Native.surface(null, 2, 0, 0)
            }
        }
    }

    private fun leave(reopen: Boolean = false) {
        if (leaving || firmwareInstalling) return
        leaving = true
        persistLaunchReceipt()
        GameSessionCheckpoint(applicationContext).shutdown(if (reopen) "RELAUNCH" else "USER_EXIT")
        nativeAudio?.close()
        EngineShutdownDeadline.arm(applicationContext)
        preparation.requestCancellation()
        release()
        lifecycleScope.launch {
            preparation.awaitCleanup()
            val stopped = java.util.concurrent.atomic.AtomicBoolean(!loaded)
            if (loaded) {
                Thread({
                    runCatching {
                        if (retro) {
                            Ps3Libretro.nativeStop()
                            while (runActive) Thread.sleep(50)
                        } else {
                            Ps3Native.stop()
                        }
                    }.onSuccess { stopped.set(true) }
                }, "cartdeck-ps3-shutdown").apply { isDaemon = true }.start()
            }
            val deadline = android.os.SystemClock.elapsedRealtime() + 15000
            while (!stopped.get() && android.os.SystemClock.elapsedRealtime() < deadline) delay(50)
            if (stopped.get()) {
                persistLaunchReceipt(
                    when {
                        failure -> "FAILED"
                        reopen -> "RELAUNCH_REQUESTED"
                        presentationObserved -> "EXIT_AFTER_PRESENTATION"
                        else -> "EXIT_BEFORE_PRESENTATION"
                    },
                )
                if (::storage.isInitialized) {
                    val snapshot = "shutdown=HOST_STOPPED\n$report".take(16384)
                    com.swordfish.lemuroid.app.shared.game.SessionDiagnostics.shutdown(
                        applicationContext,
                        if (reopen) "RELAUNCH" else "PS3_STOPPED",
                    )
                    withContext(Dispatchers.IO) {
                        runCatching { File(storage.root, "last-report.txt").writeText(snapshot) }
                    }
                }
                NativeSessionJournal.finish(this@Ps3RuntimeActivity)
            } else {
                failure = true
                message =
                    "PS3 native shutdown timed out. Existing in-game saves were retained; check the engine report."
                persistLaunchReceipt("SHUTDOWN_TIMEOUT")
                report = "PS3_SHUTDOWN_TIMEOUT; native_save_flush=UNVERIFIED\n$report"
                withContext(Dispatchers.IO) { File(storage.root, "last-report.txt").writeText(report) }
            }
            if (retryEngine != null && stopped.get()) failure = false
            val resultIntent =
                Intent().putExtra(
                    BaseGameActivity.PLAY_GAME_RESULT_GAME,
                    game,
                ).putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, if (failure) message else null)
                    .putExtra(
                        BaseGameActivity.PLAY_GAME_RESULT_LEANBACK,
                        intent.getBooleanExtra("cartdeck.leanback", false),
                    )
                    .putExtra("cartdeck.reopen", reopen && !failure)
            if (retryEngine != null) {
                resultIntent.putExtra("cartdeck.reopen.engine", retryEngine)
            }
            setResult(
                if (failure) BaseGameActivity.RESULT_ERROR else Activity.RESULT_OK,
                resultIntent,
            )
            finish()
        }
    }

    override fun onDestroy() {
        com.armsx3.core.ProgressRepository.evidenceListener = null
        nativeAudio?.close()
        super.onDestroy()
        if (isFinishing) Process.killProcess(Process.myPid())
    }

    private fun java.io.FileInputStream.fdCompat(): Int = use { android.os.ParcelFileDescriptor.dup(it.fd).detachFd() }

    private fun java.io.InputStream.readNBytesCompat(size: Int): ByteArray {
        val b = ByteArray(size)
        var p = 0
        while (p < size) {
            val n = read(b, p, size - p)
            if (n < 0) break
            p += n
        }
        return b.copyOf(p)
    }
}
