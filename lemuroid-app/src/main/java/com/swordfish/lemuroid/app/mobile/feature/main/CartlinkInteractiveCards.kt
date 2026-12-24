package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

internal val LocalCartlinkCardPreferences = compositionLocalOf<SharedPreferences?> { null }

internal data class CartlinkTrainerHost(val input: CartlinkRuntimeInput, val edition: String?)

internal val LocalCartlinkTrainerHost = compositionLocalOf<CartlinkTrainerHost?> { null }

/** Small per-profile/cartridge interaction store, bounded to 32 card revisions. */
internal object CartlinkCardState {
    fun key(
        provider: String,
        card: CartlinkCard,
        raw: String,
    ): String =
        MessageDigest.getInstance("SHA-256").digest("$provider:${card.id}:$raw".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun load(store: SharedPreferences?): JSONObject =
        runCatching {
            val raw = store?.getString("interactive", "{}") ?: "{}"
            require(raw.length <= 32_768)
            JSONObject(raw)
        }.getOrDefault(JSONObject())

    fun read(
        store: SharedPreferences?,
        key: String,
    ): String? = load(store).optString(key).takeIf { it.isNotEmpty() && it.length <= 2048 }

    fun write(
        store: SharedPreferences?,
        key: String,
        value: String,
    ) {
        if (store == null || value.length > 2048) return
        val obj = load(store)
        obj.remove(key)
        while (obj.length() >= 32) obj.remove(obj.keys().next())
        obj.put(key, value)
        val raw = obj.toString()
        if (raw.length <= 32_768) store.edit().putString("interactive", raw).apply()
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CartlinkInteractiveBody(reference: CartlinkReference) {
    val raw = reference.interactiveCard ?: return
    val card = remember(raw) { CartlinkCardContract.parse(raw) } ?: return
    val store = LocalCartlinkCardPreferences.current
    val mini = miniMode
    val glance = LocalGlance.current
    val stateKey = remember(reference.companionId, raw) { CartlinkCardState.key(reference.companionId, card, raw) }
    var saved by remember(store, stateKey) { mutableStateOf(CartlinkCardState.read(store, stateKey).orEmpty()) }

    fun update(value: String) {
        saved = value
        CartlinkCardState.write(store, stateKey, value)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (card) {
            is CartlinkCard.Panel -> PublicPanel(reference, card)
            is CartlinkCard.Combo -> {
                val host = LocalCartlinkTrainerHost.current
                val spar = rememberCartlinkSpar(store, stateKey)
                val plan =
                    card.trainer?.takeIf {
                        reference.companionId == CartlinkRegistry.FIGHTDEX_ID && host?.edition == it.edition
                    }
                var auto by remember(stateKey) { mutableStateOf(false) }
                var reverse by remember(stateKey) { mutableStateOf(false) }
                var capture by remember(stateKey) { mutableStateOf<String?>(null) }
                var bindings by remember(store, plan?.edition) {
                    mutableStateOf(plan?.let { CartlinkTrainerBindings.read(store, it.edition) }.orEmpty())
                }
                val step = saved.toIntOrNull()?.coerceIn(0, card.steps.size) ?: 0
                val ready = plan != null && plan.actions.all { it in bindings }
                LaunchedEffect(host, plan, auto, capture, reverse, bindings, stateKey) {
                    if (host == null || plan == null || (!auto && capture == null)) return@LaunchedEffect
                    val matcher = CartlinkTrainerMatcher(plan, bindings, reverse)
                    host.input.events.collect { event ->
                        val target = capture
                        if (target != null && event.port == 0 && event.kind == "button" &&
                            event.down == true && CartlinkTrainerMatcher.bindable(event.code)
                        ) {
                            bindings = bindings + (target to event.code)
                            CartlinkTrainerBindings.write(store, plan.edition, bindings)
                            capture = null
                        } else if (auto) {
                            val position = saved.toIntOrNull()?.coerceIn(0, card.steps.size) ?: 0
                            matcher.accept(event, position)?.let { next ->
                                update(next.toString())
                                when {
                                    next == 0 -> spar.emit(CartlinkSparEvent.INPUT_RESET)
                                    next == card.steps.size -> spar.emit(CartlinkSparEvent.SEQUENCE_MATCHED)
                                    next > position -> spar.emit(CartlinkSparEvent.STEP_MATCHED)
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
                if (LocalCartlinkInfo.current?.compact == true) {
                    val current = card.steps.getOrNull(step)
                    CartlinkInfoPanel(
                        reference,
                        listOf(
                            current?.let { it.input + " · " + it.note } ?: "Input sequence complete",
                            "Practice steps · $step/${card.steps.size}",
                        ),
                    )
                    if (!glance) {
                        Row {
                            MiniArrow(false, "Previous step") {
                                auto = false
                                capture = null
                                update((step - 1).coerceAtLeast(0).toString())
                            }
                            if (step < card.steps.size) {
                                MiniArrow(true, "Next step") {
                                    auto = false
                                    capture = null
                                    update((step + 1).toString())
                                }
                            } else {
                                ToolButton("Retry") {
                                    auto = false
                                    capture = null
                                    update("0")
                                }
                            }
                        }
                    }
                    return@Column
                }
                Text("Practice steps · $step/${card.steps.size}", style = MaterialTheme.typography.labelMedium)
                if (step < card.steps.size) {
                    Text(card.steps[step].input, style = MaterialTheme.typography.titleLarge)
                    if (card.steps[step].note.isNotBlank()) {
                        Text(card.steps[step].note, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Input sequence complete", style = MaterialTheme.typography.titleMedium)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            auto = false
                            capture = null
                            update((step - 1).coerceAtLeast(0).toString())
                            spar.emit(CartlinkSparEvent.MANUAL_ADVANCED)
                        },
                        enabled = step > 0,
                    ) { Text("Previous") }
                    TextButton(
                        onClick = {
                            auto = false
                            capture = null
                            update((step + 1).toString())
                            spar.emit(
                                if (step + 1 == card.steps.size) {
                                    CartlinkSparEvent.MANUAL_FINISHED
                                } else {
                                    CartlinkSparEvent.MANUAL_ADVANCED
                                },
                            )
                        },
                        enabled = step < card.steps.size,
                    ) { Text("Next") }
                    TextButton(onClick = {
                        auto = false
                        capture = null
                        update("0")
                        spar.emit(CartlinkSparEvent.RESTARTED)
                    }) { Text("Reset") }
                }
                if (plan != null) {
                    Text(
                        if (auto) "Live input practice · not confirmed hits" else "Manual practice guide",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row {
                        TextButton(
                            onClick = {
                                auto = !auto
                                capture = null
                                if (auto) update("0")
                            },
                            enabled = ready,
                        ) { Text(if (auto) "Manual" else "Start live") }
                        TextButton(onClick = {
                            reverse = !reverse
                            auto = false
                        }) { Text(if (reverse) "Facing left" else "Facing right") }
                    }
                    if (!auto) {
                        Text("Bind actions using gameplay buttons. Inputs still reach the game.")
                        if (plan.actions.any { it == "P" || it == "K" }) {
                            Text("P / K: bind one preferred punch or kick strength.")
                        }
                        plan.actions.forEach { action ->
                            val bound = bindings[action]?.let { android.view.KeyEvent.keyCodeToString(it) } ?: "Unbound"
                            TextButton(onClick = { capture = action }) {
                                Text(if (capture == action) "Press $action now" else "$action · $bound")
                            }
                        }
                    } else {
                        Text("Move the D-pad to establish direction. Set facing after side changes.")
                    }
                } else {
                    Text(
                        "Manual practice guide · no gameplay input capture",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (reference.companionId == CartlinkRegistry.FIGHTDEX_ID) CartlinkSparStrip(spar)
            }
            is CartlinkCard.Playlist -> CartlinkPlaylistBody(card, reference, store, stateKey, saved, ::update)
            is CartlinkCard.Checklist -> {
                val done = saved.split(",").filter { id -> card.entries.any { it.id == id } }.toSet()
                Text("${done.size}/${card.entries.size} complete", style = MaterialTheme.typography.labelMedium)
                if (mini) {
                    if (!glance) {
                        val nav = remember(store, stateKey) { store?.let { ToolStore(it, "layout.$stateKey.") } }
                        val index = nav?.get("objective")?.toIntOrNull()?.takeIf { it in card.entries.indices } ?: 0
                        val entry = card.entries[index]
                        ToolButton((if (entry.id in done)"✓ " else "○ ") + entry.label) {
                            update(
                                (if (entry.id in done)done - entry.id else done + entry.id).sorted().joinToString(","),
                            )
                        }
                        MiniNav(index, card.entries.size, "objective") { nav?.set("objective", it.toString()) }
                    }
                    return@Column
                }
                card.entries.forEach { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = entry.id in done, onCheckedChange = { checked ->
                            update((if (checked) done + entry.id else done - entry.id).sorted().joinToString(","))
                        })
                        Text(entry.label, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = { update("") }) { Text("Reset checklist") }
            }
            is CartlinkCard.MapCard -> {
                val selected = card.markers.firstOrNull { it.id == saved } ?: card.markers.first()
                if (mini) {
                    Text(card.region)
                    Text(selected.label)
                    if (!glance) {
                        MiniNav(card.markers.indexOf(selected), card.markers.size, "waypoint") {
                            update(card.markers[it].id)
                        }
                    }
                    return@Column
                }
                val accent = MaterialTheme.colorScheme.primary
                val ink = MaterialTheme.colorScheme.onSurfaceVariant
                val surface = MaterialTheme.colorScheme.surfaceVariant
                Text(card.region, style = MaterialTheme.typography.labelMedium)
                Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                    drawRect(surface)
                    for (i in 1..3) {
                        val f = i / 4f
                        drawLine(
                            ink.copy(alpha = 0.18f),
                            Offset(size.width * f, 0f),
                            Offset(size.width * f, size.height),
                        )
                        drawLine(
                            ink.copy(alpha = 0.18f),
                            Offset(0f, size.height * f),
                            Offset(size.width, size.height * f),
                        )
                    }
                    val inset = 8.dp.toPx()
                    card.markers.forEach { marker ->
                        val x = inset + marker.x.toFloat() * (size.width - 2 * inset).coerceAtLeast(0f)
                        val y = inset + marker.y.toFloat() * (size.height - 2 * inset).coerceAtLeast(0f)
                        drawCircle(
                            if (marker.id == selected.id) accent else ink,
                            if (marker.id == selected.id) 6.dp.toPx() else 3.dp.toPx(),
                            Offset(x, y),
                        )
                    }
                }
                Text("Destination: ${selected.label}", style = MaterialTheme.typography.bodyMedium)
                Text("Schematic coordinates · not live player position", style = MaterialTheme.typography.labelSmall)
                Row {
                    TextButton(onClick = {
                        val i = card.markers.indexOf(selected)
                        update(card.markers[(i + card.markers.size - 1) % card.markers.size].id)
                    }) { Text("Previous") }
                    TextButton(onClick = {
                        val i = card.markers.indexOf(selected)
                        update(card.markers[(i + 1) % card.markers.size].id)
                    }) { Text("Next destination") }
                }
            }
            is CartlinkCard.Progress -> {
                val count = saved.toIntOrNull()?.coerceIn(0, card.target) ?: card.initial
                Text("${card.label}: $count/${card.target}", style = MaterialTheme.typography.labelMedium)
                val accent = MaterialTheme.colorScheme.primary
                val surface = MaterialTheme.colorScheme.surfaceVariant
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    drawRect(surface)
                    drawRect(accent, size = Size(size.width * count.toFloat() / card.target, size.height))
                }
                if (glance)return@Column
                Row {
                    TextButton(onClick = { update((count - 1).toString()) }, enabled = count > 0) { Text("−1") }
                    TextButton(
                        onClick = { update((count + 1).toString()) },
                        enabled = count < card.target,
                    ) { Text("+1") }
                    if (!mini) TextButton(onClick = { update(card.initial.toString()) }) { Text("Reset") }
                }
            }
            is CartlinkCard.Calculator -> {
                val parts = saved.split("|")
                val left = parts.getOrNull(0)?.takeIf { parts.size == 2 } ?: card.initialLeft.toString()
                val right = parts.getOrNull(1)?.takeIf { parts.size == 2 } ?: card.initialRight.toString()
                val operation =
                    when (card.operation) {
                        "add" -> "+"
                        "subtract" -> "−"
                        "multiply" -> "×"
                        "divide" -> "÷"
                        else -> "% of (right percent of left)"
                    }
                if (mini) {
                    if (!glance) MiniOperands(left, right, operation) { a, b -> update("$a|$b") }
                } else {
                    Text(operation, style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = left,
                        onValueChange = { update(it.filter { c -> c in "0123456789.-" }.take(20) + "|" + right) },
                        label = { Text(card.left) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = right,
                        onValueChange = { update(left + "|" + it.filter { c -> c in "0123456789.-" }.take(20)) },
                        label = { Text(card.right) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                val result =
                    left.toDoubleOrNull()?.let { a ->
                        right.toDoubleOrNull()?.let { b -> CartlinkCardContract.calculate(card.operation, a, b) }
                    }
                val resultText =
                    if (result == null) {
                        "Enter valid numbers"
                    } else {
                        val formatted = String.format(Locale.ROOT, "%.4f", result).trimEnd('0').trimEnd('.')
                        "$formatted ${card.unit}"
                    }
                Text(
                    resultText,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!mini) TextButton(onClick = { update("") }) { Text("Reset") }
            }
            is CartlinkCard.Comparison -> {
                val max = card.values.maxOf { kotlin.math.abs(it.value) }.coerceAtLeast(1.0)
                val accent = MaterialTheme.colorScheme.primary
                val surface = MaterialTheme.colorScheme.surfaceVariant
                val sorted = if (saved == "rank") card.values.sortedByDescending { it.value } else card.values
                if (mini) {
                    sorted.take(2).forEach { Text("${it.label} · ${it.value} ${card.unit}") }
                    return@Column
                }
                sorted.forEach { row ->
                    Text("${row.label}: ${row.value} ${card.unit}", style = MaterialTheme.typography.bodySmall)
                    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        drawRect(surface)
                        drawRect(
                            accent,
                            size = Size(size.width * (kotlin.math.abs(row.value) / max).toFloat(), size.height),
                        )
                    }
                }
                Text("Bar length represents magnitude", style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = { update(if (saved == "rank") "" else "rank") }) {
                    Text(if (saved == "rank") "Original order" else "Sort highest first")
                }
            }
        }
    }
}
