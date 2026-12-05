package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.settings.layout.PivotArcSettingsScreen
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.input.ControllerMappingEditorContent
import com.swordfish.lemuroid.app.shared.input.ControllerMappingProfileManager
import com.swordfish.lemuroid.app.shared.input.ControllerMappingScreenCore
import com.swordfish.lemuroid.app.shared.input.MappingApplyOutcome
import com.swordfish.lemuroid.app.shared.input.MappingEditorFlow
import com.swordfish.lemuroid.app.shared.input.MappingProfileLibrary
import com.swordfish.lemuroid.app.shared.input.MappingProfilePanel
import com.swordfish.lemuroid.app.shared.input.MappingProfileStore
import com.swordfish.lemuroid.app.shared.input.MappingScope
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import dagger.Lazy
import kotlinx.coroutines.launch
import java.util.UUID

/** Settings and cartridge entry points use the same editor, tester and store as native hosts. */
class ControllerSettingsActivity : ComponentActivity() {
    private lateinit var session: NativeControllerMappingSession

    // B3-05a: the mapping-profile editor flow, published by the Compose
    // section below so dispatchKeyEvent can route physical presses into an
    // active capture. Null until the section composes (and in mapping_only
    // mode, where the native session owns capture).
    private var mappingFlow: MappingEditorFlow? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val game = intent.getSerializableExtra("cartdeck.game") as? Game
        val engine = game?.let { runCatching { EngineSelectionPreferences(this).select(it, null).engine }.getOrNull() }
        val config = engine?.config ?: game?.let { GameSystem.findById(it.systemId).systemCoreConfigs.firstOrNull() }
        val controller =
            config?.controllerConfigs?.get(0)?.firstOrNull()?.touchControllerID
                ?: game?.let { nativePreviewController(GameSystem.findById(it.systemId).id) }
        val capacity =
            controllerPortCapacity(
                engine?.host,
                config?.controllerConfigs?.keys.orEmpty(),
                game != null,
            )
        session =
            NativeControllerMappingSession(
                this, lifecycleScope, controller, game?.cartridgeId,
                runtime = false, portCapacity = capacity,
            ) { null }
        if (game != null && config != null) {
            lifecycleScope.launch {
                val preferences = Lazy { SharedPreferencesHelper.getSharedPreferences(this@ControllerSettingsActivity) }
                val manager = ControllerConfigsManager(preferences)
                val selected = manager.getControllerConfigs(GameSystem.findById(game.systemId).id, config, game)[0]
                session.updateController(selected?.touchControllerID ?: controller)
            }
        }
        val nativeMotionHost =
            when (engine?.host) {
                NativeEngineRegistry.Host.HAKUX_SDL3 -> MotionArcCapabilityRegistry.Host.HAKUX
                NativeEngineRegistry.Host.ARMSX2_ANDROID -> MotionArcCapabilityRegistry.Host.ARMSX2
                NativeEngineRegistry.Host.XENIA_ANDROID -> MotionArcCapabilityRegistry.Host.XENIA
                else -> null
            }
        setContent {
            GameMenuTheme {
                GameMenuPanel(
                    title = game?.displayName() ?: "CARTDECK",
                    console = "Controller configuration",
                    page = "Controls",
                    canGoBack = true,
                    onBack = ::finish,
                    onResume = ::finish,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (intent.getBooleanExtra("cartdeck.mapping_only", false)) {
                            session.Panel()
                        } else {
                            UniversalControls(
                                game,
                                core = config,
                                libretroMotionArc = engine == null || engine.host == NativeEngineRegistry.Host.LIBRETRO,
                                nativeMotionArcHost = nativeMotionHost,
                                physical = { session.Panel() },
                                advanced = {
                                    PivotArcSettingsScreen(
                                        Modifier.heightIn(max = 360.dp),
                                        showLayoutChoices = false,
                                    )
                                },
                            )
                            MappingProfilesSection(onFlowReady = { mappingFlow = it })
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        session.start()
    }

    override fun onPause() {
        session.stop()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // B3-05a capture routing: while the mapping-profile editor is listening
        // for a control, physical presses feed its capture instead of the
        // native session. No capture target means the baseline routing below
        // is untouched.
        val flow = mappingFlow
        if (flow?.session()?.captureTarget() != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                flow.onPhysicalInput(KeyEvent.keyCodeToString(event.keyCode))
            }
            return true
        }
        if (::session.isInitialized && session.captureKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (::session.isInitialized) {
            session.observeMotion(event)
            if (event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return true
        }
        return super.dispatchGenericMotionEvent(event)
    }
}

/**
 * B3-05a host section: the mapping-profile panel + profile manager over the
 * persisted [MappingProfileStore], mounted below the baseline controls in
 * this activity (the Controls host the NAV HOOK names). The flow's only write
 * path is the store; library-level changes from the manager are persisted by
 * this host after each operation.
 *
 * Named limits, recorded rather than papered over: scope defaults are empty
 * because no in-tree producer maps a controller config's controls into
 * InputAssignment rows for a fresh library yet, and no runtime consumer
 * reads MappingProfileLibrary yet — the native session above still edits
 * ControllerConfigsManager. Both are CTRL-UX-01 follow-ups, not host wiring.
 */
@Composable
private fun MappingProfilesSection(onFlowReady: (MappingEditorFlow) -> Unit) {
    val context = LocalContext.current
    val store = remember { MappingProfileStore.open(context) }
    val library =
        remember {
            MappingProfileLibrary(store.load()) { UUID.randomUUID().toString() }
        }
    val flow =
        remember {
            MappingEditorFlow(
                library = library,
                supportedScopes = MappingScope.entries.toSet(),
                defaultsForScope = { emptyList() },
                persist = store::save,
            )
        }
    val core = remember { ControllerMappingScreenCore(library, flow) }
    var revision by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val model = remember(revision) { core.model() }
    SideEffect { onFlowReady(flow) }

    fun persistLibrary() {
        store.save(library.state)
        revision++
    }

    Column {
        MappingProfilePanel(
            state = library.state,
            editingProfileId = flow.editingProfile()?.id,
            dirty = flow.isDirty(),
            error = error,
            onSelectProfile = { profileId ->
                library.activate(profileId)
                persistLibrary()
            },
            onBeginEdit = { profileId ->
                error = null
                flow.beginEdit(profileId)
                revision++
            },
            onApply = {
                error =
                    when (val outcome = flow.apply()) {
                        MappingApplyOutcome.Applied -> null
                        is MappingApplyOutcome.ConflictUnresolved ->
                            "Resolve the mapping conflicts before applying."
                        MappingApplyOutcome.PersistFailed ->
                            "The mapping could not be saved; the previous profile is unchanged."
                        MappingApplyOutcome.NoSession -> "No mapping edit is in progress."
                    }
                revision++
            },
            onDiscard = {
                flow.discard()
                error = null
                revision++
            },
            onReset = {
                flow.resetWithConfirmation(confirmed = true)
                revision++
            },
            onClose = {
                flow.discard()
                error = null
                revision++
            },
            editorContent = {
                ControllerMappingEditorContent(
                    model = model,
                    onCapture = { control ->
                        core.beginCapture(control)
                        revision++
                    },
                    onCancelCapture = {
                        core.cancelCapture()
                        revision++
                    },
                    onTapSwap = { control ->
                        core.tapSwap(control)
                        revision++
                    },
                )
            },
        )
        ControllerMappingProfileManager(
            model = model,
            onCreateProfile = { name ->
                core.createProfile(name, MappingScope.PHYSICAL_DEVICE_DEFAULT)
                persistLibrary()
            },
            onRenameProfile = { profileId, newName ->
                core.renameProfile(profileId, newName)
                persistLibrary()
            },
            onDuplicateProfile = { profileId ->
                core.duplicateProfile(profileId)
                persistLibrary()
            },
            onDeleteProfile = { profileId ->
                core.deleteProfile(profileId)
                persistLibrary()
            },
        )
    }
}

internal fun controllerPortCapacity(
    host: NativeEngineRegistry.Host?,
    declared: Set<Int>,
    hasGame: Boolean,
): Int =
    when (host) {
        NativeEngineRegistry.Host.ARMSX3_ANDROID, NativeEngineRegistry.Host.RPCS3_LIBRETRO -> 7
        NativeEngineRegistry.Host.LIBRETRO -> ((declared.maxOrNull() ?: 0) + 1).coerceIn(1, 16)
        null -> if (hasGame) ((declared.maxOrNull() ?: 0) + 1).coerceIn(1, 16) else 16
        else -> 1 // Current native JNI adapters expose a single attached gameplay pad.
    }
