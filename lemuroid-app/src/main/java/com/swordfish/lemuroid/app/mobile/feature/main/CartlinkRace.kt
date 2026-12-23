package com.swordfish.lemuroid.app.mobile.feature.main

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import kotlin.math.floor

internal val raceTools =
    mapOf(
        "Lap timer" to ToolV1.LAP,
        "Sector timer" to ToolV1.SECTOR,
        "Last lap" to ToolV1.LAP,
        "Best lap" to ToolV1.LAP,
        "Personal best" to ToolV1.PB,
        "Delta" to ToolV1.DELTA,
        "Lap counter" to ToolV1.COUNTER,
        "Countdown" to ToolV1.COUNTDOWN,
        "Fuel" to ToolV1.COUNTER,
        "Pit window" to ToolV1.COUNTER,
        "Pit plan" to ToolV1.CHECKLIST,
        "Tyres" to ToolV1.NOTES,
        "Position" to ToolV1.COUNTER,
        "Diagram" to ToolV1.MAP,
        "Point" to ToolV1.MARKER,
        "Vehicle" to ToolV1.INSTRUCTIONS,
        "Setup" to ToolV1.NOTES,
        "Challenge" to ToolV1.CHECKLIST,
        "Results" to ToolV1.SESSION,
    )

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

private fun ToolStore.number(k: String) = this[k].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: 0.0

private fun ToolStore.list(k: String) = JSONArray(this[k].ifEmpty { "[]" })

private fun ToolStore.append(
    k: String,
    row: JSONObject,
) {
    this[k] = list(k).put(row.put("id", UUID.randomUUID().toString())).toString()
}

internal fun raceFuel(
    fuel: Double,
    rate: Double,
    reserve: Double,
    left: Int,
): Pair<Int, Double>? {
    if (rate <= 0 || left < 0 || minOf(fuel, reserve) < 0) return null
    return floor((fuel - reserve).coerceAtLeast(0.0) / rate).toInt() to
        (left * rate + reserve - fuel).coerceAtLeast(0.0)
}

internal data class RaceLap(val ms: Long, val sectors: List<Long>)

internal fun raceLaps(
    clock: ToolClock,
    events: String,
): List<RaceLap> {
    var last = 0L
    var previous = 0L
    val sectors = mutableListOf<Long>()
    return clock.marks.mapIndexedNotNull { i, ms ->
        sectors.add(ms - previous)
        previous = ms
        if (events.getOrNull(i) == 'L') {
            val lap = RaceLap(ms - last, sectors.toList())
            last = ms
            sectors.clear()
            lap
        } else {
            null
        }
    }
}

internal data class RaceSelection(
    val game: JSONObject,
    val track: JSONObject?,
    val car: JSONObject?,
    val platform: String,
    val layout: String,
) {
    val gameId = game.getString("id")
    val trackId = track?.getString("id") ?: "custom"
    val carId = car?.getString("id") ?: "custom"
    val key = "race.v1.$gameId.$platform.$trackId.$layout.$carId."
    val line = track?.optJSONObject("map")?.getJSONArray("line")

    fun identity() =
        JSONObject().put("gameId", gameId).put("carId", carId).put("trackId", trackId)
            .put("platform", platform).put("layout", layout.ifEmpty { null } ?: JSONObject.NULL)

    fun matches(row: JSONObject) =
        listOf("gameId", "trackId", "carId", "layout", "platform").all {
            row.optString(it, "") == identity().optString(it, "")
        }
}

@Composable
internal fun RaceTools(
    card: CartlinkCard.Checklist,
    grants: Set<ToolV1>,
): Boolean {
    if (!card.id.startsWith("tr-") || grants.isEmpty()) return false
    val context = LocalContext.current
    val prefs = LocalCartlinkCardPreferences.current ?: return false
    val selection =
        remember(card) {
            val data =
                context.assets.open("cartlink/trackrecords.json").bufferedReader().use { JSONObject(it.readText()) }
            val id = card.id.removePrefix("tr-")
            val game = data.getJSONArray("games").objects().find { it.getString("id") == id } ?: return@remember null

            fun entry(k: String) = card.entries.find { it.id == k }?.label.orEmpty()
            val track = data.getJSONArray("tracks").objects().find { it.getString("id") == entry("track") }
            val car =
                data.getJSONArray("cars").objects().find {
                    it.getString("id") == entry("car") && it.getString("gameId") == id
                }
            val presentation = track?.getJSONArray("presentations")?.objects()?.find { it.getString("gameId") == id }
            if (track == null && entry("track") != "custom") return@remember null
            if (car == null && entry("car") != "custom") return@remember null
            if (track != null && presentation == null) return@remember null
            val layout = entry("layout").takeUnless { it == "custom" }.orEmpty()
            val layouts = presentation?.getJSONArray("layouts") ?: JSONArray()
            val systems = game.getJSONArray("platforms")
            if ((0 until systems.length()).none { systems.getString(it) == entry("platform") }) return@remember null
            if (layouts.length() == 0 && layout.isNotEmpty()) return@remember null
            if (layouts.length() > 0 &&
                (0 until layouts.length()).none { layouts.getString(it) == layout }
            ) {
                return@remember null
            }
            RaceSelection(game, track, car, entry("platform"), layout)
        } ?: return false
    val store = remember(prefs, selection) { ToolStore(prefs, selection.key) }
    androidx.compose.runtime.key(store) { RacePanel(selection, store, grants) }
    return true
}

private val raceSettings =
    listOf(
        "distance", "starting", "capacity", "rate", "reserve", "refuel", "compound", "life", "stops",
        "loss", "grid", "target", "field", "gap", "notes", "edition", "rules", "stageNotes",
        "weather", "assists", "customTrack", "customCar", "setup", "objective", "vehicleClass", "alternative",
    )
private val raceCollections = listOf("times", "markers", "setups", "challenges", "stints")

internal fun raceExport(
    r: RaceSelection,
    s: ToolStore,
): JSONObject {
    val data = r.identity().put("format", "trackrecords.session").put("version", 1)
    data.put("game", r.game).put("track", r.track).put("car", r.car)
    data.put("config", JSONObject(raceSettings.associateWith { s[it] }))
    for (k in raceCollections) data.put(k, s.list(k))
    data.put(
        "personalBests",
        JSONArray(
            s.list("times").objects().filter { it.optString("method") == "cartlink" }
                .groupBy { row -> raceConditions(row) }.values.map { rows -> rows.minBy { it.getLong("timeMs") } },
        ),
    )
    return data
}

private fun raceConditions(row: JSONObject) =
    listOf(
        "kind", "method", "assists", "weather", "compound", "setup", "edition",
        "customTrack", "customCar", "distance", "vehicleClass", "rules",
    ).map { row.optString(it, "") }

internal fun raceImport(
    r: RaceSelection,
    s: ToolStore,
    data: JSONObject,
) {
    require(data.getString("format") == "trackrecords.session" && data.getInt("version") == 1 && r.matches(data))
    val next =
        raceCollections.associateWith { k ->
            val rows = data.getJSONArray(k).objects()
            for (row in rows) {
                require(row.getString("id").isNotBlank())
                if (k == "setups") row.getString("name")
                if (k == "challenges") row.getString("title")
                if (k == "times") {
                    val time = row.getLong("timeMs")
                    require(r.matches(row) && time > 0)
                    require(row.getString("kind") in listOf("lap", "practice", "trial", "stage", "race"))
                    require(row.getString("date").length == 10 && row.getString("createdAt").isNotBlank())
                    require(row.getString("method") in listOf("manual", "browser", "cartlink", "game"))
                    row.optJSONArray("sectors")?.let { a ->
                        val parts = List(a.length()) { a.getLong(it) }
                        require(parts.isEmpty() || parts.all { it > 0 } && parts.sum() == time)
                    }
                }
                if (k == "markers") {
                    require(row.getDouble("x") in 0.0..1.0 && row.getDouble("y") in 0.0..1.0)
                    row.getString("name")
                    row.getString("category")
                }
            }
            val merged = (s.list(k).objects() + rows).distinctBy { it.getString("id") }
            require(k != "markers" || merged.size <= 128)
            JSONArray(merged).toString()
        }
    val config = data.getJSONObject("config")
    require(raceSettings.all { !config.has(it) || config.get(it) is String })
    next.forEach { (k, v) -> s[k] = v }
    raceSettings.filter { config.has(it) }.forEach { s[it] = config.optString(it).take(300) }
}

@Composable
private fun RaceExchange(
    r: RaceSelection,
    s: ToolStore,
) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    val write =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                message =
                    runCatching {
                        requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use {
                            it.write(raceExport(r, s).toString())
                        }
                        "Exported"
                    }.getOrDefault("Export failed")
            }
        }
    val read =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                message =
                    runCatching {
                        val bytes = ByteArray(2000000)
                        val size =
                            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                                var n = 0
                                while (n < bytes.size) {
                                    val len = input.read(bytes, n, bytes.size - n)
                                    if (len <= 0) break
                                    n += len
                                }
                                n
                            }
                        require(size < bytes.size)
                        raceImport(r, s, JSONObject(String(bytes, 0, size)))
                        "Imported"
                    }.getOrDefault("Check document, platform, track and car")
            }
        }
    ToolButton("Export session") { write.launch("race-${r.gameId}.json") }
    ToolButton("Import session") { read.launch(arrayOf("application/json")) }
    Text(message)
}

@Composable
private fun input(
    s: ToolStore,
    k: String,
    label: String,
    numeric: Boolean = false,
) {
    OutlinedTextField(s[k], { v ->
        if (!numeric || v.isEmpty() || v.matches(Regex("[0-9]{1,7}([.][0-9]{0,4})?"))) s[k] = v.take(300)
    }, label = { Text(label) }, singleLine = true)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RacePanel(
    r: RaceSelection,
    s: ToolStore,
    grants: Set<ToolV1>,
) {
    var setup by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val available =
        raceTools.filterValues {
            it in grants
        }.keys.filter { r.line != null || it !in listOf("Diagram", "Point") }
    val defaults = setOf("Lap timer", "Sector timer", "Last lap", "Results")
    val presets =
        mapOf(
            "Time trial" to defaults + listOf("Best lap", "Delta", "Diagram", "Personal best"),
            "Circuit race" to setOf("Lap timer", "Lap counter", "Fuel", "Pit plan", "Position", "Results"),
            "Endurance" to setOf("Countdown", "Lap timer", "Tyres", "Fuel", "Pit plan", "Results"),
            "Rally" to setOf("Lap timer", "Sector timer", "Setup", "Challenge", "Results"),
            "Kart and arcade" to setOf("Lap timer", "Lap counter", "Personal best", "Position", "Challenge", "Results"),
        )

    fun pinned(k: String) = s["pin$k"].let { it == "on" || it.isEmpty() && k in defaults }
    if (!miniMode) Text("Race Engineer · ${r.platform} ${r.layout}")
    if (!miniMode) ToolButton(if (setup) "Done" else "Choose instruments") { setup = !setup }
    if (!miniMode && setup) {
        Text("Record type")
        FlowRow {
            listOf("lap", "trial", "stage", "practice").forEach { kind ->
                ToolButton(kind) {
                    if (s["events"].isEmpty()) s["kind"] = kind else status = "Finish or reset first"
                }
            }
        }
        FlowRow {
            presets.forEach { (name, group) ->
                ToolButton(name) {
                    if (s["events"].isEmpty()) s["kind"] = if (name == "Rally") "stage" else "lap"
                    available.forEach { k -> s["pin$k"] = if (k in group) "on" else "off" }
                }
            }
        }
        FlowRow {
            available.forEach { k ->
                ToolButton(if (pinned(k)) "Remove $k" else "Pin $k") { s["pin$k"] = if (pinned(k)) "off" else "on" }
            }
        }
    }
    if (!miniMode && r.car == null) input(s, "customCar", "Vehicle")
    if (!miniMode && r.track == null) input(s, "customTrack", "Circuit or stage")
    val kind = s["kind"].ifEmpty { "lap" }
    if (!miniMode) Text("Recording · $kind")
    val clock = remember(s["race"]) { ToolClock.read(s["race"]) }
    val events = s["events"]
    val laps = remember(clock, events) { raceLaps(clock, events) }
    val last = laps.lastOrNull()?.ms
    val best = laps.minOfOrNull { it.ms }
    val completed = (laps.size + (s["offset"].toIntOrNull() ?: 0)).coerceAtLeast(0)
    val left = (s.number("distance").toInt() - completed).coerceAtLeast(0)
    val start = clock.marks.getOrNull(events.lastIndexOf('L')) ?: 0L

    fun row() =
        r.identity().apply {
            put("kind", kind)
            put("method", "cartlink")
            for (k in raceSettings) {
                if (k != "distance") put(k, s[k])
            }
        }
    val conditions = raceConditions(row())
    val historyRows = remember(s["times"]) { s.list("times").objects() }
    val pb =
        remember(historyRows, conditions) {
            historyRows.filter { raceConditions(it) == conditions }.minOfOrNull { it.getLong("timeMs") }
        }

    fun control(op: String) {
        val now = SystemClock.elapsedRealtime()
        val boot = System.currentTimeMillis() - now
        if (op == "Reset") {
            s["race"] = ""
            s["events"] = ""
            s["offset"] = ""
            s["stintBase"] = ""
            s["stintTime"] = ""
            s["stops"].split(",").mapNotNull { it.trim().toIntOrNull() }.forEach { s["stop$it"] = "" }
            status = "Reset"
            return
        }
        if (!clock.valid(now, boot)) {
            status = "Clock interrupted. Reset required."
            return
        }
        when (op) {
            "Start", "Pause", "Resume" -> s["race"] = clock.toggle(now, boot).encode()
            "Lap", "Sector" -> {
                val next = clock.mark(now)
                if (next != clock) {
                    s["events"] = events + op.first()
                    s["race"] = next.encode()
                }
            }
            "Undo" ->
                if (events.isNotEmpty()) {
                    s["events"] = events.dropLast(1)
                    s["race"] = clock.copy(marks = clock.marks.dropLast(1)).encode()
                }
            "Finish" -> {
                if (laps.isEmpty()) {
                    status = "Mark a completed lap first."
                    return
                }
                if ((r.track == null && s["customTrack"].isBlank()) || (r.car == null && s["customCar"].isBlank())) {
                    status = "Enter vehicle and circuit"
                    return
                }
                val time = Instant.now().toString()
                val history = s.list("times")
                val sessionId = UUID.randomUUID().toString()
                for ((index, lap) in laps.withIndex()) {
                    val result =
                        row().put(
                            "date",
                            time.take(10),
                        ).put("createdAt", time).put("id", UUID.randomUUID().toString())
                    result.put("sessionId", sessionId).put("lapNumber", index + 1)
                    history.put(result.put("timeMs", lap.ms).put("sectors", JSONArray(lap.sectors)))
                }
                s["times"] = history.toString()
                control("Reset")
                status = "Saved ${laps.size} laps"
            }
        }
    }
    if (miniMode) {
        if (status.isNotEmpty())Text(status)
        MiniPages(available.filter(::pinned), s) { k ->
            val glance = LocalGlance.current
            when (k) {
                "Lap timer", "Sector timer" -> {
                    Text("Lap ${completed + 1} · " + (last?.let(::duration) ?: "—"))
                    ClockReadout(clock, if (k == "Lap timer")start else clock.marks.lastOrNull() ?: 0L)
                    if (!glance) {
                        FlowRow {
                            val toggle = if (clock.running)"Pause" else "Start"
                            ToolButton(toggle) { control(toggle) }
                            if (clock.running) {
                                ToolButton("Lap") { control("Lap") }
                                if ("Sector timer" in available) ToolButton("Sector") { control("Sector") }
                            }
                            if (events.isNotEmpty())ToolButton("Undo") { control("Undo") }
                        }
                    }
                }
                "Countdown" -> SimpleClock(s, ToolV1.COUNTDOWN)
                "Lap counter" -> {
                    Text("$completed complete · $left left")
                    if (!glance) {
                        FlowRow {
                            ToolButton(
                                "− lap",
                            ) { if (completed > 0)s["offset"] = (completed - 1 - laps.size).toString() }
                            ToolButton("+ lap") { s["offset"] = (completed + 1 - laps.size).toString() }
                        }
                    }
                }
                "Fuel", "Pit window" -> {
                    val rate = s.number("rate")
                    val fuel = s.number("starting") + s.number("refuel") - completed * rate
                    val estimate = raceFuel(fuel, rate, s.number("reserve"), left)
                    if (estimate == null || s.number("capacity") < fuel || s.number("distance") <= 0) {
                        Text("Set fuel in More")
                    } else {
                        Text("Fuel · ${estimate.first} laps")
                    }
                }
                "Diagram", "Point" -> ToolMap(s, k == "Point", r.line)
                "Last lap" -> Text("Last · " + (last?.let(::duration) ?: "—"))
                "Best lap" -> Text("Best · " + (best?.let(::duration) ?: "—"))
                "Personal best" -> Text("PB · " + (pb?.let(::duration) ?: "—"))
                else -> Text("$k · ${r.layout} · More for details")
            }
        }
        return
    }
    Text(status)
    for (k in available.filter { pinned(it) }) {
        Text(k)
        when (k) {
            "Lap timer" -> {
                ClockReadout(clock, start)
                FlowRow {
                    listOf(
                        if (clock.running) {
                            "Pause"
                        } else if (clock.base > 0) {
                            "Resume"
                        } else {
                            "Start"
                        },
                        "Lap",
                        "Undo",
                        "Finish",
                        "Reset",
                    )
                        .forEach { op -> ToolButton(op) { control(op) } }
                }
            }
            "Sector timer" -> {
                ClockReadout(clock, clock.marks.lastOrNull() ?: 0L)
                ToolButton("Sector") { control("Sector") }
            }
            "Last lap" -> Text(last?.let(::duration) ?: "—")
            "Best lap" -> Text(best?.let(::duration) ?: "—")
            "Personal best" -> Text(pb?.let(::duration) ?: "—")
            "Delta" -> Text(if (last != null && best != null) "+${duration(last - best)}" else "—")
            "Lap counter" -> {
                input(s, "distance", "Total laps", true)
                Text("$completed complete · $left left")
                Text(if (left == 0 && s.number("distance") > 0) "Finished" else "Lap ${completed + 1}")
                FlowRow {
                    ToolButton("− lap") { if (completed > 0) s["offset"] = (completed - 1 - laps.size).toString() }
                    ToolButton("+ lap") { s["offset"] = (completed + 1 - laps.size).toString() }
                }
            }
            "Countdown" -> SimpleClock(s, ToolV1.COUNTDOWN)
            "Fuel", "Pit window" -> {
                input(s, "distance", "Total laps", true)
                input(s, "starting", "Start L", true)
                input(s, "capacity", "Tank L", true)
                input(s, "rate", "L per lap", true)
                input(s, "reserve", "Reserve L", true)
                input(s, "refuel", "Added L", true)
                val rate = s.number("rate")
                val fuel = s.number("starting") + s.number("refuel") - completed * rate
                val estimate = raceFuel(fuel, rate, s.number("reserve"), left)
                if (estimate == null || s.number("capacity") < fuel || s.number("distance") <= 0) {
                    Text("Check distance, tank and rate")
                } else {
                    Text("Estimate · ${estimate.first} laps · ${left * rate + s.number("reserve")} L required")
                    Text("Add ${estimate.second} L")
                    Text(if (estimate.first < left) "Pit by lap ${completed + estimate.first}" else "No fuel stop")
                }
            }
            "Pit plan" -> {
                input(s, "stops", "Planned laps, comma separated")
                input(s, "alternative", "Alternative plan")
                input(s, "loss", "Seconds per stop", true)
                val plan =
                    s["stops"].split(",").mapNotNull { it.trim().toIntOrNull() }.distinct()
                        .filter { it > 0 && (s.number("distance") == 0.0 || it < s.number("distance")) }
                Text("Pit loss ${plan.size * s.number("loss")} s")
                plan.forEach {
                        n ->
                    ToolButton(if (s["stop$n"] == "yes") "✓ Lap $n" else "Lap $n") { s.toggle("stop$n") }
                }
            }
            "Tyres" -> {
                input(s, "compound", "Compound")
                input(s, "life", "Estimated life in laps", true)
                input(s, "notes", "Condition notes")
                val age = (completed - s.number("stintBase").toInt()).coerceAtLeast(0)
                val since = s.number("stintTime").toLong()
                Text("$age laps · ${(s.number("life").toInt() - age).coerceAtLeast(0)} estimated left")
                ClockReadout(clock, since)
                ToolButton("New stint") {
                    val ms = clock.time(SystemClock.elapsedRealtime())
                    s.append(
                        "stints",
                        JSONObject().put("compound", s["compound"]).put("laps", age).put("ms", ms - since),
                    )
                    s["stintTime"] = ms.toString()
                    s["stintBase"] = completed.toString()
                }
                s.list(
                    "stints",
                ).objects().takeLast(3).forEach { Text(it.optString("compound") + " · " + it.optInt("laps")) }
            }
            "Position" -> {
                input(s, "grid", "Grid position", true)
                input(s, "field", "Competitors", true)
                input(s, "target", "Target position", true)
                input(s, "gap", "Gap")
                adjust(s, "Position", s.number("grid").toLong().coerceAtLeast(1))
            }
            "Diagram" -> ToolMap(s, false, r.line)
            "Point" -> ToolMap(s, true, r.line)
            "Vehicle" -> Text(r.car?.optString("name") ?: s["customCar"])
            "Setup" -> {
                input(s, "rules", "Game mode / event")
                input(s, "stageNotes", "Stage notes")
                input(s, "vehicleClass", "Vehicle class")
                input(s, "edition", "Edition")
                input(s, "assists", "Assists")
                input(s, "weather", "Weather")
                input(s, "setup", "Named setting and values")
                ToolButton(
                    "Save setup",
                ) { s.append("setups", r.identity().put("name", s["setup"]).put("notes", s["setup"])) }
                s.list("setups").objects().forEach { item ->
                    Text(item.optString("notes"))
                    ToolButton(item.optString("name")) {
                        s["setup"] = item.optString("name") + " · " + item.optString("id")
                    }
                }
            }
            "Challenge" -> {
                input(s, "objective", "Completion requirement")
                adjust(s, "Progress")
                ToolButton("Confirm completion") {
                    if (s["objective"].isNotBlank()) {
                        s.append(
                            "challenges",
                            r.identity().put("title", s["objective"]).put("done", true),
                        )
                    }
                }
                s.list("challenges").objects().forEach { item ->
                    if (item.optBoolean("done")) {
                        Text("✓ " + item.optString("title"))
                    } else {
                        ToolButton(item.optString("title")) { s["objective"] = item.optString("title") }
                    }
                }
            }
            "Results" -> {
                laps.forEachIndexed {
                        i,
                        lap,
                    ->
                    Text("${i + 1} · ${duration(lap.ms)} · " + lap.sectors.joinToString { duration(it) })
                }
                historyRows.takeLast(5).forEach {
                    val label = it.optString("date") + " · " + it.optString("kind") + " · " + it.optString("method")
                    Text(label + " · " + duration(it.getLong("timeMs")))
                }
                RaceExchange(r, s)
            }
        }
    }
}
