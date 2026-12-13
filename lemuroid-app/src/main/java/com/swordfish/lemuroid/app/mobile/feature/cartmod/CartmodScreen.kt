package com.swordfish.lemuroid.app.mobile.feature.cartmod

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
import com.swordfish.lemuroid.BuildConfig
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
    cartridgeId: String? = null,
    onChooseSource: () -> Unit = {},
    onRefreshSources: () -> Unit = {},
    visibility: VaultVisibility? = null,
    onOpenConsoleManager: (() -> Unit)? = null,
    onOpenStorageBrowser: (() -> Unit)? = null,
    onOpenPcFiles: (() -> Unit)? = null,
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
    var revision by remember { mutableStateOf(0) }
    var selectedFolder by remember { mutableStateOf<androidx.documentfile.provider.DocumentFile?>(null) }
    var page by rememberSaveable { mutableStateOf(initialPage) }
    androidx.compose.runtime.LaunchedEffect(initialPage) {
        if (initialPage != "home") {
            page = initialPage
            onInitialPageConsumed?.invoke()
        }
    }
    BackHandler(enabled = cartridgeId == null && page != "home") { page = "home" }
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
                if (cartridgeId == null && page == "home") {
                    val pcCount =
                        games.count {
                            it.systemId == com.swordfish.lemuroid.lib.library.SystemID.DOS.dbname
                        }
                    val pcSubtitle =
                        if (pcCount > 0) {
                            "$pcCount PC cartridge(s) · Add from folder or disc"
                        } else {
                            "Add from game folder, executable, or disc"
                        }
                    VaultDestinationRow(
                        VaultDestination(
                            "ROM Library",
                            "Folder and refresh",
                            R.drawable.cartdeck_brand_shelf,
                            "library",
                        ),
                        VaultDestination("PC Games", pcSubtitle, R.drawable.cartdeck_action_controller, "pc"),
                    ) { page = it }
                    VaultDestinationRow(
                        VaultDestination(
                            "Disc Media",
                            "PC ISO or installer",
                            R.drawable.cartdeck_brand_cartvault,
                            "disc",
                        ),
                        VaultDestination(
                            "Sources",
                            "Browse and discover",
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
                        if (visibility != null) {
                            VaultDestination(
                                "Recovery",
                                "Hidden and deleted",
                                R.drawable.cartdeck_action_refresh,
                                "recovery",
                            )
                        } else {
                            null
                        },
                    ) { page = it }
                    onOpenDeviceFit?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("DeviceFit") }
                    }
                    onOpenDeviceSetup?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("Device Setup") }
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
                    if (cartridgeId == null) {
                        TextButton(onClick = { page = "home" }) { Text("Back to CARTVAULT") }
                    }
                    when {
                        cartridgeId != null || page == "pc" -> {
                            Text(
                                if (games.any { it.systemId == "dos" }) "PC Games" else "Add PC Game",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            if (cartridgeId == null) {
                                PcWineImportSettings(
                                    enabled = true,
                                    librarySyncInProgress = librarySyncInProgress,
                                    onImported = {
                                        revision++
                                        selectedFolder = null
                                    },
                                    selectedFolder = selectedFolder,
                                    games = games,
                                    onPlayCartridge = onOpenGuest,
                                    onOpenShelf = onOpenShelf,
                                    nativeRuntimeBundled = BuildConfig.PC_WINE_NATIVE_ENABLED,
                                )
                                Text(
                                    "Other PC Setup Routes",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    "For classic DOS / Windows disc images (ISO) running via DOSBox Pure " +
                                        "with a persistent guest drive. " +
                                        "Wine folder games use Select Game Folder above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { page = "disc" }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Disc Image or Installer (ISO)")
                                }
                            }
                            PcWindowsSetupSettings(
                                enabled = true,
                                revision = revision,
                                cartridgeId = cartridgeId,
                                games = games,
                                onOpenGuest = onOpenGuest,
                            )
                            if (onOpenPcFiles != null) {
                                OutlinedButton(onClick = onOpenPcFiles, modifier = Modifier.fillMaxWidth()) {
                                    Text("Browse PC files")
                                }
                            }
                            OutlinedButton(onClick = onOpenShelf, modifier = Modifier.fillMaxWidth()) {
                                Text("Return to Shelf")
                            }
                            CartmodFaq()
                        }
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
                            VaultSourceBrowser(
                                enabled = enabled,
                                onPrepare =
                                    if (BuildConfig.PC_WINE_NATIVE_ENABLED) {
                                        { folder ->
                                            selectedFolder = folder
                                            page = "pc"
                                        }
                                    } else {
                                        null
                                    },
                            )
                        }
                        page == "disc" -> {
                            Text("Disc Media", style = MaterialTheme.typography.titleLarge)
                            PcImportSettings(enabled = enabled, onImported = { revision++ })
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
