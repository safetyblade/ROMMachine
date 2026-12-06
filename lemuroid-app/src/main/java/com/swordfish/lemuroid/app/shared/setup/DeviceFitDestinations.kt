package com.swordfish.lemuroid.app.shared.setup

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reuse the canonical assessment; refresh when resumed, and expire evidence if collection fails. */
@Composable
internal fun rememberLiveDeviceFitReport(): Pair<DeviceFitReport, () -> Unit> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var report by remember(context) {
        mutableStateOf(DeviceFitReport(DeviceCapabilitySnapshot(0, emptySet(), 0, 0), emptyList()))
    }

    val refreshGeneration = remember(context) { java.util.concurrent.atomic.AtomicLong() }

    suspend fun refresh() {
        val generation = refreshGeneration.incrementAndGet()
        report = report.copy(observedAtMillis = null)
        val fresh =
            withContext(Dispatchers.IO) {
                try {
                    DeviceFitAssessment.report(context)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        if (generation == refreshGeneration.get() && fresh != null) report = fresh
    }

    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                refresh()
                delay(DeviceFitReport.MAX_AGE_MILLIS)
            }
        }
    }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            DisplaySettingsStore(context).observe(null).drop(1).collect { refresh() }
        }
    }
    DisposableEffect(context, lifecycle) {
        val manager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        val listener =
            object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) = changed()

                override fun onInputDeviceRemoved(deviceId: Int) = changed()

                override fun onInputDeviceChanged(deviceId: Int) = changed()

                private fun changed() {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        scope.launch { refresh() }
                    }
                }
            }
        manager?.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager?.unregisterInputDeviceListener(listener) }
    }
    val reassess: () -> Unit = { scope.launch { refresh() } }
    return report to reassess
}

/** DF-03 uses the same B2-02 report and store as Unified Setup; no second wizard or policy store. */
@Composable
internal fun DeviceFitDestination(
    modifier: Modifier = Modifier,
    onOpenFirmware: () -> Unit = {},
    authoriseFirmware: suspend () -> Boolean = { false },
) {
    val context = LocalContext.current
    val (report, reassess) = rememberLiveDeviceFitReport()
    val store = remember(context) { DeviceFitChoiceStore.open(context) }
    val scope = rememberCoroutineScope()
    var firmwareBusy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var choices by remember(store, report) {
        mutableStateOf(
            report.systems.mapNotNull { fit ->
                store.manualChoice(fit.systemId)?.let { fit.systemId to it }
            }.toMap(),
        )
    }
    DeviceFitProductSurface(
        report = report,
        choices = choices,
        onReassess = reassess,
        firmwareBusy = firmwareBusy,
        notice = notice,
        modifier = modifier,
        onOpenFirmware = {
            firmwareBusy = true
            scope.launch {
                try {
                    if (authoriseFirmware()) {
                        onOpenFirmware()
                    } else {
                        notice = "Manager authorisation required to manage firmware."
                    }
                } finally {
                    firmwareBusy = false
                }
            }
        },
        onShare = {
            if (report.isFresh(System.currentTimeMillis())) {
                val export =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "CARTDECK DeviceFit assessment")
                        putExtra(Intent.EXTRA_TEXT, DeviceFit.diagnosticSummary(report))
                    }
                context.startActivity(Intent.createChooser(export, "Share DeviceFit assessment"))
            }
        },
        onManualChoice = { systemId, engineId ->
            if (engineId == null) {
                store.clearManualChoice(systemId)
                choices = choices - systemId
            } else {
                store.saveManualChoice(systemId, engineId)
                choices = choices + (systemId to engineId)
            }
        },
    )
}

@Composable
internal fun DeviceFitProductSurface(
    report: DeviceFitReport,
    choices: Map<String, String>,
    onReassess: () -> Unit,
    onOpenFirmware: () -> Unit,
    onShare: () -> Unit,
    onManualChoice: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
    firmwareBusy: Boolean = false,
    notice: String = "",
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DeviceFitWelcomeContent(report, onReassess)
            TextButton(enabled = !firmwareBusy, onClick = onOpenFirmware) {
                Text("Manage BIOS / firmware")
            }
            if (notice.isNotBlank()) Text(notice)
            TextButton(
                enabled = report.isFresh(System.currentTimeMillis()),
                onClick = onShare,
            ) { Text("Share assessment") }
            Text("Saved DeviceFit choices are advisory; gameplay engine selection is unchanged.")
            DeviceFitStepContent(report, choices, onManualChoice)
        }
    }
}

@Composable
internal fun SystemManagementDestination(
    modifier: Modifier = Modifier,
    authoriseChange: suspend () -> Boolean = { false },
) {
    val context = LocalContext.current
    val store = remember(context) { SystemExclusionStore.open(context) }
    var state by remember(store) { mutableStateOf(store.load()) }
    val systems = remember { DeviceFitSystemCatalogue.all().map { it.id.dbname } }
    val (report, reassess) = rememberLiveDeviceFitReport()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    fun update(transform: (SystemExclusionState) -> SystemExclusionState) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (authoriseChange()) {
                    val next = transform(store.load())
                    store.save(next)
                    state = next
                    notice = "System preferences saved."
                } else {
                    notice = "Manager authorisation required; nothing changed."
                }
            } finally {
                busy = false
            }
        }
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("Hide systems from Shelf and GEM discovery without removing games, saves or identity.")
        SystemManagementPanel(
            allSystems = systems,
            state = state,
            onExclude = { id -> update { it.copy(excluded = it.excluded + id) } },
            onRestore = { id -> update { it.copy(excluded = it.excluded - id) } },
            onRestoreAll = { update(SystemManagement::restoreAll) },
        )
        Text("Automatic discovery is independent of visibility. Existing cartridges and saves stay untouched.")
        Text("Changes require fresh manager authorisation.")
        if (notice.isNotBlank()) Text(notice)
        TextButton(onClick = reassess) { Text("Refresh DeviceFit estimates") }
        SystemSelectionPreset.entries.forEach { preset ->
            val selected =
                if (preset == SystemSelectionPreset.ALL) {
                    systems.toSet()
                } else {
                    DeviceFit.suggestedSystems(report, preset, System.currentTimeMillis())
                }
            val label =
                when (preset) {
                    SystemSelectionPreset.ALL -> "All systems"
                    SystemSelectionPreset.COMFORTABLE -> "Estimated comfortable systems"
                    SystemSelectionPreset.COMFORTABLE_AND_VARIABLE -> "Estimated comfortable and variable systems"
                }
            Text(label)
            Text(selected?.sorted()?.joinToString().orEmpty().ifBlank { "No current matching systems" })
            TextButton(
                enabled = !busy && !selected.isNullOrEmpty(),
                onClick = {
                    val ids = selected ?: return@TextButton
                    update { it.copy(excluded = systems.toSet() - ids) }
                },
            ) { Text("Apply to Shelf / GEM visibility") }
            TextButton(
                enabled = !busy && selected != null,
                onClick = {
                    val ids = selected ?: return@TextButton
                    update { it.copy(automaticImportExcluded = systems.toSet() - ids) }
                },
            ) { Text("Apply to automatic discovery") }
        }
        systems.sorted().forEach { system ->
            val admitted = system !in state.automaticImportExcluded
            FilterChip(
                selected = admitted,
                enabled = !busy,
                onClick = {
                    update {
                        val excluded = it.automaticImportExcluded
                        val next = if (system in excluded) excluded - system else excluded + system
                        it.copy(automaticImportExcluded = next)
                    }
                },
                label = { Text("$system · ${if (admitted) "Discover" else "Skip new discoveries"}") },
            )
        }
    }
}
