package com.swordfish.lemuroid.app.mobile.feature.game

import android.graphics.RectF
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.rememberDisplaySettings
import com.swordfish.lemuroid.app.mobile.feature.main.ReportCartlinkFrame
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckLighting
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.app.shared.game.ControllerType
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.DualGlass
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.swordfish.lemuroid.app.shared.game.viewmodel.MotionArcNativeSession
import com.swordfish.lemuroid.app.shared.game.viewmodel.WiiMotionInputPolicy
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.controller.R
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalCartdeckControlBounds
import com.swordfish.touchinput.radial.LocalCartdeckNativeInputs
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.layouts.LocalWiiNunchukPointerStick
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import com.swordfish.touchinput.radial.ui.LemuroidButtonPressFeedback
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputstate.InputState

@Composable
fun MobileGameScreen(viewModel: BaseGameScreenViewModel) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val mounted = AdaptiveControllers.maximised
        val isLandscape = !AdaptiveControllers.clipped && constraints.maxWidth > constraints.maxHeight
        val display = rememberDisplaySettings(viewModel.cartridgeId)
        val appContext = LocalContext.current
        val directionSize by rememberGripArcDirectionSize(viewModel.systemId)
        val resolved = rememberGameplayAppearance()
        val appearance = resolved.source
        val edition = resolved.edition
        val shellTokens = resolved.tokens
        val controllerTheme = remember(resolved.controllerPalette) { LemuroidPadTheme(resolved.controllerPalette) }

        LaunchedEffect(isLandscape) {
            val orientation =
                if (isLandscape) {
                    TouchControllerSettingsManager.Orientation.LANDSCAPE
                } else {
                    TouchControllerSettingsManager.Orientation.PORTRAIT
                }
            viewModel.onScreenOrientationChanged(orientation)
        }

        val isLoading = viewModel.loadingState.collectAsState(true).value
        val heldPivotKeys = viewModel.pivotArcHolds().collectAsState(emptySet())
        val arcProfile = viewModel.gripArcProfile().collectAsState().value
        val sessionChoice =
            remember(viewModel, arcProfile.mode, arcProfile.side) {
                mutableStateOf(ArcControlSessionChoice())
            }
        val controllerConfigState = viewModel.getTouchControllerConfig().collectAsState(null)
        val motionSelection = viewModel.motionArcSelection().collectAsState().value
        val controllerType =
            ControllerType.resolve(
                sessionChoice.value.modeFor(arcProfile.mode),
                motionSelection,
                viewModel.systemId,
                controllerConfigState.value?.touchControllerID,
                viewModel.motionArcHost,
            )
        val capability = (controllerType as? ControllerType.MotionArc)?.capability
        val motionArc = capability != null
        val nativeCapability = capability?.takeIf { it.profileKey != null }
        val nativeProfile = nativeCapability?.let(motionSelection::profile)
        val nativeMotionArc = nativeCapability != null
        val wiiMotionArc = motionArc && !nativeMotionArc
        val effectiveArcMode =
            when (controllerType) {
                is ControllerType.Legacy -> controllerType.mode
                is ControllerType.MotionArc -> ArcControlMode.STANDARD
            }
        val effectiveArcSide = sessionChoice.value.sideFor(arcProfile.side)
        val touchControlsVisible = viewModel.isTouchControllerVisible().collectAsState(true).value && !mounted
        val borderMode = display.effective.touchBorder(isLandscape, touchControlsVisible)
        val hardwareBorder = borderMode == DisplaySettingsStore.Border.STANDARD
        val showBorder = borderMode != DisplaySettingsStore.Border.OFF
        // The existing enabled-gamepad flow already hides the main touch pad
        // on every device. Fullscreen landscape must also hide GripArc and
        // decorative physical-shell artwork while keeping game input alive.
        // Any enabled-controller disconnect automatically restores touch.
        val fullscreenWithGamepad = mounted || isLandscape && !touchControlsVisible

        // The core-feedback session is RESUMED-only and is disabled while
        // loading or when the fullscreen controller layout hides the shell.
        val lifecycleOwner = LocalLifecycleOwner.current
        val isResumed =
            remember(lifecycleOwner) {
                mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            }
        DisposableEffect(lifecycleOwner) {
            val observer =
                LifecycleEventObserver { _, _ ->
                    isResumed.value = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val lightSessionAllowed =
            !appearance.highContrast && !appearance.reducedMotion &&
                !isLoading && !fullscreenWithGamepad && isResumed.value
        val useCoreFeedback =
            lightSessionAllowed && appearance.lighting.mode == CartdeckLighting.MODE_FEEDBACK
        val useControllerActivity =
            lightSessionAllowed && appearance.lighting.mode == CartdeckLighting.MODE_CONTROLLER
        DisposableEffect(viewModel, useCoreFeedback, useControllerActivity) {
            viewModel.setReactiveLightingSources(
                coreFeedback = useCoreFeedback,
                controllerActivity = useControllerActivity,
            )
            onDispose {
                viewModel.setReactiveLightingSources(coreFeedback = false, controllerActivity = false)
            }
        }
        val reactiveLightStrength =
            if (useCoreFeedback || useControllerActivity) {
                val targetStrength =
                    if (useCoreFeedback) {
                        viewModel.reactiveLightingStrength().collectAsState().value
                    } else {
                        viewModel.controllerActivityStrength().collectAsState().value
                    }
                animateFloatAsState(
                    targetValue = targetStrength,
                    animationSpec = tween(durationMillis = 180),
                    label = "CARTDECK input and core feedback",
                ).value
            } else {
                0f
            }
        val touchControllerSettingsState =
            viewModel
                .getTouchControlsSettings(LocalDensity.current, WindowInsets.displayCutout)
                .collectAsState(null)

        val touchControllerSettings = touchControllerSettingsState.value
        val currentControllerConfig = controllerConfigState.value
        val portraitMode = CartdeckViewportPolicy.portraitMode(viewModel.systemId)
        val portraitApertureRatio =
            CartdeckViewportPolicy.portraitApertureRatio(
                viewModel.systemId,
                maxHeight.value,
                compactSoloPivot = effectiveArcMode == ArcControlMode.PIVOTARC && maxWidth < 380.dp,
            )

        val tiltConfiguration = viewModel.getTiltConfiguration().collectAsState(TiltConfiguration.Disabled)
        val tiltSimulatedStates = viewModel.getSimulatedTiltEvents().collectAsState(InputState())
        val tiltSimulatedControls = remember { derivedStateOf { tiltConfiguration.value.controlIds() } }

        val pivotSettings = rememberPivotArcSettings().value
        val assignmentMode =
            gripArcAssignmentMode(currentControllerConfig?.touchControllerID, pivotSettings.pspAnalogPrimary)
        LaunchedEffect(viewModel, assignmentMode) {
            viewModel.setGripArcAssignmentMode(assignmentMode)
        }
        val gripManifest =
            remember(appContext) {
                runCatching { GripArcManifest.load(appContext) }.getOrNull()
            }
        val basePivotGeometry =
            remember(appContext) { runCatching { PivotArcLayoutProfile.load(appContext) }.getOrNull() }
        val pivotBaseline =
            remember(basePivotGeometry, viewModel.systemId, pivotSettings.pspAnalogPrimary) {
                basePivotGeometry?.let {
                    PivotArcLayoutProfile.forSystem(
                        it,
                        viewModel.systemId,
                        pivotSettings.pspAnalogPrimary,
                    )
                }
            }
        val touchGamePads = currentControllerConfig?.getTouchControllerConfig()
        val nativeInventory = touchGamePads?.nativeInventory
        val leftGamePad = touchGamePads?.leftComposable
        val rightGamePad = touchGamePads?.rightComposable

        val hapticFeedbackMode =
            viewModel
                .getTouchHapticFeedbackMode()
                .collectAsState(HapticFeedbackMode.NONE)

        val padHapticFeedback =
            when (hapticFeedbackMode.value) {
                HapticFeedbackMode.NONE -> HapticFeedbackType.NONE
                HapticFeedbackMode.PRESS -> HapticFeedbackType.PRESS
                HapticFeedbackMode.PRESS_RELEASE -> HapticFeedbackType.PRESS_RELEASE
            }

        val nativeEntryFit = remember { mutableStateOf<LockedControllerGeometry.Fit?>(null) }
        PadKit(
            modifier = Modifier.fillMaxSize(),
            onInputEvents = { viewModel.handleVirtualInputEvent(it) },
            hapticFeedbackType = padHapticFeedback,
            simulatedState = tiltSimulatedStates,
            simulatedControlIds = tiltSimulatedControls,
        ) {
            val localContext = LocalContext.current
            val lifecycle = LocalLifecycleOwner.current

            val fullScreenPosition = remember { mutableStateOf<Rect?>(null) }
            var chassisWindowBottom by remember { mutableFloatStateOf(0f) }
            val windowView = LocalView.current
            val viewportPosition = remember { mutableStateOf<Rect?>(null) }
            // Read-only PadKit group measurements; nothing changes their size or input.
            val leftPadBounds = remember { mutableStateOf<Rect?>(null) }
            val rightPadBounds = remember { mutableStateOf<Rect?>(null) }
            val individualInputs =
                remember(
                    viewModel.systemId,
                    isLandscape,
                    pivotSettings.mode,
                    pivotSettings.hand,
                    effectiveArcMode,
                    effectiveArcSide,
                    currentControllerConfig?.touchControllerID,
                    touchControllerSettings,
                    constraints.maxWidth,
                    constraints.maxHeight,
                    LocalDensity.current.density,
                ) {
                    mutableStateMapOf<String, Rect>()
                }
            val nativeInputInventory =
                remember(
                    viewModel.systemId,
                    currentControllerConfig?.touchControllerID,
                    effectiveArcMode,
                    effectiveArcSide,
                    touchControllerSettings,
                    constraints.maxWidth,
                    constraints.maxHeight,
                    LocalDensity.current.density,
                ) { mutableStateMapOf<String, Set<String>>() }
            // Retain a complete native measurement contract independently of replacement controls.
            // Only geometry/profile changes invalidate it; input and appearance recompositions do not.
            val measuredNativeSnapshot =
                remember(individualInputs, nativeInputInventory) {
                    mutableStateOf<Pair<Map<String, Rect>, Set<String>>?>(null)
                }
            val observeNativeInputs: (String, Set<String>) -> Unit =
                remember(nativeInputInventory) {
                    { owner, ids -> if (nativeInputInventory[owner] != ids) nativeInputInventory[owner] = ids }
                }
            val observeBounds: (String, Rect) -> Unit =
                remember(individualInputs) {
                    { key: String, bounds: Rect ->
                        if (individualInputs[key] != bounds) individualInputs[key] = bounds
                    }
                }

            AndroidView(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned {
                            fullScreenPosition.value = it.boundsInRoot()
                            chassisWindowBottom = it.positionInWindow().y + it.size.height
                        },
                factory = {
                    viewModel.createRetroView(localContext, lifecycle)
                },
            )

            val fullPos = fullScreenPosition.value
            val viewPos = viewportPosition.value
            val currentDensity = LocalDensity.current
            val layoutDirection = LocalLayoutDirection.current
            val requireMeasuredStandard =
                touchControllerSettings != null &&
                    touchControllerSettings !=
                    TouchControllerSettingsManager.defaultSettings(currentDensity, WindowInsets.displayCutout)
            val insetSafe = WindowInsets.safeDrawing
            val gestureSafe = WindowInsets.safeGestures
            // Per-cartridge mode overrides the legacy global PivotArc choice.
            val selectedPivot = effectiveArcMode.hasPivot
            val wiiPointerMode = viewModel.retroGameView.activeWiiPointerMode.collectAsState().value
            val wiiPointerStick = WiiMotionInputPolicy.usesStick(wiiPointerMode)
            val nunchuk = currentControllerConfig?.touchControllerID == TouchControllerID.WII_NUNCHUK
            val wiiPointerActive =
                nunchuk && WiiMotionInputPolicy.supportsAimFire(wiiPointerMode) && !isLoading && isResumed.value
            val wiiFireAvailable = wiiPointerActive && touchControlsVisible
            val wiiFireArmed = viewModel.wiiFireArmed().collectAsState().value
            val wiiFireTarget = viewModel.wiiFireTarget().collectAsState().value
            DisposableEffect(
                viewModel,
                wiiPointerActive,
                wiiPointerMode,
                motionArc,
                motionSelection.primary,
                motionSelection.sensitivity,
                effectiveArcMode,
                effectiveArcSide,
                isLandscape,
                viewPos.takeIf { nunchuk },
            ) {
                viewModel.configureWiiPointer(wiiPointerActive, wiiPointerMode, wiiMotionArc)
                onDispose { viewModel.configureWiiPointer(false, wiiPointerMode) }
            }
            val standardWiiProfile =
                if (currentControllerConfig?.touchControllerID == TouchControllerID.WII_NUNCHUK &&
                    !effectiveArcMode.hasGrip && !isLandscape
                ) {
                    remember(wiiPointerStick) { PivotArcSoloProfiles.wiiNunchuk(wiiPointerStick, fixedHolds = false) }
                } else {
                    null
                }
            val scale = currentDensity.density
            val safeBounds =
                fullPos?.let {
                    PivotArcBounds(
                        maxOf(
                            insetSafe.getLeft(currentDensity, layoutDirection),
                            gestureSafe.getLeft(currentDensity, layoutDirection),
                        ) / scale + 8f,
                        maxOf(
                            insetSafe.getTop(currentDensity),
                            gestureSafe.getTop(currentDensity),
                        ) / scale + 8f,
                        it.width / scale -
                            maxOf(
                                insetSafe.getRight(currentDensity, layoutDirection),
                                gestureSafe.getRight(currentDensity, layoutDirection),
                            ) / scale - 8f,
                        it.height / scale -
                            maxOf(
                                insetSafe.getBottom(currentDensity),
                                gestureSafe.getBottom(currentDensity),
                            ) / scale - 8f,
                    )
                }
            val viewportBounds =
                if (fullPos != null && viewPos != null) {
                    PivotArcBounds(
                        (viewPos.left - fullPos.left) / scale,
                        (viewPos.top - fullPos.top) / scale,
                        (viewPos.right - fullPos.left) / scale,
                        (viewPos.bottom - fullPos.top) / scale,
                    )
                } else {
                    null
                }
            val soloSafe =
                safeBounds?.let {
                    val windowBottom = windowView.rootView.height
                    val reserved = maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                    it.copy(bottom = pivotChassisBottom(it.bottom, chassisWindowBottom, windowBottom, reserved, scale))
                }
            val motionFit =
                if (motionArc && safeBounds != null && viewportBounds != null) {
                    if (nativeProfile != null) {
                        val definition =
                            MotionArcDualEntryLayout.native(isLandscape, nativeProfile.stick, viewModel.systemId)
                        MotionArcDualEntryLayout.fit(safeBounds, viewportBounds, isLandscape, definition)
                    } else {
                        MotionArcDualEntryLayout.fit(safeBounds, viewportBounds, isLandscape)
                    }
                } else {
                    null
                }
            val motionEntryActive =
                wiiMotionArc && motionFit != null && wiiPointerActive &&
                    wiiPointerMode == "0" && touchControlsVisible
            DisposableEffect(
                viewModel,
                motionEntryActive,
                motionSelection.primary,
                motionSelection.sensitivity,
                motionSelection.invertX,
                motionSelection.invertY,
                motionFit,
            ) {
                viewModel.configureMotionArcEntry(motionEntryActive)
                onDispose { viewModel.configureMotionArcEntry(false) }
            }
            val nativeFit =
                motionFit.takeIf {
                    nativeMotionArc && !isLoading && isResumed.value &&
                        touchControlsVisible && touchControllerSettings != null
                }
            DisposableEffect(viewModel, nativeFit, nativeProfile, nativeCapability) {
                val session = viewModel.nativeMotionArc
                if (nativeFit != null && nativeProfile != null && nativeCapability != null) {
                    val action = nativeProfile.action(nativeCapability).keyCode
                    session.configure(MotionArcNativeSession.Route(nativeProfile, action))
                }
                nativeEntryFit.value = nativeFit
                onDispose {
                    session.configure(null)
                    nativeEntryFit.value = null
                }
            }
            val motionProfile =
                remember {
                    val native = PivotArcSoloProfiles.wiiNunchuk(true, fixedHolds = false)
                    PivotArcSoloProfile(native.seats.filterNot { it.id == "AnalogR" })
                }
            val motionNativePlacement =
                motionFit?.takeIf { wiiMotionArc }?.let { fit ->
                    val nativeIds = motionProfile.seats.map { it.id }.toSet()
                    PivotArcPlacement(
                        fit.bounds.filterKeys { it in nativeIds },
                        fit.visuals.filterKeys { it in nativeIds },
                        0f,
                        0f,
                        fit.scale,
                    )
                }
            val standardWiiPlacement =
                if (motionFit == null && standardWiiProfile != null && safeBounds != null && viewportBounds != null) {
                    remember(standardWiiProfile, safeBounds, viewportBounds, directionSize) {
                        PivotArcSoloProfiles.standardWiiNunchuk(standardWiiProfile, safeBounds, viewportBounds)?.let {
                            DirectionalReflow.pivot(
                                it,
                                standardWiiProfile,
                                safeBounds,
                                viewportBounds,
                                null,
                                directionSize,
                            )
                        }
                    }
                } else {
                    null
                }
            val soloProfile =
                if (!effectiveArcMode.hasGrip) {
                    PivotArcSoloProfiles.forMode(
                        viewModel.systemId,
                        currentControllerConfig?.touchControllerID,
                        pivotSettings.pspAnalogPrimary,
                        wiiPointerStick,
                    )
                } else {
                    null
                }
            val dual = portraitMode == CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN
            val dualTouch = dual && isLandscape && touchControlsVisible
            val pivotLeft = (pivotSettings.hand == PivotArcHand.LEFT).takeIf { selectedPivot && soloProfile != null }
            val dualPanel =
                remember(safeBounds, soloSafe, dualTouch, pivotLeft, soloProfile, viewModel.systemId) {
                    val available = if (pivotLeft != null) soloSafe else safeBounds
                    available?.takeIf { dualTouch }?.let {
                        DualDeck.glass(it, pivotLeft, soloProfile, viewModel.systemId == SystemID.NINTENDO_3DS)
                    }
                }
            val pivotController = currentControllerConfig?.touchControllerID
            val dualPad =
                remember(dualPanel, safeBounds, pivotController, directionSize, selectedPivot) {
                    if (dualPanel != null && safeBounds != null && pivotController != null && !selectedPivot) {
                        StandaloneGripArcLayout.inventoryFor(pivotController, viewModel.systemId)?.let {
                            StandaloneGripArcLayout.dualLandscape(it, safeBounds, dualPanel, directionSize)
                        }
                    } else {
                        null
                    }
                }
            val requiredPivotControls = PivotArcLayoutProfile.activeFor(viewModel.systemId)
            var compositeResolution: CompositeDeckResolution? = null
            val pivotResolution: PivotArcResolution? =
                if (selectedPivot && touchControlsVisible && safeBounds != null && viewportBounds != null &&
                    currentControllerConfig != null
                ) {
                    if (pivotBaseline == null && soloProfile == null) {
                        PivotArcResolution.Unavailable("PivotArc geometry source could not be loaded.")
                    } else if (soloProfile == null &&
                        (
                            requiredPivotControls == null ||
                                (!effectiveArcMode.hasGrip && PivotArcSoloProfiles.supportsSystem(viewModel.systemId))
                        )
                    ) {
                        PivotArcResolution.Unavailable(
                            "PivotArc controls are not supported for this system. Standard controls remain available.",
                        )
                    } else {
                        if (effectiveArcMode.hasGrip) {
                            compositeResolution =
                                if (gripManifest == null) {
                                    CompositeDeckResolution.Unavailable(
                                        CompositeDeckFailure.INVALID_GEOMETRY,
                                        "GripArc geometry could not be loaded. " +
                                            "Standard remains available; saved settings are preserved.",
                                    )
                                } else {
                                    remember(
                                        gripManifest, pivotBaseline, viewModel.systemId, safeBounds, viewportBounds,
                                        effectiveArcSide, arcProfile.dx, arcProfile.dy,
                                        pivotSettings.offsetXdp, pivotSettings.offsetYdp, isLandscape,
                                    ) {
                                        CompositeControlDeckSolver.resolve(
                                            gripManifest, checkNotNull(pivotBaseline), viewModel.systemId,
                                            safeBounds, viewportBounds,
                                            effectiveArcSide, arcProfile.dx, arcProfile.dy,
                                            pivotSettings.offsetXdp, pivotSettings.offsetYdp, isLandscape,
                                        )
                                    }
                                }
                            when (val joint = compositeResolution) {
                                is CompositeDeckResolution.Fits -> PivotArcResolution.Fits(joint.placement.pivot)
                                is CompositeDeckResolution.Unavailable -> PivotArcResolution.Unavailable(joint.reason)
                                null -> null
                            }
                        } else if (soloProfile != null) {
                            remember(soloProfile, soloSafe, viewportBounds, pivotSettings, isLandscape, dualPanel) {
                                val panel = checkNotNull(soloSafe)
                                val side =
                                    when {
                                        dualPanel == null -> panel
                                        pivotLeft == true -> panel.copy(right = dualPanel.left - 3f)
                                        else -> panel.copy(left = dualPanel.right + 3f)
                                    }
                                PivotArcSoloSolver.resolve(
                                    profile = soloProfile,
                                    safe = side,
                                    viewport = dualPanel ?: viewportBounds,
                                    leftHanded = pivotSettings.hand == PivotArcHand.LEFT,
                                    requestedDx = pivotSettings.offsetXdp,
                                    requestedDy = pivotSettings.offsetYdp,
                                    landscape = isLandscape,
                                    sidePanel = dualPanel != null,
                                )
                            }
                        } else {
                            PivotArcPositionSolver.resolve(
                                baseline = checkNotNull(pivotBaseline),
                                active = checkNotNull(requiredPivotControls),
                                safe = checkNotNull(soloSafe),
                                viewport = viewportBounds,
                                leftHanded = pivotSettings.hand == PivotArcHand.LEFT,
                                requestedDx = pivotSettings.offsetXdp,
                                requestedDy = pivotSettings.offsetYdp,
                                isLandscape = isLandscape,
                                requireHardware = true,
                                seatAtChassisBottom = true,
                            )
                        }
                    }
                } else {
                    null
                }
            val joint = (compositeResolution as? CompositeDeckResolution.Fits)?.placement
            val pivotPlacement =
                (pivotResolution as? PivotArcResolution.Fits)?.placement?.let { source ->
                    remember(source, soloProfile, soloSafe, viewportBounds, joint, directionSize) {
                        if (soloSafe == null || viewportBounds == null) {
                            source
                        } else {
                            DirectionalReflow.pivot(source, soloProfile, soloSafe, viewportBounds, joint, directionSize)
                        }
                    }
                }
            val jointPlacement = if (pivotPlacement != null) joint?.copy(pivot = pivotPlacement) else joint
            val measuredWiiStandard = standardWiiPlacement.takeIf { pivotPlacement == null }
            var combinedPlacement: GripArcCombinedPlacement? =
                dualPad.takeIf { effectiveArcMode == ArcControlMode.STANDARD }
            var nativeProfileValidated = false
            val standaloneInventory =
                currentControllerConfig?.touchControllerID?.takeIf(StandaloneGripArcLayout::supports)
                    ?.takeIf {
                        effectiveArcMode == ArcControlMode.STANDARD_GRIPARC &&
                            supportsStandaloneGripActions(viewModel.systemId)
                    }
                    ?.let {
                        StandaloneGripArcLayout.inventoryFor(it, viewModel.systemId, wiiPointerStick = wiiPointerStick)
                    }
            val standaloneGripSelected = standaloneInventory != null
            val gripResolution: GripArcFit? =
                if (
                    effectiveArcMode.hasGrip &&
                    fullPos != null &&
                    viewPos != null
                ) {
                    if (standaloneInventory != null && !touchControlsVisible) {
                        null
                    } else if (selectedPivot && touchControlsVisible) {
                        jointPlacement?.let { GripArcFit.Fits(it.dock) }
                            ?: GripArcFit.Unavailable(
                                (compositeResolution as? CompositeDeckResolution.Unavailable)?.reason
                                    ?: (pivotResolution as? PivotArcResolution.Unavailable)?.reason
                                    ?: (
                                        "Joint controller geometry is not ready. " +
                                            "Standard remains available; saved settings are preserved."
                                    ),
                            )
                    } else if (gripManifest == null) {
                        GripArcFit.Unavailable("GripArc's approved geometry could not be loaded.")
                    } else if (!gripArcHasMappedInputs(viewModel.systemId, standaloneInventory)) {
                        GripArcFit.Unavailable("GripArc programmable inputs are not mapped for this system.")
                    } else {
                        val scale = currentDensity.density
                        val safeBounds =
                            PivotArcBounds(
                                maxOf(
                                    insetSafe.getLeft(currentDensity, layoutDirection),
                                    gestureSafe.getLeft(currentDensity, layoutDirection),
                                ) / scale + 8f,
                                maxOf(
                                    insetSafe.getTop(currentDensity),
                                    gestureSafe.getTop(currentDensity),
                                ) / scale + 8f,
                                fullPos.width / scale -
                                    maxOf(
                                        insetSafe.getRight(currentDensity, layoutDirection),
                                        gestureSafe.getRight(currentDensity, layoutDirection),
                                    ) / scale - 8f,
                                fullPos.height / scale -
                                    maxOf(
                                        insetSafe.getBottom(currentDensity),
                                        gestureSafe.getBottom(currentDensity),
                                    ) / scale - 8f,
                            )
                        val viewportBounds =
                            PivotArcBounds(
                                (viewPos.left - fullPos.left) / scale,
                                (viewPos.top - fullPos.top) / scale,
                                (viewPos.right - fullPos.left) / scale,
                                (viewPos.bottom - fullPos.top) / scale,
                            )
                        val occupied =
                            if (pivotPlacement != null) {
                                pivotPlacement.controls.values.toList()
                            } else {
                                val known =
                                    if (!touchControlsVisible) {
                                        emptyList()
                                    } else if (individualInputs.isNotEmpty()) {
                                        individualInputs.values.toList()
                                    } else {
                                        listOfNotNull(leftPadBounds.value, rightPadBounds.value)
                                    }
                                known.map { rect ->
                                    PivotArcBounds(
                                        (rect.left - fullPos.left) / scale,
                                        (rect.top - fullPos.top) / scale,
                                        (rect.right - fullPos.left) / scale,
                                        (rect.bottom - fullPos.top) / scale,
                                    )
                                }
                            }
                        if (!selectedPivot && !touchControlsVisible) {
                            GripArcPositionSolver.resolve(
                                gripManifest,
                                safeBounds,
                                viewportBounds,
                                emptyList(),
                                effectiveArcSide,
                                arcProfile.dx,
                                arcProfile.dy,
                            )
                        } else if (standaloneInventory != null) {
                            nativeProfileValidated = true
                            combinedPlacement =
                                remember(
                                    standaloneInventory,
                                    dualPad,
                                    safeBounds,
                                    viewportBounds,
                                    isLandscape,
                                    pivotSettings.pspAnalogPrimary,
                                    directionSize,
                                    dualTouch,
                                ) {
                                    if (dualTouch) {
                                        // Dual-screen glass and controls must come from the same stable fit.
                                        dualPad
                                    } else {
                                        StandaloneGripArcLayout.resolveStandalone(
                                            standaloneInventory,
                                            safeBounds,
                                            viewportBounds,
                                            isLandscape,
                                            pivotSettings.pspAnalogPrimary,
                                            directionSize,
                                        )
                                    }
                                }
                            combinedPlacement?.let { GripArcFit.Fits(it.dock) }
                                ?: GripArcFit.Unavailable(
                                    "There is not enough room for all GripARC controls on this screen.",
                                )
                        } else if (!selectedPivot && nativeInventory == null) {
                            GripArcFit.Unavailable(
                                "Compact Standard + GripArc is not yet defined for this controller. " +
                                    "Standard remains available; GripArc settings are preserved.",
                            )
                        } else if (!selectedPivot) {
                            val liveIds = nativeInputInventory.values.flatten().toSet()
                            val liveBounds = individualInputs.toMap()
                            if (nativeInventory!!.matchesNativeInputs(liveIds) &&
                                nativeInventory.controls.all { it.seat in liveBounds }
                            ) {
                                SideEffect {
                                    if (measuredNativeSnapshot.value == null) {
                                        measuredNativeSnapshot.value = liveBounds to liveIds
                                    }
                                }
                            }
                            val snapshot = measuredNativeSnapshot.value
                            val measured =
                                (snapshot?.first ?: liveBounds).mapValues { (_, rect) ->
                                    PivotArcBounds(
                                        (rect.left - fullPos.left) / scale,
                                        (rect.top - fullPos.top) / scale,
                                        (rect.right - fullPos.left) / scale,
                                        (rect.bottom - fullPos.top) / scale,
                                    )
                                }
                            val observedIds = snapshot?.second ?: liveIds
                            val measurementsReady = GripArcCombinedLayout.hasMeasurements(nativeInventory, measured)
                            if (!isLandscape && requireMeasuredStandard && !measurementsReady) {
                                // Wait for live controls at the new size, margins or rotation.
                                null
                            } else if (measurementsReady && observedIds.isNotEmpty() &&
                                !nativeInventory.matchesNativeInputs(observedIds)
                            ) {
                                GripArcFit.Unavailable(
                                    "GripArc cannot preserve every input in this native controller profile. " +
                                        "Standard remains available; saved settings are preserved.",
                                )
                            } else {
                                nativeProfileValidated = true
                                combinedPlacement =
                                    if (!isLandscape) {
                                        remember(
                                            gripManifest, nativeInventory, observedIds, measured,
                                            safeBounds, viewportBounds, effectiveArcSide, arcProfile.dx, arcProfile.dy,
                                            requireMeasuredStandard, directionSize,
                                        ) {
                                            val fitted =
                                                if (measurementsReady &&
                                                    nativeInventory.matchesNativeInputs(observedIds)
                                                ) {
                                                    GripArcCombinedLayout.resolve(
                                                        gripManifest, nativeInventory, observedIds,
                                                        measured, safeBounds, viewportBounds,
                                                        effectiveArcSide, arcProfile.dx, arcProfile.dy,
                                                        fallbackToNativeBaseline = !requireMeasuredStandard,
                                                    )
                                                } else if (requireMeasuredStandard) {
                                                    null
                                                } else {
                                                    GripArcCombinedLayout.resolveDockFirst(
                                                        gripManifest, nativeInventory, safeBounds, viewportBounds,
                                                        effectiveArcSide, arcProfile.dx, arcProfile.dy,
                                                    )
                                                }
                                            fitted?.let {
                                                DirectionalReflow.grip(it, safeBounds, viewportBounds, directionSize)
                                            }
                                        }
                                    } else {
                                        null
                                    }
                                combinedPlacement?.let { GripArcFit.Fits(it.dock) }
                                    ?: GripArcFit.Unavailable(
                                        "Compact Standard + GripArc cannot fit on your selected side, " +
                                            "including its default position. " +
                                            "Standard controls are available for this session; " +
                                            "GripArc settings are preserved. " +
                                            "Use portrait orientation or a larger display.",
                                    )
                            }
                        } else if (occupied.any { !it.inside(safeBounds) || it.intersects(viewportBounds.inset(4f)) }) {
                            GripArcFit.Unavailable("Controls need more room below the game screen.")
                        } else {
                            GripArcPositionSolver.resolve(
                                manifest = gripManifest,
                                safe = safeBounds,
                                viewport = viewportBounds,
                                occupied = occupied,
                                side = effectiveArcSide,
                                dx = arcProfile.dx,
                                dy = arcProfile.dy,
                            )
                        }
                    }
                } else {
                    null
                }
            // Keep the native dual-screen hardware even when optional GripARC cannot fit.
            if (dualTouch && combinedPlacement == null && pivotPlacement == null) {
                combinedPlacement = dualPad
            }
            val gripPlacement = (gripResolution as? GripArcFit.Fits)?.placement
            // GripArc is a visual touch accessory. In controller-driven
            // fullscreen, hide it along with Standard/PivotArc controls.
            val gripEnabled = gripPlacement != null && !fullscreenWithGamepad && !isLoading
            DisposableEffect(viewModel, gripEnabled, effectiveArcMode, standaloneInventory?.controller) {
                viewModel.setGripArcEnabled(gripEnabled)
                onDispose { viewModel.setGripArcEnabled(false) }
            }
            val pivotHoldsEnabled =
                pivotPlacement != null && touchControlsVisible && !isLoading
            val approvedHoldKeys = soloProfile?.holdKeys
            DisposableEffect(viewModel, pivotHoldsEnabled, pivotController, approvedHoldKeys) {
                viewModel.setPivotArcHoldsEnabled(pivotHoldsEnabled, pivotController, approvedHoldKeys)
                onDispose { viewModel.setPivotArcHoldsEnabled(false) }
            }

            val fittedControls =
                motionFit?.bounds ?: combinedPlacement?.controls ?: pivotPlacement?.controls
                    ?: measuredWiiStandard?.controls
            val stickArea =
                if (mounted && AdaptiveControllers.clipped && pivotSettings.mountedStick &&
                    !isLoading && isResumed.value && supportsMountedStick(currentControllerConfig?.touchControllerID)
                ) {
                    mountedStickArea(fullPos, viewPos, scale)
                } else {
                    null
                }
            if (fullPos != null) {
                val targets =
                    if (!touchControlsVisible) {
                        listOfNotNull(stickArea)
                    } else {
                        val fitted = fittedControls?.values.orEmpty() + gripPlacement?.targets?.values.orEmpty()
                        val rects =
                            fitted.map {
                                Rect(
                                    fullPos.left + it.left * scale,
                                    fullPos.top + it.top * scale,
                                    fullPos.left + it.right * scale,
                                    fullPos.top + it.bottom * scale,
                                )
                            }
                        if (fittedControls == null) rects + individualInputs.values else rects
                    }
                ReportCartlinkFrame(viewPos, targets)
            }
            val fittedHardwareSeats = combinedPlacement?.hardwareSeats ?: fittedControls
            val standaloneGrip = combinedPlacement.takeIf { standaloneInventory != null || dualPad != null }
            val activePanel =
                dualPanel.takeIf {
                    (dualPad != null && combinedPlacement === dualPad) || (pivotLeft != null && pivotPlacement != null)
                }
            // The combined Pivot + Grip solver uses the regular viewport, not DualDeck's side panels.
            // Restrict only decorative drawing. Touch hit boxes remain the measured solver rectangles.
            val seatArtwork =
                if (activePanel == null) {
                    Modifier
                } else {
                    Modifier.drawWithContent {
                        clipRect(
                            activePanel.left.dp.toPx(),
                            activePanel.top.dp.toPx(),
                            activePanel.right.dp.toPx(),
                            activePanel.bottom.dp.toPx(),
                            ClipOp.Difference,
                        ) { this@drawWithContent.drawContent() }
                    }
                }
            if (dual && viewportBounds != null) {
                val glass =
                    DualGlass(
                        isLandscape,
                        touchControlsVisible,
                        viewportBounds.width,
                        viewportBounds.height,
                        !isLandscape || activePanel != null,
                    )
                LaunchedEffect(glass) { viewModel.retroGameView.dualGlass.value = glass }
            }
            val contouredPivot = pivotPlacement != null && jointPlacement == null && viewModel.systemId != SystemID.GBA
            if (AdaptiveControllers.clipped) GripFinish(resolved, showBorder && hardwareBorder)
            if (showBorder && (AdaptiveControllers.clipped || !(hardwareBorder && fullscreenWithGamepad))) {
                CartdeckConsoleShell(
                    tokens = shellTokens,
                    videoBounds = viewPos,
                    rootBounds = fullPos,
                    isLandscape = isLandscape,
                    patternId = resolved.patternId,
                    stampId = resolved.stampId,
                    finishId =
                        if (AdaptiveControllers.clipped) {
                            resolved.finishId
                        } else {
                            com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckSurfaceDesign.FINISH_NONE
                        },
                    decal = resolved.decal,
                    lighting = resolved.lighting,
                    highContrast = appearance.highContrast,
                    feedbackStrength = reactiveLightStrength,
                    isDualScreen = dual,
                    minimal = !hardwareBorder,
                    mountedPivotDeck = contouredPivot,
                    controlBounds =
                        if (touchControlsVisible) {
                            if (fittedControls != null && fullPos != null) {
                                fittedControls.values.map {
                                        bounds ->
                                    Rect(
                                        fullPos.left + bounds.left * currentDensity.density,
                                        fullPos.top + bounds.top * currentDensity.density,
                                        fullPos.left + bounds.right * currentDensity.density,
                                        fullPos.top + bounds.bottom * currentDensity.density,
                                    )
                                }
                            } else {
                                if (isLandscape && individualInputs.isNotEmpty()) {
                                    individualInputs.values.toList()
                                } else {
                                    listOfNotNull(leftPadBounds.value, rightPadBounds.value)
                                }
                            }
                        } else {
                            emptyList()
                        },
                )
            }

            if (showBorder) {
                SmartVisualSurround(display.effective.surroundArt, viewPos, fullPos)
            }

            // PivotArc supplies discrete controller rectangles, unlike
            // Standard's composite AB/ABXY controls. Feed the physical-seat
            // renderer the measured solver bounds so the shared hardware
            // finish, rails, speaker and indicator art remain present from
            // the first frame. Standard retains its original bound observers.
            val hardwareInputBounds =
                if (fittedHardwareSeats != null && fullPos != null) {
                    fittedHardwareSeats.map {
                            (key, bounds) ->
                        val seatKey =
                            if (combinedPlacement != null) {
                                key
                            } else {
                                pivotArcHardwareSeatKey(key)
                            }
                        seatKey to
                            Rect(
                                fullPos.left + bounds.left * currentDensity.density,
                                fullPos.top + bounds.top * currentDensity.density,
                                fullPos.left + bounds.right * currentDensity.density,
                                fullPos.top + bounds.bottom * currentDensity.density,
                            )
                    }.toMap()
                } else {
                    individualInputs.toMap()
                }
            if (hardwareBorder && standaloneGrip != null && !fullscreenWithGamepad && !isLoading) {
                Box(seatArtwork.fillMaxSize()) {
                    StandaloneGripArcHardware(
                        standaloneGrip,
                        shellTokens,
                        isLandscape,
                        showGrip = gripEnabled,
                    )
                }
            }
            if (
                touchControlsVisible &&
                touchControllerSettings != null &&
                currentControllerConfig != null
            ) {
                if (standaloneGrip == null && (hardwareBorder || (pivotPlacement != null && jointPlacement == null))) {
                    CartdeckHardwareSeats(
                        modifier = seatArtwork,
                        tokens = shellTokens,
                        edition = edition,
                        rootBounds = fullPos,
                        videoBounds = viewPos,
                        inputBounds = hardwareInputBounds,
                        isDualScreen =
                            portraitMode == CartdeckViewportPolicy.PortraitMode.DUAL_SCREEN,
                        customColours = resolved.customColours,
                        pivotArc = pivotPlacement != null,
                        contouredPivot = contouredPivot,
                        pivotUtilities = soloProfile?.hardwareUtilities ?: PivotArcModuleGeometry.legacyUtilityKeys,
                        measuredStandard =
                            measuredWiiStandard != null ||
                                combinedPlacement?.native?.controller == TouchControllerID.GBA,
                        joint = jointPlacement,
                        lighting = resolved.lighting,
                        highContrast = appearance.highContrast,
                        feedbackStrength = reactiveLightStrength,
                    )
                }
            }

            if (hardwareBorder && jointPlacement != null && touchControlsVisible) {
                CompositeControlDeckHousing(
                    jointPlacement,
                    shellTokens,
                    resolved.lighting,
                    appearance.highContrast,
                    reactiveLightStrength,
                    activeSlots = arcProfile.count,
                )
            }
            if (
                hardwareBorder && jointPlacement == null && gripPlacement != null &&
                !fullscreenWithGamepad && !isLoading
            ) {
                if (standaloneGrip == null) {
                    combinedPlacement?.let { StandardGripArcDockJoint(it, shellTokens) }
                }
                if (standaloneGrip == null) {
                    GripArcHousing(
                        gripPlacement,
                        shellTokens,
                        resolved.lighting,
                        appearance.highContrast,
                        reactiveLightStrength,
                        activeSlots = arcProfile.count,
                    )
                }
            }

            // The portrait glass can still have its previous bounds during a surface resize.
            val landscapeGlass =
                if (fullscreenWithGamepad && isLandscape && !dual &&
                    fullPos != null && fullPos.width > fullPos.height
                ) {
                    CartdeckViewportPolicy.normalizedAperture(
                        fullPos.width,
                        fullPos.height,
                        insetSafe.getLeft(currentDensity, layoutDirection).toFloat(),
                        insetSafe.getTop(currentDensity).toFloat(),
                        fullPos.width - insetSafe.getRight(currentDensity, layoutDirection),
                        fullPos.height - insetSafe.getBottom(currentDensity),
                    )
                } else {
                    null
                }
            LaunchedEffect(
                landscapeGlass,
                fullPos,
                viewPos,
                portraitMode,
                fullscreenWithGamepad,
                mounted,
                hardwareBorder,
                display.effective.pixelPerfect,
                display.effective.screenScale,
                display.effective.alignment,
            ) {
                val gameView = viewModel.retroGameView.retroGameViewFlow()
                if (fullPos == null || viewPos == null) return@LaunchedEffect
                // Fit the COMPLETE rendered frame just inside its measured
                // decorative glass. One physical pixel prevents top-edge
                // shader bleed; never apply it to DS touch geometry or to
                // full-screen controller play.
                val guard =
                    if (hardwareBorder && !fullscreenWithGamepad &&
                        portraitMode == CartdeckViewportPolicy.PortraitMode.STANDARD
                    ) {
                        1f
                    } else {
                        0f
                    }
                val bounds =
                    landscapeGlass ?: CartdeckViewportPolicy.normalizedAperture(
                        fullPos.width,
                        fullPos.height,
                        viewPos.left - fullPos.left,
                        viewPos.top - fullPos.top,
                        viewPos.right - fullPos.left,
                        viewPos.bottom - fullPos.top,
                        guard,
                    )
                val scaled =
                    if (!fullscreenWithGamepad && portraitMode == CartdeckViewportPolicy.PortraitMode.STANDARD) {
                        CartdeckViewportPolicy.scaledAperture(
                            bounds,
                            display.effective.screenScale,
                            display.effective.alignment,
                        )
                    } else {
                        bounds
                    }
                val fitted =
                    if (!fullscreenWithGamepad && display.effective.pixelPerfect == true) {
                        CartdeckViewportPolicy.integerAperture(
                            viewModel.systemId,
                            fullPos.width,
                            fullPos.height,
                            scaled,
                        )
                    } else {
                        scaled
                    }
                gameView.viewport = RectF(fitted.left, fitted.top, fitted.right, fitted.bottom)
            }

            // With a physical pad, take all landscape space rather than
            // reserving the old left/right touchscreen side containers.
            val gripArcLandscape =
                isLandscape && hardwareBorder && touchControlsVisible &&
                    currentControllerConfig != null &&
                    effectiveArcMode == ArcControlMode.STANDARD_GRIPARC &&
                    (!dualTouch || dualPad != null) &&
                    (standaloneGripSelected || (maxWidth >= 680.dp && maxHeight >= 320.dp))
            val defaultDeck =
                GameScreenLayout.defaultHardwareDeck(
                    unset = display.effective.landscapeBorder == null,
                    specialisedLayout =
                        selectedPivot || standaloneGripSelected || motionArc ||
                            dualTouch || measuredWiiStandard != null || combinedPlacement != null,
                    physical = fullscreenWithGamepad,
                )
            val dedicatedHardwareLayout =
                isLandscape && activePanel == null && touchControlsVisible &&
                    currentControllerConfig != null &&
                    (
                        defaultDeck || effectiveArcMode == ArcControlMode.STANDARD || gripArcLandscape ||
                            (dualTouch && pivotPlacement == null && combinedPlacement == null)
                    )
            val useFullLandscapeViewport =
                GameScreenLayout.useFullLandscapeViewport(
                    activePanel = activePanel != null,
                    dedicatedHardwareLayout = dedicatedHardwareLayout,
                    fullscreenWithGamepad = fullscreenWithGamepad,
                    allowTouchOverlay = currentControllerConfig?.allowTouchOverlay ?: !defaultDeck,
                )
            ConstraintLayout(
                modifier =
                    if (AdaptiveControllers.clipped && activePanel == null) {
                        Modifier.fillMaxSize().windowInsetsPadding(
                            insetSafe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        )
                    } else if ((isLandscape || mounted) && activePanel == null) {
                        Modifier.fillMaxSize().windowInsetsPadding(insetSafe)
                    } else {
                        Modifier.fillMaxSize()
                    },
                constraintSet =
                    GameScreenLayout.buildConstraintSet(
                        isLandscape || mounted,
                        mounted || useFullLandscapeViewport,
                        portraitMode,
                        portraitApertureRatio = portraitApertureRatio,
                        hardwareLandscape = dedicatedHardwareLayout,
                        gameFirst = !hardwareBorder,
                        gripArcLandscape = gripArcLandscape || (motionArc && touchControlsVisible),
                        motionArcLandscape = isLandscape && motionArc && touchControlsVisible,
                        nativeMotionArc = nativeMotionArc,
                        standaloneGripRailInset =
                            if (motionArc && touchControlsVisible && isLandscape) {
                                val bottom =
                                    maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                                (bottom / currentDensity.density + 66f).dp
                            } else if (gripArcLandscape && standaloneGripSelected) {
                                // Leave one independent 48.5dp Menu target below the glass,
                                // plus the same safety margin used by the positioning solver.
                                val systemBottom =
                                    maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                                val railReserve =
                                    if (standaloneInventory?.controller in
                                        setOf(
                                            TouchControllerID.N64,
                                            TouchControllerID.WII_NUNCHUK,
                                            TouchControllerID.GAMECUBE,
                                        )
                                    ) {
                                        66f
                                    } else {
                                        60f
                                    }
                                (systemBottom / currentDensity.density + railReserve).dp
                            } else {
                                0.dp
                            },
                        availableWidth = maxWidth,
                        availableHeight = maxHeight,
                        dualScreenSoloPivot =
                            touchControlsVisible &&
                                (
                                    (selectedPivot && soloProfile != null) ||
                                        (
                                            standaloneGripSelected &&
                                                viewModel.systemId in setOf(SystemID.NDS, SystemID.NINTENDO_3DS)
                                        )
                                ),
                        standalonePortraitBottomReserve =
                            if (motionArc && touchControlsVisible && !isLandscape) {
                                val bottom =
                                    maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                                (bottom / currentDensity.density + if (nativeMotionArc) 342f else 332f).dp
                            } else if (StandaloneGripArcLayout.densePortrait(standaloneInventory?.controller)) {
                                val bottom =
                                    maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                                (bottom / currentDensity.density + 452f).dp
                            } else if (standaloneInventory?.controller == TouchControllerID.N64) {
                                val bottom =
                                    maxOf(insetSafe.getBottom(currentDensity), gestureSafe.getBottom(currentDensity))
                                (bottom / currentDensity.density + 330f).dp
                            } else {
                                0.dp
                            },
                        independentPortraitAperture =
                            touchControlsVisible &&
                                (motionArc || standaloneGripSelected || (selectedPivot && !effectiveArcMode.hasGrip)),
                        portraitBottomInset =
                            GameScreenLayout.portraitBottomInsetFor(
                                viewModel.systemId,
                                effectiveArcMode == ArcControlMode.STANDARD,
                                isLandscape,
                                maxHeight,
                            ),
                    ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW)
                            .then(
                                if (activePanel != null && fullPos != null) {
                                    Modifier.absolutePadding(
                                        left = activePanel.left.dp,
                                        top = activePanel.top.dp,
                                        right = (fullPos.width / scale - activePanel.right).coerceAtLeast(0f).dp,
                                        bottom = (fullPos.height / scale - activePanel.bottom).coerceAtLeast(0f).dp,
                                    )
                                } else if (AdaptiveControllers.clipped) {
                                    Modifier.mountedAperture(
                                        aspect =
                                            if (dual) {
                                                null
                                            } else {
                                                CartdeckViewportPolicy.aspect(
                                                    portraitApertureRatio,
                                                )
                                            },
                                        framed = showBorder,
                                    )
                                } else if (isLandscape) {
                                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                                } else {
                                    Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                                },
                            )
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                )

                val isVisible =
                    touchControllerSettings != null &&
                        currentControllerConfig != null &&
                        touchControlsVisible

                if (isVisible) {
                    CompositionLocalProvider(
                        LocalLemuroidPadTheme provides controllerTheme,
                        LocalCartdeckControlBounds provides observeBounds,
                        LocalWiiNunchukPointerStick provides wiiPointerStick.takeIf { nunchuk },
                        LocalCartdeckNativeInputs provides
                            if (effectiveArcMode == ArcControlMode.STANDARD_GRIPARC) {
                                observeNativeInputs
                            } else {
                                null
                            },
                    ) {
                        if (!isLandscape) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_BOTTOM_CONTAINER),
                            )
                        } else if (!useFullLandscapeViewport) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_CONTAINER),
                            )
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_CONTAINER),
                            )
                        }

                        if (motionFit != null || pivotPlacement != null ||
                            combinedPlacement != null || measuredWiiStandard != null
                        ) {
                            // Keep ConstraintLayout viewport anchors but do NOT
                            // register the Standard controls as extra input owners.
                            Box(Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD).size(1.dp))
                            Box(Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD).size(1.dp))
                        } else {
                            val effectiveSettings =
                                if (dedicatedHardwareLayout) {
                                    GameScreenLayout.fitLandscapeHardwareSettings(touchControllerSettings, maxHeight)
                                } else {
                                    touchControllerSettings
                                }
                            leftGamePad?.invoke(
                                this,
                                Modifier
                                    .layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD)
                                    .onGloballyPositioned { leftPadBounds.value = it.boundsInRoot() },
                                effectiveSettings,
                            )
                            rightGamePad?.invoke(
                                this,
                                Modifier
                                    .layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD)
                                    .onGloballyPositioned { rightPadBounds.value = it.boundsInRoot() },
                                effectiveSettings,
                            )
                        }
                        GameScreenRunningCentralMenu(
                            modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_CONTAINER),
                            controllerConfig = currentControllerConfig,
                            touchControllerSettings = touchControllerSettings,
                            viewModel = viewModel,
                        )
                    }
                }
            }
            if (pivotPlacement != null &&
                touchControllerSettings != null &&
                currentControllerConfig != null &&
                touchControlsVisible
            ) {
                CompositionLocalProvider(
                    LocalLemuroidPadTheme provides controllerTheme,
                    LocalCartdeckControlBounds provides observeBounds,
                ) {
                    PivotArcControlGroup(
                        placement = pivotPlacement,
                        system = viewModel.systemId,
                        heldKeys = heldPivotKeys.value,
                        accent = shellTokens.accent,
                        onToggleHold = viewModel::togglePivotArcHold,
                        combined = jointPlacement != null,
                        touchController = currentControllerConfig.touchControllerID,
                        soloProfile = soloProfile,
                    )
                }
            }
            if (nativeFit != null) {
                CompositionLocalProvider(LocalLemuroidPadTheme provides controllerTheme) {
                    MotionArcNativeControls(nativeFit, hardwareBorder, shellTokens, viewModel.systemId)
                }
            }
            if (motionNativePlacement != null && motionFit != null && touchControllerSettings != null &&
                touchControlsVisible
            ) {
                if (hardwareBorder) MotionArcChassis(motionFit, shellTokens)
                CompositionLocalProvider(LocalLemuroidPadTheme provides controllerTheme) {
                    PivotArcControlGroup(
                        placement = motionNativePlacement,
                        system = viewModel.systemId,
                        heldKeys = emptySet(),
                        accent = shellTokens.accent,
                        onToggleHold = {},
                        soloProfile = motionProfile,
                    )
                    if (motionEntryActive) {
                        val primary = if (motionSelection.primary == KeyEvent.KEYCODE_BUTTON_A) "A" else "B"
                        MotionArcEntryPad(motionFit.bounds.getValue("AimEntry"), false, primary)
                        MotionArcEntryPad(motionFit.bounds.getValue("ActionEntry"), true, primary)
                    }
                }
            }
            if (measuredWiiStandard != null && touchControllerSettings != null && touchControlsVisible) {
                CompositionLocalProvider(LocalLemuroidPadTheme provides controllerTheme) {
                    PivotArcControlGroup(
                        placement = measuredWiiStandard,
                        system = viewModel.systemId,
                        heldKeys = emptySet(),
                        accent = shellTokens.accent,
                        onToggleHold = {},
                        soloProfile = standardWiiProfile,
                    )
                }
            }
            if (combinedPlacement != null && touchControlsVisible && !isLoading) {
                CompositionLocalProvider(LocalLemuroidPadTheme provides controllerTheme) {
                    GripArcCombinedControls(combinedPlacement!!, standalone = standaloneGrip != null)
                }
            }
            if (!motionArc && effectiveArcMode == ArcControlMode.STANDARD && touchControlsVisible &&
                !isLoading && isResumed.value
            ) {
                StandardHoldTray(
                    system = viewModel.systemId,
                    native = touchGamePads?.holdTrayInventory,
                    root = fullPos,
                    viewport = viewPos,
                    measured = individualInputs,
                    held = heldPivotKeys.value,
                    onKeys = viewModel::setStandardHoldKeys,
                    onToggle = viewModel::togglePivotArcHold,
                )
            }
            if (stickArea != null && fullPos != null) {
                MountedStick(stickArea, fullPos, shellTokens.accent, viewModel.retroGameView::mountedMotion)
            }
            GripArcAccessory(
                placement = gripPlacement,
                profile = arcProfile,
                tokens = shellTokens,
                fullscreenWithGamepad = fullscreenWithGamepad,
                isLoading = isLoading,
                typedActions = standaloneInventory != null,
                latchedSlots =
                    viewModel.gripArcLatches().collectAsState().value +
                        if (wiiFireArmed && nunchuk) {
                            (1..4).filter { arcProfile.actionFor(it) is GripArcAction.AimFire }.toSet()
                        } else {
                            emptySet()
                        },
                inputLabels =
                    standaloneInventory?.let(StandaloneGripArcLayout::actionLabels)
                        ?: GripArcInputCatalog.forSystem(viewModel.systemId).associate { it.code to it.label },
                onPressed = { slot, pressed, mapping ->
                    viewModel.pressGripArcSlot(slot, pressed, mapping, standaloneGrip != null)
                },
                drawHousing = false,
                lighting = resolved.lighting,
                highContrast = appearance.highContrast,
                feedbackStrength = reactiveLightStrength,
            )
            if (!motionArc && wiiFireAvailable && safeBounds != null && viewportBounds != null) {
                val fireSlot =
                    standaloneGrip != null &&
                        (1..arcProfile.count).any {
                            gripPlacement?.targets?.containsKey(it) == true &&
                                arcProfile.actionFor(it) is GripArcAction.AimFire
                        }
                if (!fireSlot) {
                    val occupied =
                        fittedControls.orEmpty().values + gripPlacement?.targets.orEmpty().values +
                            individualInputs.values.map {
                                PivotArcBounds(it.left / scale, it.top / scale, it.right / scale, it.bottom / scale)
                            } + viewportBounds
                    val quick = wiiPointerQuickSeat(safeBounds, occupied)
                    if (quick != null) {
                        val key = if (wiiFireTarget == KeyEvent.KEYCODE_BUTTON_A) "A" else "B"
                        TextButton(
                            onClick = { viewModel.toggleWiiFire() },
                            modifier =
                                Modifier.offset(
                                    quick.left.dp,
                                    quick.top.dp,
                                ).size(quick.width.dp, quick.height.dp),
                        ) {
                            Text(
                                "Aim & Fire $key\n" + if (wiiFireArmed) "ON" else "OFF",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
            val motionFallback =
                motionArc && motionFit == null && safeBounds != null && viewportBounds != null &&
                    touchControlsVisible && !isLoading
            var motionFallbackNotified by remember(isLandscape, motionArc) { mutableStateOf(false) }
            LaunchedEffect(motionFallback) {
                if (motionFallback && !motionFallbackNotified) {
                    kotlinx.coroutines.delay(350)
                    Toast.makeText(
                        localContext,
                        "MotionARC: insufficient space for Dual Entry. Using ordinary stick and buttons.",
                        Toast.LENGTH_LONG,
                    ).show()
                    motionFallbackNotified = true
                }
            }
            val pivotError = pivotResolution as? PivotArcResolution.Unavailable
            val gripError = gripResolution as? GripArcFit.Unavailable
            val layoutError = gripError?.reason ?: pivotError?.reason
            val dismissedFallback =
                remember(effectiveArcMode, effectiveArcSide, fullPos, viewPos) { mutableStateOf(false) }
            val canTryOtherSide =
                !isLandscape && gripManifest != null &&
                    if (selectedPivot) {
                        (compositeResolution as? CompositeDeckResolution.Unavailable)?.failure ==
                            CompositeDeckFailure.INSUFFICIENT_SAFE_SPACE
                    } else {
                        nativeProfileValidated &&
                            GripArcInputCatalog.forSystem(viewModel.systemId).isNotEmpty()
                    }
            val showGripFallback =
                (!selectedPivot || effectiveArcMode.hasGrip) && gripError != null &&
                    touchControlsVisible && !isLoading
            var settledGripFailure by remember(fullPos, viewPos, showGripFallback) { mutableStateOf(false) }
            LaunchedEffect(fullPos, viewPos, showGripFallback) {
                if (showGripFallback) {
                    kotlinx.coroutines.delay(250)
                    settledGripFailure = true
                }
            }
            if (settledGripFailure && gripError != null && !dismissedFallback.value) {
                AlertDialog(
                    onDismissRequest = {
                        sessionChoice.value = sessionChoice.value.useStandard()
                        dismissedFallback.value = true
                    },
                    title = { Text("CARTDECK controller layout") },
                    text = { Text(gripError.reason) },
                    confirmButton = {
                        TextButton(onClick = {
                            sessionChoice.value = sessionChoice.value.useStandard()
                            dismissedFallback.value = true
                        }) {
                            Text("Use Standard this session")
                        }
                    },
                    dismissButton = {
                        if (canTryOtherSide) {
                            TextButton(onClick = {
                                sessionChoice.value = sessionChoice.value.tryOppositeSide(arcProfile.side)
                            }) {
                                val otherSide = if (effectiveArcSide == GripArcSide.RIGHT) "left" else "right"
                                Text("Try $otherSide side this session")
                            }
                        }
                    },
                )
            }
            LaunchedEffect(layoutError, touchControlsVisible) {
                if (layoutError != null && touchControlsVisible &&
                    selectedPivot && !effectiveArcMode.hasGrip
                ) {
                    Toast.makeText(appContext, layoutError, Toast.LENGTH_LONG).show()
                }
            }
        }

        nativeEntryFit.value?.let { fit ->
            if (nativeProfile != null && nativeCapability != null) {
                CompositionLocalProvider(LocalLemuroidPadTheme provides controllerTheme) {
                    MotionArcNativeEntries(fit, nativeProfile, viewModel.nativeMotionArc, nativeCapability)
                }
            }
        }
        WiiControllerLaunchChoice(viewModel, currentControllerConfig, isLoading)

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

/**
 * One-time choice when each Wii cartridge first reaches an interactive game
 * screen. This is dismissible, never changes the disc or Wii system memory,
 * and the in-game Controls menu remains available to switch at any time.
 */
@Composable
private fun WiiControllerLaunchChoice(
    viewModel: BaseGameScreenViewModel,
    currentControllerConfig: ControllerConfig?,
    isLoading: Boolean,
) {
    if (viewModel.systemId != SystemID.WII) return

    val context = LocalContext.current
    val preferences =
        remember(context) {
            context.getSharedPreferences("cartdeck_wii_controller_choice_v1", android.content.Context.MODE_PRIVATE)
        }
    val promptKey = remember(viewModel) { "shown_${viewModel.cartridgeSessionKey}" }
    val show =
        remember(viewModel, promptKey) {
            mutableStateOf(!preferences.getBoolean(promptKey, false))
        }
    if (!show.value || isLoading || currentControllerConfig == null) return

    val dismiss = {
        preferences.edit().putBoolean(promptKey, true).apply()
        show.value = false
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Wii controller") },
        text = {
            Column {
                Text("Sideways Wii Remote is the default. Your controller choice is saved for this cartridge.")
                Text("You can switch again at any time from the game's Wii controller menu.")
                listOf(
                    "wii_sideways" to "Sideways Wii Remote",
                    "wii_classic" to "Classic Controller",
                    "wii_nunchuk" to "Wii Remote + Nunchuk",
                    "wii_gamecube" to "GameCube Controller (supported Wii games)",
                ).forEach { (name, label) ->
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            viewModel.selectWiiController(name)
                            dismiss()
                        },
                    ) {
                        Text(if (currentControllerConfig.name == name) "✓ $label" else label)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss) {
                Text("Continue")
            }
        },
    )
}

/**
 * Retain the existing ConstraintLayout anchor without painting an independent
 * glass rectangle over the P1-C2B connected chassis and decorative seats.
 */
@Composable
private fun PadContainer(modifier: Modifier = Modifier) {
    Box(modifier = modifier)
}

@Composable
private fun GameScreenRunningCentralMenu(
    modifier: Modifier = Modifier,
    viewModel: BaseGameScreenViewModel,
    touchControllerSettings: TouchControllerSettingsManager.Settings,
    controllerConfig: ControllerConfig,
) {
    val menuPressed = viewModel.isMenuPressed().collectAsState(false)
    Box(
        modifier = modifier.wrapContentSize(),
        contentAlignment = Alignment.Center,
    ) {
        LemuroidButtonPressFeedback(
            pressed = menuPressed.value,
            animationDurationMillis = MENU_LOADING_ANIMATION_MILLIS,
            icon = R.drawable.button_menu,
        )
        MenuEditTouchControls(viewModel, controllerConfig, touchControllerSettings)
    }
}

@Composable
private fun MenuEditTouchControls(
    viewModel: BaseGameScreenViewModel,
    controllerConfig: ControllerConfig,
    touchControllerSettings: TouchControllerSettingsManager.Settings,
) {
    val showEditControls = viewModel.isEditControlShown().collectAsState(false)
    if (!showEditControls.value) return

    Dialog(onDismissRequest = { viewModel.showEditControls(false) }) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuEditTouchControlRow(Icons.Default.OpenInFull, "Scale", 0f) {
                    Slider(
                        value = touchControllerSettings.scale,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(scale = it),
                            )
                        },
                    )
                }
                MenuEditTouchControlRow(Icons.Default.Height, "Horizontal Margin", 90f) {
                    Slider(
                        value = touchControllerSettings.marginX,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(marginX = it),
                            )
                        },
                    )
                }
                MenuEditTouchControlRow(Icons.Default.Height, "Vertical Margin", 0f) {
                    Slider(
                        value = touchControllerSettings.marginY,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(marginY = it),
                            )
                        },
                    )
                }
                if (controllerConfig.allowTouchRotation) {
                    MenuEditTouchControlRow(Icons.Default.RotateLeft, "Rotate", 0f) {
                        Slider(
                            value = touchControllerSettings.rotation,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(rotation = it),
                                )
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = { viewModel.resetTouchControls() },
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(text = stringResource(R.string.touch_customize_button_reset))
                    }
                    TextButton(
                        onClick = { viewModel.showEditControls(false) },
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(text = stringResource(R.string.touch_customize_button_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuEditTouchControlRow(
    icon: ImageVector,
    label: String,
    rotation: Float,
    slider: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            modifier = Modifier.rotate(rotation),
            imageVector = icon,
            contentDescription = label,
        )
        slider()
    }
}

/** Never cover a native control or the gameplay aperture to make room for a quick action. */
internal fun wiiPointerQuickSeat(
    safe: PivotArcBounds,
    occupied: Collection<PivotArcBounds>,
): PivotArcBounds? {
    val height = 48f
    if (safe.height < height) return null
    for (width in listOf(164f, 128f)) {
        if (safe.width < width) continue
        val xs = listOf(safe.left, safe.centerX - width / 2f, safe.right - width)
        var y = safe.top
        while (y + height <= safe.bottom) {
            for (x in xs) {
                val candidate = PivotArcBounds(x, y, x + width, y + height)
                if (occupied.none(candidate::intersects)) return candidate
            }
            y += 8f
        }
    }
    return null
}
