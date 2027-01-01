package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.app.gemrating.GemShelfPresentation
import com.swordfish.lemuroid.app.mobile.feature.game.rememberShelfGripArcBadges
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeViewport
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.LocalCartridgeGeometry
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.ControllerMenuEdge
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput.Control
import com.swordfish.lemuroid.app.shared.input.handle
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private data class ShelfItem(
    val key: String,
    val section: ShelfSection,
    val row: ShelfRow? = null,
    val ordinal: Int = 0,
)

/** One viewport-relative room layer, independent of pager and lazy shelf rows. */
@Composable
internal fun ShelfRoomBackdrop(appearance: ShelfAppearance) {
    val colors = LocalShelfMaterials.current
    Box(
        Modifier.fillMaxSize().livingFinish(
            appearance,
            false,
            0,
            1,
        ).background(colors.roomBackdrop).testTag("cartdeck_stationary_room"),
    ) {
        if (!appearance.highContrast) {
            if (appearance.lighting.active("ambient", appearance.highContrast)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            listOf(
                                appearance.lighting.ambientTint(colors.interactionAccent),
                                androidx.compose.ui.graphics.Color.Transparent,
                            ),
                            radius = size.maxDimension.coerceAtLeast(1f),
                        ),
                    )
                }
            }
            if (
                appearance.patternId != CartdeckSurfaceDesign.PATTERN_NONE ||
                appearance.stampId != CartdeckSurfaceDesign.STAMP_NONE ||
                appearance.finishId != CartdeckSurfaceDesign.FINISH_NONE
            ) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = Adjustment.Backdrop.factor(appearance) }) {
                    drawCartdeckSurfaceDesign(
                        patternId = appearance.patternId,
                        stampId = appearance.stampId, finishId = appearance.finishId,
                        frame = Rect(0f, 0f, size.width, size.height),
                        exclusions = emptyList(),
                        lineColour = colors.interactionAccent,
                        stampColour = colors.edgeHighlight,
                        cellSize = 32.dp.toPx(),
                        clearance = 12.dp.toPx(),
                    )
                }
            }
            appearance.decal?.let { decal ->
                CartdeckDecalLayer(decal = decal, exclusions = emptyList())
            }
        }
    }
}

/** Lazy vertical rows: there is deliberately no horizontally scrolling container. */
@Composable
fun ShelfBoard(
    layout: ShelfLayout,
    games: List<Game>,
    onSelect: (Game) -> Unit,
    onLongClick: (Game) -> Unit,
    modifier: Modifier = Modifier,
    arrange: Boolean = false,
    onEdit: ((ShelfLayout) -> ShelfLayout) -> Unit = {},
    onSectionEdit: (ShelfSection) -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    artworkRevision: Int = 0,
    showSectionHeadings: Boolean = true,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 8.dp,
    drawRoomBackdrop: Boolean = true,
    viewportSizing: CartridgeViewport.Shelf? = null,
    onStartGame: (Game) -> Unit = onSelect,
) {
    val colors = LocalShelfMaterials.current
    val byKey = remember(games) { games.associateBy { shelfGameKey(it.systemId, it.fileUri) } }
    val positions = remember { mutableStateMapOf<String, Pair<Rect, DropPosition>>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var hover by remember { mutableStateOf<DropPosition?>(null) }
    var menu by remember { mutableStateOf<Pair<ShelfSection, ShelfCell>?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val gemRevision = GemShelfPresentation.revision.collectAsState().value
    var gemRatings by remember { mutableStateOf(emptyMap<String, Int>()) }
    LaunchedEffect(context, gemRevision, arrange) {
        gemRatings =
            if (arrange) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    runCatching { GemShelfPresentation.ratings(context) }.getOrDefault(emptyMap())
                }
            }
    }
    val gripArcBadges = rememberShelfGripArcBadges(games).value
    val systemReduced =
        remember(context) {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }
    val currentLayout by rememberUpdatedState(layout)
    val turn = remember { Animatable(0f) }
    var turning by remember { mutableStateOf<String?>(null) }
    val geometry = LocalCartridgeGeometry.current
    val focusRequests = remember { mutableStateMapOf<String, FocusRequester>() }

    fun flip(cell: ShelfCell) {
        if (turning != null || dragging != null) return
        val facing = if (cell.facing == CartridgeFacing.SPINE) CartridgeFacing.FRONT else CartridgeFacing.SPINE
        scope.launch {
            turning = cell.id
            try {
                if (!(currentLayout.appearance.reducedMotion || systemReduced)) turn.animateTo(90f, tween(110))
                onEdit { it.setFacing(cell.id, facing) }
                // The atomic writer publishes asynchronously. Exchange content edge-on,
                // then reveal only after the new footprint has been measured.
                withTimeoutOrNull(3000) {
                    snapshotFlow {
                        currentLayout.sections.findShelfCell(cell.id)?.facing
                    }.first { it == facing }
                }
                withFrameNanos { }
                if (!(currentLayout.appearance.reducedMotion || systemReduced)) {
                    turn.snapTo(-90f)
                    turn.animateTo(0f, tween(110))
                }
                withTimeoutOrNull(3000) {
                    snapshotFlow { focusRequests[cell.id] }.first { it != null }
                }?.requestFocus()
            } finally {
                turn.snapTo(0f)
                turning = null
            }
        }
    }

    val session = LocalOrganisation.current ?: remember(arrange) { ShelfOrganisation() }
    val sections = LocalShelfSections.current.ifEmpty { layout.sections }
    val go = LocalGoToSection.current
    val currentEdit by rememberUpdatedState(onEdit)
    val currentSections by rememberUpdatedState(sections)
    val currentGo by rememberUpdatedState(go)
    val page = layout.sections.firstOrNull()
    val shown = remember(layout, byKey) { layout.visibleSections(byKey.keys) }
    var selected by remember(arrange, page?.id) { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf<String?>(null) }
    var hitKey by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf("") }
    val active = shown.firstOrNull()?.cells?.firstOrNull { it.id == selected }
    val placeButton = remember { FocusRequester() }

    fun place(
        id: String,
        destination: DropPosition,
    ) {
        session.held = null
        session.restore = id
        session.awaiting = currentSections
        currentEdit { it.place(id, destination) }
        currentGo(destination.section)
    }

    fun cancel() {
        val id = session.held ?: return
        session.held = null
        session.restore = id
        session.awaiting = null
        sections.firstOrNull { section -> section.cells.any { it.id == id } }?.let { go(it.id) }
    }
    BackHandler(enabled = arrange && session.held != null) { cancel() }

    fun propose(
        section: ShelfSection,
        cell: ShelfCell?,
        target: DropPosition,
    ): DropPosition {
        val held = session.held ?: return target
        if (cell?.gameKey == null) return target
        val from = section.cells.indexOfFirst { it.id == held }
        val to = section.cells.indexOfFirst { it.id == cell.id }
        return if (from in 0 until to) DropPosition(section.id, section.cells.getOrNull(to + 1)?.id) else target
    }

    val shortcut = remember(arrange, layout.revision) { ControllerMenuEdge() }

    fun controls(
        section: ShelfSection,
        cell: ShelfCell?,
        key: String,
        target: DropPosition,
    ): Modifier =
        Modifier.onFocusChanged {
            if (it.isFocused) {
                focused = key
                if (arrange) {
                    selected = cell?.id
                    val from = section.cells.indexOfFirst { it.id == session.held }
                    val to = section.cells.indexOfFirst { it.id == cell?.id }
                    hint =
                        when {
                            target.reserve -> "Swap"
                            cell == null -> "Place"
                            from in 0 until to -> "After"
                            cell.id == session.held -> "Pick up"
                            else -> "Before"
                        }
                }
            } else if (focused == key) {
                shortcut.clear()
                focused = null
            }
        }.onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            val control = event.shelfControl()
            if (control == Control.FACE_WEST && cell?.gameKey != null) {
                if (event.action == 0 && event.repeatCount == 0 && session.held == null) {
                    session.identify(event)
                    flip(cell)
                }
                return@onPreviewKeyEvent true
            }
            if (!arrange && cell?.gameKey != null && (control == Control.START || control == Control.SELECT)) {
                if (shortcut.handle(event)) {
                    byKey[cell.gameKey]?.let {
                            game ->
                        if (control == Control.START) onStartGame(game) else onLongClick(game)
                    }
                }
                return@onPreviewKeyEvent true
            }
            if (!arrange) return@onPreviewKeyEvent false
            session.identify(event)
            val pending = session.held
            if (pending != null && event.deviceId != session.owner && event.action == 0) {
                cancel()
                return@onPreviewKeyEvent true
            }
            if (control == Control.FACE_EAST && pending != null) {
                if (event.action == 0) cancel()
                return@onPreviewKeyEvent true
            }
            if (control == Control.FACE_NORTH && cell != null && pending == null) {
                if (event.action == 0 && event.repeatCount == 0) menu = section to cell
                return@onPreviewKeyEvent true
            }
            if (control != Control.FACE_SOUTH) return@onPreviewKeyEvent false
            if (event.action == 0 && event.repeatCount == 0) {
                when {
                    pending != null -> place(pending, propose(section, cell, target))
                    cell == null -> onEdit { it.insertSpace(section.id, target.before) }
                    cell.gameKey == null -> onEdit { it.removeSpace(cell.id) }
                    else -> {
                        session.owner = event.deviceId
                        session.held = cell.id
                        hint = "Place"
                    }
                }
            }
            true
        }

    val currentShown by rememberUpdatedState(shown)
    val editMode by rememberUpdatedState(arrange)

    fun hitTest(): DropPosition? {
        session.tabHover = session.tabs.entries.firstOrNull { it.value.contains(pointer) }?.key
        session.tabHover?.let { return DropPosition(it, null) }
        if (!editMode || !viewport.contains(pointer)) return null
        val entry = positions.entries.lastOrNull { it.value.first.contains(pointer) }
        hitKey = entry?.key
        val hit = entry?.value ?: return null
        val target = hit.second
        val cells = currentShown.firstOrNull { it.id == target.section }?.cells.orEmpty()
        val index = cells.indexOfFirst { it.id == target.before }
        // Both halves of the complete footprint are insertion targets. Explicit
        // vacancies keep the existing swap semantics instead of being consumed.
        val occupied = index >= 0 && cells[index].id == entry.key && cells[index].gameKey != null
        return if (occupied && pointer.x > hit.first.center.x) {
            target.copy(before = cells.getOrNull(index + 1)?.id)
        } else {
            target
        }
    }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scroll = rememberLazyListState()
    var anchor by rememberSaveable { mutableStateOf<String?>(null) }
    var anchorOffset by rememberSaveable { mutableStateOf(0) }
    Column(modifier) {
        if (arrange && page != null) {
            val carrying = session.held
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).horizontalScroll(
                    key(carrying, dragging, active?.id) {
                        rememberScrollState()
                    },
                ).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    dragging != null -> {
                        val destination = sections.firstOrNull { it.id == session.tabHover }
                        Text(
                            when {
                                destination != null -> "Move to ${destination.title}"
                                hover == null -> "Release to cancel"
                                hover?.reserve == true -> "Swap with space"
                                hover?.before == null -> "Place at end"
                                hover?.before == hitKey -> "Insert before"
                                else -> "Insert after"
                            },
                            color = if (hover == null) MaterialTheme.colorScheme.error else colors.sectionText,
                        )
                    }
                    carrying != null -> {
                        TextButton(modifier = Modifier.focusRequester(placeButton), onClick = {
                            place(carrying, DropPosition(page.id, null))
                        }) { Text("Place at end") }
                        TextButton(onClick = { cancel() }) { Text("Cancel") }
                        Text("Accept · $hint   Back · Cancel   L/R · Section", color = colors.sectionText)
                    }
                    else -> {
                        if (active != null) {
                            if (active.gameKey != null) {
                                TextButton(onClick = {
                                    flip(active)
                                }) {
                                    Text(
                                        if (session.controller) {
                                            "${session.flipLabel} · Flip"
                                        } else {
                                            active.facing.actionLabel()
                                        },
                                    )
                                }
                            } else {
                                TextButton(
                                    onClick = { onEdit { it.removeSpace(active.id) } },
                                ) { Text("Remove space") }
                            }
                            TextButton(onClick = { menu = page to active }) { Text("Move to section") }
                        }
                        TextButton(onClick = { onSectionEdit(page) }) { Text("Edit section") }
                        if (active == null) {
                            TextButton(
                                onClick = { onEdit { it.insertSpace(page.id) } },
                            ) { Text("Add space") }
                        }
                        Text(
                            if (session.controller) session.hints else "Select or drag a cartridge",
                            color = colors.sectionText,
                        )
                    }
                }
            }
        }
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }
                .shelfDrag(arrange, start = { offset ->
                    val point = offset + viewport.topLeft
                    val hit = positions.entries.firstOrNull { it.value.first.contains(point) }
                    if (session.held != null || turning != null) {
                        null
                    } else {
                        hit?.key?.takeIf { key ->
                            currentLayout.sections.any { section -> section.cells.any { it.id == key && !it.emptyRow } }
                        }
                    }
                }, move = { id, offset ->
                    if (dragging == null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    dragging = id
                    pointer = offset + viewport.topLeft
                    hover = hitTest()
                }, finish = { released ->
                    val destination = hitTest()
                    val source = dragging
                    if (released && destination != null && source != null) place(source, destination)
                    dragging = null
                    hover = null
                    session.tabHover = null
                }),
        ) {
            if (drawRoomBackdrop) ShelfRoomBackdrop(layout.appearance)
            val sizing =
                viewportSizing ?: CartridgeViewport.shelf(
                    maxWidth.value,
                    maxHeight.value,
                    androidx.compose.ui.platform.LocalDensity.current.fontScale,
                    false,
                )
            val columns = sizing.columns
            val width =
                if (com.swordfish.lemuroid.app.shared.input.AdaptiveControllers.clipped) {
                    minOf(
                        sizing.spineWidth.dp,
                        ((maxHeight - 38.dp) * (94f / 340f)).coerceAtLeast(48.dp),
                    )
                } else {
                    sizing.spineWidth.dp
                }
            val items =
                remember(layout, columns, byKey, showSectionHeadings, arrange) {
                    shown.flatMap { section ->
                        val rows = section.rows(columns).mapIndexed { i, r -> ShelfItem(r.key, section, r, i) }
                        if (showSectionHeadings) {
                            listOf(ShelfItem("header:${section.id}", section)) + rows
                        } else {
                            rows
                        }
                    }
                }
            val headerOffset = if (header == null) 0 else 1
// LazyColumn can consider a row visible beneath the floating Shelf actions.
            LaunchedEffect(focused, bottomContentPadding, viewport) {
                val key = focused ?: return@LaunchedEffect
                if (bottomContentPadding <= 16.dp || dragging != null) return@LaunchedEffect
                withFrameNanos {}
                val info = scroll.layoutInfo
                val row =
                    info.visibleItemsInfo.firstOrNull { visible ->
                        items.getOrNull(visible.index - headerOffset)?.row?.cells?.any { it.id == key } == true
                    } ?: return@LaunchedEffect
                val usableEnd = info.viewportEndOffset - info.afterContentPadding
                val overlap = row.offset + row.size - usableEnd
                if (overlap > 0) scroll.scrollBy(minOf(overlap, row.offset.coerceAtLeast(0)).toFloat())
            }
            LaunchedEffect(session.restore, layout, session.held, page?.id) {
                if (!arrange) return@LaunchedEffect
                val restore = session.restore
                val held = session.held
                if (held != null && shown.none { section -> section.cells.any { it.id == held } }) {
                    withFrameNanos {}
                    placeButton.requestFocus()
                }
                if (restore != null && sections !== session.awaiting) {
                    val index = items.indexOfFirst { it.row?.cells?.any { cell -> cell.id == restore } == true }
                    if (index >= 0) {
                        val row = index + headerOffset
                        if (scroll.layoutInfo.visibleItemsInfo.none { it.index == row }) scroll.scrollToItem(row)
                        withFrameNanos {}
                        withTimeoutOrNull(
                            1500,
                        ) { snapshotFlow { focusRequests[restore] }.first { it != null } }?.requestFocus()
                        selected = restore
                        session.restore = null
                        session.awaiting = null
                    }
                }
            }
            LaunchedEffect(columns, layout.revision) {
                if (session.restore != null) return@LaunchedEffect
                (turning ?: anchor)?.let { id ->
                    val index = items.indexOfFirst { it.row?.cells?.any { cell -> cell.id == id } == true }
                    if (index >= 0) scroll.scrollToItem(index + headerOffset, anchorOffset)
                }
            }
            LaunchedEffect(scroll, items) {
                snapshotFlow { scroll.firstVisibleItemIndex to scroll.firstVisibleItemScrollOffset }.collect {
                        (index, offset) ->
                    items.getOrNull(index - headerOffset)?.row?.cells?.firstOrNull()?.let {
                        anchor = it.id
                        anchorOffset = offset
                    }
                }
            }
            LaunchedEffect(dragging) {
                if (dragging != null) {
                    while (isActive) {
                        withFrameNanos { }
                        val edge = with(density) { 72.dp.toPx() }
                        val delta =
                            when {
                                pointer.y < viewport.top + edge -> (pointer.y - viewport.top - edge) * 0.18f
                                pointer.y > viewport.bottom - edge -> (pointer.y - viewport.bottom + edge) * 0.18f
                                else -> 0f
                            }.coerceIn(-32f, 32f)
                        if (delta != 0f && viewport.contains(pointer)) scroll.scrollBy(delta)
                        hover =
                            hitTest()
                    }
                }
            }
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize().testTag("cartdeck_shelf_vertical_list"),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomContentPadding),
            ) {
                if (header != null) item(key = "library-header") { header() }
                items(items.size, key = { items[it].key }) { index ->
                    val item = items[index]
                    if (item.row == null) {
                        DropSurface(
                            "header:${item.section.id}",
                            DropPosition(item.section.id, null),
                            positions,
                            enabled = arrange,
                        ) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (layout.sections.size > 1 && item.section.banner?.enabled == true) {
                                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                                        SectionBanner(
                                            item.section.title,
                                            item.section.banner,
                                            layout.appearance.highContrast,
                                        )
                                    }
                                } else {
                                    Text(
                                        item.section.title,
                                        Modifier.weight(1f),
                                        color = readableColor(colors.sectionText, listOf(colors.roomBackdrop), 4.5f),
                                        style =
                                            ProductType(layout.appearance.lettering).nameplate,
                                    )
                                }
                                if (arrange && layout.sections.size > 1) {
                                    TextButton(
                                        onClick = { onSectionEdit(item.section) },
                                    ) { Text("Edit section") }
                                }
                            }
                            HorizontalDivider(color = colors.sectionDivider)
                        }
                    } else {
                        val row = item.row
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = (8 + Adjustment.Gap.read(layout.appearance)).dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                val cells =
                                    if (row.intentionalEmpty) {
                                        List(columns) {
                                            row.cells.first()
                                        }
                                    } else {
                                        row.cells + List(columns - row.cells.sumOf { it.span(columns) }) { null }
                                    }
                                val nextAfterRow =
                                    if (arrange && cells.any { it == null }) {
                                        // Rows partition the visible cells in order, including intentional gaps.
                                        items.getOrNull(index + 1)?.takeIf { it.section.id == item.section.id }
                                            ?.row?.cells?.firstOrNull()?.id
                                    } else {
                                        null
                                    }
                                cells.forEachIndexed { column, cell ->
                                    val next = nextAfterRow
                                    val cellKey =
                                        if (row.intentionalEmpty) {
                                            "${row.key}:$column"
                                        } else {
                                            cell?.id ?: "${row.key}:padding:$column"
                                        }
                                    val target =
                                        DropPosition(
                                            item.section.id,
                                            if (cell == null) next else cell.id,
                                            reserve = cell != null && cell.gameKey == null,
                                        )
                                    val game = cell?.gameKey?.let(byKey::get)
                                    val span = if (row.intentionalEmpty) 1 else cell?.span(columns) ?: 1
                                    val footprint = width * span + 4.dp * (span - 1)
                                    val lifted = cell != null && (dragging == cell.id || session.held == cell.id)
                                    val angle = if (turning == cellKey) turn.value else 0f
                                    val marked =
                                        when {
                                            dragging != null ->
                                                session.tabHover == null && hover != null && hitKey == cellKey
                                            session.held != null -> focused == cellKey
                                            else -> arrange && selected == cellKey
                                        }
                                    val editingActions =
                                        Modifier.semantics {
                                            if (arrange && cell != null) {
                                                customActions =
                                                    listOfNotNull(
                                                        if (cell.gameKey != null) {
                                                            CustomAccessibilityAction(
                                                                cell.facing.actionLabel(),
                                                            ) {
                                                                flip(cell)
                                                                true
                                                            }
                                                        } else {
                                                            null
                                                        },
                                                        CustomAccessibilityAction("Move earlier") {
                                                            onEdit { it.moveBy(cell.id, -1) }
                                                            true
                                                        },
                                                        CustomAccessibilityAction("Move later") {
                                                            onEdit { it.moveBy(cell.id, 1) }
                                                            true
                                                        },
                                                        CustomAccessibilityAction("Move to section") {
                                                            menu = item.section to cell
                                                            true
                                                        },
                                                        CustomAccessibilityAction("Move up") {
                                                            onEdit { it.moveBy(cell.id, -columns) }
                                                            true
                                                        },
                                                        CustomAccessibilityAction("Move down") {
                                                            onEdit { it.moveBy(cell.id, columns) }
                                                            true
                                                        },
                                                        CustomAccessibilityAction("Insert space before") {
                                                            onEdit { it.insertSpace(item.section.id, cell.id) }
                                                            true
                                                        },
                                                    )
                                            }
                                        }
                                    key(cellKey) {
                                        val focusRequester = remember(cell?.facing) { FocusRequester() }
                                        DisposableEffect(cellKey, focusRequester) {
                                            onDispose {
                                                if (focusRequests[cellKey] === focusRequester) {
                                                    focusRequests.remove(
                                                        cellKey,
                                                    )
                                                }
                                            }
                                        }
                                        DropSurface(cellKey, target, positions, enabled = arrange) {
                                            Box(
                                                Modifier.width(footprint).height(width * (340f / 94f))
                                                    .border(
                                                        if (marked) 3.dp else 0.dp,
                                                        if (marked) {
                                                            colors.focusOutline
                                                        } else {
                                                            androidx.compose.ui.graphics.Color.Transparent
                                                        },
                                                    )
                                                    .then(if (game == null) editingActions else Modifier),
                                            ) {
                                                if (game != null) {
                                                    DisposableEffect(game.id, focusRequester) {
                                                        onDispose {
                                                            if (geometry.shelfFocus[game.id] === focusRequester) {
                                                                geometry.shelfFocus.remove(game.id)
                                                            }
                                                        }
                                                    }
                                                    Box(
                                                        Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.BottomCenter,
                                                    ) {
                                                        ShelfCartridge(
                                                            game,
                                                            cell.facing,
                                                            width,
                                                            footprint,
                                                            {
                                                                if (arrange) {
                                                                    val held = session.held
                                                                    if (held != null) {
                                                                        place(held, propose(item.section, cell, target))
                                                                    } else if (layout.sections.size == 1) {
                                                                        selected = cell.id
                                                                    } else {
                                                                        menu = item.section to cell
                                                                    }
                                                                } else {
                                                                    onSelect(game)
                                                                }
                                                            },
                                                            Modifier
                                                                .focusRequester(focusRequester)
                                                                .then(controls(item.section, cell, cellKey, target))
                                                                .onGloballyPositioned {
                                                                    focusRequests[cell.id] = focusRequester
                                                                    geometry.shelfFocus[game.id] = focusRequester
                                                                }
                                                                .then(editingActions)
                                                                .alpha(
                                                                    if (lifted) 0.45f else 1f,
                                                                )
                                                                .graphicsLayer {
                                                                    rotationY = angle
                                                                    cameraDistance = 12f * density.density
                                                                },
                                                            artworkRevision = artworkRevision,
                                                            onLongClick = {
                                                                if (arrange) {
                                                                    if (session.held == null) {
                                                                        menu = item.section to cell
                                                                    }
                                                                } else {
                                                                    onLongClick(
                                                                        game,
                                                                    )
                                                                }
                                                            },
                                                        )
                                                        if (!arrange) {
                                                            gemRatings[game.cartridgeId]?.let { score ->
                                                                Text(
                                                                    "$score/10",
                                                                    modifier =
                                                                        Modifier.align(Alignment.BottomCenter)
                                                                            .background(colors.shelfBackboard)
                                                                            .padding(horizontal = 3.dp, vertical = 1.dp)
                                                                            .semantics {
                                                                                contentDescription =
                                                                                    "My GEMRating $score out of 10"
                                                                            },
                                                                    color = colors.sectionText,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                )
                                                            }
                                                        }
                                                        if (game.isFavorite) {
                                                            Icon(
                                                                imageVector = Icons.Filled.Favorite,
                                                                contentDescription = "Favourite",
                                                                modifier =
                                                                    Modifier.align(Alignment.TopStart)
                                                                        .padding(top = 8.dp, start = 4.dp)
                                                                        .size(12.dp),
                                                                tint = colors.interactionAccent,
                                                            )
                                                        }
                                                        if (game.cartridgeId in gripArcBadges) {
                                                            Text(
                                                                "ARC",
                                                                modifier =
                                                                    Modifier
                                                                        .align(Alignment.TopEnd)
                                                                        .padding(top = 4.dp, end = 4.dp)
                                                                        .background(colors.shelfBackboard)
                                                                        .padding(horizontal = 3.dp, vertical = 1.dp),
                                                                color = colors.sectionText,
                                                                fontSize = 8.sp,
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    val reserved = cell != null
                                                    Box(
                                                        Modifier.fillMaxSize().padding(
                                                            horizontal = 4.dp,
                                                        ).background(
                                                            if (reserved && arrange) {
                                                                colors.vacantCell
                                                            } else {
                                                                Color.Transparent
                                                            },
                                                        ).border(
                                                            if (reserved && arrange) 1.dp else 0.dp,
                                                            colors.sectionDivider,
                                                        ).semantics {
                                                            contentDescription =
                                                                if (reserved) {
                                                                    "Reserved empty shelf space"
                                                                } else {
                                                                    "Available shelf space"
                                                                }
                                                        },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (arrange) {
                                                            TextButton(
                                                                modifier =
                                                                    controls(
                                                                        item.section,
                                                                        cell,
                                                                        cellKey,
                                                                        target,
                                                                    ),
                                                                onClick = {
                                                                    val held = session.held
                                                                    if (held != null) {
                                                                        place(held, target)
                                                                    } else {
                                                                        if (cell != null) {
                                                                            onEdit { it.removeSpace(cell.id) }
                                                                        } else {
                                                                            onEdit {
                                                                                it.insertSpace(
                                                                                    item.section.id,
                                                                                    next,
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                            ) {
                                                                Text(
                                                                    if (reserved) {
                                                                        "−"
                                                                    } else {
                                                                        "+"
                                                                    },
                                                                    color =
                                                                        readableColor(
                                                                            colors.sectionText,
                                                                            listOf(
                                                                                if (reserved) {
                                                                                    colors.vacantCell
                                                                                } else {
                                                                                    colors.roomBackdrop
                                                                                },
                                                                            ),
                                                                            4.5f,
                                                                        ),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            ShelfRail(
                                lighting = layout.appearance.lighting,
                                rowIndex = item.ordinal,
                                appearance = layout.appearance,
                                highContrast = layout.appearance.highContrast,
                            )
                        }
                    }
                }
            }
            val dragged = dragging?.let { shown.findShelfCell(it) }
            dragged?.gameKey?.let(byKey::get)?.let { game ->
                val footprint = width * dragged.span(columns) + 4.dp * (dragged.span(columns) - 1)
                ShelfCartridge(
                    game,
                    dragged.facing,
                    width,
                    footprint,
                    {},
                    Modifier.offset {
                        IntOffset(
                            (
                                pointer.x - viewport.left -
                                    with(density) {
                                        footprint.toPx() / 2
                                    }
                            ).roundToInt(),
                            (pointer.y - viewport.top - with(density) { width.toPx() }).roundToInt(),
                        )
                    }.graphicsLayer {
                        alpha = 0.9f
                        shadowElevation = 16f
                        scaleX = 1.04f
                        scaleY = 1.04f
                    },
                    artworkRevision = artworkRevision,
                    registerGeometry = false,
                )
            }
        }
    }
    menu?.let { (section, cell) ->
        AlertDialog(onDismissRequest = {
            menu = null
        }, title = { Text(if (cell.gameKey == null) "Shelf space" else cell.titleHint) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (cell.gameKey != null && session.held == null) {
                    TextButton(onClick = {
                        menu = null
                        flip(cell)
                    }, enabled = turning == null) { Text(cell.facing.actionLabel()) }
                }
                sections.forEach {
                        target ->
                    TextButton(onClick = {
                        place(cell.id, DropPosition(target.id, null))
                        menu = null
                    }) { Text("Move to ${target.title}") }
                }
                TextButton(onClick = {
                    onEdit { it.moveBy(cell.id, -1) }
                    menu = null
                }) { Text("Move earlier") }
                TextButton(onClick = {
                    onEdit { it.moveBy(cell.id, 1) }
                    menu = null
                }) { Text("Move later") }
                TextButton(onClick = {
                    onEdit { it.insertSpace(section.id, cell.id) }
                    menu = null
                }) { Text("Insert space before") }
                if (cell.gameKey == null) {
                    TextButton(onClick = {
                        onEdit { it.removeSpace(cell.id) }
                        menu = null
                    }) { Text("Remove empty space") }
                }
            }
        }, confirmButton = { TextButton(onClick = { menu = null }) { Text("Done") } })
    }
}

@Composable
private fun DropSurface(
    key: String,
    target: DropPosition,
    positions: MutableMap<String, Pair<Rect, DropPosition>>,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Column { content() }
        return
    }
    DisposableEffect(key) { onDispose { positions.remove(key) } }
    Column(Modifier.onGloballyPositioned { positions[key] = it.boundsInRoot() to target }) { content() }
}

@Composable
fun ShelfRail(
    lighting: CartdeckLighting = CartdeckLighting(),
    highContrast: Boolean = false,
    rowIndex: Int = 0,
    appearance: ShelfAppearance = LocalShelfAppearance.current,
) {
    val colors = LocalShelfMaterials.current
    val thickness = Adjustment.Rail.read(appearance).dp
    val motion = railMotion(appearance)
    val style = remember(appearance) { MotionStyle(appearance) }
    val lower = Adjustment.Lower.read(appearance).takeIf { it != 0 } ?: style.rail
    val pulse =
        if ((style.rail != 1 || lower != 1) && lighting.active(CartdeckLighting.SHELF_RAIL, highContrast)) {
            studioClock(appearance)
        } else {
            null
        }
    Column(Modifier.fillMaxWidth().height(13.dp + thickness).graphicsLayer { shadowElevation = 6.dp.toPx() }) {
        Canvas(Modifier.fillMaxWidth().height(7.dp)) {
            drawRect(colors.shelfGroove)
            val track = Rect(0f, 5.dp.toPx(), size.width, size.height)
            drawRect(colors.edgeHighlight, topLeft = track.topLeft, size = track.size)
            if (lighting.active(CartdeckLighting.SHELF_RAIL, highContrast)) {
                val halo = Rect(0f, 2.dp.toPx(), size.width, size.height)
                drawNeonRail(track, halo, lighting, colors.interactionAccent, rowIndex)
                railShine(track, motion?.value, lighting)
                railCadence(style, lower, pulse, track, lighting, colors.interactionAccent, rowIndex)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(
                thickness,
            ).background(Brush.verticalGradient(listOf(colors.shelfDeck, colors.shelfLip))),
        )
        Box(Modifier.fillMaxWidth().height(6.dp).background(colors.shelfShadow))
    }
}

fun ShelfLayout.moveBy(
    cellId: String,
    delta: Int,
): ShelfLayout {
    val section = sections.first { it.cells.any { cell -> cell.id == cellId } }
    val index = section.cells.indexOfFirst { it.id == cellId }
    val target = (index + delta).coerceIn(0, section.cells.lastIndex)
    val before = if (target > index) section.cells.getOrNull(target + 1)?.id else section.cells[target].id
    return moveCell(cellId, section.id, before)
}

internal fun CartridgeFacing.actionLabel(): String = if (this == CartridgeFacing.SPINE) "Show front" else "Show spine"
