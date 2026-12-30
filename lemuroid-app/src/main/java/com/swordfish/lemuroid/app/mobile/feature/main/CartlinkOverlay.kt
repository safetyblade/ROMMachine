package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.drawCartdeckSurfaceDesign
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.json.JSONArray
import kotlin.math.roundToInt

internal class CompanionState {
    var layoutRevision by mutableStateOf(0)
    var appliedPlacement by mutableStateOf<String?>(null)

    private var cards by mutableStateOf<List<CartlinkReference>>(emptyList())
    private var index by mutableStateOf(0)
    private var workspace: SharedPreferences? = null
    private var workspaceKey: String? = null
    private var seenPin: Long? = null
    private var followCard by mutableStateOf<CartlinkReference?>(null)
    private var followEnabled = false
    private var followDismissed = false
    private var followSelected by mutableStateOf(false)

    val followSampling: Boolean get() = followEnabled && !followDismissed
    val displayReference: CartlinkReference?
        get() = if (followSelected || cards.isEmpty()) followCard ?: reference else reference
    private val singleWorkspace: Boolean
        get() = workspace != null && displayReference?.companionId == CartlinkRegistry.POKEDECK_ID
    val pinCount: Int get() = if (singleWorkspace) 1 else cards.size + if (followCard != null) 1 else 0
    val pinPosition: Int
        get() =
            if (displayReference == null) {
                0
            } else if (singleWorkspace) {
                1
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
            if (value != null) {
                fullyHidden = false
                hidden = false
            }
            followSelected = false
            if (value?.companionId == CartlinkRegistry.POKEDECK_ID && workspace != null) {
                cards = listOf(value)
                index = 0
                persist()
                return
            }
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

    fun reload(
        context: Context,
        game: Game,
    ) {
        workspaceKey = null
        cards = emptyList()
        index = 0
        quick = false
        bindWorkspace(context, game, settings(context, game).name)
    }

    val liveAvailable get() = followCard != null
    val showingLive get() = liveAvailable && displayReference === followCard

    fun returnLive() {
        reference = null
        followDismissed = false
        followSelected = true
    }

    fun bindWorkspace(
        context: Context,
        game: Game,
        key: String,
    ) {
        if (workspaceKey == key) {
            if (seenPin != workspace?.getLong("lastPin", 0L)) reload(context, game)
            return
        }
        if (workspaceKey != null) seenPin = null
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
                    // Eight individually bounded JSON cards can more than double when quoted in the array.
                    require(raw.length <= 8 * (4 * CartlinkRegistry.MAX_V2_PAYLOAD_BYTES + 4) + 2)
                    val array = JSONArray(raw)
                    (0 until minOf(array.length(), 8)).mapNotNull {
                        CartlinkReference.fromJson(array.optString(it))
                    }.filter { it.companionId == assigned }.let { saved ->
                        val pack = CartlinkPackStore.find(context, assigned)
                        saved.mapNotNull { ref ->
                            if (ref.packRecordId == null) {
                                ref
                            } else {
                                pack?.records?.find {
                                    it.id == ref.packRecordId && ref.toolOrigin == pack.provider
                                }?.let { pack.reference(it) }
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }
        index = (workspace?.getInt("index", 0) ?: 0).coerceAtMost(cards.lastIndex).coerceAtLeast(0)
        val marker = workspace?.getLong("lastPin", 0L)
        if (assigned == CartlinkRegistry.FIGHTDEX_ID && reference != null && seenPin != null && marker != seenPin) {
            fullyHidden = false
            hidden = false
            locked = false
            followSelected = false
            clearFollow()
        }
        seenPin = marker
        if (assigned == CartlinkRegistry.POKEDECK_ID) {
            val saved = PokemonSaved(context, key)
            if (!saved.migrated) {
                saved.migrate(cards)
            }
            if (cards.size > 1) {
                cards = listOfNotNull(reference)
                index = 0
                persist()
            }
        }
        // A saved Activity bundle may predate an explicit selection committed by the menu.
        if (cards.isEmpty() && initial != null && initial.companionId == assigned) reference = initial
    }

    fun commitPin(
        card: CartlinkReference,
        replace: Boolean = false,
    ): Boolean {
        val store = workspace ?: return false
        if (CartlinkReference.fromJson(card.toJson()) == null) return false
        if (replace && reference != null && reference?.companionId == card.companionId) {
            cards = cards.filterIndexed { i, _ -> i != index }
            index = index.coerceAtMost(cards.lastIndex).coerceAtLeast(0)
        }
        reference = card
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
    mappedButtons: (() -> Map<String, String>)? = null,
    combinedScreens: Boolean? = null,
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
        MountedCompanion.attach(workspaceKey, state)
        val preferences = context.getSharedPreferences("cartlink", 0)
        // The menu can commit a card from a different Activity while the
        // gameplay composition remains alive with an already-bound workspace.
        val pins = context.getSharedPreferences("cartlink-workspace-$workspaceKey", 0)
        val delivery =
            SharedPreferences.OnSharedPreferenceChangeListener { _, field ->
                if (field == "lastPin" && settings(context, game).name == workspaceKey && eligible(context, game) &&
                    CartlinkPreferencesStore.activeCompanion(context, game)?.id == CartlinkRegistry.FIGHTDEX_ID
                ) {
                    state.reload(context, game)
                    if (state.reference != null) {
                        state.clearFollow()
                        state.fullyHidden = false
                        state.hidden = false
                        state.locked = false
                    }
                }
            }
        pins.registerOnSharedPreferenceChangeListener(delivery)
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
        onDispose {
            MountedCompanion.detach(state)
            pins.unregisterOnSharedPreferenceChangeListener(delivery)
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val trainerEdition =
        CartlinkContextProtocol.fightingEdition(game.title, game.displayName())
            ?: CartlinkContextProtocol.fightingEdition(game.fileName)
    val trainer = trainerInput?.let { CartlinkTrainerHost(it, trainerEdition) }
    val orientation = LocalConfiguration.current.orientation
    val card =
        state.displayReference?.takeIf {
            CartlinkRegistry.byId(it.companionId) != null ||
                CartlinkPackStore.isInstalled(context, it.companionId) ||
                CartlinkWebStore.isInstalled(context, it.companionId)
        }
    val companion =
        card?.companionId ?: remember(workspaceKey, state.quick) {
            CartlinkPreferencesStore.activeCompanion(context, game)?.id
        }.orEmpty()
    val store =
        remember(workspaceKey, orientation, companion) {
            val legacy = "reference-$workspaceKey-$orientation"
            context.getSharedPreferences("$legacy-$companion", 0).also { scoped ->
                if (!scoped.contains("migrated")) {
                    val editor = scoped.edit()
                    context.getSharedPreferences(legacy, 0).all.forEach { (name, value) ->
                        when (value) {
                            is Boolean -> editor.putBoolean(name, value)
                            is Float -> editor.putFloat(name, value)
                            is Int -> editor.putInt(name, value)
                        }
                    }
                    editor.putBoolean("migrated", true).apply()
                }
            }
        }
    LaunchedEffect(store) { state.locked = store.getBoolean("locked", false) }
    val locked = state.locked
    val xbox = game.systemId == SystemID.XBOX.dbname || game.systemId == SystemID.XBOX360.dbname
    var size by remember(store) { mutableStateOf(store.getInt("size", 1).coerceIn(0, 2)) }
    var turned by remember(store) { mutableStateOf(store.getBoolean("turned", false)) }
    val hint =
        remember(card) {
            val panel = card?.interactiveCard?.let { CartlinkCardContract.parse(it) } as? CartlinkCard.Panel
            panel?.tools?.firstOrNull()?.optString("presentation")
        }
    val modes =
        remember(workspaceKey, companion) {
            context.getSharedPreferences("reference-$workspaceKey-$companion-level", 0)
        }
    var compact by remember(store, hint, state.layoutRevision) {
        mutableStateOf(modes.getBoolean("compact", store.getBoolean("compact", hint in listOf("mini", "micro"))))
    }
    var micro by remember(store, hint, state.layoutRevision) {
        mutableStateOf(modes.getBoolean("micro", store.getBoolean("micro", hint == "micro")))
    }
    var cycle by remember(store) { mutableStateOf(store.getBoolean("cycle", false)) }

    fun resize(tier: Int) {
        size = tier
        store.edit().putInt("size", size).apply()
    }
    val info =
        CartlinkInfoOptions(
            hideAll = {
                state.fullyHidden = true
            },
            turned,
            turn = {
                turned = !turned
                store.edit().putBoolean("turned", turned).apply()
            },
            compact,
            cycle,
            if (companion == CartlinkRegistry.POKEDECK_ID) emptyList() else state.otherPins(),
            toggleCompact = {
                compact = !compact
                micro = false
                modes.edit().putBoolean("compact", compact).putBoolean("micro", false).apply()
                store.edit().putBoolean("micro", false).apply()
                store.edit().putBoolean("compact", compact).apply()
            },
            micro = compact && micro,
            toggleMicro = {
                compact = true
                micro = !micro
                modes.edit().putBoolean("compact", true).putBoolean("micro", micro).apply()
                store.edit().putBoolean("compact", true).putBoolean("micro", micro).apply()
            },
            toggleCycle = {
                cycle = !cycle
                store.edit().putBoolean("cycle", cycle).apply()
            },
        )
    val interactions =
        remember(workspaceKey) {
            context.getSharedPreferences("cartlink-interactive-$workspaceKey", 0)
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        var dock by remember(store, state.layoutRevision) { mutableStateOf(store.getBoolean("dock", false)) }
        var left by remember(store) { mutableStateOf(store.getBoolean("left", false)) }
        val attached = AdaptiveControllers.clipped
        val portrait = attached || maxWidth <= maxHeight
        val canSplit = !portrait && maxWidth >= 660.dp && maxHeight >= 260.dp
        val dual =
            game.systemId in setOf(SystemID.NDS.dbname, SystemID.NINTENDO_3DS.dbname) ||
                (game.systemId == SystemID.WII_U.dbname && (!portrait || combinedScreens != false))
        val visible = card != null && !state.hidden && !state.fullyHidden
        var edge by remember(store, state.layoutRevision) { mutableStateOf(store.getString("edge", "").orEmpty()) }
        // A compact companion floats over a portrait screen pair unless deliberately docked.
        // An explicit dock is an overlay there, so it cannot change the stylus transform.
        val portraitPair = portrait && dual
        val horizontal =
            visible && compact && !turned &&
                (edge.isNotEmpty() || dual && !portrait && !canSplit || dock && attached)
        val below = edge == "bottom" || (attached && edge.isEmpty())
        val split = !horizontal && (dock || dual && compact) && canSplit && visible
        var measured by remember(store, compact, micro) { mutableStateOf(if (micro)144.dp else 202.dp) }
        val stripAnchor = if (below) Alignment.BottomCenter else Alignment.TopCenter
        val stripHeight = minOf(maxHeight * 0.45f, measured + 12.dp)
        val density = LocalDensity.current
        val placementLabel =
            when {
                horizontal -> if (below) "Bottom" else "Top"
                split -> if (left) "Docked left" else "Docked right"
                else -> "Floating"
            }
        LaunchedEffect(placementLabel, compact, micro, state) {
            state.appliedPlacement = placementLabel + if (compact) (if (micro) " · Micro" else " · Mini") else ""
        }
        val dockWidth = if (split) minOf((190 + size * 24).dp, maxWidth * 0.32f) else 0.dp
        val geometry = remember(workspaceKey) { CartlinkGeometry() }
        CompositionLocalProvider(LocalCartlinkGeometry provides geometry) {
            val direction = LocalLayoutDirection.current
            val safePadding = WindowInsets.safeDrawing.asPaddingValues()
            val allocation =
                when {
                    portraitPair -> PaddingValues(0.dp)
                    horizontal && below ->
                        PaddingValues(
                            bottom = stripHeight + safePadding.calculateBottomPadding(),
                        )
                    horizontal -> PaddingValues(top = stripHeight + safePadding.calculateTopPadding())
                    !split -> PaddingValues(0.dp)
                    left -> PaddingValues(start = dockWidth + safePadding.calculateStartPadding(direction))
                    else -> PaddingValues(end = dockWidth + safePadding.calculateEndPadding(direction))
                }
            val playArea = Modifier.fillMaxSize().padding(allocation)
            Box(if (portrait) playArea.consumeWindowInsets(allocation) else playArea) { play() }
        }
        if (state.fullyHidden || (card == null && !state.quick)) return@BoxWithConstraints
        val icon = card == null || state.hidden
        val prefix = if (icon) "icon-" else ""
        var opacity by remember(store) { mutableStateOf(store.getFloat("opacity", 0.94f).coerceIn(0.55f, 1f)) }
        val startX = if (xbox && maxWidth > maxHeight) 0.5f else 1f
        var x by remember(store, prefix) { mutableStateOf(store.getFloat(prefix + "x", startX)) }
        var y by remember(store, prefix) { mutableStateOf(store.getFloat(prefix + "y", 0f)) }
        var manual by remember(store, prefix) { mutableStateOf(store.contains(prefix + "x")) }
        var safe by remember { mutableStateOf(Rect.Zero) }
        val appearance = rememberGameplayAppearance()
        val accent = appearance.tokens.accent
        if (split) {
            val safePadding = WindowInsets.safeDrawing.asPaddingValues()
            val direction = LocalLayoutDirection.current
            val inset =
                if (left) {
                    safePadding.calculateStartPadding(
                        direction,
                    )
                } else {
                    safePadding.calculateEndPadding(direction)
                }
            Box(
                Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                    .width(dockWidth + inset).fillMaxHeight()
                    .background(appearance.tokens.chassis).drawBehind {
                        drawCartdeckSurfaceDesign(
                            patternId = appearance.patternId,
                            stampId = appearance.stampId,
                            frame = Rect(0f, 0f, this.size.width, this.size.height),
                            exclusions =
                                listOf(
                                    Rect(
                                        8.dp.toPx(),
                                        8.dp.toPx(),
                                        this.size.width - 8.dp.toPx(),
                                        this.size.height - 8.dp.toPx(),
                                    ),
                                ),
                            lineColour = accent,
                            stampColour = appearance.tokens.onChassis,
                            cellSize = 26.dp.toPx(),
                            clearance = 2.dp.toPx(),
                            finishId = appearance.finishId,
                        )
                        val start = left == (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr)
                        val edge = if (start) this.size.width else 0f
                        drawLine(appearance.tokens.bezel, Offset(edge, 0f), Offset(edge, this.size.height), 5.dp.toPx())
                    },
            )
        }
        val night =
            remember(accent) {
                darkColorScheme(
                    surface = Color(0xff101822),
                    onSurface = Color(0xfff4f7fc),
                    onSurfaceVariant = Color(0xffc2ccda),
                    surfaceVariant = Color(0xff202e40),
                    primary = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.36f),
                    primaryContainer = androidx.compose.ui.graphics.lerp(Color(0xff101822), accent, 0.33f),
                    onPrimaryContainer = Color.White,
                )
            }
        MaterialTheme(colorScheme = night, typography = MaterialTheme.typography) {
            BoxWithConstraints(
                Modifier.fillMaxSize().safeDrawingPadding().padding(6.dp)
                    .onGloballyPositioned { safe = it.boundsInRoot() },
            ) {
                val panel =
                    if (split) {
                        Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                            .width(dockWidth - 12.dp).fillMaxHeight()
                            .background(appearance.tokens.bezel, RoundedCornerShape(14.dp))
                            .border(1.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(14.dp)).padding(4.dp)
                    } else {
                        Modifier
                    }
                var bounds by remember { mutableStateOf(IntSize.Zero) }
                val dx = (constraints.maxWidth - bounds.width).coerceAtLeast(1)
                val dy = (constraints.maxHeight - bounds.height).coerceAtLeast(1)
                val frame = geometry.frame
                // A drag is a screen-space preview. Resolve control collisions only on drop.
                var preview by remember(store, prefix) { mutableStateOf<Offset?>(null) }
                val automatic = (!icon && dock) || !manual
                val snap = if (automatic) with(LocalDensity.current) { 12.dp.toPx() } else 0f
                val position =
                    preview?.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) }
                        ?: remember(frame, safe, bounds, x, y, automatic, snap) {
                            frame.place(safe, bounds, Offset(x, y), automatic, snap)
                        }
                val displayed by rememberUpdatedState(position)
                val window = androidx.compose.ui.platform.LocalView.current.rootView
                val key = com.swordfish.lemuroid.R.id.capture_cartlink_bounds
                androidx.compose.runtime.DisposableEffect(window) {
                    onDispose { window.setTag(key, null) }
                }
                val exclusion = Modifier.onGloballyPositioned { window.setTag(key, it.boundsInRoot()) }
                val movable = Modifier.offset { position }.onSizeChanged { bounds = it }.then(exclusion)
                val drag =
                    if (locked && !icon) {
                        Modifier
                    } else {
                        Modifier.pointerInput(dx, dy, store, icon, turned) {
                            detectDragGestures(
                                onDragStart = {
                                    preview = Offset(displayed.x.toFloat(), displayed.y.toFloat())
                                },
                                onDragCancel = { preview = null },
                                onDragEnd = {
                                    val drop = preview ?: return@detectDragGestures
                                    preview = null
                                    x = drop.x / dx
                                    y = drop.y / dy
                                    manual = true
                                    val edit = store.edit().putFloat(prefix + "x", x).putFloat(prefix + "y", y)
                                    if (!icon) {
                                        dock = false
                                        edit.putBoolean("dock", false)
                                    }
                                    edit.apply()
                                },
                            ) { change, delta ->
                                change.consume()
                                val step = if (turned && !icon) Offset(-delta.y, delta.x) else delta
                                preview =
                                    preview?.let {
                                        Offset(
                                            (it.x + step.x).coerceIn(0f, dx.toFloat()),
                                            (it.y + step.y).coerceIn(0f, dy.toFloat()),
                                        )
                                    }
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
                        LocalContentColor provides night.onSurface,
                        LocalCartlinkInfo provides info,
                        LocalCartlinkCardPreferences provides interactions,
                        LocalCartlinkTrainerHost provides trainer,
                        LocalFightButtons provides
                            if (xbox) {
                                mappedButtons?.invoke()
                                    ?: listOf("A", "B", "X", "Y").associateWith { it }
                            } else {
                                emptyMap()
                            },
                    ) {
                        CartlinkNativeReferenceCard(
                            card = card,
                            docked = dock,
                            split = split,
                            chassis = appearance.tokens.chassis,
                            drag = if (split || horizontal) Modifier else drag,
                            edge = edge,
                            setEdge = {
                                edge = it
                                store.edit().putString("edge", it).apply()
                            },
                            state = state,
                            game = game,
                            side = if (canSplit) left else null,
                            selectSide = { side ->
                                left = side
                                dock = true
                                store.edit().putBoolean("dock", true).putBoolean("left", side).apply()
                            },
                            sizeTier = size,
                            opacity = opacity,
                            locked = locked,
                            maxWidth = maxWidth,
                            maxHeight = maxHeight,
                            modifier =
                                (
                                    when {
                                        horizontal ->
                                            Modifier
                                                .align(stripAnchor)
                                                .heightIn(max = maxHeight * 0.45f)
                                                .onSizeChanged { measured = with(density) { it.height.toDp() } }.then(
                                                    exclusion,
                                                )
                                        split -> panel.then(exclusion)
                                        else -> movable
                                    }
                                ).testTag(
                                    if (dock) "cartlink-docked" else "cartlink-floating",
                                ).confirmCardDraw(workspaceKey, card),
                            onToggleDock = {
                                dock = !dock
                                store.edit().putBoolean("dock", dock).apply()
                            },
                            onSize = ::resize,
                            setupModifier =
                                Modifier.align(
                                    when {
                                        !split -> Alignment.Center
                                        left -> Alignment.CenterStart
                                        else -> Alignment.CenterEnd
                                    },
                                ).testTag("cartlink-setup").pointerInput(Unit) {
                                    // Keep taps on setup labels and gaps out of the game underneath.
                                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                                },
                            onOpacityChange = { opacity = it.coerceIn(0.55f, 1f) },
                            onOpacityCommit = { store.edit().putFloat("opacity", opacity).apply() },
                            onToggleLock = {
                                state.locked = !locked
                                store.edit().putBoolean("locked", !locked).apply()
                            },
                            onHide = { state.hidden = true },
                            onUnpin = { state.removeCurrentPin() },
                            onReopen = open,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CartlinkNativeReferenceCard(
    card: CartlinkReference,
    docked: Boolean,
    split: Boolean,
    chassis: Color,
    drag: Modifier,
    sizeTier: Int,
    opacity: Float,
    locked: Boolean,
    maxWidth: androidx.compose.ui.unit.Dp,
    maxHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onToggleDock: () -> Unit,
    onSize: (Int) -> Unit,
    setupModifier: Modifier,
    onOpacityChange: (Float) -> Unit,
    onOpacityCommit: () -> Unit,
    onToggleLock: () -> Unit,
    onHide: () -> Unit,
    onUnpin: () -> Unit,
    onReopen: () -> Unit,
    state: CompanionState,
    game: Game,
    side: Boolean?,
    selectSide: (Boolean) -> Unit,
    edge: String,
    setEdge: (String) -> Unit,
) {
    val info = LocalCartlinkInfo.current ?: return
    val mini = info.compact
    var focused by remember(card) { mutableStateOf(false) }
    var tools by remember(locked, docked) { mutableStateOf(false) }
    var advanced by remember(tools) { mutableStateOf(false) }
    val context = LocalContext.current
    val pokemon = card.companionId == CartlinkRegistry.POKEDECK_ID
    var library by remember(card) { mutableStateOf(false) }
    val saved = remember(game) { PokemonSaved(context, settings(context, game).name) }
    val rotate = info.turned && !tools && !library
    val width =
        when {
            tools -> if (split) 324.dp else 360.dp
            library -> 244.dp
            mini && card.interactiveCard != null && card.companionId != CartlinkRegistry.FIGHTDEX_ID ->
                when {
                    split -> maxWidth
                    maxWidth >= 900.dp -> minOf(maxWidth, (548 + sizeTier * 180).dp)
                    else -> minOf(maxWidth, (352 + sizeTier * 96).dp)
                }
            mini -> (166 + sizeTier * 18).dp
            else -> (188 + sizeTier * 22).dp
        }.coerceAtMost(if (rotate) maxHeight else maxWidth)
    val colors = MaterialTheme.colorScheme

    fun search() {
        val key = settings(context, game).name
        if (pokemon) {
            context.getSharedPreferences(
                "cartlink-pokemon-$key",
                0,
            ).edit().remove("selected").remove("query").apply()
        } else {
            context.getSharedPreferences("cartlink", 0).edit().putBoolean("browse-$key", true).apply()
        }
        onReopen()
    }

    fun showLibrary() {
        library = true
        tools = false
    }
    val shape = RoundedCornerShape(if (split) 11.dp else 14.dp)
    val scroll = rememberScrollState()
    LaunchedEffect(tools, advanced, library, mini, card.title) { scroll.scrollTo(0) }
    val background = if (split) androidx.compose.ui.graphics.lerp(colors.surface, chassis, 0.4f) else colors.surface
    val inlineTitle = !split && !mini && !tools && !library && !pokemon && card.title.length <= 24
    val tight = !split && !tools && !library
    val headerPager = remember(card) { mutableStateOf<MiniPager?>(null) }
    val inlinePager =
        tight && !rotate && mini && maxHeight > maxWidth &&
            MiniLayout.inlinePager(width.value, maxHeight.value, LocalDensity.current.fontScale)

    if (focused) {
        com.swordfish.lemuroid.app.shared.input.Dialog(onDismissRequest = { focused = false }) {
            val first = remember { FocusRequester() }
            LaunchedEffect(first) { first.requestFocus() }
            Surface(
                shape = shape,
                tonalElevation = 4.dp,
                modifier =
                    Modifier.onPreviewKeyEvent { key ->
                        val event = key.nativeKeyEvent
                        if (event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B) {
                            if (event.action == android.view.KeyEvent.ACTION_UP) focused = false
                            true
                        } else {
                            false
                        }
                    },
            ) {
                Column(
                    Modifier.width(
                        384.dp,
                    ).heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(12.dp),
                ) {
                    Text("CARTLINK · Controller focus", color = colors.primary)
                    TextButton(modifier = Modifier.focusRequester(first), onClick = { focused = false }) {
                        Text("Return to gameplay")
                    }
                    CompositionLocalProvider(LocalGlance provides false) {
                        CartlinkReferenceBody(card, sizeTier, false, 1f, split)
                    }
                }
            }
        }
        return
    }
    Column(
        (if (tools) setupModifier else modifier).turnInformation(
            rotate,
        ).heightIn(max = if (rotate) maxWidth else maxHeight)
            .width(width).clip(shape).background(if (tools) colors.surface else background.copy(alpha = opacity))
            .border(1.dp, colors.primary.copy(alpha = if (docked) 0.88f else 0.44f), shape)
            .padding(horizontal = if (tools) 14.dp else 6.dp, vertical = if (tight) 1.dp else 5.dp),
        verticalArrangement = Arrangement.spacedBy(if (tight) 0.dp else 3.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().then(
                if (tools || locked || split || library) {
                    Modifier
                } else {
                    Modifier.testTag("cartlink-handle").then(drag).drawBehind {
                        val half = 14.dp.toPx()
                        val y = 2.dp.toPx()
                        drawLine(colors.primary, Offset(center.x - half, y), Offset(center.x + half, y), 3.dp.toPx())
                    }
                },
            ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tools) {
                Text(
                    if (advanced) "Advanced" else "Card setup",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                androidx.compose.material3.IconButton(onClick = ::search) {
                    Icon(painterResource(R.drawable.cartlink_search), if (pokemon) "Search PokéDeck" else "Find moves")
                }
                androidx.compose.material3.IconButton(onClick = ::showLibrary) {
                    Icon(
                        painterResource(R.drawable.cartlink_bookmark),
                        if (pokemon) "Saved references" else "Saved playlists",
                    )
                }
            } else {
                if (!library) {
                    CartlinkSetupIcon({ tools = true }, onHide, colors.primary)
                }
                if (mini && !library && width >= 236.dp) {
                    TextButton(onClick = info.toggleMicro, contentPadding = PaddingValues(2.dp)) {
                        Text(if (info.micro) "Mini" else "Micro")
                    }
                }
                if (inlinePager) {
                    headerPager.value?.let { pager ->
                        Box(Modifier.weight(1f)) { pager.Controls() }
                    }
                }
                if (inlineTitle) {
                    TextButton(
                        onClick = onReopen,
                        shape = RoundedCornerShape(4.dp),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Expand CARTLINK" },
                    ) {
                        Text(
                            card.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    androidx.compose.material3.IconButton(onClick = onReopen) {
                        Icon(painterResource(R.drawable.cartlink_expand), contentDescription = "Expand CARTLINK")
                    }
                }
            }
            TextButton(onClick = {
                when {
                    library -> library = false
                    advanced -> advanced = false
                    tools -> tools = false
                    else -> info.toggleCompact()
                }
            }, contentPadding = PaddingValues(3.dp)) {
                Text(
                    when {
                        advanced -> "Back"
                        tools || library -> "Done"
                        mini -> "More"
                        else -> "Mini"
                    },
                )
            }
        }
        Column(
            Modifier.weight(1f, fill = split && !tools).verticalScroll(scroll, enabled = scroll.maxValue > 0),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (library) {
                if (pokemon) {
                    SavedPokemonList(saved, card, {
                        state.commitPin(it)
                        library = false
                    })
                } else {
                    Text("Playlists and references")
                    state.otherPins().forEach { ref ->
                        TextButton(onClick = {
                            state.commitPin(ref)
                            library = false
                        }) { Text(ref.title) }
                    }
                    TextButton(onClick = onReopen) { Text("Browse and edit playlists") }
                }
                return@Column
            }

            if (tools) {
                @Composable
                fun section(label: String) {
                    Text(
                        label,
                        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }

                @Composable
                fun option(
                    label: String,
                    action: () -> Unit,
                ) {
                    TextButton(
                        onClick = action,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(8.dp)),
                    ) {
                        Text(label)
                    }
                }

                @Composable
                fun choices(
                    labels: List<String>,
                    selected: Int,
                    choose: (Int) -> Unit,
                ) {
                    Row(
                        Modifier.fillMaxWidth().selectableGroup().background(
                            colors.surfaceVariant,
                            RoundedCornerShape(10.dp),
                        ).padding(3.dp),
                    ) {
                        labels.forEachIndexed { index, label ->
                            val active = selected == index
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                    .background(if (active) colors.primary else Color.Transparent)
                                    .selectable(active, role = Role.RadioButton, onClick = { choose(index) })
                                    .heightIn(min = 48.dp).padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (active) colors.surface else colors.onSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                if (!advanced) {
                    option("Controller focus") {
                        tools = false
                        if (!mini) info.toggleCompact()
                        focused = true
                    }
                    section("Presentation")
                    choices(
                        listOf("Micro", "Mini", "More"),
                        if (info.micro) {
                            0
                        } else if (mini) {
                            1
                        } else {
                            2
                        },
                    ) { index ->
                        if (index == 0 && !info.micro || index == 1 && info.micro) {
                            info.toggleMicro()
                        } else if (index == 1 && !mini || index == 2 && mini) {
                            info.toggleCompact()
                        }
                        tools = false
                    }
                    section("Position")
                    if (mini && !info.turned) {
                        choices(
                            listOf("Free", "Top", "Bottom"),
                            when (edge) {
                                "top" -> 1
                                "bottom" -> 2
                                else -> 0
                            },
                        ) {
                            setEdge(listOf("", "top", "bottom")[it])
                            tools = false
                        }
                    }
                    choices(
                        if (side == null) listOf("Float", "Auto place") else listOf("Float", "Left dock", "Right dock"),
                        if (!docked) {
                            0
                        } else if (side == false) {
                            2
                        } else {
                            1
                        },
                    ) { index ->
                        tools = false
                        setEdge("")
                        if (index != 0 && side != null) {
                            selectSide(index == 1)
                        } else if (docked != (index != 0)) {
                            onToggleDock()
                        }
                    }
                    Text(
                        if (docked && !split) {
                            "Auto place avoids the game and controls. Drag the top bar to float."
                        } else if (split) {
                            "Choose Float to move the card over the game."
                        } else {
                            "Drag the top bar to move the card. Release clear of the controls."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    option(if (locked) "Unlock" else "Lock position", onToggleLock)
                    option("Minimise to icon", onHide)
                    option("Advanced") { advanced = true }
                } else {
                    Text("Card size", style = MaterialTheme.typography.labelMedium)
                    choices(listOf("Small", "Medium", "Large"), sizeTier, onSize)
                    Text(
                        "Background opacity · ${(opacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        modifier = Modifier.testTag("cartlink-opacity"),
                        value = opacity,
                        onValueChange = onOpacityChange,
                        onValueChangeFinished = onOpacityCommit,
                        valueRange = 0.55f..1f,
                    )
                    option(if (info.turned) "Reset angle" else "Turn 90°") {
                        info.turn()
                        tools = false
                    }
                    if (mini) option(if (info.cycling) "Stop auto-cycle" else "Auto-cycle pages", info.toggleCycle)
                    section("Visibility")
                    option(if (state.quick) "Hide shortcut when unpinned" else "Show shortcut when unpinned") {
                        val prefs = CartlinkPreferencesStore.load(context, game)
                        CartlinkPreferencesStore.save(context, game, prefs.copy(shortcutVisible = !state.quick))
                        state.quick = !prefs.effectiveShortcutVisible
                    }
                    option("Hide all", info.hideAll)
                    Text(
                        "Hide all keeps your pins. Restore from the game menu.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    option("Unpin", onUnpin)
                }
            }
            if (!mini && !tools) {
                if (!inlineTitle) {
                    Text(
                        card.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                card.subtitle?.takeIf {
                    it.isNotBlank()
                }?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant) }
            }
            if (!tools && pokemon && !mini && state.liveAvailable) {
                if (state.showingLive) {
                    Text("Live encounter")
                } else {
                    TextButton(onClick = state::returnLive) { Text("Return to Live") }
                }
            }
            if (tools && card.companionId != CartlinkRegistry.FIGHTDEX_ID) return@Column
            // Keep the current practice step and page alive behind the settings sheet.
            Column(
                if (tools) {
                    Modifier.layout { child, constraints ->
                        child.measure(constraints)
                        layout(0, 0) {}
                    }
                } else {
                    Modifier
                },
            ) {
                CompositionLocalProvider(
                    LocalMiniPager provides if (inlinePager) headerPager else null,
                    LocalGlance provides info.micro,
                    LocalPanelHeight provides (if (rotate)maxWidth else maxHeight).value.toInt(),
                ) { CartlinkReferenceBody(card, sizeTier, false, 1f, split) }
            }
        }
        if (split && !mini && !tools && !library && !info.turned) {
            androidx.compose.material3.HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = ::search, contentPadding = PaddingValues(3.dp)) { Text("Search") }
                TextButton(onClick = ::showLibrary, contentPadding = PaddingValues(3.dp)) { Text("Saved") }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CartlinkSetupIcon(
    openSetup: () -> Unit,
    collapse: () -> Unit,
    tint: Color,
) {
    Box(
        modifier =
            Modifier.size(48.dp).combinedClickable(
                onClick = openSetup,
                onLongClick = collapse,
                onLongClickLabel = "Minimise to icon",
            ).semantics { contentDescription = "Card settings" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.cartdeck_brand_settings),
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
    split: Boolean,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)

    val mini = LocalCartlinkInfo.current?.compact == true
    val interactive = remember(card.interactiveCard) { card.interactiveCard?.let { CartlinkCardContract.parse(it) } }
    if (card.companionId == "deckbench" && interactive is CartlinkCard.Checklist) {
        if (DeckTools(interactive, CartlinkRegistry.byId(card.companionId)?.toolsV1.orEmpty())) return
    }
    if (card.companionId == "trackrecords" && interactive is CartlinkCard.Checklist) {
        if (RaceTools(interactive, CartlinkRegistry.byId(card.companionId)?.toolsV1.orEmpty())) return
    }
    if (card.companionId == "arcade-scores" && interactive is CartlinkCard.Checklist) {
        if (ArcadeTools(interactive, CartlinkRegistry.byId(card.companionId)?.toolsV1.orEmpty())) return
    }
    if (card.companionId == "splitrecord" && interactive is CartlinkCard.Checklist) {
        val grants = CartlinkRegistry.byId(card.companionId)?.toolsV1.orEmpty()
        if (SplitRecordTools(interactive, grants)) return
    }
    var training by remember(card.interactiveCard) { mutableStateOf(false) }

    if (card.companionId == CartlinkRegistry.FIGHTDEX_ID &&
        (interactive is CartlinkCard.Combo || interactive is CartlinkCard.Playlist) && !training && !mini
    ) {
        FightReference(card, interactive, split) { training = true }
        return
    }
    if (training && !mini) {
        TextButton(onClick = { training = false }) { Text("Move reference") }
    }
    if (mini && interactive == null) {
        CartlinkInfoPanel(card)
        return
    }
    if (!mini && interactive == null && card.companionId == CartlinkRegistry.POKEDECK_ID &&
        card.sequences.isEmpty() && card.tableRows.isEmpty()
    ) {
        PokemonReference(card)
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
