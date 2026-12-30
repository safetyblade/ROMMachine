package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Context
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.swordfish.lemuroid.app.shared.game.xbox.XboxPadState
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.ControllerChordGate
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerHatEdges
import com.swordfish.lemuroid.app.shared.input.ControllerInputProbe
import com.swordfish.lemuroid.app.shared.input.ControllerMappingDraft
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.ControllerPressAssignment
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.InputKey
import com.swordfish.lemuroid.app.shared.input.MappingDestination
import com.swordfish.lemuroid.app.shared.input.NativeControllerKeyMapping
import com.swordfish.lemuroid.app.shared.input.PadActions
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.input.RetroKey
import com.swordfish.lemuroid.app.shared.input.VirtualPad
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.app.shared.settings.GameShortcut
import com.swordfish.lemuroid.app.shared.settings.GameShortcutType
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.TouchControllerID
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Menu-local configuration and observation. Hosts retain all gameplay event and JNI dispatch ownership. */
internal class NativeControllerMappingSession(
    private val context: Context,
    private val scope: CoroutineScope,
    controller: TouchControllerID?,
    cartridge: String? = null,
    private val runtime: Boolean = true,
    private val portCapacity: Int = 1,
    private val legacyBindings: ((InputDevice, Boolean) -> Map<Int, Int>?)? = null,
    private val clearLegacyOverride: ((InputDevice) -> Unit)? = null,
    private val console: String? = null,
    private val playerPort: (InputDevice) -> Int?,
) {
    private val cartridge =
        if (console != null) {
            MappingDestination.key(
                context,
                console,
                cartridge,
            )
        } else {
            cartridge
        }
    private var customised by mutableStateOf(false)
    private var controller by mutableStateOf(controller)

    fun updateController(value: TouchControllerID?) {
        if (controller != value) {
            cancelCapture()
            controller = value
        }
    }

    private val manager = InputDeviceManager(context, Lazy { SharedPreferencesHelper.getSharedPreferences(context) })
    private var perCartridge by mutableStateOf(this.cartridge != null)
    private var bindingJob: Job? = null
    private var liveBindings: (InputDevice?) -> Map<InputKey, RetroKey> = { emptyMap() }
    private var referenceBindings by mutableStateOf(liveBindings)
    private var selected: InputDevice? = null
    private var enabledIds: Set<Int>? = null
    private val heldOutputs = NativeControllerKeyMapping.HeldOutputs()
    private var captureAxis: Int? = null
    private var draft by mutableStateOf<ControllerMappingDraft?>(null)
    private var pending by mutableStateOf<Int?>(null)
    private var guidedSwap by mutableStateOf(false)
    private var swapFirst by mutableStateOf<Int?>(null)
    private var revision by mutableIntStateOf(0)
    private var generation by mutableIntStateOf(0)
    private var probeRevision by mutableIntStateOf(0)
    private var message by mutableStateOf<String?>(null)
    private val probe = ControllerInputProbe()
    private val captureEdge = ControllerMenuEdge()
    private val pressAssignment = ControllerPressAssignment()
    private val backEdge = ControllerMenuEdge()
    private val hats = ControllerHatEdges()
    private val captureChord = ControllerChordGate()
    private val chord = ControllerChordGate()
    private var shortcuts = emptyMap<InputDevice, List<GameShortcut>>()
    private var replaying = false

    fun shortcut(
        event: KeyEvent,
        invoke: () -> Unit,
        replay: (KeyEvent) -> Boolean,
        capture: () -> Unit = {},
    ): Boolean {
        val gameplayPad = event.device?.let(ControllerHardwareProfile::isGameplayPad) == true
        if (pending != null || guidedSwap || pressAssignment.active || replaying || !gameplayPad) return false
        val keys =
            shortcuts[event.device]?.firstOrNull {
                it.type == GameShortcutType.MENU
            }?.keys ?: setOf(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR)
        val captureKeys =
            shortcuts[event.device]?.firstOrNull { it.type == GameShortcutType.SCREENSHOT }?.keys.orEmpty()
        val screenshot =
            event.keyCode in captureKeys && captureKeys.none { it in keys } &&
                acceptsDevice(event.device, event.deviceId)
        val gate = if (screenshot) captureChord else chord
        val decision =
            gate.route(
                event.deviceId,
                event.keyCode,
                event.action == KeyEvent.ACTION_DOWN,
                if (screenshot) captureKeys else keys,
                event.isCanceled,
            )
        if (!screenshot && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            AdaptiveControllers.timedShortcut(event.deviceId, keys)
        ) {
            gate.pendingHold(event.deviceId, event.keyCode)?.let { pending ->
                val held = KeyEvent(event)
                scope.launch {
                    kotlinx.coroutines.delay(160)
                    if (pending()) {
                        replaying = true
                        try {
                            replay(held)
                        } finally {
                            replaying = false
                        }
                    }
                }
            }
        }
        if (decision.invoke) {
            if (screenshot) capture() else invoke()
        }
        replaying = true
        try {
            decision.replay.forEach {
                replay(
                    KeyEvent(
                        event.downTime, event.eventTime,
                        if (it.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                        it.key, 0, event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
                    ),
                )
            }
        } finally {
            replaying = false
        }
        return decision.consumed
    }

    fun start() {
        bindingJob?.cancel()
        generation++
        bindingJob =
            scope.launch {
                combine(
                    manager.getInputBindingsObservable(cartridge),
                    manager.getEnabledInputsObservable(),
                    manager.getGameShortcutsObservable(),
                ) { bindings, devices, combos ->
                    Triple(bindings, devices.map { it.id }.toSet(), combos)
                }.collect { (bindings, ids, combos) ->
                    shortcuts = combos
                    liveBindings = bindings
                    referenceBindings = bindings
                    enabledIds = ids
                    if (selected != null && selected?.id !in ids) select(null)
                }
            }
    }

    fun stop() {
        bindingJob?.cancel()
        bindingJob = null
        captureChord.clear()
        chord.clear()
        virtual.clear()
        navigationHats.clear()
        liveBindings = { emptyMap() }
        referenceBindings = liveBindings
        enabledIds = null
        discard()
        selected = null
        draft = null
        hats.clear()
    }

    fun retainDevices(ids: Set<Int>) {
        virtual.keys.retainAll(ids)
        navigationHats.keys.retainAll(ids)
        chord.retainDevices(ids)
        captureChord.retainDevices(ids)
        heldOutputs.retainDevices(ids)
        captureEdge.retainDevices(ids)
        backEdge.retainDevices(ids)
        if (selected?.id !in ids) select(null)
    }

    private fun acceptsDevice(
        device: InputDevice?,
        id: Int,
    ): Boolean =
        if (device == null || !ControllerHardwareProfile.isGameplayPad(device)) {
            true
        } else {
            enabledIds?.contains(id) != false && playerPort(device) != null
        }

    fun axis(
        event: MotionEvent,
        code: Int,
    ): Float = manager.calibratedAxis(event, code)

    fun hasDeviceBinding(device: InputDevice?): Boolean = manager.hasCanonicalBinding(device)

    fun hasCanonicalBinding(
        device: InputDevice?,
        cartridgeOnly: Boolean = false,
    ): Boolean = manager.hasCanonicalBinding(device, cartridgeOnly, cartridge)

    fun acceptsGameplay(event: KeyEvent): Boolean = acceptsDevice(event.device, event.deviceId)

    fun acceptsMotion(event: MotionEvent): Boolean =
        event.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
            event.actionMasked == MotionEvent.ACTION_MOVE &&
            event.device?.let { device ->
                ControllerHardwareProfile.isGameplayPad(device) && acceptsDevice(device, event.deviceId)
            } == true

    // A reference lookup must never change the held-button transaction.
    fun referenceKey(
        device: InputDevice,
        source: Int,
    ): Int {
        val lookup = referenceBindings
        return NativeControllerKeyMapping.output(source, lookup(device)[InputKey(source)]?.keyCode)
    }

    fun gameplayKey(event: KeyEvent): Int {
        // A previous menu binding must not close the editor while learning its replacement.
        if (pending != null || guidedSwap || pressAssignment.active) return event.keyCode
        val source = ControllerHardwareProfile.normalizeBindableKey(event)
        return heldOutputs.key(
            event.deviceId,
            source,
            event.action == KeyEvent.ACTION_DOWN,
            liveBindings(event.device)[InputKey(source)]?.keyCode,
        )
    }

    private val virtual = mutableMapOf<Int, VirtualPad>()

    fun translate(
        event: InputEvent,
        destination: XboxPadState,
    ): Boolean {
        val frame = translate(event, true) { key, down -> destination.key(key, down) } ?: return false
        destination.motion(frame::axis)
        return true
    }

    fun translate(
        event: InputEvent,
        pressure: Boolean,
        emit: (Int, Boolean) -> Unit,
    ): VirtualPad.Frame? {
        val bindings = liveBindings(event.device)
        if (!PadActions.mapped(bindings))return null
        val pad = virtual.getOrPut(event.deviceId) { VirtualPad() }
        val previous = pad.current
        when (event) {
            is KeyEvent ->
                pad.key(
                    ControllerHardwareProfile.normalizeBindableKey(event),
                    !event.isCanceled && event.action == KeyEvent.ACTION_DOWN,
                )
            is MotionEvent -> {
                val ranges = PhysicalControllerInput.eventRanges(event)
                val profile = manager.calibration(event.device)
                pad.motion { code ->
                    PhysicalControllerInput.sampleAxis({ event.getAxisValue(it) }, ranges, code, profile)
                }
            }
        }
        val next =
            pad.resolve(pressure) { source ->
                val target = bindings[InputKey(source)]?.keyCode
                if (target != null && target < 0)target else NativeControllerKeyMapping.output(source, target)
            }
        next.edges(previous, emit)
        return next
    }

    fun cancelInput() {
        virtual.clear()
        heldOutputs.clear()
        cancelCapture()
    }

    private fun cancelCapture() {
        captureAxis = null
        pressAssignment.clear()
        pending = null
        guidedSwap = false
        swapFirst = null
        captureEdge.clear()
        backEdge.clear()
        probe.clear()
        probeRevision++
    }

    fun discard() {
        cancelInput()
        draft?.cancel()
        revision++
    }

    private fun select(device: InputDevice?) {
        discard()
        selected = device
        draft = null
        hats.clear()
        if (device != null) {
            scope.launch {
                val bindings = manager.getCurrentBindings(device, if (perCartridge) cartridge else null)
                if (selected?.id == device.id) {
                    customised = manager.hasCanonicalBinding(device, true, cartridge)
                    val inherited =
                        if (!manager.hasCanonicalBinding(
                                device,
                                cartridgeOnly = perCartridge,
                                cartridge = if (perCartridge) cartridge else null,
                            )
                        ) {
                            legacyBindings?.invoke(device, perCartridge)
                        } else {
                            null
                        }
                    draft =
                        ControllerMappingDraft(
                            (
                                if (AdaptiveControllers.pad(device.id)?.definition?.normalizePad == true) {
                                    (19..22).associateWith { it }
                                } else {
                                    emptyMap()
                                }
                            ) + (inherited ?: bindings.mapKeys { it.key.keyCode }.mapValues { it.value.keyCode }),
                        )
                }
            }
        }
    }

    /** Called only by the host while its menu is open. Menu/Guide remains intercepted by that host. */
    fun captureKey(event: KeyEvent): Boolean {
        if (event.isCanceled) {
            cancelCapture()
            return true
        }
        val selectedGamepadBack =
            event.deviceId == selected?.id && ControllerHardwareProfile.isGamepadBack(event)
        if ((pending != null || guidedSwap || pressAssignment.active) &&
            event.keyCode == KeyEvent.KEYCODE_BACK &&
            !selectedGamepadBack
        ) {
            if (backEdge.handle(event)) cancelCapture()
            return true
        }
        if (event.deviceId == selected?.id) {
            val mappedKey = ControllerHardwareProfile.normalizeBindableKey(event)
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                probe.key(mappedKey, event.action == KeyEvent.ACTION_DOWN)
                probeRevision++
            }
            if (pressAssignment.capture(event)) {
                if (!pressAssignment.waiting)captureAxis = null
                return true
            }
            if (guidedSwap && managerKey(mappedKey) && captureEdge.handle(event)) {
                val first = swapFirst
                if (first == null) {
                    if (draft?.bindings?.containsKey(mappedKey) == true) {
                        swapFirst = mappedKey
                    } else {
                        message = "Choose a button with a mapped action first."
                    }
                } else if (draft?.requestSwap(first, mappedKey) == true) {
                    guidedSwap = false
                    swapFirst = null
                    message = null
                    revision++
                } else {
                    message = "Choose a different physical button."
                }
                return true
            }
            val target = pending
            if (target != null && managerKey(mappedKey) && captureEdge.handle(event)) {
                captureAxis = null
                draft?.assign(mappedKey, target)
                pending = null
                revision++
                return true
            }
            // Consume Select/Back emitted by the selected gamepad so probing or mapping Select
            // never leaks into Android back navigation and exits the mapping panel.
            if (selectedGamepadBack) return true
        }
        return pressAssignment.capture(event) || pending != null || guidedSwap
    }

    private val navigationHats = mutableMapOf<Int, ControllerHatEdges>()

    fun observeMotion(event: MotionEvent) {
        if (event.deviceId == selected?.id) {
            probe.motion(event, manager.calibration(event.device))
            event.device?.motionRanges?.forEach { probe.axis(it.axis, event.getAxisValue(it.axis)) }
            hats.update(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
                .forEach { (code, down) -> probe.key(code, down) }
            probeRevision++
        }
        val assigning = pending != null || guidedSwap || pressAssignment.waiting
        if (assigning && !guidedSwap && event.deviceId == selected?.id) {
            val value = captureAxis
            if (value == null) {
                captureAxis = probe.directions.entries.firstOrNull { it.value >= .65f }?.key
                captureAxis?.let { pressAssignment.captureHat(event.deviceId, it, true) }
            } else if ((probe.directions[value] ?: 0f) < .35f) {
                pressAssignment.captureHat(event.deviceId, value, false)
                pending?.let {
                    draft?.assign(value, it)
                    pending = null
                    revision++
                }
                captureAxis = null
                navigationHats.remove(event.deviceId)
            }
            return
        }
        val normalized = AdaptiveControllers.pad(event.deviceId)?.definition?.normalizePad == true
        navigationHats.getOrPut(event.deviceId) { ControllerHatEdges() }
            .navigation(
                event.getAxisValue(MotionEvent.AXIS_HAT_X),
                event.getAxisValue(MotionEvent.AXIS_HAT_Y),
                event.getAxisValue(MotionEvent.AXIS_X),
                event.getAxisValue(MotionEvent.AXIS_Y),
            )
            .forEach { (code, down) ->
                if (assigning) {
                    if (normalized && event.deviceId == selected?.id) {
                        captureKey(
                            KeyEvent(
                                event.downTime, event.eventTime,
                                if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                code, 0, 0, event.deviceId, 0, 0, InputDevice.SOURCE_GAMEPAD,
                            ),
                        )
                    }
                } else {
                    (context as? android.app.Activity)?.window?.superDispatchKeyEvent(
                        KeyEvent(
                            event.downTime, event.eventTime,
                            if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                            code, 0, 0, event.deviceId, 0, 0, InputDevice.SOURCE_DPAD,
                        ),
                    )
                }
            }
    }

    @Composable
    fun Panel() {
        PhysicalControllerMappingPanel(
            inputDeviceManager = manager,
            inventory = controller?.let(NativeControlInventory::forHoldTray),
            controller = controller,
            vita = console == "vita",
            cartridge = cartridge,
            portCapacity = portCapacity,
            outputLabel = { code ->
                val native = NativeControllerKeyMapping.output(code, code)
                when (controller) {
                    TouchControllerID.XBOX ->
                        com.swordfish.lemuroid.app.shared.input.ControllerLabels.xboxOutput(
                            native,
                        )
                    TouchControllerID.XBOX360 ->
                        com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(
                            native,
                            ControllerHardwareProfile.Family.XBOX,
                        )
                    null -> com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(native)
                    TouchControllerID.WII_NUNCHUK ->
                        when (code) {
                            KeyEvent.KEYCODE_BUTTON_A -> "Remote A"
                            KeyEvent.KEYCODE_BUTTON_B -> "Remote B"
                            KeyEvent.KEYCODE_BUTTON_X -> "Nunchuk C"
                            KeyEvent.KEYCODE_BUTTON_Y -> "Nunchuk Z"
                            KeyEvent.KEYCODE_BUTTON_L1 -> "Remote −"
                            KeyEvent.KEYCODE_BUTTON_R1 -> "Remote +"
                            KeyEvent.KEYCODE_BUTTON_L2 -> "Shake Nunchuk"
                            KeyEvent.KEYCODE_BUTTON_R2 -> "Shake Remote"
                            KeyEvent.KEYCODE_BUTTON_START -> "Remote 1"
                            KeyEvent.KEYCODE_BUTTON_SELECT -> "Remote 2"
                            else -> null
                        }
                    TouchControllerID.WII_CLASSIC ->
                        com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(
                            native,
                            ControllerHardwareProfile.Family.XBOX,
                        )
                    else -> null
                }
            },
            perCartridge = perCartridge,
            consoleDefault = console != null && this.cartridge?.endsWith("|") == true, customised = customised,
            onUseDevice = {
                val device = selected
                if (device != null && cartridge != null) {
                    scope.launch {
                        try {
                            draft?.savedBindings?.let {
                                manager.profiles.rememberPrevious(device.descriptor, cartridge, it)
                            }
                            manager.profiles.useDevice(device.descriptor, cartridge)
                            clearLegacyOverride?.invoke(device)
                            select(device)
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            message = "Could not fully restore device defaults. Review the current mapping."
                        }
                    }
                }
            },
            runtimePort = if (runtime) playerPort else null,
            captureHatBindings = true,
            pressAssignment = pressAssignment,
            captureTarget = pending,
            guidedSwapPrompt =
                if (guidedSwap) {
                    val first = swapFirst
                    if (first == null) {
                        "Press the physical button whose action you want to move."
                    } else {
                        val button = com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(first)
                        "$button selected. Press the replacement physical button."
                    }
                } else {
                    null
                },
            onStartSwap = {
                cancelCapture()
                draft?.cancelConflict()
                message = null
                guidedSwap = true
            },
            mappingRevision = revision,
            generation = generation,
            draft = draft,
            probe = probe,
            probeRevision = probeRevision,
            message = message,
            onSelect = ::select,
            onCapture = { _, target ->
                cancelCapture()
                pending = target
            },
            onCancel = {
                cancelCapture()
                draft?.cancelConflict()
                revision++
            },
            onReset = { proposal ->
                cancelCapture()
                draft?.reset(proposal)
                revision++
            },
            onDraftChanged = { revision++ },
            onUndo = {
                draft?.undo()
                revision++
            },
            onDiscard = ::discard,
            onResolveConflict = {
                draft?.resolveConflict()
                revision++
            },
            onSave = ::save,
        )
    }

    private fun save() {
        cancelCapture()
        val device = selected ?: return
        val transaction = draft ?: return
        if (transaction.conflict != null) return
        val reviewed = transaction.bindings.toMap()
        scope.launch {
            val live = InputDevice.getDevice(device.id)
            if (live == null || live.descriptor != device.descriptor || selected?.id != device.id) {
                select(null)
                return@launch
            }
            try {
                if (perCartridge && cartridge != null) {
                    manager.saveCartridgeBindings(live, cartridge, reviewed)
                    customised = true
                } else {
                    manager.saveDeviceBindings(
                        live,
                        reviewed.mapKeys { InputKey(it.key) }.mapValues { RetroKey(it.value) },
                    )
                }
                if (transaction.bindings == reviewed) transaction.saved()
                message = "Mappings saved. Resume or restart if the old layout persists."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                message = "Mappings were not saved. Try again."
            }
            revision++
        }
    }

    private fun managerKey(code: Int): Boolean = ControllerHardwareProfile.bindable(code)
}
