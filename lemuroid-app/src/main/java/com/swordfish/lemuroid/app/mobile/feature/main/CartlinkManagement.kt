package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var packs by remember { mutableStateOf(CartlinkPackStore.list(context)) }
    var webPlugins by remember { mutableStateOf(CartlinkWebStore.list(context)) }
    var manifestUrl by remember { mutableStateOf("") }
    var reviewedManifest by remember { mutableStateOf<Pair<String, CartlinkWebManifest>?>(null) }
    val importWebManifest =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                pending = true
                reviewedManifest = null
                scope.launch {
                    try {
                        if (!CartlinkPackStore.allowed(context)) {
                            message = "Manager approval required."
                        } else {
                            val raw =
                                withContext(Dispatchers.IO) {
                                    requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                                        CartlinkPackStore.readBounded(stream)
                                    }
                                }
                            reviewedManifest = raw to CartlinkWebStore.parse(raw)
                            message = "Review the provider and approve installation."
                        }
                    } catch (e: Exception) {
                        message = "Manifest not loaded: ${e.message ?: "invalid manifest"}"
                    } finally {
                        pending = false
                    }
                }
            }
        }
    val importPack =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                pending = true
                scope.launch {
                    try {
                        if (!authorise() || !CartlinkPackStore.allowed(context)) {
                            message = "Manager approval required."
                        } else {
                            val pack =
                                withContext(Dispatchers.IO) {
                                    val raw =
                                        requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                            CartlinkPackStore.readBounded(it)
                                        }
                                    CartlinkPackStore.install(context, raw)
                                }
                            packs = CartlinkPackStore.list(context)
                            message = "${pack.name} installed. Assign it from a cartridge or Game Menu."
                        }
                    } catch (e: Exception) {
                        message = "Pack not installed: ${e.message ?: "invalid pack"}"
                    } finally {
                        pending = false
                    }
                }
            }
        }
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
                                        if (authorise() && CartlinkPackStore.allowed(context)) {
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
            if (CartlinkPackStore.allowed(context)) {
                key(packs, webPlugins) {
                    CartlinkDirectoryPanel(
                        authorise = authorise,
                        onInstalled = {
                            packs = CartlinkPackStore.list(context)
                            webPlugins = CartlinkWebStore.list(context)
                            message = "Reviewed plugin installed. Assign it from the Game Menu."
                        },
                        enabled = !pending,
                    )
                }
                Text("Community web companions", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Install from an HTTPS manifest hosted on Vercel, Netlify, Cloudflare Pages or GitHub Pages. " +
                        "These providers run third-party code; only approve sources you trust.",
                )
                OutlinedTextField(
                    value = manifestUrl,
                    onValueChange = {
                        manifestUrl = it.take(512)
                        reviewedManifest = null
                    },
                    label = { Text("Plugin manifest URL") },
                    singleLine = true,
                    enabled = !pending,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    enabled = !pending && manifestUrl.isNotBlank(),
                    onClick = {
                        pending = true
                        reviewedManifest = null
                        scope.launch {
                            try {
                                if (!authorise() || !CartlinkPackStore.allowed(context)) {
                                    message = "Manager approval required."
                                } else {
                                    val raw =
                                        withContext(Dispatchers.IO) {
                                            CartlinkWebStore.download(manifestUrl.trim())
                                        }
                                    reviewedManifest = raw to CartlinkWebStore.parse(raw)
                                    message = "Review the provider and approve installation."
                                }
                            } catch (e: Exception) {
                                message = "Manifest not loaded: ${e.message ?: "invalid manifest"}"
                            } finally {
                                pending = false
                            }
                        }
                    },
                ) { Text("Review web plugin") }
                OutlinedButton(
                    enabled = !pending,
                    onClick = { importWebManifest.launch("application/json") },
                ) { Text("Import web manifest file") }
                reviewedManifest?.let { (raw, manifest) ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(manifest.name, style = MaterialTheme.typography.titleMedium)
                            Text("ID: ${manifest.id} · Version: ${manifest.version}")
                            Text("Origin: ${manifest.host}")
                            Text("Entry: ${manifest.entryUrl}")
                            Text("Games: ${manifest.games.joinToString()}")
                            Text("Capabilities: ${manifest.capabilities.sorted().joinToString()}")
                            Text("License: ${manifest.license}")
                            Text(
                                "Online, same-origin access only. " +
                                    "No ROM/save access, persistent web storage or JUNIOR access.",
                            )
                            Button(enabled = !pending, onClick = {
                                pending = true
                                scope.launch {
                                    try {
                                        if (authorise() && CartlinkPackStore.allowed(context)) {
                                            val installed =
                                                withContext(Dispatchers.IO) {
                                                    CartlinkWebStore.install(context, raw)
                                                }
                                            webPlugins = CartlinkWebStore.list(context)
                                            reviewedManifest = null
                                            message = "${installed.name} installed. Assign it in the Game Menu."
                                        } else {
                                            message = "Manager approval required."
                                        }
                                    } catch (e: Exception) {
                                        message = "Plugin not installed: ${e.message ?: "invalid manifest"}"
                                    } finally {
                                        pending = false
                                    }
                                }
                            }) { Text("Approve and install") }
                            OutlinedButton(
                                enabled = !pending,
                                onClick = { reviewedManifest = null },
                            ) { Text("Cancel") }
                        }
                    }
                }
                for (plugin in webPlugins) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${plugin.version} · ${plugin.host} · ${plugin.license}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(enabled = !pending, onClick = {
                                pending = true
                                scope.launch {
                                    try {
                                        if (authorise() && CartlinkPackStore.allowed(context)) {
                                            withContext(Dispatchers.IO) { CartlinkWebStore.remove(context, plugin.id) }
                                            webPlugins = CartlinkWebStore.list(context)
                                            message = "Removed ${plugin.name}."
                                        } else {
                                            message = "Approval required"
                                        }
                                    } catch (e: Exception) {
                                        message = "Removal failed: ${e.message ?: "unknown error"}"
                                    } finally {
                                        pending = false
                                    }
                                }
                            }) { Text("Remove web plugin") }
                        }
                    }
                }
                Text("Community data packs", style = MaterialTheme.typography.titleLarge)
                Text("Import a CARTLINK JSON pack. Data only; no external code or ROM access.")
                OutlinedButton(
                    enabled = !pending,
                    onClick = { importPack.launch("application/json") },
                ) { Text("Import plugin pack") }
                for (pack in packs) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(pack.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${pack.version} · ${pack.records.size} records · ${pack.license}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(enabled = !pending, onClick = {
                                pending = true
                                scope.launch {
                                    try {
                                        if (authorise()) {
                                            withContext(Dispatchers.IO) { CartlinkPackStore.remove(context, pack.id) }
                                            packs = CartlinkPackStore.list(context)
                                            message = "Removed ${pack.name}."
                                        } else {
                                            message = "Approval required"
                                        }
                                    } finally {
                                        pending = false
                                    }
                                }
                            }) { Text("Remove pack") }
                        }
                    }
                }
            }
        }
    }
}
