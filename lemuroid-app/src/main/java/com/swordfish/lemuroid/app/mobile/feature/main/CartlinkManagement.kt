package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// Only fixed, first-party browser destinations. No game, profile or session data crosses this boundary.
internal enum class CartlinkExtension(val id: String, val title: String, val url: String) {
    POKEDECK("pokedeck", "PokeDeck", "https://pokecartdex.vercel.app/"),
}

@Composable
internal fun CartlinkManagement(
    authorise: suspend () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Gameplay companions", style = MaterialTheme.typography.headlineMedium)
            var enabled by remember { mutableStateOf(companionEnabled(context)) }
            var juniorAllowed by remember { mutableStateOf(juniorCompanionAllowed(context)) }
            Button(enabled = !pending, onClick = {
                scope.launch {
                    if (authorise()) {
                        enabled = !enabled
                        setCompanionEnabled(context, enabled)
                    } else {
                        message = "Approval required"
                    }
                }
            }) { Text(if (enabled) "Disable in-game access" else "Enable in-game access") }
            androidx.compose.material3.OutlinedButton(
                enabled = !pending && enabled,
                onClick = {
                    scope.launch {
                        if (authorise()) {
                            juniorAllowed = !juniorAllowed
                            setJuniorCompanionAllowed(context, juniorAllowed)
                            message =
                                if (juniorAllowed) {
                                    "JUNIOR profiles may open embedded PokeDeck (no external browser links)."
                                } else {
                                    "JUNIOR companion access disabled."
                                }
                        } else {
                            message = "Approval required"
                        }
                    }
                },
            ) {
                Text(
                    if (juniorAllowed) {
                        "JUNIOR access: Allowed (embedded only)"
                    } else {
                        "JUNIOR access: Off (Manager controlled)"
                    },
                )
            }
            for (entry in CartlinkExtension.entries) {
                Text(entry.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Choose CARTLINK in the Pokémon game menu. Select text in PokeDeck to pin it.",
                )
                Button(
                    enabled = !pending,
                    onClick = {
                        pending = true
                        message = ""
                        scope.launch {
                            try {
                                if (authorise()) {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.url)))
                                } else {
                                    message = "Approval required"
                                }
                            } catch (_: ActivityNotFoundException) {
                                message = "Open ${entry.url} in a browser."
                            } catch (_: SecurityException) {
                                message = "Browser access is restricted."
                            } finally {
                                pending = false
                            }
                        }
                    },
                ) { Text("Open ${entry.title}") }
            }
            if (message.isNotEmpty()) Text(message)
        }
    }
}
