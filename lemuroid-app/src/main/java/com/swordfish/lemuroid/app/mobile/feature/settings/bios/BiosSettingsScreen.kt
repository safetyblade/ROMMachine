package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.console.ReadinessStatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.shared.game.ExperimentalConsoles
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3Engine
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage
import com.swordfish.lemuroid.lib.bios.Bios
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import kotlinx.coroutines.launch

/**
 * Authoritative BIOS & System Files overview (FINISH-QA-02A / 02G).
 * Classic console BIOS inventory lives here; PlayStation Vita and PlayStation 3 route
 * directly to their unified four-tab console management destinations so there are no
 * competing setup pages.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BiosScreen(
    modifier: Modifier = Modifier,
    viewModel: BiosSettingsViewModel,
    onOpenFileManager: (() -> Unit)? = null,
    onOpenVault: (() -> Unit)? = null,
    onOpenVitaManagement: (() -> Unit)? = null,
    onOpenPs3Management: (() -> Unit)? = null,
    onOpenHelp: ((String) -> Unit)? = null,
    authoriseConsoleAccess: suspend () -> Boolean = { false },
) {
    val context = LocalContext.current
    val uiState =
        viewModel.uiState
            .collectAsState()
            .value

    val vitaUnavailable = remember(context) { VitaReadiness.runtimeUnavailable(context) }
    val vitaState = remember(context) { VitaReadiness.components(context) }
    val vitaAllowed = remember(context) { NativeGameSystems.active(VitaLaunchContract.SYSTEM_ID) }
    val ps3Allowed = remember(context) { ExperimentalConsoles.allowed(context, SystemID.PLAYSTATION_3.dbname) }
    val ps3Ready =
        remember(context) {
            NativeGameSystems.ps3Active &&
                listOf("armsx3", "rpcs3-libretro").any { id ->
                    Ps3Engine.readiness(context, id) == null && Ps3Storage(context.filesDir, id).firmwareReady()
                }
        }

    LemuroidSettingsPage(
        modifier =
            modifier.fillMaxSize().background(
                MaterialTheme.colorScheme.background,
            ).padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "System files, firmware entry points and classic BIOS inventory.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            if (onOpenHelp != null) {
                OutlinedButton(
                    onClick = { onOpenHelp("bios_management_overview") },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Help")
                }
            }
        }

        if (onOpenFileManager != null) {
            LemuroidCardSettingsGroup(
                title = { Text("Firmware & BIOS files") },
            ) {
                LemuroidSettingsMenuLink(
                    title = { Text("Browse firmware & BIOS files") },
                    subtitle = { Text("Import classic BIOS dumps into CARTDECK's managed BIOS directory") },
                    onClick = onOpenFileManager,
                )
            }
        }

        LemuroidCardSettingsGroup(
            title = { Text("Console setup destinations") },
        ) {
            LemuroidSettingsMenuLink(
                title = { Text("PlayStation Vita management") },
                subtitle = {
                    val summary =
                        when {
                            vitaUnavailable != null -> vitaUnavailable
                            vitaState.ready ->
                                "Firmware & fonts verified · ${if (vitaAllowed) "Enabled" else "Disabled"}"
                            else ->
                                "PSVUPDAT.PUP & PSP2UPDAT.PUP setup · ${if (vitaAllowed) "Enabled" else "Disabled"}"
                        }
                    Text(summary)
                },
                onClick = { onOpenVitaManagement?.invoke() ?: onOpenVault?.invoke() },
            )
            if (NativeGameSystems.ps3Active) {
                LemuroidSettingsMenuLink(
                    title = { Text("PlayStation 3 management") },
                    subtitle = {
                        val ps3StateLabel = if (ps3Allowed) "Enabled" else "Disabled"
                        val summary =
                            if (ps3Ready) {
                                "ARMSX3 / RPCS3 Libretro firmware verified · $ps3StateLabel"
                            } else {
                                "PS3UPDAT.PUP preparation for ARMSX3 & RPCS3 Libretro · $ps3StateLabel"
                            }
                        Text(summary)
                    },
                    onClick = { onOpenPs3Management?.invoke() ?: onOpenVault?.invoke() },
                )
            }
            if (onOpenVault != null) {
                LemuroidSettingsMenuLink(
                    title = { Text("Open CARTVAULT") },
                    subtitle = { Text("Games, installation, console management, storage and recovery") },
                    onClick = onOpenVault,
                )
            }
        }

        if (ExperimentalConsoles.names.isNotEmpty()) ExperimentalAccess(authoriseConsoleAccess)
        Armsx2SetupSection()
        if (uiState.detected.isNotEmpty()) {
            DetectedEntries(uiState.detected)
        }
        if (uiState.notDetected.isNotEmpty()) {
            SupportedEntries(uiState.notDetected)
        }
    }
}

@Composable
private fun DetectedEntries(detected: List<Bios>) {
    LemuroidCardSettingsGroup(
        title = { Text(text = stringResource(id = R.string.settings_bios_category_detected)) },
    ) {
        detected.forEach {
            BiosEntry(it, true)
        }
    }
}

@Composable
private fun SupportedEntries(supported: List<Bios>) {
    LemuroidCardSettingsGroup(
        title = { Text(text = stringResource(id = R.string.settings_bios_category_not_detected)) },
    ) {
        supported.forEach {
            BiosEntry(it, false)
        }
    }
}

@Composable
fun BiosEntry(
    bios: Bios,
    detected: Boolean,
) {
    LemuroidSettingsMenuLink(
        title = { Text(text = bios.description) },
        subtitle = { Text(text = bios.displayName()) },
        enabled = detected,
        onClick = { },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExperimentalAccess(authorise: suspend () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf(false) }
    val error = remember { mutableStateOf(false) }
    LemuroidCardSettingsGroup(title = { Text("Experimental console access") }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Classification (Experimental) and current device access (Enabled or Disabled) " +
                    "are tracked independently. Manager verification is required to change access.",
                style = MaterialTheme.typography.bodySmall,
            )
            for ((id, name) in ExperimentalConsoles.names) {
                val allowed = remember(id) { mutableStateOf(ExperimentalConsoles.allowed(context, id)) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReadinessStatusPill("Experimental", StatusTone.WARNING)
                            ReadinessStatusPill(
                                if (allowed.value) "Enabled" else "Disabled",
                                if (allowed.value) StatusTone.POSITIVE else StatusTone.NEUTRAL,
                            )
                        }
                    }
                    if (allowed.value) {
                        OutlinedButton(
                            enabled = !pending.value,
                            onClick = {
                                pending.value = true
                                scope.launch {
                                    try {
                                        error.value = !ExperimentalConsoles.change(context, id, false, authorise)
                                        allowed.value = ExperimentalConsoles.allowed(context, id)
                                    } finally {
                                        pending.value = false
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) { Text("Disable") }
                    } else {
                        Button(
                            enabled = !pending.value,
                            onClick = {
                                pending.value = true
                                scope.launch {
                                    try {
                                        error.value = !ExperimentalConsoles.change(context, id, true, authorise)
                                        allowed.value = ExperimentalConsoles.allowed(context, id)
                                    } finally {
                                        pending.value = false
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) { Text("Enable") }
                    }
                }
            }
            if (error.value) {
                Text(
                    "No change made. Ask a Manager to verify and try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
