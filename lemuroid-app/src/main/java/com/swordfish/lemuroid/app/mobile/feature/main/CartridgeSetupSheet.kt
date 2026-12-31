package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.UniversalControls
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverPlacement
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.EngineFallbackControls
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.app.shared.game.MotionArcCapabilityRegistry
import com.swordfish.lemuroid.app.shared.game.PS2LaunchJournal
import com.swordfish.lemuroid.app.shared.game.engine.EngineSelectionPreferences
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class SetupEntry(val page: String, val label: String, val hint: String, val icon: Int, val group: String)

@Composable
internal fun SetupShortcut(
    label: String,
    icon: Int,
    enabled: Boolean,
    modifier: Modifier,
    action: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    androidx.compose.material3.Surface(
        onClick = action,
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(icon),
                null,
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** UI only: all choices use the existing stores; opening/dismissing Setup writes nothing. */

@Composable
internal fun CartridgeSetupSheet(
    game: Game,
    onDismiss: () -> Unit,
    onChangeCover: () -> Unit,
    onResetCover: () -> Unit,
    emulator: @Composable () -> Unit,
    onOpenIntelligence: ((Game) -> Unit)? = null,
    management: (@Composable (String?, (String) -> Unit) -> Unit)? = null,
    onUseOnlineCover: (suspend (Game, Bitmap) -> Boolean)? = null,
) {
    var section by rememberSaveable(game.id) { mutableStateOf<String?>(null) }
    var coverDraft by remember(game.cartridgeId) { mutableStateOf(CoverPlacement()) }
    var artworkOpen by rememberSaveable(game.id) { mutableStateOf(false) }
    val system = GameSystem.findById(game.systemId)
    var last by rememberSaveable(game.id) { mutableStateOf<String?>(null) }
    var feedback by rememberSaveable(game.id) { mutableStateOf("") }
    val pages =
        buildList {
            add(
                SetupEntry(
                    "Controls",
                    "Controls",
                    "Touch controls and controller mapping",
                    R.drawable.cartdeck_action_controller,
                    "Play",
                ),
            )
            add(
                SetupEntry(
                    "Display",
                    "Display",
                    "Screen, scaling and orientation",
                    R.drawable.cartdeck_action_appearance,
                    "Play",
                ),
            )
            add(
                SetupEntry(
                    "Emulator",
                    "Emulator",
                    "Engine and compatibility",
                    R.drawable.cartdeck_action_filters,
                    "Play",
                ),
            )
            add(
                SetupEntry(
                    "Cartridge artwork",
                    "Cartridge appearance",
                    "Cover artwork and custom name",
                    R.drawable.cartdeck_action_cover,
                    "Cartridge",
                ),
            )
            if (onOpenIntelligence != null) {
                add(
                    SetupEntry(
                        "Game Intelligence",
                        "Game Intelligence",
                        "Identification and game details",
                        R.drawable.cartdeck_action_search,
                        "Cartridge",
                    ),
                )
            }
            if (management != null) {
                add(
                    SetupEntry(
                        "Cartridge management",
                        "Management",
                        "Saves, extra content, files and storage",
                        R.drawable.cartdeck_action_folder,
                        "Cartridge",
                    ),
                )
            }
            if (system.id == SystemID.PLAYSTATION_3 && com.swordfish.lemuroid.lib.library.NativeGameSystems.ps3Active) {
                add(
                    SetupEntry(
                        "Manage Saves / PS3 users",
                        "Manage Saves / PS3 users",
                        "Console storage",
                        R.drawable.cartdeck_action_folder,
                        "Cartridge",
                    ),
                )
            }
            add(
                SetupEntry(
                    "Advanced / Troubleshooting",
                    "Advanced",
                    "Fallback, diagnostics and reports",
                    R.drawable.cartdeck_action_help,
                    "Support and actions",
                ),
            )
            if (management != null) {
                add(
                    SetupEntry(
                        "More actions",
                        "Other actions",
                        "Restart and library actions",
                        R.drawable.cartdeck_action_more,
                        "Support and actions",
                    ),
                )
            }
        }

    fun back() {
        if (section != null) {
            last = section
            section = null
        } else {
            onDismiss()
        }
    }

    fun navigate(target: String) {
        if (target.startsWith("notice:")) {
            feedback = target.removePrefix("notice:")
            last = section
            section = null
        } else {
            feedback = ""
            section = target
        }
    }
    Dialog(
        onDismissRequest = ::back,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        val theme = MaterialTheme.colorScheme
        androidx.compose.material3.Surface(
            Modifier.fillMaxSize().testTag("cartridge_setup").onPreviewKeyEvent { event ->
                if (event.key in listOf(Key.Back, Key.Escape, Key.ButtonB)) {
                    if (event.type == KeyEventType.KeyUp) back()
                    true
                } else {
                    false
                }
            },
            color = theme.background,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)) {
                val minWidth = maxOf(600f, 540f * LocalDensity.current.fontScale)
                val wide = maxWidth.value >= minWidth && maxHeight >= 250.dp
                val selected = section
                val scroll = rememberScrollState()
                val returnFocus = remember { FocusRequester() }
                val childFocus = remember { FocusRequester() }
                val heading: @Composable () -> Unit = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = ::back, modifier = Modifier.heightIn(min = 48.dp)) {
                            androidx.compose.material3.Icon(
                                androidx.compose.ui.res.painterResource(R.drawable.cartdeck_action_back),
                                null,
                                Modifier.size(20.dp),
                            )
                            Text(
                                if (selected == null)"Close Setup" else "Back to Setup",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Text("Full Setup", style = MaterialTheme.typography.titleLarge)
                    }
                }
                val identity: @Composable () -> Unit = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        CartridgeFront(game, Modifier.width(if (wide)34.dp else 44.dp), showWordmark = false)
                        Column(Modifier.weight(1f)) {
                            Text(
                                game.displayName(),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                cartridgeSystemLabel(game.systemId),
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.onSurfaceVariant,
                            )
                        }
                    }
                }
                val shortcuts: @Composable () -> Unit = {
                    management?.invoke(null, ::navigate)
                    if (feedback.isNotBlank()) {
                        Text(
                            feedback,
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.primary,
                        )
                    }
                }
                val index: @Composable () -> Unit = {
                    pages.groupBy { it.group }.forEach { (group, items) ->
                        if (!wide) {
                            Text(
                                group,
                                Modifier.padding(top = 6.dp, bottom = 2.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = theme.primary,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items.forEach { entry ->
                                val active = entry.page == (selected ?: if (wide)"Controls" else null)
                                androidx.compose.material3.Surface(
                                    onClick = {
                                        if (entry.page == "Game Intelligence") {
                                            onOpenIntelligence?.invoke(
                                                game,
                                            )
                                        } else {
                                            navigate(entry.page)
                                        }
                                    },
                                    shape = MaterialTheme.shapes.small,
                                    color = if (active)theme.primaryContainer else theme.surfaceVariant,
                                    modifier =
                                        Modifier.fillMaxWidth().heightIn(
                                            min = 48.dp,
                                        ).testTag(
                                            "cartridge_setup_section_" + entry.page,
                                        ).then(
                                            if (last == entry.page) {
                                                Modifier.focusRequester(
                                                    returnFocus,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        androidx.compose.material3.Icon(
                                            androidx.compose.ui.res.painterResource(entry.icon),
                                            null,
                                            Modifier.size(20.dp),
                                            tint = if (active)theme.onPrimaryContainer else theme.primary,
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(entry.label, style = MaterialTheme.typography.titleSmall)
                                            if (!wide) {
                                                Text(
                                                    entry.hint,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                        Text("›", style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }
                        }
                    }
                }

                val detail: @Composable (String) -> Unit = { page ->
                    androidx.compose.runtime.key(page) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(
                                rememberScrollState(),
                            ).focusRequester(childFocus).focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                pages.firstOrNull { it.page == page }?.label ?: page,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            management?.invoke(page, ::navigate)
                            if (management != null && page == "Advanced / Troubleshooting") {
                                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                    "guide_12",
                                    "Resume and settings help",
                                )
                                com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                    "guide_17",
                                    "Missing games or access",
                                )
                            }
                            when (page) {
                                "Emulator" -> {
                                    emulator()
                                    if (system.nativeBackend == "hakux") XboxVersionChoice(game)
                                }
                                "Display" ->
                                    com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen(
                                        game,
                                        scrollable = false,
                                    )
                                "Controls" -> CartridgeControlChoices(game)
                                "Manage Saves / PS3 users" -> Ps3Management()
                                "Cartridge artwork" -> {
                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.CoverEditor(
                                        game,
                                    ) { coverDraft = it }
                                    com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp(
                                        "cover_artwork",
                                        "Artwork help",
                                    )
                                    if (onUseOnlineCover != null) {
                                        TextButton(
                                            onClick = { artworkOpen = true },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) { Text("Search for covers") }
                                    }
                                    TextButton(onClick = onChangeCover, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Upload / replace image")
                                    }
                                    TextButton(
                                        onClick = onResetCover,
                                        enabled = game.customCoverUri != null,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text(stringResource(R.string.cartdeck_reset_cover)) }
                                }
                                "Advanced / Troubleshooting" -> {
                                    EngineFallbackControls(system)
                                    CartridgeDiagnostics(game, system)
                                    com.swordfish.lemuroid.app.mobile.feature.product.DiscIdentityLookup(game)
                                }
                            }
                        }
                    }
                }
                val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
                LaunchedEffect(selected, wide) {
                    if (keyboard) {
                        if (selected != null) {
                            childFocus.requestFocus()
                        } else if (pages.any { it.page == last }) {
                            returnFocus.requestFocus()
                        }
                    }
                }
                if (wide) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                heading()
                                identity()
                            }
                            Column(Modifier.weight(1f)) { shortcuts() }
                        }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(
                                Modifier.fillMaxHeight().weight(0.38f).verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                index()
                            }
                            Column(Modifier.weight(0.62f)) { detail(selected ?: "Controls") }
                        }
                    }
                } else {
                    Column {
                        heading()
                        if (selected == null) {
                            Column(
                                Modifier.fillMaxWidth().verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                identity()
                                shortcuts()
                                index()
                            }
                        } else {
                            detail(selected)
                        }
                    }
                }
            }
        }
    }
    if (artworkOpen && onUseOnlineCover != null) {
        CoverArtworkPicker(
            placement = coverDraft,
            game = game,
            onUse = onUseOnlineCover,
            onDismiss = { artworkOpen = false },
            onLocal = {
                artworkOpen = false
                onChangeCover()
            },
        )
    }
}

@Composable
private fun CartridgeControlChoices(game: Game) {
    val context = LocalContext.current
    val preferences = EngineSelectionPreferences(context)
    val selected = runCatching { preferences.select(game, null).engine }.getOrNull()
    val nativeMotionHost =
        MotionArcCapabilityRegistry.nativeHost(
            selected?.host,
            context.getSharedPreferences("wiiu-runtime", android.content.Context.MODE_PRIVATE)
                .getBoolean("pro.${game.cartridgeId}", false),
        )
    UniversalControls(
        game,
        core = selected?.config,
        libretroMotionArc = selected?.host == NativeEngineRegistry.Host.LIBRETRO,
        nativeMotionArcHost = nativeMotionHost,
        physical = {
            GameMenuLink("Open controller mapper") {
                context.startActivity(
                    android.content.Intent(context, ControllerSettingsActivity::class.java)
                        .putExtra("cartdeck.game", game).putExtra("cartdeck.mapping_only", true),
                )
            }
        },
    )
}

@Composable
private fun XboxVersionChoice(game: Game) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val store = remember(context) { XboxEngineStore(File(context.filesDir, "native-engines/xbox")) }
    var previous by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(revision) { previous = withContext(Dispatchers.IO) { store.canRollback() } }
    if (previous) {
        TextButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                val changed = withContext(Dispatchers.IO) { runCatching { store.rollback() }.getOrDefault(false) }
                if (changed) {
                    EngineSelectionPreferences(context).setPreferred(GameSystem.findById(game.systemId), "hakux", game)
                    message = "Previous version selected. HDD and saves retained."
                }
                revision++
                busy = false
            }
        }) { Text("Use previous version") }
    }
    message?.let { Text(it) }
}

@Composable
private fun CartridgeDiagnostics(
    game: Game,
    system: GameSystem,
) {
    val context = LocalContext.current
    var report by remember(game.fileUri) {
        mutableStateOf("No saved diagnostic report. Use the in-game report action if needed.")
    }
    LaunchedEffect(game.fileUri) {
        report =
            withContext(Dispatchers.IO) {
                if (Riivolution.installed(game)) {
                    runCatching { File(Riivolution.directory(context.noBackupFilesDir, game), "status").readText() }
                        .getOrDefault("Riivolution installed. No launch recorded.")
                } else if (system.id == SystemID.PLAYSTATION_2) {
                    val savedReport = File(context.filesDir, "native/ps2/last-launch-report.txt")
                    val saved =
                        runCatching {
                            savedReport.takeIf { it.length() in 1..16384 }?.readText()
                        }.getOrNull()
                    val journal = PS2LaunchJournal(context).read()
                    saved ?: listOf(
                        "stage", "error", "selectedVersion", "selectedSHA256",
                        "glVendor", "glRenderer", "glVersion",
                    )
                        .mapNotNull { key -> journal.getProperty(key)?.let { "$key=$it" } }
                        .joinToString("\n").ifBlank { "No PS2 launch recorded yet." }
                } else if (system.id == SystemID.XBOX360) {
                    com.swordfish.lemuroid.app.shared.game.xbox360.Xbox360Reports.read(context.filesDir)
                } else if (system.id == SystemID.XBOX) {
                    runCatching {
                        File(context.filesDir, "native/xbox/last-launch-report.txt").inputStream().use {
                            val buffer = ByteArray(16384)
                            var count = 0
                            while (count < buffer.size) {
                                val read = it.read(buffer, count, buffer.size - count)
                                if (read <= 0) break
                                count += read
                            }
                            String(buffer, 0, count, Charsets.UTF_8)
                        }
                    }.getOrDefault("No saved Xbox report. Use Copy engine/GPU report from the in-game menu.")
                } else {
                    "Last failure: " + (EngineSelectionPreferences(context).failureStage(game) ?: "none recorded")
                }
            }
    }
    NativeEngineRegistry.engines(system).forEach { engine ->
        Text(engine.name + ": " + (NativeEngineRegistry.version(context, engine) ?: "Existing bundled engine"))
    }
    Text(report, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("CARTDECK launch details", report))
    }) { Text("Copy launch details") }
}
