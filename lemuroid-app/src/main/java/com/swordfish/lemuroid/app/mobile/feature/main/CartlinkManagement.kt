package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import kotlinx.coroutines.launch

// Preserved for backward source compatibility; CartlinkRegistry is the canonical registry authority.
internal enum class CartlinkExtension(val id: String, val title: String, val url: String) {
    POKEDECK(
        CartlinkRegistry.POKEDECK_ID,
        CartlinkRegistry.pokedeck.displayName,
        CartlinkRegistry.pokedeck.trustedOrigin,
    ),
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
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Column {
                    Text("Gameplay companions", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Enable a companion for any cartridge from its Game Menu or cartridge details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            var enabled by remember { mutableStateOf(companionEnabled(context)) }
            var juniorAllowed by remember { mutableStateOf(juniorCompanionAllowed(context)) }
            Button(
                enabled = !pending,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                    scope.launch {
                        if (authorise()) {
                            enabled = !enabled
                            setCompanionEnabled(context, enabled)
                        } else {
                            message = "Approval required"
                        }
                    }
                },
            ) { Text(if (enabled) "Disable in-game access" else "Enable in-game access") }
            OutlinedButton(
                enabled = !pending && enabled,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                    scope.launch {
                        if (authorise()) {
                            juniorAllowed = !juniorAllowed
                            setJuniorCompanionAllowed(context, juniorAllowed)
                            message =
                                if (juniorAllowed) {
                                    "JUNIOR profiles may open embedded companions (no external browser links)."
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
            for (spec in CartlinkRegistry.companions) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(spec.iconRes),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                spec.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(spec.summary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Available universally in the Game Menu and gameplay shortcut. " +
                                "Pin or dock reference cards natively while you play.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            enabled = !pending,
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = {
                                pending = true
                                message = ""
                                scope.launch {
                                    try {
                                        if (authorise()) {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(spec.trustedOrigin)),
                                            )
                                        } else {
                                            message = "Approval required"
                                        }
                                    } catch (_: ActivityNotFoundException) {
                                        message = "Open ${spec.trustedOrigin} in a browser."
                                    } catch (_: SecurityException) {
                                        message = "Browser access is restricted."
                                    } finally {
                                        pending = false
                                    }
                                }
                            },
                        ) { Text("Open ${spec.displayName}") }
                    }
                }
            }
            if (message.isNotEmpty()) Text(message)
        }
    }
}
