package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal val LocalGlance = compositionLocalOf { false }
internal val LocalPanelHeight = compositionLocalOf { 240 }
internal val miniMode: Boolean @Composable get() = LocalCartlinkInfo.current?.compact == true

// A portrait card can host the same pager in its existing action row.
// Keep the visible page anchored by the existing workspace, including after rotation.
internal data class MiniPager(val store: ToolStore, val pages: List<List<String>>, val page: Int) {
    @Composable
    fun Controls() {
        MiniNav(page, pages.size, "instrument page") { store["miniAnchor"] = pages[it].first() }
    }
}

internal val LocalMiniPager = compositionLocalOf<MutableState<MiniPager?>?> { null }

internal object MiniLayout {
    fun inlinePager(
        width: Float,
        height: Float,
        fontScale: Float,
    ): Boolean = height > width && width >= 360f && fontScale <= 1.1f

    fun columns(
        width: Int,
        scale: Float,
        glance: Boolean,
    ) = ((width + 8) / ((if (glance) 138 else 168) * scale.coerceAtLeast(1f) + 8)).toInt().coerceAtLeast(1)

    fun pages(
        ids: List<String>,
        columns: Int,
        rows: Int,
        group: (String) -> String,
    ): List<List<String>> =
        ids.groupBy(group).values.flatMap { it.chunked(columns.coerceAtLeast(1) * rows.coerceAtLeast(1)) }

    fun label(x: JSONObject): String {
        val short = runCatching { PublicTools.plain(x.get("shortLabel"), 18) }.getOrNull() ?: x.getString("label")
        val icon =
            when (x.optString("icon")) {
                "time" -> "◷ "
                "health" -> "♥ "
                "score" -> "★ "
                "goal" -> "✓ "
                else -> ""
            }
        return icon + short
    }
}

@Composable
internal fun MiniNav(
    index: Int,
    count: Int,
    name: String,
    change: (Int) -> Unit,
) {
    if (count <= 1) return
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        fun move(delta: Int) = change((index + count + delta) % count)

        @Composable fun arrow(
            label: String,
            glyph: String,
            delta: Int,
        ) {
            TextButton(
                onClick = { move(delta) },
                modifier =
                    Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "$label $name" },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(glyph, style = MaterialTheme.typography.titleLarge)
            }
        }
        arrow("Previous", "‹", -1)
        Text("${index + 1}/$count", style = MaterialTheme.typography.labelMedium)
        arrow("Next", "›", 1)
    }
}

/** Keep a stable instrument anchor when a tablet or rotated window fits more columns. */
@Composable
internal fun MiniPages(
    ids: List<String>,
    layout: ToolStore,
    group: (String) -> String = { "" },
    show: @Composable (String) -> Unit,
) {
    if (ids.isEmpty()) {
        Text("Choose instruments in More")
        return
    }
    val glance = LocalGlance.current
    val scale = LocalDensity.current.fontScale
    val height = LocalPanelHeight.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = MiniLayout.columns(maxWidth.value.toInt(), scale, glance)
        val rows =
            if (columns == 1) {
                ((height - 112) / ((if (glance) 86 else 180) * scale)).toInt().coerceAtLeast(
                    1,
                )
            } else {
                1
            }
        val pages = MiniLayout.pages(ids, columns, rows, group)
        val page = pages.indexOfFirst { layout["miniAnchor"] in it }.coerceAtLeast(0)
        Column {
            for (line in pages[page].chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (id in line) key(id) { Column(Modifier.weight(1f)) { show(id) } }
                }
            }
            val pager = MiniPager(layout, pages, page)
            val header = LocalMiniPager.current
            if (header == null) {
                pager.Controls()
            } else {
                DisposableEffect(header, pager) {
                    header.value = pager
                    onDispose { if (header.value == pager)header.value = null }
                }
            }
        }
    }
}

@Composable
internal fun CompactPanel(
    identity: String,
    panel: CartlinkCard.Panel,
    layout: ToolStore,
    order: List<String>,
) {
    val tools = panel.tools.associateBy { it.getString("id") }
    val visible = order.filter { layout["hide$it"] != "yes" }
    MiniPages(visible, layout, { id ->
        layout["group$id"].ifEmpty {
            tools.getValue(id).optString("group").takeIf { it in setOf("A", "B", "C") } ?: "A"
        }
    }) { id ->
        val x = tools.getValue(id)
        val k = PublicTools.key(identity, panel, x)
        val store = remember(layout, k) { ToolStore(layout.prefs, k) }
        val folded = layout["fold$id"].ifEmpty { if (x.optBoolean("collapsed")) "yes" else "no" } == "yes"
        val glance =
            LocalGlance.current || folded ||
                layout["mode$id"].ifEmpty { x.optString("compact") } == "read"
        Text(
            MiniLayout.label(x),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        CompositionLocalProvider(LocalGlance provides glance) { PublicInstrument(x, store) }
        if (!LocalGlance.current && folded) ToolButton("Show controls") { layout["fold$id"] = "no" }
        if (store.full) Text("Instrument storage full")
    }
}

@Composable
internal fun MiniReset(reset: () -> Unit) {
    val confirm = remember { androidx.compose.runtime.mutableStateOf(false) }
    Row {
        ToolButton(if (confirm.value)"Confirm reset" else "Reset") {
            if (confirm.value) reset()
            confirm.value = !confirm.value
        }
        if (confirm.value) ToolButton("Cancel") { confirm.value = false }
    }
}

@Composable
internal fun MiniOperands(
    left: String,
    right: String,
    operation: String,
    update: (String, String) -> Unit,
) {
    val side = remember { androidx.compose.runtime.mutableStateOf(false) }
    val value = if (side.value)right else left

    fun add(delta: Int) {
        val n = (value.toDoubleOrNull() ?: 0.0) + delta
        if (!n.isFinite())return
        val text = n.toString().removeSuffix(".0")
        if (text.length <= 16) {
            if (side.value)update(left, text) else update(text, right)
        }
    }
    Text("${left.ifBlank{"0"}} $operation ${right.ifBlank{"0"}}")
    Row {
        ToolButton("−1") { add(-1) }
        ToolButton(if (side.value)"Right" else "Left") { side.value = !side.value }
        ToolButton("+1") { add(1) }
    }
}
