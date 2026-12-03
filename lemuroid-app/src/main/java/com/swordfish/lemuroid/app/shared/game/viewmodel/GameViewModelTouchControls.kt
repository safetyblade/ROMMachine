package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Stick
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import com.swordfish.lemuroid.common.coroutines.launchOnState
import com.swordfish.lemuroid.common.coroutines.safeCollect
import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_LEFT
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_RIGHT
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_DPAD
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTouchControls(
    private val settingsManager: SettingsManager,
    private val touchControllerSettingsManager: TouchControllerSettingsManager,
    private val retroGameView: GameViewModelRetroGameView,
    private val inputs: GameViewModelInput,
    private val tilt: GameViewModelTilt,
    private val sideEffects: GameViewModelSideEffects,
    private val pivotArcHoldGate: PivotArcHeldInputGate,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {
    private val touchControlId = MutableStateFlow(TouchControllerID.GB)
    private val screenOrientation = MutableStateFlow(TouchControllerSettingsManager.Orientation.PORTRAIT)
    private val menuPressed = MutableStateFlow(false)
    private val showEditControls = MutableStateFlow(false)
    private val hapticFeedbackMode = MutableStateFlow(HapticFeedbackMode.NONE)

    private var loadingMenuJob: Job? = null
    internal val wiiPointerFire = WiiPointerFireSession(pivotArcHoldGate)
    internal val motionArcEntry =
        MotionArcDualEntrySession(
            aim = { x, y -> handleVirtualInputDirection(ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK, x, y) },
            action = { key, down -> pivotArcHoldGate.setSource(key, "motionarc-entry", down) },
        )

    internal val nativeMotionArc =
        MotionArcNativeSession(pivotArcHoldGate) { stick, x, y ->
            val id =
                if (stick == Stick.LEFT) {
                    ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK
                } else {
                    ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK
                }
            handleVirtualInputDirection(id, x, y)
        }

    init {
        pivotArcHoldGate.onNeutralized = {
            wiiPointerFire.gateCleared()
            motionArcEntry.gateCleared()
            nativeMotionArc.gateCleared()
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        owner.launchOnState(Lifecycle.State.CREATED) {
            getTouchControllerConfig().safeCollect {
                touchControlId.value = it.touchControllerID
            }
        }
        owner.launchOnState(Lifecycle.State.CREATED) {
            withContext(Dispatchers.IO) {
                hapticFeedbackMode.value = HapticFeedbackMode.parse(settingsManager.hapticFeedbackMode())
            }
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        pivotArcHoldGate.clear()
    }

    override fun onStop(owner: LifecycleOwner) {
        pivotArcHoldGate.clear()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        pivotArcHoldGate.setEnabled(false)
    }

    fun getTouchControlsSettings(
        density: Density,
        insets: WindowInsets,
    ): Flow<TouchControllerSettingsManager.Settings?> {
        return combine(
            touchControlId,
            screenOrientation,
        ) { touchControlId, orientation -> touchControlId to orientation }
            .flatMapLatest { (touchControlId, orientation) ->
                touchControllerSettingsManager.observeSettings(touchControlId, orientation, density, insets)
            }
    }

    fun getTouchHapticFeedbackMode(): Flow<HapticFeedbackMode> {
        return hapticFeedbackMode
    }

    fun updateTouchControllerSettings(touchControllerSettings: TouchControllerSettingsManager.Settings) {
        scope.launch {
            touchControllerSettingsManager.storeSettings(
                touchControlId.value,
                screenOrientation.value,
                touchControllerSettings,
            )
        }
    }

    fun resetTouchControls() {
        scope.launch {
            touchControllerSettingsManager.resetSettings(
                touchControlId.value,
                screenOrientation.value,
            )
        }
    }

    fun updateScreenOrientation(orientation: TouchControllerSettingsManager.Orientation) {
        if (screenOrientation.value != orientation) {
            wiiPointerFire.neutralize()
            motionArcEntry.cancel()
        }
        screenOrientation.value = orientation
    }

    fun isTouchControllerVisible(): Flow<Boolean> {
        return inputs.getEnabledInputDevices()
            .map { it.isEmpty() }
    }

    fun getTouchControllerConfig(): Flow<ControllerConfig> {
        return inputs.getControllerConfigState()
            .map { it[0] }
            .filterNotNull()
            .distinctUntilChanged()
    }

    fun activeTouchController(): TouchControllerID = touchControlId.value

    fun handleVirtualInputEvent(events: List<InputEvent>) {
        val menuEvent = events.firstOrNull { it is InputEvent.Button && it.id == KeyEvent.KEYCODE_BUTTON_MODE }
        if (menuEvent != null) {
            onMenuPressed((menuEvent as InputEvent.Button).pressed)
        }

        // Release the prior entry before a new contact in the same PadKit batch.
        events.filterIsInstance<InputEvent.ContinuousDirection>().forEach { event ->
            if (MotionArcDualEntrySession.isEntry(event.id) && event.direction == Offset.Unspecified) {
                motionArcEntry.padKitDirection(event.id, null, null)
            }
        }
        events.forEach { event ->
            when (event) {
                is InputEvent.Button -> {
                    handleVirtualInputButton(event)
                }

                is InputEvent.DiscreteDirection -> {
                    dispatchPadKitDirection(event.id, event.direction, ::handleVirtualInputDirection)
                }

                is InputEvent.ContinuousDirection -> {
                    if (MotionArcDualEntrySession.isEntry(event.id)) {
                        if (event.direction != Offset.Unspecified) {
                            motionArcEntry.padKitDirection(event.id, event.direction.x, event.direction.y)
                        }
                        return@forEach
                    }
                    val wiiStick =
                        touchControlId.value == TouchControllerID.WII_NUNCHUK &&
                            WiiMotionInputPolicy.usesStick(retroGameView.activeWiiPointerMode.value) &&
                            event.id == ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK
                    val released = event.direction == Offset.Unspecified
                    if (wiiStick && retroGameView.activeWiiPointerMode.value == "0") {
                        dispatchWiiRelativeRepressDirection(
                            event.id,
                            event.direction,
                            SystemClock.uptimeMillis(),
                            wiiPointerFire,
                            ::handleVirtualInputDirection,
                        )
                    } else {
                        dispatchPadKitDirection(event.id, event.direction, ::handleVirtualInputDirection)
                    }
                    if (wiiStick) {
                        if (released) wiiPointerFire.end() else wiiPointerFire.begin()
                    }
                }
            }
        }
    }

    private fun onMenuPressed(pressed: Boolean) {
        if (pressed) pivotArcHoldGate.clear()
        menuPressed.value = pressed

        if (pressed) {
            loadingMenuJob?.cancel()
            loadingMenuJob =
                scope.launch {
                    delay(MENU_LOADING_ANIMATION_MILLIS.toLong())
                    sideEffects.showMenu(tilt, inputs)
                }
        } else {
            loadingMenuJob?.cancel()
            loadingMenuJob = null
        }
    }

    fun isMenuPressed(): Flow<Boolean> {
        return menuPressed
    }

    fun isEditControlsShown(): Flow<Boolean> {
        return showEditControls
    }

    fun showEditControls(show: Boolean) {
        showEditControls.value = show
    }

    private fun handleVirtualInputButton(event: InputEvent.Button) {
        if (pivotArcHoldGate.setSource(event.id, "touch", event.pressed)) return
        val action = if (event.pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        retroGameView.retroGameView?.let { gameView ->
            gameView.sendKeyEvent(action, event.id)
            // No new input route. The gate excludes the menu and repeated holds.
            retroGameView.onAcceptedMappedButton(
                source = "touch",
                mappedKey = event.id,
                action = action,
            )
        }
    }

    private fun handleVirtualInputDirection(
        id: Int,
        xAxis: Float,
        yAxis: Float,
    ) {
        when (id) {
            WonderSwanPivotInput.HORIZONTAL_SOURCE, WonderSwanPivotInput.VERTICAL_SOURCE -> {
                val mapping = WonderSwanPivotInput.forController(touchControlId.value)
                if (mapping?.source == id) {
                    mapping.dispatch(xAxis, yAxis) { key, pressed ->
                        pivotArcHoldGate.setSource(key, "touch:ws-cursor", pressed)
                    }
                }
            }

            ComposeTouchLayouts.MOTION_SOURCE_DPAD -> {
                retroGameView.retroGameView?.sendMotionEvent(GLRetroView.MOTION_SOURCE_DPAD, xAxis, yAxis)
            }

            ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_LEFT,
                    xAxis,
                    yAxis,
                )
            }

            ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_RIGHT,
                    xAxis,
                    yAxis,
                )
            }

            ComposeTouchLayouts.MOTION_SOURCE_DPAD_AND_LEFT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_LEFT,
                    xAxis,
                    yAxis,
                )
                retroGameView.retroGameView?.sendMotionEvent(MOTION_SOURCE_DPAD, xAxis, yAxis)
            }

            ComposeTouchLayouts.MOTION_SOURCE_RIGHT_DPAD -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_RIGHT,
                    xAxis,
                    yAxis,
                )
            }
        }
    }

    companion object {
        const val MENU_LOADING_ANIMATION_MILLIS = 500
    }
}

/** PadKit signals a released direction with Offset.Unspecified. Guest axes require neutral values. */
internal fun dispatchPadKitDirection(
    id: Int,
    direction: Offset,
    dispatch: (Int, Float, Float) -> Unit,
) {
    if (direction == Offset.Unspecified) {
        dispatch(id, 0f, 0f)
    } else {
        dispatch(id, direction.x, -direction.y)
    }
}

/**
 * Native relative IR owns the pointer position. Send zero velocity before the action edge;
 * subsequent drag samples remain live, including while the action is held.
 */
internal fun dispatchWiiRelativeRepressDirection(
    id: Int,
    direction: Offset,
    now: Long,
    session: WiiPointerFireSession,
    dispatch: (Int, Float, Float) -> Unit,
) {
    val neutral = if (direction == Offset.Unspecified) null else direction.getDistance() <= 0.15f
    val sensitivity = session.motionSensitivity
    val output =
        if (direction != Offset.Unspecified && sensitivity != null) {
            val (x, y) = MotionArcAimCurve.shape(direction.x, direction.y, sensitivity)
            Offset(x, y)
        } else if (neutral == true && session.repressEnabled.value) {
            Offset.Zero
        } else {
            direction
        }
    dispatchPadKitDirection(id, output, dispatch)
    session.relativeDirection(neutral, now)
}
