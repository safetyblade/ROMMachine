package com.swordfish.lemuroid.app.mobile.feature.home

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfBoard
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfRoomBackdrop
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfSection
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfViewModel
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeViewport
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.app.shared.library.PendingOperationsMonitor
import com.swordfish.lemuroid.app.shared.savesync.SaveSyncWork
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.app.utils.android.ComposableLifecycle
import com.swordfish.lemuroid.common.displayDetailsSettingsScreen
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    onGameClick: (Game) -> Unit,
    onGameLongClick: (Game) -> Unit,
    onOpenCoreSelection: () -> Unit,
    shelfViewModel: ShelfViewModel,
    arrange: Boolean = false,
    onSectionEdit: (ShelfSection) -> Unit = {},
    onSectionAppearance: (ShelfSection) -> Unit = onSectionEdit,
    shelfActions: @Composable () -> Unit = {},
    hiddenCartridges: Set<String> = emptySet(),
    saveSyncEnabled: Boolean = false,
    operationsInProgress: Boolean = false,
    shelfAvailable: Boolean = true,
    onToggleArrangeShelf: () -> Unit = {},
    onCustomisationStudio: () -> Unit = {},
    onRefreshLibrary: () -> Unit = {},
) {
    val context = LocalContext.current
    val applicationContext = context.applicationContext

    ComposableLifecycle { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> {
                viewModel.updatePermissions(applicationContext)
            }
            else -> { }
        }
    }

    val permissionsLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted: Boolean ->
            if (!isGranted) {
                context.displayDetailsSettingsScreen()
            }
        }

    val state = viewModel.getViewStates().collectAsState(HomeViewModel.UIState())
    val scanStatus =
        remember(applicationContext) {
            PendingOperationsMonitor(applicationContext).directoryScanStatus()
        }.collectAsState(null).value
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(scanStatus?.id) {
        while (scanStatus != null) {
            now.longValue = SystemClock.elapsedRealtime()
            delay(5_000)
        }
    }
    val elapsed = scanStatus?.started?.let { (now.longValue - it).coerceAtLeast(0L) / 1_000L }
    val stalled = scanStatus?.lastProgress?.let { now.longValue - it >= 120_000L } == true
    val shelf = shelfViewModel.state.collectAsState().value
    LaunchedEffect(state.value.libraryGames) { shelfViewModel.reconcile(state.value.libraryGames) }
    if (shelf.layout == null) {
        Column(modifier) {
            if (shelf.error == null) {
                LinearProgressIndicator()
            } else {
                Text(shelf.error, color = MaterialTheme.colorScheme.onBackground)
                TextButton(onClick = { shelfViewModel.reload() }) { Text("Retry saved shelf") }
            }
        }
        return
    }

    HomeScreen(
        modifier = modifier,
        state = state.value,
        onGameClicked = onGameClick,
        onGameLongClick = onGameLongClick,
        onOpenCoreSelection = onOpenCoreSelection,
        onEnableNotificationsClicked = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionsLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        },
        onEnableMicrophoneClicked = { permissionsLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        onSetDirectoryClicked = { viewModel.changeLocalStorageFolder(context) },
        onCancelIndex = { LibraryIndexScheduler.cancelLibrarySync(applicationContext) },
        scanPhase = scanStatus?.phase,
        scanDetail =
            listOfNotNull(
                scanStatus?.processed?.let { "$it items inspected" },
                elapsed?.let { "${it / 60}m ${it % 60}s elapsed" },
            ).joinToString(" · "),
        scanStalled = stalled,
        onReportImport = {
            val report =
                SupportReport.create(
                    source = "library import",
                    category = "Application problem",
                    diagnostic =
                        buildString {
                            appendLine("operation=library import")
                            appendLine("runId=${scanStatus?.id ?: SupportReport.NOT_CAPTURED}")
                            appendLine("state=${scanStatus?.state ?: SupportReport.NOT_CAPTURED}")
                            appendLine("phase=${scanStatus?.phase ?: SupportReport.NOT_CAPTURED}")
                            appendLine("processed=${scanStatus?.processed ?: SupportReport.NOT_CAPTURED}")
                            appendLine("elapsedSeconds=${elapsed ?: SupportReport.NOT_CAPTURED}")
                            appendLine("noProgressForTwoMinutes=$stalled")
                        },
                    engine = SupportReport.NOT_APPLICABLE,
                    session = SupportReport.NOT_APPLICABLE,
                    launchStage = scanStatus?.phase,
                )
            context.startActivity(SupportActivity.intent(context, report))
        },
        hiddenCartridges = hiddenCartridges,
        shelfLayout = shelf.layout,
        arrange = arrange,
        onEdit = { shelfViewModel.edit(transform = it) },
        onSectionEdit = onSectionEdit,
        onSectionAppearance = onSectionAppearance,
        shelfActions = shelfActions,
        saveSyncEnabled = saveSyncEnabled,
        operationsInProgress = operationsInProgress,
        shelfAvailable = shelfAvailable,
        onToggleArrangeShelf = onToggleArrangeShelf,
        onCustomisationStudio = onCustomisationStudio,
        onRefreshLibrary = onRefreshLibrary,
        tools = {
            shelf.error?.let {
                Text(it, color = MaterialTheme.colorScheme.onBackground)
                TextButton(onClick = { shelfViewModel.reload() }) { Text("Retry saved shelf") }
            }
        },
    )
}

@Composable
internal fun HomeScreen(
    modifier: Modifier = Modifier,
    state: HomeViewModel.UIState,
    onGameClicked: (Game) -> Unit,
    onGameLongClick: (Game) -> Unit,
    onOpenCoreSelection: () -> Unit,
    onEnableNotificationsClicked: () -> Unit,
    onEnableMicrophoneClicked: () -> Unit,
    onSetDirectoryClicked: () -> Unit,
    shelfLayout: ShelfLayout? = null,
    arrange: Boolean = false,
    onEdit: ((ShelfLayout) -> ShelfLayout) -> Unit = {},
    onSectionEdit: (ShelfSection) -> Unit = {},
    onSectionAppearance: (ShelfSection) -> Unit = onSectionEdit,
    shelfActions: @Composable () -> Unit = {},
    tools: @Composable () -> Unit = {},
    onCancelIndex: () -> Unit = {},
    scanPhase: String? = null,
    scanDetail: String = "",
    scanStalled: Boolean = false,
    onReportImport: () -> Unit = {},
    hiddenCartridges: Set<String> = emptySet(),
    saveSyncEnabled: Boolean = false,
    operationsInProgress: Boolean = false,
    shelfAvailable: Boolean = true,
    onToggleArrangeShelf: () -> Unit = {},
    onCustomisationStudio: () -> Unit = {},
    onRefreshLibrary: () -> Unit = {},
) {
    val games =
        remember(
            state.libraryGames,
            state.recentGames,
            state.favoritesGames,
            state.discoveryGames,
            arrange,
            hiddenCartridges,
        ) {
            state.libraryGames.ifEmpty {
                (state.recentGames + state.favoritesGames + state.discoveryGames).distinctBy { it.id }
            }.filterNot { !arrange && it.cartridgeId in hiddenCartridges }
        }
    val currentAppearance = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance.current
    val layout =
        remember(shelfLayout, games, currentAppearance) {
            shelfLayout ?: ShelfLayout(appearance = currentAppearance).reconcile(
                games.associate {
                    shelfGameKey(it.systemId, it.fileUri) to it.displayName()
                },
            )
        }
    var showBanners by remember { mutableStateOf(false) }
    if (showBanners) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(onDismissRequest = {
            showBanners = false
        }, title = { Text("Section Appearance") }, text = {
            androidx.compose.foundation.lazy.LazyColumn {
                items(layout.sections.size) { i ->
                    val section = layout.sections[i]
                    TextButton(onClick = {
                        showBanners = false
                        onSectionAppearance(section)
                    }, modifier = Modifier.fillMaxWidth()) {
                        if (section.banner?.enabled == true) {
                            com.swordfish.lemuroid.app.mobile.feature.shelf.SectionBanner(
                                section.title,
                                section.banner,
                                layout.appearance.highContrast,
                            )
                        } else {
                            Text(section.title)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showBanners = false }) { Text("Back") } })
    }
    val shelfStates = rememberSaveableStateHolder()
    val recentGame = state.recentGames.firstOrNull()
    UnifiedShelfChrome(modifier, games, arrange) { query, shelfModifier, openFilters ->
        val hiddenKeys =
            remember(state.libraryGames, hiddenCartridges) {
                if (hiddenCartridges.isEmpty()) {
                    emptySet()
                } else {
                    state.libraryGames.asSequence()
                        .filter { it.cartridgeId in hiddenCartridges }
                        .map { shelfGameKey(it.systemId, it.fileUri) }
                        .toSet()
                }
            }
        val visibleLayout =
            remember(layout, arrange, hiddenKeys) {
                if (arrange || hiddenKeys.isEmpty()) {
                    layout
                } else {
                    layout.copy(
                        sections =
                            layout.sections.map { section ->
                                section.copy(cells = section.cells.filterNot { it.gameKey in hiddenKeys })
                            },
                    )
                }
            }
        val projection = remember(visibleLayout, games, query) { projectShelf(visibleLayout, games, query) }
        BoxWithConstraints(shelfModifier) {
            val useFloatingActions = useFloatingShelfActions(maxWidth, maxHeight)
            val sizing = CartridgeViewport.shelf(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale, false)
            ShelfRoomBackdrop(layout.appearance)
            PagedShelfSections(
                projection.layout,
                Modifier.fillMaxSize(),
                enabled = !query.active,
                editing = arrange,
                subHeader = {
                    if (!useFloatingActions) {
                        CompactShelfActionBar(
                            addEnabled = !state.indexInProgress,
                            continueGame = if (arrange) null else recentGame,
                            filterEnabled = !arrange,
                            filterActive = query.active,
                            saveSyncEnabled = saveSyncEnabled,
                            operationsInProgress = operationsInProgress || state.indexInProgress,
                            arrangingShelf = arrange,
                            onBanners = { showBanners = true },
                            shelfAvailable = shelfAvailable,
                            onAdd = onSetDirectoryClicked,
                            onContinue = { recentGame?.let(onGameClicked) },
                            onFilter = openFilters,
                            onToggleArrangeShelf = onToggleArrangeShelf,
                            onRefreshLibrary = onRefreshLibrary,
                            onCustomisationStudio = onCustomisationStudio,
                        )
                    }
                },
            ) {
                    pageLayout, pageModifier, pageKey ->
                shelfStates.SaveableStateProvider(if (query.active) "filtered" else pageKey) {
                    ShelfBoard(
                        pageLayout,
                        projection.games,
                        onGameClicked,
                        onGameLongClick,
                        pageModifier,
                        arrange,
                        onEdit,
                        onSectionEdit,
                        artworkRevision = state.artworkRevision,
                        drawRoomBackdrop = false,
                        viewportSizing = sizing,
                        showSectionHeadings = pageKey == "all" || query.active,
                        bottomContentPadding = if (useFloatingActions) 68.dp else 16.dp,
                        header = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val firstCollection =
                                    pageLayout.sections.firstOrNull()?.id == layout.sections.firstOrNull()?.id
                                if (state.showNoGamesCard) {
                                    Button(
                                        onClick = onSetDirectoryClicked,
                                        enabled = !state.indexInProgress,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    ) { Text(stringResource(R.string.cartdeck_add_cartridges)) }
                                }
                                if (state.indexInProgress) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            when (scanPhase) {
                                                "recovery", "shelf_reconciliation" -> "Reconciling library…"
                                                "permission_enumeration" -> "Reading ROM folders…"
                                                "disc_identification" -> "Identifying discs…"
                                                "database", "database_cleanup" -> "Updating cartridge records…"
                                                "core_scheduling" -> "Finishing import…"
                                                else -> stringResource(R.string.cartdeck_scanning)
                                            },
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = onCancelIndex) { Text("Cancel import") }
                                    }
                                    if (scanDetail.isNotBlank()) {
                                        Text(
                                            scanDetail,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                    if (scanStalled) {
                                        Text(
                                            "No progress reported for two minutes. Large ROMs can take longer.",
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                    TextButton(
                                        onClick = onReportImport,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    ) { Text("Report import problem") }
                                }
                                AnimatedVisibility(state.showNoNotificationPermissionCard) {
                                    HomeNotification(
                                        titleId = R.string.home_notification_title,
                                        messageId = R.string.home_notification_message,
                                        actionId = R.string.home_notification_action,
                                        onAction = onEnableNotificationsClicked,
                                    )
                                }
                                AnimatedVisibility(state.showNoMicrophonePermissionCard) {
                                    HomeNotification(
                                        titleId = R.string.home_microphone_title,
                                        messageId = R.string.home_microphone_message,
                                        actionId = R.string.home_microphone_action,
                                        onAction = onEnableMicrophoneClicked,
                                    )
                                }
                                AnimatedVisibility(state.showDesmumeDeprecatedCard) {
                                    HomeNotification(
                                        titleId = R.string.home_notification_desmume_deprecated_title,
                                        messageId = R.string.home_notification_desmume_deprecated_message,
                                        actionId = R.string.home_notification_desmume_deprecated_action,
                                        onAction = onOpenCoreSelection,
                                    )
                                }
                                if (query.active && projection.games.isEmpty()) {
                                    Text(
                                        "No matching cartridges",
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                                if (
                                    !state.showNoGamesCard && !query.active && !arrange &&
                                    pageKey != "all" && !firstCollection &&
                                    pageLayout.sections.all { it.cells.isEmpty() }
                                ) {
                                    TextButton(onClick = onSetDirectoryClicked, enabled = !state.indexInProgress) {
                                        Text("Empty collection · Add cartridges")
                                    }
                                }
                                shelfActions()
                                tools()
                            }
                        },
                    )
                }
            }
            if (useFloatingActions) {
                FloatingShelfActionPill(
                    addEnabled = !state.indexInProgress,
                    continueGame = if (arrange) null else recentGame,
                    filterEnabled = !arrange,
                    filterActive = query.active,
                    saveSyncEnabled = saveSyncEnabled,
                    operationsInProgress = operationsInProgress || state.indexInProgress,
                    arrangingShelf = arrange,
                    onBanners = { showBanners = true },
                    shelfAvailable = shelfAvailable,
                    onAdd = onSetDirectoryClicked,
                    onContinue = { recentGame?.let(onGameClicked) },
                    onFilter = openFilters,
                    onToggleArrangeShelf = onToggleArrangeShelf,
                    onRefreshLibrary = onRefreshLibrary,
                    onCustomisationStudio = onCustomisationStudio,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 10.dp),
                )
            }
        }
    }
}

/**
 * Use actual measured viewport dimensions rather than orientation alone so landscape phones
 * and height-constrained split-screen windows keep a full cartridge row visible.
 */
internal fun useFloatingShelfActions(
    viewportWidth: androidx.compose.ui.unit.Dp,
    viewportHeight: androidx.compose.ui.unit.Dp,
): Boolean = viewportHeight < 520.dp || (viewportWidth > viewportHeight && viewportHeight < 640.dp)

@Composable
internal fun FloatingShelfActionPill(
    addEnabled: Boolean,
    continueGame: Game?,
    filterEnabled: Boolean,
    filterActive: Boolean,
    saveSyncEnabled: Boolean,
    operationsInProgress: Boolean,
    arrangingShelf: Boolean,
    shelfAvailable: Boolean,
    onAdd: () -> Unit,
    onContinue: () -> Unit,
    onFilter: () -> Unit,
    onToggleArrangeShelf: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBanners: () -> Unit = {},
    onCustomisationStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var manageExpanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = scheme.surface.copy(alpha = 0.96f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.2.dp, scheme.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .heightIn(min = 40.dp)
                        .alpha(if (filterEnabled) 1f else 0.55f)
                        .semantics {
                            contentDescription = if (filterActive) "Filter library, active" else "Filter library"
                        }
                        .clickable(enabled = filterEnabled, role = Role.Button, onClick = onFilter)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val filterTint = if (filterActive) scheme.primary else scheme.onSurface
                Icon(
                    painter = painterResource(R.drawable.cartdeck_action_filters),
                    contentDescription = null,
                    tint = filterTint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (filterActive) "Filter •" else "Filter",
                    color = filterTint,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Box(contentAlignment = Alignment.Center) {
                Row(
                    modifier =
                        Modifier
                            .heightIn(min = 40.dp)
                            .semantics { contentDescription = "Manage Shelf" }
                            .clickable(role = Role.Button, onClick = { manageExpanded = true })
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val manageTint = if (arrangingShelf) scheme.primary else scheme.onSurface
                    Icon(
                        painter = painterResource(R.drawable.cartdeck_action_more),
                        contentDescription = null,
                        tint = manageTint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Manage Shelf",
                        color = manageTint,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                val editor = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfEditor.current
                DropdownMenu(
                    expanded = manageExpanded,
                    onDismissRequest = { manageExpanded = false },
                ) {
                    DropdownMenuItem(text = { Text("Shelf appearance") }, enabled = shelfAvailable, onClick = {
                        manageExpanded = false
                        editor?.value = true
                        onCustomisationStudio()
                    })
                    DropdownMenuItem(text = { Text("Section Appearance") }, enabled = shelfAvailable, onClick = {
                        manageExpanded = false
                        onBanners()
                    })
                    if (continueGame != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Continue · ${continueGame.displayName()}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            onClick = {
                                manageExpanded = false
                                onContinue()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cartdeck_add_cartridges)) },
                        enabled = addEnabled,
                        onClick = {
                            manageExpanded = false
                            onAdd()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            val titleRes =
                                if (arrangingShelf) {
                                    R.string.cartdeck_done_arranging
                                } else {
                                    R.string.cartdeck_arrange_shelf
                                }
                            Text(stringResource(titleRes))
                        },
                        enabled = shelfAvailable,
                        onClick = {
                            manageExpanded = false
                            onToggleArrangeShelf()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cartdeck_refresh_library)) },
                        enabled = !operationsInProgress,
                        onClick = {
                            manageExpanded = false
                            onRefreshLibrary()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cartdeck_shelf_appearance)) },
                        enabled = shelfAvailable,
                        onClick = {
                            manageExpanded = false
                            onCustomisationStudio()
                        },
                    )
                    if (saveSyncEnabled) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.save_sync)) },
                            enabled = !operationsInProgress,
                            onClick = {
                                manageExpanded = false
                                SaveSyncWork.enqueueManualWork(context.applicationContext)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CompactShelfActionBar(
    addEnabled: Boolean,
    continueGame: Game?,
    filterEnabled: Boolean,
    filterActive: Boolean,
    saveSyncEnabled: Boolean,
    operationsInProgress: Boolean,
    arrangingShelf: Boolean,
    shelfAvailable: Boolean,
    onAdd: () -> Unit,
    onContinue: () -> Unit,
    onFilter: () -> Unit,
    onToggleArrangeShelf: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBanners: () -> Unit = {},
    onCustomisationStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var manageExpanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = scheme.surface.copy(alpha = 0.94f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CompactShelfActionItem(
                label = "Add",
                iconRes = R.drawable.cartdeck_action_add,
                enabled = addEnabled,
                highlighted = false,
                description = "Add cartridges",
                onClick = onAdd,
                modifier = Modifier.weight(0.95f),
            )
            CompactShelfActionItem(
                label = "Continue",
                iconRes = R.drawable.cartdeck_action_play,
                enabled = continueGame != null,
                highlighted = continueGame != null,
                description = continueGame?.let { "Continue ${it.displayName()}" } ?: "Continue",
                onClick = onContinue,
                modifier = Modifier.weight(1.05f),
            )
            CompactShelfActionItem(
                label = if (filterActive) "Filter •" else "Filter",
                iconRes = R.drawable.cartdeck_action_filters,
                enabled = filterEnabled,
                highlighted = filterActive,
                description = if (filterActive) "Filter library, active" else "Filter library",
                onClick = onFilter,
                modifier = Modifier.weight(0.95f),
            )
            Box(modifier = Modifier.weight(1.25f), contentAlignment = Alignment.Center) {
                CompactShelfActionItem(
                    label = "Manage Shelf",
                    iconRes = R.drawable.cartdeck_action_more,
                    enabled = true,
                    highlighted = arrangingShelf,
                    description = "Manage Shelf",
                    onClick = { manageExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                val editor = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfEditor.current
                DropdownMenu(
                    expanded = manageExpanded,
                    onDismissRequest = { manageExpanded = false },
                ) {
                    DropdownMenuItem(text = { Text("Shelf appearance") }, enabled = shelfAvailable, onClick = {
                        manageExpanded = false
                        editor?.value = true
                        onCustomisationStudio()
                    })
                    DropdownMenuItem(text = { Text("Section Appearance") }, enabled = shelfAvailable, onClick = {
                        manageExpanded = false
                        onBanners()
                    })
                    DropdownMenuItem(
                        text = {
                            val titleRes =
                                if (arrangingShelf) {
                                    R.string.cartdeck_done_arranging
                                } else {
                                    R.string.cartdeck_arrange_shelf
                                }
                            Text(stringResource(titleRes))
                        },
                        enabled = shelfAvailable,
                        onClick = {
                            manageExpanded = false
                            onToggleArrangeShelf()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cartdeck_refresh_library)) },
                        enabled = !operationsInProgress,
                        onClick = {
                            manageExpanded = false
                            onRefreshLibrary()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cartdeck_shelf_appearance)) },
                        enabled = shelfAvailable,
                        onClick = {
                            manageExpanded = false
                            onCustomisationStudio()
                        },
                    )
                    if (saveSyncEnabled) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.save_sync)) },
                            enabled = !operationsInProgress,
                            onClick = {
                                manageExpanded = false
                                SaveSyncWork.enqueueManualWork(context.applicationContext)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactShelfActionItem(
    label: String,
    iconRes: Int,
    enabled: Boolean,
    highlighted: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
            highlighted -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
    Column(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .alpha(if (enabled) 1f else 0.65f)
                .semantics { contentDescription = description }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HomeNotification(
    titleId: Int,
    messageId: Int,
    actionId: Int,
    enabled: Boolean = true,
    onAction: () -> Unit = { },
) {
    ElevatedCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(titleId),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(messageId),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                modifier = Modifier.align(Alignment.End),
                onClick = onAction,
                enabled = enabled,
            ) {
                Text(stringResource(id = actionId))
            }
        }
    }
}
