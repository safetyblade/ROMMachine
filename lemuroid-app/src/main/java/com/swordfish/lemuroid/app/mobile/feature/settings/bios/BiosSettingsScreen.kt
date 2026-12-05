package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.support.SupportSignature
import com.swordfish.lemuroid.app.shared.support.SupportSignatureHeader
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage
import com.swordfish.lemuroid.lib.bios.Bios

@Composable
fun BiosScreen(
    modifier: Modifier = Modifier,
    viewModel: BiosSettingsViewModel,
    onOpenFileManager: (() -> Unit)? = null,
) {
    val uiState =
        viewModel.uiState
            .collectAsState()
            .value

    SupportSignature {
        LemuroidSettingsPage(
            modifier =
                modifier.fillMaxSize().background(
                    MaterialTheme.colorScheme.background,
                ).padding(horizontal = 12.dp),
        ) {
            SupportSignatureHeader("BIOS management", "Manage the system files used by your installed engines.")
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
