package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink

@Composable
internal fun VaultHelpSettings(onOpenHelp: () -> Unit) {
    var guide by rememberSaveable { mutableStateOf<String?>(null) }
    LemuroidCardSettingsGroup(title = { Text("Help & guides") }) {
        LemuroidSettingsMenuLink(
            title = { Text("How to use CARTVAULT") },
            onClick = { guide = "How to use CARTVAULT" },
        )
        LemuroidSettingsMenuLink(title = { Text("About CARTDECK and supported systems") }, onClick = onOpenHelp)
    }
    guide?.let { title ->
        AlertDialog(
            onDismissRequest = { guide = null },
            title = { Text(title) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Choose an available preparation task and select game media you have permission to use.")
                    Text("Review the setup, then return to Shelf. Importing a game does not verify playability.")
                }
            },
            confirmButton = { TextButton(onClick = { guide = null }) { Text("Done") } },
        )
    }
}
