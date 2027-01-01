package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Intent
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.input.GamePadShortcutBindingActivity
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerInputProbe
import com.swordfish.lemuroid.app.shared.input.ControllerMappingDraft
import com.swordfish.lemuroid.app.shared.input.ControllerPortRegistry
import com.swordfish.lemuroid.app.shared.input.ControllerPressAssignment
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.MappingScope
import com.swordfish.lemuroid.app.shared.input.PadActions
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput
import com.swordfish.lemuroid.app.shared.input.RetroKey
import com.swordfish.lemuroid.app.shared.input.ShortcutBindingUpdater
import com.swordfish.lemuroid.app.shared.settings.GameShortcutType
import com.swordfish.touchinput.radial.settings.NativeControlIcon
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.NativeControlKind
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Capture and probe use the menu Activity; the paused gameplay dispatcher stays authoritative. */
@Composable
internal fun PhysicalControllerMappingPanel(
    inputDeviceManager: InputDeviceManager,
    inventory: NativeControlInventory?,
    controller: TouchControllerID? = inventory?.controller,
    vita: Boolean = false,
    runtimePort: ((InputDevice) -> Int?)? = null,
    cartridge: String? = null,
    portCapacity: Int = 16,
    outputLabel: (Int) -> String? = { null },
    perCartridge: Boolean = false,
    consoleDefault: Boolean = false,
    customised: Boolean = false,
    onUseDevice: () -> Unit = {},
    captureHatBindings: Boolean = true,
    pressAssignment: ControllerPressAssignment,
    captureTarget: Int?,
    mappingRevision: Int,
    generation: Int,
    draft: ControllerMappingDraft?,
    probe: ControllerInputProbe,
    probeRevision: Int,
    message: String?,
    onSelect: (InputDevice?) -> Unit,
    onCapture: (deviceId: Int, originalKey: Int) -> Unit,
    onCancel: () -> Unit,
    onReset: (Map<Int, Int>) -> Unit,
    onDraftChanged: () -> Unit,
    onUndo: () -> Unit,
    onDiscard: () -> Unit,
    onResolveConflict: () -> Unit,
    onSave: () -> Unit,
    guidedSwapPrompt: String? = null,
    onStartSwap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ownershipMessage by remember { mutableStateOf<String?>(null) }
    val enabled by remember(inputDeviceManager) {
        inputDeviceManager.getEnabledInputsObservable()
    }.collectAsState(emptyList())
    val ports by remember(inputDeviceManager, portCapacity) {
        inputDeviceManager.getGamePadsPortMapperObservable(ControllerPortRegistry(portCapacity))
    }.collectAsState({ _: InputDevice? -> null })
    val devices = enabled.filter(ControllerHardwareProfile::isGameplayPad)
    var selectedId by remember { mutableIntStateOf(-1) }
    val selected = devices.firstOrNull { it.id == selectedId } ?: devices.firstOrNull()
    var testing by remember(selected?.id) { mutableStateOf(false) }
    var showDiagnostics by remember(selected?.id) { mutableStateOf(false) }
    var sourceToEdit by remember(selected?.id) { mutableStateOf<Int?>(null) }
    var chooseDevice by remember { mutableStateOf(false) }
    var choosePort by remember { mutableStateOf(false) }
    var pendingPort by remember(selected?.id) { mutableStateOf<Int?>(null) }
    var helpOpen by remember(selected?.id) { mutableStateOf(false) }
    var showMappings by remember(selected?.id, perCartridge) { mutableStateOf(false) }
    var guidedIndex by remember(selected?.id, perCartridge) { mutableStateOf<Int?>(null) }

    fun physicalName(code: Int): String =
        com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(
            code,
            selected?.let(ControllerHardwareProfile::family) ?: ControllerHardwareProfile.Family.GENERIC,
        )
    LaunchedEffect(selected?.id, selected?.descriptor, generation) { onSelect(selected) }
    DisposableEffect(Unit) { onDispose { onSelect(null) } }
    // Revision reads expose the Activity-owned, non-Compose transaction and probe updates.
    val bindings = remember(draft, mappingRevision) { draft?.bindings.orEmpty() }
    val defaults =
        remember(selected?.id) {
            selected?.let { device ->
                inputDeviceManager.defaultBindings(device).mapKeys { it.key.keyCode }.mapValues { it.value.keyCode }
            }.orEmpty()
        }
    val targets = inventory?.controls?.flatMap { listOfNotNull(it.keyCode, it.pressCode) }?.toMutableSet()
    if (controller == TouchControllerID.PSP || inventory?.controls?.any { it.kind == NativeControlKind.DPAD } == true) {
        targets?.addAll(
            listOf(
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
            ),
        )
    }

    if (controller == TouchControllerID.GAMECUBE)targets?.add(104)

    fun targetName(code: Int): String {
        PadActions.specialLabel(controller, code)?.let { return it }
        PadActions.label(code)?.let { return it }
        if (vita && code == 104)return "Rear touch"
        if (vita && code == 105)return "Front touch"
        outputLabel(code)?.let { return it }
        val spec = inventory?.controls?.firstOrNull { it.keyCode == code }
        return when (spec?.icon) {
            NativeControlIcon.CROSS -> "Cross"
            NativeControlIcon.CIRCLE -> "Circle"
            NativeControlIcon.SQUARE -> "Square"
            NativeControlIcon.TRIANGLE -> "Triangle"
            else ->
                spec?.label ?: com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(code)
        }
    }
    val held = remember(probeRevision) { probe.held }
    val axes = remember(probeRevision) { probe.axes.toMap() }
    val observed = remember(probeRevision) { probe.observedKeys }
    val mappingKeys =
        InputDeviceManager.OUTPUT_KEYS.filter {
            it.keyCode != KeyEvent.KEYCODE_UNKNOWN && it.keyCode != KeyEvent.KEYCODE_BUTTON_MODE &&
                (targets == null || it.keyCode in targets) &&
                PadActions.supports(controller, it.keyCode, vita)
        } + PadActions.actions(controller).map { RetroKey(it) }

    Column {
        Text(
            "Physical controllers",
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        if (selected == null) {
            Text("Connect a game controller to play. Your remote can still open CARTDECK.")
            return@Column
        }
        val actualPort = if (runtimePort != null) runtimePort(selected) else ports(selected)
        val portLabel = actualPort?.let { "Player ${it + 1}" } ?: "Unassigned player port"
        val capturing = captureTarget != null || guidedSwapPrompt != null || pressAssignment.active
        val editing = draft?.dirty == true || draft?.conflict != null || capturing
        Text(selected.name, style = MaterialTheme.typography.titleMedium)
        Text("$portLabel · ${devices.size} connected", style = MaterialTheme.typography.bodySmall)
        Text(
            when {
                consoleDefault -> "Console default"
                perCartridge -> "This cartridge"
                else -> "Device default"
            } + if (perCartridge) (if (customised) " · Customised" else " · Inherited") else "",
            style = MaterialTheme.typography.bodySmall,
        )
        LaunchedEffect(pressAssignment.waiting, captureTarget) {
            if (pressAssignment.waiting || captureTarget != null) {
                kotlinx.coroutines.delay(15000)
                onCancel()
            }
        }
        if (pressAssignment.waiting) {
            Text("Press and release a physical button", style = MaterialTheme.typography.titleLarge)
            Text("Or move a stick or trigger and release it. Menu and Guide remain reserved.")
            if (!captureHatBindings) Text("Digital hat axes are test-only on this host.")
            GameMenuLink("Cancel capture", onClick = onCancel)
            return@Column
        }
        val detected = pressAssignment.source
        if (detected != null) {
            Text("Detected: ${physicalName(detected)}", style = MaterialTheme.typography.titleLarge)
            Text("Current action: ${targetName(PadActions.output(detected,bindings))}")
            Text("Choose an action", style = MaterialTheme.typography.titleMedium)
            GameMenuLink("Press another button") {
                onCancel()
                pressAssignment.start(selected.id)
            }
            GameMenuLink("Cancel assignment", onClick = onCancel)
            GameMenuLink("Clear input") {
                draft?.clearInput(detected)
                pressAssignment.clear()
                onDraftChanged()
            }
            GameMenuLink("Reset input to device default") {
                draft?.resetInput(detected, defaults)
                pressAssignment.clear()
                onDraftChanged()
            }
            mappingKeys.forEach { action ->
                val current = bindings[detected] == action.keyCode
                GameMenuLink(targetName(action.keyCode) + if (current) " · Current" else "") {
                    draft?.requestAssignment(detected, action.keyCode)
                    pressAssignment.clear()
                    onDraftChanged()
                }
            }
            return@Column
        }
        draft?.conflict?.let { (replacement, requested) ->
            val original = draft.bindings.entries.firstOrNull { it.value == requested }?.key
            val displaced = draft.bindings[replacement]
            Text("${physicalName(replacement)} → ${targetName(requested)}")
            if (original != null) {
                if (displaced == null) {
                    Text("${physicalName(original)} will be unassigned.")
                } else {
                    Text("${physicalName(original)} → ${targetName(displaced)}")
                }
                val triggers = setOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)
                if ((original in triggers) != (replacement in triggers)) {
                    Text("A digital button sends a full press. Variable trigger pressure may be lost.")
                }
            }
            GameMenuLink(if (displaced == null) "Confirm reassignment" else "Confirm Swap", onClick = onResolveConflict)
            GameMenuLink("Cancel swap", onClick = onCancel)
        }
        if (draft?.conflict == null) {
            Button(
                onClick = {
                    onCancel()
                    guidedIndex = null
                    pressAssignment.start(selected.id)
                },
                enabled = draft != null && !capturing && mappingKeys.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Map a button") }
            Text("Physical input → Game action", style = MaterialTheme.typography.titleSmall)
            Text("Move a stick or press a button, then choose its action.", style = MaterialTheme.typography.bodySmall)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("Test inputs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        held.joinToString(" + ") {
                            "${physicalName(it)} → ${targetName(PadActions.output(it,bindings))}"
                        }.ifEmpty { "Press a button to check its saved or draft action." },
                    )
                }
            }
            val normalized =
                com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.pad(selected.id)
                    ?.definition?.normalizePad == true
            val axes = selected.motionRanges.map { it.axis }.toSet()
            val sources = PadActions.sources(axes, normalized)
            val actions = PadActions.actions(controller)
            if (actions.isNotEmpty() && !capturing && draft != null) {
                if (PadActions.left.first() in actions && PadActions.left.first() !in sources && perCartridge) {
                    Text("For games that need a stick, try analogue movement on this cartridge.")
                }
                if (PadActions.left.first() in actions) {
                    GameMenuLink("Use D-pad as left stick") {
                        onReset(bindings + PadActions.dpad.zip(PadActions.left))
                    }
                }
                if (PadActions.right.first() in PadActions.actions(controller)) {
                    GameMenuLink("Use D-pad as right stick") {
                        onReset(bindings + PadActions.dpad.zip(PadActions.right))
                    }
                }
                if (controller == TouchControllerID.PSP && PadActions.dpad.any { bindings[it] in PadActions.left }) {
                    Text("To keep D-pad actions, use Map a button and assign L2 or R2 to a direction.")
                }
                GameMenuLink("Restore D-pad directions") {
                    onReset(bindings + PadActions.dpad.associateWith { it })
                }
            }
        }
        if (draft?.dirty == true && draft.conflict == null) {
            Text("Unsaved mapping changes", style = MaterialTheme.typography.titleMedium)
            val saved = draft.savedBindings
            val changes = (saved.keys + bindings.keys).filter { saved[it] != bindings[it] }
            for (key in changes) {
                Text("${physicalName(key)} → ${bindings[key]?.let(::targetName) ?: "Unassigned"}")
            }
            Button(onClick = onSave, enabled = !capturing, modifier = Modifier.fillMaxWidth()) {
                Text("Save mappings")
            }
            GameMenuLink("Undo", enabled = !capturing && draft.canUndo, onClick = onUndo)
            GameMenuLink("Discard changes", enabled = !capturing, onClick = onDiscard)
        }
        GameMenuLink("Choose controller (${devices.size} connected)", enabled = !editing) {
            chooseDevice = true
        }
        GameMenuLink("Assign player", enabled = !editing) { choosePort = true }
        if (editing) {
            Text("Save or discard your mapping changes before switching controller, player or scope.")
        }
        if (chooseDevice) {
            AlertDialog(
                onDismissRequest = { chooseDevice = false },
                title = { Text("Choose controller") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        devices.forEach { device ->
                            val port = if (runtimePort != null) runtimePort(device) else ports(device)
                            val assignment = port?.let { "Player ${it + 1}" } ?: "Unassigned"
                            val current = if (device.id == selected.id) " · Selected" else ""
                            GameMenuLink("${device.name} · $assignment$current") {
                                selectedId = device.id
                                chooseDevice = false
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { chooseDevice = false }) { Text("Close") } },
            )
        }
        if (choosePort) {
            AlertDialog(
                onDismissRequest = { choosePort = false },
                title = { Text("Assign player") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Choose a supported port. Assignment does not change save ownership.")
                        repeat(portCapacity.coerceIn(1, 16)) { port ->
                            val occupant = devices.firstOrNull { ports(it) == port }
                            val occupantLabel = occupant?.let { " · ${it.name}" }.orEmpty()
                            val currentLabel = if (actualPort == port) " · Current" else ""
                            val label = occupantLabel + currentLabel
                            GameMenuLink("Player ${port + 1}$label") {
                                pendingPort = port
                                choosePort = false
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { choosePort = false }) { Text("Cancel") } },
            )
        }
        pendingPort?.let { next ->
            AlertDialog(
                onDismissRequest = { pendingPort = null },
                title = { Text("Confirm player ${next + 1}") },
                text = {
                    Text(
                        "Assign ${selected.name} to this port? If occupied, the existing saved assignment " +
                            "may change. Actual engine attachment depends on its supported ports.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingPort = null
                        scope.launch {
                            ownershipMessage =
                                runCatching { inputDeviceManager.assignPlayerPort(selected, next) }
                                    .fold(
                                        { "Assignment saved; engine attachment remains capability-based." },
                                        { "Could not change assignment. Review current assignments." },
                                    )
                        }
                    }) { Text("Assign") }
                },
                dismissButton = { TextButton(onClick = { pendingPort = null }) { Text("Cancel") } },
            )
        }
        ownershipMessage?.let { Text(it) }
        if (devices.count { it.descriptor == selected.descriptor } > 1) {
            Text(
                "These devices report the same descriptor. Runtime IDs distinguish them in this session; " +
                    "reconnect identity needs verification before a persistent reassignment.",
            )
        }
        Text(
            ControllerHardwareProfile.family(selected).name.lowercase().replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.bodySmall,
        )
        val hardware =
            remember(selected.id, selected.descriptor) {
                PhysicalControllerInput.hardware(selected)
            }
        val clipPad =
            selected.let {
                com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.pad(it.id)?.definition?.normalizePad
            } == true
        val motionSources = PadActions.sources(hardware.ranges.keys, clipPad)
        val availableInputs =
            (hardware.keys + observed + motionSources)
                .filter { ControllerHardwareProfile.bindable(it) || it in PadActions.sticks }.toSet()
        if (clipPad && !testing) PhysicalProfilePanel(selected, inputDeviceManager.profiles)
        ControllerMappingVisual(
            clipPad = clipPad,
            family = hardware.family,
            available =
            availableInputs,
            held = held,
            bindings = bindings,
            targetName = ::targetName,
            enabled = draft != null && !capturing && draft.conflict == null,
            onSelect = { sourceToEdit = it },
        )
        GameMenuLink(if (showMappings) "Hide current mappings" else "View current mappings", enabled = !capturing) {
            showMappings = !showMappings
        }
        if (showMappings) {
            Text("Physical input → Console action", style = MaterialTheme.typography.titleMedium)
            for (source in availableInputs) {
                val target = PadActions.output(source, bindings)
                GameMenuLink("${physicalName(source)} → ${targetName(target)}", enabled = !capturing) {
                    sourceToEdit = source
                }
            }
            Text("Numbered buttons use the names reported by Android. Press one in Test buttons to identify it.")
            Text("Capture a physical input → Console action", style = MaterialTheme.typography.titleMedium)
        }
        if (showMappings) {
            mappingKeys.forEach { original ->
                val source = bindings.entries.firstOrNull { it.value == original.keyCode }?.key
                GameMenuLink(
                    "Map · ${source?.let(::physicalName) ?: "Unassigned"} → ${targetName(original.keyCode)}" +
                        if (source in held) " ● pressed" else "",
                    enabled = !capturing && draft?.conflict == null,
                ) {
                    onCapture(selected.id, original.keyCode)
                }
            }
        }
        GameMenuLink(if (testing) "Close input tester" else "Test buttons, sticks and triggers") { testing = !testing }
        if (testing) {
            GameMenuLink(if (showDiagnostics) "Hide raw input details" else "Advanced input details") {
                showDiagnostics = !showDiagnostics
            }
            if (showDiagnostics) {
                Text("Device identity: ${selected.descriptor}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "VID ${hardware.vendor} · PID ${hardware.product} · sources ${hardware.sources}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Reported buttons: ${hardware.keys.joinToString { physicalName(it) }}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (hardware.family in
                setOf(
                    ControllerHardwareProfile.Family.GENERIC,
                    ControllerHardwareProfile.Family.UNKNOWN,
                )
            ) {
                Text("Unknown layout: verify physical positions in the live tester before saving a Custom map.")
            }
            val normalized = remember(probeRevision) { probe.physical.values }
            normalized.forEach { (control, value) ->
                Text("${control.name}: ${"%.2f".format(value)}", style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.LinearProgressIndicator(
                    progress = {
                        if (control.name.contains("STICK") && !control.name.endsWith("PRESS")) {
                            (value + 1f) / 2f
                        } else {
                            value.coerceIn(0f, 1f)
                        }
                    },
                )
            }
            Text("Press a physical button to see its mapped output. Select a mapping to change it.")
        }
        if (testing) {
            val extra =
                (hardware.keys + observed + if (clipPad) (19..22).toList() else emptyList()).filter {
                    it in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16
                }
            for (code in extra) {
                GameMenuLink("Edit ${physicalName(code)}", enabled = !capturing && draft != null) {
                    sourceToEdit = code
                }
            }
            Text("Paddles that repeat another button cannot be assigned independently.")
        }
        sourceToEdit?.let { source ->
            AlertDialog(
                onDismissRequest = { sourceToEdit = null },
                title = { Text("Map ${physicalName(source)}") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        GameMenuLink("Clear input") {
                            draft?.clearInput(source)
                            sourceToEdit = null
                            onDraftChanged()
                        }
                        GameMenuLink("Reset input to device default") {
                            draft?.resetInput(source, defaults)
                            sourceToEdit = null
                            onDraftChanged()
                        }
                        for (key in mappingKeys) {
                            GameMenuLink(targetName(key.keyCode)) {
                                draft?.requestAssignment(source, key.keyCode)
                                sourceToEdit = null
                                onDraftChanged()
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { sourceToEdit = null }) { Text("Cancel") } },
            )
        }
        if (testing && showDiagnostics) {
            GameMenuLink("Configure universal menu shortcut", enabled = draft?.dirty != true) {
                context.startActivity(
                    Intent(context, GamePadShortcutBindingActivity::class.java)
                        .putExtra(ShortcutBindingUpdater.REQUEST_DEVICE, selected)
                        .putExtra(ShortcutBindingUpdater.REQUEST_SHORTCUT_TYPE, GameShortcutType.MENU.name),
                )
            }
            GameMenuLink("Configure screenshot shortcut", enabled = draft?.dirty != true) {
                context.startActivity(
                    Intent(context, GamePadShortcutBindingActivity::class.java)
                        .putExtra(ShortcutBindingUpdater.REQUEST_DEVICE, selected)
                        .putExtra(ShortcutBindingUpdater.REQUEST_SHORTCUT_TYPE, GameShortcutType.SCREENSHOT.name),
                )
            }
        }
        GameMenuLink(if (helpOpen) "Hide mapping help" else "Mapping help") { helpOpen = !helpOpen }
        if (helpOpen) {
            Text(
                "Default: L3 + R3, or Select + Start on pads without stick presses. " +
                    "Use two stick, shoulder, Start or Select buttons. Guide delivery depends on Android.",
            )
            Text("Console Authentic preserves the original console controls.")
            Text("Select Map a button, press and release it, then choose its console action.")
        }
        if (testing) {
            ControllerCalibrationPanel(inputDeviceManager, selected, probe)
            val longHeld by produceState(emptySet<Int>(), selected.id) {
                while (true) {
                    value = probe.heldLongerThan(10_000)
                    delay(500)
                }
            }
            if (longHeld.isNotEmpty()) {
                Text(
                    "Held over 10 seconds: ${longHeld.joinToString { physicalName(it) }}. " +
                        "Release the controls; check for a stuck input if the indicator remains active.",
                )
            }
            if (probe.repeatedKeys.isNotEmpty()) {
                Text(
                    "Repeated held-button events detected; holding navigation can be normal.",
                )
            }
        }
        GameMenuLink("Restore previous saved mapping", enabled = !editing) {
            scope.launch {
                ownershipMessage =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            inputDeviceManager.profiles.restorePrevious(
                                selected.descriptor,
                                if (perCartridge) cartridge else null,
                            )
                        }
                            .fold(
                                { "Previous mapping restored." },
                                { "No readable previous mapping; current profile retained." },
                            )
                    }
                onSelect(selected)
            }
        }
        val modeName = if (bindings == defaults) "Console Authentic" else "Custom"
        val modeStatus = if (draft?.dirty == true) " (unsaved)" else ""
        Text("Mode: $modeName$modeStatus")
        if (cartridge != null) {
            GameMenuLink(
                if (consoleDefault)"Reset to device defaults" else "Reset cartridge to console defaults",
                enabled = !editing && customised,
                onClick = onUseDevice,
            )
        }
        if (showMappings && draft != null && !capturing && draft.conflict == null) {
            for ((first, second) in listOf(
                KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X to KeyEvent.KEYCODE_BUTTON_Y,
            )) {
                if (first in bindings && second in bindings && bindings[first] != bindings[second]) {
                    GameMenuLink(if (first == KeyEvent.KEYCODE_BUTTON_A)"Swap A / B" else "Swap X / Y") {
                        onReset(
                            bindings +
                                mapOf(first to bindings.getValue(second), second to bindings.getValue(first)),
                        )
                    }
                }
            }
        }
        if (testing) {
            val active = held + probe.directions.filterValues { it > .4f }.keys
            Text(
                active.joinToString(" · ") { "${physicalName(it)} → ${targetName(PadActions.output(it,bindings))}" }
                    .ifEmpty { "No input held" },
            )
            val result = probe.preview(bindings)

            fun coordinate(
                x: Float,
                y: Float,
            ) = "${(x * 100).toInt()}%, ${(y * 100).toInt()}%"
            if (PadActions.left.first() in PadActions.actions(controller)) {
                Text("Left stick · " + coordinate(result.lx, result.ly))
            }
            if (PadActions.right.first() in PadActions.actions(controller)) {
                Text(
                    "Right stick · " + coordinate(result.rx, result.ry),
                )
            }
            Text("Buttons · " + result.buttons.joinToString { targetName(it) }.ifEmpty { "None" })
            Text("Input test: ${probe.lastEvent}")
            Text("Held / simultaneous chord: ${held.joinToString(" + ") { physicalName(it) }.ifEmpty { "None" }}")
            if (showDiagnostics) {
                axes.forEach { (axis, range) ->
                    val axisName = MotionEvent.axisToString(axis)
                    Text(
                        "$axisName: ${range.value} · min ${range.minimum} · max ${range.maximum}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(
                "Axes show neutral, range and DPAD diagonals. Analog triggers and digital L2/R2 " +
                    "are shown independently. " +
                    (
                        if (captureHatBindings) {
                            "DPAD hats can be captured. "
                        } else {
                            "DPAD hats are test-only in this native host. "
                        }
                    ) +
                    "Move a stick or squeeze a trigger to test the assigned action.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (captureTarget != null) {
            Text(
                "Press and release one physical button for ${targetName(captureTarget)}. " +
                    "Menu exits; Back cancels.",
            )
            GameMenuLink("Cancel capture", onClick = onCancel)
        }
        if (guidedSwapPrompt != null) {
            Text(guidedSwapPrompt)
            GameMenuLink("Cancel capture", onClick = onCancel)
        } else if (onStartSwap != null && draft != null && draft.conflict == null && captureTarget == null) {
            GameMenuLink("Swap two buttons", onClick = onStartSwap)
        }
        message?.let { Text(it) }
        val step = guidedIndex
        if (step == null && showMappings) {
            GameMenuLink("Start guided mapping", enabled = !editing && mappingKeys.isNotEmpty()) {
                guidedIndex = 0
                onCapture(selected.id, mappingKeys.first().keyCode)
            }
        } else if (step != null) {
            Text("Mapping ${step + 1} of ${mappingKeys.size}")
            GameMenuLink(
                if (step + 1 < mappingKeys.size) "Next button" else "Finish guided mapping",
                enabled = !capturing && draft?.conflict == null,
            ) {
                val next = mappingKeys.getOrNull(step + 1)
                if (next == null) {
                    guidedIndex = null
                } else {
                    guidedIndex = step + 1
                    onCapture(selected.id, next.keyCode)
                }
            }
            if (step > 0) {
                GameMenuLink("Previous button") {
                    onCancel()
                    guidedIndex = step - 1
                    onCapture(selected.id, mappingKeys[step - 1].keyCode)
                }
            }
            if (capturing) {
                GameMenuLink("Skip this button") {
                    onCancel()
                    val next = mappingKeys.getOrNull(step + 1)
                    guidedIndex = if (next == null) null else step + 1
                    if (next != null) onCapture(selected.id, next.keyCode)
                }
            }
            GameMenuLink("Exit guided mapping") {
                onCancel()
                guidedIndex = null
            }
        }
        Text("Profile tools", style = MaterialTheme.typography.titleMedium)
        if (draft != null) {
            ControllerMappingTemplatesPanel(
                scope =
                    if (consoleDefault) {
                        MappingScope.CONSOLE_DEFAULT
                    } else if (perCartridge) {
                        MappingScope.CARTRIDGE_OVERRIDE
                    } else {
                        MappingScope.PHYSICAL_DEVICE_DEFAULT
                    },
                saved = draft.savedBindings,
                current = bindings,
                available = availableInputs,
                targets = mappingKeys.map { it.keyCode }.toSet(),
                enabled = !editing && draft.conflict == null,
                onPreview = onReset,
            )
        }
        GameMenuLink("Preview automatic mapping", enabled = !capturing && draft?.conflict == null) {
            val proposal =
                defaults.filter { (source, target) ->
                    (source in hardware.keys || source in observed) &&
                        (targets == null || target in targets || target == KeyEvent.KEYCODE_BUTTON_MODE)
                }
            onReset(bindings + proposal)
        }
        GameMenuLink("Restore saved profile / discard edits", onClick = onDiscard)
    }
}

private fun physicalName(code: Int): String = com.swordfish.lemuroid.app.shared.input.ControllerLabels.input(code)
