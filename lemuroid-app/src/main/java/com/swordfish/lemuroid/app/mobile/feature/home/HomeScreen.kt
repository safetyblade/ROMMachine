package com.swordfish.lemuroid.app.mobile.feature.home

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    shelfActions: @Composable () -> Unit = {},
    hiddenCartridges: Set<String> = emptySet(),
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
                Text(shelf.error)
                TextButton(onClick = { shelfViewModel.reload() }) { Text("Retry saved shelf") }
            }
        }
        return
    }

    HomeScreen(
        modifier,
        state.value,
        onGameClick,
        onGameLongClick,
        onOpenCoreSelection,
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionsLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        },
        { permissionsLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        { viewModel.changeLocalStorageFolder(context) },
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
        shelfActions = shelfActions,
        tools = {
            shelf.error?.let {
                Text(it)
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
    shelfActions: @Composable () -> Unit = {},
    tools: @Composable () -> Unit = {},
    onCancelIndex: () -> Unit = {},
    scanPhase: String? = null,
    scanDetail: String = "",
    scanStalled: Boolean = false,
    onReportImport: () -> Unit = {},
    hiddenCartridges: Set<String> = emptySet(),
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
    val layout =
        remember(shelfLayout, games) {
            shelfLayout ?: ShelfLayout().reconcile(
                games.associate {
                    shelfGameKey(it.systemId, it.fileUri) to it.displayName()
                },
            )
        }
    val shelfStates = rememberSaveableStateHolder()
    UnifiedShelfChrome(modifier, games, arrange) { query, shelfModifier ->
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
            val sizing = CartridgeViewport.shelf(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale, false)
            ShelfRoomBackdrop(layout.appearance)
            PagedShelfSections(
                projection.layout,
                Modifier.fillMaxSize(),
                enabled = !arrange && !query.active,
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
                        bottomContentPadding = if (arrange) 8.dp else 68.dp,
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
                                } else if (!query.active && (pageKey == "all" || firstCollection)) {
                                    // Keep both actions available even in compact landscape windows.
                                    // They scroll with the collection, rather than reserving fixed chrome.
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(onClick = onSetDirectoryClicked, enabled = !state.indexInProgress) {
                                            Text(stringResource(R.string.cartdeck_add_cartridges))
                                        }
                                        if (!arrange) {
                                            state.recentGames.firstOrNull()?.let { recent ->
                                                TextButton(
                                                    onClick = { onGameClicked(recent) },
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Text(
                                                        stringResource(R.string.cartdeck_continue) + " · " +
                                                            recent.displayName(),
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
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
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = onCancelIndex) { Text("Cancel import") }
                                    }
                                    if (scanDetail.isNotBlank()) {
                                        Text(scanDetail, modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                    if (scanStalled) {
                                        Text(
                                            "No progress reported for two minutes. Large ROMs can take longer.",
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
                                    Text("No matching cartridges", modifier = Modifier.padding(16.dp))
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
        }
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
