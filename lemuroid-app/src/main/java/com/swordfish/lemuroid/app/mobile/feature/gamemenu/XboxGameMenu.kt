package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.shared.game.SessionDiagnostics
import com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360PipelineAB
import com.swordfish.lemuroid.app.shared.support.SupportActivity
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.app.shared.support.SupportTransport
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import kotlinx.coroutines.launch

/** Hosted in the existing SDL Activity's ComposeView; no engine or Activity launch. */
@Composable
internal fun XboxGameMenu(
    title: String,
    engineInfo: String,
    capabilities: XboxMenuCapabilities,
    onResume: () -> Unit,
    onReturnToShelf: () -> Unit,
    onCopyReport: () -> Unit,
    onProbe: () -> Unit,
    onPreviousEngine: () -> Unit,
    onRestart: (() -> Unit)? = null,
    appearance: ShelfAppearance? = null,
    console: String = "Xbox",
    storageHelp: String = "Xbox saves in-game to its virtual HDD. Emulator save states are not available.",
    pauseFeedback: String = "Menu open. This engine may continue running.",
    canResume: Boolean = true,
    game: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
    openCompanion: Boolean = false,
    onPin: ((com.swordfish.lemuroid.app.mobile.feature.main.CartlinkReference) -> Unit)? = null,
    performanceCaptureEnabled: Boolean = false,
    onTogglePerformanceCapture: (() -> Unit)? = null,
    pipelineABActive: String? = null,
    pipelineABQueued: String = "Engine default",
    onQueuePipelineAB: ((Xbox360PipelineAB.Mode) -> Unit)? = null,
    recovery: @Composable () -> Unit = {},
    supportDiagnostic: (() -> String?)? = null,
    supportReportFactory: (() -> SupportReport)? = null,
    audio: (@Composable () -> Unit)? = null,
    screenOptions: @Composable () -> Unit = {},
    controls: @Composable () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    fun supportReport(): SupportReport =
        supportReportFactory?.invoke() ?: SessionDiagnostics.report(
            context,
            playerMenuTitle(title),
            console,
            engineInfo,
            runCatching { supportDiagnostic?.invoke() }.getOrNull(),
            game,
        )

    val safeResume = canResume && capabilities.resume
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val showAppearance = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val showCartlink = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(openCompanion) }
    val cartlinkFullScreen = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val cartlinkAvailable =
        androidx.compose.runtime.remember(game) {
            game != null && com.swordfish.lemuroid.app.mobile.feature.main.eligible(context, game)
        }
    val liveAppearance =
        androidx.compose.runtime.remember(appearance) {
            androidx.compose.runtime.mutableStateOf(
                appearance ?: com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore.readSavedAppearance(context),
            )
        }
    GameMenuTheme(liveAppearance.value) {
        if (showAppearance.value) {
            val activeIdentity =
                androidx.compose.runtime.remember {
                    com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(context)
                }
            com.swordfish.lemuroid.app.mobile.feature.shelf.CustomisationStudioDialog(
                appearance = liveAppearance.value,
                onDismiss = { showAppearance.value = false },
                onSave = { updated ->
                    liveAppearance.value = updated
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
        val nav = rememberNavController()
        val route =
            nav.currentBackStackEntryAsState().value?.destination?.route
                ?.let { GameMenuRoute.findByRoute(it) } ?: GameMenuRoute.HOME
        val page =
            when {
                showCartlink.value -> "CARTLINK"
                route == GameMenuRoute.HOME -> "Game menu"
                route == GameMenuRoute.CONTROLS -> "Controls"
                route == GameMenuRoute.APPEARANCE -> "Appearance"
                route == GameMenuRoute.GRAPHICS -> "Graphics"
                route == GameMenuRoute.DISPLAY -> "Display"
                route == GameMenuRoute.AUDIO -> "Audio"
                route == GameMenuRoute.STATES -> "Save & Load"
                route == GameMenuRoute.DIAGNOSTICS -> "Diagnostics"
                route == GameMenuRoute.TROUBLESHOOTING -> "Troubleshooting"
                else -> "Advanced"
            }
        GameMenuPanel(
            title,
            console,
            page,
            showCartlink.value || route.canGoBack(),
            onBack = {
                if (showCartlink.value) {
                    cartlinkFullScreen.value = false
                    showCartlink.value = false
                } else if (!nav.popBackStack()) {
                    if (safeResume) onResume() else onReturnToShelf()
                }
            },
            onResume = {
                cartlinkFullScreen.value = false
                showCartlink.value = false
                if (safeResume) onResume()
            },
            statusMessage = null,
            fullScreen = showCartlink.value && cartlinkFullScreen.value,
        ) {
            if (showCartlink.value && game != null) {
                com.swordfish.lemuroid.app.mobile.feature.main.Consult(
                    game = game,
                    close = {
                        cartlinkFullScreen.value = false
                        showCartlink.value = false
                        if (safeResume) onResume()
                    },
                    pin = {
                        onPin?.invoke(it)
                        if (safeResume && onPin != null) onResume()
                        cartlinkFullScreen.value = false
                        showCartlink.value = false
                    },
                    fullScreen = cartlinkFullScreen.value,
                    onToggleFullScreen = { cartlinkFullScreen.value = it },
                )
            } else {
                NavHost(nav, startDestination = GameMenuRoute.HOME.route, modifier = Modifier.fillMaxSize()) {
                    composable(GameMenuRoute.HOME) {
                        SharedGameMenuHome(
                            capabilities =
                                capabilities.home.copy(
                                    reporting = true,
                                    audio = audio != null,
                                ),
                            extras = {
                                if (safeResume && onRestart != null) RestartGameLink(onRestart)
                                GameMenuLink("Graphics") { nav.navigateToRoute(GameMenuRoute.GRAPHICS) }
                                GameMenuLink("Appearance") { nav.navigateToRoute(GameMenuRoute.APPEARANCE) }
                                if (cartlinkAvailable && game != null) {
                                    val activeCompanion =
                                        androidx.compose.runtime.remember(game.cartridgeId, showCartlink.value) {
                                            com.swordfish.lemuroid.app.mobile.feature.main.CartlinkPreferencesStore
                                                .activeCompanion(context, game)
                                        }
                                    val label =
                                        if (activeCompanion != null) {
                                            "CARTLINK · ${activeCompanion.displayName}"
                                        } else {
                                            "CARTLINK · Set up companion"
                                        }
                                    GameMenuLink(
                                        label = label,
                                        icon = com.swordfish.lemuroid.R.drawable.cartdeck_brand_cartlink,
                                    ) {
                                        showCartlink.value = true
                                    }
                                }
                            },
                            onAction = { action ->
                                when (action) {
                                    GameMenuAction.RESUME -> if (safeResume) onResume()
                                    GameMenuAction.CONTROLS -> nav.navigateToRoute(GameMenuRoute.CONTROLS)
                                    GameMenuAction.DISPLAY -> nav.navigateToRoute(GameMenuRoute.DISPLAY)
                                    GameMenuAction.AUDIO -> nav.navigateToRoute(GameMenuRoute.AUDIO)
                                    GameMenuAction.STATES -> nav.navigateToRoute(GameMenuRoute.STATES)
                                    GameMenuAction.REPORT_PROBLEM -> {
                                        val report = SessionDiagnostics.persistFailureReport(context, supportReport())
                                        context.startActivity(SupportActivity.intent(context, report, game))
                                    }
                                    GameMenuAction.ADVANCED -> nav.navigateToRoute(GameMenuRoute.ADVANCED)
                                    GameMenuAction.RETURN_TO_SHELF -> onReturnToShelf()
                                    else -> Unit // Not advertised by this backend.
                                }
                            },
                            canResume = safeResume,
                        )
                    }
                    composable(GameMenuRoute.CONTROLS) { controls() }
                    composable(GameMenuRoute.DISPLAY) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            screenOptions()
                            DisplaySettingsScreen(
                                game,
                                libretroHost = false,
                                scrollable = false,
                                initialSection = "Display",
                            )
                        }
                    }
                    composable(GameMenuRoute.APPEARANCE) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            GameMenuLink("Customise controller") { showAppearance.value = true }
                            DisplaySettingsScreen(
                                game,
                                libretroHost = false,
                                scrollable = false,
                                initialSection = "Appearance",
                            )
                        }
                    }
                    composable(GameMenuRoute.GRAPHICS) {
                        DisplaySettingsScreen(game, libretroHost = false, initialSection = "Graphics")
                    }
                    if (audio != null) composable(GameMenuRoute.AUDIO) { audio() }
                    composable(GameMenuRoute.STATES) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(storageHelp, Modifier.padding(16.dp))
                            Text(
                                "Emulator save states are not available for this engine. " +
                                    "Use the game's own save system.",
                                Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    composable(GameMenuRoute.ADVANCED) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                "Additional options",
                                Modifier.padding(12.dp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (!safeResume) {
                                GameMenuLink("Report a Problem") {
                                    val report = SessionDiagnostics.persistFailureReport(context, supportReport())
                                    context.startActivity(SupportActivity.intent(context, report, game))
                                }
                                recovery()
                            }
                            DisplaySettingsScreen(
                                game,
                                libretroHost = false,
                                scrollable = false,
                                initialSection = "Advanced",
                            )
                            GameMenuLink("Diagnostics") { nav.navigateToRoute(GameMenuRoute.DIAGNOSTICS) }
                            if (capabilities.rollback) GameMenuLink("Previous Engine", onClick = onPreviousEngine)
                            GameMenuLink("Troubleshooting") { nav.navigateToRoute(GameMenuRoute.TROUBLESHOOTING) }
                        }
                    }
                    composable(GameMenuRoute.DIAGNOSTICS) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                            Text("Engine information", style = MaterialTheme.typography.titleMedium)
                            Text(engineInfo, style = MaterialTheme.typography.bodySmall)
                            Text(pauseFeedback, style = MaterialTheme.typography.bodySmall)
                            GameMenuLink("Report a Problem") {
                                val report = SessionDiagnostics.persistFailureReport(context, supportReport())
                                context.startActivity(SupportActivity.intent(context, report, game))
                            }
                            val copyLabel =
                                if (supportDiagnostic == null) "Copy engine/GPU report" else "Copy diagnostic report"
                            GameMenuLink(copyLabel) {
                                if (supportDiagnostic == null) {
                                    onCopyReport()
                                } else {
                                    SupportTransport.copy(context, supportReport())
                                    android.widget.Toast.makeText(
                                        context,
                                        "Diagnostic report copied.",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                            if (pipelineABActive != null && onQueuePipelineAB != null) {
                                Text(
                                    "Global Xbox 360 renderer/memory A/B (debug only). " +
                                        "Active: $pipelineABActive. Next launch: $pipelineABQueued. " +
                                        "One launch only; settings automatically reset. " +
                                        "No game files, saves or shader caches are cleared.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                GameMenuLink("Next launch: test draw skipping OFF") {
                                    onQueuePipelineAB(Xbox360PipelineAB.Mode.SKIP_OFF)
                                }
                                GameMenuLink("Next launch: test draw skipping ON") {
                                    onQueuePipelineAB(Xbox360PipelineAB.Mode.SKIP_ON)
                                }
                                Text(
                                    "XGFX-05 guest-memory ordering: disables early Vulkan upload hoisting " +
                                        "for one launch only. This may affect speed; " +
                                        "it does not stall pipeline compilation.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                GameMenuLink("Next launch: test ordered memory uploads") {
                                    onQueuePipelineAB(Xbox360PipelineAB.Mode.ORDERED_UPLOADS)
                                }
                                GameMenuLink("Next launch: restore engine default") {
                                    onQueuePipelineAB(Xbox360PipelineAB.Mode.NORMAL)
                                }
                            }
                            if (onTogglePerformanceCapture != null) {
                                Text(
                                    "Frame diagnostics are off by default and never appear over gameplay. " +
                                        "Start capture here for a test, then return here to stop and copy the report.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                GameMenuLink(
                                    if (performanceCaptureEnabled) {
                                        "Stop Xbox 360 frame capture"
                                    } else {
                                        "Start Xbox 360 frame capture"
                                    },
                                    onClick = onTogglePerformanceCapture,
                                )
                            }
                        }
                    }
                    composable(GameMenuRoute.TROUBLESHOOTING) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                "Use Report a Problem to submit diagnostics directly, " +
                                    "or copy the report for manual inspection. " + storageHelp,
                                Modifier.padding(16.dp),
                            )
                            GameMenuLink("Report a Problem") {
                                val report = SessionDiagnostics.persistFailureReport(context, supportReport())
                                context.startActivity(SupportActivity.intent(context, report, game))
                            }
                            if (safeResume) recovery()
                            if (capabilities.showProbe) GameMenuLink("Probe blank viewport (debug)", onClick = onProbe)
                        }
                    }
                }
            }
        }
    }
}

/** Edits the same settings manager observed by the live PadKit overlay. */
@Composable
internal fun XboxMenuControls(
    manager: TouchControllerSettingsManager,
    controllerId: TouchControllerID = TouchControllerID.XBOX,
    physicalMapping: @Composable () -> Unit = {},
    game: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
    motionArcHost: com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry.Host? = null,
    onSave: (TouchControllerSettingsManager.Orientation, TouchControllerSettingsManager.Settings) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (game == null) {
            physicalMapping()
            NativeTouchAdjustments(manager, controllerId, onSave)
        } else {
            UniversalControls(
                game,
                orientationSupported = false,
                libretroMotionArc = false,
                nativeMotionArcHost = motionArcHost,
                physical = physicalMapping,
                advanced = { NativeTouchAdjustments(manager, controllerId, onSave) },
            )
        }
    }
}

@Composable
private fun NativeTouchAdjustments(
    manager: TouchControllerSettingsManager,
    controllerId: TouchControllerID,
    onSave: (TouchControllerSettingsManager.Orientation, TouchControllerSettingsManager.Settings) -> Unit,
) {
    var orientation by remember { mutableStateOf(TouchControllerSettingsManager.Orientation.PORTRAIT) }
    val density = LocalDensity.current
    val insets = WindowInsets.displayCutout
    val settings by remember(manager, orientation, density, insets) {
        manager.observeSettings(controllerId, orientation, density, insets)
    }.collectAsState(TouchControllerSettingsManager.Settings())
    var edited by remember(settings, orientation) { mutableStateOf(settings) }
    Column(Modifier.padding(16.dp)) {
        Text("Touch controls", style = MaterialTheme.typography.titleMedium)
        GameMenuLink(
            if (orientation == TouchControllerSettingsManager.Orientation.PORTRAIT) "Portrait" else "Landscape",
        ) {
            orientation =
                if (orientation == TouchControllerSettingsManager.Orientation.PORTRAIT) {
                    TouchControllerSettingsManager.Orientation.LANDSCAPE
                } else {
                    TouchControllerSettingsManager.Orientation.PORTRAIT
                }
        }
        Text("Size")
        Slider(
            edited.scale.coerceIn(0f, 1f),
            { edited = edited.copy(scale = it) },
            modifier = Modifier.semantics { contentDescription = "Control size" },
            onValueChangeFinished = { onSave(orientation, edited) },
        )
        Text("Horizontal spacing")
        Slider(
            edited.marginX.coerceIn(0f, 1f),
            { edited = edited.copy(marginX = it) },
            modifier = Modifier.semantics { contentDescription = "Horizontal spacing" },
            onValueChangeFinished = { onSave(orientation, edited) },
        )
        Text("Vertical spacing")
        Slider(
            edited.marginY.coerceIn(0f, 1f),
            { edited = edited.copy(marginY = it) },
            modifier = Modifier.semantics { contentDescription = "Vertical spacing" },
            onValueChangeFinished = { onSave(orientation, edited) },
        )
    }
}

@Composable
internal fun RestartGameLink(onRestart: () -> Unit) {
    val confirming = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    GameMenuLink("Restart game") { confirming.value = true }
    if (confirming.value) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { confirming.value = false },
            title = { androidx.compose.material3.Text("Restart game?") },
            text = { androidx.compose.material3.Text("Unsaved progress will be lost. Your saved games will be kept.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirming.value = false
                    onRestart()
                }) { androidx.compose.material3.Text("Restart game") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirming.value = false }) {
                    androidx.compose.material3.Text("Cancel")
                }
            },
        )
    }
}
