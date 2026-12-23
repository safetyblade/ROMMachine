package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

internal class ToolStore(val prefs: SharedPreferences, val prefix: String) {
    private val values = mutableMapOf<String, androidx.compose.runtime.MutableState<String>>()

    private fun state(name: String) =
        values.getOrPut(name) {
            mutableStateOf(prefs.getString(prefix + name, "").orEmpty())
        }

    operator fun get(name: String) = state(name).value

    var full by mutableStateOf(false)
        private set

    operator fun set(
        name: String,
        value: String,
    ) {
        if ((prefix.startsWith("public.") || prefix.startsWith("layout.")) &&
            !prefs.contains(prefix + name) &&
            prefs.all.keys.count { it.startsWith("public.") || it.startsWith("layout.") } >= 1024
        ) {
            full = true
            return
        }
        full = false
        state(name).value = value
        prefs.edit().putString(prefix + name, value).apply()
    }

    fun finish(
        session: String,
        clock: String,
    ) {
        state("session").value = session
        state(clock).value = ""
        prefs.edit().putString(prefix + "session", session).remove(prefix + clock).apply()
    }

    fun clearInstrument() {
        full = false
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        values.values.forEach { it.value = "" }
        editor.apply()
    }

    fun toggle(name: String) {
        this[name] = if (this[name] == "yes") "" else "yes"
    }
}

internal fun duration(ms: Long) =
    String.format(
        Locale.ROOT,
        "%d:%02d.%03d",
        ms / 60000,
        ms / 1000 % 60,
        ms % 1000,
    )

@Composable
internal fun ToolButton(
    label: String,
    action: () -> Unit,
) {
    if (miniMode) {
        TextButton(
            onClick = action,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(3.dp),
            modifier = androidx.compose.ui.Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) { Text(label) }
    } else {
        TextButton(onClick = action) { Text(label) }
    }
}

@Composable
internal fun SplitRecordTools(
    card: CartlinkCard.Checklist,
    grants: Set<ToolV1>,
): Boolean {
    val context = LocalContext.current
    val prefs = LocalCartlinkCardPreferences.current ?: return false
    val tools =
        remember(grants) {
            val manifest =
                context.assets.open("cartlink/splitrecord/cartlink-tools.json").bufferedReader().use {
                    JSONObject(it.readText())
                }
            if (manifest.optInt("schemaVersion") != 1 || manifest.optString("provider") != "splitrecord") {
                return@remember emptyList<ToolV1>()
            }
            val names = manifest.getJSONArray("capabilities")
            val offered = (0 until names.length()).map { names.getString(it) }
            ToolV1.entries.filter { it in grants && it.name.lowercase() in offered }
        }
    if (tools.isEmpty()) return false
    val original =
        remember(card.id) {
            val id = card.id.substringBefore("-route-")
            val games =
                context.assets.open("cartlink/splitrecord/reference-v1.json").bufferedReader().use {
                    JSONObject(it.readText()).getJSONArray("games")
                }
            (0 until games.length()).map { games.getJSONObject(it) }
                .find { it.getString("id") == id }?.let(ToolRoute::fromReference)
        } ?: return false
    val base = remember(prefs, original) { ToolStore(prefs, original.key) }
    val selected = base["selected"]
    val route =
        remember(selected, original) {
            if (selected.isEmpty()) original else ToolRoute.imported(JSONObject(selected))
        }
    key(prefs, route.id) {
        val store = remember { ToolStore(prefs, route.key) }
        ToolPanel(route, store, base, tools)
    }
    return true
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ToolPanel(
    route: ToolRoute,
    store: ToolStore,
    base: ToolStore,
    tools: List<ToolV1>,
) {
    val host = LocalCartlinkTrainerHost.current
    val context = LocalContext.current
    var setup by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val saved = store["session"]
    val data =
        remember(saved) {
            (if (saved.isEmpty()) route.session() else JSONObject(saved)).getJSONObject("data")
        }
    val pb = remember(data) { route.best(data) }
    val clock = remember(store["SPLIT"]) { ToolClock.read(store["SPLIT"]) }
    val current = clock.marks.size.coerceAtMost(route.points.lastIndex)
    val practice = store["index"].toIntOrNull()?.coerceIn(route.points.indices) ?: 0
    val defaults = setOf(ToolV1.SPLIT, ToolV1.CHECKPOINT)

    fun pinned(tool: ToolV1) = tool in tools && store["pin.$tool"].ifEmpty { (tool in defaults).toString() } == "true"

    fun step(
        tool: ToolV1,
        finish: Boolean = false,
    ) {
        val now = SystemClock.elapsedRealtime()
        val boot = System.currentTimeMillis() - now
        val timer = ToolClock.read(store[tool.name])
        if (!timer.valid(now, boot)) {
            status = "Clock interrupted. Reset before continuing."
            return
        }
        if (!timer.running) {
            store[tool.name] = timer.toggle(now, boot).encode()
            return
        }
        val next = timer.mark(now)
        if (next == timer) return
        if (finish || tool == ToolV1.PRACTICE || next.marks.size == route.points.size) {
            val envelope = store["session"].takeIf(String::isNotEmpty)?.let(::JSONObject) ?: route.session()
            route.submit(envelope, next, practice.takeIf { tool == ToolV1.PRACTICE })
            store.finish(envelope.toString(), tool.name)
            status = "Saved " + duration(next.marks.last())
        } else {
            store[tool.name] = next.encode()
        }
    }

    val onPress by rememberUpdatedState(newValue = { step(ToolV1.SPLIT) })
    val binding = store["binding"]
    LaunchedEffect(host, capture, binding, pinned(ToolV1.SPLIT)) {
        if (host == null || !pinned(ToolV1.SPLIT) || (!capture && binding.isEmpty())) return@LaunchedEffect
        host.input.events.collect { event ->
            if (event.kind == "button" && event.port == 0 && event.down == true) {
                if (capture) {
                    store["binding"] = event.code.toString()
                    capture = false
                } else if (event.code.toString() == binding) {
                    onPress()
                }
            }
        }
    }

    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                status =
                    runCatching {
                        checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use {
                            it.write(saved.ifEmpty { route.session().toString() })
                        }
                        "Exported"
                    }.getOrDefault("Export failed")
            }
        }
    val load =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                status =
                    runCatching {
                        val raw =
                            checkNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use {
                                val text = StringBuilder()
                                val buf = CharArray(4096)
                                while (true) {
                                    val n = it.read(buf)
                                    if (n < 0) break
                                    require(text.length + n <= 1048576)
                                    text.append(buf, 0, n)
                                }
                                text.toString()
                            }
                        val other = ToolRoute.imported(JSONObject(raw))
                        val existing = store.prefs.getString(other.key + "session", null)
                        require(existing == null || existing == raw)
                        store.prefs.edit().putString(other.key + "session", raw).apply()
                        base["selected"] = raw
                        "Imported"
                    }.getOrDefault("Invalid or conflicting file")
            }
        }

    val map = remember { ToolStore(store.prefs, "map.v1.tide.") }
    Column {
        if (miniMode) {
            MiniPages(tools.filter(::pinned).map { it.name }, store) { id ->
                val tool = ToolV1.valueOf(id)
                Text(tool.label)
                when (tool) {
                    ToolV1.SPLIT, ToolV1.PRACTICE -> {
                        val timer = ToolClock.read(store[id])
                        Text(route.points[if (tool == ToolV1.SPLIT)current else practice])
                        ClockReadout(timer)
                        if (!LocalGlance.current) {
                            FlowRow {
                                ToolButton(
                                    if (!timer.running) {
                                        "Start"
                                    } else if (tool == ToolV1.SPLIT) {
                                        "Split"
                                    } else {
                                        "Finish"
                                    },
                                ) {
                                    step(tool)
                                }
                                if (timer.marks.isNotEmpty()) {
                                    ToolButton("Undo") {
                                        store[id] = timer.copy(marks = timer.marks.dropLast(1)).encode()
                                    }
                                }
                            }
                        }
                    }
                    ToolV1.MAP, ToolV1.MARKER -> ToolMap(map, tool == ToolV1.MARKER)
                    ToolV1.CHECKPOINT -> Text(route.points[current])
                    ToolV1.SEGMENT -> ClockReadout(clock, clock.marks.lastOrNull() ?: 0)
                    ToolV1.COUNTDOWN, ToolV1.STOPWATCH, ToolV1.LAP, ToolV1.SECTOR -> SimpleClock(store, tool)
                    else -> Text(route.title + " · More for details")
                }
            }
            return@Column
        }
        Text(route.title + " · " + route.category)
        ToolButton(if (setup) "Done" else "Pin tools") { setup = !setup }
        if (setup) {
            FlowRow {
                tools.forEach { tool ->
                    ToolButton((if (pinned(tool)) "✓ " else "+ ") + tool.label) {
                        store["pin.$tool"] = (!pinned(tool)).toString()
                    }
                }
            }
            if (host != null) {
                Text("Optional split button also reaches gameplay.")
                ToolButton(if (capture) "Cancel capture" else "Bind start / split $binding") { capture = !capture }
                ToolButton("Unbind") {
                    capture = false
                    store["binding"] = ""
                }
            }
        }
        if (status.isNotEmpty()) Text(status)
        tools.filter(::pinned).forEach { tool ->
            key(tool) {
                val collapsed = store["hide.$tool"] == "yes"
                FlowRow {
                    ToolButton((if (collapsed) "+ " else "− ") + tool.label) { store.toggle("hide.$tool") }
                    ToolButton("Unpin") { store["pin.$tool"] = "false" }
                }
                if (!collapsed) {
                    when (tool) {
                        ToolV1.SPLIT, ToolV1.PRACTICE -> {
                            val timer = ToolClock.read(store[tool.name])
                            if (tool == ToolV1.PRACTICE) {
                                Text(route.points[practice])
                                if (!timer.running) {
                                    ToolButton("Next segment") {
                                        store["index"] = ((practice + 1) % route.points.size).toString()
                                    }
                                }
                            }
                            ClockReadout(timer)
                            Text("RTA · continues during pause")
                            FlowRow {
                                ToolButton(
                                    if (!timer.running) {
                                        "Start"
                                    } else if (tool == ToolV1.SPLIT) {
                                        "Split"
                                    } else {
                                        "Stop"
                                    },
                                ) {
                                    step(tool)
                                }
                                if (timer.running && tool == ToolV1.SPLIT) {
                                    ToolButton("Finish") { step(tool, true) }
                                    ToolButton("Undo") {
                                        store[tool.name] = timer.copy(marks = timer.marks.dropLast(1)).encode()
                                    }
                                }
                                ToolButton("Reset") { store[tool.name] = "" }
                            }
                        }
                        ToolV1.CHECKPOINT -> {
                            Text(route.points[current])
                            route.points.getOrNull(current + 1)?.let { Text("Next · $it") }
                        }
                        ToolV1.SEGMENT -> ClockReadout(clock, clock.marks.lastOrNull() ?: 0)
                        ToolV1.SPLITS ->
                            clock.marks.forEachIndexed {
                                    i,
                                    ms,
                                ->
                                Text(route.points[i] + " " + duration(ms))
                            }
                        ToolV1.PB -> Text(pb?.let { duration(it.getLong("timeMs")) } ?: "No RTA best")
                        ToolV1.DELTA -> {
                            val part = pb?.optJSONArray("splits")?.optJSONObject(current - 1)
                            if (part != null && current > 0 && part.optString("name") == route.points[current - 1]) {
                                Text((clock.marks.last() - part.getLong("cumulativeMs")).toString() + " ms")
                            } else {
                                Text("No matching split")
                            }
                        }
                        ToolV1.INSTRUCTIONS -> {
                            Text(route.guide.ifBlank { "Source checkpoint order" })
                            route.points.forEachIndexed { i, point -> Text("${i + 1} · $point") }
                        }
                        ToolV1.CHECKLIST ->
                            route.points.forEachIndexed { i, point ->
                                ToolButton(
                                    (if (store["done$i"] == "yes") "✓ " else "○ ") + point,
                                ) { store.toggle("done$i") }
                            }
                        ToolV1.NOTES ->
                            OutlinedTextField(
                                value = store["notes"],
                                onValueChange = { store["notes"] = it.take(2048) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        ToolV1.SUMMARY -> {
                            val runs = data.getJSONArray("runs")
                            Text("${runs.length()} runs · ${data.getJSONArray("attempts").length()} attempts")
                            runs.optJSONObject(
                                runs.length() - 1,
                            )?.let { Text("Last · " + duration(it.getLong("timeMs"))) }
                        }
                        ToolV1.SESSION -> {
                            Text("Local files · no sync")
                            ToolButton("Export") { export.launch("splitrecord.json") }
                            ToolButton("Import") { load.launch(arrayOf("application/json")) }
                            if (base["selected"].isNotEmpty()) ToolButton("Original route") { base["selected"] = "" }
                        }
                        ToolV1.MAP, ToolV1.MARKER -> {
                            ToolMap(map, tool == ToolV1.MARKER)
                        }
                        ToolV1.COUNTER, ToolV1.SCORE -> {
                            Counter(store, tool.name)
                            if (tool == ToolV1.SCORE) Counter(store, "Opponent")
                        }
                        else -> SimpleClock(store, tool)
                    }
                }
            }
        }
    }
}

@Composable
private fun Counter(
    store: ToolStore,
    name: String,
) {
    val number = store[name].toIntOrNull() ?: 0
    Text("$name · $number")
    ToolButton("−1") { store[name] = (number - 1).toString() }
    ToolButton("+1") { store[name] = (number + 1).toString() }
}

@Composable
internal fun ClockReadout(
    clock: ToolClock,
    subtract: Long = 0,
    limit: Long? = null,
) {
    var now by remember(clock) { mutableStateOf(SystemClock.elapsedRealtime()) }
    val glance = LocalGlance.current
    val mini = miniMode
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(clock, limit, glance, mini, owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            now = SystemClock.elapsedRealtime()
            while (clock.running && (limit == null || clock.time(now) < limit)) {
                delay(
                    if (glance) {
                        500L
                    } else if (mini) {
                        200L
                    } else {
                        100L
                    },
                )
                now = SystemClock.elapsedRealtime()
                if (!clock.valid(now, System.currentTimeMillis() - now)) break
            }
        }
    }
    val ms = clock.time(now) - subtract
    val valid = clock.valid(now, System.currentTimeMillis() - SystemClock.elapsedRealtime())
    Text(
        if (valid && limit != null && ms >= limit) {
            "Time up!"
        } else if (valid) {
            duration(if (limit == null) ms else (limit - ms).coerceAtLeast(0))
        } else {
            "Clock interrupted"
        },
        fontFamily = FontFamily.Monospace,
        fontSize = if (mini)17.sp else 22.sp,
        maxLines = 1,
    )
}

@Composable
internal fun SimpleClock(
    store: ToolStore,
    tool: ToolV1,
    publicMode: Boolean = false,
    preset: Int = 60,
) {
    val clock = ToolClock.read(store[tool.name])
    val limit = if (tool == ToolV1.COUNTDOWN) (store["seconds"].toLongOrNull() ?: preset.toLong()) * 1000 else null
    if (!miniMode && limit != null && !clock.running && !publicMode) {
        OutlinedTextField(
            store["seconds"],
            { value -> store["seconds"] = value.filter(Char::isDigit).take(6) },
            label = { Text("Seconds (60)") },
        )
    }
    ClockReadout(clock, limit = limit)
    if (LocalGlance.current) {
        Text(
            if (limit != null && clock.time(SystemClock.elapsedRealtime()) >= limit) {
                "Complete"
            } else if (clock.running) {
                "Running"
            } else if (clock.base > 0) {
                "Paused"
            } else {
                "Ready"
            },
        )
        return
    }
    if (miniMode) {
        androidx.compose.foundation.layout.Row {
            ToolButton(
                if (clock.running) {
                    "Pause"
                } else if (clock.base > 0) {
                    "Resume"
                } else {
                    "Start"
                },
            ) {
                val now = SystemClock.elapsedRealtime()
                val boot = System.currentTimeMillis() - now
                if (clock.valid(now, boot)) store[tool.name] = clock.toggle(now, boot).encode()
            }
            if (clock.running && (tool == ToolV1.LAP || tool == ToolV1.SECTOR)) {
                ToolButton(tool.label) {
                    if (clock.marks.size < 100)store[tool.name] = clock.mark(SystemClock.elapsedRealtime()).encode()
                }
            }
            MiniReset { store[tool.name] = "" }
        }
        return
    }
    ToolButton(if (clock.running) "Pause" else "Start") {
        val now = SystemClock.elapsedRealtime()
        val boot = System.currentTimeMillis() - now
        if (clock.valid(now, boot)) store[tool.name] = clock.toggle(now, boot).encode()
    }
    if (tool == ToolV1.LAP || tool == ToolV1.SECTOR || tool == ToolV1.STOPWATCH) {
        ToolButton("Mark") {
            val now = SystemClock.elapsedRealtime()
            if (!publicMode || clock.marks.size < 100 && clock.valid(now, System.currentTimeMillis() - now)) {
                store[tool.name] = clock.mark(now).encode()
            }
        }
        clock.marks.forEachIndexed { i, ms ->
            val last = clock.marks.getOrNull(i - 1) ?: 0
            if (tool == ToolV1.STOPWATCH) Text("Split " + duration(ms))
            Text("${i + 1} · " + duration(if (tool == ToolV1.LAP) ms else ms - last))
        }
    }
    if (!publicMode)ToolButton("Reset") { store[tool.name] = "" }
}
