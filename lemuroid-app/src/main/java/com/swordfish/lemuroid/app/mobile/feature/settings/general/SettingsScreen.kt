package com.swordfish.lemuroid.app.mobile.feature.settings.general

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.documentfile.provider.DocumentFile
import androidx.navigation.NavController
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.game.ControlsOrientation
import com.swordfish.lemuroid.app.mobile.feature.game.PivotArcSettingsStore
import com.swordfish.lemuroid.app.mobile.feature.game.rememberPivotArcSettings
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.CartdeckMenuRow
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameplayAudioPanel
import com.swordfish.lemuroid.app.mobile.feature.main.MainRoute
import com.swordfish.lemuroid.app.mobile.feature.main.navigateToRoute
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.game.GameplayAudioSettings
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.app.shared.startup.CartdeckStartupSound
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsList
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsSwitch
import com.swordfish.lemuroid.app.utils.android.settings.booleanPreferenceState
import com.swordfish.lemuroid.app.utils.android.settings.indexPreferenceState
import com.swordfish.lemuroid.app.utils.android.stringListResource
import com.swordfish.lemuroid.lib.library.NativeGameSystems

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    navController: NavController,
    onOpenRecovery: () -> Unit = {},
    onOpenAppearance: (() -> Unit)? = null,
    onOpenHelp: () -> Unit = {},
) {
    val state =
        viewModel.uiState
            .collectAsState(SettingsViewModel.State())
            .value

    val scanInProgress =
        viewModel.directoryScanInProgress
            .collectAsState(false)
            .value

    val indexingInProgress =
        viewModel.indexingInProgress
            .collectAsState(false)
            .value

    var section by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = section != null) { section = null }
    androidx.compose.runtime.key(section) {
        LemuroidSettingsPage(modifier = modifier) {
            val selected = section
            if (selected == null) {
                GlobalSettingsMenu { name ->
                    if (name == "Help Centre")onOpenHelp() else section = name
                }
            } else {
                TextButton(onClick = { section = null }) { Text("‹ Settings") }
                when (selected) {
                    "Controllers" -> InputSettings(navController)
                    "Appearance", "Display", "Graphics" -> {
                        DisplaySettingsScreen(
                            scrollable = false,
                            initialSection = selected,
                            openStudio = onOpenAppearance,
                        )
                        if (selected == "Display") GeneralSettings(navController)
                    }
                    "Audio" -> {
                        val context = LocalContext.current
                        val store = remember(context) { GameplayAudioSettings(context) }
                        var audio by remember(store) { mutableStateOf(store.playerDefault()) }
                        Text(
                            "Audio · Player default",
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                        )
                        Text("Console and cartridge overrides take priority.")
                        GameplayAudioPanel(
                            audio,
                            onChange = {
                                audio = it
                                store.saveDefault(null, it)
                            },
                            onReset = {
                                store.resetDefault(null)
                                audio = store.playerDefault()
                            },
                            playerDefaults = true,
                        )
                        StartupSoundSettings()
                    }
                    "Shelf & Library" ->
                        RomsSettings(
                            state = state,
                            onChangeFolder = { viewModel.changeLocalStorageFolder() },
                            indexingInProgress = indexingInProgress,
                            scanInProgress = scanInProgress,
                            onSupportedGames = { navController.navigateToRoute(MainRoute.SETTINGS_SUPPORTED_GAMES) },
                            navController = navController,
                        )
                    "System & Advanced" ->
                        MiscSettings(
                            indexingInProgress = indexingInProgress,
                            onOpenRecovery = onOpenRecovery,
                            isSaveSyncSupported = state.isSaveSyncSupported,
                            navController = navController,
                        )
                }
            }
        }
    }
}

@Composable
internal fun GlobalSettingsMenu(select: (String) -> Unit) {
    val current = CartdeckCuratedDesigns.displayTitle(LocalShelfAppearance.current)
    for ((name, summary) in listOf(
        "Appearance" to "Customisation Studio · $current",
        "Display" to "Screen fit, position and gameplay orientation",
        "Graphics" to "Image quality, effects and colour",
        "Controllers" to "Layouts, physical controllers and feedback",
        "Audio" to "Game volume, audio priority and startup sound",
        "Shelf & Library" to "Folders, scanning and library preferences",
        "System & Advanced" to "Profiles, autosave, recovery and support",
        "Help Centre" to "Offline guides and troubleshooting",
    )) {
        CartdeckMenuRow(title = { Text(name) }, supporting = { Text(summary) }, onClick = {
            select(name)
        })
    }
}

@Composable
private fun StartupSoundSettings() {
    val context = LocalContext.current
    val preferences = remember(context) { CartdeckStartupSound.preferences(context) }
    var volume by remember(preferences) { mutableStateOf(CartdeckStartupSound.volume(preferences)) }
    var muted by remember(preferences) { mutableStateOf(CartdeckStartupSound.muted(preferences)) }
    var open by rememberSaveable { mutableStateOf(false) }
    val volumeLabel = if (muted) "Muted ($volume%)" else "$volume%"
    CartdeckMenuRow(
        title = { Text("Startup Sound") },
        supporting = { Text(volumeLabel) },
        onClick = { open = true },
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Startup Sound") },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text("Intro volume · $volumeLabel")
                    androidx.compose.material3.Slider(
                        value = volume.toFloat(),
                        onValueChange = {
                            volume = kotlin.math.round(it).toInt()
                            preferences.edit().putInt(CartdeckStartupSound.VOLUME, volume).apply()
                        },
                        valueRange = 0f..100f,
                    )
                    TextButton(onClick = {
                        muted = !muted
                        preferences.edit().putBoolean(CartdeckStartupSound.MUTED, muted).apply()
                    }) {
                        Text(if (muted) "Unmute" else "Mute")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
        )
    }
}

@Composable
private fun MiscSettings(
    indexingInProgress: Boolean,
    onOpenRecovery: () -> Unit,
    isSaveSyncSupported: Boolean,
    navController: NavController,
) {
    val context = LocalContext.current
    LemuroidCardSettingsGroup(
        title = { Text("System & Advanced") },
    ) {
        LemuroidSettingsSwitch(
            state = booleanPreferenceState(R.string.pref_key_autosave, true),
            title = { Text(text = stringResource(id = R.string.settings_title_enable_autosave)) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Advanced display settings") },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_DISPLAY) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Help Centre") },
            subtitle = { Text("Search offline guides and troubleshooting") },
            onClick = { navController.navigate(MainRoute.helpCentreRoute()) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("CARTDECK Support") },
            subtitle = { Text("Report a problem and review diagnostic history") },
            onClick = {
                context.startActivity(
                    com.swordfish.lemuroid.app.shared.support.SupportActivity.intent(context),
                )
            },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Profiles") },
            subtitle = { Text("Player profiles and JUNIOR controls") },
            onClick = { navController.navigateToRoute(MainRoute.PROFILES) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("PlayStation Vita") },
            subtitle = { Text("Firmware, fonts, game installation and recovery") },
            onClick = { navController.navigateToRoute(MainRoute.CONSOLE_VITA) },
        )
        if (NativeGameSystems.ps3Active) {
            LemuroidSettingsMenuLink(
                title = { Text("PlayStation 3") },
                subtitle = { Text("ARMSX3, RPCS3 Libretro, firmware, users and saves") },
                onClick = { navController.navigateToRoute(MainRoute.CONSOLE_PS3) },
            )
        }
        LemuroidSettingsMenuLink(
            title = { Text("Console Manager") },
            subtitle = { Text("Managed console volumes, inventory and readiness") },
            onClick = { navController.navigateToRoute(MainRoute.CARTVAULT_CONSOLES) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("DeviceFit") },
            subtitle = { Text("Hardware capability recommendations") },
            onClick = { navController.navigateToRoute(MainRoute.DEVICE_FIT) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Device Setup") },
            subtitle = { Text("Review configuration without resetting your Shelf") },
            onClick = { navController.navigateToRoute(MainRoute.DEVICE_SETUP) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("System Management") },
            subtitle = { Text("Control console visibility and restore hidden systems") },
            onClick = { navController.navigateToRoute(MainRoute.SYSTEM_MANAGEMENT) },
        )
        if (isSaveSyncSupported) {
            LemuroidSettingsMenuLink(
                title = { Text(text = stringResource(id = R.string.settings_title_save_sync)) },
                subtitle = {
                    Text(text = stringResource(id = R.string.settings_description_save_sync))
                },
                onClick = { navController.navigateToRoute(MainRoute.SETTINGS_SAVE_SYNC) },
            )
        }
        LemuroidSettingsMenuLink(
            title = { Text("Cartridge and save recovery") },
            subtitle = { Text("Explicitly reconnect unavailable cartridges or historical progress") },
            enabled = !indexingInProgress,
            onClick = onOpenRecovery,
        )
        LemuroidSettingsMenuLink(
            title = { Text("Emulation · Compatibility") },
            subtitle = { Text("Engine selection and recovery for PS1 and PSP") },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_CORES_SELECTION) },
        )
        LemuroidSettingsMenuLink(
            title = { Text(text = stringResource(id = R.string.settings_title_display_bios_info)) },
            subtitle = { Text("Classic console BIOS status and system-file directory") },
            enabled = !indexingInProgress,
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_BIOS) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("PlayStation 2 setup") },
            subtitle = { Text("Quick Play, Enhanced Compatibility and PS2 BIOS") },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_BIOS) },
        )
        LemuroidSettingsMenuLink(
            title = { Text(text = stringResource(id = R.string.settings_title_advanced_settings)) },
            subtitle = {
                Text(text = stringResource(id = R.string.settings_description_advanced_settings))
            },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_ADVANCED) },
        )
    }
}

@Composable
private fun InputSettings(navController: NavController) {
    val context = LocalContext.current
    LemuroidCardSettingsGroup(
        title = { Text("Controllers") },
    ) {
        LemuroidSettingsMenuLink(
            title = { Text("Controls") },
            subtitle = { Text("Layout defaults and physical controller mapping") },
            onClick = { context.startActivity(Intent(context, ControllerSettingsActivity::class.java)) },
        )
        LemuroidSettingsList(
            state =
                indexPreferenceState(
                    R.string.pref_key_haptic_feedback_mode,
                    "press",
                    stringListResource(R.array.pref_key_haptic_feedback_mode_values),
                ),
            title = {
                Text(text = stringResource(id = R.string.settings_title_enable_touch_feedback))
            },
            items = stringListResource(R.array.pref_key_haptic_feedback_mode_display_names),
        )
        LemuroidSettingsMenuLink(
            title = { Text("Advanced controller settings") },
            subtitle = {
                Text(text = stringResource(id = R.string.settings_description_gamepad_settings))
            },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_INPUT_DEVICES) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Controller & mapping help") },
            subtitle = { Text("MotionARC, GripARC, PivotARC and external gamepads") },
            onClick = { navController.navigate(MainRoute.helpCentreRoute(articleId = "controller_mapping")) },
        )
    }
}

@Composable
private fun GeneralSettings(navController: NavController) {
    val context = LocalContext.current
    val store = remember(context) { PivotArcSettingsStore(context) }
    val current by rememberPivotArcSettings()
    LemuroidCardSettingsGroup(title = { Text("Gameplay orientation") }) {
        for (choice in ControlsOrientation.entries) {
            val name = choice.name.lowercase().replaceFirstChar { it.uppercaseChar() }
            CartdeckMenuRow(
                title = { Text(name + if (current.orientation == choice) " · selected" else "") },
                onClick = { store.save(store.read().copy(orientation = choice)) },
            )
        }
        LemuroidSettingsMenuLink(
            title = { Text("SmartVisual") },
            subtitle = { Text("Shared gameplay defaults for screen fit, image processing and borders") },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_SMARTVISUAL) },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Display & SmartVisual help") },
            subtitle = { Text("Open Help Centre for display, HD 3D and audio guides") },
            onClick = { navController.navigate(MainRoute.helpCentreRoute(articleId = "smartvisual_guide")) },
        )
    }
}

@Composable
private fun RomsSettings(
    state: SettingsViewModel.State,
    onChangeFolder: () -> Unit,
    indexingInProgress: Boolean,
    scanInProgress: Boolean,
    onSupportedGames: () -> Unit,
    navController: NavController,
) {
    val context = LocalContext.current

    val currentDirectory = state.currentDirectory
    val emptyDirectory = stringResource(R.string.none)

    val currentDirectoryName =
        remember(state.currentDirectory) {
            runCatching {
                DocumentFile.fromTreeUri(context, Uri.parse(currentDirectory))?.name
            }.getOrNull() ?: emptyDirectory
        }

    LemuroidCardSettingsGroup(title = { Text("Shelf & Library") }) {
        LemuroidSettingsMenuLink(
            title = { Text(text = stringResource(id = R.string.directory)) },
            subtitle = { Text(text = currentDirectoryName) },
            onClick = { onChangeFolder() },
            enabled = !indexingInProgress,
        )
        LemuroidSettingsMenuLink(
            title = { Text(text = stringResource(id = R.string.cartdeck_formats_title)) },
            onClick = onSupportedGames,
        )
        LemuroidSettingsMenuLink(
            title = { Text("Storage Browser") },
            subtitle = { Text("Inspect storage usage, browse folders, and safely clear cache") },
            onClick = {
                navController.navigate("files/${FileManagerEntry.SETTINGS_STORAGE.name}")
            },
        )
        if (scanInProgress) {
            LemuroidSettingsMenuLink(
                title = { Text(text = stringResource(id = R.string.stop)) },
                onClick = { LibraryIndexScheduler.cancelLibrarySync(context) },
            )
        } else {
            LemuroidSettingsMenuLink(
                title = { Text(text = stringResource(id = R.string.rescan)) },
                onClick = { LibraryIndexScheduler.scheduleLibrarySync(context) },
                enabled = !indexingInProgress,
            )
        }
    }
}
