package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject

internal object PublicTools {
    private val range = setOf("initial", "min", "max", "step", "down", "target", "unit")
    private val choices =
        mapOf(
            "stopwatch" to emptySet(), "countdown" to setOf("presets"),
            "split" to setOf("points"), "lap" to emptySet(), "sector" to setOf("points"),
            "counter" to range, "health" to range, "resource" to range,
            "score" to range + "players", "turn" to setOf("players"),
            "status" to setOf("turns", "targetName"), "notes" to emptySet(),
            "dice" to setOf("sides", "count", "modifier"), "checklist" to setOf("points"),
            "calculator" to setOf("operation", "unit"),
        )
    private val common = setOf("id", "type", "label", "revision", "scope", "collapsed", "reset")
    private val slug = Regex("[a-z0-9][a-z0-9-]{0,63}")

    fun declarations(o: JSONObject): Set<String> {
        if (!o.has("instruments")) return emptySet()
        val a = o.getJSONArray("instruments")
        require(a.length() in 1..choices.size)
        return List(a.length()) { a.get(it) as String }.toSet().also {
            require(it.size == a.length() && choices.keys.containsAll(it))
        }
    }

    fun plain(
        v: Any,
        n: Int,
    ): String {
        require(v is String && v.isNotBlank() && v.length <= n)
        require(v.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
        return v
    }

    private fun integer(
        v: Any,
        min: Int,
        max: Int,
    ): Int {
        require(v is Number && v.toDouble() == v.toInt().toDouble() && v.toInt() in min..max)
        return v.toInt()
    }

    fun parse(o: JSONObject): CartlinkCard.Panel {
        require(o.keys().asSequence().toSet() == setOf("kind", "id", "tools"))
        val a = o.getJSONArray("tools")
        require(a.length() in 1..8)
        val tools =
            List(a.length()) { i ->
                val x = a.getJSONObject(i)
                val type = x.get("type") as String
                val allowed = common + choices.getValue(type)
                require(x.keys().asSequence().all { it in allowed })
                require(slug.matches(x.get("id") as String))
                plain(x.get("label"), 40)
                if (x.has("scope")) require(x.get("scope") == "cartridge")
                if (x.has("revision")) integer(x.get("revision"), 1, 9999)
                if (x.has("reset")) require(x.get("reset") in setOf("initial", "confirm"))
                if (x.has("collapsed")) require(x.get("collapsed") is Boolean)
                if (x.has("unit")) plain(x.get("unit"), 16)
                if ("initial" in allowed) {
                    val min = integer(x.get("min"), -1000000, 1000000)
                    val max = integer(x.get("max"), min, 1000000)
                    require(min < max)
                    integer(x.get("initial"), min, max)
                    integer(x.get("step"), 1, 1000000)
                    if (x.has("down")) integer(x.get("down"), 1, 1000000)
                    if (x.has("target")) integer(x.get("target"), min, max)
                }
                if ("points" in allowed || "players" in allowed) {
                    val players = "players" in allowed
                    val entries = x.getJSONArray(if (players) "players" else "points")
                    require(entries.length() in if (players)2..4 else 1..16)
                    repeat(entries.length()) { plain(entries.get(it), if (players)24 else 64) }
                }
                when (type) {
                    "countdown" -> {
                        val p = x.getJSONArray("presets")
                        require(p.length() in 1..6)
                        repeat(p.length()) { integer(p.get(it), 1, 86400) }
                    }
                    "dice" -> {
                        integer(x.get("sides"), 2, 1000)
                        integer(x.get("count"), 1, 20)
                        integer(x.get("modifier"), -10000, 10000)
                    }
                    "status" -> {
                        integer(x.get("turns"), 1, 9999)
                        plain(x.get("targetName"), 32)
                    }
                    "calculator" ->
                        require(
                            x.get("operation") in setOf("add", "subtract", "multiply", "divide", "percent"),
                        )
                }
                x
            }
        require(tools.distinctBy { it.getString("id") }.size == tools.size)
        return CartlinkCard.Panel(o.get("id") as String, tools)
    }

    fun store(context: Context) = context.getSharedPreferences("cartlink-public-grants-v1", 0)

    fun grant(
        context: Context,
        id: String,
        declared: Set<String>,
        approved: Set<String>,
    ) {
        require(CartlinkPackStore.allowed(context) && declared.containsAll(approved))
        check(store(context).edit().putStringSet(id, approved.toSet()).commit())
    }

    fun approved(
        context: Context,
        id: String,
        declared: Set<String>,
    ) = if (CartlinkPackStore.allowed(context)) {
        declared.intersect(store(context).getStringSet(id, emptySet()).orEmpty())
    } else {
        emptySet<String>()
    }

    fun key(
        provider: String,
        panel: CartlinkCard.Panel,
        x: JSONObject,
    ): String {
        val keys = x.keys().asSequence().filter { it != "collapsed" && it != "label" }.sorted()
        val stable = keys.joinToString { it + ":" + JSONObject.quote(x.get(it).toString()) }
        return "public." + CartlinkCardState.key(provider, panel, stable) + "."
    }
}

private fun JSONObject.labels(k: String): List<String> {
    val a = getJSONArray(k)
    return List(a.length()) { a.getString(it) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PublicPanel(
    reference: CartlinkReference,
    panel: CartlinkCard.Panel,
) {
    val context = LocalContext.current
    val prefs = LocalCartlinkCardPreferences.current ?: return
    val provider = reference.companionId
    val registry = PublicTools.store(context)
    var epoch by remember { mutableStateOf(0) }
    DisposableEffect(registry, provider) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == provider) epoch++ }
        registry.registerOnSharedPreferenceChangeListener(listener)
        onDispose { registry.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val approved =
        remember(context, reference, epoch) {
            val pack = CartlinkPackStore.find(context, provider)
            if (pack != null) {
                val row = pack.records.find { it.id == reference.packRecordId }
                if (pack.provider == reference.toolOrigin && row?.interactiveCard == reference.interactiveCard) {
                    pack.approved
                } else {
                    emptySet()
                }
            } else {
                val spec = CartlinkWebStore.find(context, provider)?.spec()
                if (spec?.trustedOrigin == reference.toolOrigin) spec?.publicTools.orEmpty() else emptySet()
            }
        }
    if (!approved.containsAll(panel.types)) {
        Text("Approval required in CARTLINK management")
        return
    }
    val identity = provider + "." + reference.toolOrigin
    val layout = remember(prefs, identity, panel.id) { ToolStore(prefs, "layout.$identity.${panel.id}.") }
    if (layout.full) Text("Panel storage full. Reset unused instruments.")
    val tools = panel.tools.associateBy { it.getString("id") }
    val order = (layout["order"].split(",").filter { it in tools } + tools.keys).distinct()
    var edit by remember { mutableStateOf(false) }
    ToolButton(if (edit) "Done" else "Arrange instruments") { edit = !edit }
    order.forEachIndexed { i, id ->
        val x = tools.getValue(id)
        val k = PublicTools.key(identity, panel, x)
        val s = remember(prefs, k) { ToolStore(prefs, k) }
        val hidden = layout["hide$id"] == "yes"
        val closed = layout["fold$id"].ifEmpty { if (x.optBoolean("collapsed")) "yes" else "no" } == "yes"

        fun move(delta: Int) {
            val j = i + delta
            if (j in order.indices) {
                layout["order"] =
                    order.toMutableList().apply {
                        removeAt(i)
                        add(j, id)
                    }.joinToString(",")
            }
        }
        if (edit || !hidden) {
            key(k) {
                val name = x.getString("label")
                ToolButton((if (closed) "▸ " else "▾ ") + name) {
                    layout["fold$id"] = if (closed) "no" else "yes"
                }
                if (edit) {
                    FlowRow {
                        ToolButton(if (hidden) "Restore" else "Remove") { layout.toggle("hide$id") }
                        if (i > 0) ToolButton("Earlier") { move(-1) }
                        if (i < order.lastIndex) ToolButton("Later") { move(1) }
                    }
                }
                if (!closed && !hidden) {
                    PublicInstrument(x, s)
                    if (s.full) Text("Instrument storage full. Reset unused instruments.")
                    var confirm by remember { mutableStateOf(false) }
                    ToolButton(if (confirm) "Confirm reset" else "Reset $name") {
                        if (x.optString("reset") == "confirm" && !confirm) {
                            confirm = true
                        } else {
                            s.clearInstrument()
                            confirm = false
                        }
                    }
                    if (confirm) ToolButton("Cancel") { confirm = false }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PublicInstrument(
    x: JSONObject,
    s: ToolStore,
) {
    val type = x.getString("type")
    val label = x.getString("label")
    when (type) {
        "counter", "resource", "health", "score" -> {
            val names = if (type == "score") x.labels("players") else listOf(label)
            val values = names.indices.map { s["v$it"].toIntOrNull() ?: x.getInt("initial") }
            names.forEachIndexed { i, name ->
                val v = values[i]
                val step = x.getInt("step")
                val down = x.optInt("down", step)
                val unit = x.optString("unit")
                val target = if (x.has("target")) " / " + x.getInt("target") else ""
                Text("$name · $v$target $unit".trim())

                fun change(delta: Int) {
                    s["last$i"] = v.toString()
                    s["v$i"] = (v + delta).coerceIn(x.getInt("min"), x.getInt("max")).toString()
                }
                FlowRow {
                    ToolButton("−$down") { change(-down) }
                    ToolButton("+$step") { change(step) }
                    if (s["last$i"].isNotEmpty()) {
                        ToolButton("Undo") {
                            s["v$i"] = s["last$i"]
                            s["last$i"] = ""
                        }
                    }
                }
            }
            if (type == "score") {
                val best = values.maxOrNull()
                Text("Leading · " + names.filterIndexed { i, _ -> values[i] == best }.joinToString())
                val round = s["round"].toIntOrNull() ?: 1
                ToolButton("Next round · $round") { s["round"] = (round + 1).coerceAtMost(1000000).toString() }
            }
        }
        "turn", "status" -> {
            val status = type == "status"
            val v = s["value"].toIntOrNull() ?: if (status) x.getInt("turns") else 1
            if (status) {
                Text(x.getString("targetName") + if (v == 0) " · Expired" else " · $v turns")
            } else {
                val players = x.labels("players")
                Text("Turn $v · Round ${1 + (v - 1) / players.size} · " + players[(v - 1) % players.size])
            }
            FlowRow {
                ToolButton(if (status) "Advance effect" else "Previous") {
                    s["value"] = (v - 1).coerceAtLeast(if (status)0 else 1).toString()
                }
                ToolButton(
                    if (status) "Extend" else "Next turn",
                ) { s["value"] = (v + 1).coerceAtMost(1000000).toString() }
            }
        }
        "notes" -> OutlinedTextField(s["text"], { s["text"] = it.take(600) }, label = { Text("Personal notes") })
        "dice" -> {
            ToolButton("Roll") {
                val rolls = List(x.getInt("count")) { (1..x.getInt("sides")).random() }
                val mod = x.getInt("modifier")
                s["result"] = "$rolls + ($mod) = ${rolls.sum() + mod}"
            }
            Text(s["result"])
        }
        "checklist" ->
            x.labels("points").forEachIndexed { i, line ->
                ToolButton((if (s["point$i"] == "yes") "✓ " else "○ ") + line) { s.toggle("point$i") }
            }
        "calculator" -> {
            val op = x.getString("operation")
            val unit = x.optString("unit")
            for (k in listOf("Left", "Right")) OutlinedTextField(s[k], { s[k] = it.take(16) }, label = { Text(k) })
            val a = s["Left"].toDoubleOrNull()
            val b = s["Right"].toDoubleOrNull()
            if (a != null && b != null) {
                Text(CartlinkCardContract.calculate(op, a, b)?.let { "$it $unit" } ?: "Check values")
            }
        }
        "stopwatch" -> SimpleClock(s, ToolV1.STOPWATCH, publicMode = true)
        "countdown" -> {
            val presets = x.getJSONArray("presets")
            if (!ToolClock.read(s["COUNTDOWN"]).running) {
                FlowRow {
                    repeat(presets.length()) {
                        val sec = presets.getInt(it)
                        ToolButton("$sec s") {
                            s["seconds"] = sec.toString()
                            s["COUNTDOWN"] = ""
                        }
                    }
                }
            }
            SimpleClock(s, ToolV1.COUNTDOWN, publicMode = true, preset = presets.getInt(0))
        }
        else -> {
            val clock = ToolClock.read(s["clock"])
            val points = if (type == "lap") emptyList() else x.labels("points")
            val i = clock.marks.size
            val complete = if (points.isEmpty()) i >= 100 else i >= points.size
            ClockReadout(clock)

            fun applyClock(mark: Boolean) {
                val now = SystemClock.elapsedRealtime()
                val boot = System.currentTimeMillis() - now
                if (!clock.valid(now, boot)) return
                val result = if (mark) clock.mark(now) else clock.toggle(now, boot)
                s["clock"] =
                    if (mark && result.marks.size == (points.size.takeIf { it > 0 } ?: 100)) {
                        result.toggle(now, boot).encode()
                    } else {
                        result.encode()
                    }
            }
            if (!complete) {
                ToolButton(if (clock.running) "Pause" else "Start") { applyClock(false) }
                if (clock.running) ToolButton(points.getOrNull(i) ?: "Lap") { applyClock(true) }
            }
            val segments = clock.marks.mapIndexed { j, v -> v - (clock.marks.getOrNull(j - 1) ?: 0) }
            if (type == "lap" && i > 0) Text("Best · " + duration(segments.minOrNull()!!))
            segments.forEachIndexed { j, v ->
                Text((points.getOrNull(j) ?: "Lap ${j + 1}") + " · " + duration(v) + " / " + duration(clock.marks[j]))
            }
        }
    }
}
