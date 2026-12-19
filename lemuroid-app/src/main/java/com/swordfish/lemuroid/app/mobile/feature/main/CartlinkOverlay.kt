package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.feature.shelf.readableColor
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.json.JSONArray

internal class CompanionState {
    private var cards by mutableStateOf<List<CartlinkReference>>(emptyList())
    private var index by mutableStateOf(0)
    private var workspace: SharedPreferences? = null
    private var workspaceKey: String? = null
    private var followCard by mutableStateOf<CartlinkReference?>(null)
    private var followEnabled = false
    private var followDismissed = false
    private var followSelected by mutableStateOf(false)

    val followSampling: Boolean get() = followEnabled && !followDismissed
    val displayReference: CartlinkReference?
        get() = if (followSelected || cards.isEmpty()) followCard ?: reference else reference
    val pinCount: Int get() = cards.size + if (followCard != null) 1 else 0
    val pinPosition: Int
        get() =
            if (displayReference == null) {
                0
            } else if (displayReference === followCard) {
                cards.size + 1
            } else {
                index + 1
            }

    fun configureFollow(enabled: Boolean) {
        if (followEnabled != enabled) {
            followEnabled = enabled
            followDismissed = false
            followSelected = false
        }
        if (!enabled) clearFollow()
    }

    fun updateFollow(card: CartlinkReference) {
        if (followSampling && followCard != card) followCard = card
    }

    fun clearFollow() {
        followCard = null
    }

    var reference: CartlinkReference?
        get() = cards.getOrNull(index)
        set(value) {
            if (value != null) fullyHidden = false
            followSelected = false
            if (value == null) {
                cards = emptyList()
                index = 0
            } else {
                if (cards.any { it.companionId != value.companionId }) {
                    cards = cards.filter { it.companionId == value.companionId }
                    index = 0
                }
                val cardId = value.interactiveCard?.let { CartlinkCardContract.parse(it)?.id }
                val existing =
                    cards.indexOfFirst {
                        val sameIdentity =
                            if (cardId != null) {
                                it.interactiveCard?.let { raw -> CartlinkCardContract.parse(raw)?.id } == cardId
                            } else {
                                it.interactiveCard == null && it.title == value.title && it.subtitle == value.subtitle
                            }
                        it.companionId == value.companionId && sameIdentity
                    }
                if (existing >= 0) {
                    cards = cards.mapIndexed { i, card -> if (i == existing) value else card }
                    index = existing
                } else {
                    cards = (cards + value).takeLast(8)
                    index = cards.lastIndex
                }
            }
            persist()
        }

    fun otherPins() = cards.filterNot { it == displayReference }

    fun nextPin() {
        if (cards.isEmpty()) return
        if (followSelected) {
            followSelected = false
            index = 0
        } else if (index == cards.lastIndex && followCard != null) {
            followSelected = true
        } else {
            index = (index + 1) % cards.size
        }
        persist()
    }

    fun removeCurrentPin() {
        if (followCard != null && (followSelected || cards.isEmpty())) {
            followDismissed = true
            followSelected = false
            clearFollow()
            return
        }
        if (cards.isEmpty()) return
        cards = cards.filterIndexed { i, _ -> i != index }
        index = index.coerceAtMost(cards.lastIndex).coerceAtLeast(0)
        persist()
    }

    fun bindWorkspace(
        context: Context,
        game: Game,
        key: String,
    ) {
        if (workspaceKey == key) return
        val initial = if (workspaceKey == null) reference else null
        if (workspaceKey != null) {
            fullyHidden = false
            hidden = false
            quick = false
            locked = false
            clearFollow()
        }
        workspaceKey = key
        workspace = context.getSharedPreferences("cartlink-workspace-$key", 0)
        val assigned = CartlinkPreferencesStore.activeCompanion(context, game)?.id
        if (assigned != null) quick = CartlinkPreferencesStore.load(context, game).effectiveShortcutVisible
        cards =
            if (assigned == null) {
                emptyList()
            } else {
                runCatching {
                    val raw = workspace?.getString("cards", "[]") ?: "[]"
                    require(raw.length <= 70_000)
                    val array = JSONArray(raw)
                    (0 until minOf(array.length(), 8)).mapNotNull {
                        CartlinkReference.fromJson(array.optString(it))
                    }.filter { it.companionId == assigned }
                }.getOrDefault(emptyList())
            }
        index = (workspace?.getInt("index", 0) ?: 0).coerceAtMost(cards.lastIndex).coerceAtLeast(0)
        // A saved Activity bundle may predate an explicit selection committed by the menu.
        if (cards.isEmpty() && initial != null && initial.companionId == assigned) reference = initial
    }

    fun commitPin(card: CartlinkReference): Boolean {
        reference = card
        val store = workspace ?: return false
        return store.edit().putLong("lastPin", System.nanoTime()).commit() &&
            JSONArray(store.getString("cards", "[]")).optString(index) == card.toJson()
    }

    private fun persist() {
        val store = workspace ?: return
        val array = JSONArray()
        cards.forEach { array.put(it.toJson()) }
        store.edit().putString("cards", array.toString()).putInt("index", index).apply()
    }

    var fullyHidden by mutableStateOf(false)
    var hidden by mutableStateOf(false)
    var locked by mutableStateOf(false)

    // Explicit opt-in: shortcut starts hidden until the player activates a companion on the cartridge.
    var quick by mutableStateOf(false)
    var consult = false
}

/**
 * Shared native gameplay companion host supporting:
 * - Opt-in CARTLINK brand-mark gameplay shortcut positioned safely in housing/edge areas
 * - Information-first compact floating reference card with collapsible management controls
 * - Hardware-integrated docked secondary display styled with the active CARTDECK chassis,
 *   bezel, surface pattern and finish, cleanly restoring gameplay layout on undock
 * - Zero continuously running interactive WebView during active gameplay
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ReferenceOverlay(
    game: Game,
    state: CompanionState,
    enabled: Boolean,
    trainerInput: CartlinkRuntimeInput? = null,
    play: @Composable () -> Unit,
    open: () -> Unit,
) {
    val context = LocalContext.current
    if (!enabled) {
        play()
        return
    }
    val workspaceKey = settings(context, game).name
    LaunchedEffect(workspaceKey, state) { state.bindWorkspace(context, game, workspaceKey) }
    // The game menu can run in a second Activity. Both hosts share this cartridge/profile key.
    DisposableEffect(workspaceKey, state) {
        val preferences = context.getSharedPreferences("cartlink", 0)
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { source, changed ->
                when (changed) {
                    workspaceKey -> state.quick = source.getBoolean(workspaceKey, false)
                    "restore-$workspaceKey" -> {
                        state.fullyHidden = false
                        state.hidden = false
                    }
                }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val trainerEdition =
        CartlinkContextProtocol.fightingEdition(game.title, game.displayName())
            ?: CartlinkContextProtocol.fightingEdition(game.fileName)
    val trainer = trainerInput?.let { CartlinkTrainerHost(it, trainerEdition) }
    val orientation = LocalConfiguration.current.orientation
    val store =
        remember(workspaceKey, orientation) {
            context.getSharedPreferences("reference-" + workspaceKey + "-" + orientation, 0)
        }
    val card =
        state.displayReference?.takeIf {
            CartlinkRegistry.byId(it.companionId) != null ||
                CartlinkPackStore.isInstalled(context, it.companionId) ||
                CartlinkWebStore.isInstalled(context, it.companionId)
        }
    val xbox = game.systemId == SystemID.XBOX.dbname || game.systemId == SystemID.XBOX360.dbname
    var size by remember(store) { mutableStateOf(store.getInt("size", 1).coerceIn(0, 2)) }
    var turned by remember(store) { mutableStateOf(store.getBoolean("turned", false)) }
    var compact by remember(store) { mutableStateOf(store.getBoolean("compact", false)) }
    var cycle by remember(store) { mutableStateOf(store.getBoolean("cycle", false)) }

    fun resize() {
        size = (size + 1) % 3
        store.edit().putInt("size", size).apply()
    }
    var miniEditing by remember(store) { mutableStateOf(false) }
    val info =
        CartlinkInfoOptions(
            editing = miniEditing,
            edit = { miniEditing = !miniEditing },
            hideAll = {
                miniEditing = false
                state.fullyHidden = true
            },
            turned,
            turn = {
                turned = !turned
                store.edit().putBoolean("turned", turned).apply()
            },
            compact,
            size,
            cycle,
            state.otherPins(),
            toggleCompact = {
                compact = !compact
                miniEditing = compact
                store.edit().putBoolean("compact", compact).apply()
            },
            toggleCycle = {
                cycle = !cycle
                store.edit().putBoolean("cycle", cycle).apply()
            },
            resize = ::resize,
        )
    val interactions =
        remember(workspaceKey) {
            context.getSharedPreferences("cartlink-interactive-$workspaceKey", 0)
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth >= 600.dp && maxHeight >= 360.dp
        val top = !side && maxHeight >= 560.dp && maxWidth >= 320.dp
        // Keep the accepted top dock and side-dock geometry as the default tier.
        // Compact mode returns space to the existing gameplay layout without stretching it.
        val normalWidth = if (maxWidth >= 880.dp) 292.dp else 248.dp
        val normalHeight = if (maxHeight >= 820.dp) 220.dp else 184.dp
        val preferredWidth =
            when {
                compact && turned -> (172 + 22 * size).dp
                compact -> (240 + 24 * size).dp
                else -> normalWidth + 40.dp * (size - 1)
            }
        val dockWidth = preferredWidth.coerceAtMost(maxWidth * 0.45f)
        // Account for the physical cutout before turning the contents. Mini needs
        // 66 dp for text, 48 for actions, 6 for spacing and 40 for the frame.
        val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        val preferredHeight =
            when {
                turned -> (240 + 24 * size).dp + safeTop
                compact -> (162 + 22 * size).dp + safeTop
                else -> normalHeight + 40.dp * (size - 1)
            }
        val dockHeight = preferredHeight.coerceAtMost(maxHeight * 0.34f)
        // A reference starts floating; docking is an explicit saved player choice.
        var dock by remember(store) { mutableStateOf(store.getBoolean("dock", false)) }
        val docked = dock && card != null && !state.hidden && !state.fullyHidden && (side || top)
        val inset =
            when {
                docked && side -> PaddingValues(end = dockWidth)
                docked -> PaddingValues(top = dockHeight)
                else -> PaddingValues(0.dp)
            }
        Box(Modifier.fillMaxSize().padding(inset)) { play() }
        if (state.fullyHidden || (card == null && !state.quick)) return@BoxWithConstraints

        val startX = if (xbox && maxWidth > maxHeight) 0.5f else 0.98f
        var x by remember(store) { mutableStateOf(store.getFloat("x", startX)) }
        var y by remember(store) { mutableStateOf(store.getFloat("y", 0.02f)) }
        var opacity by remember(store) { mutableStateOf(store.getFloat("opacity", 0.92f).coerceIn(0.45f, 1f)) }

        if (docked) {
            val dockModifier =
                if (side) {
                    Modifier.align(Alignment.TopEnd).width(dockWidth).height(maxHeight)
                } else {
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(dockHeight)
                }
            CompositionLocalProvider(
                LocalCartlinkInfo provides info,
                LocalCartlinkCardPreferences provides interactions,
                LocalCartlinkTrainerHost provides trainer,
            ) {
                CartlinkDockedHousing(
                    card = card,
                    dockedTop = top,
                    locked = state.locked,
                    sizeTier = size,
                    modifier = dockModifier.confirmCardDraw(workspaceKey, card),
                    onUndock = {
                        dock = false
                        store.edit().putBoolean("dock", false).apply()
                    },
                    onToggleLock = { state.locked = !state.locked },
                    onHide = { state.hidden = true },
                    onUnpin = { state.removeCurrentPin() },
                    onReopen = open,
                    pinPosition = state.pinPosition,
                    pinCount = state.pinCount,
                    onNextPin = state::nextPin,
                    onCycleDockSize = ::resize,
                )
            }
            return@BoxWithConstraints
        }

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp)) {
            var bounds by remember { mutableStateOf(IntSize.Zero) }
            val dx = (constraints.maxWidth - bounds.width).coerceAtLeast(0)
            val dy = (constraints.maxHeight - bounds.height).coerceAtLeast(0)
            val movable =
                Modifier
                    .offset { IntOffset((dx * x).toInt(), (dy * y).toInt()) }
                    .onSizeChanged { bounds = it }
            val drag =
                if (state.locked) {
                    Modifier
                } else {
                    Modifier.pointerInput(dx, dy) {
                        detectDragGestures(
                            onDragEnd = { store.edit().putFloat("x", x).putFloat("y", y).apply() },
                        ) { change, delta ->
                            change.consume()
                            x = (x + delta.x / dx.coerceAtLeast(1)).coerceIn(0f, 1f)
                            y = (y + delta.y / dy.coerceAtLeast(1)).coerceIn(0f, 1f)
                        }
                    }
                }

            if (card == null || state.hidden) {
                val label = if (card == null) "Open CARTLINK companion" else "Restore pinned CARTLINK reference"
                Surface(
                    modifier =
                        movable
                            .then(drag)
                            .combinedClickable(
                                onLongClickLabel = "Hide CARTLINK until reopened from the game menu",
                                onLongClick = { state.fullyHidden = true },
                                onClick = { if (card == null) open() else state.hidden = false },
                            )
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = label },
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.cartdeck_brand_cartlink),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        if (card != null) {
                            Text(
                                "Show",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else {
                CompositionLocalProvider(
                    LocalCartlinkInfo provides info,
                    LocalCartlinkCardPreferences provides interactions,
                    LocalCartlinkTrainerHost provides trainer,
                ) {
                    CartlinkNativeReferenceCard(
                        card = card,
                        docked = false,
                        dockedTop = false,
                        canDock = side || top,
                        sizeTier = size,
                        opacity = opacity,
                        locked = state.locked,
                        maxWidth = if (turned) maxHeight else maxWidth,
                        modifier =
                            movable.then(drag).confirmCardDraw(workspaceKey, card)
                                .turnInformation(turned)
                                .heightIn(max = if (turned) maxWidth * 0.75f else maxHeight * 0.8f),
                        onToggleDock = {
                            dock = true
                            store.edit().putBoolean("dock", true).apply()
                        },
                        onCycleSize = ::resize,
                        onOpacityChange = { opacity = it.coerceIn(0.45f, 1f) },
                        onOpacityCommit = { store.edit().putFloat("opacity", opacity).apply() },
                        onToggleLock = { state.locked = !state.locked },
                        onHide = { state.hidden = true },
                        onUnpin = { state.removeCurrentPin() },
                        onReopen = open,
                        pinPosition = state.pinPosition,
                        pinCount = state.pinCount,
                        onNextPin = state::nextPin,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.DockAction(
    label: String,
    action: () -> Unit,
) {
    TextButton(modifier = Modifier.weight(1f), onClick = action, contentPadding = PaddingValues(0.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/**
 * Hardware-integrated docked companion display using the active CARTDECK chassis,
 * surface pattern/finish, bezel and accent palette so docking feels native to the handheld.
 */
@Composable
internal fun CartlinkDockedHousing(
    card: CartlinkReference,
    dockedTop: Boolean,
    locked: Boolean,
    sizeTier: Int,
    modifier: Modifier = Modifier,
    onUndock: () -> Unit,
    onToggleLock: () -> Unit,
    onHide: () -> Unit,
    onUnpin: () -> Unit,
    onReopen: () -> Unit,
    pinPosition: Int = 1,
    pinCount: Int = 1,
    onNextPin: () -> Unit = {},
    onCycleDockSize: () -> Unit = {},
) {
    val context = LocalContext.current
    val appearance = LocalShelfAppearance.current
    val resolved =
        remember(context, appearance) {
            resolveCartdeckAppearance(
                appearance,
                context.resolveCartdeckEdition(cartdeckEditionPreset(appearance.edition)),
            )
        }
    val chassis = resolved.tokens.chassis
    val bezel = resolved.tokens.bezel
    val accent = resolved.tokens.accent
    val onChassis = readableColor(resolved.tokens.onChassis, listOf(chassis), 4.5f)
    val accentOnBezel = readableColor(accent, listOf(bezel), 3.0f)
    val displaySurface = MaterialTheme.colorScheme.surface
    val displayInk = MaterialTheme.colorScheme.onSurface
    var controlsExpanded by remember(locked) { mutableStateOf(false) }
    val info = LocalCartlinkInfo.current
    val safeArea = WindowInsets.safeDrawing
    val insets = if (dockedTop) safeArea.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else safeArea

    Box(
        modifier =
            modifier
                .background(chassis)
                .windowInsetsPadding(insets)
                .turnInformation(info?.turned == true),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCartdeckSurfaceDesign(
                patternId = resolved.patternId,
                stampId = resolved.stampId,
                frame = Rect(0f, 0f, size.width, size.height),
                exclusions =
                    listOf(
                        Rect(size.width * 0.05f, size.height * 0.06f, size.width * 0.95f, size.height * 0.94f),
                    ),
                lineColour = accent,
                stampColour = onChassis,
                cellSize = maxOf(14.dp.toPx(), minOf(size.width, size.height) / 5f),
                clearance = 2.dp.toPx(),
                finishId = resolved.finishId,
            )
            // Subtle machined divider seam between docked display and game viewport
            val seamColor = bezel.copy(alpha = 0.85f)
            if (dockedTop) {
                drawLine(
                    seamColor,
                    Offset(0f, size.height - 1.5.dp.toPx()),
                    Offset(size.width, size.height - 1.5.dp.toPx()),
                    3.dp.toPx(),
                )
            } else {
                drawLine(seamColor, Offset(1.5.dp.toPx(), 0f), Offset(1.5.dp.toPx(), size.height), 3.dp.toPx())
            }
        }
        // Recessed hardware bezel framing the dedicated secondary reference screen
        Surface(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
            shape = RoundedCornerShape(14.dp),
            color = bezel,
            border = BorderStroke(1.5.dp, accentOnBezel.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (info?.compact != true) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CartlinkCollapseIcon(onHide, info?.hideAll, accentOnBezel)
                        Text(
                            text = card.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = readableColor(Color.White, listOf(bezel), 4.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (pinCount > 1 && !locked) {
                            TextButton(
                                onClick = onNextPin,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                Text(
                                    "$pinPosition/$pinCount ›",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                        TextButton(
                            onClick = onReopen,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp),
                        ) {
                            Text(
                                "Open",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentOnBezel,
                                maxLines = 1,
                            )
                        }
                        if (locked) {
                            TextButton(
                                onClick = onToggleLock,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp),
                            ) {
                                Text(
                                    "Unlock",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentOnBezel,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            TextButton(
                                onClick = { controlsExpanded = !controlsExpanded },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp),
                            ) {
                                Text(
                                    if (controlsExpanded) "Done" else "Tools",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentOnBezel,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                // Secondary display viewport
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = displaySurface,
                    contentColor = displayInk,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!locked && controlsExpanded && info?.compact != true) {
                            HorizontalDivider()
                            Row(Modifier.fillMaxWidth()) {
                                DockAction("Float", onUndock)
                                DockAction("Lock", onToggleLock)
                                DockAction("Hide", onHide)
                                if (info != null) DockAction("Hide all", info.hideAll)
                            }
                            Row(Modifier.fillMaxWidth()) {
                                if (info != null) {
                                    DockAction("Mini") {
                                        controlsExpanded = false
                                        info.toggleCompact()
                                    }
                                    DockAction(if (info.turned) "0°" else "Turn", info.turn)
                                }
                                DockAction("Size", onCycleDockSize)
                                DockAction("Unpin", onUnpin)
                            }
                        }
                        CartlinkReferenceBody(
                            card = card,
                            sizeTier = sizeTier,
                            compact = dockedTop,
                            contentAlpha = 1f,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CartlinkNativeReferenceCard(
    card: CartlinkReference,
    docked: Boolean,
    dockedTop: Boolean,
    canDock: Boolean,
    sizeTier: Int,
    opacity: Float,
    locked: Boolean,
    maxWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onToggleDock: () -> Unit,
    onCycleSize: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onOpacityCommit: () -> Unit,
    onToggleLock: () -> Unit,
    onHide: () -> Unit,
    onUnpin: () -> Unit,
    onReopen: () -> Unit,
    pinPosition: Int = 1,
    pinCount: Int = 1,
    onNextPin: () -> Unit = {},
) {
    var controlsExpanded by remember(locked) { mutableStateOf(false) }
    val info = LocalCartlinkInfo.current
    val preferred = if (info?.compact == true) (224 + 32 * sizeTier).dp else (228 + sizeTier * 48).dp
    val cardWidth = if (dockedTop) maxWidth else preferred.coerceAtMost(maxWidth)
    val surfaceAlpha = opacity.coerceIn(0.45f, 1f)
    val contentAlpha = (surfaceAlpha + 0.35f).coerceIn(0.84f, 1f)

    Surface(
        modifier = modifier.width(cardWidth),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = surfaceAlpha),
        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = contentAlpha)),
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (info?.compact != true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CartlinkCollapseIcon(
                        onHide,
                        info?.hideAll,
                        MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = card.title,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        card.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (locked) {
                        TextButton(
                            onClick = onToggleLock,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 32.dp),
                        ) { Text("Unlock", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    } else {
                        if (pinCount > 1) {
                            TextButton(
                                onClick = onNextPin,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                Text(
                                    "$pinPosition/$pinCount ›",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                        TextButton(
                            onClick = onReopen,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 32.dp),
                        ) { Text("Open", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                        TextButton(
                            onClick = { controlsExpanded = !controlsExpanded },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 32.dp),
                        ) {
                            Text(
                                if (controlsExpanded) "Done" else "Tools",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Management controls stay hidden while locked or collapsed.
            if (!locked && controlsExpanded && info?.compact != true) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (canDock) {
                        TextButton(
                            onClick = onToggleDock,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) { Text(if (docked) "Float" else "Dock", maxLines = 1) }
                    }
                    TextButton(
                        onClick = onCycleSize,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Size", maxLines = 1) }
                    TextButton(
                        onClick = onToggleLock,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Lock", maxLines = 1) }
                    TextButton(
                        onClick = onHide,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Hide", maxLines = 1) }
                    TextButton(
                        onClick = onUnpin,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) { Text("Unpin", maxLines = 1) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (info != null) {
                        TextButton(onClick = {
                            controlsExpanded = false
                            info.toggleCompact()
                        }) { Text("Mini") }
                        TextButton(onClick = info.hideAll) { Text("Hide all") }
                        TextButton(onClick = info.turn) { Text(if (info.turned) "0°" else "Turn") }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Opacity",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = opacity,
                        onValueChange = onOpacityChange,
                        onValueChangeFinished = onOpacityCommit,
                        valueRange = 0.45f..1f,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            CartlinkReferenceBody(
                card = card,
                sizeTier = sizeTier,
                compact = dockedTop && !locked,
                contentAlpha = contentAlpha,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CartlinkCollapseIcon(
    collapse: () -> Unit,
    hideAll: (() -> Unit)?,
    tint: Color,
) {
    Box(
        modifier =
            Modifier.size(48.dp).combinedClickable(
                onClick = collapse,
                onLongClick = hideAll,
                onLongClickLabel = "Hide CARTLINK completely",
            ).semantics { contentDescription = "Collapse to floating CARTLINK icon" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.cartdeck_brand_cartlink),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun CartlinkReferenceBody(
    card: CartlinkReference,
    sizeTier: Int,
    compact: Boolean,
    contentAlpha: Float,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)

    val mini = LocalCartlinkInfo.current?.compact == true
    val interactive = remember(card.interactiveCard) { card.interactiveCard?.let { CartlinkCardContract.parse(it) } }
    var training by remember(card.interactiveCard) { mutableStateOf(false) }
    if (card.companionId == CartlinkRegistry.FIGHTDEX_ID &&
        (interactive is CartlinkCard.Combo || interactive is CartlinkCard.Playlist) && !training && !mini
    ) {
        val combos =
            when (interactive) {
                is CartlinkCard.Combo -> listOf(interactive)
                is CartlinkCard.Playlist -> interactive.entries.map { it.combo }.distinctBy { it.id }
                else -> emptyList()
            }
        combos.forEach { combo ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                combo.steps.forEach { step ->
                    Text(step.note.removeSuffix(" (${step.input})"), style = MaterialTheme.typography.labelSmall)
                    val command =
                        if ((interactive as? CartlinkCard.Playlist)?.edition == "sc2" ||
                            combo.trainer?.edition == "sc2"
                        ) {
                            soulcaliburCommand(step.input)
                        } else {
                            step.input
                        }
                    Text(command, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
        TextButton(onClick = { training = true }) { Text("Training tools") }
        return
    }
    if (training) {
        TextButton(onClick = { training = false }) { Text("Move reference") }
    }
    if (mini && interactive !is CartlinkCard.Combo && interactive !is CartlinkCard.Playlist) {
        CartlinkInfoPanel(card)
        return
    }
    CartlinkInteractiveBody(card)
    if (mini || interactive is CartlinkCard.Playlist) return

    if (!card.imageUrl.isNullOrBlank() || card.tags.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!card.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = card.imageUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .size(if (compact) 38.dp else 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (card.tags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        card.tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = contentAlpha),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = contentAlpha),
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                if (card.body.isNotBlank()) {
                    Text(
                        text = card.body,
                        color = onSurface,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (compact) 2 else 3 + sizeTier,
                    )
                }
            }
        }
    } else if (card.body.isNotBlank()) {
        Text(
            text = card.body,
            color = onSurface,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            maxLines = if (compact) 2 else 3 + sizeTier * 2,
        )
    }

    if (card.attributes.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            card.attributes.forEach { (k, v) ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = k,
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        text = v,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (card.tableRows.isNotEmpty()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                    .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (card.tableHeaders.isNotEmpty()) {
                Row(Modifier.fillMaxWidth()) {
                    card.tableHeaders.forEach { header ->
                        Text(
                            text = header,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            card.tableRows.take(3 + sizeTier).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { cell ->
                        Text(
                            text = cell,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    if (card.items.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            card.items.take(4 + sizeTier * 2).forEach { item ->
                Text(
                    text = "• $item",
                    style = MaterialTheme.typography.bodySmall,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (card.sequences.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            card.sequences.take(3 + sizeTier).forEach { (move, seq) ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = move,
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = seq,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
