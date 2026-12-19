package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.SharedPreferences
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

/** Per-profile/cartridge mappings, shared between playlist cards of the same edition. */
internal object CartlinkTrainerBindings {
    private fun key(edition: String) = "trainer-bindings-v1-$edition"

    fun read(
        store: SharedPreferences?,
        edition: String,
    ): Map<String, Int> =
        runCatching {
            val raw = store?.getString(key(edition), "{}") ?: "{}"
            require(raw.length <= 512)
            val obj = JSONObject(raw)
            val actions = setOf("LP", "MP", "HP", "LK", "MK", "HK", "P", "K")
            obj.keys().asSequence().filter { it in actions }.mapNotNull {
                val code = obj.getInt(it)
                if (CartlinkTrainerMatcher.bindable(code)) it to code else null
            }.toMap()
        }.getOrDefault(emptyMap())

    fun write(
        store: SharedPreferences?,
        edition: String,
        bindings: Map<String, Int>,
    ) {
        store?.edit()?.putString(key(edition), JSONObject(bindings).toString())?.apply()
    }
}

internal fun soulcaliburCommand(raw: String): String =
    Regex("(?<![a-zA-Z])[12346789ABGK]+(?![a-zA-Z])").replace(raw) { token ->
        token.value.map { key ->
            when (key) {
                in '1'..'9' -> "↙↓↘←•→↖↑↗"[key - '1'].toString()
                else -> "[$key]"
            }
        }.joinToString(" ")
    }

@Composable
internal fun CartlinkPlaylistBody(
    card: CartlinkCard.Playlist,
    reference: CartlinkReference,
    store: SharedPreferences?,
    stateKey: String,
    saved: String,
    update: (String) -> Unit,
) {
    val host = LocalCartlinkTrainerHost.current
    val spar = rememberCartlinkSpar(store, stateKey)
    val progress = CartlinkPlaylistProgress.decode(saved, card)
    val entry = card.entries.getOrNull(progress.index)
    val plan =
        entry?.combo?.trainer?.takeIf {
            reference.companionId == CartlinkRegistry.FIGHTDEX_ID && host?.edition == card.edition
        }
    var step by remember(stateKey, progress.index) { mutableStateOf(0) }
    var auto by remember(stateKey) { mutableStateOf(false) }
    var reverse by remember(stateKey) { mutableStateOf(false) }
    var capture by remember(stateKey) { mutableStateOf<String?>(null) }
    var bindings by remember(store, card.edition) {
        mutableStateOf(CartlinkTrainerBindings.read(store, card.edition))
    }
    val ready = plan != null && plan.actions.all { it in bindings }
    val actions = card.entries.flatMap { it.combo.trainer?.actions.orEmpty() }.distinct()

    fun manual() {
        auto = false
        capture = null
        step = 0
    }

    LaunchedEffect(host, plan, auto, capture, reverse, bindings, stateKey, progress.index) {
        if (host == null || reference.companionId != CartlinkRegistry.FIGHTDEX_ID ||
            host.edition != card.edition || (!auto && capture == null)
        ) {
            return@LaunchedEffect
        }
        val matcher = plan?.let { CartlinkTrainerMatcher(it, bindings, reverse) }
        var current = progress
        host.input.events.collect { event ->
            val target = capture
            if (target != null && event.port == 0 && event.kind == "button" &&
                event.down == true && CartlinkTrainerMatcher.bindable(event.code)
            ) {
                bindings = bindings + (target to event.code)
                CartlinkTrainerBindings.write(store, card.edition, bindings)
                capture = null
            } else if (auto && matcher != null && ready && current.index == progress.index) {
                val next = matcher.accept(event, step) ?: return@collect
                if (next == entry?.combo?.steps?.size) {
                    val advanced = current.complete(card, true)
                    step = 0
                    matcher.nextRepetition()
                    update(advanced.encode())
                    current = advanced
                    when {
                        advanced.index == card.entries.size ->
                            spar.emit(CartlinkSparEvent.PLAYLIST_FINISHED, advanced.matched)
                        advanced.index != progress.index -> spar.emit(CartlinkSparEvent.ENTRY_ADVANCED)
                        else -> spar.emit(CartlinkSparEvent.REPETITION_MATCHED)
                    }
                    if (advanced.index != progress.index) {
                        val upcoming = card.entries.getOrNull(advanced.index)?.combo?.trainer
                        if (upcoming == null || upcoming.actions.any { it !in bindings }) auto = false
                    }
                } else {
                    step = next
                    spar.emit(if (next == 0) CartlinkSparEvent.INPUT_RESET else CartlinkSparEvent.STEP_MATCHED)
                }
            }
        }
    }
    // Browsing a previous move must never rewrite repetitions or credit an unplayed move.
    var viewed by remember(stateKey, progress.index) { mutableStateOf(progress.index) }
    val mini = LocalCartlinkInfo.current?.compact == true
    val current = card.entries.getOrNull(viewed)
    val sc2 = card.edition == "sc2"
    val fighter =
        current?.combo?.id?.takeIf { sc2 && it.startsWith("sc2-") }
            ?.removePrefix("sc2-")?.substringBefore("-")?.replaceFirstChar { it.uppercase() }
    if (fighter != null) {
        Text("$fighter · ${viewed + 1}/${card.entries.size}", style = MaterialTheme.typography.labelMedium)
    }
    if (!mini || LocalCartlinkInfo.current?.editing != true) {
        Row {
            TextButton(enabled = viewed > 0, onClick = {
                manual()
                viewed--
            }) { Text("Previous") }
            if (viewed != progress.index || mini) {
                TextButton(enabled = viewed < maxOf(progress.index, card.entries.lastIndex), onClick = {
                    manual()
                    viewed++
                }) { Text("Next") }
            }
            if (viewed != progress.index) {
                TextButton(onClick = { viewed = progress.index }) { Text("Return") }
            }
        }
    }

    fun symbols(input: String) = if (sc2) soulcaliburCommand(input) else input
    if (viewed != progress.index && current != null) {
        current.combo.steps.forEach {
            Text(symbols(it.input))
            Text(it.note.removeSuffix(" (${it.input})"))
        }
        return
    }
    if (mini) {
        val command = entry?.combo?.steps?.getOrNull(step)
        val details =
            buildList {
                if (entry != null && command != null) {
                    add(symbols(command.input) + " · " + command.note.removeSuffix(" (${command.input})"))
                    add(
                        "Entry ${progress.index + 1}/${card.entries.size} · " +
                            "Reps ${progress.repetitions}/${entry.target}",
                    )
                } else {
                    add("Playlist finished")
                }
                add("Matched ${progress.matched} · Manual ${progress.manual} · Skipped ${progress.skipped}")
            }
        CartlinkInfoPanel(reference, details)
        return
    }
    Text(
        "Playlist · ${progress.index.coerceAtMost(card.entries.size)}/${card.entries.size} entries",
        style = MaterialTheme.typography.labelMedium,
    )
    Text(
        "Matched ${progress.matched} · Manual ${progress.manual} · Skipped ${progress.skipped}",
        style = MaterialTheme.typography.labelSmall,
    )
    if (entry == null) {
        Text("Playlist finished", style = MaterialTheme.typography.titleMedium)
    } else {
        Text("Entry ${progress.index + 1} · Reps ${progress.repetitions}/${entry.target}")
        val command = entry.combo.steps[step.coerceIn(0, entry.combo.steps.lastIndex)]
        Text(symbols(command.input), style = MaterialTheme.typography.titleLarge)
        Text(command.note.removeSuffix(" (${command.input})"), style = MaterialTheme.typography.bodySmall)
        if (entry.combo.steps.size > 1) Text("Step ${step + 1}/${entry.combo.steps.size} · Input matching only")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                manual()
                val advanced = progress.skip(card)
                update(advanced.encode())
                if (advanced.index == card.entries.size) {
                    spar.emit(CartlinkSparEvent.PLAYLIST_FINISHED, advanced.matched)
                } else {
                    spar.emit(CartlinkSparEvent.SKIPPED)
                }
            }) { Text("Skip") }
            TextButton(onClick = {
                manual()
                spar.emit(CartlinkSparEvent.RESTARTED)
            }) { Text("Repeat") }
            TextButton(onClick = {
                auto = false
                capture = null
                if (step + 1 == entry.combo.steps.size) {
                    step = 0
                    val advanced = progress.complete(card, false)
                    update(advanced.encode())
                    if (advanced.index == card.entries.size) {
                        spar.emit(CartlinkSparEvent.PLAYLIST_FINISHED, advanced.matched)
                    } else {
                        spar.emit(CartlinkSparEvent.MANUAL_FINISHED)
                    }
                } else {
                    step++
                    spar.emit(CartlinkSparEvent.MANUAL_ADVANCED)
                }
            }) { Text("Next") }
        }
        if (plan != null) {
            Row {
                TextButton(
                    enabled = ready,
                    onClick = {
                        capture = null
                        step = 0
                        auto = !auto
                    },
                ) { Text(if (auto) "Manual" else "Start live") }
                TextButton(onClick = {
                    manual()
                    reverse = !reverse
                }) { Text(if (reverse) "Facing left" else "Facing right") }
            }
        } else {
            Text("Manual entry · automatic recognition unavailable")
        }
        if (!auto && host?.edition == card.edition) {
            actions.forEach { action ->
                val label = bindings[action]?.let { KeyEvent.keyCodeToString(it) } ?: "Unbound"
                TextButton(onClick = { capture = action }) {
                    Text(if (capture == action) "Press $action now" else "$action · $label")
                }
            }
        }
    }
    TextButton(onClick = {
        manual()
        update(CartlinkPlaylistProgress().encode())
        spar.emit(CartlinkSparEvent.RESTARTED)
    }) { Text("Restart playlist") }
    if (reference.companionId == CartlinkRegistry.FIGHTDEX_ID) CartlinkSparStrip(spar)
}
