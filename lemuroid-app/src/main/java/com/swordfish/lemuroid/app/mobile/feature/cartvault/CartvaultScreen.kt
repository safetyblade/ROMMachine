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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.console.ReadinessStatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagement
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management
import com.swordfish.lemuroid.app.shared.game.ExperimentalConsoles
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game

/**
 * Primary operational home for games, installation, console management, storage and recovery
 * (FINISH-QA-02A / 02G). Routes PlayStation Vita and PlayStation 3 straight to their unified
 * four-tab console management destinations without redirecting setup to general BIOS Management.
 */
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
    titleDatabase: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase? = null,
    onVitaCatalogueChanged: suspend (Boolean) -> Unit = {},
    onOpenVitaFirmware: (() -> Unit)? = null,
    onOpenCartridge: (Game) -> Unit = onOpenGuest,
    onOpenSafeSave: (() -> Unit)? = null,
    onOpenHelp: ((String) -> Unit)? = null,
) {
    var page by rememberSaveable { mutableStateOf(initialPage) }
    LaunchedEffect(initialPage) {
        if (initialPage != "home") {
            page = initialPage
            onInitialPageConsumed?.invoke()
        }
    }
    BackHandler(enabled = page != "home") { page = "home" }

    val context = LocalContext.current
    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            if (page == "screenshots") {
                ScreenshotGallery { page = "home" }
                return@Surface
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page == "home") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "CARTVAULT",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Games, console setup, storage and recovery",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (onOpenHelp != null) {
                            OutlinedButton(
                                onClick = { onOpenHelp("supported_consoles") },
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("Help")
                            }
                        }
                    }

                    Text(
                        "Library & sources",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    VaultDestinationRow(
                        VaultDestination(
                            "ROM Library",
                            "Folder selection and library refresh",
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
                            "Screenshots",
                            "Game pictures for this player",
                            R.drawable.ic_menu_image,
                            "screenshots",
                        ),
                        visibility?.let {
                            VaultDestination(
                                "Recovery",
                                "Hidden and deleted cartridges",
                                R.drawable.cartdeck_action_refresh,
                                "recovery",
                            )
                        },
                    ) { page = it }

                    Text(
                        "Console management",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val vitaEnabled = NativeGameSystems.active(VitaLaunchContract.SYSTEM_ID)
                    val ps3Enabled = ExperimentalConsoles.allowed(context, SystemID.PLAYSTATION_3.dbname)
                    VaultDestinationRow(
                        VaultDestination(
                            title = "PlayStation Vita",
                            description = "Setup, firmware, fonts & games",
                            icon = com.swordfish.lemuroid.lib.R.drawable.game_system_vita,
                            page = "vita",
                            badge = if (vitaEnabled) "Supported" else "Unavailable",
                            badgeTone = if (vitaEnabled) StatusTone.POSITIVE else StatusTone.WARNING,
                        ),
                        if (!NativeGameSystems.ps3Active) {
                            null
                        } else {
                            VaultDestination(
                                title = "PlayStation 3",
                                description = "ARMSX3, RPCS3 Libretro & saves",
                                icon = com.swordfish.lemuroid.lib.R.drawable.game_system_ps3,
                                page = "ps3",
                                badge = if (ps3Enabled) "Experimental · Enabled" else "Experimental · Disabled",
                                badgeTone = if (ps3Enabled) StatusTone.POSITIVE else StatusTone.WARNING,
                            )
                        },
                    ) { page = it }

                    VaultDestinationTile(
                        VaultDestination(
                            "Wii — Riivolution",
                            "Import patches and manage modified cartridges",
                            com.swordfish.lemuroid.lib.R.drawable.game_system_wii,
                            "rii",
                        ),
                        Modifier.fillMaxWidth(),
                    ) { page = it }
                    Text(
                        "System & storage tools",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        onOpenDeviceFit?.let { open ->
                            SystemToolRow(
                                title = "DeviceFit",
                                subtitle = "Hardware capability and compatibility recommendations",
                                onClick = open,
                            )
                        }
                        onOpenDeviceSetup?.let { open ->
                            SystemToolRow(
                                title = "Device Setup",
                                subtitle = "Required and recommended CARTDECK configuration",
                                onClick = open,
                            )
                        }
                        onOpenSystemManagement?.let { open ->
                            SystemToolRow(
                                title = "System Management",
                                subtitle = "Control console visibility and Shelf access",
                                onClick = open,
                            )
                        }
                        onOpenConsoleManager?.let { open ->
                            SystemToolRow(
                                title = "Console Manager",
                                subtitle = "Authoritative console volumes, inventory and readiness",
                                onClick = open,
                            )
                        }
                        onOpenVitaFirmware?.let { open ->
                            SystemToolRow(
                                title = "BIOS Management",
                                subtitle = "Classic system-file requirements and setup entry points",
                                onClick = open,
                            )
                        }
                        onOpenStorageBrowser?.let { open ->
                            SystemToolRow(
                                title = "Storage Browser",
                                subtitle = "Inspect file locations, storage usage and safe cache",
                                onClick = open,
                            )
                        }
                    }
                } else {
                    TextButton(
                        onClick = { page = "home" },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text("‹ Back to CARTVAULT")
                    }
                    when (page) {
                        "rii" ->
                            com.swordfish.lemuroid.app.mobile.feature.main.WiiManagement(
                                games,
                                titleDatabase,
                                enabled,
                                authoriseVita,
                                onOpenGuest,
                            )
                        "vita" -> {
                            VitaManagement(
                                titleDatabase = titleDatabase,
                                authorise = authoriseVita,
                                onCatalogueChanged = onVitaCatalogueChanged,
                                contentManagement = true,
                                onOpenFirmware = onOpenVitaFirmware,
                                games = games,
                                actionsEnabled = enabled,
                                onOpenGuest = onOpenGuest,
                                onOpenCartridge = onOpenCartridge,
                                onOpenStorageBrowser = onOpenStorageBrowser,
                                onOpenSafeSave = onOpenSafeSave,
                                onOpenShelf = onOpenShelf,
                                onOpenHelp = onOpenHelp,
                            )
                        }
                        "ps3" ->
                            if (NativeGameSystems.ps3Active) {
                                Ps3Management(
                                    authorise = authoriseVita,
                                    games = games,
                                    onOpenGuest = onOpenGuest,
                                    onOpenCartridge = onOpenCartridge,
                                    onOpenSafeSave = onOpenSafeSave,
                                    onOpenStorageBrowser = onOpenStorageBrowser,
                                    onOpenShelf = onOpenShelf,
                                    onOpenHelp = onOpenHelp,
                                )
                            }
                        "library" -> {
                            Text("ROM Library", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Choose your local ROM directory or refresh Shelf without altering manual sections.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onChooseSource,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Choose library folder")
                            }
                            OutlinedButton(
                                onClick = onRefreshSources,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Refresh library")
                            }
                        }
                        "sources" -> {
                            VaultSourceBrowser(enabled = enabled)
                        }
                        "recovery" -> {
                            visibility?.let { VaultRecoveryPanel(games, it, enabled, onRefreshSources) }
                        }
                    }
                }
            }
        }
    }
}

private data class VaultDestination(
    val title: String,
    val description: String,
    val icon: Int,
    val page: String,
    val badge: String? = null,
    val badgeTone: StatusTone = StatusTone.NEUTRAL,
)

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
        modifier = modifier.heightIn(min = 118.dp),
        onClick = { onOpen(destination.page) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                painterResource(destination.icon),
                contentDescription = null,
                tint =
                    if (destination.page == "vita" || destination.page == "ps3") {
                        androidx.compose.ui.graphics.Color.Unspecified
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                modifier = Modifier.size(28.dp),
            )
            Text(
                destination.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                destination.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!destination.badge.isNullOrBlank()) {
                ReadinessStatusPill(label = destination.badge, tone = destination.badgeTone)
            }
        }
    }
}

@Composable
private fun SystemToolRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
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
