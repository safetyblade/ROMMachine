package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagement
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** Preparation remains separate from normal Shelf gameplay and runtime ownership. */
@Composable
internal fun CartvaultScreen(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    games: List<Game>,
    onOpenGuest: (Game) -> Unit,
    onOpenShelf: () -> Unit,
    onChooseSource: () -> Unit = {},
    onRefreshSources: () -> Unit = {},
    visibility: VaultVisibility? = null,
    onOpenConsoleManager: (() -> Unit)? = null,
    onOpenStorageBrowser: (() -> Unit)? = null,
    onOpenDeviceFit: (() -> Unit)? = null,
    onOpenDeviceSetup: (() -> Unit)? = null,
    onOpenSystemManagement: (() -> Unit)? = null,
    initialPage: String = "home",
    onInitialPageConsumed: (() -> Unit)? = null,
    librarySyncInProgress: Boolean = !enabled,
    authoriseVita: suspend () -> Boolean = { false },
    onVitaCatalogueChanged: suspend (Boolean) -> Unit = {},
    onOpenVitaFirmware: (() -> Unit)? = null,
    onOpenCartridge: (Game) -> Unit = onOpenGuest,
    onOpenSafeSave: (() -> Unit)? = null,
) {
    var page by rememberSaveable { mutableStateOf(initialPage) }
    androidx.compose.runtime.LaunchedEffect(initialPage) {
        if (initialPage != "home") {
            page = initialPage
            onInitialPageConsumed?.invoke()
        }
    }
    BackHandler(enabled = page != "home") { page = "home" }
    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page == "home") {
                    VaultDestinationRow(
                        VaultDestination(
                            "ROM Library",
                            "Folder and refresh",
                            R.drawable.cartdeck_brand_shelf,
                            "library",
                        ),
                        VaultDestination(
                            "Sources",
                            "Browse source folders",
                            R.drawable.cartdeck_action_search,
                            "sources",
                        ),
                    ) { page = it }
                    VaultDestinationRow(
                        VaultDestination(
                            "PlayStation Vita",
                            "Install games and manage installed titles",
                            R.drawable.cartdeck_action_controller,
                            "vita",
                        ),
                        VaultDestination(
                            "PlayStation 3",
                            "Firmware, licences and PS3 saves (Experimental)",
                            R.drawable.cartdeck_action_controller,
                            "ps3",
                        ),
                    ) { page = it }
                    if (visibility != null) {
                        VaultDestinationRow(
                            VaultDestination(
                                "Recovery",
                                "Hidden and deleted",
                                R.drawable.cartdeck_action_refresh,
                                "recovery",
                            ),
                            null,
                        ) { page = it }
                    }
                    onOpenDeviceFit?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("DeviceFit") }
                    }
                    onOpenDeviceSetup?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("Device Setup") }
                    }
                    if (onOpenSystemManagement != null && onOpenConsoleManager != null) {
                        Text("System Management changes which consoles appear. Console Manager manages their files.")
                    }
                    onOpenSystemManagement?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("System Management") }
                    }
                    if (onOpenConsoleManager != null) {
                        OutlinedButton(onClick = onOpenConsoleManager, modifier = Modifier.fillMaxWidth()) {
                            Text("Console Manager")
                        }
                    }
                    if (onOpenStorageBrowser != null) {
                        OutlinedButton(onClick = onOpenStorageBrowser, modifier = Modifier.fillMaxWidth()) {
                            Text("Storage Browser")
                        }
                    }
                } else {
                    TextButton(onClick = { page = "home" }) { Text("Back to CARTVAULT") }
                    when {
                        page == "vita" -> {
                            val context = LocalContext.current
                            var nativeTitles by remember {
                                mutableStateOf(VitaInstalledCatalogue.read(context))
                            }
                            VitaManagement(
                                authorise = authoriseVita,
                                onCatalogueChanged = { explicit ->
                                    nativeTitles = VitaInstalledCatalogue.read(context)
                                    onVitaCatalogueChanged(explicit)
                                },
                                contentManagement = true,
                                onOpenFirmware = onOpenVitaFirmware,
                            ) { ready ->
                                VitaLibrary(nativeTitles, games, enabled, ready, onOpenGuest, onOpenCartridge)
                            }
                            onOpenStorageBrowser?.let { open ->
                                TextButton(
                                    onClick = open,
                                ) { Text("Storage · ${context.filesDir.usableSpace / 1048576} MiB free") }
                            }
                            onOpenSafeSave?.let { open ->
                                TextButton(onClick = open) { Text("SafeSave · Vita native saves") }
                            }
                            OutlinedButton(onClick = onOpenShelf, modifier = Modifier.fillMaxWidth()) {
                                Text("Return to Shelf")
                            }
                        }
                        page == "ps3" -> {
                            com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management(
                                authorise = authoriseVita,
                            )
                            onOpenSafeSave?.let { open ->
                                TextButton(onClick = open) { Text("SafeSave · backup library") }
                            }
                            OutlinedButton(onClick = onOpenShelf, modifier = Modifier.fillMaxWidth()) {
                                Text("Return to Shelf")
                            }
                        }
                        page == "library" -> {
                            Text("ROM Library", style = MaterialTheme.typography.titleLarge)
                            OutlinedButton(
                                onClick = onChooseSource,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Choose library folder")
                            }
                            OutlinedButton(
                                onClick = onRefreshSources,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Refresh library")
                            }
                        }
                        page == "sources" -> {
                            VaultSourceBrowser(enabled = enabled)
                        }
                        page == "recovery" -> {
                            visibility?.let { VaultRecoveryPanel(games, it, enabled, onRefreshSources) }
                        }
                    }
                }
            }
        }
    }
}

private data class VaultDestination(val title: String, val description: String, val icon: Int, val page: String)

@Composable
private fun VaultDestinationRow(
    first: VaultDestination,
    second: VaultDestination?,
    onOpen: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VaultDestinationTile(first, Modifier.weight(1f), onOpen)
        if (second != null) {
            VaultDestinationTile(second, Modifier.weight(1f), onOpen)
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun VaultDestinationTile(
    destination: VaultDestination,
    modifier: Modifier,
    onOpen: (String) -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 112.dp),
        onClick = { onOpen(destination.page) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(
                painterResource(destination.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                destination.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                destination.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun WorkshopPanel(
    title: String,
    subtitle: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide details" else "Open")
            }
            if (expanded) content()
        }
    }
}

@Composable
private fun VitaLibrary(
    nativeTitles: List<VitaInstalledCatalogue.Title>?,
    games: List<Game>,
    enabled: Boolean,
    ready: Boolean,
    onOpenGuest: (Game) -> Unit,
    onOpenCartridge: (Game) -> Unit,
) {
    val context = LocalContext.current
    val titles = nativeTitles
    Text(
        "Installed games · ${titles?.size ?: "—"}",
        style = MaterialTheme.typography.titleMedium,
    )
    when {
        titles == null -> Text("Refresh to check this device for installed games.")
        titles.isEmpty() -> Text("Install a game to create your first Vita cartridge.")
        else -> {
            val byId =
                remember(games) {
                    games.associateBy {
                        VitaLaunchContract.titleId(it.systemId, it.fileUri)
                    }
                }
            var limit by remember(titles) { mutableStateOf(12) }
            titles.take(limit).forEach { title ->
                val game = byId[title.id]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val fallback =
                                painterResource(
                                    com.swordfish.lemuroid.lib.R.drawable.game_system_vita,
                                )
                            val icon =
                                java.io.File(
                                    context.filesDir,
                                    "cartdeck/vita-owner/vita/ux0/app/${title.id}/sce_sys/icon0.png",
                                )
                            coil.compose.AsyncImage(
                                model = icon,
                                contentDescription = null,
                                placeholder = fallback,
                                error = fallback,
                                modifier = Modifier.size(58.dp),
                            )
                            Column {
                                Text(
                                    title.name,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(title.id, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (game != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                androidx.compose.material3.Button(
                                    onClick = { onOpenGuest(game) },
                                    enabled = enabled && ready,
                                ) { Text("Play") }
                                TextButton(
                                    onClick = { onOpenCartridge(game) },
                                    enabled = enabled,
                                ) {
                                    Text("Open Cartridge")
                                }
                            }
                        } else {
                            Text("Installed · refresh to reconcile Shelf")
                        }
                    }
                }
            }
            if (limit < titles.size) {
                TextButton(
                    onClick = { limit += 12 },
                ) { Text("Show more games") }
            }
        }
    }
}
