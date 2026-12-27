package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.handle

@Composable
internal fun GameMenuTheme(
    appearance: ShelfAppearance? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val persisted = appearance ?: remember(context) { ShelfStore.readSavedAppearance(context) }
    androidx.compose.runtime.CompositionLocalProvider(LocalCompactCartdeckMenu provides true) {
        CartridgeLibraryTheme(persisted, content)
    }
}

/** The established right-side panel, shared by the Activity menu and native overlay. */
@Composable
internal fun GameMenuPanel(
    title: String,
    console: String,
    page: String,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onResume: () -> Unit,
    statusMessage: String? = null,
    fullScreen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backFocus = remember { FocusRequester() }
    val menuView = LocalView.current
    val focus = LocalFocusManager.current
    val mode = LocalInputModeManager.current
    val menuEdge = remember { ControllerMenuEdge() }
    val backEdge = remember { ControllerMenuEdge() }
    // Nested routes start with a reachable Back control. Home keeps its
    // separate first-action focus, so opening a menu selects Resume.
    LaunchedEffect(page, canGoBack, LocalWindowInfo.current.isWindowFocused) {
        if (canGoBack) {
            mode.requestInputMode(InputMode.Keyboard)
            menuView.requestFocusFromTouch()
            withFrameNanos { }
            backFocus.requestFocus()
        }
    }
    BackHandler(onBack = onBack)
    BoxWithConstraints(
        Modifier.fillMaxSize().testTag("game-menu").onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            val direction =
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                    KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                    KeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                    KeyEvent.KEYCODE_DPAD_RIGHT -> FocusDirection.Right
                    else -> null
                }
            if (direction != null && !canGoBack) {
                if (key.action == KeyEvent.ACTION_DOWN) focus.moveFocus(direction)
                return@onPreviewKeyEvent true
            }
            when (key.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> {
                    val raw = event.nativeKeyEvent
                    menuView.dispatchKeyEvent(
                        KeyEvent(
                            raw.downTime,
                            raw.eventTime,
                            raw.action,
                            KeyEvent.KEYCODE_DPAD_CENTER,
                            raw.repeatCount,
                        ),
                    )
                    true
                }
                KeyEvent.KEYCODE_BUTTON_B -> {
                    if (backEdge.handle(event.nativeKeyEvent)) onBack()
                    true
                }
                KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_MENU -> {
                    if (menuEdge.handle(event.nativeKeyEvent)) onResume()
                    true
                }
                else -> false
            }
        },
    ) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .focusProperties { canFocus = false }.clickable(onClick = onResume),
        )
        val panelWidth =
            if (fullScreen) {
                maxWidth
            } else {
                minOf(if (maxWidth < 480.dp) maxWidth else maxWidth * 0.8f, 400.dp)
            }
        Surface(
            modifier =
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(panelWidth)
                    .pointerInput(Unit) { detectTapGestures { } },
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.align(Alignment.CenterStart).focusRequester(backFocus),
                    ) {
                        Icon(
                            if (canGoBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close,
                            if (canGoBack) "Back" else "Resume",
                        )
                    }
                    Column(Modifier.padding(start = 56.dp, top = 12.dp, end = 16.dp, bottom = 12.dp)) {
                        Text(page, style = MaterialTheme.typography.titleLarge)
                        Text(
                            playerMenuTitle(title),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        Text(console, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
internal fun GameMenuLink(
    label: String,
    icon: Int? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    onClick: () -> Unit,
) {
    val symbol =
        leading ?: if (icon == null) {
            when (label.substringBefore(" ·")) {
                "Graphics" -> Icons.Default.Image
                "Appearance" -> Icons.Default.Palette
                "CARTLINK" -> Icons.Default.Extension
                "Help", "Help Centre" -> Icons.Default.HelpOutline
                "Report a Problem" -> Icons.Default.ReportProblem
                "Audio" -> Icons.Default.VolumeUp
                else -> null
            }
        } else {
            null
        }
    val artwork: (@Composable () -> Unit)? =
        when {
            symbol != null -> {
                { Icon(symbol, null, Modifier.size(22.dp)) }
            }
            icon != null -> {
                { Icon(painterResource(icon), null, Modifier.size(22.dp)) }
            }
            else -> null
        }
    CartdeckMenuRow(
        title = { Text(label) },
        modifier = modifier,
        enabled = enabled,
        leading = artwork,
        onClick = onClick,
    )
}

@Composable
internal fun SharedGameMenuHome(
    capabilities: GameMenuCapabilities,
    canResume: Boolean = true,
    extras: @Composable () -> Unit = {},
    onAction: (GameMenuAction) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val owner = LocalView.current
    val mode = LocalInputModeManager.current
    LaunchedEffect(canResume, LocalWindowInfo.current.isWindowFocused) {
        // Native hosts may still have a focused SurfaceView. Acquire the Compose
        // owner even after touch input and when the window regains focus.
        mode.requestInputMode(InputMode.Keyboard)
        owner.requestFocusFromTouch()
        firstFocus.requestFocus()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        GameMenuLink(
            GameMenuAction.RESUME.label,
            enabled = canResume,
            modifier = if (canResume) Modifier.focusRequester(firstFocus) else Modifier,
            leading = Icons.Default.PlayArrow,
        ) { onAction(GameMenuAction.RESUME) }
        if (capabilities.states) {
            GameMenuLink(GameMenuAction.STATES.label, leading = Icons.Default.Save) {
                onAction(GameMenuAction.STATES)
            }
        }
        extras()
        if (!canResume && capabilities.advanced) {
            GameMenuLink(
                "Recovery options",
                modifier = Modifier.focusRequester(firstFocus),
                leading = Icons.Default.MoreHoriz,
            ) {
                onAction(GameMenuAction.ADVANCED)
            }
        }
        val actions =
            capabilities.homeActions()
                .filterNot {
                    it == GameMenuAction.RESUME || it == GameMenuAction.STATES
                }
                .sortedBy {
                    when (it) {
                        GameMenuAction.ADVANCED -> 1
                        GameMenuAction.REPORT_PROBLEM -> 2
                        GameMenuAction.RETURN_TO_SHELF -> 3
                        else -> 0
                    }
                }
        for (action in actions) {
            if (action == GameMenuAction.RETURN_TO_SHELF) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            GameMenuLink(
                action.label,
                modifier =
                    if (!canResume && !capabilities.advanced && action == GameMenuAction.RETURN_TO_SHELF) {
                        Modifier.focusRequester(firstFocus)
                    } else {
                        Modifier
                    },
                leading =
                    when (action) {
                        GameMenuAction.STATES -> Icons.Default.Save
                        GameMenuAction.CONTROLS -> Icons.Default.Gamepad
                        GameMenuAction.DISPLAY -> Icons.Default.AspectRatio
                        GameMenuAction.SETTINGS -> Icons.Default.Tune
                        GameMenuAction.RETURN_TO_SHELF -> Icons.Default.Logout
                        GameMenuAction.AUDIO -> Icons.Default.VolumeUp
                        GameMenuAction.REPORT_PROBLEM -> Icons.Default.ReportProblem
                        GameMenuAction.ADVANCED -> Icons.Default.MoreHoriz
                        GameMenuAction.RESUME -> Icons.Default.PlayArrow
                    },
            ) { onAction(action) }
        }
    }
}

private val menuRomSuffix by lazy {
    val systems =
        com.swordfish.lemuroid.lib.library.GameSystem.all() +
            com.swordfish.lemuroid.lib.library.NativeGameSystems.configurations()
    val extensions = systems.flatMap { it.supportedExtensions }.toSet() + setOf("zip", "7z", "m3u", "xiso", "xbe")
    Regex("(?i)\\.(" + extensions.filter { it.isNotBlank() }.joinToString("|") { Regex.escape(it) } + ")$")
}

internal fun playerMenuTitle(value: String): String =
    com.swordfish.lemuroid.app.mobile.shared.compose.ui.shelfPresentationTitle(
        value.substringAfterLast('/').replace(menuRomSuffix, ""),
    ).take(120)
