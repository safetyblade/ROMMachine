package com.swordfish.lemuroid.app.mobile.feature.game

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstraintLayout
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.rememberDisplaySettings
import com.swordfish.lemuroid.app.mobile.feature.main.ReportCartlinkFrame
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.shared.game.ControllerType
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.PivotArcHeldInputGate
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalCartdeckControlBounds
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.PadKit
import gg.padkit.inputevents.InputEvent
import android.graphics.Rect as AndroidRect

/** The standard CARTDECK shell and PadKit own input; SDL only supplies the game surface beneath it. */
@Composable
internal fun XboxGameControls(
    onInput: (List<InputEvent>) -> Unit,
    settingsManager: TouchControllerSettingsManager? = null,
    controllerId: TouchControllerID = TouchControllerID.XBOX,
    physicalControllerConnected: Boolean = false,
    game: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
    onGripPressed: (Int, Boolean, Set<Int>) -> Unit = { _, _, _ -> },
    canUseGrip: () -> Boolean = { false },
    wiiuPro: Boolean = false,
    onGripMenu: () -> Unit = {},
    presentationAspect: Float = 4f / 3f,
    pivotSystem: SystemID? = null,
    pivotGate: PivotArcHeldInputGate? = null,
    onTogglePivotHold: (Int) -> Unit = {},
    nativeMotionArc: MotionArcNativeSession? = null,
    nativeMotionArcHost: MotionArcCapabilityRegistry.Host? = null,
    onLayoutFallback: (() -> Unit)? = null,
    onControlModeReleased: () -> Unit = {},
    onVitaViewport: ((AndroidRect, Boolean) -> Unit)? = null,
    onViewportUnavailable: () -> Unit = {},
    appearanceOverride: ShelfAppearance? = null,
    controlOpacity: Float = 1f,
    combinedDisplay: Boolean = false,
    onViewport: (AndroidRect) -> Unit,
) {
    val context = LocalContext.current
    val directionSystem =
        pivotSystem ?: game?.let { selected ->
            SystemID.entries.firstOrNull { it.dbname == selected.systemId }
        } ?: if (controllerId == TouchControllerID.XBOX360) SystemID.XBOX360 else SystemID.XBOX
    // SDL hosts already arbitrate their own window requests. Other native menus
    // can change Controls without pausing the Activity, including during pad play.
    if (directionSystem != SystemID.XBOX && directionSystem != SystemID.PLAYSTATION_VITA) {
        DisposableEffect(context, game) {
            val activity =
                generateSequence<Context>(context) { (it as? ContextWrapper)?.baseContext }
                    .filterIsInstance<Activity>().firstOrNull()
            val global = PivotArcSettingsStore(context)
            val profiles = GripArcProfileStore(context)

            fun applyOrientation() {
                if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                    activity.applyGameplayOrientation(game)
                }
            }
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == null || key.endsWith("orientation")) applyOrientation()
                }
            global.register(listener)
            profiles.listen(listener)
            applyOrientation()
            onDispose {
                profiles.unlisten(listener)
                global.unregister(listener)
            }
        }
    }
    val directionSize by rememberGripArcDirectionSize(directionSystem)
    val scope = rememberCoroutineScope()
    val display = rememberDisplaySettings(game?.cartridgeId)
    val resolved = rememberGameplayAppearance(appearanceOverride)
    val appearance = resolved.source
    val edition = resolved.edition
    val tokens = resolved.tokens
    val theme = remember(resolved.controllerPalette) { LemuroidPadTheme(resolved.controllerPalette) }
    val manager =
        settingsManager ?: remember {
            TouchControllerSettingsManager(SharedPreferencesHelper.getSharedPreferences(context))
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = !AdaptiveControllers.clipped && constraints.maxWidth > constraints.maxHeight
        // SDL owns the guest surface beneath this transparent Compose overlay.
        // The maximised path must not instantiate PadKit's virtual controller.
        val isTv =
            remember(context) {
                context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
            }
        val border = display.effective.touchBorder(landscape, !physicalControllerConnected && !isTv)
        if (AdaptiveControllers.maximised || landscape && (physicalControllerConnected || isTv)) {
            val shell = AdaptiveControllers.clipped && border == DisplaySettingsStore.Border.STANDARD
            if (AdaptiveControllers.clipped) GripFinish(resolved, shell)
            if (!AdaptiveControllers.clipped) ReportCartlinkFrame(null, emptyList())
            val rearSpace = if (pivotSystem == SystemID.PLAYSTATION_VITA) 56.dp else 0.dp
            Box(Modifier.fillMaxSize().padding(bottom = rearSpace)) {
                CartdeckMaximisedFrame(
                    tokens,
                    onViewport,
                    presentationAspect,
                    isTv,
                    border == DisplaySettingsStore.Border.MINIMAL,
                    lighting = resolved.lighting,
                    highContrast = appearance.highContrast,
                    surroundArt = display.effective.surroundArt,
                    mountedPortrait = AdaptiveControllers.clipped,
                    combined = combinedDisplay,
                    onMountedStick =
                        if (AdaptiveControllers.clipped && supportsMountedStick(controllerId) &&
                            rememberPivotArcSettings().value.mountedStick
                        ) {
                            { point ->
                                // PadKit expresses upward motion as positive Y.
                                val axis = point?.let { Offset(it.x, -it.y) } ?: Offset.Zero
                                val id = ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK
                                onInput(listOf(InputEvent.ContinuousDirection(id, axis)))
                            }
                        } else {
                            null
                        },
                    mountedShell =
                        if (shell) {
                            { video, root ->
                                CartdeckConsoleShell(
                                    tokens = tokens, videoBounds = video, rootBounds = root,
                                    isLandscape = false, isDualScreen = combinedDisplay, patternId = resolved.patternId,
                                    stampId = resolved.stampId, finishId = resolved.finishId,
                                    decal = resolved.decal, lighting = resolved.lighting,
                                    highContrast = appearance.highContrast,
                                )
                            }
                        } else {
                            null
                        },
                )
            }
            return@BoxWithConstraints
        }
        val orientation =
            if (landscape) {
                TouchControllerSettingsManager.Orientation.LANDSCAPE
            } else {
                TouchControllerSettingsManager.Orientation.PORTRAIT
            }
        val density = LocalDensity.current
        val insets = WindowInsets.displayCutout
        val settings =
            remember(orientation, density, insets) {
                manager.observeSettings(controllerId, orientation, density, insets)
            }.collectAsState(TouchControllerSettingsManager.Settings()).value
        val root = remember { mutableStateOf<Rect?>(null) }
        val video = remember { mutableStateOf<Rect?>(null) }
        val measuredVitaVideo = remember(landscape) { mutableStateOf<Rect?>(null) }
        val bounds = remember(landscape) { mutableStateMapOf<String, Rect>() }
        val observe: (String, Rect) -> Unit =
            remember(bounds) {
                { name, rect -> if (bounds[name] != rect) bounds[name] = rect }
            }
        val assignmentMode = gripArcAssignmentMode(controllerId, wiiuPro = wiiuPro)
        var useStandardForSession by remember(game) { mutableStateOf(false) }
        val savedArc = game?.let { rememberGripArcProfile(it, assignmentMode).value }
        val hostSystem =
            pivotSystem ?: if (controllerId == TouchControllerID.XBOX360) SystemID.XBOX360 else SystemID.XBOX
        val vitaHost = hostSystem == SystemID.PLAYSTATION_VITA
        val legacyArc =
            savedArc.takeUnless { useStandardForSession }?.let { profile ->
                if (vitaHost) {
                    profile.copy(mode = VitaControllerGeometry.orientationMode(profile.mode, landscape))
                } else {
                    profile
                }
            }
        val cartridge = game?.cartridgeId
        val motionStore = remember(context) { MotionArcSettings(context) }
        var selection by remember(cartridge, nativeMotionArc) {
            mutableStateOf(motionStore.read(cartridge.takeIf { nativeMotionArc != null }))
        }
        DisposableEffect(cartridge, motionStore, nativeMotionArc) {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                    selection = motionStore.read(cartridge)
                }
            if (cartridge != null && nativeMotionArc != null) motionStore.listen(listener)
            onDispose { motionStore.unlisten(listener) }
        }
        val controllerType =
            ControllerType.resolve(
                legacyArc?.mode ?: ArcControlMode.STANDARD,
                selection,
                hostSystem,
                controllerId,
                nativeMotionArcHost.takeIf { nativeMotionArc != null && !useStandardForSession },
            )
        val capability = (controllerType as? ControllerType.MotionArc)?.capability
        val useMotionArc = capability != null && !physicalControllerConnected && !isTv
        val motionProfile = capability?.let(selection::profile)
        val arc = legacyArc.takeUnless { useMotionArc }
        DisposableEffect(controllerType, landscape, motionProfile) {
            onDispose { onControlModeReleased() }
        }
        val standalone = supportsStandaloneGripActions(hostSystem) && StandaloneGripArcLayout.supports(controllerId)
        val gripChassis = standalone && arc?.mode == ArcControlMode.STANDARD_GRIPARC && !physicalControllerConnected
        val hardwareBorder = border == DisplaySettingsStore.Border.STANDARD
        val wiiuStandard =
            hostSystem == SystemID.WII_U && standalone && !physicalControllerConnected && !isTv &&
                (arc == null || arc.mode == ArcControlMode.STANDARD)
        val vitaStandard =
            hostSystem == SystemID.PLAYSTATION_VITA && standalone && !physicalControllerConnected && !isTv &&
                (arc == null || arc.mode == ArcControlMode.STANDARD) && !useMotionArc
        val authoredStandard = wiiuStandard || vitaStandard
        val authoredDeck = gripChassis || authoredStandard
        val inventory =
            remember(controllerId, hostSystem, wiiuPro) {
                if (standalone) {
                    StandaloneGripArcLayout.inventoryFor(controllerId, hostSystem, wiiuPro)
                } else {
                    com.swordfish.touchinput.radial.settings.NativeControlInventory.forController(controllerId)
                }
            }
        val manifest =
            remember(game, standalone) {
                if (game != null && !standalone) runCatching { GripArcManifest.load(context) }.getOrNull() else null
            }
        var chassisWindowBottom by remember { mutableFloatStateOf(0f) }
        val windowView = LocalView.current
        val origin = root.value
        val safeDrawing = WindowInsets.safeDrawing
        val safeGestures = WindowInsets.safeGestures
        val pivotSettings = rememberPivotArcSettings().value
        val pivotProfile =
            if (arc?.mode == ArcControlMode.PIVOTARC && pivotGate != null && !physicalControllerConnected && !isTv) {
                PivotArcSoloProfiles.forNativeHost(hostSystem, controllerId)
            } else {
                null
            }
        val fitVita =
            vitaHost && (authoredDeck || useMotionArc || pivotProfile != null) &&
                !physicalControllerConnected && !isTv
        val preferredVita = measuredVitaVideo.value
        val vitaSafe =
            if (fitVita && origin != null) {
                val scale = density.density
                val direction = androidx.compose.ui.unit.LayoutDirection.Ltr
                PivotArcBounds(
                    maxOf(safeDrawing.getLeft(density, direction), safeGestures.getLeft(density, direction)) /
                        scale + 8f,
                    maxOf(safeDrawing.getTop(density), safeGestures.getTop(density)) / scale + 8f,
                    origin.width / scale -
                        maxOf(safeDrawing.getRight(density, direction), safeGestures.getRight(density, direction)) /
                        scale - 8f,
                    if (pivotProfile != null) {
                        pivotChassisBottom(
                            origin.height / scale -
                                maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) / scale - 8f,
                            chassisWindowBottom,
                            windowView.rootView.height,
                            maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)),
                            scale,
                        )
                    } else {
                        origin.height / scale -
                            maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) / scale - 8f
                    },
                )
            } else {
                null
            }
        val vitaViewport =
            if (fitVita && origin != null && preferredVita != null && vitaSafe != null && inventory != null) {
                val scale = density.density
                val preferred =
                    PivotArcBounds(
                        (preferredVita.left - origin.left) / scale,
                        (preferredVita.top - origin.top) / scale,
                        (preferredVita.right - origin.left) / scale,
                        (preferredVita.bottom - origin.top) / scale,
                    )
                val fitted =
                    remember(
                        inventory,
                        vitaSafe,
                        preferred,
                        landscape,
                        motionProfile,
                        pivotProfile,
                        pivotSettings,
                        gripChassis,
                        directionSize,
                    ) {
                        VitaControllerGeometry.fit(
                            inventory,
                            vitaSafe,
                            preferred,
                            landscape,
                            motionProfile,
                            pivotProfile,
                            pivotSettings,
                            directionSize,
                            gripChassis,
                        )
                    }
                fitted?.let {
                    Rect(
                        origin.left + it.left * scale,
                        origin.top + it.top * scale,
                        origin.left + it.right * scale,
                        origin.top + it.bottom * scale,
                    )
                }
            } else {
                null
            }
        val viewport = if (fitVita) vitaViewport ?: preferredVita else video.value
        androidx.compose.runtime.LaunchedEffect(fitVita, vitaViewport, preferredVita, gripChassis) {
            if (fitVita) {
                val fitted = vitaViewport
                if (fitted == null) {
                    onViewportUnavailable()
                } else {
                    NativeViewportPolicy.inwardPixels(
                        fitted.left,
                        fitted.top,
                        fitted.right,
                        fitted.bottom,
                    )?.let { pixels ->
                        val bounds = AndroidRect(pixels.left, pixels.top, pixels.right, pixels.bottom)
                        onVitaViewport?.invoke(bounds, gripChassis) ?: onViewport(bounds)
                    } ?: onViewportUnavailable()
                }
            }
        }
        val motionFit =
            if (useMotionArc && origin != null && viewport != null && motionProfile != null &&
                (!fitVita || vitaViewport != null)
            ) {
                val scale = density.density
                val direction = androidx.compose.ui.unit.LayoutDirection.Ltr
                val safe =
                    PivotArcBounds(
                        maxOf(safeDrawing.getLeft(density, direction), safeGestures.getLeft(density, direction)) /
                            scale + 8f,
                        maxOf(safeDrawing.getTop(density), safeGestures.getTop(density)) / scale + 8f,
                        origin.width / scale -
                            maxOf(safeDrawing.getRight(density, direction), safeGestures.getRight(density, direction)) /
                            scale - 8f,
                        origin.height / scale -
                            maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) / scale - 8f,
                    )
                val aperture =
                    PivotArcBounds(
                        (viewport.left - origin.left) / scale,
                        (viewport.top - origin.top) / scale,
                        (viewport.right - origin.left) / scale,
                        (viewport.bottom - origin.top) / scale,
                    )
                val definition = MotionArcDualEntryLayout.native(landscape, motionProfile.stick, hostSystem, wiiuPro)
                MotionArcDualEntryLayout.fit(safe, aperture, landscape, definition)
            } else {
                null
            }
        DisposableEffect(nativeMotionArc, motionFit, motionProfile, capability) {
            if (motionFit != null && motionProfile != null && capability != null) {
                val action = motionProfile.action(capability)
                nativeMotionArc?.configure(
                    MotionArcNativeSession.Route(motionProfile, action.keyCode, action.analogTrigger),
                )
            }
            onDispose { nativeMotionArc?.configure(null) }
        }
        val placement =
            if (motionFit == null && (arc?.mode == ArcControlMode.STANDARD_GRIPARC || authoredStandard) &&
                inventory != null && viewport != null && origin != null && !physicalControllerConnected && !isTv &&
                (!fitVita || vitaViewport != null)
            ) {
                val scale = density.density
                val direction = androidx.compose.ui.unit.LayoutDirection.Ltr
                val safe =
                    PivotArcBounds(
                        maxOf(safeDrawing.getLeft(density, direction), safeGestures.getLeft(density, direction)) /
                            scale + 8f,
                        maxOf(safeDrawing.getTop(density), safeGestures.getTop(density)) / scale + 8f,
                        origin.width / scale -
                            maxOf(safeDrawing.getRight(density, direction), safeGestures.getRight(density, direction)) /
                            scale - 8f,
                        origin.height / scale -
                            maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) / scale - 8f,
                    )
                val videoBounds =
                    PivotArcBounds(
                        (viewport.left - origin.left) / scale,
                        (viewport.top - origin.top) / scale,
                        (viewport.right - origin.left) / scale,
                        (viewport.bottom - origin.top) / scale,
                    )
                if (standalone) {
                    remember(inventory, safe, videoBounds, landscape, directionSize) {
                        StandaloneGripArcLayout.resolveStandalone(
                            inventory,
                            safe,
                            videoBounds,
                            landscape,
                            directionSize = directionSize,
                        )
                    }
                } else {
                    manifest?.let {
                        val legacySafe =
                            PivotArcBounds(
                                insets.getLeft(density, direction) / scale,
                                insets.getTop(density) / scale,
                                (constraints.maxWidth - insets.getRight(density, direction)) / scale,
                                (constraints.maxHeight - insets.getBottom(density)) / scale,
                            )
                        GripArcCombinedLayout.resolveDockFirst(
                            it,
                            inventory,
                            legacySafe,
                            videoBounds,
                            checkNotNull(arc).side,
                            checkNotNull(arc).dx,
                            checkNotNull(arc).dy,
                        )?.takeIf { fitted -> fitted.complete }?.let { fitted ->
                            remember(fitted, legacySafe, videoBounds, directionSize) {
                                DirectionalReflow.grip(fitted, legacySafe, videoBounds, directionSize)
                            }
                        }
                    }
                }
            } else {
                null
            }
        val gripEnabled = gripChassis && placement != null
        DisposableEffect(pivotGate, gripEnabled, arc, inventory, landscape) {
            pivotGate?.setGripEnabled(gripEnabled)
            onDispose { pivotGate?.setGripEnabled(false) }
        }
        val latchedSlots = pivotGate?.gripLatches?.collectAsState()?.value.orEmpty()
        val pivotPlacement =
            if (pivotProfile != null && viewport != null && origin != null && (!fitVita || vitaViewport != null)) {
                val scale = density.density
                val direction = androidx.compose.ui.unit.LayoutDirection.Ltr
                val safe =
                    PivotArcBounds(
                        maxOf(safeDrawing.getLeft(density, direction), safeGestures.getLeft(density, direction)) /
                            scale + 8f,
                        maxOf(safeDrawing.getTop(density), safeGestures.getTop(density)) / scale + 8f,
                        origin.width / scale -
                            maxOf(safeDrawing.getRight(density, direction), safeGestures.getRight(density, direction)) /
                            scale - 8f,
                        pivotChassisBottom(
                            origin.height / scale -
                                maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) / scale - 8f,
                            chassisWindowBottom,
                            windowView.rootView.height,
                            maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)),
                            scale,
                        ),
                    )
                val videoBounds =
                    PivotArcBounds(
                        (viewport.left - origin.left) / scale,
                        (viewport.top - origin.top) / scale,
                        (viewport.right - origin.left) / scale,
                        (viewport.bottom - origin.top) / scale,
                    )
                (
                    PivotArcSoloSolver.resolve(
                        pivotProfile,
                        safe,
                        videoBounds,
                        pivotSettings.hand == PivotArcHand.LEFT,
                        pivotSettings.offsetXdp,
                        pivotSettings.offsetYdp,
                        landscape,
                    ) as? PivotArcResolution.Fits
                )?.placement?.let {
                    remember(it, pivotProfile, safe, videoBounds, directionSize) {
                        DirectionalReflow.pivot(it, pivotProfile, safe, videoBounds, null, directionSize)
                    }
                }
            } else {
                null
            }
        val activePivot = pivotPlacement != null
        val holdKeys = pivotProfile?.holdKeys.orEmpty()
        DisposableEffect(pivotGate, activePivot, holdKeys) {
            pivotGate?.setEnabled(activePivot, holdKeys)
            onDispose { pivotGate?.setEnabled(false) }
        }
        val pivotHeld = pivotGate?.holds?.collectAsState()?.value.orEmpty()
        val measuredBounds =
            if (pivotPlacement != null && origin != null) {
                pivotPlacement.controls.map { (key, rect) ->
                    val scale = density.density
                    pivotArcHardwareSeatKey(key) to
                        Rect(
                            origin.left + rect.left * scale,
                            origin.top + rect.top * scale,
                            origin.left + rect.right * scale,
                            origin.top + rect.bottom * scale,
                        )
                }.toMap()
            } else if (authoredStandard && placement != null && origin != null) {
                val scale = density.density
                placement.controls.mapValues { (_, rect) ->
                    Rect(
                        origin.left + rect.left * scale,
                        origin.top + rect.top * scale,
                        origin.left + rect.right * scale,
                        origin.top + rect.bottom * scale,
                    )
                }
            } else {
                bounds
            }
        val arcRects =
            if (origin != null && placement != null) {
                val scale = density.density
                (placement.controls.values + placement.dock.targets.values).map {
                    Rect(
                        origin.left + it.left * scale,
                        origin.top + it.top * scale,
                        origin.left + it.right * scale,
                        origin.top + it.bottom * scale,
                    )
                }
            } else {
                emptyList()
            }
        ReportCartlinkFrame(
            viewport,
            if (physicalControllerConnected || isTv) emptyList() else measuredBounds.values + arcRects,
        )
        val unavailable =
            (fitVita && origin != null && preferredVita != null && vitaViewport == null) ||
                (useMotionArc && motionFit == null && origin != null && viewport != null) ||
                (vitaStandard && placement == null && origin != null && viewport != null) ||
                arc != null && arc.mode != ArcControlMode.STANDARD &&
                (arc.mode != ArcControlMode.STANDARD_GRIPARC || placement == null) &&
                (arc.mode != ArcControlMode.PIVOTARC || pivotPlacement == null) && viewport != null &&
                !physicalControllerConnected && !isTv
        var settledFailure by remember(origin, viewport, unavailable) { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(origin, viewport, unavailable) {
            if (unavailable) {
                kotlinx.coroutines.delay(250)
                settledFailure = true
            }
        }
        if (settledFailure && !useStandardForSession) {
            com.swordfish.lemuroid.app.shared.input.AlertDialog(
                onDismissRequest = {
                    if (vitaHost) {
                        settledFailure = false
                    } else {
                        useStandardForSession = true
                        onLayoutFallback?.invoke()
                    }
                },
                title = { androidx.compose.material3.Text("CARTDECK controller layout") },
                text = {
                    val recoveryMessage =
                        if (onLayoutFallback != null) {
                            "Use native recovery controls for this session; your cartridge setting will be retained."
                        } else {
                            "CARTDECK will use Standard controls for this session and keep your cartridge setting."
                        }
                    androidx.compose.material3.Text(
                        "There is not enough room for the selected controller layout on this screen. " +
                            recoveryMessage,
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        useStandardForSession = true
                        onLayoutFallback?.invoke()
                    }) {
                        androidx.compose.material3.Text(if (vitaHost) "Use native recovery controls" else "Continue")
                    }
                },
                dismissButton = {
                    if (vitaHost) {
                        androidx.compose.material3.TextButton(onClick = { settledFailure = false }) {
                            androidx.compose.material3.Text("Keep CARTDECK controls")
                        }
                    }
                },
            )
        }
        PadKit(
            Modifier.fillMaxSize().onGloballyPositioned {
                root.value = it.boundsInRoot()
                chassisWindowBottom = it.positionInWindow().y + it.size.height
            },
            onInputEvents = onInput,
        ) {
            if (border != DisplaySettingsStore.Border.OFF) {
                CartdeckConsoleShell(
                    tokens = tokens,
                    videoBounds = viewport,
                    rootBounds = root.value,
                    isLandscape = landscape,
                    controlBounds = measuredBounds.values.toList(),
                    patternId = resolved.patternId,
                    stampId = resolved.stampId,
                    finishId =
                        if (vitaHost) {
                            resolved.finishId
                        } else {
                            com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign.FINISH_NONE
                        },
                    decal = resolved.decal,
                    // Native hosts currently provide baseline lighting, not core-feedback events.
                    lighting = resolved.lighting,
                    highContrast = appearance.highContrast,
                    minimal = !hardwareBorder,
                    mountedPivotDeck = activePivot,
                )
            }
            if (border != DisplaySettingsStore.Border.OFF) {
                SmartVisualSurround(display.effective.surroundArt, viewport, root.value)
            }
            if (standalone && hardwareBorder && placement != null) {
                StandaloneGripArcHardware(placement, tokens, landscape, showGrip = gripChassis)
            }
            if (motionFit == null && (!standalone || placement == null) && (hardwareBorder || activePivot)) {
                CartdeckHardwareSeats(
                    rootBounds = root.value,
                    videoBounds = viewport,
                    inputBounds = measuredBounds,
                    tokens = tokens,
                    edition = edition,
                    isDualScreen = false,
                    customColours = resolved.customColours,
                    pivotArc = activePivot,
                    contouredPivot = activePivot,
                    pivotUtilities = pivotProfile?.hardwareUtilities ?: PivotArcModuleGeometry.legacyUtilityKeys,
                    lighting = resolved.lighting,
                    highContrast = appearance.highContrast,
                )
            }
            CompositionLocalProvider(
                LocalLemuroidPadTheme provides theme,
                LocalCartdeckControlBounds provides observe,
            ) {
                val roomyLandscape =
                    this@BoxWithConstraints.maxWidth >= 680.dp && this@BoxWithConstraints.maxHeight >= 320.dp
                val gripArcLandscape =
                    landscape && !physicalControllerConnected && !isTv &&
                        (
                            authoredStandard || (
                                (hardwareBorder || hostSystem == SystemID.WII_U) &&
                                    arc?.mode == ArcControlMode.STANDARD_GRIPARC &&
                                    (standalone || roomyLandscape)
                            )
                        )
                val dedicatedHardwareLayout =
                    landscape &&
                        (arc == null || arc.mode == ArcControlMode.STANDARD || gripArcLandscape)
                ConstraintLayout(
                    modifier =
                        if (landscape) {
                            Modifier.fillMaxSize().windowInsetsPadding(
                                safeDrawing,
                            )
                        } else {
                            Modifier.fillMaxSize()
                        },
                    constraintSet =
                        GameScreenLayout.buildConstraintSet(
                            landscape,
                            !dedicatedHardwareLayout,
                            CartdeckViewportPolicy.PortraitMode.STANDARD,
                            hardwareLandscape = dedicatedHardwareLayout,
                            gameFirst = !hardwareBorder,
                            gripArcLandscape = gripArcLandscape || (landscape && useMotionArc),
                            motionArcLandscape = landscape && useMotionArc,
                            nativeMotionArc = useMotionArc,
                            standaloneGripRailInset =
                                if (landscape && useMotionArc) {
                                    val bottom = maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density))
                                    (bottom / density.density + 66f).dp
                                } else if (standalone && gripArcLandscape) {
                                    (
                                        maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density)) /
                                            density.density + 60f
                                    ).dp
                                } else {
                                    0.dp
                                },
                            independentPortraitAperture = pivotProfile != null || authoredDeck || useMotionArc,
                            standalonePortraitBottomReserve =
                                if (useMotionArc && !landscape) {
                                    val bottom = maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density))
                                    (bottom / density.density + 342f).dp
                                } else if (authoredDeck && StandaloneGripArcLayout.densePortrait(controllerId)) {
                                    val bottom = maxOf(safeDrawing.getBottom(density), safeGestures.getBottom(density))
                                    (bottom / density.density + 452f).dp
                                } else {
                                    0.dp
                                },
                            availableWidth = this@BoxWithConstraints.maxWidth,
                            availableHeight = this@BoxWithConstraints.maxHeight,
                            portraitApertureRatio =
                                if (presentationAspect >= 1.6f) "16:9" else CartdeckViewportPolicy.STANDARD_RATIO,
                        ),
                ) {
                    Box(
                        Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW).onGloballyPositioned {
                            val measured = it.boundsInRoot()
                            val fit =
                                NativeViewportPolicy.fit(
                                    measured.width,
                                    measured.height,
                                    presentationAspect,
                                    edgeGuardPx = 1f,
                                )
                            if (fit.width > 0f && fit.height > 0f) {
                                val fitted =
                                    Rect(
                                        measured.left + fit.left,
                                        measured.top + fit.top,
                                        measured.left + fit.right,
                                        measured.top + fit.bottom,
                                    )
                                if (fitVita) {
                                    if (measuredVitaVideo.value != fitted) measuredVitaVideo.value = fitted
                                } else {
                                    if (video.value != fitted) video.value = fitted
                                    NativeViewportPolicy.inwardPixels(
                                        fitted.left,
                                        fitted.top,
                                        fitted.right,
                                        fitted.bottom,
                                    )?.let { pixels ->
                                        onViewport(
                                            AndroidRect(pixels.left, pixels.top, pixels.right, pixels.bottom),
                                        )
                                    }
                                }
                            }
                        },
                    )
                    if (motionFit == null && placement == null && pivotPlacement == null &&
                        !physicalControllerConnected && !isTv && onLayoutFallback == null
                    ) {
                        val config = TouchControllerID.getConfig(controllerId)
                        val effectiveSettings =
                            if (dedicatedHardwareLayout) {
                                GameScreenLayout.fitLandscapeHardwareSettings(
                                    settings,
                                    this@BoxWithConstraints.maxHeight,
                                )
                            } else {
                                settings
                            }
                        config.leftComposable(
                            this@PadKit,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD),
                            effectiveSettings,
                        )
                        config.rightComposable(
                            this@PadKit,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD),
                            effectiveSettings,
                        )
                    }
                }
                val controlLayer: @Composable () -> Unit = {
                    if (motionFit != null) {
                        MotionArcNativeControls(motionFit, hardwareBorder, tokens, hostSystem, wiiuPro)
                    }
                    if (pivotPlacement != null && pivotProfile != null) {
                        PivotArcControlGroup(
                            placement = pivotPlacement,
                            system = hostSystem,
                            heldKeys = pivotHeld,
                            accent = tokens.accent,
                            onToggleHold = onTogglePivotHold,
                            touchController = controllerId,
                            soloProfile = pivotProfile,
                        )
                    }
                    if (placement != null && !physicalControllerConnected && !isTv) {
                        GripArcCombinedControls(placement, standalone = standalone)
                    }
                    if (placement != null && arc?.mode == ArcControlMode.STANDARD_GRIPARC &&
                        !physicalControllerConnected && !isTv
                    ) {
                        GripArcAccessory(
                            placement.dock,
                            arc,
                            tokens,
                            false,
                            false,
                            onPressed = { slot, pressed, keys ->
                                if (!standalone) {
                                    onGripPressed(slot, pressed, keys)
                                } else if (gripEnabled && canUseGrip()) {
                                    val action = StandaloneGripArcLayout.guestAction(arc, slot, placement.native)
                                    when (action) {
                                        GripArcAction.OpenMenu -> if (pressed) onGripMenu()
                                        null -> Unit
                                        else -> pivotGate?.applyGripAction(slot, pressed, action, scope)
                                    }
                                }
                            },
                            inputLabels =
                                if (standalone) {
                                    StandaloneGripArcLayout.actionLabels(placement.native)
                                } else {
                                    GripArcInputCatalog.forSystem(hostSystem).associate { it.code to it.label }
                                },
                            typedActions = standalone,
                            latchedSlots = latchedSlots,
                            drawHousing = hardwareBorder && !standalone,
                            lighting = resolved.lighting,
                            highContrast = appearance.highContrast,
                        )
                    }
                }
                if (vitaHost) {
                    Box(Modifier.fillMaxSize().alpha(controlOpacity.coerceIn(.4f, 1f))) { controlLayer() }
                } else {
                    controlLayer()
                }
            }
        }
        if (motionFit != null && motionProfile != null && capability != null) {
            CompositionLocalProvider(LocalLemuroidPadTheme provides theme) {
                if (directionSystem == SystemID.PLAYSTATION_VITA) {
                    Box(Modifier.fillMaxSize().alpha(controlOpacity.coerceIn(.4f, 1f))) {
                        MotionArcNativeEntries(motionFit, motionProfile, nativeMotionArc, capability)
                    }
                } else {
                    MotionArcNativeEntries(motionFit, motionProfile, nativeMotionArc, capability)
                }
            }
        }
    }
}
