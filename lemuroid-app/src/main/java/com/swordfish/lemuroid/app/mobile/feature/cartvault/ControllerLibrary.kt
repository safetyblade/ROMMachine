package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.nativePreviewController
import com.swordfish.lemuroid.app.shared.input.ControllerHardwareProfile
import com.swordfish.lemuroid.app.shared.input.ControllerLabels
import com.swordfish.lemuroid.app.shared.input.ControllerMappingDraft
import com.swordfish.lemuroid.app.shared.input.ControllerProfileStore
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.MappingDestination
import com.swordfish.lemuroid.app.shared.input.PadActions
import com.swordfish.lemuroid.app.shared.input.SavedPads
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.metaSystemID
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.touchinput.radial.settings.NativeControlInventory
import com.swordfish.touchinput.radial.settings.TouchControllerID
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun consoleMatch(
    query: String,
    vararg labels: String,
): Boolean {
    fun clean(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
    val key =
        when (val term = clean(query)) {
            "ngc" -> "gc"
            "ps1" -> "psx"
            "x360" -> "xbox360"
            "dc" -> "dreamcast"
            else -> term
        }
    return labels.any {
        clean(it).contains(key) ||
            clean(it).replace("playstation", "ps").replace("nintendo", "n").replace("gamecube", "gc").contains(key)
    }
}

@Composable
private fun padManager(): InputDeviceManager {
    val context = LocalContext.current
    return remember(
        context,
    ) { InputDeviceManager(context, Lazy { SharedPreferencesHelper.getSharedPreferences(context) }) }
}

@Composable
internal fun ControllerLibrary(back: () -> Unit) {
    val context = LocalContext.current
    val manager = padManager()
    val attached by manager.getGamePadsObservable().collectAsState(emptyList())
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val excluded =
        remember(state) { com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore.open(context).load().excluded }
    val saved = remember(attached, state) { SavedPads(context).all() }
    var search by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf(false) }
    val systems =
        remember {
            GameSystem.all().filter {
                NativeGameSystems.active(it.id.dbname) &&
                    (
                        it.systemCoreConfigs.isNotEmpty() ||
                            nativePreviewController(it.id) != null
                    )
            }.sortedBy { context.getString(it.titleResId).lowercase() }
        }
    var mapped by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(saved, state) {
        if (state == Lifecycle.State.RESUMED) {
            mapped =
                withContext(Dispatchers.IO) {
                    systems.map { it.id.dbname }.filter { id ->
                        val key = MappingDestination.key(context, id, null)
                        saved.any {
                            runCatching { manager.profiles.hasOverride(it.descriptor, key) }.getOrDefault(false)
                        }
                    }.toSet()
                }
        }
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = back) { Text("‹ Back to CARTVAULT") }
        VaultSection("Controller Management")
        attached.forEach { connected ->
            com.swordfish.lemuroid.app.mobile.feature.gamemenu.PhysicalProfilePanel(connected, manager.profiles)
        }
        if (saved.isEmpty()) Text("Connect a controller once to save it for offline editing.")
        saved.forEach { pad ->
            val count = attached.count { it.descriptor == pad.descriptor }
            Text(
                pad.name + " · " + pad.descriptor.takeLast(6) + " · " +
                    when (count) {
                        0 -> "Disconnected"
                        1 -> "Connected"
                        else -> "Shared descriptor · editing locked"
                    },
            )
        }
        VaultSection("Console List")
        OutlinedTextField(search, {
            search = it
        }, Modifier.fillMaxWidth(), label = { Text("Search consoles or abbreviations") }, singleLine = true)
        OutlinedButton(onClick = {
            custom = !custom
        }) { Text(if (custom)"Customised · Show all" else "All consoles · Show customised") }
        val filtered =
            systems.filter {
                (
                    !custom ||
                        it.id.dbname in mapped
                ) &&
                    consoleMatch(
                        search, it.id.dbname, it.id.name,
                        context.getString(it.titleResId), context.getString(it.shortTitleResId),
                    )
            }
        if (filtered.isEmpty()) Text(if (custom)"No matching customised mappings" else "No matching consoles")
        filtered.forEach { system ->
            val id = system.id.dbname
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(system.metaSystemID().imageResId), null, Modifier.size(52.dp).padding(6.dp))
                SystemToolRow(
                    context.getString(system.titleResId),
                    (if (id in mapped)"Customised" else "Inherited") +
                        (if (id in excluded)" · Hidden on Shelf" else ""),
                ) {
                    context.startActivity(
                        Intent(
                            context,
                            ControllerSettingsActivity::class.java,
                        ).putExtra("cartdeck.console", id).putExtra("cartdeck.mapping_only", true),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConsoleEditor(
    system: GameSystem,
    controller: TouchControllerID?,
    capture: (((KeyEvent) -> Boolean)?) -> Unit,
    back: () -> Unit,
    motion: (((android.view.MotionEvent) -> Boolean)?) -> Unit = {},
) {
    val context = LocalContext.current
    val manager = padManager()
    val attached by manager.getGamePadsObservable().collectAsState(emptyList())
    val pads = remember(attached) { SavedPads(context).all() }
    val key = remember(system) { MappingDestination.key(context, system.id.dbname, null) }
    var descriptor by rememberSaveable { mutableStateOf<String?>(null) }
    val pad = pads.firstOrNull { it.descriptor == descriptor } ?: pads.firstOrNull()
    var dirty by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    BackHandler(dirty) { confirm = true }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = {
                if (dirty) confirm = true else back()
            }) { Text(if (confirm)"Discard changes and leave?" else "‹ Console List") }
            if (confirm) {
                Button(onClick = back) { Text("Discard and leave") }
                OutlinedButton(onClick = { confirm = false }) { Text("Keep editing") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(system.metaSystemID().imageResId), null, Modifier.size(60.dp))
                VaultSection(context.getString(system.titleResId) + " · Console default")
            }
            Text("Individual game overrides take priority. Edit those from the game menu.")
            if (pad == null) {
                Text("Connect a physical controller once to edit it offline.")
                return@Column
            }
            LaunchedEffect(pad.descriptor) { descriptor = pad.descriptor }
            pads.forEach { option ->
                OutlinedButton(enabled = !dirty, onClick = { descriptor = option.descriptor }) {
                    Text((if (option == pad)"✓ " else "") + option.name + " · " + option.descriptor.takeLast(6))
                }
            }
            androidx.compose.runtime.key(pad.descriptor) {
                PadBindings(
                    pad,
                    attached,
                    manager,
                    key,
                    controller,
                    capture,
                    motion,
                    { dirty = it },
                    { confirm = false },
                    dirty,
                )
            }
        }
    }
}

@Composable
private fun PadBindings(
    pad: com.swordfish.lemuroid.app.shared.input.SavedPad,
    attached: List<android.view.InputDevice>,
    manager: InputDeviceManager,
    key: String,
    controller: TouchControllerID?,
    capture: (((KeyEvent) -> Boolean)?) -> Unit,
    motion: (((android.view.MotionEvent) -> Boolean)?) -> Unit,
    markDirty: (Boolean) -> Unit,
    resetConfirm: () -> Unit,
    dirty: Boolean,
) {
    val id = pad.descriptor
    val live = attached.filter { it.descriptor == id }
    val device = live.singleOrNull()
    val clipPad =
        device?.let {
            com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.pad(it.id)?.definition?.normalizePad
        } == true
    val store = manager.profiles
    var version by remember { mutableIntStateOf(0) }
    val draft =
        remember(
            version,
        ) {
            runCatching {
                ControllerMappingDraft(
                    store.read(id, key).buttons ?: pad.fallback,
                )
            }.getOrNull()
        }
    if (draft == null) {
        Text("Saved controller unavailable. Existing settings retained.")
        return
    }
    val custom = remember(version) { store.hasOverride(id, key) }
    Text(
        (if (custom)"Customised" else "Inherited") + " · " +
            when (live.size) {
                0 -> "Offline"
                1 -> "Connected"
                else -> "Ambiguous controller identity · Disconnect duplicate before saving"
            },
    )
    var revision by remember { mutableIntStateOf(0) }
    var source by remember { mutableStateOf<Int?>(null) }
    var held by remember(device?.id) { mutableStateOf(emptySet<Int>()) }
    var selected by remember(device?.id) { mutableStateOf<Int?>(null) }
    var guided by remember(device?.id) { mutableStateOf(false) }
    var testing by remember(device?.id) { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val inventory = remember(controller) { controller?.let(NativeControlInventory::forHoldTray) }
    val buttons =
        remember(inventory) {
            InputDeviceManager.OUTPUT_KEYS.map { it.keyCode }.filter(
                ControllerHardwareProfile::bindable,
            ).distinct()
        }
    val actions =
        buttons.filter {
                code ->
            inventory == null ||
                code in 19..22 || (code == 104 && controller == TouchControllerID.GAMECUBE) ||
                inventory.controls.any {
                    it.keyCode == code ||
                        it.pressCode == code
                }
        }.ifEmpty { buttons }.filter {
            PadActions.supports(controller, it, key.contains("|vita|"))
        } + PadActions.actions(controller)
    val physicalAxes = PadActions.sources(device?.motionRanges.orEmpty().map { it.axis }.toSet(), clipPad)

    fun label(code: Int): String {
        PadActions.specialLabel(controller, code)?.let { return it }
        PadActions.label(code)?.let { return it }
        if (key.contains("|vita|") && code == 104)return "Rear touch"
        if (key.contains("|vita|") && code == 105)return "Front touch"
        val spec = inventory?.controls?.firstOrNull { it.keyCode == code }
        return when (spec?.icon?.name) {
            "CROSS" -> "Cross"
            "CIRCLE" -> "Circle"
            "SQUARE" -> "Square"
            "TRIANGLE" -> "Triangle"
            else -> spec?.label ?: ControllerLabels.input(code)
        }
    }

    fun physical(code: Int) = ControllerLabels.input(code, pad.family)

    fun advance() {
        selected = if (guided) actions.getOrNull(actions.indexOf(selected) + 1) else null
        if (selected == null) guided = false
        revision++
    }

    fun assign(code: Int) {
        if (draft.requestAssignment(code, selected ?: return)) advance() else revision++
    }
    var listening by remember(selected, device?.id) { mutableStateOf(false) }
    var armed by remember(listening) { mutableStateOf<Int?>(null) }
    androidx.activity.compose.BackHandler(listening || testing || selected != null) {
        if (listening) {
            listening = false
        } else {
            testing = false
            selected = null
            guided = false
        }
    }
    LaunchedEffect(listening, testing) {
        if (listening || testing) {
            kotlinx.coroutines.delay(if (listening)15000L else 30000L)
            listening = false
            testing = false
        }
    }
    val owner = LocalLifecycleOwner.current
    val life by owner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(life) {
        if (life != Lifecycle.State.RESUMED) {
            selected = null
            guided = false
            testing = false
        }
    }
    val probe = remember(device?.id) { com.swordfish.lemuroid.app.shared.input.ControllerInputProbe() }
    DisposableEffect(id) {
        onDispose {
            capture(null)
            motion(null)
        }
    }
    SideEffect {
        markDirty(draft.dirty || draft.conflict != null)
        motion { event ->
            if ((testing || listening) &&
                device != null &&
                event.deviceId == device.id &&
                event.device?.descriptor == id
            ) {
                probe.motion(event, manager.calibration(device))
                device.motionRanges.forEach { probe.axis(it.axis, event.getAxisValue(it.axis)) }
                if (listening) {
                    val code = armed
                    if (code == null) {
                        armed = probe.directions.entries.firstOrNull { it.value >= .65f }?.key
                    } else if ((probe.directions[code] ?: 0f) < .35f) {
                        listening = false
                        assign(code)
                    }
                } else {
                    message =
                        probe.directions.filterValues { it > .4f }.keys.joinToString(" · ") {
                            physical(it) + " → " + label(PadActions.output(it, draft.bindings))
                        }
                }
                true
            } else {
                false
            }
        }
        capture { event ->
            val code = ControllerHardwareProfile.normalizeBindableKey(event)
            if (device == null ||
                event.deviceId != device.id ||
                event.device?.descriptor != id ||
                !ControllerHardwareProfile.bindable(code) ||
                (!testing && !listening) ||
                draft.conflict != null
            ) {
                false
            } else {
                if (testing) {
                    held = if (event.action == KeyEvent.ACTION_UP) held - code else held + code
                    message = physical(code) + " → " + label(PadActions.output(code, draft.bindings))
                } else if (event.isCanceled) {
                    listening = false
                } else if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && armed == null) {
                    armed = code
                } else if (event.action == KeyEvent.ACTION_UP && code == armed) {
                    listening = false
                    assign(code)
                }
                true
            }
        }
    }
    if (message.isNotBlank()) Text(message)
    val bindings = remember(revision, version) { draft.bindings }

    fun commit(action: () -> Unit) {
        runCatching { action() }.onSuccess {
            version++
            message = "Controller mapping saved"
            selected = null
            guided = false
            testing = false
            resetConfirm()
        }.onFailure { message = "Could not apply mapping. Check the saved profile." }
    }
    if (draft.conflict != null) {
        val pair = draft.conflict!!
        Text("Reassign ${physical(pair.first)} to ${label(pair.second)} and swap conflicting bindings?")
        Button(onClick = {
            draft.resolveConflict()
            advance()
        }) { Text("Confirm swap") }
        OutlinedButton(onClick = {
            draft.cancelConflict()
            revision++
        }) { Text("Cancel swap") }
    } else if (source != null) {
        VaultSection("Choose console action for " + physical(source!!))
        OutlinedButton(onClick = { source = null }) { Text("Cancel") }
        OutlinedButton(onClick = {
            draft.clearInput(source!!)
            source = null
            revision++
        }) { Text("Clear input") }
        OutlinedButton(onClick = {
            draft.resetInput(source!!, pad.fallback)
            source = null
            revision++
        }) { Text("Reset input to device default") }
        actions.forEach { action ->
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                draft.requestAssignment(source!!, action)
                source = null
                revision++
            }) { Text(label(action)) }
        }
    } else if (selected != null) {
        VaultSection("Choose input for " + label(selected!!))
        if (device != null) {
            OutlinedButton(onClick = { listening = !listening }) {
                Text(if (listening)"Listening · Cancel" else "Listen for a button or direction")
            }
        }
        OutlinedButton(onClick = {
            selected = null
            guided = false
        }) { Text("Stop mapping") }
        val sources = buttons + physicalAxes + pad.available + bindings.keys.filter(ControllerHardwareProfile::bindable)
        sources.distinct().chunked(2).forEach {
                row ->
            Row {
                row.forEach {
                        code ->
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { assign(code) },
                    ) { Text(physical(code)) }
                }
            }
        }
    } else {
        Row {
            Button(enabled = draft.dirty && live.size <= 1, onClick = {
                commit { store.save(id, key, ControllerProfileStore.Profile(buttons = bindings)) }
            }) { Text("Save") }
            OutlinedButton(onClick = {
                version++
                resetConfirm()
            }) { Text("Discard") }
        }
        OutlinedButton(enabled = device != null, onClick = {
            testing = !testing
        }) { Text(if (testing)"Stop testing" else "Test controller") }
        if (testing && device != null) {
            com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerCalibrationPanel(
                manager,
                device,
                probe,
            )
        }
        OutlinedButton(onClick = {
            testing = false
            guided = true
            selected = actions.firstOrNull()
        }) { Text("Guided mapping") }
        com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerMappingVisual(
            clipPad = clipPad,
            family = pad.family,
            available =
                (pad.available + if (clipPad) (19..22).toList() else emptyList())
                    .filter(ControllerHardwareProfile::bindable).toSet(),
            held = held,
            bindings = bindings,
            targetName = ::label,
            enabled = !testing,
            onSelect = { source = it },
        )
        Row {
            listOf(96 to 97, 99 to 100).forEach { (a, b) ->
                if (a in bindings && b in bindings) {
                    OutlinedButton(onClick = {
                        draft.requestSwap(a, b)
                        revision++
                    }) { Text("Swap ${physical(a)}/${physical(b)}") }
                }
            }
        }
        if (PadActions.left.first() in actions) {
            OutlinedButton(onClick = {
                draft.reset(bindings + PadActions.dpad.zip(PadActions.left))
                revision++
            }) { Text("Use D-pad as left stick") }
        }
        physicalAxes.forEach { code ->
            SystemToolRow(physical(code), label(PadActions.output(code, bindings))) { source = code }
        }
        VaultSection("Physical input → Console action")
        actions.forEach { code ->
            val input = bindings.entries.firstOrNull { it.value == code }?.key
            SystemToolRow(input?.let(::physical) ?: "Unassigned", label(code)) {
                selected = code
                testing = false
            }
        }
        OutlinedButton(enabled = live.size <= 1 && !dirty && custom, onClick = {
            commit { store.useDevice(id, key) }
        }) { Text("Reset to device defaults") }
        OutlinedButton(enabled = live.size <= 1 && !dirty, onClick = {
            commit { store.restorePrevious(id, key) }
        }) { Text("Restore previous mapping") }
    }
}
