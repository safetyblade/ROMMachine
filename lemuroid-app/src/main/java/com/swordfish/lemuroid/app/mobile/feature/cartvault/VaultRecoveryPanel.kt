package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.lib.library.db.entity.Game

@Composable
internal fun VaultRecoveryPanel(
    games: List<Game>,
    visibility: VaultVisibility,
    enabled: Boolean,
    onRefresh: () -> Unit,
) {
    val hidden by visibility.hidden.collectAsState()
    var message by remember { mutableStateOf("") }
    WorkshopPanel(
        "Hidden cartridges",
        "Restore visibility without deleting saved progress",
        initiallyExpanded = true,
    ) {
        val hiddenGames = games.filter { it.cartridgeId in hidden }
        if (hiddenGames.isEmpty()) Text("No hidden cartridges.")
        hiddenGames.forEach { game ->
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                onClick = {
                    if (visibility.setHidden(game.cartridgeId, false)) {
                        onRefresh()
                    } else {
                        message = "Could not restore visibility."
                    }
                },
            ) { Text("Show on Shelf · " + game.displayName()) }
        }
        if (message.isNotBlank()) Text(message)
    }
}
