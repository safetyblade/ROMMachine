package com.swordfish.lemuroid.app.mobile.feature.product

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.saves.BackupLibrary
import com.swordfish.lemuroid.app.shared.saves.BackupLibraryScreen
import com.swordfish.lemuroid.app.shared.saves.ImportHistoryScreen
import com.swordfish.lemuroid.app.shared.saves.RestoreFlow
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowEvent
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowState
import com.swordfish.lemuroid.app.shared.saves.RestorePlanner
import com.swordfish.lemuroid.app.shared.saves.RestorePlannerScreen
import com.swordfish.lemuroid.app.shared.saves.SafeSaveHostAdapter
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** B3-10 real recorded inventory; never replace the existing archive import/export route. */
@Composable
internal fun SafeSaveRecordedLibrary(
    games: List<Game>,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val ids = remember(games) { games.map { it.cartridgeId }.toSet() }
    var library by remember(ids) { mutableStateOf<BackupLibrary?>(null) }
    var failed by remember(ids) { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<RestoreFlowState?>(null) }

    fun back() {
        when {
            plan != null -> plan = null
            history -> history = false
            else -> onBack()
        }
    }

    BackHandler { back() }
    if (PlayerProfile.MULTI_PLAYER_ENABLED) {
        Column(modifier) {
            Text("A verified profile session is required to access this library.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    LaunchedEffect(ids) {
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    val database = SafeSaveDatabase.create(context.applicationContext)
                    try {
                        SafeSaveHostAdapter(RoomSafeSaveIndex(database.safeSaveDao()))
                            .loadLegacy(ids, PlayerProfile.LEGACY_OWNER_ID)
                    } finally {
                        database.close()
                    }
                }
            }
        result.onSuccess { library = it }.onFailure { failed = true }
    }

    Column(modifier) {
        val current = library
        val currentPlan = plan
        when {
            failed -> {
                Text("Recorded backups could not be read. Existing archive tools remain available.")
                TextButton(onClick = onBack) { Text("Back") }
            }
            current == null -> {
                Text("Loading recorded backups…")
                TextButton(onClick = onBack) { Text("Back") }
            }
            currentPlan != null ->
                RestorePlannerScreen(
                    flowState = currentPlan,
                    onConfirmPlan = {},
                    onCancel = { plan = null },
                    onSupportRequested = { context.startActivity(SupportActivity.intent(context)) },
                    commitAvailable = false,
                )
            history ->
                ImportHistoryScreen(
                    history = current.importHistory(),
                    onRollbackRequested = {},
                    onBack = { history = false },
                    commitAvailable = false,
                )
            else -> {
                Text("Recorded console snapshots. Portable .cartsave archives remain in the main SafeSave screen.")
                TextButton(onClick = { history = true }) { Text("Import history") }
                BackupLibraryScreen(
                    library = current,
                    onSelectBackup = { backup ->
                        plan =
                            RestoreFlow().dispatch(
                                RestoreFlowEvent.ChooseBackup(RestorePlanner().plan(current, backup.backupId)),
                            )
                    },
                    onBack = onBack,
                )
            }
        }
    }
}
