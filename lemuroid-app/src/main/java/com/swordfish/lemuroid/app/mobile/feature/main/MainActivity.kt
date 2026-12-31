package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemAchievementReview
import com.swordfish.lemuroid.app.gemrating.PlayerActivityRoute
import com.swordfish.lemuroid.app.mobile.feature.cartvault.StoragePolicy
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.app.mobile.feature.favorites.FavoritesScreen
import com.swordfish.lemuroid.app.mobile.feature.favorites.FavoritesViewModel
import com.swordfish.lemuroid.app.mobile.feature.filemanager.FileManagerDestination
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.games.GamesScreen
import com.swordfish.lemuroid.app.mobile.feature.games.GamesViewModel
import com.swordfish.lemuroid.app.mobile.feature.help.HelpActionTarget
import com.swordfish.lemuroid.app.mobile.feature.home.HomeScreen
import com.swordfish.lemuroid.app.mobile.feature.home.HomeViewModel
import com.swordfish.lemuroid.app.mobile.feature.product.GemAchievementReveal
import com.swordfish.lemuroid.app.mobile.feature.search.SearchScreen
import com.swordfish.lemuroid.app.mobile.feature.search.SearchViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.advanced.AdvancedSettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.advanced.AdvancedSettingsViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.BiosScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.bios.BiosSettingsViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.coreselection.CoresSelectionScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.coreselection.CoresSelectionViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.general.SettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.general.SettingsViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.inputdevices.InputDevicesSettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.inputdevices.InputDevicesSettingsViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.layout.PivotArcSettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.savesync.SaveSyncSettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.settings.savesync.SaveSyncSettingsViewModel
import com.swordfish.lemuroid.app.mobile.feature.settings.supported.SupportedGamesScreen
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.SectionEditor
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearanceEditor
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfArrangeMode
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfEditToolsDialog
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfSection
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfViewModel
import com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination
import com.swordfish.lemuroid.app.mobile.feature.shelf.withStudioDesign
import com.swordfish.lemuroid.app.mobile.feature.shortcuts.ShortcutsGenerator
import com.swordfish.lemuroid.app.mobile.feature.systems.MetaSystemsScreen
import com.swordfish.lemuroid.app.mobile.feature.systems.MetaSystemsViewModel
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.LocalCartridgeGeometry
import com.swordfish.lemuroid.app.shared.GameInteractor
import com.swordfish.lemuroid.app.shared.filemanager.FileManagerEntry
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.GameLauncher
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.CartridgeNavigationMotion
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.input.ShelfNavigationWindow
import com.swordfish.lemuroid.app.shared.input.controllerNavigation
import com.swordfish.lemuroid.app.shared.library.GameDeleteResult
import com.swordfish.lemuroid.app.shared.library.GameDeleter
import com.swordfish.lemuroid.app.shared.library.InstallationUnavailable
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.main.BusyActivity
import com.swordfish.lemuroid.app.shared.main.GameLaunchTaskHandler
import com.swordfish.lemuroid.app.shared.profile.DeviceParentCredentialVerifier
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.app.shared.settings.SettingsInteractor
import com.swordfish.lemuroid.app.shared.setup.SetupGuidanceSection
import com.swordfish.lemuroid.app.shared.setup.UnifiedSetupScreen
import com.swordfish.lemuroid.app.shared.setup.UnifiedSetupStore
import com.swordfish.lemuroid.app.shared.startup.CartdeckStartupVideo
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.common.coroutines.safeLaunch
import com.swordfish.lemuroid.ext.feature.review.ReviewManager
import com.swordfish.lemuroid.lib.android.RetrogradeComponentActivity
import com.swordfish.lemuroid.lib.bios.BiosManager
import com.swordfish.lemuroid.lib.core.CoresSelection
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.WiiResumeRecovery
import com.swordfish.lemuroid.lib.injection.PerActivity
import com.swordfish.lemuroid.lib.library.MetaSystemID
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.ProfileSaveStorage
import com.swordfish.lemuroid.lib.savesync.SaveSyncManager
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import dagger.Provides
import de.charlex.compose.material3.HtmlText
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

@OptIn(DelicateCoroutinesApi::class)
class MainActivity :
    RetrogradeComponentActivity(),
    BusyActivity,
    ShelfNavigationWindow {
    @Inject
    lateinit var gameLaunchTaskHandler: GameLaunchTaskHandler

    @Inject
    lateinit var saveSyncManager: SaveSyncManager

    @Inject
    lateinit var cartridgeSaveBinding: CartridgeSaveBinding

    @Inject
    lateinit var retrogradeDb: RetrogradeDatabase

    @Inject
    lateinit var gameInteractor: GameInteractor

    @Inject
    lateinit var biosManager: BiosManager

    @Inject
    lateinit var coresSelection: CoresSelection

    @Inject
    lateinit var settingsInteractor: SettingsInteractor

    @Inject
    lateinit var inputDeviceManager: InputDeviceManager

    @Inject
    lateinit var gameLauncher: GameLauncher

    @Inject lateinit var stateFiles: com.swordfish.lemuroid.lib.saves.StatesManager

    @Inject lateinit var gameSettings: com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager

    private suspend fun canResumeCartridge(game: Game): Boolean =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val system = com.swordfish.lemuroid.lib.library.GameSystem.findById(game.systemId)
                if (system.nativeBackend != null || !gameSettings.autoSave()) return@runCatching false
                val engine =
                    com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences(
                        applicationContext,
                    ).select(game, coresSelection.getCoreConfigForSystem(system)).engine
                val config = engine.config ?: return@runCatching false
                if (!config.statesSupported ||
                    (
                        Riivolution.installed(game) &&
                            WiiResumeRecovery.coldOnly(noBackupFilesDir, game.cartridgeId)
                    )
                ) {
                    return@runCatching false
                }
                val active =
                    ProfileRuntimeResolver.activeIdentity(
                        applicationContext,
                    )
                val manager =
                    if (active is ProfileRuntimeResolver.ActiveIdentity.SecondaryProfile &&
                        ProfileSaveStorage.supportsCandidate(system.id, config.coreID) &&
                        config.stateNamespace == config.coreID.coreName
                    ) {
                        val storage =
                            ProfileSaveStorage(
                                filesDir,
                                active.profileId,
                                game.cartridgeId,
                                system.id,
                                config.coreID,
                            )
                        com.swordfish.lemuroid.lib.saves.StatesManager(
                            com.swordfish.lemuroid.lib.storage.DirectoriesManager(applicationContext),
                            profileStorage = storage,
                        )
                    } else {
                        stateFiles
                    }
                manager.getAutoSaveInfo(game, config.coreID, config.stateNamespace).exists
            }.getOrDefault(false)
        }

    private var skipStartup: (() -> Unit)? = null

    // Wave 3 Phase B / Commission 003 (A1): the parent credential verifier must register before
    // STARTED, and JuniorSessionGate enforces fresh Manager authentication on every exit from JUNIOR.
    private lateinit var parentCredentialVerifier: DeviceParentCredentialVerifier
    private val juniorSessionGate = com.swordfish.lemuroid.app.shared.profile.JuniorSessionGate()

    private val achievementReturn = MutableStateFlow(0)
    private val achievementWindowFocused = MutableStateFlow(false)
    private val incomingDesign = MutableStateFlow<android.net.Uri?>(null)

    private fun acceptDesign(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW &&
            intent.data?.scheme == "content" &&
            (
                intent.type == "application/vnd.cartdeck.design" ||
                    intent.data?.lastPathSegment.orEmpty().endsWith(".cartdeckdesign", true)
            )
        ) {
            incomingDesign.value = intent.data
        }
    }

    private val pendingHelpTarget = MutableStateFlow<String?>(null)
    private val cartridgeNavigation = CartridgeNavigationMotion()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptDesign(intent)
        intent.getStringExtra(com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.EXTRA_HELP_TARGET)
            ?.takeIf { it.isNotBlank() }
            ?.let { pendingHelpTarget.value = it }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        achievementWindowFocused.value = hasFocus
        if (!hasFocus) cartridgeNavigation.clear()
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        cartridgeNavigation.dispatch(event) { key -> dispatchKeyEvent(key) } ||
            super.dispatchGenericMotionEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val skip = skipStartup
        if (skip != null && CartdeckStartupVideo.isSkipKey(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) skip()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN &&
            event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT &&
            window.decorView.isInTouchMode
        ) {
            window.decorView.requestFocusFromTouch()
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A || event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0) return true
            return super.dispatchKeyEvent(
                KeyEvent(
                    event.downTime,
                    event.eventTime,
                    event.action,
                    if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                        KeyEvent.KEYCODE_DPAD_CENTER
                    } else {
                        KeyEvent.KEYCODE_BACK
                    },
                    event.repeatCount,
                    event.metaState,
                    event.deviceId,
                    event.scanCode,
                    event.flags,
                    event.source,
                ),
            )
        }
        return super.dispatchKeyEvent(event)
    }

    private val reviewManager = ReviewManager()

    private val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(applicationContext, saveSyncManager)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) acceptDesign(intent)
        parentCredentialVerifier = DeviceParentCredentialVerifier(this)
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                gameLaunchTaskHandler.recoverInterruptedGame(this@MainActivity)
            }
        }
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC

        GlobalScope.safeLaunch {
            reviewManager.initialize(applicationContext)
        }

        setContent {
            val navController = rememberNavController()
            // Only a new cold entry shows the launch mark; do not flash it again
            // after activity recreation, rotation or restoring a saved screen.
            val showingLaunchBrand =
                remember { mutableStateOf(savedInstanceState == null && CartdeckStartupVideo.claimColdStart()) }
            val adjustingLaunchFrame = remember { mutableStateOf(false) }

            LaunchedEffect(adjustingLaunchFrame.value) {
                if (showingLaunchBrand.value && !adjustingLaunchFrame.value) {
                    // Pause the startup safety timer during video framing adjustment.
                    delay(CartdeckStartupVideo.MAX_DURATION_MS)
                    showingLaunchBrand.value = false
                }
            }

            // Setup uses the same themed destination on first launch and from CARTVAULT.
            val unifiedSetupStore = remember { UnifiedSetupStore.open(applicationContext) }
            val unifiedSetupPending =
                rememberSaveable { mutableStateOf(savedInstanceState == null && unifiedSetupStore.shouldOfferSetup) }

            Box(modifier = Modifier.fillMaxSize()) {
                MainScreen(navController, showingLaunchBrand.value, unifiedSetupPending)
                if (showingLaunchBrand.value) {
                    CartdeckLaunchSignature(
                        onFinished = { showingLaunchBrand.value = false },
                        onAdjustingChanged = { adjustingLaunchFrame.value = it },
                        onSkipAvailable = { skipStartup = it },
                    )
                }
            }
        }
    }

    private suspend fun authoriseDevicePolicyChange(
        profileHost: Wave3ProfileHost,
        allowFirstSetup: Boolean = false,
    ): Boolean {
        withContext(Dispatchers.IO) { profileHost.reload() }
        val before = profileHost.activeProfile
        val legacy = before == null && profileHost.state.profiles.isEmpty()
        if (legacy && allowFirstSetup) return true
        val manager = before?.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.MANAGER
        if ((!legacy && !manager) || !parentCredentialVerifier.verify()) return false
        withContext(Dispatchers.IO) { profileHost.reload() }
        return profileHost.activeProfile == before && (!legacy || profileHost.state.profiles.isEmpty())
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun MainScreen(
        navController: NavHostController,
        startupVisible: Boolean,
        unifiedSetupPending: androidx.compose.runtime.MutableState<Boolean>,
    ) {
        val shelfViewModel: ShelfViewModel = viewModel(factory = ShelfViewModel.Factory(applicationContext))
        val shelfState = shelfViewModel.state.collectAsState().value
        val refreshMessages = remember { SnackbarHostState() }
        val refreshScope = rememberCoroutineScope()
        val vaultVisibility = remember { VaultVisibility(applicationContext) }
        // Wave 3 Phase B: one profile registry host shared by the Profile
        // Manager, CARTVAULT and Playroom destinations (see Wave3Hosts.kt).
        val profileHost = remember { Wave3ProfileHost(applicationContext) }
        LaunchedEffect(startupVisible, unifiedSetupPending.value) {
            if (unifiedSetupPending.value && !startupVisible) {
                unifiedSetupPending.value = false
                withContext(Dispatchers.IO) { profileHost.reload() }
                if (profileHost.activeProfile?.kind !=
                    com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR &&
                    navController.currentDestination?.route == MainRoute.HOME.route
                ) {
                    navController.navigate(MainRoute.DEVICE_SETUP.route)
                }
            }
        }
        val onOpenSupport: () -> Unit = { startActivity(SupportActivity.intent(applicationContext)) }
        val hiddenCartridges = vaultVisibility.hidden.collectAsState().value
        val systemExclusions =
            remember {
                com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore.open(applicationContext).observe()
            }.collectAsState(com.swordfish.lemuroid.app.shared.setup.SystemExclusionState()).value
        val registrationOnly = remember { mutableStateOf(false) }
        val deleteCandidate = remember { mutableStateOf<Game?>(null) }
        LaunchedEffect(profileHost.activeProfile?.profileId) {
            shelfViewModel.reload(clearUndo = true)
        }
        // Keep the window launch background until the first atomic Shelf read completes.
        if (shelfState.layout == null && shelfState.error == null) return
        val shelfAppearance = shelfState.layout?.appearance ?: CartdeckCuratedDesigns.defaultAppearance()
        val navBackStackEntry = navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry.value?.destination
        val currentRoute =
            currentDestination
                ?.route
                ?.let { MainRoute.findByRoute(it) }
                ?: MainRoute.HOME

        if (currentRoute != MainRoute.CARTLINK &&
            com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped
        ) {
            val panelLook =
                com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance(
                    shelfAppearance,
                )
            com.swordfish.lemuroid.app.mobile.feature.game.GripFinish(panelLook, nativeShell = false)
        }

        com.swordfish.lemuroid.app.mobile.feature.shelf.LivingCollection(
            currentRoute != MainRoute.CARTLINK && !shelfAppearance.highContrast && !shelfAppearance.reducedMotion,
            currentRoute to shelfAppearance,
            shelfAppearance,
        ) {
            val isLightChrome =
                androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() > 0.5f
            LaunchedEffect(isLightChrome) {
                val style =
                    if (isLightChrome) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    }
                enableEdgeToEdge(style, style)
            }
            val infoDialogDisplayed = remember { mutableStateOf(false) }
            // Shelf edit state belongs to the shared chrome, not to a scrolled
            // Home header. The existing ShelfViewModel owns all saved layout data.
            val arrangingShelf = rememberSaveable { mutableStateOf(false) }
            val editingSection = remember { mutableStateOf<ShelfSection?>(null) }
            val creatingSection = remember { mutableStateOf(false) }
            val shelfEditTools = remember { mutableStateOf(false) }
            val editingAppearance = remember { mutableStateOf(false) }
            val studioDestination = remember { mutableStateOf(StudioDestination.HOME) }
            val recoveryOpen = remember { mutableStateOf(false) }
            val shelfReady = shelfState.layout != null && shelfState.error == null

            LaunchedEffect(currentRoute) {
                mainViewModel.changeRoute(currentRoute)
                if (currentRoute != MainRoute.HOME) {
                    arrangingShelf.value = false
                    editingSection.value = null
                    creatingSection.value = false
                    shelfEditTools.value = false
                    editingAppearance.value = false
                }
            }
            BackHandler(
                enabled =
                    currentRoute == MainRoute.HOME &&
                        arrangingShelf.value &&
                        editingSection.value == null &&
                        !creatingSection.value &&
                        !shelfEditTools.value &&
                        !editingAppearance.value,
            ) {
                arrangingShelf.value = false
            }

            val gemCartridgeId = rememberSaveable { mutableStateOf<String?>(null) }
            val patchBaseId = rememberSaveable { mutableStateOf<String?>(null) }
            val cartvaultInitialPage = rememberSaveable { mutableStateOf("home") }
            val createModified = { game: Game ->
                patchBaseId.value = game.cartridgeId
                cartvaultInitialPage.value = "patch"
                navController.navigateToRoute(MainRoute.CARTVAULT)
            }
            val coverGameId = rememberSaveable { mutableStateOf<Int?>(null) }
            val geometry = LocalCartridgeGeometry.current
            val pickupSource = remember { mutableStateOf<Rect?>(null) }
            val restoreFocusId = remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(coverGameId.value, restoreFocusId.value) {
                if (coverGameId.value == null) {
                    restoreFocusId.value?.let { geometry.shelfFocus[it]?.requestFocus() }
                    restoreFocusId.value = null
                }
            }
            val dismissCover = {
                restoreFocusId.value = coverGameId.value
                geometry.selectedId = null
                coverGameId.value = null
                pickupSource.value = null
            }
            val directSetup = rememberSaveable { mutableStateOf(false) }
            val onGameLongClick = {
                    game: Game ->
                if (coverGameId.value == null) {
                    directSetup.value = true
                    coverGameId.value = game.id
                }
                Unit
            }
            val onGameClick = { game: Game ->
                if (coverGameId.value == null) {
                    directSetup.value = false
                    pickupSource.value = geometry.cells[game.id]
                    coverGameId.value = game.id
                }
            }

            val onGameFavoriteToggle = { game: Game, isFavorite: Boolean ->
                gameInteractor.onFavoriteToggle(game, isFavorite)
            }

            val onOpenHelpArticle: (String?) -> Unit = { articleId ->
                navController.navigate(MainRoute.helpCentreRoute(articleId = articleId))
            }
            val onOpenHelpCategory: (String?) -> Unit = { category ->
                navController.navigate(MainRoute.helpCentreRoute(category = category))
            }
            val onHelpPressed = {
                navController.navigate(MainRoute.helpCentreRoute())
            }
            val queuedHelpTarget = pendingHelpTarget.collectAsState().value
            LaunchedEffect(Unit) {
                intent?.getStringExtra(
                    com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.EXTRA_HELP_TARGET,
                )?.takeIf { it.isNotBlank() }?.let { raw ->
                    intent.removeExtra(
                        com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.EXTRA_HELP_TARGET,
                    )
                    pendingHelpTarget.value = raw
                }
            }
            LaunchedEffect(queuedHelpTarget, shelfReady) {
                val raw = queuedHelpTarget ?: return@LaunchedEffect
                val target = runCatching { HelpActionTarget.valueOf(raw) }.getOrNull()
                if (target == null) {
                    pendingHelpTarget.value = null
                    return@LaunchedEffect
                }
                if (target == HelpActionTarget.OPEN_CUSTOMISATION_STUDIO && !shelfReady) return@LaunchedEffect
                pendingHelpTarget.value = null
                when (target) {
                    HelpActionTarget.OPEN_SHELF -> navController.returnToShelf()
                    HelpActionTarget.OPEN_CARTVAULT -> navController.navigateToRoute(MainRoute.CARTVAULT)
                    HelpActionTarget.OPEN_VITA_MANAGEMENT -> navController.navigateToRoute(MainRoute.CONSOLE_VITA)
                    HelpActionTarget.OPEN_PS3_MANAGEMENT -> navController.navigateToRoute(MainRoute.CONSOLE_PS3)
                    HelpActionTarget.OPEN_BIOS -> navController.navigateToRoute(MainRoute.SETTINGS_BIOS)
                    HelpActionTarget.OPEN_DEVICE_FIT -> navController.navigateToRoute(MainRoute.DEVICE_FIT)
                    HelpActionTarget.OPEN_DEVICE_SETUP -> navController.navigateToRoute(MainRoute.DEVICE_SETUP)
                    HelpActionTarget.OPEN_SYSTEM_MANAGEMENT ->
                        navController.navigateToRoute(
                            MainRoute.SYSTEM_MANAGEMENT,
                        )
                    HelpActionTarget.OPEN_CONSOLE_MANAGER -> navController.navigateToRoute(MainRoute.CARTVAULT_CONSOLES)
                    HelpActionTarget.OPEN_STORAGE_BROWSER ->
                        navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                    HelpActionTarget.OPEN_CONTROLLERS ->
                        startActivity(
                            android.content.Intent(applicationContext, ControllerSettingsActivity::class.java),
                        )
                    HelpActionTarget.OPEN_SMARTVISUAL -> navController.navigateToRoute(MainRoute.SETTINGS_SMARTVISUAL)
                    HelpActionTarget.OPEN_DISPLAY -> navController.navigateToRoute(MainRoute.SETTINGS_DISPLAY)
                    HelpActionTarget.OPEN_SAFESAVE -> navController.navigateToRoute(MainRoute.SAFESAVE)
                    HelpActionTarget.OPEN_PROFILES -> navController.navigateToRoute(MainRoute.PROFILES)
                    HelpActionTarget.OPEN_CUSTOMISATION_STUDIO -> {
                        studioDestination.value = StudioDestination.HOME
                        editingAppearance.value = true
                    }
                    HelpActionTarget.OPEN_CARTLINK -> navController.navigateToRoute(MainRoute.CARTLINK)
                    HelpActionTarget.OPEN_SUPPORT -> onOpenSupport()
                }
            }

            val mainUIState =
                mainViewModel.state
                    .collectAsState(MainViewModel.UiState())
                    .value

            val returnRevision = achievementReturn.collectAsState().value
            val reactionClock = com.swordfish.lemuroid.app.mobile.feature.shelf.LocalStudioClock.current
            LaunchedEffect(reactionClock, returnRevision) {
                reactionClock?.entered(returnRevision)
            }
            val gemRevision =
                com.swordfish.lemuroid.app.gemrating.GemShelfPresentation.revision
                    .collectAsState()
                    .value
            val foreground =
                lifecycle.currentStateFlow
                    .collectAsState()
                    .value
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            val windowFocused = achievementWindowFocused.collectAsState().value
            val launchedByPad = remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(windowFocused) {
                if (windowFocused) {
                    launchedByPad.value?.let { id ->
                        androidx.compose.runtime.withFrameNanos {}
                        geometry.shelfFocus[id]?.requestFocus()
                        launchedByPad.value = null
                    }
                }
            }
            val safeReveal =
                currentRoute in setOf(MainRoute.HOME, MainRoute.GEM) &&
                    foreground &&
                    windowFocused &&
                    !startupVisible &&
                    shelfReady &&
                    !arrangingShelf.value &&
                    !creatingSection.value &&
                    editingSection.value == null &&
                    !shelfEditTools.value &&
                    !editingAppearance.value &&
                    !recoveryOpen.value &&
                    !infoDialogDisplayed.value &&
                    coverGameId.value == null &&

                    deleteCandidate.value == null &&
                    !mainUIState.operationInProgress
            val gemRoster =
                retrogradeDb
                    .gameDao()
                    .visibleGames()
                    .collectAsState(emptyList())
                    .value
            val visibleGemRoster =
                remember(gemRoster, systemExclusions.excluded) {
                    gemRoster.filterNot { it.systemId in systemExclusions.excluded }
                }
            val hiddenFromShelf =
                remember(gemRoster, hiddenCartridges, systemExclusions.excluded) {
                    hiddenCartridges +
                        gemRoster.filter { it.systemId in systemExclusions.excluded }.map { it.cartridgeId }
                }
            val achievementRoster =
                remember(gemRoster, hiddenCartridges) {
                    gemRoster.filterNot { it.cartridgeId in hiddenCartridges }
                }
            val reveal = remember { mutableStateOf<GemAchievementReview.Result?>(null) }
            val openAchievements = rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(safeReveal, returnRevision, gemRevision, achievementRoster) {
                reveal.value = null
                if (!safeReveal || achievementRoster.isEmpty()) return@LaunchedEffect
                delay(1200)
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching { GemAchievementReview.review(applicationContext, achievementRoster) }.getOrNull()
                    } ?: return@LaunchedEffect
                if (result.pending.isEmpty()) return@LaunchedEffect
                reveal.value = result
                delay(4000)
                withContext(Dispatchers.IO) {
                    runCatching {
                        GemAchievementLedger(
                            applicationContext,
                            result.player,
                        ).markNotified(result.pending.map { it.id }.toSet())
                    }
                }
                reveal.value = null
            }

            val runningRefresh = remember { mutableStateOf<java.util.UUID?>(null) }
            val onRefreshLibrary: () -> Unit = refresh@{
                // Coalesce duplicate Shelf taps only. Import and recovery work keeps its own ordering.
                if (runningRefresh.value != null) return@refresh
                val requestId = LibraryIndexScheduler.scheduleLibrarySync(applicationContext)
                runningRefresh.value = requestId
                refreshScope.launch {
                    try {
                        val outcome =
                            WorkManager
                                .getInstance(applicationContext)
                                .getWorkInfoByIdFlow(requestId)
                                .filterNotNull()
                                .first { it.state.isFinished }
                        if (runningRefresh.value == requestId) runningRefresh.value = null
                        if (outcome.state == WorkInfo.State.CANCELLED) {
                            refreshMessages.showSnackbar(
                                "Refresh cancelled. Recheck the library before removing files.",
                            )
                        } else if (outcome.state == WorkInfo.State.SUCCEEDED) {
                            shelfViewModel.reload(clearUndo = true)
                            val held = outcome.outputData.getInt("ownershipReview", 0)
                            if (held > 0) {
                                val result =
                                    refreshMessages.showSnackbar(
                                        "Library refreshed. $held protected. Review in CARTVAULT → Game Library.",
                                        actionLabel = getString(R.string.cartdeck_copy_refresh_report),
                                    )
                                if (result == SnackbarResult.ActionPerformed) {
                                    val report = outcome.outputData.getString("ownershipReport").orEmpty()
                                    getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText("CARTDECK refresh", report))
                                }
                            } else {
                                val data = outcome.outputData
                                val ignored = data.getInt("ignored", 0)
                                val attention = data.getInt("attention", 0)
                                val result =
                                    refreshMessages.showSnackbar(
                                        com.swordfish.lemuroid.app.shared.library.LibraryHealth.summary(
                                            ignored,
                                            attention,
                                        ),
                                        actionLabel = if (attention > 0) "Review" else null,
                                    )
                                if (result == SnackbarResult.ActionPerformed) {
                                    patchBaseId.value = null
                                    cartvaultInitialPage.value = "health"
                                    navController.navigateToRoute(MainRoute.CARTVAULT)
                                }
                            }
                        } else {
                            val result =
                                refreshMessages.showSnackbar(
                                    outcome.outputData.getString("error")
                                        ?: getString(R.string.cartdeck_refresh_failed),
                                    actionLabel = getString(R.string.cartdeck_copy_refresh_report),
                                )
                            if (result == SnackbarResult.ActionPerformed) {
                                val report =
                                    outcome.outputData.getString("report")
                                        ?: "CARTDECK refresh: no worker report available."
                                getSystemService(ClipboardManager::class.java)
                                    .setPrimaryClip(ClipData.newPlainText("CARTDECK refresh", report))
                            }
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        refreshMessages.showSnackbar(getString(R.string.cartdeck_refresh_failed))
                    } finally {
                        if (runningRefresh.value == requestId) runningRefresh.value = null
                    }
                }
            }

            fun openStorage(game: Game) {
                patchBaseId.value = game.cartridgeId
                cartvaultInitialPage.value = "managed"
                navController.navigateToRoute(MainRoute.CARTVAULT)
            }
            val launchIfPermitted: (Game, Boolean) -> Unit = play@{ game, restart ->
                if (game.fileUri.contains("/cartvault-installed/") &&
                    StoragePolicy(applicationContext).offline(game.cartridgeId)
                ) {
                    openStorage(game)
                    return@play
                }
                val active = profileHost.activeProfile
                if (active?.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR) {
                    refreshScope.launch {
                        val allowed =
                            withContext(Dispatchers.IO) {
                                game.cartridgeId in
                                    com.swordfish.lemuroid.app.shared.profile.JuniorAllowlistStore
                                        .open(applicationContext)
                                        .approvedFor(active.profileId)
                            }
                        reactionClock?.launch(allowed)
                        if (allowed) {
                            if (restart) gameInteractor.onGameRestart(game) else gameInteractor.onGamePlay(game)
                        } else {
                            refreshMessages.showSnackbar(
                                "This cartridge is not approved for ${active.displayName}.",
                            )
                        }
                    }
                } else {
                    reactionClock?.launch(true)
                    if (restart) gameInteractor.onGameRestart(game) else gameInteractor.onGamePlay(game)
                }
            }

            val inJuniorSession =
                profileHost.activeProfile?.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR

            val designUri = incomingDesign.collectAsState().value
            LaunchedEffect(designUri, shelfReady, inJuniorSession) {
                if (inJuniorSession) {
                    incomingDesign.value = null
                } else if (designUri != null && shelfReady) {
                    studioDestination.value = StudioDestination.HOME
                    editingAppearance.value = true
                }
            }
            val requestAuthenticatedJuniorExit: () -> Unit = {
                lifecycleScope.launch {
                    val (outcome, grant) =
                        juniorSessionGate.requestFreshExitFromJunior {
                            parentCredentialVerifier.verify()
                        }
                    if (outcome ==
                        com.swordfish.lemuroid.app.shared.profile.JuniorSessionGate.ExitOutcome.GRANTED &&
                        juniorSessionGate.consumeExitGrant(grant)
                    ) {
                        val idleFence =
                            com.swordfish.lemuroid.app.shared.profile.ProfileSessionAdapters.idleFence(
                                applicationContext,
                            )
                        val switched =
                            idleFence.whileIdle {
                                profileHost.recoverOwnerManager(managerVerified = true)
                            }
                        if (switched) {
                            navController.navigate(MainRoute.PROFILES.route) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        } else {
                            refreshMessages.showSnackbar(
                                "Close any active game or save task before leaving JUNIOR Playroom.",
                            )
                        }
                    } else {
                        refreshMessages.showSnackbar(
                            juniorSessionGate.lastAuthFailureMessage
                                ?: "Manager authentication required to leave JUNIOR Playroom.",
                        )
                    }
                }
            }

            // A1: Cold start, process recreation, deep links, or any privileged transition while JUNIOR
            // is active MUST fail closed back to JUNIOR_PLAYROOM and revoke any prior setup credentials.
            LaunchedEffect(inJuniorSession) {
                if (inJuniorSession) {
                    juniorSessionGate.lockForJuniorSession()
                }
            }
            LaunchedEffect(inJuniorSession, currentRoute) {
                if (inJuniorSession && currentRoute != MainRoute.JUNIOR_PLAYROOM) {
                    juniorSessionGate.lockForJuniorSession()
                    navController.navigate(MainRoute.JUNIOR_PLAYROOM.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            BackHandler(enabled = inJuniorSession) {
                // Fail closed: Android Back never leaves JUNIOR Playroom without fresh Manager auth.
            }

            val dockAboveContent = com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped
            val productDock: @androidx.compose.runtime.Composable () -> Unit = {
                MainNavigationBar(
                    currentRoute = currentRoute,
                    navController = navController,
                    arrangingShelf = arrangingShelf.value,
                    canUndoShelf = shelfState.canUndo,
                    onDoneArrange = { arrangingShelf.value = false },
                    onEditTools = { shelfEditTools.value = true },
                    onUndoShelf = shelfViewModel::undo,
                    juniorMode = inJuniorSession,
                    onSwitchPlayer = {
                        if (inJuniorSession) {
                            requestAuthenticatedJuniorExit()
                        } else {
                            navController.navigateToRoute(MainRoute.PROFILES)
                        }
                    },
                )
            }
            Scaffold(
                contentWindowInsets =
                    productInsets(
                        if (compactProductHeight()) {
                            WindowInsets.safeDrawing
                        } else {
                            androidx.compose.material3.ScaffoldDefaults.contentWindowInsets
                        },
                        dockAboveContent,
                    ),
                modifier =
                    if (coverGameId.value != null) {
                        Modifier.clearAndSetSemantics {}.onPreviewKeyEvent { true }
                    } else {
                        Modifier.controllerNavigation()
                    },
                snackbarHost = {
                    androidx.compose.foundation.layout.Column {
                        SnackbarHost(refreshMessages)
                        com.swordfish.lemuroid.app.mobile.feature.shelf.Celebration(
                            safeReveal && reveal.value?.pending.orEmpty().isNotEmpty() &&
                                reveal.value?.snapshot?.reducedMotion != true,
                        )
                        GemAchievementReveal(
                            pending = if (safeReveal) reveal.value?.pending.orEmpty() else emptyList(),
                            reducedMotion =
                                shelfAppearance.reducedMotion || reveal.value?.snapshot?.reducedMotion == true,
                            onView = {
                                val result = reveal.value
                                reveal.value = null
                                if (result != null) {
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        runCatching {
                                            GemAchievementLedger(applicationContext, result.player)
                                                .markNotified(result.pending.map { it.id }.toSet())
                                        }
                                    }
                                }
                                openAchievements.value = true
                                if (currentRoute != MainRoute.GEM) navController.navigateToRoute(MainRoute.GEM)
                            },
                        )
                    }
                },
                topBar = {
                    androidx.compose.foundation.layout.Column {
                        MainTopBar(
                            currentRoute = currentRoute,
                            navController = navController,
                            mainUIState = mainUIState,
                            onUpdateQueryString = { mainViewModel.changeQueryString(it) },
                            activeProfile = profileHost.activeProfile,
                            onOpenProfiles = {
                                if (inJuniorSession) {
                                    requestAuthenticatedJuniorExit()
                                } else {
                                    navController.navigateToRoute(MainRoute.PROFILES)
                                }
                            },
                        )
                        if (dockAboveContent) productDock()
                    }
                },
                bottomBar = { if (!dockAboveContent) productDock() },
            ) { padding ->
                NavHost(
                    modifier = Modifier.fillMaxSize(),
                    navController = navController,
                    startDestination =
                        if (inJuniorSession) {
                            MainRoute.JUNIOR_PLAYROOM.route
                        } else {
                            initialProductRoute(
                                openSafeSave = intent.getBooleanExtra(OPEN_SAFESAVE_EXTRA, false),
                                openGem = intent.getBooleanExtra("cartdeck.open_gem", false),
                            ).route
                        },
                ) {
                    composable(MainRoute.HOME) {
                        HomeScreen(
                            onStartGame = { game ->
                                launchedByPad.value = game.id
                                launchIfPermitted(game, false)
                            },
                            shelfViewModel = shelfViewModel,
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        HomeViewModel.Factory(
                                            applicationContext,
                                            retrogradeDb,
                                            coresSelection,
                                        ),
                                ),
                            onGameClick = onGameClick,
                            onGameLongClick = onGameLongClick,
                            onOpenCoreSelection = { navController.navigateToRoute(MainRoute.SETTINGS_CORES_SELECTION) },
                            hiddenCartridges = hiddenFromShelf,
                            arrange = arrangingShelf.value,
                            onSectionEdit = { editingSection.value = it },
                            operationsInProgress = mainUIState.operationInProgress,
                            shelfAvailable = shelfReady,
                            onToggleArrangeShelf = { arrangingShelf.value = !arrangingShelf.value },
                            onCustomisationStudio = {
                                studioDestination.value = StudioDestination.HOME
                                editingAppearance.value = true
                            },
                            onRefreshLibrary = onRefreshLibrary,
                        )
                    }
                    composable(MainRoute.GEM) {
                        com.swordfish.lemuroid.app.mobile.feature.product.GemLibraryScreen(
                            games = visibleGemRoster,
                            achievementGames = achievementRoster,
                            modifier = Modifier.padding(padding),
                            initialAchievements = openAchievements.value,
                            onAchievementsConsumed = { openAchievements.value = false },
                            onOpenCartridge = onGameClick,
                            onPlayPick = { game, pick ->
                                val active = profileHost.activeProfile
                                if (active?.kind == com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR) {
                                    launchIfPermitted(game, false)
                                } else {
                                    gameInteractor.onGemPickPlay(game, pick)
                                }
                            },
                            initialCartridgeId = gemCartridgeId.value,
                            onCartridgeIdConsumed = { gemCartridgeId.value = null },
                            onBackToShelf = navController::returnToShelf,
                            onOpenPlayerActivity = { navController.navigateToRoute(MainRoute.PLAYER_ACTIVITY) },
                        )
                    }
                    composable(MainRoute.SAFESAVE) {
                        com.swordfish.lemuroid.app.mobile.feature.product.LegacySaveAccessGate(
                            verify = { authoriseDevicePolicyChange(profileHost) },
                            onOpenProfiles = { navController.navigateToRoute(MainRoute.PROFILES) },
                        ) {
                            com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveScreen(
                                games = gemRoster,
                                binding = cartridgeSaveBinding,
                                modifier = Modifier.padding(padding),
                                onBrowseSaveFiles = {
                                    navController.navigate("files/${FileManagerEntry.SAFESAVE_FILES.name}")
                                },
                                onOpenBackupLibrary = { navController.navigateToRoute(MainRoute.SAFESAVE_LIBRARY) },
                                onLaunchGame = launchIfPermitted,
                            )
                        }
                    }
                    composable(MainRoute.SAFESAVE_LIBRARY) {
                        com.swordfish.lemuroid.app.mobile.feature.product.LegacySaveAccessGate(
                            verify = { authoriseDevicePolicyChange(profileHost) },
                            onOpenProfiles = { navController.navigateToRoute(MainRoute.PROFILES) },
                        ) {
                            com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveRecordedLibrary(
                                games = gemRoster,
                                binding = cartridgeSaveBinding,
                                modifier = Modifier.padding(padding),
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                    composable(MainRoute.CARTLINK) {
                        com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
                            CartlinkManagement(
                                games = visibleGemRoster.filterNot { it.cartridgeId in hiddenCartridges },
                                authorise = { authoriseDevicePolicyChange(profileHost) },
                                modifier = Modifier.padding(padding),
                            )
                        }
                    }
                    composable(MainRoute.CARTVAULT) {
                        com.swordfish.lemuroid.app.mobile.feature.cartvault.CartvaultScreen(
                            storageDeleter =
                                GameDeleter(
                                    applicationContext,
                                    retrogradeDb,
                                    cartridgeSaveBinding,
                                    CustomCoverManager(applicationContext),
                                ),
                            titleDatabase = retrogradeDb,
                            modifier = Modifier.padding(padding),
                            enabled = !mainUIState.operationInProgress,
                            librarySyncInProgress = mainUIState.operationInProgress,
                            onChooseSource = { settingsInteractor.changeLocalStorageFolder() },
                            onRefreshSources = onRefreshLibrary,
                            visibility = vaultVisibility,
                            games = gemRoster,
                            onOpenGuest = { launchIfPermitted(it, false) },
                            restartModified = { launchIfPermitted(it, true) },
                            onOpenShelf = navController::returnToShelf,
                            onOpenConsoleManager = { navController.navigateToRoute(MainRoute.CARTVAULT_CONSOLES) },
                            onOpenDeviceFit = { navController.navigateToRoute(MainRoute.DEVICE_FIT) },
                            onOpenDeviceSetup = { navController.navigateToRoute(MainRoute.DEVICE_SETUP) },
                            onOpenSystemManagement = { navController.navigateToRoute(MainRoute.SYSTEM_MANAGEMENT) },
                            onOpenStorageBrowser = {
                                navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                            },
                            initialPage = cartvaultInitialPage.value,
                            patchBaseId = patchBaseId.value,
                            onInitialPageConsumed = {
                                cartvaultInitialPage.value = "home"
                                patchBaseId.value = null
                            },
                            authoriseVita = { authoriseDevicePolicyChange(profileHost) },
                            onVitaCatalogueChanged = { explicit ->
                                withContext(Dispatchers.IO) {
                                    VitaInstalledCatalogue.reconcileFromProduct(
                                        applicationContext,
                                        retrogradeDb,
                                        explicit,
                                    )
                                }
                            },
                            onOpenCartridge = onGameClick,
                            onOpenSafeSave = { navController.navigateToRoute(MainRoute.SAFESAVE) },
                            onOpenVitaFirmware = { navController.navigateToRoute(MainRoute.SETTINGS_BIOS) },
                            onOpenHelp = { articleId -> onOpenHelpArticle(articleId) },
                        )
                    }
                    composable(MainRoute.CONSOLE_VITA) {
                        com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
                            androidx.compose.material3.Surface(
                                modifier = Modifier.padding(padding).fillMaxSize(),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                            ) {
                                androidx.compose.foundation.layout.Column(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                                            .padding(12.dp),
                                ) {
                                    com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaManagement(
                                        authorise = { authoriseDevicePolicyChange(profileHost) },
                                        titleDatabase = retrogradeDb,
                                        onCatalogueChanged = { explicit ->
                                            withContext(Dispatchers.IO) {
                                                VitaInstalledCatalogue.reconcileFromProduct(
                                                    applicationContext,
                                                    retrogradeDb,
                                                    explicit,
                                                )
                                            }
                                        },
                                        contentManagement = true,
                                        onOpenFirmware = { navController.navigateToRoute(MainRoute.SETTINGS_BIOS) },
                                        games = gemRoster,
                                        actionsEnabled = !mainUIState.operationInProgress,
                                        onOpenGuest = { launchIfPermitted(it, false) },
                                        onOpenCartridge = onGameClick,
                                        onOpenStorageBrowser = {
                                            navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                                        },
                                        onOpenSafeSave = { navController.navigateToRoute(MainRoute.SAFESAVE) },
                                        onOpenShelf = navController::returnToShelf,
                                        onOpenHelp = null,
                                    )
                                }
                            }
                        }
                    }
                    composable(MainRoute.CONSOLE_PS3) {
                        if (!NativeGameSystems.ps3Active) {
                            androidx.compose.runtime.LaunchedEffect(Unit) { navController.returnToShelf() }
                            return@composable
                        }
                        com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
                            androidx.compose.material3.Surface(
                                modifier = Modifier.padding(padding).fillMaxSize(),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                            ) {
                                androidx.compose.foundation.layout.Column(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                                            .padding(12.dp),
                                ) {
                                    com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management(
                                        authorise = { authoriseDevicePolicyChange(profileHost) },
                                        games = gemRoster,
                                        onOpenGuest = { launchIfPermitted(it, false) },
                                        onOpenCartridge = onGameClick,
                                        onOpenSafeSave = { navController.navigateToRoute(MainRoute.SAFESAVE) },
                                        onOpenStorageBrowser = {
                                            navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                                        },
                                        onOpenShelf = navController::returnToShelf,
                                        onOpenHelp = null,
                                    )
                                }
                            }
                        }
                    }
                    composable(MainRoute.HELP_CENTRE) { entry ->
                        val catArg = entry.arguments?.getString("category")?.takeIf { it.isNotBlank() }
                        val artArg = entry.arguments?.getString("article")?.takeIf { it.isNotBlank() }
                        com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreScreen(
                            modifier = Modifier.padding(padding),
                            initialCategory = catArg,
                            initialArticleId = artArg,
                            onAction = { target ->
                                when (target) {
                                    HelpActionTarget.OPEN_SHELF ->
                                        navController.returnToShelf()
                                    HelpActionTarget.OPEN_CARTVAULT ->
                                        navController.navigateToRoute(MainRoute.CARTVAULT)
                                    HelpActionTarget.OPEN_VITA_MANAGEMENT ->
                                        navController.navigateToRoute(MainRoute.CONSOLE_VITA)
                                    HelpActionTarget.OPEN_PS3_MANAGEMENT ->
                                        navController.navigateToRoute(MainRoute.CONSOLE_PS3)
                                    HelpActionTarget.OPEN_BIOS ->
                                        navController.navigateToRoute(MainRoute.SETTINGS_BIOS)
                                    HelpActionTarget.OPEN_DEVICE_FIT ->
                                        navController.navigateToRoute(MainRoute.DEVICE_FIT)
                                    HelpActionTarget.OPEN_DEVICE_SETUP ->
                                        navController.navigateToRoute(MainRoute.DEVICE_SETUP)
                                    HelpActionTarget.OPEN_SYSTEM_MANAGEMENT ->
                                        navController.navigateToRoute(MainRoute.SYSTEM_MANAGEMENT)
                                    HelpActionTarget.OPEN_CONSOLE_MANAGER ->
                                        navController.navigateToRoute(MainRoute.CARTVAULT_CONSOLES)
                                    HelpActionTarget.OPEN_STORAGE_BROWSER ->
                                        navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                                    HelpActionTarget.OPEN_CONTROLLERS ->
                                        startActivity(
                                            android.content.Intent(
                                                applicationContext,
                                                ControllerSettingsActivity::class.java,
                                            ),
                                        )
                                    HelpActionTarget.OPEN_SMARTVISUAL ->
                                        navController.navigateToRoute(MainRoute.SETTINGS_SMARTVISUAL)
                                    HelpActionTarget.OPEN_DISPLAY ->
                                        navController.navigateToRoute(MainRoute.SETTINGS_DISPLAY)
                                    HelpActionTarget.OPEN_SAFESAVE ->
                                        navController.navigateToRoute(MainRoute.SAFESAVE)
                                    HelpActionTarget.OPEN_PROFILES ->
                                        navController.navigateToRoute(MainRoute.PROFILES)
                                    HelpActionTarget.OPEN_CUSTOMISATION_STUDIO -> {
                                        if (shelfReady) {
                                            studioDestination.value = StudioDestination.HOME
                                            editingAppearance.value = true
                                        }
                                    }
                                    HelpActionTarget.OPEN_CARTLINK ->
                                        navController.navigateToRoute(MainRoute.CARTLINK)
                                    HelpActionTarget.OPEN_SUPPORT ->
                                        onOpenSupport()
                                }
                            },
                            onOpenSupport = onOpenSupport,
                        )
                    }
                    composable(MainRoute.DEVICE_FIT) {
                        com.swordfish.lemuroid.app.shared.setup.DeviceFitDestination(
                            modifier = Modifier.padding(padding),
                            authoriseFirmware = { authoriseDevicePolicyChange(profileHost) },
                            onOpenFirmware = { navController.navigate(MainRoute.SETTINGS_BIOS.route) },
                        )
                    }
                    composable(MainRoute.DEVICE_SETUP) {
                        androidx.compose.foundation.layout.Column(Modifier.padding(padding)) {
                            UnifiedSetupScreen(
                                onFinished = { navController.returnToShelf() },
                                onCancelled = { navController.returnToShelf() },
                                authoriseFinish = {
                                    authoriseDevicePolicyChange(
                                        profileHost,
                                        allowFirstSetup = !UnifiedSetupStore.open(applicationContext).isCompleted,
                                    )
                                },
                                onOpenFirmware = { navController.navigate(MainRoute.SETTINGS_BIOS.route) },
                                guidanceStatus =
                                    mapOf(
                                        SetupGuidanceSection.PROFILE to
                                            if (profileHost.activeProfile != null) {
                                                "Active player selected"
                                            } else {
                                                "Choose a player if needed"
                                            },
                                    ),
                                onOpenGuidance = { section ->
                                    val route =
                                        when (section) {
                                            SetupGuidanceSection.PROFILE -> MainRoute.PROFILES
                                            SetupGuidanceSection.SYSTEMS -> MainRoute.SYSTEM_MANAGEMENT
                                            SetupGuidanceSection.VISUALS -> MainRoute.SETTINGS_SMARTVISUAL
                                            SetupGuidanceSection.CONTROLS -> MainRoute.SETTINGS_INPUT_DEVICES
                                            SetupGuidanceSection.SOURCES -> MainRoute.CARTVAULT
                                            SetupGuidanceSection.FIRMWARE -> MainRoute.SETTINGS_BIOS
                                        }
                                    navController.navigate(route.route)
                                },
                            )
                        }
                    }
                    composable(MainRoute.SYSTEM_MANAGEMENT) {
                        com.swordfish.lemuroid.app.shared.setup.SystemManagementDestination(
                            modifier = Modifier.padding(padding),
                            authoriseChange = { authoriseDevicePolicyChange(profileHost) },
                            onOpenFirmware = { navController.navigate(MainRoute.SETTINGS_BIOS.route) },
                        )
                    }
                    composable(MainRoute.FAVORITES) {
                        FavoritesScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory = FavoritesViewModel.Factory(retrogradeDb),
                                ),
                            onGameClick = onGameClick,
                            onGameLongClick = onGameLongClick,
                        )
                    }
                    composable(MainRoute.SEARCH) {
                        SearchScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory = SearchViewModel.Factory(retrogradeDb),
                                ),
                            searchQuery = mainUIState.searchQuery,
                            onGameClick = onGameClick,
                            onGameLongClick = onGameLongClick,
                            onGameFavoriteToggle = onGameFavoriteToggle,
                            onResetSearchQuery = { mainViewModel.changeQueryString("") },
                        )
                    }
                    composable(MainRoute.SYSTEMS) {
                        MetaSystemsScreen(
                            modifier = Modifier.padding(padding),
                            navController = navController,
                            viewModel =
                                viewModel(
                                    factory =
                                        MetaSystemsViewModel.Factory(
                                            retrogradeDb,
                                            applicationContext,
                                        ),
                                ),
                        )
                    }
                    composable(MainRoute.SYSTEM_GAMES) { entry ->
                        val metaSystemId = entry.arguments?.getString("metaSystemId")
                        GamesScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        GamesViewModel.Factory(
                                            retrogradeDb,
                                            MetaSystemID.valueOf(metaSystemId!!),
                                        ),
                                ),
                            onGameClick = onGameClick,
                            onGameLongClick = onGameLongClick,
                            onGameFavoriteToggle = onGameFavoriteToggle,
                        )
                    }
                    composable(MainRoute.SETTINGS) {
                        SettingsScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        SettingsViewModel.Factory(
                                            applicationContext,
                                            settingsInteractor,
                                            saveSyncManager,
                                            FlowSharedPreferences(
                                                SharedPreferencesHelper.getLegacySharedPreferences(
                                                    applicationContext,
                                                ),
                                            ),
                                        ),
                                ),
                            navController = navController,
                            onOpenRecovery = { recoveryOpen.value = true },
                            onOpenAppearance =
                                if (shelfReady) {
                                    {
                                        studioDestination.value = StudioDestination.HOME
                                        editingAppearance.value = true
                                    }
                                } else {
                                    null
                                },
                            onOpenHelp = onHelpPressed,
                        )
                    }
                    composable(MainRoute.SETTINGS_SUPPORTED_GAMES) {
                        SupportedGamesScreen(
                            modifier = Modifier.padding(padding),
                            onAddGames = { settingsInteractor.changeLocalStorageFolder() },
                        )
                    }
                    composable(MainRoute.SETTINGS_DISPLAY) {
                        com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen(
                            modifier = Modifier.padding(padding),
                        )
                    }
                    composable(MainRoute.SETTINGS_LAYOUT) {
                        PivotArcSettingsScreen(modifier = Modifier.padding(padding))
                    }
                    composable(MainRoute.SETTINGS_ADVANCED) {
                        AdvancedSettingsScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        AdvancedSettingsViewModel.Factory(
                                            applicationContext,
                                            settingsInteractor,
                                        ),
                                ),
                            navController = navController,
                        )
                    }
                    composable(MainRoute.SETTINGS_BIOS) {
                        BiosScreen(
                            onOpenVault = { navController.navigateToRoute(MainRoute.CARTVAULT) },
                            onOpenVitaManagement = { navController.navigateToRoute(MainRoute.CONSOLE_VITA) },
                            onOpenPs3Management = { navController.navigateToRoute(MainRoute.CONSOLE_PS3) },
                            onOpenHelp = { articleId -> onOpenHelpArticle(articleId) },
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory = BiosSettingsViewModel.Factory(biosManager),
                                ),
                            onOpenFileManager = {
                                navController.navigate("files/${FileManagerEntry.FIRMWARE_BIOS.name}")
                            },
                            authoriseConsoleAccess = { authoriseDevicePolicyChange(profileHost) },
                        )
                    }
                    composable(MainRoute.SETTINGS_CORES_SELECTION) {
                        CoresSelectionScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        CoresSelectionViewModel.Factory(
                                            applicationContext,
                                            coresSelection,
                                        ),
                                ),
                        )
                    }
                    composable(MainRoute.SETTINGS_INPUT_DEVICES) {
                        InputDevicesSettingsScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        InputDevicesSettingsViewModel.Factory(
                                            applicationContext,
                                            inputDeviceManager,
                                        ),
                                ),
                        )
                    }
                    composable(MainRoute.SETTINGS_SAVE_SYNC) {
                        SaveSyncSettingsScreen(
                            modifier = Modifier.padding(padding),
                            viewModel =
                                viewModel(
                                    factory =
                                        SaveSyncSettingsViewModel.Factory(
                                            application,
                                            saveSyncManager,
                                        ),
                                ),
                        )
                    }

                    // Wave 3 Phase B mounted destinations. Each B3 screen is a
                    // child of its existing host surface (see the NAV HOOK
                    // register); the baseline destinations above are unchanged.
                    composable(MainRoute.PLAYER_ACTIVITY) {
                        PlayerActivityRoute(
                            modifier = Modifier.padding(padding),
                            games = gemRoster,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(MainRoute.CARTVAULT_CONSOLES) {
                        CartVaultConsolesDestination(
                            profileHost = profileHost,
                            games = gemRoster,
                            biosManager = biosManager,
                            onOpenStorageBrowser = {
                                navController.navigate("files/${FileManagerEntry.CARTVAULT_STORAGE.name}")
                            },
                            onOpenSafeSave = { navController.navigateToRoute(MainRoute.SAFESAVE) },
                            onOpenFirmware = { navController.navigateToRoute(MainRoute.SETTINGS_BIOS) },
                            onSupport = onOpenSupport,
                            modifier = Modifier.padding(padding),
                        )
                    }
                    composable(MainRoute.CARTRIDGE_MANAGEMENT) { entry ->
                        val cartridgeId = entry.arguments?.getString("cartridgeId").orEmpty()
                        val game = gemRoster.firstOrNull { it.cartridgeId == cartridgeId }
                        if (game != null) {
                            CartridgeManagementDestination(
                                onCreateModified = createModified,
                                authoriseVita = { authoriseDevicePolicyChange(profileHost) },
                                game = game,
                                database = retrogradeDb,
                                saveBinding = cartridgeSaveBinding,
                                vaultVisibility = vaultVisibility,
                                onDeleted = { navController.popBackStack() },
                                onBrowseFiles = {
                                    navController.navigate("files/${FileManagerEntry.CARTRIDGE_FILES.name}")
                                },
                                onLaunchGame = launchIfPermitted,
                                modifier = Modifier.padding(padding),
                            )
                        } else {
                            Text(
                                "This cartridge is no longer in the library.",
                                modifier = Modifier.padding(padding),
                            )
                        }
                    }
                    composable(MainRoute.PROFILES) {
                        ProfileManagerDestination(
                            onAppearance = {
                                studioDestination.value = StudioDestination.HOME
                                editingAppearance.value = true
                            },
                            onOpenStudio = { destination ->
                                studioDestination.value = destination
                                editingAppearance.value = true
                            },
                            profileHost = profileHost,
                            games = gemRoster,
                            managerVerified = juniorSessionGate.isManagerSetupValid(),
                            onVerifyManager = {
                                lifecycleScope.launch {
                                    juniorSessionGate.authenticateForSetup(
                                        inJuniorSession = inJuniorSession,
                                        verifier = { parentCredentialVerifier.verify() },
                                    )
                                }
                            },
                            onOpenPlayroom = {
                                juniorSessionGate.lockForJuniorSession()
                                navController.navigate(MainRoute.JUNIOR_PLAYROOM.route) {
                                    popUpTo(0) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onReturnToShelf = navController::returnToShelf,
                            onEnterJuniorSession = { juniorSessionGate.lockForJuniorSession() },
                            onAuthenticateJuniorExit = {
                                val (outcome, grant) =
                                    juniorSessionGate.requestFreshExitFromJunior {
                                        parentCredentialVerifier.verify()
                                    }
                                outcome ==
                                    com.swordfish.lemuroid.app.shared.profile.JuniorSessionGate.ExitOutcome.GRANTED &&
                                    juniorSessionGate.consumeExitGrant(grant)
                            },
                            modifier = Modifier.padding(padding),
                        )
                    }
                    composable(MainRoute.SETTINGS_SMARTVISUAL) {
                        SmartVisualDestination(
                            onSupport = onOpenSupport,
                            modifier = Modifier.padding(padding),
                        )
                    }
                    composable(MainRoute.FILE_MANAGER) { entry ->
                        com.swordfish.lemuroid.app.mobile.feature.product.LegacySaveAccessGate(
                            verify = { authoriseDevicePolicyChange(profileHost) },
                            onOpenProfiles = { navController.navigateToRoute(MainRoute.PROFILES) },
                        ) {
                            val fileEntry =
                                runCatching {
                                    FileManagerEntry.valueOf(entry.arguments?.getString("entry").orEmpty())
                                }.getOrDefault(FileManagerEntry.HOME)
                            FileManagerDestination(
                                entry = fileEntry,
                                contentId = entry.savedStateHandle.get<String>("addonCartridge"),
                                closeContent = { navController.popBackStack() },
                                biosManager = biosManager,
                                games = gemRoster,
                                binding = cartridgeSaveBinding,
                                database = retrogradeDb,
                                onLaunchGame = { game, restart -> launchIfPermitted(game, restart) },
                                modifier = Modifier.padding(padding),
                            )
                        }
                    }
                    composable(MainRoute.JUNIOR_PLAYROOM) {
                        JuniorPlayroomDestination(
                            profileHost = profileHost,
                            games = gemRoster,
                            managerVerified = false,
                            onPlay = { game -> launchIfPermitted(game, false) },
                            onOpenManagerSettings = requestAuthenticatedJuniorExit,
                            approvePreset = { parentCredentialVerifier.verify() },
                            authNotice = juniorSessionGate.lastAuthFailureMessage,
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
            }

            if (recoveryOpen.value) {
                CartridgeRecoveryDialog(
                    database = retrogradeDb,
                    binding = cartridgeSaveBinding,
                    onDismiss = { recoveryOpen.value = false },
                    onUpdated = { shelfViewModel.reload(clearUndo = true) },
                )
            }

            if (shelfEditTools.value) {
                ShelfEditToolsDialog(
                    onDismiss = { shelfEditTools.value = false },
                    onAddSection = { creatingSection.value = true },
                    onRemoveAllSpaces = { shelfViewModel.edit { it.removeAllSpaces() } },
                    onArrangeTitle = { shelfViewModel.autoArrange(ShelfArrangeMode.TITLE_A_TO_Z) },
                    onArrangeConsole = { shelfViewModel.autoArrange(ShelfArrangeMode.CONSOLE_THEN_TITLE) },
                )
            }
            if (creatingSection.value || editingSection.value != null) {
                SectionEditor(
                    section = editingSection.value,
                    onDismiss = {
                        creatingSection.value = false
                        editingSection.value = null
                    },
                    onEdit = { transform -> shelfViewModel.edit(transform = transform) },
                )
            }
            if (editingAppearance.value && shelfState.layout != null) {
                val activeProfile = profileHost.activeProfile
                val activeKind = activeProfile?.kind ?: com.swordfish.lemuroid.app.shared.profile.ProfileKind.MANAGER
                val canEditCartIdentity =
                    activeKind != com.swordfish.lemuroid.app.shared.profile.ProfileKind.JUNIOR &&
                        (activeProfile != null || profileHost.state.profiles.isEmpty())
                ShelfAppearanceEditor(
                    sections = shelfState.layout.sections,
                    appearance = shelfState.layout.appearance,
                    exchange =
                        com.swordfish.lemuroid.app.mobile.feature.shelf.DesignExchange(
                            designUri,
                            { incomingDesign.value = null },
                            shelfState.layout.sections.mapNotNull {
                                it.banner?.takeIf {
                                        b ->
                                    b.enabled
                                }?.copy(image = null)
                            }.distinct(),
                            shelfViewModel::importDesign,
                        ),
                    onDismiss = {
                        editingAppearance.value = false
                        incomingDesign.value = null
                    },
                    onSave = { newAppearance, banners ->
                        shelfViewModel.editConfirmed(false, { published ->
                            reactionClock?.applied(
                                published.appearance == newAppearance &&
                                    banners.all { (id, banner) ->
                                        published.sections.any { it.id == id && it.banner == banner }
                                    },
                            )
                        }) { layout ->
                            layout.withStudioDesign(newAppearance, banners)
                        }
                    },
                    initialDestination = studioDestination.value,
                    playerName = activeProfile?.displayName ?: "Owner",
                    playerKind = activeKind,
                    playerIdentity =
                        com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity.forProfile(
                            activeProfile,
                        ),
                    canEditIdentity = canEditCartIdentity,
                    onSaveIdentity = { newIdentity ->
                        refreshScope.launch {
                            val current = profileHost.state
                            if (!canEditCartIdentity || current.active() != activeProfile) return@launch
                            val baseline =
                                if (current.active() == null) {
                                    profileHost.ensureManagerBaseline(current)
                                } else {
                                    current
                                }
                            val target = baseline.active() ?: return@launch
                            val lifecycle =
                                com.swordfish.lemuroid.app.shared.profile.ProfileLifecycleManager(
                                    Wave3JuniorPolicyConfig,
                                ) {
                                    false // Appearance changes are restricted to the current non-Junior profile.
                                }
                            val result = lifecycle.setIdentity(baseline, target.profileId, newIdentity)
                            if (result is com.swordfish.lemuroid.app.shared.profile.ProfileOperation.Applied) {
                                profileHost.persistAsync(result.state)
                            }
                        }
                    },
                    onSwitchPlayer = {
                        editingAppearance.value = false
                        navController.navigateToRoute(MainRoute.PROFILES)
                    },
                )
            }

            coverGameId.value?.let { id ->
                CartridgeDetailHost(
                    gameId = id,
                    database = retrogradeDb,
                    resumeAvailable = { game -> canResumeCartridge(game) },
                    directSetup = directSetup.value && !inJuniorSession,
                    extras =
                        if (inJuniorSession) {
                            null
                        } else {
                            { record, close, group, navigate ->
                                MainGameContextActions(
                                    onShelfFlip =
                                        if (currentRoute == MainRoute.HOME && shelfReady && !arrangingShelf.value) {
                                            { game ->
                                                val key =
                                                    com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey(
                                                        game.systemId,
                                                        game.fileUri,
                                                    )
                                                shelfViewModel.edit { it.flipCartridge(key) }
                                            }
                                        } else {
                                            null
                                        },
                                    selectedGame = record, dismiss = close, group = group, navigate = navigate,
                                    onStorageManager = { openStorage(it) },
                                    onGameContent = { game ->
                                        when (game.systemId) {
                                            "psp", "vita" -> {
                                                patchBaseId.value = game.cartridgeId
                                                cartvaultInitialPage.value =
                                                    if (game.systemId == "psp") "editionContent" else "vita"
                                                navController.navigateToRoute(MainRoute.CARTVAULT)
                                            }
                                            else -> {
                                                val folder = FileManagerEntry.CARTRIDGE_FILES.name
                                                navController.navigate("files/$folder")
                                                navController.currentBackStackEntry?.savedStateHandle?.set(
                                                    "addonCartridge",
                                                    game.cartridgeId,
                                                )
                                            }
                                        }
                                    },
                                    sections = shelfState.layout?.sections.orEmpty(),
                                    onMove = { game, sectionId ->
                                        val key =
                                            com.swordfish.lemuroid.app.mobile.feature.shelf.shelfGameKey(
                                                game.systemId,
                                                game.fileUri,
                                            )
                                        shelfViewModel.edit { current ->
                                            val cell =
                                                current.sections.flatMap { it.cells }.firstOrNull { it.gameKey == key }
                                            if (cell == null || current.sections.none { it.id == sectionId }) {
                                                current
                                            } else {
                                                current.moveCell(
                                                    cell.id,
                                                    sectionId,
                                                )
                                            }
                                        }
                                    },
                                    shortcutSupported = gameInteractor.supportShortcuts(),
                                    onGameRestart = { launchIfPermitted(it, true) },
                                    onFavoriteToggle = { game: Game, isFavorite: Boolean ->
                                        gameInteractor.onFavoriteToggle(game, isFavorite)
                                    },
                                    onCreateShortcut = { gameInteractor.onCreateShortcut(it) },
                                    onSetCustomName = { game, name -> gameInteractor.onSetCustomName(game, name) },
                                    onClearCustomName = { game -> gameInteractor.onClearCustomName(game) },
                                    onOpenVault = { navController.navigateToRoute(MainRoute.CARTVAULT) },
                                    onHideFromShelf = { game ->
                                        refreshScope.launch {
                                            if (vaultVisibility.setHidden(game.cartridgeId, true)) {
                                                val undo =
                                                    refreshMessages.showSnackbar(
                                                        "Hidden from Shelf",
                                                        actionLabel = "Undo",
                                                    )
                                                if (undo == SnackbarResult.ActionPerformed) {
                                                    vaultVisibility.setHidden(game.cartridgeId, false)
                                                }
                                            } else {
                                                refreshMessages.showSnackbar("Could not hide cartridge.")
                                            }
                                        }
                                    },
                                    onRemoveRegistration =
                                        if (mainUIState.operationInProgress) {
                                            null
                                        } else {
                                            { game ->
                                                registrationOnly.value = true
                                                deleteCandidate.value = game
                                            }
                                        },
                                    onDeleteGame =
                                        if (mainUIState.operationInProgress) {
                                            null
                                        } else {
                                            { game ->
                                                registrationOnly.value = false
                                                deleteCandidate.value = game
                                            }
                                        },
                                    onCreateModified = createModified,
                                    onOpenCartridgeManagement = { game ->
                                        navController.navigate("library/cartridge/${game.cartridgeId}")
                                    },
                                )
                            }
                        },
                    sourceBounds = pickupSource.value,
                    onDismiss = dismissCover,
                    onOpen = { game ->
                        dismissCover()
                        launchIfPermitted(game, false)
                    },
                    onChangeCover = gameInteractor::onSetCustomCoverUri,
                    onResetCover = gameInteractor::onClearCustomCoverUri,
                    onOpenIntelligence = { game ->
                        dismissCover()
                        gemCartridgeId.value = game.cartridgeId
                        if (currentRoute != MainRoute.GEM) navController.navigateToRoute(MainRoute.GEM)
                    },
                    onUseOnlineCover = gameInteractor::useOnlineCover,
                )
            }

            deleteCandidate.value?.let { game ->
                val detach = registrationOnly.value
                val vita =
                    com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract.titleId(
                        game.systemId,
                        game.fileUri,
                    )
                val managed = game.installedForRemoval()
                val action =
                    when {
                        detach -> "Remove from library"
                        managed -> "Uninstall"
                        else -> "Delete game files"
                    }
                val disc =
                    !detach && !managed && '#' !in game.fileUri &&
                        game.fileName.substringAfterLast('.').lowercase() in setOf("cue", "gdi")
                val media =
                    androidx.compose.runtime.produceState<List<String>?>(null, game, disc) {
                        if (disc) {
                            value =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        val parts = retrogradeDb.dataFileDao().selectDataFilesForGame(game.id)
                                        (parts.map { it.fileName } + game.fileName).distinct()
                                    }.getOrDefault(emptyList())
                                }
                        }
                    }
                val deleteProgress = remember(game.cartridgeId) { mutableStateOf(false) }
                AlertDialog(
                    onDismissRequest = { deleteCandidate.value = null },
                    title = { Text("$action?") },
                    text = {
                        androidx.compose.foundation.layout.Column(
                            Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                        ) {
                            Text(game.displayName())
                            if (disc) {
                                Text("Disc files for all players · shared files are protected")
                                val files = media.value
                                if (files == null) {
                                    Text("Checking tracks…")
                                } else if (files.isEmpty()) {
                                    Text("Cannot verify tracks. Refresh your library.")
                                } else {
                                    files.forEach { Text(it) }
                                }
                            }
                            Text(
                                when {
                                    detach -> "Remove for all players. Files stay. Restore in Game Library."
                                    vita != null -> "Remove the installed Vita title. Keep firmware and shared data."
                                    game.fileUri.contains(
                                        "/cartvault-installed/",
                                    ) -> "Delete this installed copy and its tracks. The source archive stays."
                                    game.fileName.endsWith(".cue", true) && !game.fileUri.contains("#") ->
                                        "Delete this CUE and unshared tracks."
                                    managed ->
                                        "Remove this installation only. The original game stays."
                                    game.fileUri.contains(
                                        "#",
                                    ) -> "Delete the source archive only if no other cartridge uses it."
                                    game.fileName.endsWith(
                                        ".gdi",
                                        true,
                                    ) -> "Delete the GDI and its verified, unshared tracks."
                                    else -> "Delete the source file from storage."
                                },
                            )
                            if (!detach) Text("Confirm with your device credential to delete files.")
                            Text("Saves, states and SafeSave backups are kept by default.")
                            if (!managed && !detach) {
                                androidx.compose.foundation.layout.Row {
                                    androidx.compose.material3.Checkbox(
                                        checked = deleteProgress.value,
                                        onCheckedChange = { deleteProgress.value = it },
                                    )
                                    Text("Also permanently delete this cartridge’s saves and records")
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !disc || !media.value.isNullOrEmpty(), onClick = {
                            val removeProgress = deleteProgress.value
                            deleteCandidate.value = null
                            refreshScope.launch {
                                if (!detach && !authoriseDevicePolicyChange(profileHost)) {
                                    android.widget.Toast.makeText(
                                        applicationContext,
                                        "Manager approval required. Nothing was deleted.",
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                    return@launch
                                }
                                var deleteResult: GameDeleteResult? = null
                                val result =
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            if (vita != null && !detach) {
                                                VitaInstalledCatalogue.uninstall(
                                                    applicationContext,
                                                    retrogradeDb,
                                                    vita,
                                                    expectedCartridge = game.cartridgeId,
                                                )
                                            } else {
                                                LibraryIndexWork.refreshLock.withLock {
                                                    check(
                                                        GameProcessLock.withIdleAccess(applicationContext) {
                                                            val deleter =
                                                                GameDeleter(
                                                                    applicationContext,
                                                                    retrogradeDb,
                                                                    cartridgeSaveBinding,
                                                                    CustomCoverManager(applicationContext),
                                                                )
                                                            if (detach) {
                                                                deleter.removeRegistration(game)
                                                            } else {
                                                                deleteResult =
                                                                    deleter.delete(
                                                                        game,
                                                                        vaultVisibility,
                                                                        deleteProgress = removeProgress,
                                                                    )
                                                            }
                                                        },
                                                    ) { "Close the running game first" }
                                                }
                                            }
                                        }
                                    }
                                if (result.isSuccess) {
                                    onRefreshLibrary()
                                    // PREP-10 Step 5: name any record types whose cleanup
                                    // failed; they remain as inert orphans and cannot
                                    // restore the deleted game.
                                    val cleanupFailures = deleteResult?.cleanupFailures.orEmpty()
                                    if (cleanupFailures.isEmpty()) {
                                        refreshMessages.showSnackbar(
                                            when {
                                                detach -> "Removed from library. Files and saves kept."
                                                removeProgress -> "Source and selected progress removed."
                                                managed -> "Uninstalled. Saves kept."
                                                else -> "Source deleted. Saves kept."
                                            },
                                        )
                                    } else {
                                        refreshMessages.showSnackbar(
                                            "Game deleted. Could not clean up: " +
                                                cleanupFailures.joinToString(", ") +
                                                ". Those records are inert and cannot restore the game.",
                                        )
                                    }
                                } else if (result.exceptionOrNull() is InstallationUnavailable ||
                                    (!managed && !detach && game.fileUri.startsWith("content:"))
                                ) {
                                    val response =
                                        refreshMessages.showSnackbar(
                                            result.exceptionOrNull()?.message ?: "Review installation storage.",
                                            actionLabel = "Storage Manager",
                                        )
                                    if (response == SnackbarResult.ActionPerformed) openStorage(game)
                                } else {
                                    refreshMessages.showSnackbar(
                                        when (val cause = result.exceptionOrNull()) {
                                            is SecurityException -> "Grant folder write access in CARTVAULT."
                                            is java.io.FileNotFoundException -> "Reconnect storage and refresh."
                                            is IllegalStateException, is java.io.IOException ->
                                                cause.message ?: "Check storage access and refresh the library."
                                            else -> "Deletion stopped. Check the cartridge in CARTVAULT and refresh."
                                        },
                                    )
                                }
                            }
                        }) { Text(action) }
                    },
                    dismissButton = {
                        TextButton(onClick = { deleteCandidate.value = null }) {
                            Text("Cancel")
                        }
                    },
                )
            }

            if (infoDialogDisplayed.value) {
                val message =
                    remember {
                        val systemFolders =
                            com.swordfish.lemuroid.lib.library.GameSystem
                                .all()
                                .joinToString(", ") { "<i>${it.id.dbname}</i>" }

                        getString(R.string.lemuroid_help_content)
                            .replace("\$SYSTEMS", systemFolders)
                    }

                AlertDialog(
                    text = { HtmlText(text = message) },
                    onDismissRequest = { infoDialogDisplayed.value = false },
                    confirmButton = { },
                )
            }
        }
    }

    override fun activity(): Activity = this

    override fun isBusy(): Boolean = mainViewModel.state.value.operationInProgress ?: false

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            BaseGameActivity.REQUEST_PLAY_GAME -> {
                GlobalScope.safeLaunch {
                    if (gameLauncher.reopenNativeGame(this@MainActivity, data)) return@safeLaunch
                    gameLaunchTaskHandler.handleGameFinish(
                        true,
                        this@MainActivity,
                        resultCode,
                        data,
                    )
                    if (resultCode == Activity.RESULT_OK) {
                        withContext(Dispatchers.Main) { achievementReturn.value++ }
                    }
                }
            }
        }
    }

    @dagger.Module
    abstract class Module {
        @dagger.Module
        companion object {
            @Provides
            @PerActivity
            @JvmStatic
            fun settingsInteractor(
                activity: MainActivity,
                directoriesManager: DirectoriesManager,
            ) = SettingsInteractor(activity, directoriesManager)

            @Provides
            @PerActivity
            @JvmStatic
            fun gameInteractor(
                activity: MainActivity,
                retrogradeDb: RetrogradeDatabase,
                shortcutsGenerator: ShortcutsGenerator,
                gameLauncher: GameLauncher,
                customCoverManager: CustomCoverManager,
            ) = GameInteractor(activity, retrogradeDb, false, shortcutsGenerator, gameLauncher, customCoverManager)
        }
    }
}

// AdaptiveWindow already ends the mounted app above the physical grip and system navigation.
internal fun productInsets(
    insets: WindowInsets,
    mounted: Boolean,
): WindowInsets = if (mounted) insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) else insets
