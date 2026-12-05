package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind
import com.swordfish.lemuroid.lib.library.GameSystem
import kotlinx.coroutines.launch

/**
 * B3-01 step bodies for the B2-01 [UnifiedSetupPanel] shell, plus the
 * [UnifiedSetupScreen] host that binds the durable stores to the pure
 * [UnifiedSetupScreenState] coordinator. The DEVICE_FIT body is B2-02's
 * [DeviceFitStepContent], reused as-is; the SYSTEMS body reuses B2-03's
 * [SystemManagementPanel]. Copy is truthful: nothing here claims a console,
 * volume or engine change exists until the setup record is finished and the
 * integration layer materialises it.
 */

@Composable
fun ConsolesStepContent(
    options: List<ConsoleOption>,
    selectedIds: Set<String>,
    onToggle: (ConsoleOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Choose the consoles to set up. Setup is reconfiguration, not a reset: " +
                "running it again only changes these choices — your games, saves and profiles are never wiped, " +
                "and changing a cartridge or controller never forces you through setup again.",
            style = MaterialTheme.typography.bodySmall,
        )
        options.forEach { option ->
            FilterChip(
                selected = option.consoleId in selectedIds,
                onClick = { onToggle(option) },
                label = { Text(option.displayName) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun StorageStepContent(
    choices: List<ConsoleSetupChoice>,
    onVolumeKinds: (consoleId: String, kinds: List<VolumeKind>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Pick the virtual storage each console owns. Every console needs at least one.",
            style = MaterialTheme.typography.bodySmall,
        )
        choices.forEach { choice ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(choice.console.displayName, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    VolumeKind.entries.forEach { kind ->
                        val selected = kind in choice.volumeKinds
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val updated =
                                    if (selected) {
                                        choice.volumeKinds - kind
                                    } else {
                                        choice.volumeKinds + kind
                                    }
                                onVolumeKinds(choice.console.consoleId, updated)
                            },
                            label = { Text(labelFor(kind)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SystemsStepContent(
    allSystems: List<String>,
    excludedSystems: Set<String>,
    onExclude: (String) -> Unit,
    onRestore: (String) -> Unit,
    onRestoreAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "First-use note: hiding a system only tidies the library list. " +
                "It is explained here once and stays reversible from this same surface.",
            style = MaterialTheme.typography.bodySmall,
        )
        SystemManagementPanel(
            allSystems = allSystems,
            state = SystemExclusionState(excludedSystems),
            onExclude = onExclude,
            onRestore = onRestore,
            onRestoreAll = onRestoreAll,
        )
    }
}

@Composable
fun ReviewStepContent(draft: SetupDraft) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (draft.consoles.isEmpty()) {
            Text("No consoles chosen yet.", style = MaterialTheme.typography.bodyMedium)
        }
        draft.consoles.forEach { choice ->
            val kinds = choice.volumeKinds.joinToString { labelFor(it) }.ifBlank { "no storage picked" }
            Text(
                "${choice.console.displayName} · $kinds",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            if (draft.deviceFitAcknowledged) {
                "Device fit: recommendations reviewed"
            } else {
                "Device fit: not reviewed"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (draft.excludedSystems.isEmpty()) {
                "Hidden systems: none"
            } else {
                "Hidden systems: ${draft.excludedSystems.sorted().joinToString()}"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun labelFor(kind: VolumeKind): String =
    when (kind) {
        VolumeKind.VIRTUAL_HDD -> "Virtual HDD"
        VolumeKind.VIRTUAL_NAND -> "Virtual NAND"
        VolumeKind.MEMORY_CARD -> "Memory card"
    }

// NAV HOOK — WIRED on integration/wave3-consolidated (Phase A): MainActivity
// presents UnifiedSetupScreen at startup whenever
// UnifiedSetupStore.open(context).isCompleted is false, behind a modal scrim;
// onFinished and onCancelled both return to the normal navigation graph.
@Composable
fun UnifiedSetupScreen(
    onFinished: (SetupRecord) -> Unit,
    onCancelled: () -> Unit,
    authoriseFinish: suspend () -> Boolean = { false },
) {
    val context = LocalContext.current
    val store = remember(context) { UnifiedSetupStore.open(context) }
    val exclusionStore = remember(context) { SystemExclusionStore.open(context) }
    val choiceStore = remember(context) { DeviceFitChoiceStore.open(context) }
    val (report, _) = rememberLiveDeviceFitReport()
    val scope = rememberCoroutineScope()
    var finishing by remember { mutableStateOf(false) }
    val coordinator =
        remember(context) {
            UnifiedSetupScreenState(
                loadDraftText = {
                    store.loadDraft()?.let { draft -> UnifiedSetupCodec.encodeDraft(draft) }
                },
                saveDraftText = { text ->
                    UnifiedSetupCodec.decodeDraft(text)?.let { draft -> store.saveDraft(draft) }
                },
                clearDraftText = { store.clearDraft() },
                initialDraft = setupInitialDraft(store.loadRecord(), exclusionStore.load().excluded),
            )
        }
    var draft by remember { mutableStateOf(coordinator.draft) }
    var error by remember { mutableStateOf(coordinator.error) }
    var selected by remember { mutableStateOf(coordinator.selectedConsoles) }
    var excluded by remember { mutableStateOf(coordinator.excludedSystems) }
    var manualChoices by remember {
        mutableStateOf(
            GameSystem.all()
                .mapNotNull { system ->
                    val id = system.id.dbname
                    choiceStore.manualChoice(id)?.let { id to it }
                }.toMap(),
        )
    }
    val consoleOptions =
        remember {
            GameSystem.all().map { system ->
                UnifiedSetupConsoleDefaults.option(system.id.dbname, system.libretroFullName)
            }
        }
    val allSystems = remember { GameSystem.all().map { system -> system.id.dbname } }

    fun refresh() {
        draft = coordinator.draft
        error = coordinator.error
        selected = coordinator.selectedConsoles
        excluded = coordinator.excludedSystems
    }

    LaunchedEffect(draft.currentStep) {
        // Viewing the DeviceFit step is the acknowledgement: the player has seen the
        // recommendations before pressing Continue. Nothing is applied automatically.
        if (draft.currentStep == SetupStep.DEVICE_FIT) coordinator.acknowledgeDeviceFit()
    }

    UnifiedSetupPanel(
        draft = draft,
        error = error,
        onContinue = {
            if (!finishing) {
                finishing = true
                scope.launch {
                    try {
                        if (draft.currentStep != SetupStep.REVIEW || authoriseFinish()) {
                            coordinator.continueStep()
                            refresh()
                            coordinator.completedRecord?.let { record ->
                                store.saveRecord(record)
                                exclusionStore.save(exclusionStore.load().copy(excluded = record.excludedSystems))
                                report.systems.forEach { fit ->
                                    val choice = manualChoices[fit.systemId]
                                    if (choice == null) {
                                        choiceStore.clearManualChoice(fit.systemId)
                                    } else {
                                        choiceStore.saveManualChoice(fit.systemId, choice)
                                    }
                                }
                                onFinished(record)
                            }
                        } else {
                            error = "Manager authorisation required; setup changes were not applied."
                        }
                    } finally {
                        finishing = false
                    }
                }
            }
        },
        onCancel = {
            coordinator.cancel()
            onCancelled()
        },
        stepContent = { step ->
            when (step) {
                SetupStep.CONSOLES ->
                    ConsolesStepContent(
                        options = consoleOptions,
                        selectedIds = selected.map { it.console.consoleId }.toSet(),
                        onToggle = { option ->
                            coordinator.toggleConsole(option)
                            selected = coordinator.selectedConsoles
                        },
                    )
                SetupStep.STORAGE ->
                    StorageStepContent(
                        choices = selected,
                        onVolumeKinds = { consoleId, kinds ->
                            coordinator.setVolumeKinds(consoleId, kinds)
                            selected = coordinator.selectedConsoles
                        },
                    )
                SetupStep.DEVICE_FIT ->
                    DeviceFitStepContent(
                        report = report,
                        manualChoices = manualChoices,
                        onManualChoice = { systemId, engineId ->
                            manualChoices =
                                if (engineId == null) {
                                    manualChoices - systemId
                                } else {
                                    manualChoices + (systemId to engineId)
                                }
                        },
                    )
                SetupStep.SYSTEMS ->
                    SystemsStepContent(
                        allSystems = allSystems,
                        excludedSystems = excluded,
                        onExclude = { systemId ->
                            coordinator.excludeSystem(systemId)
                            excluded = coordinator.excludedSystems
                        },
                        onRestore = { systemId ->
                            coordinator.restoreSystem(systemId)
                            excluded = coordinator.excludedSystems
                        },
                        onRestoreAll = {
                            coordinator.restoreAllSystems()
                            excluded = coordinator.excludedSystems
                        },
                    )
                SetupStep.REVIEW -> ReviewStepContent(draft)
            }
        },
    )
}
