package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.ExperimentalConsoles
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage
import com.swordfish.lemuroid.lib.bios.Bios
import kotlinx.coroutines.launch

@Composable
fun BiosScreen(
    modifier: Modifier = Modifier,
    viewModel: BiosSettingsViewModel,
    onOpenFileManager: (() -> Unit)? = null,
    onOpenVault: (() -> Unit)? = null,
    authoriseVita: suspend () -> Boolean = { false },
) {
    val uiState =
        viewModel.uiState
            .collectAsState()
            .value

    LemuroidSettingsPage(
        modifier =
            modifier.fillMaxSize().background(
                MaterialTheme.colorScheme.background,
            ).padding(horizontal = 12.dp),
    ) {
        Text("Manage the system files used by your installed engines.", style = MaterialTheme.typography.bodyMedium)
        if (onOpenFileManager != null) {
            LemuroidCardSettingsGroup(
                title = { Text("File Manager") },
            ) {
                LemuroidSettingsMenuLink(
                    title = { Text("Browse firmware & BIOS files") },
                    subtitle = { Text("Open the File Manager at the firmware entry") },
                    onClick = onOpenFileManager,
                )
            }
        }
        ExperimentalAccess(authoriseVita)
        VitaManagement(authoriseVita, onCatalogueChanged = {})
        if (onOpenVault != null) {
            androidx.compose.material3.TextButton(onClick = onOpenVault) {
                Text("Install games and licences in CARTVAULT")
            }
        }
        Armsx2SetupSection()
        com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management()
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

@Composable
internal fun ExperimentalAccess(authorise: suspend () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf(false) }
    val error = remember { mutableStateOf(false) }
    LemuroidCardSettingsGroup(title = { Text("Experimental consoles") }) {
        Text("Gameplay and recovery are still being tested. A Manager can enable play on this device.")
        for ((id, name) in ExperimentalConsoles.names) {
            val allowed = remember(id) { mutableStateOf(ExperimentalConsoles.allowed(context, id)) }
            androidx.compose.material3.TextButton(enabled = !pending.value, onClick = {
                pending.value = true
                scope.launch {
                    try {
                        error.value = !ExperimentalConsoles.change(context, id, !allowed.value, authorise)
                        allowed.value = ExperimentalConsoles.allowed(context, id)
                    } finally {
                        pending.value = false
                    }
                }
            }) { Text(if (allowed.value) "Disable $name" else "Enable $name") }
        }
        if (error.value)Text("No change made. Ask a Manager to verify and try again.")
    }
}
