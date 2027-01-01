package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.alorma.compose.settings.storage.memory.rememberMemoryBooleanSettingState
import com.alorma.compose.settings.storage.memory.rememberMemoryIntSettingState
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.tilt.TiltConfigurationMenuEntry
import com.swordfish.lemuroid.app.mobile.feature.main.CONSULT
import com.swordfish.lemuroid.app.mobile.feature.main.CONSULT_SELECT
import com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore
import com.swordfish.lemuroid.app.mobile.feature.main.Consult
import com.swordfish.lemuroid.app.mobile.feature.main.PIN_BODY
import com.swordfish.lemuroid.app.mobile.feature.main.PIN_REF_JSON
import com.swordfish.lemuroid.app.mobile.feature.main.PIN_TITLE
import com.swordfish.lemuroid.app.mobile.feature.main.eligible
import com.swordfish.lemuroid.app.shared.GameMenuContract
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsList
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.reflect.KFunction1

@Composable
fun GameMenuHomeScreen(
    navController: NavController,
    gameMenuRequest: GameMenuActivity.GameMenuRequest,
    onResult: KFunction1<Intent.() -> Unit, Unit>,
    onConsultChanged: (Boolean) -> Unit = {},
    companionFullScreen: Boolean = false,
    onCompanionFullScreenChanged: (Boolean) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val capabilities =
        GameMenuCapabilities(
            controls = true,
            // Always provide save guidance; actual save-state actions remain capability gated.
            states = true,
            settings =
                gameMenuRequest.coreOptions.any {
                    !com.swordfish.lemuroid.app.shared.game.DisplayEngineOptions.isDisplayKey(it.getKey())
                },
            advanced = true,
            reporting = true,
            audio = gameMenuRequest.gameplayAudio,
        )
    val game = gameMenuRequest.game
    val intent = (context as? android.app.Activity)?.intent
    val available = androidx.compose.runtime.remember(game) { eligible(context, game) }
    val consult =
        androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(available && intent?.getBooleanExtra(CONSULT, false) == true)
        }
    val consultSelect =
        androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(intent?.getBooleanExtra(CONSULT_SELECT, false) == true)
        }
    androidx.compose.runtime.LaunchedEffect(consult.value) {
        onConsultChanged(consult.value)
    }
    val confirm = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (consult.value) {
        val isPinned = intent?.getBooleanExtra("cartlink.pinned", false) == true
        Consult(
            game = game,
            savedPartySnapshot = intent?.getStringExtra("cartlink.savedPartySnapshot"),
            liveBattleSnapshot = intent?.getStringExtra("cartlink.liveBattleSnapshot"),
            close = {
                onCompanionFullScreenChanged(false)
                onResult {}
            },
            pin = { ref ->
                onCompanionFullScreenChanged(false)
                onResult {
                    putExtra(PIN_REF_JSON, ref.toJson())
                    putExtra(PIN_TITLE, ref.title)
                    putExtra(PIN_BODY, ref.body)
                }
            },
            fullScreen = companionFullScreen,
            onToggleFullScreen = onCompanionFullScreenChanged,
            initialShowSelector = consultSelect.value,
            hasPinnedReference = isPinned,
            onUnlockReference =
                if (isPinned) {
                    {
                        onCompanionFullScreenChanged(false)
                        onResult { putExtra("cartlink.unlock", true) }
                    }
                } else {
                    null
                },
            onUnpinReference =
                if (isPinned) {
                    {
                        onCompanionFullScreenChanged(false)
                        onResult { putExtra("cartlink.clear", true) }
                    }
                } else {
                    null
                },
        )
        return
    }
    if (confirm.value) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { confirm.value = false },
            title = { Text("Restart game?") },
            text = { Text("Unsaved progress will be lost. In-game saves and memory cards will stay in place.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onResult { putExtra(GameMenuContract.RESULT_RESET, true) }
                }) { Text("Restart game") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { confirm.value = false },
                ) { Text("Cancel") }
            },
        )
    }
    SharedGameMenuHome(capabilities, extras = {
        if (game.systemId == "psp" &&
            gameMenuRequest.coreConfig.coreID == com.swordfish.lemuroid.lib.library.CoreID.PPSSPP_MODERN
        ) {
            CheatMenu(game.cartridgeId)
        }
        GameMenuLink("Restart game") { confirm.value = true }
        GameMenuLink("Graphics") { navController.navigateToRoute(GameMenuRoute.GRAPHICS) }
        GameMenuLink("Appearance") { navController.navigateToRoute(GameMenuRoute.APPEARANCE) }
        if (available) {
            val activeCompanion =
                androidx.compose.runtime.remember(game.cartridgeId) {
                    CartlinkPreferencesStore.activeCompanion(context, game)
                }
            val label =
                if (activeCompanion != null) {
                    "CARTLINK · ${activeCompanion.displayName}"
                } else {
                    "CARTLINK · Set up companion"
                }
            GameMenuLink(
                label = label,
                icon = R.drawable.cartdeck_brand_cartlink,
            ) {
                consultSelect.value = activeCompanion == null
                consult.value = true
            }
        }
        GameMenuLink("Help Centre") {
            context.startActivity(
                com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.intent(
                    context = context,
                    articleId = "returning_to_shelf",
                    inGameplay = true,
                ),
            )
        }
    }) { action ->
        when (action) {
            GameMenuAction.RESUME -> onResult { }
            GameMenuAction.CONTROLS -> navController.navigateToRoute(GameMenuRoute.CONTROLS)
            GameMenuAction.DISPLAY -> navController.navigateToRoute(GameMenuRoute.DISPLAY)
            GameMenuAction.AUDIO -> navController.navigateToRoute(GameMenuRoute.AUDIO)
            GameMenuAction.STATES -> navController.navigateToRoute(GameMenuRoute.STATES)
            GameMenuAction.SETTINGS -> navController.navigateToRoute(GameMenuRoute.OPTIONS)
            GameMenuAction.REPORT_PROBLEM ->
                scope.launch {
                    val report = withContext(Dispatchers.IO) { buildLibretroSupportReport(context, gameMenuRequest) }
                    context.startActivity(
                        SupportActivity.intent(context, report, gameMenuRequest.game),
                    )
                }
            GameMenuAction.ADVANCED -> navController.navigateToRoute(GameMenuRoute.ADVANCED)
            GameMenuAction.RETURN_TO_SHELF -> onResult { putExtra(GameMenuContract.RESULT_QUIT, true) }
        }
    }
}

@Composable
fun GameMenuStatesHome(
    navController: NavController,
    gameMenuRequest: GameMenuActivity.GameMenuRequest,
) {
    val hostCapabilities =
        GameplayMenuHostProfiles.capabilities(
            GameplayMenuHostKind.LIBRETRO,
            gameMenuRequest.coreConfig.statesSupported,
        )
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (!hostCapabilities.canSaveState) {
            Text(
                "Save progress through the game's own save system. " +
                    "Emulator save states are not available for this engine.",
            )
        } else {
            Text(
                "Save states are emulator snapshots, separate from the game's own save files.",
            )
            LemuroidSettingsMenuLink(
                title = { Text(text = stringResource(id = R.string.game_menu_save)) },
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_menu_save),
                        contentDescription = stringResource(id = R.string.game_menu_save),
                    )
                },
                onClick = { navController.navigateToRoute(GameMenuRoute.SAVE) },
            )

            LemuroidSettingsMenuLink(
                title = { Text(text = stringResource(id = R.string.game_menu_load)) },
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_menu_load),
                        contentDescription = stringResource(id = R.string.game_menu_load),
                    )
                },
                onClick = { navController.navigateToRoute(GameMenuRoute.LOAD) },
            )
        }
    }
}

@Composable
fun GameMenuAdvancedScreen(
    gameMenuRequest: GameMenuActivity.GameMenuRequest,
    onResult: KFunction1<Intent.() -> Unit, Unit>,
    onDiagnostics: () -> Unit = {},
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        GameMenuLink("Diagnostics", onClick = onDiagnostics)
        val renderer =
            androidx.compose.runtime.saveable.rememberSaveable {
                androidx.compose.runtime.mutableStateOf(
                    false,
                )
            }
        GameMenuLink(
            if (renderer.value) "Hide renderer settings" else "Renderer settings",
        ) { renderer.value = !renderer.value }
        if (renderer.value) {
            DisplaySettingsScreen(
                gameMenuRequest.game,
                true,
                scrollable = false,
                coreConfig = gameMenuRequest.coreConfig,
                initialSection = "Advanced",
            )
        }
        if (!gameMenuRequest.gameplayAudio) {
            LemuroidSettingsSwitch(
                title = { Text(text = stringResource(id = R.string.game_menu_mute_audio)) },
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_menu_mute),
                        contentDescription = stringResource(id = R.string.game_menu_mute_audio),
                    )
                },
                state = rememberMemoryBooleanSettingState(!gameMenuRequest.audioEnabled),
                onCheckedChange = {
                    onResult { putExtra(GameMenuContract.RESULT_ENABLE_AUDIO, !it) }
                },
            )
        }

        if (gameMenuRequest.fastForwardSupported) {
            LemuroidSettingsSwitch(
                title = { Text(text = stringResource(id = R.string.game_menu_fast_forward)) },
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_menu_fast_forward),
                        contentDescription = stringResource(id = R.string.game_menu_fast_forward),
                    )
                },
                state = rememberMemoryBooleanSettingState(gameMenuRequest.fastForwardEnabled),
                onCheckedChange = {
                    onResult { putExtra(GameMenuContract.RESULT_ENABLE_FAST_FORWARD, it) }
                },
            )
        }

        if (gameMenuRequest.numDisks > 1) {
            LemuroidSettingsList(
                title = { Text(text = stringResource(id = R.string.game_menu_change_disk_button)) },
                items = (1..gameMenuRequest.numDisks).map { stringResource(R.string.game_menu_change_disk_disk, it) },
                useSelectedValueAsSubtitle = false,
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_menu_disk),
                        contentDescription = stringResource(id = R.string.game_menu_change_disk_button),
                    )
                },
                state = rememberMemoryIntSettingState(gameMenuRequest.currentDisk),
                onItemSelected = { index, _ ->
                    onResult { putExtra(GameMenuContract.RESULT_CHANGE_DISK, index) }
                },
            )
        }
    }
}

@Composable
private fun TiltControls(
    gameMenuRequest: GameMenuActivity.GameMenuRequest,
    onResult: KFunction1<Intent.() -> Unit, Unit>,
) {
    Column {
        if (gameMenuRequest.coreConfig.coreID == com.swordfish.lemuroid.lib.library.CoreID.CITRA) {
            Text("3DS motion sensors unavailable in this engine. Tilt here controls ordinary buttons or sticks only.")
        }
        if (gameMenuRequest.allTiltConfigurations.isNotEmpty()) {
            val tiltConfigurationEntries =
                gameMenuRequest.allTiltConfigurations
                    .map { TiltConfigurationMenuEntry.fromTiltConfiguration(it) }

            val selectedIndex =
                gameMenuRequest.allTiltConfigurations
                    .indexOf(gameMenuRequest.currentTiltConfiguration)

            LemuroidSettingsList(
                title = { Text(text = stringResource(id = R.string.game_menu_tilt_sensor)) },
                items = tiltConfigurationEntries.map { stringResource(it.descriptionId) },
                useSelectedValueAsSubtitle = false,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Sensors,
                        contentDescription = stringResource(id = R.string.game_menu_tilt_sensor),
                    )
                },
                state = rememberMemoryIntSettingState(selectedIndex),
                onItemSelected = { index, _ ->
                    onResult {
                        putExtra(
                            GameMenuContract.RESULT_CHANGE_TILT_CONFIG,
                            tiltConfigurationEntries[index].configuration,
                        )
                    }
                },
            )
        }
    }
}

@Composable
fun GameMenuControlsScreen(
    navController: NavController,
    gameMenuRequest: GameMenuActivity.GameMenuRequest,
    onResult: KFunction1<Intent.() -> Unit, Unit>,
    physicalControllerOptions: @Composable () -> Unit = {},
    controllerOptions: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        UniversalControls(
            gameMenuRequest.game,
            core = gameMenuRequest.coreConfig,
            activeController = gameMenuRequest.currentControllerName,
            onLiveController = { name ->
                onResult { putExtra(GameMenuContract.RESULT_CHANGE_WII_CONTROLLER, name) }
            },
            physical = {
                physicalControllerOptions()
                Text("Use default button and player assignments until you exit this game. Saved profiles are kept.")
                GameMenuLink("Reset Controller Connections") {
                    onResult { putExtra(GameMenuContract.RESULT_RESET_CONNECTIONS, true) }
                }
            },
            advanced = {
                controllerOptions()
                TiltControls(gameMenuRequest, onResult)
                GameMenuLink("PivotARC positioning and handedness") {
                    navController.navigateToRoute(GameMenuRoute.PIVOTARC)
                }
                GameMenuLink(stringResource(R.string.game_menu_edit_touch_controls)) {
                    onResult { putExtra(GameMenuContract.RESULT_EDIT_TOUCH_CONTROLS, true) }
                }
            },
        )
    }
}

@Composable
internal fun GameMenuAppearanceLink() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val showAppearance = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showAppearance.value) {
        val currentAppearance =
            androidx.compose.runtime.remember {
                com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(context)
            }
        val activeIdentity =
            androidx.compose.runtime.remember {
                com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(context)
            }
        com.swordfish.lemuroid.app.mobile.feature.shelf.CustomisationStudioDialog(
            appearance = currentAppearance,
            onDismiss = { showAppearance.value = false },
            onSave = { updated ->
                scope.launch {
                    com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore(context).update {
                        it.copy(appearance = updated)
                    }
                }
            },
            initialDestination = com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination.CREATOR,
            initialCreatorDomain = com.swordfish.lemuroid.app.mobile.feature.shelf.CreatorDomain.HARDWARE,
            playerName = activeIdentity.displayName,
            playerKind = activeIdentity.kind,
        )
    }
    GameMenuLink("Shell and cartridge appearance") { showAppearance.value = true }
}
