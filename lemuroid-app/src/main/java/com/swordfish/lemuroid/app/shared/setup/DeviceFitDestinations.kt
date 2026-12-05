package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.lib.library.GameSystem

/** DF-03 uses the same B2-02 report and store as Unified Setup; no second wizard or policy store. */
@Composable
internal fun DeviceFitDestination(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var report by remember(context) { mutableStateOf(DeviceFitAssessment.report(context)) }
    val store = remember(context) { DeviceFitChoiceStore.open(context) }
    var choices by remember(store, report) {
        mutableStateOf(
            report.systems.mapNotNull { fit ->
                store.manualChoice(fit.systemId)?.let { fit.systemId to it }
            }.toMap(),
        )
    }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Hardware eligibility is not measured gameplay performance.")
        TextButton(onClick = { report = DeviceFitAssessment.report(context) }) { Text("Reassess device") }
        Text("Saved DeviceFit choices are advisory; gameplay engine selection is unchanged.")
        DeviceFitStepContent(report, choices) { systemId, engineId ->
            if (engineId == null) {
                store.clearManualChoice(systemId)
                choices = choices - systemId
            } else {
                store.saveManualChoice(systemId, engineId)
                choices = choices + (systemId to engineId)
            }
        }
    }
}

@Composable
internal fun SystemManagementDestination(
    modifier: Modifier = Modifier,
    mayChangeImportPolicy: Boolean = false,
    onVerifyManager: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember(context) { SystemExclusionStore.open(context) }
    var state by remember(store) { mutableStateOf(store.load()) }
    val systems = remember { GameSystem.all().map { it.id.dbname } }

    fun update(next: SystemExclusionState) {
        store.save(next)
        state = next
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("Hide systems from Shelf and GEM discovery without removing games, saves or identity.")
        SystemManagementPanel(
            allSystems = systems,
            state = state,
            onExclude = { update(state.copy(excluded = state.excluded + it)) },
            onRestore = { update(state.copy(excluded = state.excluded - it)) },
            onRestoreAll = { update(SystemManagement.restoreAll(state)) },
        )
        Text("Automatic discovery is independent of visibility. Existing cartridges and saves stay untouched.")
        if (!mayChangeImportPolicy) {
            TextButton(onClick = onVerifyManager) { Text("Verify manager to change automatic discovery") }
        }
        systems.sorted().forEach { system ->
            val admitted = system !in state.automaticImportExcluded
            FilterChip(
                selected = admitted,
                enabled = mayChangeImportPolicy,
                onClick = {
                    val excluded = state.automaticImportExcluded
                    update(state.copy(automaticImportExcluded = if (admitted) excluded + system else excluded - system))
                },
                label = { Text("$system · ${if (admitted) "Discover" else "Skip new discoveries"}") },
            )
        }
    }
}
