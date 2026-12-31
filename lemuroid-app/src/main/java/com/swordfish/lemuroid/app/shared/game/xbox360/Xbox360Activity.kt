package com.swordfish.lemuroid.app.shared.game.xbox360
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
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
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.shared.cartvault.GameplayCapture
import com.swordfish.lemuroid.app.shared.cartvault.NativeAddonStore
import com.swordfish.lemuroid.app.shared.cartvault.XeniaAddonInstall
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.CartdeckLoadingScreen
import com.swordfish.lemuroid.app.shared.game.EngineShutdownDeadline
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.NativeGameplayAudio
import com.swordfish.lemuroid.app.shared.game.NativeReportCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeRuntimeEvidence
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore
import com.swordfish.lemuroid.app.shared.game.xbox.XboxOrientation
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.lemuroid.app.shared.input.AdaptiveGuest
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.GameplayControllerPresence
import com.swordfish.lemuroid.app.shared.input.NativeDialogs
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.observeControllerMenuEdges
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.storage.scanner.Xbox360ContentIdentity
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import xendroid.compose.Emulator as XeniaEmulator

/** One guest per isolated process. Compose owns only CARTDECK controls and the shared pause menu. */
class Xbox360Activity : ComponentActivity(), SurfaceHolder.Callback, AdaptiveGuest {
    override val guestOwnsDirections: Boolean get() = !menuOpen
    private val gameplayCapture by lazy {
        GameplayCapture(
            this,
            lifecycleScope,
            { intent.getSerializableExtra("cartdeck.game") as? Game },
            { surface },
            { foreground && booted && !menuOpen && !leaving },
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private val pauseGate = GameMenuPauseGate()
    private val menuHost by lazy {
        GameplayMenuHostAdapter(
            GameplayMenuHostProfiles.capabilities(GameplayMenuHostKind.XENIA),
            pause = { requireNotNull(emulator).pause() },
            resume = { requireNotNull(emulator).resume() },
        )
    }
    private var menuPauseFeedback by mutableStateOf("Menu open. Engine pause is not confirmed.")
    private val viewportAudit = NativeRendererAudit.Tracker(NativeViewportPolicy.Host.XBOX360)
    private val gameplayAudio by lazy {
        NativeGameplayAudio(
            this,
            SystemID.XBOX360,
            (intent.getSerializableExtra("cartdeck.game") as? Game)?.cartridgeId,
            ::nativeSetGameplayVolume,
        )
    }

    private external fun nativeSetGameplayVolume(percent: Int)

    private external fun nativeGameplayAudioSupported(): Boolean

    private val touch = XboxPadState()
    private val pivotGate =
        PivotArcHeldInputGate { action, code ->
            touch.key(code, action == KeyEvent.ACTION_DOWN)
            sendInputs()
        }
    private val motionArc =
        MotionArcNativeSession(
            pivotGate,
            pressure = { code, level ->
                touch.motionArcTrigger(code, level)
                sendInputs()
            },
            canBegin = { booted && subsystemsReady && foreground && !leaving && !menuOpen && !failed },
        ) { stick, x, down ->
            val source =
                if (stick == MotionArcCapabilityRegistry.Stick.LEFT) {
                    ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK
                } else {
                    ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK
                }
            touch.direction(source, x, -down)
            sendInputs()
        }

    init {
        pivotGate.onNeutralized = motionArc::gateCleared
    }

    private val pads = Array(4) { XboxPadState() }
    private var emulator: XeniaEmulator? = null
    private lateinit var engine: XboxEngineStore.Selection
    private lateinit var surface: SurfaceView
    private var contentReady = false
    private var surfaceReady = false
    private var booted = false
    private var subsystemsReady = false
    private val reportCheckpoint = NativeReportCheckpoint()
    private val companionState = com.swordfish.lemuroid.app.mobile.feature.main.CompanionState()
    private var foreground = false
    private val preparation = com.swordfish.lemuroid.app.shared.game.LaunchPreparation()
    private var leaving = false
    private var menuOpen by mutableStateOf(false)
    private val gemStats by lazy {
        com.swordfish.lemuroid.app.gemrating.GemNativeStatsTracker(this, lifecycleScope)
    }

    // Explicit Advanced > Diagnostics opt-in only; no gameplay overlay or automatic capture.
    private var xgfxDiagnosticsEnabled by mutableStateOf(false)
    private var pipelineABActive = Xbox360PipelineAB.Mode.NORMAL
    private var pipelineABQueued by mutableStateOf(Xbox360PipelineAB.Mode.NORMAL)
    private var message by mutableStateOf("Preparing Xbox 360 content. Open the menu to cancel.")
    private var failed = false
    private var physicalConnected by mutableStateOf(false)
    private val presence by lazy { GameplayControllerPresence(this, maxPorts = 4) }
    private lateinit var profile: Xbox360Profiles.Selection
    private var arcadeProfiles by mutableStateOf<List<String>>(emptyList())
    private var arcadeProfileStatus by mutableStateOf<String?>(null)
    private var arcadeProfileOverride by mutableStateOf(false)
    private var arcadeModeKey: String? = null
    private var arcadeEvidence: Xbox360ArcadeEvidence? = null
    private var observedArcadeEdition by mutableStateOf("UNVERIFIED")
    private val arcadeModePreferences by lazy {
        getSharedPreferences("x360-arcade-mode", MODE_PRIVATE)
    }

    private suspend fun chooseInitialArcadeMode(): String =
        suspendCancellableCoroutine { continuation ->
            val dialog =
                android.app.AlertDialog.Builder(this)
                    .setTitle("Xbox Live Arcade")
                    .setMessage(
                        "Choose the edition you own. Full-game compatibility uses Xenia's full-game mode. " +
                            "Trial mode remains available. This choice applies only to this cartridge.",
                    )
                    .setPositiveButton("Full game I own") { _, _ ->
                        if (continuation.isActive) continuation.resume("OWNED_FULL")
                    }
                    .setNegativeButton("Trial") { _, _ ->
                        if (continuation.isActive) continuation.resume("TRIAL")
                    }
                    .setOnCancelListener {
                        if (continuation.isActive) continuation.resume("")
                    }.create()
            continuation.invokeOnCancellation { main.post { dialog.dismiss() } }
            dialog.show()
            NativeDialogs.watch(dialog)
        }

    private fun recordArcadeEdition() {
        val choices = listOf("Full game", "Trial", "Unable to determine")
        android.app.AlertDialog.Builder(this)
            .setTitle("What does the game report?")
            .setItems(choices.toTypedArray()) { _, index ->
                observedArcadeEdition = listOf("FULL_GAME", "TRIAL", "UNVERIFIED")[index]
            }.setNegativeButton("Cancel", null).show().also(NativeDialogs::watch)
    }

    private fun resetArcadeMode() {
        val key = arcadeModeKey ?: return
        if (arcadeModePreferences.edit().putString(key, "ASK").commit()) {
            arcadeProfileStatus = "Edition selection cleared. Return to Shelf and reopen to apply."
        }
    }

    private val arcadeProfilePreferences by lazy {
        getSharedPreferences("x360-cartridge-profile", MODE_PRIVATE)
    }

    private fun arcadeProfileKey(): String? = (intent.getSerializableExtra("cartdeck.game") as? Game)?.cartridgeId

    private fun chooseArcadeProfile() {
        val key = arcadeProfileKey() ?: return
        val profiles = arcadeProfiles
        if (profiles.isEmpty()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("Select existing Xbox 360 profile")
            .setItems(profiles.map { "Existing profile ending ${it.takeLast(4)}" }.toTypedArray()) { _, index ->
                android.app.AlertDialog.Builder(this)
                    .setTitle("Use this profile for this cartridge?")
                    .setMessage(
                        "Your current saves are retained. This profile may have different in-game progress. " +
                            "The selection applies when you reopen this cartridge.",
                    )
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Use profile") { _, _ ->
                        if (arcadeProfilePreferences.edit().putString(key, profiles[index]).commit()) {
                            arcadeProfileStatus = "Profile selected. Return to Shelf and reopen to apply."
                            arcadeProfileOverride = true
                        }
                    }.show().also(NativeDialogs::watch)
            }.setNegativeButton("Cancel", null).show().also(NativeDialogs::watch)
    }

    private fun clearArcadeProfile() {
        val key = arcadeProfileKey() ?: return
        if (arcadeProfilePreferences.edit().putString(key, "DEFAULT").commit()) {
            arcadeProfileOverride = false
            arcadeProfileStatus = "Default profile selected. Return to Shelf and reopen to apply."
        }
    }

    private val settings by lazy { TouchControllerSettingsManager(SharedPreferencesHelper.getSharedPreferences(this)) }
    private val poll =
        object : Runnable {
            override fun run() {
                if (leaving || !booted) return
                runCatching {
                    val native = emulator!!.cartdeck_report()
                    val errorCode =
                        Regex("native_error=0x([0-9a-fA-F]+)").find(native)
                            ?.groupValues?.get(1)?.toLongOrNull(16)
                    if (errorCode?.let {
                            it != 0L
                        } == true
                    ) {
                        if (!failed) {
                            // Persist the failing native sample before fail() suppresses routine polling.
                            captureNativeEvidence(native)
                            fail(
                                "Xbox 360 could not start this game. " +
                                    "Use Report a Problem to send diagnostics or Return to Shelf.",
                            )
                        }
                        if (!leaving) main.postDelayed(this, 1000)
                        return
                    }
                    val flags = Regex("stages=0x([0-9a-fA-F]+)").find(native)?.groupValues?.get(1)?.toIntOrNull(16) ?: 0
                    if (flags and 2 != 0 && !subsystemsReady) {
                        subsystemsReady = true
                        streams.invalidate()
                        syncPause()
                        if (foreground && !menuOpen && !leaving && !failed) sendInputs()
                    }
                    if (flags and 8 != 0) message = ""
                    val swaps = Regex("guest_swaps=(\\d+)").find(native)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val presents = Regex("host_presents=(\\d+)").find(native)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    gemStats.sample(
                        swaps,
                        flags and 8 != 0 && foreground && surfaceReady && !menuOpen && !failed && !leaving,
                        presents,
                    )
                    if (!failed && reportCheckpoint.due(android.os.SystemClock.elapsedRealtime(), flags.toString())) {
                        saveReport(native)
                        captureNativeEvidence(native)
                    }
                }.onFailure {
                    SessionDiagnostics.hostFailure(applicationContext, "XENIA_REPORT_INTERFACE_FAILED")
                    fail("Xbox 360 diagnostic interface failed. Return to the shelf before retrying.")
                }
                if (!leaving) main.postDelayed(this, 1000)
            }
        }

    private var layoutEpoch by androidx.compose.runtime.mutableStateOf(0)

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        layoutEpoch++
        releaseInputs()
        if (::surface.isInitialized) surface.requestLayout()
        super.onConfigurationChanged(newConfig)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        XboxOrientation.apply(this)
        pipelineABQueued =
            if (BuildConfig.DEBUG) Xbox360PipelineAB.queued(this) else Xbox360PipelineAB.Mode.NORMAL
        observeControllerMenuEdges(this, menuEdge)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val root = FrameLayout(this)
        surface = SurfaceView(this).also { it.holder.addCallback(this) }
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        val overlay =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme(
                        com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(
                            this@Xbox360Activity,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            val activeGame = intent.getSerializableExtra("cartdeck.game") as? Game
                            val controls: @androidx.compose.runtime.Composable () -> Unit = {
                                val epoch = layoutEpoch
                                key(epoch) {
                                    XboxGameControls(
                                        { events -> if (epoch == layoutEpoch) onTouchInput(events) },
                                        settings,
                                        TouchControllerID.XBOX360,
                                        pivotGate = pivotGate,
                                        nativeMotionArc = motionArc,
                                        nativeMotionArcHost = MotionArcCapabilityRegistry.Host.XENIA,
                                        onTogglePivotHold = { code ->
                                            if (!leaving && !menuOpen && this@Xbox360Activity.foreground) {
                                                pivotGate.toggleHold(
                                                    code,
                                                )
                                            }
                                        },
                                        physicalControllerConnected = physicalConnected,
                                        presentationAspect =
                                            NativeViewportPolicy.presentationAspect(NativeViewportPolicy.Host.XBOX360),
                                        game =
                                            intent.getSerializableExtra(
                                                "cartdeck.game",
                                            ) as? Game,
                                        canUseGrip = {
                                            this@Xbox360Activity.foreground && booted && !menuOpen && !leaving
                                        },
                                        onGripMenu = ::openMenu,
                                    ) { viewport ->
                                        if (epoch != layoutEpoch) return@XboxGameControls
                                        viewportAudit.request(viewport.width(), viewport.height())
                                        if (viewport.width() > 0 && viewport.height() > 0) {
                                            val old = surface.layoutParams as FrameLayout.LayoutParams
                                            if (old.width != viewport.width() || old.height != viewport.height() ||
                                                old.leftMargin != viewport.left || old.topMargin != viewport.top
                                            ) {
                                                surface.layoutParams =
                                                    FrameLayout.LayoutParams(
                                                        viewport.width(),
                                                        viewport.height(),
                                                    ).apply {
                                                        leftMargin = viewport.left
                                                        topMargin = viewport.top
                                                    }
                                            }
                                        }
                                    }
                                }
                            }
                            if (activeGame != null) {
                                com.swordfish.lemuroid.app.mobile.feature.main.ReferenceOverlay(
                                    activeGame,
                                    companionState,
                                    enabled =
                                        com.swordfish.lemuroid.app.mobile.feature.main.eligible(
                                            this@Xbox360Activity,
                                            activeGame,
                                        ),
                                    play = controls,
                                    open = {
                                        companionState.consult = true
                                        openMenu()
                                    },
                                )
                            } else {
                                controls()
                            }
                            if (message.isNotEmpty() && !menuOpen && !failed) {
                                CartdeckLoadingScreen(
                                    message,
                                    title =
                                        intent.getStringExtra(
                                            "cartdeck.gameTitle",
                                        ),
                                    onCancel = {
                                        leave()
                                    },
                                    cancelling = preparation.cancelling.collectAsState().value,
                                )
                            }
                            if (menuOpen && failed) {
                                com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme {
                                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuPanel(
                                        intent.getStringExtra("cartdeck.gameTitle").orEmpty(),
                                        "Xbox 360",
                                        "Recovery",
                                        true,
                                        ::leave,
                                        ::leave,
                                    ) {
                                        androidx.compose.material3.Text(message)
                                        androidx.compose.material3.Text(
                                            "Return to Shelf. Check folder access and keep the XEX with its " +
                                                "files or the package beside its .data folder. " +
                                                "Check available space before retrying.",
                                        )
                                        com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                            "guide_6",
                                            "Game files and add-ons",
                                            true,
                                        )
                                        com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                            "Report a Problem",
                                            onClick = ::openFailureSupport,
                                        )
                                        if (arcadeProfileOverride) {
                                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                                "Restore default Xbox 360 profile",
                                                onClick = ::clearArcadeProfile,
                                            )
                                        }
                                        com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                            "Copy Report",
                                            onClick = ::copyReport,
                                        )
                                        com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                            "Return to Shelf",
                                            onClick = ::leave,
                                        )
                                    }
                                }
                            }
                            if (menuOpen && !failed) {
                                XboxGameMenu(
                                    game =
                                        intent.getSerializableExtra(
                                            "cartdeck.game",
                                        ) as? Game,
                                    title = intent.getStringExtra("cartdeck.gameTitle").orEmpty(),
                                    engineInfo = if (::engine.isInitialized) engine.id else "Engine unavailable",
                                    capabilities =
                                        XboxMenuCapabilities(
                                            BuildConfig.DEBUG,
                                            false,
                                            !failed &&
                                                runCatching {
                                                    Xbox360Engine.store(filesDir).canRollback()
                                                }.getOrDefault(false),
                                        ),
                                    pauseFeedback = menuPauseFeedback,
                                    canResume = !failed && !leaving,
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
                                    onReturnToShelf = ::leave,
                                    supportDiagnostic = ::supportDiagnosticSnapshot,
                                    supportReportFactory = ::supportSnapshot,
                                    onCopyReport = ::copyReport,
                                    performanceCaptureEnabled = xgfxDiagnosticsEnabled,
                                    onTogglePerformanceCapture =
                                        if (BuildConfig.DEBUG) ::togglePerformanceCapture else null,
                                    pipelineABActive = if (BuildConfig.DEBUG) pipelineABActive.description else null,
                                    pipelineABQueued = pipelineABQueued.description,
                                    onQueuePipelineAB = if (BuildConfig.DEBUG) ::queuePipelineAB else null,
                                    recovery = {
                                        arcadeProfileStatus?.let { androidx.compose.material3.Text(it) }
                                        if (arcadeModeKey != null) {
                                            androidx.compose.material3.Text(
                                                "Guest edition observed: $observedArcadeEdition",
                                            )
                                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                                "Record edition shown by the game",
                                                onClick = ::recordArcadeEdition,
                                            )
                                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                                "Change XBLA edition on next open",
                                                onClick = ::resetArcadeMode,
                                            )
                                        }
                                        if (arcadeProfiles.isNotEmpty()) {
                                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                                "Choose matching existing Xbox 360 profile",
                                                onClick = ::chooseArcadeProfile,
                                            )
                                        }
                                        if (arcadeProfileOverride) {
                                            com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink(
                                                "Restore default Xbox 360 profile",
                                                onClick = ::clearArcadeProfile,
                                            )
                                        }
                                    },
                                    onProbe = {},
                                    onPreviousEngine = { if (Xbox360Engine.store(filesDir).rollback()) leave() },
                                    appearance = null,
                                    console = "Xbox 360",
                                    audio =
                                        if (gameplayAudio.available && !failed && !leaving &&
                                            intent.hasExtra("cartdeck.game") && nativeGameplayAudioSupported()
                                        ) {
                                            {
                                                GameplayAudioPanel(
                                                    gameplayAudio.selection,
                                                    system = SystemID.XBOX360,
                                                    onChange = { gameplayAudio.update(it) },
                                                    onReset = { gameplayAudio.update(null) },
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    storageHelp =
                                        message.ifEmpty {
                                            "Xbox 360 saves in-game to persistent console storage. " +
                                                "Emulator save states are not supported."
                                        },
                                ) {
                                    XboxMenuControls(
                                        settings,
                                        TouchControllerID.XBOX360,
                                        physicalMapping = { physicalMapping.Panel() },
                                        motionArcHost = MotionArcCapabilityRegistry.Host.XENIA,
                                        game =
                                            intent.getSerializableExtra(
                                                "cartdeck.game",
                                            ) as? Game,
                                    ) { orientation, edited ->
                                        lifecycleScope.launch {
                                            settings.storeSettings(
                                                TouchControllerID.XBOX360,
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
            }
        root.addView(overlay, ViewGroup.LayoutParams(-1, -1))
        setContentView(root)
        gameplayCapture.mount()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Compose handles Back within a submenu. This is the Activity
                    // fallback for opening or dismissing the top-level menu.
                    if (!contentReady) {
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
                if (intent.getBooleanExtra("cartdeck.addon-install", false)) {
                    val result =
                        withContext(Dispatchers.IO) {
                            GameProcessLock.acquireExclusive(applicationContext)
                            LegacySafeSaveAccess.requireOwner(applicationContext)
                            val props =
                                java.util.Properties().apply {
                                    assets.open(Xbox360Engine.MANIFEST).use(::load)
                                }
                            engine =
                                Xbox360Engine.store(filesDir).install(
                                    File(applicationInfo.nativeLibraryDir),
                                    props,
                                    assets.open("cartdeck/xenia/xenia-licenses.zip").use { it.readBytes() },
                                )
                            System.load(engine.core.absolutePath)
                            val native = XeniaEmulator()
                            native.setup_context(this@Xbox360Activity)
                            val source = requireNotNull(intent.data)
                            val identity =
                                requireNotNull(contentResolver.openInputStream(source)).use {
                                    checkNotNull(XeniaAddonInstall.identify(it))
                                }
                            require(identity.title == intent.getStringExtra("cartdeck.addon-title"))
                            require(identity.type == intent.getStringExtra("cartdeck.addon-type"))
                            XeniaAddonInstall.install(this@Xbox360Activity, source, identity) { input, output ->
                                native.install_content(input.absolutePath, output.absolutePath)
                            }
                        }
                    setResult(Activity.RESULT_OK, Intent().putExtra("cartdeck.addon-result", result.title))
                    finish()
                    return@launch
                }
                val staged =
                    withContext(Dispatchers.IO) {
                        GameProcessLock.acquireExclusive(applicationContext)
                        check(!NativeAddonStore(applicationContext).pending("xenia")) {
                            "Recover interrupted Xenia content management from CARTVAULT first."
                        }
                        engine = Xbox360Engine.store(filesDir).selected()
                            ?: error("Verified Xbox 360 engine is unavailable")
                        SessionDiagnostics.selectedEngine(
                            applicationContext,
                            "Xenia Android",
                            engine.id,
                            engine.properties.getProperty("core.sha256"),
                            engine.properties.getProperty("native.build_id"),
                        )
                        saveReport("stage=ENGINE_SELECTED; native_engine_loaded=false")
                        profile = Xbox360Profiles.prepare(this@Xbox360Activity, Xbox360Engine.data(filesDir))
                        val jobContext = coroutineContext
                        Xbox360Content.stage(
                            this@Xbox360Activity,
                            Uri.parse(intent.getStringExtra("cartdeck.gameUri")),
                        ) {
                            jobContext.ensureActive()
                        }
                    }
                if (leaving) return@launch
                val packageIdentity = staged.packageIdentity
                val sourceGame = intent.getSerializableExtra("cartdeck.game") as? Game
                if (sourceGame?.customName == null) {
                    Xbox360ContentIdentity.displayTitle(
                        intent.getStringExtra("cartdeck.gameTitle"),
                        packageIdentity,
                    )
                        ?.let { intent.putExtra("cartdeck.gameTitle", it) }
                }
                val key = arcadeProfileKey()
                val requestedProfile = key?.let { arcadeProfilePreferences.getString(it, null) }
                arcadeProfileOverride = requestedProfile != null && requestedProfile != "DEFAULT"
                arcadeProfiles =
                    withContext(Dispatchers.IO) {
                        Xbox360Profiles.matchingExistingProfiles(
                            Xbox360Engine.data(filesDir),
                            packageIdentity?.fullArcadeLicensees.orEmpty(),
                        )
                    }
                if (leaving) return@launch
                if (requestedProfile != null && requestedProfile != "DEFAULT") {
                    check(requestedProfile in arcadeProfiles) {
                        "Selected Xbox 360 profile or matching package entitlement is unavailable. " +
                            "Restore the default profile in recovery or restore the original account."
                    }
                    profile = Xbox360Profiles.Selection(requestedProfile, false)
                } else if (requestedProfile == null && key != null) {
                    val automatic =
                        withContext(Dispatchers.IO) {
                            Xbox360Profiles.automaticArcadeProfile(
                                Xbox360Engine.data(filesDir),
                                profile.xuid,
                                packageIdentity?.titleId,
                                arcadeProfiles,
                            )
                        }
                    if (leaving) return@launch
                    if (automatic != null) {
                        check(arcadeProfilePreferences.edit().putString(key, automatic).commit())
                        profile = Xbox360Profiles.Selection(automatic, false)
                        arcadeProfileOverride = true
                    }
                }
                arcadeModeKey =
                    key?.let { cartridge ->
                        packageIdentity?.takeIf { it.arcade && !it.svod }?.titleId?.let { "$cartridge:$it" }
                    }
                val modeKey = arcadeModeKey
                var choice = modeKey?.let { arcadeModePreferences.getString(it, null) }
                var mode = packageIdentity?.arcadeMode(profile.xuid, choice)
                if (mode == Xbox360ContentIdentity.ArcadeMode.NEEDS_CHOICE && modeKey != null) {
                    val selectedEdition = chooseInitialArcadeMode()
                    choice = selectedEdition
                    if (leaving) return@launch
                    if (selectedEdition.isEmpty()) {
                        leave()
                        return@launch
                    }
                    check(arcadeModePreferences.edit().putString(modeKey, selectedEdition).commit())
                    mode = packageIdentity?.arcadeMode(profile.xuid, choice)
                }
                val licenseOption = "--license_mask=${mode?.mask ?: 0}"
                if (packageIdentity?.arcade == true && !packageIdentity.svod) {
                    arcadeEvidence =
                        Xbox360ArcadeEvidence(Xbox360Engine.data(filesDir), profile.xuid, mode?.mask ?: 0)
                }
                val metadataMatch = packageIdentity?.fullLicenseLaunchOption(profile.xuid) != null
                val arcadeEntitlement =
                    when {
                        packageIdentity == null || packageIdentity.svod || !packageIdentity.arcade -> "NOT_APPLICABLE"
                        metadataMatch -> "ACTIVE_PROFILE_MATCH"
                        arcadeProfiles.isNotEmpty() -> "OTHER_EXISTING_PROFILE_MATCH"
                        packageIdentity.fullArcadeLicensees.isNotEmpty() -> "MATCHING_PROFILE_NOT_AVAILABLE"
                        else -> "NO_SUPPORTED_FULL_LICENSE_RECORD"
                    }
                arcadeProfileStatus =
                    when (arcadeEntitlement) {
                        "ACTIVE_PROFILE_MATCH" -> "Matching package license record found. Native sign-in is unverified."
                        "OTHER_EXISTING_PROFILE_MATCH" -> "A different existing profile matches the package license."
                        "MATCHING_PROFILE_NOT_AVAILABLE" -> "Restore the original licensed Xbox 360 profile."
                        "NO_SUPPORTED_FULL_LICENSE_RECORD" -> "No supported full-game license record was found."
                        else -> null
                    }
                val contentClass =
                    when (packageIdentity?.svod) {
                        true -> "SVOD"
                        false -> "STFS"
                        null -> "DISC_OR_EXECUTABLE"
                    }
                val licenseSource = mode?.name ?: "NOT_APPLICABLE"
                val profileSelection = if (profile.created) "CREATED" else "REUSED"
                launchMediaFormat =
                    when (packageIdentity?.svod) {
                        true -> "SVOD"
                        false -> "STFS"
                        null -> staged.file.extension.lowercase().ifBlank { null }
                    }
                launchContentEvidence =
                    "content_class=$contentClass; content_title_id=${packageIdentity?.titleId ?: "UNAVAILABLE"}; " +
                    "profile_created=${profile.created}; profile_selection=$profileSelection; " +
                    "native_sign_in=UNVERIFIED; matching_arcade_license=$metadataMatch; " +
                    "arcade_entitlement=$arcadeEntitlement; existing_matching_profiles=${arcadeProfiles.size}; " +
                    "license_mask_argument=$licenseSource; requested_license_mask=${mode?.mask ?: 0}"
                // System.load uses immutable verified package paths; never use downloaded APK code or a custom driver.
                System.load(engine.core.absolutePath)
                emulator =
                    XeniaEmulator().apply {
                        setup_context(this@Xbox360Activity)
                        val data = Xbox360Engine.data(filesDir)
                        pipelineABActive =
                            if (BuildConfig.DEBUG) {
                                Xbox360PipelineAB.consume(this@Xbox360Activity)
                            } else {
                                Xbox360PipelineAB.Mode.NORMAL
                            }
                        pipelineABQueued = Xbox360PipelineAB.Mode.NORMAL
                        setup_launch_args(
                            arrayOf(
                                "--storage_root=${data.absolutePath}",
                                "--content_root=${File(data, "content").absolutePath}",
                                "--cache_root=${File(data, "cache").absolutePath}",
                                "--config=${File(data, "config/xenia.config.toml").absolutePath}",
                                "--log_file=${File(data, "logs/xenia.log").absolutePath}",
                                "--hid=android", "--vulkan_lib_path=",
                                "--logged_profile_slot_0_xuid=${profile.xuid}",
                            ) +
                                listOfNotNull(
                                    pipelineABActive.launchOption,
                                    licenseOption,
                                ) +
                                com.swordfish.lemuroid.app.shared.game.NativeSmartVisual.xeniaArgs(
                                    this@Xbox360Activity,
                                    arcadeProfileKey(),
                                ),
                        )
                        GameSessionCheckpoint(applicationContext).observe(
                            fields =
                                NativeRuntimeEvidence.xeniaLaunch(
                                    pipelineABActive.name,
                                    pipelineABActive.launchOption,
                                ),
                        )
                        setup_game_path(staged.file.absolutePath)
                    }
                contentReady = true
                bootIfReady()
            } catch (
                cancelled: kotlinx.coroutines.CancellationException,
            ) {
                throw cancelled
            } catch (
                error: Throwable,
            ) {
                fail(
                    Xbox360Reports.safeError(error) + "\n" +
                        "Xbox 360 content or engine could not be opened. " +
                        "Check folder permission, content format and available storage. Saves were retained.",
                )
            }
        }
    }

    private fun bootIfReady() {
        if (!contentReady || !surfaceReady || booted || leaving) return
        emulator!!.setup_surface(surface.holder.surface)
        gameplayAudio.start(inForeground = foreground)
        booted = true
        emulator!!.boot()
        saveReport("stage=ENGINE_LOADED; native_boot_requested=true; gameplay=UNVERIFIED")
        main.post(poll)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        if (booted) emulator?.setup_surface(holder.surface) else bootIfReady()
        syncPause()
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        viewportAudit.observe(width, height)
        if (booted) emulator?.change_surface(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        viewportAudit.observe(0, 0)
        surfaceReady = false
        syncPause()
        if (booted) emulator?.setup_surface(null)
    }

    override fun onResume() {
        super.onResume()
        XboxOrientation.apply(this)
        loadTriggerPressure()
        physicalMapping.start()
        foreground = true
        if (booted) gameplayAudio.foreground()
        presence.start { devices ->
            menuEdge.retainDevices(devices.map { it.id }.toSet())
            physicalMapping.retainDevices(devices.map { it.id }.toSet())
            presence.changedPorts.forEach {
                pads[it].clear()
            }
            physicalConnected = devices.any { presence.port(it.id) == 0 }
            if (0 in presence.changedPorts) {
                pivotGate.clear()
                touch.clear()
            }
            sendInputs()
        }
        syncPause()
    }

    override fun onPause() {
        physicalMapping.stop()
        menuEdge.clear()
        foreground = false
        if (booted) gameplayAudio.background()
        presence.stop()
        syncPause()
        super.onPause()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            message = "Android reports critical memory pressure. Return to the shelf before retrying."
            openMenu()
        }
    }

    private fun syncPause() {
        if (!foreground || !surfaceReady || menuOpen || failed || leaving) gemStats.reset()
        if (!subsystemsReady) return
        pauseGate.transition(foreground && surfaceReady, menuOpen, failed, leaving)?.let { shouldPause ->
            if (shouldPause) releaseInputs()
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
        if (!contentReady && !failed) {
            leave()
            return
        }
        if (menuOpen || leaving) return
        menuOpen = true
        releaseInputs()
        syncPause()
    }

    private fun loadTriggerPressure() {
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        val pressure = TriggerPressureSettings(this, game?.cartridgeId, TriggerPressureSettings.Host.XENIA)
        val left = pressure.limit(KeyEvent.KEYCODE_BUTTON_L2)
        val right = pressure.limit(KeyEvent.KEYCODE_BUTTON_R2)
        touch.setTriggerLimits(left.touch, right.touch, left.modifier, right.modifier)
        pads.forEach { it.setTriggerLimits(left.physical, right.physical, left.modifier, right.modifier) }
    }

    private fun closeMenu() {
        companionState.consult = false
        XboxOrientation.apply(this)
        physicalMapping.discard()
        if (!menuOpen || failed || leaving) return
        loadTriggerPressure()
        menuOpen = false
        syncPause()
    }

    private fun fail(reason: String) {
        if (booted) gameplayAudio.close()
        failed = true
        message = reason
        openMenu()
        saveReport("failure=$reason; gameplay=UNVERIFIED")
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                SessionDiagnostics.persistFailureReport(
                    this@Xbox360Activity,
                    supportSnapshot(failureReason = reason),
                )
            }
        }
    }

    private fun openFailureSupport() {
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        val report =
            SessionDiagnostics.persistFailureReport(
                this,
                supportSnapshot(failureReason = message.ifBlank { "Xbox 360 launch failed" }),
            )
        startActivity(
            com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(this, report, game),
        )
    }

    private val streams = Xbox360Pad.Ports()

    private fun releaseInputs() {
        pivotGate.clear()
        touch.clear()
        pads.forEach { it.clear() }
        streams.invalidate()
        if (booted) sendInputs()
    }

    private fun sendInputs() {
        if (!booted) return
        val target = emulator ?: return
        if (!subsystemsReady) streams.invalidate()
        streams.send(presence.mask, pads, touch) { index, value ->
            target.key_event(index, value != 0, value)
        }
    }

    private fun onTouchInput(events: List<InputEvent>) {
        if (leaving || menuOpen || !foreground) return
        events.forEach { event ->
            when (event) {
                is InputEvent.Button ->
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) {
                        if (!event.pressed) openMenu()
                    } else if (!pivotGate.setSource(event.id, "native-touch", event.pressed)) {
                        touch.key(event.id, event.pressed)
                    }
                is InputEvent.DiscreteDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
                is InputEvent.ContinuousDirection -> touch.direction(event.id, event.direction.x, event.direction.y)
            }
        }
        if (!menuOpen) sendInputs()
    }

    private val physicalMapping by lazy {
        NativeControllerMappingSession(
            this,
            lifecycleScope,
            TouchControllerID.XBOX360,
            cartridge =
                (
                    intent.getSerializableExtra(
                        "cartdeck.game",
                    ) as? com.swordfish.lemuroid.lib.library.db.entity.Game
                )?.cartridgeId,
            console = "xbox360",
            portCapacity = 4,
        ) { device -> presence.port(device.id) }
    }

    private val menuEdge = ControllerMenuEdge()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.isCanceled) {
            menuEdge.clear()
            physicalMapping.cancelInput()
            presence.port(event.deviceId)?.let { port ->
                pads[port].clear()

                sendInputs()
            }
            return true
        }
        if (physicalMapping.shortcut(event, {
                if (menuOpen) closeMenu() else openMenu()
            }, ::dispatchKeyEvent, gameplayCapture::capture)
        ) {
            return true
        }
        if (message.isNotEmpty() && !failed) {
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
        if (!menuOpen && foreground && physicalMapping.translate(event, pads[presence.port(event.deviceId) ?: 0])) {
            sendInputs()
            return true
        }
        if (menuOpen || !foreground) return super.dispatchKeyEvent(event)
        if (pads[presence.port(event.deviceId) ?: 0].key(mappedKey, event.action == KeyEvent.ACTION_DOWN)) {
            sendInputs()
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
        if (!menuOpen && foreground && event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) {
            val pad = pads[presence.port(event.deviceId) ?: 0]
            if (!physicalMapping.translate(event, pad))pad.motion({ physicalMapping.axis(event, it) }, event.device)
            sendInputs()
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private var launchContentEvidence = "content_class=UNAVAILABLE"
    private var launchMediaFormat: String? = null

    private fun saveReport(native: String): String {
        val info =
            if (::engine.isInitialized) {
                "engine=${engine.id}; revision=${engine.properties.getProperty(
                    "revision",
                )}; sha256=${engine.properties.getProperty(
                    "core.sha256",
                )}; build_id=${engine.properties.getProperty("native.build_id")}"
            } else {
                "engine=unavailable"
            }
        val memory = android.app.ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(memory)
        val rssBytes =
            runCatching {
                val pages =
                    java.io.File("/proc/self/statm").bufferedReader().use { reader ->
                        reader.readLine().split(' ').filter { it.isNotBlank() }[1].toLong()
                    }
                pages * android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
            }.getOrNull()
        val thermal =
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                (getSystemService(POWER_SERVICE) as android.os.PowerManager).currentThermalStatus.toString()
            } else {
                "UNAVAILABLE"
            }
        val report =
            "CARTDECK ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}); Xbox 360\n" +
                "device=${android.os.Build.MODEL}; api=${android.os.Build.VERSION.SDK_INT}; " +
                "abi=${android.os.Build.SUPPORTED_ABIS.joinToString()}; available_memory=${memory.availMem}\n" +
                "process_rss_bytes=${rssBytes ?: "UNAVAILABLE"}; thermal_status=$thermal; " +
                "native_heap_bytes=${android.os.Debug.getNativeHeapAllocatedSize()}\n" +
                "$info\n$launchContentEvidence\n" +
                "pipeline_ab_scope=GLOBAL_XBOX360_ONE_LAUNCH; " +
                "pipeline_ab_active=${pipelineABActive.name}; " +
                "pipeline_ab_launch_option=${pipelineABActive.launchOption ?: "ENGINE_DEFAULT"}\n" +
                "$native\n${viewportAudit.summary()}\n" +
                "failure=${if (failed) message else "NONE_RECORDED"}\n" +
                "content_and_saves=RETAINED; automatic_restart=false; " +
                "exit=${if (leaving) "USER_REQUESTED" else "NOT_OBSERVED"}\n" +
                "Startup, JIT compilation and Vulkan presentation do not establish meaningful graphics or gameplay."
        runCatching { Xbox360Reports.write(filesDir, report) }
        return report
    }

    private fun captureNativeEvidence(native: String) {
        val checkpoint = GameSessionCheckpoint(applicationContext)
        val session = checkpoint.current()?.getProperty("session") ?: return
        val evidence = NativeRuntimeEvidence.xenia(native)
        checkpoint.observe(
            stage = evidence.stage,
            fields =
                evidence.fields +
                    mapOf(
                        "actualEngine" to "Xenia",
                        "selectedEngineVersion" to engine.id,
                        "lastNativeSampleAt" to System.currentTimeMillis().toString(),
                    ),
            expectedSession = session,
        )
    }

    private fun supportDiagnosticSnapshot(): String {
        val native = runCatching { emulator?.cartdeck_report() }.getOrNull()?.takeIf { it.isNotBlank() }
        return buildString {
            appendLine(if (native != null) "snapshot=LIVE_REQUEST" else "snapshot=NATIVE_UNAVAILABLE")
            appendLine("requestedEngine=xenia")
            appendLine("host=Xenia Android")
            appendLine(presence.report("XInput", "sentMask=${streams.sentMask} ready=$subsystemsReady"))
            appendLine("processName=${android.app.Application.getProcessName()}")
            appendLine("pid=${Process.myPid()}")
            if (::engine.isInitialized) {
                SessionDiagnostics.selectionFields(
                    "Xenia Android",
                    engine.id,
                    engine.properties.getProperty("core.sha256"),
                    engine.properties.getProperty("native.build_id"),
                ).forEach { (key, value) -> appendLine("$key=$value") }
            }
            if (native != null) {
                // A live native receipt establishes the engine, not successful guest execution.
                val sample = NativeRuntimeEvidence.xenia(native)
                appendLine("actualEngine=Xenia")
                sample.stage?.let { appendLine("lastVerifiedStage=$it") }
                appendLine("lastNativeSampleAt=${System.currentTimeMillis()}")
                sample.fields.forEach { (key, value) -> appendLine("$key=$value") }
                runCatching { captureNativeEvidence(native) }
                appendLine(saveReport(native))
                arcadeEvidence?.let {
                    appendLine("${it.summary()}; guest_edition_owner_observed=$observedArcadeEdition")
                }
            } else {
                appendLine("nativeDiagnostics=NOT_CAPTURED; prior uncorrelated report excluded")
            }
        }
    }

    private fun supportSnapshot(
        failureReason: String? =
            if (failed) {
                message.takeIf {
                    it.isNotBlank()
                }
            } else {
                null
            },
    ): SupportReport {
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        val diagnostic = supportDiagnosticSnapshot()
        val checkpoint = GameSessionCheckpoint(this)
        val record = checkpoint.current()?.takeIf { game != null && it.getProperty("cartridgeId") == game.cartridgeId }
        val resolvedStage =
            Regex("(?m)^lastVerifiedStage=([A-Z_]+)$").find(diagnostic)?.groupValues?.get(1)
                ?: record?.getProperty("stage")
                ?: if (failureReason != null) "NATIVE_UNAVAILABLE" else null
        val actualEngine =
            record?.getProperty("actualEngine")?.takeIf {
                it.isNotBlank() && it != SupportReport.UNKNOWN && it != SupportReport.NOT_CAPTURED
            }
        return SupportReport.create(
            source = if (failureReason != null) "recovery" else "gameplay",
            category = if (failureReason != null) "Game launch failure" else "Game problem",
            diagnostic =
                buildString {
                    // Current verified host and native evidence precedes checkpoint fallbacks.
                    appendLine(diagnostic)
                    if (record != null) append(checkpoint.describe(record))
                    if (!failureReason.isNullOrBlank()) appendLine("failureReason=$failureReason")
                },
            gameTitle = game?.customName ?: intent.getStringExtra("cartdeck.gameTitle") ?: game?.displayName(),
            system = "Xbox 360",
            engine = actualEngine ?: "Xenia",
            session = record?.getProperty("session"),
            processName = android.app.Application.getProcessName(),
            selectedEngineSHA256 =
                if (::engine.isInitialized) engine.properties.getProperty("core.sha256") else null,
            host = "Xenia Android",
            hostBuild = if (::engine.isInitialized) engine.properties.getProperty("native.build_id") else null,
            captureUnavailableReason = if (record == null) "SESSION_CHECKPOINT_UNAVAILABLE" else null,
            saveScope = record?.getProperty("saveScope"),
            saveWriteAt = record?.getProperty("saveWriteAt"),
            cartridgeId = game?.cartridgeId,
            mediaFormat = launchMediaFormat,
            launchStage = resolvedStage,
        )
    }

    private fun queuePipelineAB(mode: Xbox360PipelineAB.Mode) {
        if (!BuildConfig.DEBUG || !menuOpen || failed || leaving) return
        runCatching { Xbox360PipelineAB.queue(this, mode) }
            .onSuccess { pipelineABQueued = mode }
            .onFailure { menuPauseFeedback = "Could not prepare the Xbox 360 pipeline A/B test." }
    }

    private fun togglePerformanceCapture() {
        if (!BuildConfig.DEBUG || !booted || failed || leaving || !menuOpen) return
        val next = !xgfxDiagnosticsEnabled
        runCatching {
            requireNotNull(emulator).cartdeck_set_xgfx_diagnostics(next)
        }.onSuccess {
            xgfxDiagnosticsEnabled = next
        }.onFailure {
            menuPauseFeedback = "Xbox 360 diagnostic capture is unavailable in this engine."
        }
    }

    private fun copyReport() {
        (
            getSystemService(
                CLIPBOARD_SERVICE,
            ) as ClipboardManager
        ).setPrimaryClip(ClipData.newPlainText("CARTDECK Xbox 360", supportDiagnosticSnapshot()))
    }

    private var restartRequested = false

    private fun leave() {
        if (leaving) return
        runCatching { emulator?.cartdeck_set_xgfx_diagnostics(false) }
        xgfxDiagnosticsEnabled = false
        leaving = true
        if (booted) gameplayAudio.close()
        EngineShutdownDeadline.arm(applicationContext)
        preparation.requestCancellation()
        releaseInputs()
        syncPause()
        main.removeCallbacksAndMessages(null)
        lifecycleScope.launch {
            preparation.awaitCleanup()
            saveReport(runCatching { emulator?.cartdeck_report() }.getOrNull() ?: "stage=HOST_UNAVAILABLE")
            val result =
                Intent().putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, intent.getSerializableExtra("cartdeck.game"))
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
            setResult(
                if (failed) BaseGameActivity.RESULT_ERROR else Activity.RESULT_OK,
                result.apply {
                    putExtra("cartdeck.reopen", restartRequested && !failed)
                    if (failed) putExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR, message)
                },
            )
            finish()
        }
    }

    override fun onDestroy() {
        if (booted) gameplayAudio.close()
        presence.stop()
        main.removeCallbacksAndMessages(null)
        if (booted) {
            releaseInputs()
            emulator?.pause()
            emulator?.setup_surface(null)
        }
        super.onDestroy()
        // Upstream runtime is single-run. Only this isolated guest process exits after bounded shutdown.
        // No guest directory is cleared and no automatic relaunch is attempted.
        Process.killProcess(Process.myPid())
    }
}
