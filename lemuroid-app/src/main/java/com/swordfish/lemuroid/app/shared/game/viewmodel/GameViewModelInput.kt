package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.content.Context
import android.graphics.PointF
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.MotionArcSettings
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.ControllerChordGate
import com.swordfish.lemuroid.app.shared.input.ControllerDigitalAxisState
import com.swordfish.lemuroid.app.shared.input.ControllerFrameGate
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.ControllerPortRegistry
import com.swordfish.lemuroid.app.shared.input.ControllerProfileStore
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.InputKey
import com.swordfish.lemuroid.app.shared.input.MappingDestination
import com.swordfish.lemuroid.app.shared.input.MotionArcGamepadPreset
import com.swordfish.lemuroid.app.shared.input.PadActions
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.input.RetroKey
import com.swordfish.lemuroid.app.shared.input.VirtualPad
import com.swordfish.lemuroid.app.shared.input.directionTarget
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.input.inputclass.getInputClass
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.app.shared.settings.GameShortcutType
import com.swordfish.lemuroid.common.coroutines.launchOnState
import com.swordfish.lemuroid.common.coroutines.safeCollect
import com.swordfish.lemuroid.common.kotlin.NTuple4
import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_LEFT
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_RIGHT
import com.swordfish.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_DPAD
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.abs

class GameViewModelInput(
    private val appContext: Context,
    private val system: GameSystem,
    private val systemCoreConfig: SystemCoreConfig,
    private val inputDeviceManager: InputDeviceManager,
    private val controllerConfigsManager: ControllerConfigsManager,
    private val retroGameView: GameViewModelRetroGameView,
    private val tilt: GameViewModelTilt,
    private val sideEffects: GameViewModelSideEffects,
    private val pivotArcHoldGate: PivotArcHeldInputGate,
    private val scope: CoroutineScope,
    private val game: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
) : DefaultLifecycleObserver {
    private val captureChord = ControllerChordGate()
    private val menuChord = ControllerChordGate()
    private val motionStore = MotionArcSettings(appContext)
    private var motionSelection = motionStore.read(game?.cartridgeId)

    private fun motionTarget(
        port: Int?,
        physical: Int,
        standard: Int,
    ): Int =
        if (port == 0 && motionSelection.active(system.id, controllerConfigsState.value[port]?.touchControllerID)) {
            MotionArcGamepadPreset.target(physical, standard, motionSelection.primary)
        } else {
            standard
        }

    override fun onResume(owner: LifecycleOwner) {
        motionSelection = motionStore.read(game?.cartridgeId)
        resumeEpoch++
        bindingGeneration.value++
    }

    // Auto restore and the first controller negotiation both wait on the first frame.
    // State loading can replace SI devices after negotiation. Order the final binding
    // after successful unserialization, including manual and quick loads.
    fun afterStateRestore() {
        scope.launch {
            releasePhysicalInputs()
            resumeEpoch++
            bindingGeneration.value++
        }
    }

    private data class KeyFrame(
        val event: KeyEvent,
        val sequence: Long,
        val generation: Long,
        val descriptor: String?,
    )

    private class MotionFrame(
        val device: InputDevice,
        val source: Int,
        val sequence: Long,
        val generation: Long,
        val axes: Map<Int, Float>,
        val ranges: Map<Int, PhysicalControllerInput.Range>,
    ) {
        fun axis(code: Int): Float = axes[code] ?: 0f
    }

    private var frameSequence = 0L
    private var inputGeneration = 0L
    private val bindingGeneration = MutableStateFlow(0)

    private data class Binding(val descriptor: String, val port: Int)

    private val slots = ControllerPortRegistry(ControllerPlan.capacity(systemCoreConfig.coreID, system.id))
    private var sessionDefaults = false
    private val neutralCalibration = ControllerProfileStore.Profile()

    // The menu returns while gameplay is paused. Rebuild only the live session.
    fun resetConnections() {
        releasePhysicalInputs()
        slots.clear()
        sessionDefaults = true
        resetEpoch++
        resumeEpoch++
        owners.value = emptyMap()
        bindingGeneration.value++
    }

    private val owners = MutableStateFlow(emptyMap<Int, Binding>())
    private val activePhysicalPorts get() = owners.value
    val touchFallback =
        owners.map {
                ports ->
            ControllerPlan.touchFallback(ports.values.map { it.port })
        }.distinctUntilChanged()
    private val translated = mutableMapOf<Int, VirtualPad>()

    // Both event streams publish through one per-port state, after shortcut ownership is resolved.
    private fun translate(
        port: Int,
        bindings: Map<InputKey, RetroKey>,
        update: (VirtualPad) -> Unit,
    ) {
        val view = retroGameView.retroGameView ?: return
        val pad = translated.getOrPut(port) { VirtualPad() }
        val previous = pad.current
        update(pad)
        val pressure = hasNativeTriggers && !digitalWiiTriggers(port)
        val guest = guestProfile(port)
        val next =
            pad.resolve(pressure) { source ->
                val key = PadActions.guestTarget(source, bindings, guest?.mergeDPADAndLeftStickEvents == true)
                physicalKeyForCore(systemCoreConfig.coreID, source, key)
            }
        next.edges(previous) { code, down ->
            val owner = "mapped:$port:$code"
            if (code !in 19..22 && (port != 0 || !pivotArcHoldGate.setSource(code, owner, down))) {
                val action = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
                view.sendKeyEvent(action, code, port)
                retroGameView.onAcceptedMappedButton(owner, code, action, port = port)
            }
        }
        next.motionChanges(previous) { channel, x, y ->
            when (channel) {
                0 -> {
                    retroGameView.forwardObservedMotion(MOTION_SOURCE_DPAD, x, y, port)
                    retroGameView.recordDirection(port, false, x, y)
                }
                1 -> {
                    retroGameView.forwardObservedMotion(MOTION_SOURCE_ANALOG_LEFT, x, y, port)
                    retroGameView.recordDirection(port, true, x, y)
                }
                2 -> {
                    val point =
                        if (port == 0 && motionSelection.active(system.id, guestProfile(port)?.touchControllerID) &&
                            retroGameView.activeWiiPointerMode.value == "0"
                        ) {
                            MotionArcAimCurve.shape(x, y, motionSelection.sensitivity)
                        } else {
                            x to y
                        }
                    retroGameView.forwardObservedMotion(MOTION_SOURCE_ANALOG_RIGHT, point.first, point.second, port)
                }
                4 -> retroGameView.forwardObservedMotion(4, x, y, port)
            }
        }
    }

    private val digital = ControllerDigitalAxisState()
    private val cutoff = LongArray(ControllerPlan.capacity(systemCoreConfig.coreID, system.id))
    private val mappedPorts =
        owners.map { snapshot ->
            { device: InputDevice? ->
                device?.let { pad -> snapshot[pad.id]?.takeIf { it.descriptor == pad.descriptor }?.port }
            }
        }
    private var resetEpoch = 0
    private var appliedReset = 0
    private var resumeEpoch = 0
    private var appliedEpoch = -1
    private var lastTypes = emptyMap<Int, ControllerConfig>()

    private val hasNativeTriggers =
        systemCoreConfig.coreID in
            setOf(
                CoreID.FLYCAST_MODERN, CoreID.DOLPHIN_MODERN, CoreID.PLAY_MODERN,
            )

    private fun digitalWiiTriggers(port: Int): Boolean =
        WiiMotionInputPolicy.usesDigitalTriggers(system.id, guestProfile(port)?.touchControllerID)

    private fun guestProfile(port: Int) = controllerConfigsState.value[port] ?: controllerConfigsState.value[0]

    private fun sendNativeTriggers(
        event: MotionFrame,
        port: Int,
    ) {
        if (!hasNativeTriggers || digitalWiiTriggers(port)) return
        val left =
            maxOf(
                calibratedAxis(event, MotionEvent.AXIS_LTRIGGER),
                calibratedAxis(event, MotionEvent.AXIS_BRAKE),
            ).coerceIn(0f, 1f)
        val right =
            maxOf(
                calibratedAxis(event, MotionEvent.AXIS_RTRIGGER),
                calibratedAxis(event, MotionEvent.AXIS_GAS),
            ).coerceIn(0f, 1f)
        // Source 4 is the versioned CARTDECK host's pair of analog trigger axes.
        retroGameView.forwardObservedMotion(4, left, right, port)
    }

    private val controllerConfigsState = MutableStateFlow<Map<Int, ControllerConfig>>(mapOf())
    private val keyEventsFlow: MutableSharedFlow<KeyFrame> = MutableSharedFlow()
    private val motionEventsFlow: MutableSharedFlow<MotionFrame> = MutableSharedFlow()

    fun getAllTiltConfigurations(): List<TiltConfiguration> {
        return controllerConfigsState.value[0]
            ?.tiltConfigurations
            ?: emptyList()
    }

    fun getControllerConfigState(): Flow<Map<Int, ControllerConfig>> {
        return controllerConfigsState
    }

    fun selectedControllerName(): String? = controllerConfigsState.value[0]?.name

    /**
     * Switch Wii input devices while the emulator stays open.
     * The existing controller-state collector updates LibretroDroid and Compose
     * from the same state, without relaunching Dolphin or changing Wii NAND.
     */
    fun selectWiiController(name: String) {
        if (system.id != SystemID.WII) return
        val controller =
            systemCoreConfig.controllerConfigs[0]?.firstOrNull { it.name == name } ?: return
        scope.launch {
            if (controllerConfigsManager.selectController(system.id, systemCoreConfig, 0, name, game)) {
                releasePhysicalInputs()
                controllerConfigsState.value = controllerConfigsState.value + (0 to controller)
            }
        }
    }

    private fun sendStickMotions(
        event: MotionFrame,
        port: Int,
    ) {
        if (port < 0) return
        sendNativeTriggers(event, port)
        if (AdaptiveControllers.pad(event.device.id)?.definition?.normalizePad == true) {
            sendStickMotion(event, MOTION_SOURCE_ANALOG_RIGHT, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, port)
            return
        }
        if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            if (guestProfile(port)?.mergeDPADAndLeftStickEvents == true) {
                sendMergedMotionEvents(event, port)
            } else {
                sendSeparateMotionEvents(event, port)
            }
        }
    }

    private fun sendMergedMotionEvents(
        event: MotionFrame,
        port: Int,
    ) {
        val events =
            listOf(
                retrieveCoordinates(event, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y),
                retrieveCoordinates(event, MotionEvent.AXIS_X, MotionEvent.AXIS_Y),
            )

        val xVal = events.maxByOrNull { abs(it.x) }?.x ?: 0f
        val yVal = events.maxByOrNull { abs(it.y) }?.y ?: 0f

        retroGameView.forwardObservedMotion(MOTION_SOURCE_DPAD, xVal, yVal, port)
        retroGameView.forwardObservedMotion(MOTION_SOURCE_ANALOG_LEFT, xVal, yVal, port)

        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_RIGHT,
            MotionEvent.AXIS_Z,
            MotionEvent.AXIS_RZ,
            port,
        )
    }

    private fun sendStickMotion(
        event: MotionFrame,
        source: Int,
        xAxis: Int,
        yAxis: Int,
        port: Int,
    ) {
        val coords = retrieveCoordinates(event, xAxis, yAxis)
        val (x, y) =
            if (source == MOTION_SOURCE_ANALOG_RIGHT && port == 0 &&
                motionSelection.active(system.id, controllerConfigsState.value[port]?.touchControllerID) &&
                retroGameView.activeWiiPointerMode.value == "0"
            ) {
                MotionArcAimCurve.shape(coords.x, coords.y, motionSelection.sensitivity)
            } else {
                coords.x to coords.y
            }
        retroGameView.forwardObservedMotion(source, x, y, port)
    }

    private fun sendDPADMotion(
        event: MotionFrame,
        source: Int,
        xAxis: Int,
        yAxis: Int,
        port: Int,
    ) {
        retroGameView.forwardObservedMotion(
            source,
            calibratedAxis(event, xAxis),
            calibratedAxis(event, yAxis),
            port,
        )
    }

    private fun sendSeparateMotionEvents(
        event: MotionFrame,
        port: Int,
    ) {
        sendDPADMotion(
            event,
            MOTION_SOURCE_DPAD,
            MotionEvent.AXIS_HAT_X,
            MotionEvent.AXIS_HAT_Y,
            port,
        )
        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_LEFT,
            MotionEvent.AXIS_X,
            MotionEvent.AXIS_Y,
            port,
        )
        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_RIGHT,
            MotionEvent.AXIS_Z,
            MotionEvent.AXIS_RZ,
            port,
        )
    }

    private fun retrieveCoordinates(
        event: MotionFrame,
        xAxis: Int,
        yAxis: Int,
    ): PointF {
        return PointF(
            calibratedAxis(event, xAxis),
            calibratedAxis(event, yAxis),
        )
    }

    private fun calibratedAxis(
        event: MotionFrame,
        code: Int,
    ): Float =
        PhysicalControllerInput.sampleAxis(
            event::axis,
            event.ranges,
            code,
            if (sessionDefaults) neutralCalibration else inputDeviceManager.calibration(event.device),
        )

    fun sendKeyEvent(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        val adaptiveDirection =
            keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT &&
                AdaptiveControllers.pad(event.deviceId)?.adapted == true
        if (adaptiveDirection || (
                ControllerHardwareProfile.bindable(keyCode) &&
                    event.device?.let(ControllerHardwareProfile::isGameplayPad) == true
            ) || keyCode == KeyEvent.KEYCODE_MENU ||
            InputKey(keyCode) in event.device.getInputClass().getInputKeys()
        ) {
            val frame = KeyFrame(KeyEvent(event), ++frameSequence, inputGeneration, event.device?.descriptor)
            scope.launch {
                keyEventsFlow.emit(frame)
            }
            return true
        }
        return false
    }

    fun sendMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            releasePhysicalInputs()
            return true
        }
        if (event.actionMasked != MotionEvent.ACTION_MOVE) return false
        val device = event.device ?: return false
        val ranges = PhysicalControllerInput.eventRanges(event)
        if (ranges.isEmpty()) return false
        // Android owns MotionEvent lifetime. Snapshot before handing off to the asynchronous flows.
        val frame =
            MotionFrame(
                device,
                event.source,
                ++frameSequence,
                inputGeneration,
                ranges.keys.associateWith { event.getAxisValue(it) },
                ranges,
            )
        scope.launch {
            motionEventsFlow.emit(frame)
        }
        return true
    }

    private fun updateControllers(controllers: Map<Int, ControllerConfig>) {
        val view = retroGameView.retroGameView ?: return
        if (controllers.isEmpty()) return
        val connected = activePhysicalPorts.values.map { it.port }.toSet()
        val planned = ControllerPlan.types(systemCoreConfig.coreID, controllers, connected, system.id)
        val epoch = resumeEpoch
        val reset = resetEpoch
        // GLRetroView queues key/axis events but setControllerType itself calls JNI directly.
        // Serialize device negotiation with those events and retro_run on the GL thread.
        view.queueEvent {
            if (retroGameView.retroGameView !== view) return@queueEvent
            val previous = lastTypes
            val supported = view.getControllers()
            val applied = mutableMapOf<Int, ControllerConfig>()
            planned.forEach { (port, config) ->
                if (previous[port] == config && appliedEpoch == epoch) {
                    applied[port] = config
                    return@forEach
                }
                val options = supported.getOrNull(port) ?: return@forEach
                val selected =
                    options.firstOrNull { it.id == config.libretroId }
                        ?: config.libretroDescriptor?.let { name ->
                            options.firstOrNull { it.description == name }
                        }
                if (selected != null) {
                    ControllerPlan.deviceSequence(system.id, selected.id, reset != appliedReset).forEach { type ->
                        view.setControllerType(port, type)
                    }
                    applied[port] = config
                }
            }
            (previous.keys - planned.keys).forEach { port -> view.setControllerType(port, 0) }
            val limit = ControllerPlan.capacity(systemCoreConfig.coreID, system.id)
            val types = applied.entries.joinToString { (port, config) -> "guest[$port]=${config.libretroId}" }
            retroGameView.controllerBindings = "limit=$limit submitted=$types missing=${planned.keys - applied.keys}"
            lastTypes = applied
            if (0 in applied) appliedReset = reset
            appliedEpoch = epoch
        }
    }

    private fun neutralize(ports: Set<Int>) {
        ports.forEach { translated.remove(it) }
        val view = retroGameView.retroGameView ?: return
        ports.forEach { port ->
            digital.release(port)
            InputDeviceManager.OUTPUT_KEYS.forEach { key ->
                view.sendKeyEvent(KeyEvent.ACTION_UP, key.keyCode, port)
            }
            listOf(MOTION_SOURCE_DPAD, MOTION_SOURCE_ANALOG_LEFT, MOTION_SOURCE_ANALOG_RIGHT).forEach { source ->
                view.sendMotionEvent(source, 0f, 0f, port)
            }
            if (hasNativeTriggers) view.sendMotionEvent(4, 0f, 0f, port)
        }
    }

    fun releasePhysicalInputs() {
        inputGeneration++
        retroGameView.cartlinkInput.reset()
        captureChord.clear()
        menuChord.clear()
        pivotArcHoldGate.clear()
        digital.clear()
        neutralize(controllerConfigsState.value.keys + activePhysicalPorts.values.map { it.port })
    }

    override fun onPause(owner: LifecycleOwner) {
        releasePhysicalInputs()
        super.onPause(owner)
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.launchOnState(Lifecycle.State.RESUMED) {
            var initialized = false
            inputDeviceManager.getGamePadsPortMapperObservable(slots, useSaved = !sessionDefaults)
                .map { mapper ->
                    InputDevice.getDeviceIds().asSequence().mapNotNull { id ->
                        val pad = InputDevice.getDevice(id) ?: return@mapNotNull null
                        mapper(pad)?.let { id to Binding(pad.descriptor, it) }
                    }.toMap()
                }
                .distinctUntilChanged()
                .safeCollect { ports ->
                    if (activePhysicalPorts != ports) {
                        val changed =
                            ControllerPlan.changed(
                                activePhysicalPorts.mapValues { it.value.port to it.value.descriptor },
                                ports.mapValues { it.value.port to it.value.descriptor },
                            )
                        if (initialized) {
                            changed.forEach { cutoff[it] = frameSequence }
                            neutralize(changed)
                            if (0 in changed) {
                                pivotArcHoldGate.clear()
                                retroGameView.cartlinkInput.reset()
                            }
                        }
                        retroGameView.controllerDevices =
                            ports.entries.joinToString { (id, binding) ->
                                "device#$id=P${binding.port + 1}"
                            }.ifEmpty { "touch" }
                        owners.value = ports
                        bindingGeneration.value++
                        retroGameView.recordPortChange(ports.size, initialized)
                    }
                    initialized = true
                }
        }

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeControllerConfigsFlow()
        }

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeGamePadShortcutsFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeGamePadKeysFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeVirtualGamePadMotionsFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeControllersConfigFlow()
        }
    }

    private suspend fun initializeControllerConfigsFlow() {
        retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>()
        // Native bindings can be lost on reconnect even when the chosen
        // controller configuration has not changed.
        combine(controllerConfigsState, bindingGeneration) { configs, _ -> configs }
            .safeCollect { updateControllers(it) }
    }

    private suspend fun initializeGamePadShortcutsFlow() {
        inputDeviceManager.getGameShortcutsObservable()
            .distinctUntilChanged()
            .safeCollect { allShortcuts ->
                allShortcuts.values
                    .firstNotNullOfOrNull { shortcuts ->
                        shortcuts.firstOrNull { it.type == GameShortcutType.MENU }
                    }
                    ?.let {
                        val message =
                            appContext.resources.getString(
                                R.string.game_toast_settings_button_using_gamepad,
                                it.name,
                            )
                        sideEffects.showToast(message)
                    }
            }
    }

    private fun MotionFrame.isCurrent(): Boolean =
        generation == inputGeneration && InputDevice.getDevice(device.id)?.descriptor == device.descriptor

    private suspend fun initializeGamePadKeysFlow() {
        val pressedByDevice = mutableMapOf<Int, MutableSet<Int>>()
        val activeChords = mutableMapOf<Int, Set<Set<Int>>>()
        val menuEdge = ControllerMenuEdge()
        val forwarded = mutableMapOf<Pair<Int, Int>, Pair<Int, Int>>()
        var lastPorts = emptyMap<Int, Binding>()
        val frameGate = ControllerFrameGate()
        var generation = inputGeneration

        fun releaseHeld() {
            neutralize(translated.keys.toSet())
            forwarded.values.forEach { (port, code) ->
                retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, code, port)
            }
            (lastPorts.values.map { it.port }.toSet() + forwarded.values.map { it.first }).forEach { port ->
                listOf(MOTION_SOURCE_DPAD, MOTION_SOURCE_ANALOG_LEFT, MOTION_SOURCE_ANALOG_RIGHT).forEach { source ->
                    retroGameView.forwardObservedMotion(source, 0f, 0f, port)
                }
                if (hasNativeTriggers) retroGameView.forwardObservedMotion(4, 0f, 0f, port)
            }
            forwarded.clear()
            pressedByDevice.clear()
            activeChords.clear()
            pivotArcHoldGate.clear()
        }

        val filteredKeyEvents =
            keyEventsFlow
                .filter { it.event.repeatCount == 0 && it.event.device != null }

        val destination = game?.let { MappingDestination.key(appContext, it.systemId, it.cartridgeId) }
        val combinedObservable =
            combine(
                inputDeviceManager.getGameShortcutsObservable(),
                mappedPorts,
                inputDeviceManager.getInputBindingsObservable(destination),
                filteredKeyEvents,
                ::NTuple4,
            )

        combinedObservable
            .onStart { releaseHeld() }
            .onCompletion {
                releaseHeld()
                menuEdge.clear()
            }
            .safeCollect { (shortcuts, ports, bindings, frame) ->
                val currentPorts = activePhysicalPorts
                if (generation != inputGeneration) {
                    forwarded.clear()
                    pressedByDevice.clear()
                    activeChords.clear()
                    menuEdge.clear()
                    lastPorts = emptyMap()
                    generation = inputGeneration
                }
                if (lastPorts != currentPorts) {
                    val moved = lastPorts.keys.filter { lastPorts[it] != currentPorts[it] }.toSet()
                    forwarded.keys.removeAll { it.first in moved }
                    pressedByDevice.keys.removeAll(moved)
                    activeChords.keys.removeAll(moved)
                    val stable = currentPorts.keys - moved
                    menuEdge.retainDevices(stable)
                    captureChord.retainDevices(stable)
                    menuChord.retainDevices(stable)
                    lastPorts = currentPorts
                }
                if (!frameGate.accepts(frame.sequence, frame.generation, inputGeneration)) return@safeCollect
                val event = frame.event
                if (frame.descriptor != event.device?.descriptor) return@safeCollect
                val activeIds = currentPorts.keys
                menuEdge.retainDevices(activeIds)
                menuChord.retainDevices(activeIds)
                captureChord.retainDevices(activeIds)
                pressedByDevice.keys.retainAll(activeIds)
                val device = event.device ?: return@safeCollect
                val action = event.action
                val keyCode = event.keyCode
                if (event.isCanceled) {
                    val port = currentPorts[device.id]?.port ?: return@safeCollect
                    neutralize(setOf(port))
                    forwarded.keys.removeAll { it.first == device.id }
                    pressedByDevice.remove(device.id)
                    activeChords.remove(device.id)
                    val remaining = activeIds - device.id
                    menuEdge.retainDevices(remaining)
                    captureChord.retainDevices(remaining)
                    menuChord.retainDevices(remaining)
                    if (port == 0) {
                        pivotArcHoldGate.clear()
                        retroGameView.cartlinkInput.reset()
                    }
                    return@safeCollect
                }
                val pressedKeys = pressedByDevice.getOrPut(device.id) { mutableSetOf() }
                val port = ports(device)
                if (port != currentPorts[device.id]?.port) return@safeCollect
                if (port != null && frame.sequence <= cutoff[port]) return@safeCollect
                val profile = if (sessionDefaults) emptyMap() else bindings(device)
                val remap = PadActions.mapped(profile)
                val configuredKey = profile[InputKey(keyCode)]?.keyCode
                val pad = AdaptiveControllers.pad(device.id)
                val targetKey = directionTarget(keyCode, configuredKey, pad?.definition?.normalizePad == true)
                val standardKey = physicalKeyForCore(systemCoreConfig.coreID, keyCode, targetKey)
                val customized =
                    !sessionDefaults && inputDeviceManager.hasCanonicalBinding(device, cartridge = destination)
                val bindKeyCode = if (customized) standardKey else motionTarget(port, keyCode, standardKey)

                // Host keys are owned on every port, including unassigned devices.
                if (bindKeyCode == KeyEvent.KEYCODE_BUTTON_MODE ||
                    keyCode in setOf(KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE)
                ) {
                    if (menuEdge.handle(event)) {
                        releaseHeld()
                        sideEffects.showMenu(tilt, this)
                    }
                    return@safeCollect
                }
                val menuKeys = shortcuts[device]?.firstOrNull { it.type == GameShortcutType.MENU }?.keys.orEmpty()
                val captureKeys =
                    shortcuts[device]?.firstOrNull { it.type == GameShortcutType.SCREENSHOT }?.keys.orEmpty()
                val capture = port == 0 && keyCode in captureKeys && captureKeys.none { it in menuKeys }
                val route =
                    if (capture) {
                        captureChord.route(
                            device.id,
                            keyCode,
                            action == KeyEvent.ACTION_DOWN,
                            captureKeys,
                            event.isCanceled,
                        )
                    } else {
                        menuChord.route(device.id, keyCode, action == KeyEvent.ACTION_DOWN, menuKeys)
                    }
                if (route.consumed) {
                    if (route.invoke && capture) {
                        sideEffects.capture()
                    } else if (route.invoke) {
                        releaseHeld()
                        sideEffects.showMenu(tilt, this)
                    } else if (port != null) {
                        if (!capture && action == KeyEvent.ACTION_DOWN &&
                            AdaptiveControllers.timedShortcut(device.id, menuKeys)
                        ) {
                            menuChord.pendingHold(device.id, keyCode)?.let { pending ->
                                scope.launch {
                                    kotlinx.coroutines.delay(160)
                                    if (frame.generation == inputGeneration && pending() &&
                                        (port to bindKeyCode) !in forwarded.values
                                    ) {
                                        if (remap) {
                                            translate(port, profile) { it.key(keyCode, true) }
                                            return@launch
                                        }
                                        forwarded[device.id to keyCode] = port to bindKeyCode
                                        retroGameView.retroGameView?.sendKeyEvent(
                                            KeyEvent.ACTION_DOWN,
                                            bindKeyCode,
                                            port,
                                        )
                                    }
                                }
                            }
                        }
                        route.replay.forEach { edge ->
                            if (remap) {
                                translate(port, profile) { it.key(edge.key, edge.down) }
                                return@forEach
                            }
                            if (!edge.down) forwarded.remove(device.id to edge.key)
                            val standard = bindings(device)[InputKey(edge.key)]?.keyCode ?: edge.key
                            val target = if (customized) standard else motionTarget(port, edge.key, standard)
                            if ((port to target) in forwarded.values) return@forEach
                            retroGameView.retroGameView?.sendKeyEvent(
                                if (edge.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                target,
                                port,
                            )
                        }
                    }
                    return@safeCollect
                }
                val changed =
                    when (action) {
                        KeyEvent.ACTION_DOWN -> pressedKeys.add(keyCode)
                        KeyEvent.ACTION_UP -> pressedKeys.remove(keyCode)
                        else -> false
                    }
                if (!changed) return@safeCollect
                val complete =
                    shortcuts[device].orEmpty().filter {
                        it.keys.isNotEmpty() && pressedKeys.containsAll(it.keys)
                    }
                val previous = activeChords[device.id].orEmpty()
                activeChords[device.id] = complete.map { it.keys.toSet() }.toSet()
                if (port == 0 && action == KeyEvent.ACTION_DOWN) {
                    val shortcut = complete.firstOrNull { it.keys.toSet() !in previous }
                    if (shortcut != null) {
                        when (shortcut.type) {
                            GameShortcutType.MENU -> {
                                releaseHeld()
                                sideEffects.showMenu(tilt, this)
                            }
                            GameShortcutType.SCREENSHOT -> sideEffects.capture()
                            GameShortcutType.QUICK_LOAD -> sideEffects.loadQuickSave()
                            GameShortcutType.QUICK_SAVE -> sideEffects.saveQuickSave()
                            GameShortcutType.TOGGLE_FAST_FORWARD -> sideEffects.toggleFastForward()
                        }
                        return@safeCollect
                    }
                }

                if (remap && port != null) {
                    translate(port, profile) { it.key(keyCode, action == KeyEvent.ACTION_DOWN) }
                    if (action == KeyEvent.ACTION_DOWN)retroGameView.recordKeyDispatch(event.eventTime)
                    return@safeCollect
                }

                // Some Android drivers emit a digital trigger at half travel as well
                // as its analog axis. Do not turn that event into full pressure.
                val analogTriggerKey =
                    hasNativeTriggers &&
                        when (keyCode) {
                            KeyEvent.KEYCODE_BUTTON_L2 ->
                                device.getMotionRange(MotionEvent.AXIS_LTRIGGER) != null ||
                                    device.getMotionRange(MotionEvent.AXIS_BRAKE) != null
                            KeyEvent.KEYCODE_BUTTON_R2 ->
                                device.getMotionRange(MotionEvent.AXIS_RTRIGGER) != null ||
                                    device.getMotionRange(MotionEvent.AXIS_GAS) != null ||
                                    (
                                        port != null && digitalWiiTriggers(port) &&
                                            device.getMotionRange(MotionEvent.AXIS_THROTTLE) != null
                                    )
                            else -> false
                        }
                port?.takeUnless { analogTriggerKey }?.let { targetPort ->
                    val captured =
                        targetPort == 0 &&
                            pivotArcHoldGate.setSource(
                                bindKeyCode,
                                "physical:${device.id}:$keyCode",
                                action == KeyEvent.ACTION_DOWN,
                            )
                    if (!captured) {
                        retroGameView.retroGameView?.let { gameView ->
                            val output =
                                if (action == KeyEvent.ACTION_DOWN) {
                                    (targetPort to bindKeyCode).also { forwarded[device.id to keyCode] = it }
                                } else {
                                    forwarded.remove(device.id to keyCode) ?: (targetPort to bindKeyCode)
                                }
                            if (pad?.definition?.normalizePad == true &&
                                output.second in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
                            ) {
                                val (x, y) =
                                    com.swordfish.lemuroid.app.shared.input.heldDirection(
                                        output.first,
                                        forwarded.values,
                                    )
                                val guest =
                                    guestProfile(output.first)?.touchControllerID
                                        ?: if (system.id == SystemID.GAMECUBE) TouchControllerID.GAMECUBE else null
                                val stick = pad.assignment.useStick(guest)
                                retroGameView.forwardObservedMotion(
                                    if (stick) MOTION_SOURCE_ANALOG_LEFT else MOTION_SOURCE_DPAD,
                                    x,
                                    y,
                                    output.first,
                                )
                                retroGameView.recordDirection(output.first, stick, x, y)
                            } else {
                                gameView.sendKeyEvent(action, output.second, output.first)
                            }
                            if (action == KeyEvent.ACTION_DOWN) retroGameView.recordKeyDispatch(event.eventTime)
                            // Post-forward observation: never intercept or retry input.
                            retroGameView.onAcceptedMappedButton(
                                source = "physical:${device.id}:${output.first}",
                                mappedKey = output.second,
                                action = action,
                                port = output.first,
                            )
                        }
                    }
                }
            }
    }

    private suspend fun initializeVirtualGamePadMotionsFlow() {
        val frameGate = ControllerFrameGate()
        var generation = inputGeneration
        val destination = game?.let { MappingDestination.key(appContext, it.systemId, it.cartridgeId) }
        combine(
            mappedPorts,
            motionEventsFlow,
            inputDeviceManager.getInputBindingsObservable(destination),
        ) { ports, event, bindings -> Triple(ports, event, bindings) }
            .safeCollect { (ports, event, bindingLookup) ->
                if (generation != inputGeneration) {
                    digital.clear()
                    generation = inputGeneration
                }
                if (!event.isCurrent() || !frameGate.accepts(event.sequence, event.generation, inputGeneration)) {
                    return@safeCollect
                }
                val port = ports(event.device) ?: return@safeCollect
                if (activePhysicalPorts[event.device.id]?.port != port) return@safeCollect
                if (event.sequence <= cutoff[port]) return@safeCollect
                val bindings = if (sessionDefaults) emptyMap() else bindingLookup(event.device)
                if (PadActions.mapped(bindings)) {
                    translate(port, bindings) { pad -> pad.motion { calibratedAxis(event, it) } }
                    return@safeCollect
                }
                sendStickMotions(event, port)
                val customized =
                    !sessionDefaults &&
                        inputDeviceManager.hasCanonicalBinding(event.device, cartridge = destination)
                val digitalWii = digitalWiiTriggers(port)
                val axisMap = event.device.getInputClass().getAxesMap()
                val axes =
                    (if (digitalWii) axisMap + (MotionEvent.AXIS_GAS to KeyEvent.KEYCODE_BUTTON_R2) else axisMap)
                        .entries.filterNot { (axis, _) ->
                            hasNativeTriggers && !digitalWii &&
                                axis in
                                setOf(
                                    MotionEvent.AXIS_LTRIGGER,
                                    MotionEvent.AXIS_RTRIGGER,
                                    MotionEvent.AXIS_BRAKE,
                                    MotionEvent.AXIS_GAS,
                                )
                        }
                val next =
                    axes.filter { (axis, _) -> calibratedAxis(event, axis) > 0.5f }
                        .map { (_, button) ->
                            val mapped = bindings[InputKey(button)]?.keyCode
                            val standard = mapped?.takeUnless { it == KeyEvent.KEYCODE_UNKNOWN } ?: button
                            if (customized) standard else motionTarget(port, button, standard)
                        }.toSet()
                val view = retroGameView.retroGameView ?: return@safeCollect

                fun forward(
                    code: Int,
                    action: Int,
                ) {
                    val source = "axis:$port:$code"
                    val down = action == KeyEvent.ACTION_DOWN
                    val captured =
                        port == 0 &&
                            if (digitalWii) {
                                pivotArcHoldGate.setSource(code, source, down)
                            } else {
                                pivotArcHoldGate.setMotionArcAxisSource(code, source, down)
                            }
                    if (captured) return
                    view.sendKeyEvent(action, code, port)
                    retroGameView.onAcceptedMappedButton(
                        source = "axis:$port:$code",
                        mappedKey = code,
                        action = action,
                        port = port,
                    )
                }
                digital.update(port, next).forEach { edge ->
                    forward(edge.code, if (edge.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP)
                }
            }
    }

    private suspend fun initializeControllersConfigFlow() {
        try {
            retroGameView.waitRetroGameViewInitialized()
            val controllers = controllerConfigsManager.getControllerConfigs(system.id, systemCoreConfig, game)
            controllerConfigsState.value = controllers
        } catch (e: Exception) {
            Timber.e(e)
        }
    }
}

/** Play! uses RetroPad positions, while unmapped Android input uses the physical ABXY layout. */
internal fun physicalKeyForCore(
    core: CoreID,
    source: Int,
    configuredKey: Int?,
): Int {
    if (configuredKey != null) return configuredKey
    if (core != CoreID.PLAY_MODERN) return source
    return when (source) {
        KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B // Cross
        KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A // Circle
        KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y // Square
        KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X // Triangle
        else -> source
    }
}
