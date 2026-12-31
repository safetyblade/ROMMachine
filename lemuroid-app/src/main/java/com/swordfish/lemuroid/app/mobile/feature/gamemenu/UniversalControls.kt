package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.game.ArcControlMode
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckConsoleShell
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckHardwareSeats
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckLayoutMode
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckViewportPolicy
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcAccessory
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcCombinedControls
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcDirectionSize
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcDirectionStore
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfile
import com.swordfish.lemuroid.app.mobile.feature.game.GripArcProfileStore
import com.swordfish.lemuroid.app.mobile.feature.game.MotionArcDualEntryLayout
import com.swordfish.lemuroid.app.mobile.feature.game.MotionArcNativeControls
import com.swordfish.lemuroid.app.mobile.feature.game.MotionArcNativeEntries
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcBounds
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcControlGroup
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcHand
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcLayoutProfile
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcModuleGeometry
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcPositionSolver
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcResolution
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSettingsStore
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSoloProfiles
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSoloSolver
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcHardware
import com.swordfish.lemuroid.app.mobile.feature.game.StandaloneGripArcLayout
import com.swordfish.lemuroid.app.mobile.feature.game.forSystem
import com.swordfish.lemuroid.app.mobile.feature.game.gripArcAssignmentMode
import com.swordfish.lemuroid.app.mobile.feature.game.pivotArcHardwareSeatKey
import com.swordfish.lemuroid.app.mobile.feature.game.rememberGripArcDirectionSize
import com.swordfish.lemuroid.app.mobile.feature.game.rememberGripArcProfile
import com.swordfish.lemuroid.app.mobile.feature.game.rememberPivotArcSettings
import com.swordfish.lemuroid.app.mobile.feature.game.standaloneGripFactory
import com.swordfish.lemuroid.app.mobile.feature.game.supportsDirectionSize
import com.swordfish.lemuroid.app.mobile.feature.game.supportsStandaloneGripActions
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.game.ControllerType
import com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.TriggerPressureSettings
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuEngine
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.layouts.LocalWiiNunchukPointerStick
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import dagger.Lazy
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun nativePreviewController(system: SystemID): TouchControllerID? =
    when (system) {
        SystemID.XBOX -> TouchControllerID.XBOX
        SystemID.XBOX360 -> TouchControllerID.XBOX360
        SystemID.PLAYSTATION_2, SystemID.PLAYSTATION_3, SystemID.PLAYSTATION_VITA -> TouchControllerID.PSX_DUALSHOCK
        SystemID.WII_U -> TouchControllerID.WII_CLASSIC
        else -> null
    }

@Composable
internal fun UniversalControls(
    game: Game?,
    core: SystemCoreConfig? = null,
    activeController: String? = null,
    onLiveController: ((String) -> Unit)? = null,
    orientationSupported: Boolean = true,
    libretroMotionArc: Boolean = true,
    nativeMotionArcHost: MotionArcCapabilityRegistry.Host? = null,
    physical: @Composable () -> Unit = {},
    advanced: (@Composable () -> Unit)? = null,
    onSavedController: ((TouchControllerID) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val global by rememberPivotArcSettings()
    val profile = game?.let { rememberGripArcProfile(it).value }
    val store = remember(context) { GripArcProfileStore(context) }
    val globalStore = remember(context) { PivotArcSettingsStore(context) }
    val manager =
        remember(context) {
            ControllerConfigsManager(Lazy { SharedPreferencesHelper.getSharedPreferences(context) })
        }
    var example by remember { mutableStateOf(SystemID.GBA) }
    val system = game?.let { SystemID.entries.firstOrNull { system -> system.dbname == it.systemId } } ?: example
    val config = core ?: remember(system) { GameSystem.findById(system.dbname).systemCoreConfigs.firstOrNull() }
    val controllers = config?.controllerConfigs?.get(0).orEmpty()
    var nativeName by remember(game?.cartridgeId, config, activeController) { mutableStateOf(activeController) }
    LaunchedEffect(game?.cartridgeId, config, activeController) {
        if (activeController == null && config != null) {
            nativeName = manager.getControllerConfigs(system, config, game)[0]?.name
        }
    }
    val controller =
        (controllers.firstOrNull { it.name == nativeName } ?: controllers.firstOrNull())?.touchControllerID
            ?: nativePreviewController(system)
    val wiiuPro =
        system == SystemID.WII_U &&
            context.getSharedPreferences("wiiu-runtime", android.content.Context.MODE_PRIVATE)
                .getBoolean("pro.${game?.cartridgeId}", false)
    val assignmentMode =
        gripArcAssignmentMode(controller, global.pspAnalogPrimary, wiiuPro.takeIf { system == SystemID.WII_U })
    val modeProfile = game?.let { rememberGripArcProfile(it, assignmentMode).value }
    val defaultMode = global.mode.forSystem(system)
    val selected = profile?.mode ?: defaultMode
    val inheritsLayout = game != null && !store.hasSelection(game)
    var previewLandscape by remember { mutableStateOf(false) }
    var task by androidx.compose.runtime.saveable.rememberSaveable(
        game?.cartridgeId,
    ) { mutableStateOf("Touch controls") }
    var openPressure by remember { mutableStateOf(false) }
    var openProgrammer by remember { mutableStateOf(false) }
    var examplesOpen by remember { mutableStateOf(false) }
    var feedback by remember(game?.cartridgeId) { mutableStateOf<String?>(null) }
    val motionStore = remember(context) { MotionArcSettings(context) }
    var motion by remember(game?.cartridgeId) { mutableStateOf(motionStore.read(game?.cartridgeId)) }
    val motionHost =
        nativeMotionArcHost ?: if (system == SystemID.WII_U && WiiuEngine.engineeringBuild) {
            MotionArcCapabilityRegistry.cemuHost(wiiuPro)
        } else {
            MotionArcCapabilityRegistry.libretroHost(config?.coreID.takeIf { libretroMotionArc })
        }
    val motionCapability = MotionArcCapabilityRegistry.resolve(system, controller, motionHost)
    val controllerType = ControllerType.resolve(selected, motion, system, controller, motionHost)
    val legacyMotionDisabled = motion.disableMotion()
    val motionActive = controllerType is ControllerType.MotionArc
    val motionSupported =
        controller == TouchControllerID.WII_NUNCHUK &&
            config?.exposedSettings?.any { option ->
                option.key == "dolphin_ir_mode" && option.values.any { it.key == "0" }
            } == true
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val scopeLabel =
            if (game == null) {
                "Global default"
            } else if (inheritsLayout && !motionActive) {
                "Inherited layout"
            } else {
                "This cartridge"
            }
        val layoutLabel =
            when {
                motionActive -> "MotionARC"
                selected.hasPivot -> "PivotARC"
                selected.hasGrip -> "GripARC"
                else -> "Standard"
            }
        val pad = com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.owner?.device?.name
        Text("${game?.title ?: "Default controls"} · $layoutLabel", style = MaterialTheme.typography.titleMedium)
        Text(
            "$scopeLabel · ${stringResource(
                GameSystem.findById(system.dbname).titleResId,
            )} · ${pad ?: "Touch available"}",
            style = MaterialTheme.typography.bodySmall,
        )
        GameMenuLink("Physical controller · Map and test") { task = "Physical" }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOfNotNull("Touch controls", "Clip-on", advanced?.let { "Advanced" }).forEach { name ->
                FilterChip(task == name, {
                    task = name
                }, { Text(name) }, modifier = Modifier.weight(if (name == "Touch controls") 1.4f else 1f))
            }
        }
        if (task == "Physical") {
            physical()
            return@Column
        }
        if (task == "Advanced" && advanced != null) {
            advanced()
            return@Column
        }
        if (task == "Clip-on") {
            Text("Clip-on controller", style = MaterialTheme.typography.titleMedium)
            val mounted = com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.owner
            val connected = mounted?.device?.id?.let { android.view.InputDevice.getDevice(it) }
            if (connected != null) {
                PhysicalProfilePanel(
                    connected,
                    remember(context) {
                        com.swordfish.lemuroid.app.shared.input.ControllerProfileStore(context)
                    },
                )
            } else {
                Text("Connect your controller to adjust fit in Physical setup.")
            }
            Text("Choose the panel in Customisation Studio → Clip-on controller designs.")
            if (game == null || com.swordfish.lemuroid.app.mobile.feature.game.supportsMountedStick(controller)) {
                val state = if (global.mountedStick) "On" else "Off"
                GameMenuLink("Touch stick with clip-on controller · $state") {
                    globalStore.save(globalStore.read().copy(mountedStick = !global.mountedStick))
                }
                Text("Adds a left stick below the game in portrait when space allows. Applies to all supported games.")
            } else {
                Text("A touch stick is unavailable for this controller.")
            }
            return@Column
        }
        if (game == null) {
            Text(
                "Preview only · changes set the default for supported consoles",
                style = MaterialTheme.typography.titleMedium,
            )
            GameMenuLink("Preview system · ${stringResource(GameSystem.findById(system.dbname).titleResId)}") {
                examplesOpen = !examplesOpen
            }
            if (examplesOpen) {
                SystemID.entries.filter { NativeGameSystems.active(it.dbname) }.forEach {
                    GameMenuLink(stringResource(GameSystem.findById(it.dbname).titleResId)) {
                        example = it
                        examplesOpen = false
                    }
                }
            }
        }
        if (system == SystemID.PLAYSTATION_VITA) {
            Text("Vita controller · dual analogue, L/R, Start and Select")
            Text("Front touchscreen and rear touchpad are separate Vita inputs.")
            Text("Standard, GripARC, MotionARC and PivotARC use CARTDECK controls. Native controls are recovery only.")
            Text("PivotARC is portrait-only. Landscape uses Standard and retains your PivotARC selection.")
        }
        if (controllers.size > 1) {
            var chooseNative by remember { mutableStateOf(false) }
            val title = if (system == SystemID.WII) "Wii controller" else "Console controller"
            GameMenuLink(title) { chooseNative = true }
            controllers.firstOrNull { it.touchControllerID == controller }?.let {
                Text(stringResource(it.displayName))
            }
            if (chooseNative) {
                AlertDialog(
                    onDismissRequest = { chooseNative = false },
                    title = { Text(title) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            controllers.forEach { option ->
                                GameMenuLink(stringResource(option.displayName)) {
                                    chooseNative = false
                                    if (onLiveController != null && system == SystemID.WII) {
                                        onLiveController(option.name)
                                    } else if (config != null) {
                                        scope.launch {
                                            if (manager.selectController(system, config, 0, option.name, game)) {
                                                nativeName = option.name
                                                onSavedController?.invoke(option.touchControllerID)
                                                feedback =
                                                    if (onLiveController != null) {
                                                        "Controller saved. Restart the game to apply."
                                                    } else {
                                                        "Controller saved."
                                                    }
                                            } else {
                                                feedback = "Could not save controller."
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { chooseNative = false }) { Text("Cancel") } },
                )
            }
        }
        val pointerMode =
            if (motionActive) {
                "0"
            } else if (
                controller in setOf(TouchControllerID.WII_NUNCHUK, TouchControllerID.WII_SIDEWAYS) && config != null
            ) {
                WiiPointerControls(game, config) { feedback = it }
            } else {
                "2"
            }
        if (!motionActive && controller == TouchControllerID.WII_NUNCHUK && game != null) {
            val firePreferences =
                remember(context) {
                    context.getSharedPreferences("cartdeck_wii_pointer_fire", android.content.Context.MODE_PRIVATE)
                }
            var fireKey by remember(game.cartridgeId) {
                mutableStateOf(firePreferences.getInt(game.cartridgeId, android.view.KeyEvent.KEYCODE_BUTTON_B))
            }
            Text("Aim & Fire", style = MaterialTheme.typography.titleMedium)
            Text("Starts in Aim Only. Arm during gameplay; fire releases with the pointer.")
            if (pointerMode == "0") Text("Relative IR coupling is not yet verified.")
            for ((code, name) in listOf(
                android.view.KeyEvent.KEYCODE_BUTTON_B to "B",
                android.view.KeyEvent.KEYCODE_BUTTON_A to "A",
            )) {
                GameMenuLink("Fire button $name" + if (fireKey == code) " · Selected" else "") {
                    firePreferences.edit().putInt(game.cartridgeId, code).apply()
                    fireKey = code
                }
            }
        }
        Text("Preview orientation", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!previewLandscape, { previewLandscape = false }, { Text("Preview portrait") })
            FilterChip(previewLandscape, { previewLandscape = true }, { Text("Preview landscape") })
        }
        val supportedPivot =
            controller != null && (
                PivotArcSoloProfiles.forMode(system, controller) != null ||
                    PivotArcSoloProfiles.forNativeHost(system, controller) != null ||
                    PivotArcLayoutProfile.activeFor(system) != null
            )
        Text("Controller type", style = MaterialTheme.typography.titleMedium)
        if (controller == TouchControllerID.PSP) {
            Text(
                "GripARC adds four programmable keys for holds, turbo and combinations.",
            )
        }
        for (pair in ArcControlMode.selectable.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mode in pair) {
                    ControllerLayoutCard(
                        modifier = Modifier.weight(1f),
                        mode = mode,
                        selected = !motionActive && mode == selected,
                        inheritsLayout = inheritsLayout,
                        system = system,
                        controller = controller,
                        landscape = previewLandscape,
                        supportedPivot = supportedPivot,
                        pointerMode = pointerMode,
                        gripProfile = modeProfile,
                        wiiuPro = wiiuPro,
                        onApply = {
                            if (game != null) {
                                val saved = store.saveLayout(game, mode)
                                val switched =
                                    motion == legacyMotionDisabled ||
                                        (saved && motionStore.save(game.cartridgeId, legacyMotionDisabled))
                                if (saved && switched) motion = legacyMotionDisabled
                                feedback =
                                    if (saved && switched) "Layout applied." else "Could not save controls."
                            } else {
                                val layout =
                                    when (mode) {
                                        ArcControlMode.STANDARD_GRIPARC -> CartdeckLayoutMode.GRIPARC
                                        ArcControlMode.PIVOTARC -> CartdeckLayoutMode.ONE_HAND
                                        else -> CartdeckLayoutMode.STANDARD
                                    }
                                globalStore.save(globalStore.read().copy(mode = layout))
                                feedback =
                                    if (layout == CartdeckLayoutMode.GRIPARC) {
                                        "GripARC is the default for supported controllers."
                                    } else {
                                        "Default layout applied."
                                    }
                            }
                        },
                    )
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        if (game != null && system == SystemID.WII && controller != TouchControllerID.WII_CLASSIC &&
            (motionSupported || motion.enabled)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "MotionARC",
                        style = MaterialTheme.typography.titleMedium,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    )
                    if (motionActive) Text("Selected")
                    Text("Aim only or Fire + Aim. Touch to shoot, hold to charge and drag to track.")
                    if (!motionSupported) Text("Select Wii Remote + Nunchuk with relative IR support first.")
                    val selectionLabel = if (motion.enabled) "Return to previous layout" else "Use MotionARC"
                    GameMenuLink(
                        selectionLabel,
                        enabled = motion.enabled || motionSupported,
                    ) {
                        val next = motion.copy(enabled = !motion.enabled)
                        if (motionStore.save(game.cartridgeId, next)) {
                            motion = next
                            feedback = "Controller type saved. Resume the game to apply."
                        } else {
                            feedback = "Could not save controller type."
                        }
                    }
                    if (motionActive) {
                        Text("Primary action · Fire + Aim / R2")
                        for (action in MotionArcCapabilityRegistry.wiiRelativePointer.actions) {
                            val code = action.keyCode
                            val label = action.label
                            GameMenuLink(label + if (motion.primary == code) " · Selected" else "") {
                                val next = motion.copy(primary = code)
                                if (motionStore.save(game.cartridgeId, next)) {
                                    motion = next
                                    feedback = "MotionARC action saved."
                                } else {
                                    feedback = "Could not save MotionARC action."
                                }
                            }
                        }
                        Text("Aiming sensitivity · ${motion.sensitivity}%")
                        val speeds = listOf(25 to "Precision", 45 to "Balanced", 70 to "Fast", 100 to "Maximum")
                        for ((speed, label) in speeds) {
                            GameMenuLink(
                                "$label · $speed%" + if (motion.sensitivity == speed) " · Selected" else "",
                            ) {
                                val next = motion.copy(sensitivity = speed)
                                if (motionStore.save(game.cartridgeId, next)) {
                                    motion = next
                                    feedback = "MotionARC sensitivity saved."
                                } else {
                                    feedback = "Could not save MotionARC sensitivity."
                                }
                            }
                        }
                        Text("Touch aiming direction")
                        GameMenuLink("Invert horizontal · " + if (motion.invertX) "On" else "Off") {
                            val next = motion.copy(invertX = !motion.invertX)
                            if (motionStore.save(game.cartridgeId, next)) {
                                motion = next
                                feedback = "MotionARC horizontal direction saved."
                            } else {
                                feedback = "Could not save direction."
                            }
                        }
                        GameMenuLink("Invert vertical · " + if (motion.invertY) "On" else "Off") {
                            val next = motion.copy(invertY = !motion.invertY)
                            if (motionStore.save(game.cartridgeId, next)) {
                                motion = next
                                feedback = "MotionARC vertical direction saved."
                            } else {
                                feedback = "Could not save direction."
                            }
                        }
                        Text("Gamepad: left stick moves, right stick aims, R2 action, L2 Z.")
                        Text("Standard mappings are retained.")
                    }
                }
            }
        }
        val nativeCapabilities = MotionArcCapabilityRegistry.nativeCapabilities.filter { it.system == system }
        val nativeCapability =
            motionCapability?.takeIf { it.profileKey != null }
                ?: nativeCapabilities.firstOrNull { it.host == motionHost }
                ?: nativeCapabilities.firstOrNull()
        val nativeProfile = nativeCapability?.let(motion::profile)
        if (game != null && nativeCapability != null && nativeProfile != null &&
            (
                motionCapability == nativeCapability ||
                    (nativeProfile.enabled && controller != TouchControllerID.WII_NUNCHUK)
            )
        ) {
            NativeMotionArcCard(
                capability = nativeCapability,
                profile = nativeProfile,
                supported = motionCapability == nativeCapability,
                landscape = previewLandscape,
                onChange = { profile ->
                    val next = motion.withProfile(nativeCapability, profile)
                    if (motionStore.save(game.cartridgeId, next)) {
                        motion = next
                        feedback = "Controller type saved. Resume the game to apply."
                    } else {
                        feedback = "Could not save MotionARC settings."
                    }
                },
            )
        }
        if (game != null && store.hasSelection(game)) {
            GameMenuLink("Use global layout default") {
                val saved = store.useGlobalLayout(game)
                val switched =
                    motion == legacyMotionDisabled ||
                        (saved && motionStore.save(game.cartridgeId, legacyMotionDisabled))
                if (saved && switched) motion = legacyMotionDisabled
                feedback = if (saved && switched) "Using the global layout." else "Could not save controls."
            }
        }
        if (orientationSupported && (game == null || config != null)) {
            var choice by remember(game?.cartridgeId) { mutableStateOf(game?.let(store::orientationOverride)) }
            var orientationOpen by remember { mutableStateOf(false) }
            GameMenuLink("Gameplay orientation · ${(choice ?: global.orientation).name.lowercase()}") {
                orientationOpen = !orientationOpen
            }
            if (orientationOpen) {
                DisplayOrientationGuide((choice ?: global.orientation).name)
                for (orientation in ControlsOrientation.entries) {
                    val active = (choice ?: global.orientation) == orientation
                    GameMenuLink(
                        orientation.name.lowercase().replaceFirstChar(Char::uppercaseChar) +
                            if (active) " · Selected" else "",
                    ) {
                        if (game == null) {
                            globalStore.save(globalStore.read().copy(orientation = orientation))
                            feedback = "Default orientation saved."
                        } else if (store.saveOrientation(game, orientation)) {
                            choice = orientation
                            feedback = "Orientation saved. Applies the next time you open the game."
                        }
                    }
                }
                if (game != null && choice != null) {
                    GameMenuLink("Use global orientation") {
                        if (store.saveOrientation(game, null)) choice = null
                    }
                }
            }
        }
        if (supportsDirectionSize(controller) && supportsStandaloneGripActions(system)) {
            val directionSize by rememberGripArcDirectionSize(system)
            val directionStore = remember(context) { GripArcDirectionStore(context) }
            Text("Directional pad size · ${directionSize.label}")
            Text("Applies to this console in GripARC. Size is limited by available space.")
            GripArcDirectionSize.entries.forEach { size ->
                GameMenuLink(size.label) {
                    runCatching { directionStore.save(system, size) }
                        .onFailure { feedback = "Could not save directional size." }
                }
            }
        }
        feedback?.let { Text(it) }
        if (game != null && profile?.mode?.hasGrip == true) {
            GameMenuLink("Programmable controls") { openProgrammer = !openProgrammer }
            if (openProgrammer) {
                GripArcEditorScreen(game, embedded = true, controller = controller, assignmentMode = assignmentMode)
            }
        }
        val pressureHost =
            when (motionHost) {
                MotionArcCapabilityRegistry.Host.XENIA -> TriggerPressureSettings.Host.XENIA
                MotionArcCapabilityRegistry.Host.HAKUX -> TriggerPressureSettings.Host.HAKUX
                MotionArcCapabilityRegistry.Host.ARMSX2 -> TriggerPressureSettings.Host.ARMSX2
                else -> null
            }
        if (game != null && pressureHost != null) {
            GameMenuLink("Pressure & Triggers") { openPressure = !openPressure }
            if (openPressure) TriggerPressurePanel(game.cartridgeId, pressureHost)
        }
    }
}

@Composable
private fun ControllerLayoutCard(
    modifier: Modifier,
    mode: ArcControlMode,
    selected: Boolean,
    inheritsLayout: Boolean,
    system: SystemID,
    controller: TouchControllerID?,
    landscape: Boolean,
    supportedPivot: Boolean,
    pointerMode: String,
    gripProfile: GripArcProfile?,
    wiiuPro: Boolean,
    onApply: () -> Unit,
) {
    val (title, description) =
        when (mode) {
            ArcControlMode.STANDARD -> "Standard" to "Classic controls"
            ArcControlMode.PIVOTARC, ArcControlMode.PIVOTARC_GRIPARC -> "PivotARC" to "On-the-go play"
            ArcControlMode.STANDARD_GRIPARC -> "GripARC" to "Power-user controls"
        }
    val availableGrip =
        mode == ArcControlMode.STANDARD_GRIPARC && supportsStandaloneGripActions(system) &&
            StandaloneGripArcLayout.supports(controller)
    val available =
        if (mode.hasGrip) {
            availableGrip
        } else {
            controller != null && (!mode.hasPivot || (supportedPivot && !landscape))
        }
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description)
            if (selected && inheritsLayout) Text("Selected via global default")
            when {
                mode.hasGrip && !availableGrip -> Text("This hardware configuration is not yet implemented.")
                controller == null -> Text("Touch preview unavailable for this engine.")
                mode.hasPivot && !supportedPivot -> Text("PivotARC is unavailable for this controller.")
                mode.hasPivot && landscape -> Text("PivotARC uses Standard controls in landscape.")
                else -> ControlsLayoutPreview(system, controller, mode, landscape, pointerMode, gripProfile, wiiuPro)
            }
            if (available || selected) {
                TextButton(enabled = available && (!selected || inheritsLayout), onClick = onApply) {
                    val action =
                        when {
                            !selected -> "Use $title"
                            inheritsLayout -> "Keep for this cartridge"
                            else -> "Selected"
                        }
                    Text(action)
                }
            }
        }
    }
}

@Composable
private fun WiiPointerControls(
    game: Game?,
    config: SystemCoreConfig,
    feedback: (String) -> Unit,
): String {
    val key = "dolphin_ir_mode"
    val options = config.exposedSettings.firstOrNull { it.key == key }?.values.orEmpty()
    if (options.isEmpty()) return "2"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val namespace = DisplayEngineOptions.namespace(SystemID.WII.dbname, config)
    val preferenceKey = CoreVariablesManager.computeSharedPreferenceKey(key, SystemID.WII.dbname)
    val preferences = remember(context) { SharedPreferencesHelper.getSharedPreferences(context) }
    val store = remember(context) { DisplaySettingsStore(context) }
    val allowed = remember(config) { options.map { it.key }.toSet() }
    var value by remember(game?.cartridgeId, config) { mutableStateOf("2") }
    LaunchedEffect(game?.cartridgeId, config) {
        value =
            withContext(Dispatchers.IO) {
                store.readSafely(game?.cartridgeId).effective.engineOptions["$namespace:$key"]
                    ?: preferences.getString(preferenceKey, "2") ?: "2"
            }
    }
    Text("Wii pointer", style = MaterialTheme.typography.titleMedium)
    for (option in options) {
        GameMenuLink(stringResource(option.titleId) + if (option.key == value) " · Selected" else "") {
            scope.launch {
                val saved =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            if (game != null) {
                                store.setEngineOption(game.cartridgeId, namespace, key, option.key, allowed)
                                true
                            } else {
                                preferences.edit().putString(preferenceKey, option.key).commit()
                            }
                        }.getOrDefault(false)
                    }
                if (saved) value = option.key
                feedback(if (saved) "Wii pointer saved." else "Could not save Wii pointer.")
            }
        }
    }
    return value
}

@Composable
internal fun ControlsLayoutPreview(
    system: SystemID,
    controller: TouchControllerID,
    mode: ArcControlMode,
    landscape: Boolean,
    pointerMode: String,
    gripProfile: GripArcProfile?,
    wiiuPro: Boolean = false,
) {
    val context = LocalContext.current
    val settings by rememberPivotArcSettings()
    val directionSize by rememberGripArcDirectionSize(system)
    val width = if (landscape) 740 else 393
    val height = if (landscape) 360 else 852
    val root = PivotArcBounds(0f, 0f, width.toFloat(), height.toFloat())
    val viewport =
        if (landscape) {
            PivotArcBounds(180f, 15f, 560f, if (mode.hasGrip) 290f else 300f)
        } else if (CartdeckViewportPolicy.portraitMode(system) == CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN) {
            PivotArcBounds(18f, 18f, 375f, 410f)
        } else {
            val (w, h) = CartdeckViewportPolicy.portraitApertureRatio(system, 852f).split(':').map(String::toFloat)
            PivotArcBounds(22f, 84f, 371f, 84f + 349f * h / w)
        }
    val standardNunchuk = mode == ArcControlMode.STANDARD && controller == TouchControllerID.WII_NUNCHUK && !landscape
    val profile =
        remember(system, controller, settings.pspAnalogPrimary, pointerMode, standardNunchuk) {
            if (standardNunchuk) {
                return@remember PivotArcSoloProfiles.wiiNunchuk(pointerMode != "2", fixedHolds = false)
            }

            PivotArcSoloProfiles.forMode(system, controller, settings.pspAnalogPrimary, pointerMode != "2")
                ?: PivotArcSoloProfiles.forNativeHost(system, controller)
        }
    val fit =
        remember(system, controller, mode, landscape, settings, profile) {
            if (!mode.hasPivot) {
                null
            } else {
                val safe = PivotArcBounds(8f, 32f, 385f, 820f)
                val left = settings.hand == PivotArcHand.LEFT
                if (profile != null) {
                    PivotArcSoloSolver.resolve(
                        profile,
                        safe,
                        viewport,
                        left,
                        settings.offsetXdp,
                        settings.offsetYdp,
                        landscape,
                    )
                } else {
                    PivotArcLayoutProfile.activeFor(system)?.let { active ->
                        PivotArcPositionSolver.resolve(
                            PivotArcLayoutProfile.load(context), active, safe, viewport, left,
                            settings.offsetXdp, settings.offsetYdp, landscape, requireHardware = true,
                        )
                    }
                }
            }
        }
    val placed =
        if (standardNunchuk && profile != null) {
            PivotArcSoloProfiles.standardWiiNunchuk(profile, PivotArcBounds(8f, 32f, 385f, 820f), viewport)
        } else {
            (fit as? PivotArcResolution.Fits)?.placement
        }
    if (mode.hasPivot && placed == null) {
        Text("PivotARC cannot fit this reference handset.")
        return
    }
    val native = remember(controller) { TouchControllerID.getConfig(controller) }
    val gripAppearance = if (mode == ArcControlMode.STANDARD_GRIPARC) rememberGameplayAppearance() else null
    val tokens = gripAppearance?.tokens ?: context.resolveCartdeckEdition(CartdeckEditionPreset.ORIGINAL)
    val grip =
        if (mode == ArcControlMode.STANDARD_GRIPARC && supportsStandaloneGripActions(system) &&
            StandaloneGripArcLayout.supports(controller)
        ) {
            val safe = if (landscape) PivotArcBounds(8f, 8f, 732f, 352f) else PivotArcBounds(8f, 32f, 385f, 820f)
            StandaloneGripArcLayout.inventoryFor(
                controller,
                system,
                wiiuPro,
                wiiPointerStick = pointerMode != "2",
            )?.let {
                StandaloneGripArcLayout.resolveStandalone(
                    it,
                    safe,
                    viewport,
                    landscape,
                    settings.pspAnalogPrimary,
                    directionSize,
                )
            }
        } else {
            null
        }
    if (mode == ArcControlMode.STANDARD_GRIPARC && grip == null) {
        Text("GripARC cannot fit this reference handset.")
        return
    }
    val touches = placed?.controls.orEmpty()
    Layout(
        modifier = Modifier.fillMaxWidth().height(if (landscape) 132.dp else 216.dp).clearAndSetSemantics {},
        content = {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.fillMaxSize().background(tokens.bezel)) {
                    val contoured = mode.hasPivot && system != SystemID.GBA
                    CartdeckConsoleShell(
                        tokens,
                        viewport.asRect(),
                        root.asRect(),
                        landscape,
                        (grip?.let { it.controls.values + it.dock.targets.values } ?: touches.values)
                            .map { it.asRect() },
                        mountedPivotDeck = contoured,
                        patternId = gripAppearance?.patternId ?: CartdeckSurfaceDesign.PATTERN_NONE,
                        stampId = gripAppearance?.stampId ?: CartdeckSurfaceDesign.STAMP_NONE,
                        decal = gripAppearance?.decal,
                    )
                    if (grip != null) StandaloneGripArcHardware(grip, tokens, landscape)
                    if (placed != null) {
                        CartdeckHardwareSeats(
                            rootBounds = root.asRect(),
                            videoBounds = viewport.asRect(),
                            inputBounds =
                                touches.mapKeys {
                                    pivotArcHardwareSeatKey(
                                        it.key,
                                    )
                                }.mapValues { it.value.asRect() },
                            tokens = tokens,
                            edition = CartdeckEditionPreset.ORIGINAL,
                            isDualScreen = system == SystemID.NDS,
                            customColours = false,
                            pivotArc = mode.hasPivot,
                            measuredStandard = standardNunchuk,
                            contouredPivot = contoured,
                            pivotUtilities = profile?.hardwareUtilities ?: PivotArcModuleGeometry.legacyUtilityKeys,
                        )
                    }
                    CompositionLocalProvider(
                        LocalLemuroidPadTheme provides
                            (gripAppearance?.let { LemuroidPadTheme(it.controllerPalette) } ?: LemuroidPadTheme()),
                        LocalWiiNunchukPointerStick provides (pointerMode != "2"),
                    ) {
                        PadKit(
                            onInputEvents = {},
                            hapticFeedbackType = HapticFeedbackType.NONE,
                            simulatedState = remember { mutableStateOf(InputState()) },
                            simulatedControlIds = remember { mutableStateOf(emptySet()) },
                        ) {
                            if (grip != null) {
                                GripArcCombinedControls(grip, standalone = true)
                            } else if (placed == null) {
                                val position =
                                    if (landscape) {
                                        Modifier.align(Alignment.CenterStart)
                                    } else {
                                        Modifier.align(Alignment.BottomStart)
                                    }
                                native.leftComposable(this, position, TouchControllerSettingsManager.Settings())
                                val right =
                                    if (landscape) {
                                        Modifier.align(Alignment.CenterEnd)
                                    } else {
                                        Modifier.align(Alignment.BottomEnd)
                                    }
                                native.rightComposable(this, right, TouchControllerSettingsManager.Settings())
                            } else {
                                PivotArcControlGroup(
                                    placed,
                                    system,
                                    emptySet(),
                                    tokens.accent,
                                    {},
                                    touchController = controller,
                                    soloProfile = profile,
                                )
                            }
                        }
                    }
                    if (grip != null) {
                        GripArcAccessory(
                            grip.dock,
                            gripProfile ?: standaloneGripFactory(system, controller) ?: GripArcProfile(),
                            tokens,
                            fullscreenWithGamepad = false,
                            isLoading = false,
                            onPressed = { _, _, _ -> },
                            drawHousing = false,
                            inputLabels = StandaloneGripArcLayout.actionLabels(grip.native),
                            typedActions = true,
                        )
                    }
                }
            }
        },
    ) { children, constraints ->
        val w = width
        val h = height
        val preview = children.single().measure(Constraints.fixed(w, h))
        val scale = minOf(constraints.maxWidth.toFloat() / w, constraints.maxHeight.toFloat() / h)
        layout(constraints.maxWidth, constraints.maxHeight) {
            preview.placeWithLayer(
                ((constraints.maxWidth - w * scale) / 2f).toInt(),
                ((constraints.maxHeight - h * scale) / 2f).toInt(),
            ) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

private fun PivotArcBounds.asRect() = Rect(left, top, right, bottom)

@Composable
private fun NativeMotionArcCard(
    capability: MotionArcCapabilityRegistry.Capability,
    profile: MotionArcCapabilityRegistry.NativeProfile,
    supported: Boolean,
    landscape: Boolean,
    onChange: (MotionArcCapabilityRegistry.NativeProfile) -> Unit,
) {
    var hardwarePreview by remember { mutableStateOf(true) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "MotionARC",
                style = MaterialTheme.typography.titleMedium,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            )
            if (!supported) Text("MotionARC is unavailable with the selected engine or controller.")
            if (supported) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(hardwarePreview, { hardwarePreview = true }, { Text("Hardware") })
                    FilterChip(!hardwarePreview, { hardwarePreview = false }, { Text("Minimal") })
                }
                NativeMotionArcPreview(capability, profile, landscape, hardwarePreview)
            }
            GameMenuLink(
                if (profile.enabled) "Return to previous layout" else "Use MotionARC",
                enabled = supported || profile.enabled,
            ) { onChange(profile.copy(enabled = !profile.enabled)) }
            if (profile.enabled && supported) {
                Text("Preset")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (preset in MotionArcCapabilityRegistry.Preset.entries) {
                        FilterChip(profile.preset == preset, { onChange(profile.copy(preset = preset)) }, {
                            Text(preset.name.lowercase().replaceFirstChar(Char::uppercaseChar))
                        })
                    }
                }
                if (profile.preset == MotionArcCapabilityRegistry.Preset.CUSTOM) {
                    for (stick in MotionArcCapabilityRegistry.Stick.entries) {
                        val name = stick.name.lowercase().replaceFirstChar(Char::uppercaseChar)
                        GameMenuLink("$name stick" + if (profile.stick == stick) " · Selected" else "") {
                            onChange(profile.copy(customStick = stick))
                        }
                    }
                }
                var chooseAction by remember { mutableStateOf(false) }
                GameMenuLink("Action button · ${profile.action(capability).label}") { chooseAction = true }
                if (chooseAction) {
                    AlertDialog(
                        onDismissRequest = { chooseAction = false },
                        title = { Text("Action button") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                for ((shoulder, actions) in capability.actions.groupBy { it.shoulder }) {
                                    Text(if (shoulder) "Shoulder" else "Face")
                                    for (action in actions) {
                                        GameMenuLink(action.label) {
                                            val selected = profile.actionIds + (profile.preset to action.id)
                                            onChange(profile.copy(actionIds = selected))
                                            chooseAction = false
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { chooseAction = false }) { Text("Cancel") } },
                    )
                }
                if (profile.action(capability).analogTrigger) {
                    GameMenuLink("Trigger level · ${profile.pressurePercent}%") {
                        val levels = MotionArcSettings.TRIGGER_LEVELS
                        val next = (levels.indexOf(profile.pressurePercent) + 1) % levels.size
                        onChange(profile.copy(pressurePercent = levels[next]))
                    }
                }
                GameMenuLink("Invert horizontal · ${if (profile.invertX) "On" else "Off"}") {
                    onChange(profile.copy(invertX = !profile.invertX))
                }
                GameMenuLink("Invert vertical · ${if (profile.invertY) "On" else "Off"}") {
                    onChange(profile.copy(invertY = !profile.invertY))
                }
                val responseName = profile.response.name.lowercase().replaceFirstChar(Char::uppercaseChar)
                GameMenuLink("Response · $responseName") {
                    val response =
                        if (profile.response == MotionArcCapabilityRegistry.Response.LINEAR) {
                            MotionArcCapabilityRegistry.Response.PRECISE
                        } else {
                            MotionArcCapabilityRegistry.Response.LINEAR
                        }
                    onChange(profile.copy(response = response))
                }
                GameMenuLink("Deadzone · ${profile.deadzonePercent}%") {
                    onChange(profile.copy(deadzonePercent = (profile.deadzonePercent + 10) % 40))
                }
            }
        }
    }
}

@Composable
private fun NativeMotionArcPreview(
    capability: MotionArcCapabilityRegistry.Capability,
    profile: MotionArcCapabilityRegistry.NativeProfile,
    landscape: Boolean,
    hardware: Boolean,
) {
    val w = if (landscape) 680 else 356
    val h = if (landscape) 340 else 420
    val viewport =
        if (landscape) {
            PivotArcBounds(158f, 0f, 522f, 275f)
        } else {
            PivotArcBounds(0f, 0f, 356f, 90f)
        }
    val safe = PivotArcBounds(0f, 0f, w.toFloat(), h.toFloat())
    val wiiuPro = capability.host == MotionArcCapabilityRegistry.Host.CEMU_PRO
    val definition = MotionArcDualEntryLayout.native(landscape, profile.stick, capability.system, wiiuPro)
    val fit = MotionArcDualEntryLayout.fit(safe, viewport, landscape, definition) ?: return
    val density = LocalDensity.current
    val width = with(density) { w.dp.roundToPx() }
    val height = with(density) { h.dp.roundToPx() }
    val appearance = rememberGameplayAppearance()
    Layout(
        modifier = Modifier.fillMaxWidth().height(if (landscape) 150.dp else 210.dp).clearAndSetSemantics {},
        content = {
            CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme(appearance.controllerPalette)) {
                Box(Modifier.fillMaxSize()) {
                    PadKit(
                        onInputEvents = {},
                        hapticFeedbackType = HapticFeedbackType.NONE,
                        simulatedState = remember { mutableStateOf(InputState()) },
                        simulatedControlIds = remember { mutableStateOf(emptySet()) },
                    ) {
                        MotionArcNativeControls(fit, hardware, appearance.tokens, capability.system, wiiuPro)
                    }
                    MotionArcNativeEntries(fit, profile, session = null, capability = capability)
                }
            }
        },
    ) { children, constraints ->
        val preview = children.single().measure(Constraints.fixed(width, height))
        val scale = minOf(constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
        layout(constraints.maxWidth, constraints.maxHeight) {
            preview.placeWithLayer(((constraints.maxWidth - width * scale) / 2f).toInt(), 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}
