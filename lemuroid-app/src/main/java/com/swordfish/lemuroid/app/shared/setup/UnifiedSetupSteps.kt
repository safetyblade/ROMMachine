package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.cartvault.VolumeKind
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
            "Review the consoles you want to set up. Setup is reconfiguration, not a reset: " +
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
enum class SetupGuidanceSection { PROFILE, SYSTEMS, VISUALS, CONTROLS, SOURCES, FIRMWARE }

@Composable
fun UnifiedSetupScreen(
    onFinished: (SetupRecord) -> Unit,
    onCancelled: () -> Unit,
    authoriseFinish: suspend () -> Boolean = { false },
    onOpenFirmware: () -> Unit = {},
    onOpenGuidance: (SetupGuidanceSection) -> Unit = {},
    assessmentProvider: @Composable () -> Pair<DeviceFitReport, () -> Unit> = { rememberLiveDeviceFitReport() },
    guidanceStatus: Map<SetupGuidanceSection, String> = emptyMap(),
) {
    val context = LocalContext.current
    val store = remember(context) { UnifiedSetupStore.open(context) }
    val exclusionStore = remember(context) { SystemExclusionStore.open(context) }
    val choiceStore = remember(context) { DeviceFitChoiceStore.open(context) }
    val (report, reassess) = assessmentProvider()
    val scope = rememberCoroutineScope()
    var finishing by remember { mutableStateOf(false) }
    var welcome by rememberSaveable { mutableStateOf(true) }
    var guided by rememberSaveable { mutableStateOf(false) }
    var openedGuidance by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    fun currentDraft(): SetupDraft {
        val record = store.loadRecord()
        val exclusions = exclusionStore.load()
        val manual =
            DeviceFitSystemCatalogue.all().mapNotNull { system ->
                val id = system.id.dbname
                choiceStore.manualChoice(id)?.let { id to it }
            }.toMap()
        val seed = setupInitialDraft(record, exclusions.excluded, manualChoices = manual)
        val revision =
            listOf(
                record?.let(UnifiedSetupCodec::encodeRecord).orEmpty(),
                SystemExclusionCodec.encode(exclusions),
                UnifiedSetupCodec.encodeDraft(seed),
            ).joinToString(separator = "") { "${it.length}:$it" }
        return seed.copy(baseRevision = revision)
    }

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
                initialDraft = currentDraft(),
                currentInitialDraft = ::currentDraft,
                clearOnCompletion = false,
            )
        }
    var draft by remember { mutableStateOf(coordinator.draft) }
    var error by remember { mutableStateOf(coordinator.error) }
    var selected by remember { mutableStateOf(coordinator.selectedConsoles) }
    var excluded by remember { mutableStateOf(coordinator.excludedSystems) }
    val consoleOptions =
        remember {
            DeviceFitSystemCatalogue.all().map { system ->
                UnifiedSetupConsoleDefaults.option(system.id.dbname, system.libretroFullName)
            }
        }
    val allSystems = remember { DeviceFitSystemCatalogue.all().map { system -> system.id.dbname } }

    fun refresh() {
        draft = coordinator.draft
        error = coordinator.error
        selected = coordinator.selectedConsoles
        excluded = coordinator.excludedSystems
    }

    fun openGuidance(section: SetupGuidanceSection) {
        if (finishing) return
        finishing = true
        scope.launch {
            try {
                if (authoriseFinish()) {
                    openedGuidance = ArrayList((openedGuidance + section.name).distinct())
                    if (section == SetupGuidanceSection.FIRMWARE) {
                        onOpenFirmware()
                    } else {
                        onOpenGuidance(section)
                    }
                } else {
                    error = "Manager authorisation required to change device preferences."
                }
            } finally {
                finishing = false
            }
        }
    }

    UnifiedSetupPanel(
        welcome = welcome,
        guided = guided,
        recommendedAvailable = report.isFresh(System.currentTimeMillis()),
        onRecommended = {
            if (report.isFresh(System.currentTimeMillis())) {
                guided = true
                welcome = false
            }
        },
        onCustom = {
            guided = false
            welcome = false
        },
        welcomeContent = {
            if (guided) {
                Text("Only configure what you need. You can change these settings later.")
                val tasks =
                    listOf(
                        SetupGuidanceSection.PROFILE to "Choose or manage your player",
                        SetupGuidanceSection.SYSTEMS to "Choose systems to show or discover",
                        SetupGuidanceSection.FIRMWARE to "Check optional BIOS / firmware",
                        SetupGuidanceSection.VISUALS to "Choose visual preferences",
                        SetupGuidanceSection.CONTROLS to "Configure controllers",
                        SetupGuidanceSection.SOURCES to "Add your game folders",
                    )
                val now = System.currentTimeMillis()
                val score = DeviceFitScoring.overall(report.snapshot).takeIf { report.isFresh(now) }
                Text(
                    score?.let { "DeviceFit · ${it.value}/100 resource headroom" } ?: "DeviceFit · assessment pending",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "${openedGuidance.size} of ${tasks.size} sections opened · all optional",
                    style = MaterialTheme.typography.bodySmall,
                )
                tasks.forEachIndexed { index, (section, title) ->
                    val actual =
                        when (section) {
                            SetupGuidanceSection.FIRMWARE -> "Optional · check requirements for your games"
                            SetupGuidanceSection.CONTROLS ->
                                report.snapshot.connectedGamepads?.let { "$it physical gamepads detected" }
                            SetupGuidanceSection.SYSTEMS -> "${exclusionStore.load().excluded.size} systems excluded"
                            else -> null
                        }
                    val status = guidanceStatus[section] ?: actual ?: "Review if needed"
                    Surface(
                        onClick = { openGuidance(section) },
                        enabled = !finishing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                (index + 1).toString().padStart(2, '0'),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                Text(status, style = MaterialTheme.typography.bodySmall)
                                if (section.name in openedGuidance) {
                                    Text("Opened", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text("›", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                Text("Nothing is changed automatically. Finish to go to Shelf.")
            } else {
                Text(
                    "See what your device can handle. CARTDECK will guide you through any setup you need.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (coordinator.resumedFromDraft) {
                    androidx.compose.material3.TextButton(
                        onClick = { welcome = false },
                    ) { Text("Resume saved setup") }
                }
                DeviceFitWelcomeContent(report, reassess)
            }
        },
        draft = draft,
        error = error,
        onContinue = {
            if (guided && !finishing) {
                store.finishGuidance()
                onCancelled()
            } else if (!finishing) {
                finishing = true
                scope.launch {
                    try {
                        if (draft.currentStep != SetupStep.REVIEW || authoriseFinish()) {
                            if (draft.currentStep == SetupStep.DEVICE_FIT) {
                                coordinator.deviceFitAcknowledged = report.isFresh(System.currentTimeMillis())
                            }
                            coordinator.continueStep()
                            refresh()
                            coordinator.completedRecord?.let { record ->
                                exclusionStore.save(exclusionStore.load().copy(excluded = record.excludedSystems))
                                val manualChoices = coordinator.draft.manualChoices
                                DeviceFitSystemCatalogue.all().forEach { system ->
                                    val id = system.id.dbname
                                    val choice = manualChoices[id]
                                    if (choice != choiceStore.manualChoice(id)) {
                                        if (choice == null) {
                                            choiceStore.clearManualChoice(id)
                                        } else {
                                            choiceStore.saveManualChoice(id, choice)
                                        }
                                    }
                                }
                                store.saveRecord(record)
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
            if (!finishing) {
                coordinator.cancel()
                store.skipSetup()
                onCancelled()
            }
        },
        onRestart = {
            if (!finishing) {
                coordinator.restart()
                refresh()
                welcome = true
                guided = false
            }
        },
        busy = finishing,
        stepContent = { step ->
            when (step) {
                SetupStep.CONSOLES ->
                    ConsolesStepContent(
                        options = consoleOptions,
                        selectedIds = selected.map { it.console.consoleId }.toSet(),
                        onToggle = { option ->
                            coordinator.toggleConsole(option)
                            refresh()
                        },
                    )
                SetupStep.STORAGE ->
                    StorageStepContent(
                        choices = selected,
                        onVolumeKinds = { consoleId, kinds ->
                            coordinator.setVolumeKinds(consoleId, kinds)
                            refresh()
                        },
                    )
                SetupStep.DEVICE_FIT -> {
                    androidx.compose.material3.TextButton(onClick = reassess) {
                        Text("Reassess device")
                    }
                    Text("BIOS and firmware are optional for setup. Individual games may require them.")
                    androidx.compose.material3.TextButton(
                        onClick = {
                            if (!finishing) {
                                finishing = true
                                scope.launch {
                                    try {
                                        if (authoriseFinish()) {
                                            coordinator.persistForNavigation()
                                            onOpenFirmware()
                                        } else {
                                            error = "Manager authorisation required to manage firmware."
                                        }
                                    } finally {
                                        finishing = false
                                    }
                                }
                            }
                        },
                    ) {
                        Text("Manage BIOS / firmware")
                    }
                    DeviceFitStepContent(
                        report = report,
                        manualChoices = draft.manualChoices,
                        onManualChoice = { systemId, engineId ->
                            coordinator.setManualChoice(systemId, engineId)
                            refresh()
                        },
                    )
                }
                SetupStep.SYSTEMS ->
                    SystemsStepContent(
                        allSystems = allSystems,
                        excludedSystems = excluded,
                        onExclude = { systemId ->
                            coordinator.excludeSystem(systemId)
                            refresh()
                        },
                        onRestore = { systemId ->
                            coordinator.restoreSystem(systemId)
                            refresh()
                        },
                        onRestoreAll = {
                            coordinator.restoreAllSystems()
                            refresh()
                        },
                    )
                SetupStep.REVIEW -> ReviewStepContent(draft)
            }
        },
    )
}
