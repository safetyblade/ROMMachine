package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.swordfish.lemuroid.app.shared.cartvault.ByteFormat
import com.swordfish.lemuroid.app.shared.filemanager.StorageManagementInventory
import com.swordfish.lemuroid.app.shared.filemanager.StorageManagementSnapshot
import com.swordfish.lemuroid.app.shared.game.ExperimentalConsoles
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    patchBaseId: String? = null,
    onInitialPageConsumed: (() -> Unit)? = null,
    librarySyncInProgress: Boolean = !enabled,
    authoriseVita: suspend () -> Boolean = { false },
    storageDeleter: com.swordfish.lemuroid.app.shared.library.GameDeleter? = null,
    titleDatabase: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase? = null,
    onVitaCatalogueChanged: suspend (Boolean) -> Unit = {},
    onOpenVitaFirmware: (() -> Unit)? = null,
    onOpenCartridge: (Game) -> Unit = onOpenGuest,
    onOpenSafeSave: (() -> Unit)? = null,
    onOpenHelp: ((String) -> Unit)? = null,
    restartModified: ((Game) -> Unit)? = null,
) {
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var fromLibrary by rememberSaveable { mutableStateOf(false) }
    var archiveReturn by rememberSaveable { mutableStateOf("home") }
    var requestedGame by rememberSaveable { mutableStateOf(patchBaseId) }
    LaunchedEffect(initialPage) {
        if (initialPage != "home") {
            fromLibrary = false
            page = initialPage
            requestedGame = patchBaseId
            onInitialPageConsumed?.invoke()
        }
    }
    BackHandler(enabled = page != "home") {
        page =
            when {
                page == "archive" -> archiveReturn
                fromLibrary -> "library"
                else -> "home"
            }
        fromLibrary = false
        requestedGame = null
    }

    val context = LocalContext.current
    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            if (page == "managed" || page == "health") {
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                    ManagedStorage(
                        games,
                        titleDatabase,
                        storageDeleter,
                        requestedGame,
                        onOpenSafeSave,
                        onOpenStorageBrowser,
                        onOpenConsoleManager,
                        visibility,
                        authoriseVita, page == "health", onChooseSource, onRefreshSources, librarySyncInProgress,
                    ) { page = it }
                }
                return@Surface
            }
            if (page == "controllers") {
                ControllerLibrary { page = "home" }
                return@Surface
            }
            if (page == "screenshots") {
                ScreenshotGallery(games) { page = "home" }
                return@Surface
            }
            if (page == "archive" && (titleDatabase == null || !enabled)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Wait for library setup or refresh to finish, then try again.")
                    OutlinedButton(onClick = { page = archiveReturn }) { Text("Back") }
                }
                return@Surface
            }
            if (page == "archive" && titleDatabase != null) {
                ArchiveInstallation(
                    titleDatabase,
                    authoriseVita,
                    onOpenGuest,
                    onOpenCartridge,
                    onOpenShelf,
                ) { page = archiveReturn }
                return@Surface
            }
            if (page == "patch" || page == "editionContent") {
                Cartpatch(
                    games, titleDatabase, enabled, authoriseVita, onOpenGuest, onOpenCartridge, onOpenShelf,
                    requestedGame.takeIf { page == "patch" },
                    fromLibrary,
                    requestedGame.takeIf { page == "editionContent" }, {
                        page = if (fromLibrary) "library" else "home"
                        fromLibrary = false
                        requestedGame = null
                    },
                )
                return@Surface
            }
            val scroll = rememberScrollState()
            LaunchedEffect(page) { scroll.scrollTo(0) }
            val gap = if (com.swordfish.lemuroid.app.mobile.feature.main.compactProductHeight()) 6.dp else 12.dp
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                if (page == "home") {
                    VaultSection("Library")
                    VaultDestinationRow(
                        VaultDestination(
                            "Game Library",
                            "Folders, sources and refresh",
                            R.drawable.cartdeck_brand_shelf,
                            "library",
                        ),
                        VaultDestination(
                            "Screenshots",
                            "Pictures for this player",
                            R.drawable.ic_menu_image,
                            "screenshots",
                        ),
                    ) { page = it }
                    VaultSection("Console Management")
                    VaultDestinationRow(
                        VaultDestination(
                            "Consoles",
                            "Readiness, visibility and storage",
                            R.drawable.cartdeck_brand_cartvault,
                            "consoles",
                        ),
                        VaultDestination(
                            "Controller Management",
                            "Saved controllers and mappings",
                            R.drawable.cartdeck_action_controller,
                            "controllers",
                        ),
                    ) { page = it }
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
                        VaultDestination(
                            title = "Wii — Riivolution",
                            description = "Import patches & manage cartridges",
                            icon = com.swordfish.lemuroid.lib.R.drawable.game_system_wii,
                            page = "rii",
                            badge = "${games.count(Riivolution::installed)} installed",
                            badgeTone = StatusTone.INFO,
                        ),
                    ) { page = it }
                    if (NativeGameSystems.ps3Active) {
                        VaultDestinationRow(
                            VaultDestination(
                                title = "PlayStation 3",
                                description = "ARMSX3, RPCS3 Libretro & saves",
                                icon = com.swordfish.lemuroid.lib.R.drawable.game_system_ps3,
                                page = "ps3",
                                badge = if (ps3Enabled) "Experimental · Enabled" else "Experimental · Disabled",
                                badgeTone = if (ps3Enabled) StatusTone.POSITIVE else StatusTone.WARNING,
                            ),
                            null,
                        ) { page = it }
                    }
                    VaultDestinationRow(
                        VaultDestination(
                            "CARTPATCH",
                            "Create offline editions",
                            R.drawable.cartdeck_action_edit,
                            "patch",
                        ),
                        onOpenVitaFirmware?.let {
                            VaultDestination(
                                "BIOS & Firmware",
                                "System files and setup",
                                R.drawable.cartdeck_brand_settings,
                                "bios",
                            )
                        },
                    ) { if (it == "bios") onOpenVitaFirmware?.invoke() else page = it }
                    VaultSection("Device & Storage")
                    VaultDestinationRow(
                        VaultDestination(
                            "Storage Management",
                            "Storage Manager · games and cleanup",
                            R.drawable.cartdeck_action_folder,
                            "managed",
                        ),
                        visibility?.let {
                            VaultDestination(
                                "Recovery",
                                "Hidden and deleted cartridges",
                                R.drawable.cartdeck_action_undo,
                                "recovery",
                            )
                        },
                    ) { page = it }
                    if (onOpenDeviceFit != null) {
                        VaultDestinationRow(
                            VaultDestination(
                                "DeviceFit",
                                "Hardware and compatibility",
                                R.drawable.cartdeck_action_search,
                                "fit",
                            ),
                            onOpenDeviceSetup?.let {
                                VaultDestination(
                                    "Device Setup",
                                    "Configuration",
                                    R.drawable.cartdeck_brand_settings,
                                    "setup",
                                )
                            },
                        ) { if (it == "fit") onOpenDeviceFit() else onOpenDeviceSetup?.invoke() }
                    }
                } else {
                    TextButton(
                        onClick = {
                            page = if (fromLibrary) "library" else "home"
                            fromLibrary = false
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (fromLibrary) "‹ Back to Game Library" else "‹ Back to CARTVAULT")
                    }
                    when (page) {
                        "consoles" -> {
                            VaultSection("Consoles")
                            onOpenConsoleManager?.let {
                                SystemToolRow(
                                    "Inventory and readiness",
                                    "Console storage, installed content and requirements",
                                    it,
                                )
                            }
                            onOpenSystemManagement?.let {
                                SystemToolRow(
                                    "Enablement and visibility",
                                    "Choose which consoles appear on Shelf",
                                    it,
                                )
                            }
                        }
                        "checksum" ->
                            DiscVerification(
                                {
                                    com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess.permitted(
                                        context,
                                    )
                                },
                                enabled,
                            )
                        "rii" ->
                            com.swordfish.lemuroid.app.mobile.feature.main.WiiManagement(
                                games,
                                titleDatabase,
                                enabled,
                                authoriseVita,
                                onOpenGuest,
                                restartModified,
                            )
                        "vita" -> {
                            VitaManagement(
                                initialDataTitle =
                                    games.firstOrNull { it.cartridgeId == requestedGame }?.let {
                                        VitaLaunchContract.titleId(it.systemId, it.fileUri)
                                    },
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
                        "library", "sources" -> {
                            Text("Game Library", style = MaterialTheme.typography.titleLarge)
                            com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                "guide_2",
                                "Which files do I need?",
                            )
                            VaultSection("Add games from a folder")
                            Text(
                                "Scan the parent folder and its subfolders in place. " +
                                    "Keep the drive connected and disc tracks together.",
                            )
                            OutlinedButton(
                                onClick = onChooseSource,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Choose library folder")
                            }
                            VaultSection("Install games from an archive")
                            Text(
                                "Choose a ZIP or 7z of playable games. " +
                                    "Review space for the managed copy before installing.",
                            )
                            OutlinedButton(
                                onClick = {
                                    archiveReturn = "library"
                                    page = "archive"
                                },
                                enabled = enabled && titleDatabase != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Install from archive") }
                            SystemToolRow(
                                "Add a complete modified game",
                                "CARTPATCH → Create patched cartridge → Game. " +
                                    "Choose the PSP parent folder or complete package.",
                            ) {
                                fromLibrary = true
                                page = "patch"
                            }
                            SystemToolRow(
                                "Modify an existing game",
                                "CARTPATCH → Create patched cartridge. " +
                                    "Choose the original first, then its patch or PSP replacements.",
                            ) {
                                fromLibrary = true
                                page = "patch"
                            }
                            SystemToolRow(
                                "Wii — Riivolution",
                                "Keep the original disc available and import a Riivolution ZIP.",
                            ) {
                                fromLibrary = true
                                page = "rii"
                            }
                            VaultSection("Add extra game content")
                            onOpenStorageBrowser?.let { open ->
                                SystemToolRow(
                                    "Storage Browser",
                                    "Open Console storage for extracted Wii U add-ons " +
                                        "or Xbox 360 updates and DLC.",
                                    open,
                                )
                            }
                            if (NativeGameSystems.active(VitaLaunchContract.SYSTEM_ID)) {
                                SystemToolRow(
                                    "PlayStation Vita",
                                    "Choose an installed game for additional data, or set up a new port.",
                                ) {
                                    fromLibrary = true
                                    page = "vita"
                                }
                            }
                            SystemToolRow(
                                "PSP content",
                                "Select the modified edition in CARTPATCH to manage DLC or repair resources.",
                            ) {
                                fromLibrary = true
                                page = "patch"
                            }
                            com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                "guide_6",
                                "Game data and folder examples",
                            )
                            VaultSection("Existing library")
                            if (titleDatabase != null) OwnershipReview(titleDatabase, enabled, authoriseVita)
                            if (titleDatabase != null) RemovedGames(titleDatabase, enabled, authoriseVita)
                            OutlinedButton(
                                onClick = onRefreshSources,
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Refresh library")
                            }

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

internal data class VaultDestination(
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
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (density.fontScale > 1.25f) {
        VaultDestinationTile(first, Modifier.fillMaxWidth(), onOpen)
        if (second != null) VaultDestinationTile(second, Modifier.fillMaxWidth(), onOpen)
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VaultDestinationTile(first, Modifier.weight(1f), onOpen)
        if (second != null) {
            VaultDestinationTile(second, Modifier.weight(1f), onOpen)
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun VaultDestinationTile(
    destination: VaultDestination,
    modifier: Modifier,
    onOpen: (String) -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 104.dp),
        onClick = { onOpen(destination.page) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(
                painterResource(destination.icon),
                contentDescription = null,
                tint =
                    if (destination.badge != null) {
                        androidx.compose.ui.graphics.Color.Unspecified
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                modifier = Modifier.size(22.dp),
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
internal fun SystemToolRow(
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

@Composable
private fun ManagedStorage(
    games: List<Game>,
    db: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase?,
    deleter: com.swordfish.lemuroid.app.shared.library.GameDeleter?,
    initial: String?,
    saves: (() -> Unit)?,
    browser: (() -> Unit)?,
    consoles: (() -> Unit)?,
    visibility: VaultVisibility?,
    authorise: suspend () -> Boolean,
    startHealth: Boolean,
    choose: () -> Unit,
    scan: () -> Unit,
    scanning: Boolean,
    navigate: (String) -> Unit,
) {
    val context = LocalContext.current
    var revision by rememberSaveable { mutableStateOf(0) }
    var measured by androidx.compose.runtime.remember(revision) { mutableStateOf(false) }
    var last by androidx.compose.runtime.remember { mutableStateOf<StorageManagementSnapshot?>(null) }
    val result by produceState<Result<StorageManagementSnapshot>?>(null, revision) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { StorageManagementInventory.inspect(context, emptyList(), 0) }
            }
        value?.getOrNull()?.let { last = it }
        measured = true
    }
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.TextButton(onClick = { navigate("home") }) { Text("‹ Vault") }
        Text("Storage Manager", style = MaterialTheme.typography.titleLarge)
    }
    var waiting by androidx.compose.runtime.remember { mutableStateOf(false) }
    LaunchedEffect(scanning) {
        if (!scanning && waiting) revision++
        waiting = scanning
    }
    if (scanning) Text("Refreshing library…")
    if (last != null && !measured) Text("Updating storage…")
    if (last != null && measured && result?.isFailure == true) {
        Text("Showing previous totals. Check your drives and retry before making changes.")
        OutlinedButton(onClick = { revision++ }) { Text("Retry storage scan") }
    }
    val snapshot = result?.getOrNull() ?: last
    if (snapshot == null) {
        if (result == null) {
            Text("Measuring storage…")
        } else {
            Text("Storage scan interrupted. Check that your drives are unlocked and connected.")
            OutlinedButton(onClick = { revision++ }) { Text("Retry storage scan") }
        }
        return
    }
    if (db != null) {
        StorageManagerPanel(
            snapshot,
            games,
            db,
            deleter?.let {
                StorageLifecycle(context, db, it)
            },
            initial,
            authorise,
            revision,
            { revision++ },
            browser,
            visibility = visibility,
            measured = measured && result?.isSuccess == true && !scanning,
            fixedViewport = true, startHealth = startHealth, choose = choose, scan = scan,
        ) {
            saves?.let { SystemToolRow("SafeSave", "Back up progress before removing installations", it) }
            StorageTools(browser, consoles, authorise, navigate, snapshot) { revision++ }
        }
    } else {
        StorageTools(browser, consoles, authorise, navigate, snapshot) { revision++ }
    }
}

@Composable
private fun StorageTools(
    browser: (() -> Unit)?,
    consoles: (() -> Unit)?,
    authorise: suspend() -> Boolean,
    navigate: (String) -> Unit,
    snapshot: StorageManagementSnapshot,
    refresh: () -> Unit,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf("") }
    Text(
        "Installed content stays in managed storage. Use the console actions below to remove a title. " +
            "Keep the original Wii game for every modification. Back up saves and installation sources.",
    )
    Text("Wait for installations to finish before clearing cache. Never use Android Clear Storage or Clear Data.")
    SystemToolRow("CARTPATCH", "Verify or remove editions") { navigate("patch") }
    SystemToolRow("Check disc image", "Calculate or compare checksums for one file") { navigate("checksum") }
    SystemToolRow("Wii — Riivolution", "Review or remove a modification and retain saves") { navigate("rii") }
    if (NativeGameSystems.active(VitaLaunchContract.SYSTEM_ID)) {
        SystemToolRow("PlayStation Vita", "Games · Uninstall and keep saves") { navigate("vita") }
    }
    if (NativeGameSystems.ps3Active) {
        SystemToolRow("PlayStation 3", "Review installed packages and manage titles") { navigate("ps3") }
        consoles?.let { SystemToolRow("PS3 package archive", "Archive or restore titles without deleting saves", it) }
    }
    browser?.let {
        SystemToolRow("Storage Browser", "Review disposable ROM copies and confirm safe cleanup", it)
    }
    Text("Free space · ${ByteFormat.format(snapshot.freeDeviceBytes)}", style = MaterialTheme.typography.titleMedium)
    if (notice.isNotBlank()) Text(notice)
    if (snapshot.categories.any { group -> group.entries.any { it.label == StorageManagementInventory.SHADERS } }) {
        OutlinedButton(onClick = { confirm = true }) { Text("Clear Xbox 360 shader and runtime cache") }
    }
    if (confirm) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear Xbox 360 cache?") },
            text = { Text("Shaders may rebuild during play. Games and saves stay installed.") },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        if (authorise()) {
                            notice =
                                withContext(Dispatchers.IO) {
                                    StorageManagementInventory.clearShaderCache(context)
                                }
                            refresh()
                        }
                    }
                }) { Text("Clear cache") }
            },
        )
    }
    if (snapshot.inaccessibleCount > 0) Text("Some locations could not be measured.")
    snapshot.categories.filter { it.bytes > 0 }.forEach { group ->
        androidx.compose.material3.Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${group.category.title} · ${ByteFormat.format(group.bytes)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                group.entries.groupBy { it.label }.forEach { (label, rows) ->
                    Text("$label · ${ByteFormat.format(rows.sumOf { it.bytes })}")
                }
                Text(
                    "Safe cleanup · ${ByteFormat.format(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
internal fun VaultSection(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun RemovedGames(
    database: com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase,
    enabled: Boolean,
    approve: suspend () -> Boolean,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var revision by rememberSaveable { mutableStateOf(0) }
    var busy by androidx.compose.runtime.remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }
    val removed by produceState(emptyList<com.swordfish.lemuroid.lib.library.db.entity.RetiredCartridge>(), revision) {
        value =
            withContext(Dispatchers.IO) {
                database.retiredCartridgeDao().selectAll().filter {
                    it.removedFiles != null && database.gameDao().selectByCartridgeId(it.cartridgeId) == null
                }
            }
    }
    if (status.isNotBlank()) Text(status)
    if (removed.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }) { Text("Removed games · ${removed.size}") }
    if (expanded) {
        for (entry in removed) {
            OutlinedButton(enabled = enabled && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        if (!approve()) {
                            status = "Manager approval required."
                            return@launch
                        }
                        val restored =
                            withContext(Dispatchers.IO) {
                                com.swordfish.lemuroid.app.shared.library.LibraryIndexWork.refreshLock.withLock {
                                    com.swordfish.lemuroid.app.shared.game.GameProcessLock.withIdleAccess(context) {
                                        com.swordfish.lemuroid.app.shared.library.GameDeleter.restoreRegistration(
                                            database,
                                            entry,
                                        )
                                    }
                                }
                            }
                        status = if (restored) "Restored. Keep storage connected." else "Close the running game first."
                        revision++
                    } catch (e: Exception) {
                        status = "Could not restore. Check whether this game is already registered."
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Restore · ${entry.displayName()} · ${entry.systemId.uppercase()}") }
        }
    }
}
