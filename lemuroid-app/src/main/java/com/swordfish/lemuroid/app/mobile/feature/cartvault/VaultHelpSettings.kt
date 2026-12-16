package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink

/**
 * Compact Help Centre settings group replacing legacy static FAQ dialogs.
 * Routes directly to the authoritative offline Help Centre and Support.
 */
@Composable
internal fun VaultHelpSettings(
    onOpenHelp: () -> Unit,
    onOpenTroubleshooting: () -> Unit = onOpenHelp,
    onOpenSupport: (() -> Unit)? = null,
) {
    LemuroidCardSettingsGroup(title = { Text("Help Centre") }) {
        LemuroidSettingsMenuLink(
            title = { Text("Open Help Centre") },
            subtitle = { Text("Search offline guides for setup, consoles, SafeSave, CARTLINK and more") },
            onClick = onOpenHelp,
        )
        LemuroidSettingsMenuLink(
            title = { Text("Troubleshooting") },
            subtitle = { Text("Firmware, storage access, refresh failures, controls and saves") },
            onClick = onOpenTroubleshooting,
        )
        if (onOpenSupport != null) {
            LemuroidSettingsMenuLink(
                title = { Text("CARTDECK Support") },
                subtitle = { Text("Send a diagnostic report or inspect previous reports") },
                onClick = onOpenSupport,
            )
        }
    }
}
