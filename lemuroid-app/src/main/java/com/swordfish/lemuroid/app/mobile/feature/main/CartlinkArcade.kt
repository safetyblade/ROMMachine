package com.swordfish.lemuroid.app.mobile.feature.main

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
import java.util.UUID

internal val arcadeTools =
    mapOf(
        "Stopwatch" to ToolV1.STOPWATCH,
        "Countdown" to ToolV1.COUNTDOWN,
        "Score" to ToolV1.SCORE,
        "Lives" to ToolV1.COUNTER,
        "Continues" to ToolV1.COUNTER,
        "Counter" to ToolV1.COUNTER,
        "Multiplayer" to ToolV1.SCORE,
        "Personal best" to ToolV1.PB,
        "Target" to ToolV1.SCORE,
        "Table" to ToolV1.INSTRUCTIONS,
        "Strategy" to ToolV1.INSTRUCTIONS,
        "Challenge" to ToolV1.CHECKLIST,
        "Practice" to ToolV1.PRACTICE,
        "Result" to ToolV1.SESSION,
    )

private fun JSONArray.rows() = List(length()) { getJSONObject(it) }

internal fun arcadeImport(
    raw: String,
    id: String,
): JSONObject {
    require(raw.length <= 1000000)
    val data = JSONObject(raw)
    require(data.getString("format") == "arcade.session" && data.getInt("version") == 1)
    require(data.getJSONObject("game").getString("id") == id)
    for (k in listOf("practice", "matches", "scores", "challenges", "achievements")) {
        data.getJSONArray(k).rows().forEach {
            require(it.getString("gameId") == id && it.getString("id").isNotBlank())
            when (k) {
                "scores" -> require(it.getDouble("score").isFinite() && it.getString("player").isNotBlank())
                "challenges" -> require(it.getString("title").isNotBlank())
                else -> Unit
            }
        }
    }
    return data
}

@Composable
internal fun ArcadeTools(
    card: CartlinkCard.Checklist,
    grants: Set<ToolV1>,
): Boolean {
    if (!card.id.startsWith("as-") || grants.isEmpty()) return false
    val prefs = LocalCartlinkCardPreferences.current ?: return false
    val context = LocalContext.current
    val id = card.id.removePrefix("as-")
    val game =
        remember(id) {
            context.assets.open("cartlink/arcade-scores.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONArray("games").rows().find { g -> g.getString("id") == id }
            }
        } ?: return false
    val store = remember(prefs, id) { ToolStore(prefs, "arcade.v1.$id.") }
    androidx.compose.runtime.key(store) { ArcadePanel(game, store, grants) }
    return true
}

@Composable
private fun field(
    s: ToolStore,
    k: String,
    label: String,
    initial: String = "",
    numeric: Boolean = false,
) {
    OutlinedTextField(s[k].ifEmpty { initial }, {
        if (k == "Score") s["undoScore"] = s[k].ifEmpty { "0" }
        s[k] = if (numeric) it.filter(Char::isDigit).take(10) else it.take(80)
    }, label = { Text(label) }, singleLine = true)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun adjust(
    s: ToolStore,
    k: String,
    start: Long = 0,
    step: Long = 1,
) {
    val value = s[k].toLongOrNull() ?: start
    val label = k.substringBefore(" ")
    Text("$label  $value", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
    if (LocalGlance.current)return
    FlowRow {
        for (n in listOf(-step, step)) {
            ToolButton(if (n > 0) "+$n" else n.toString()) {
                s["undo$k"] = value.toString()
                s[k] = (value + n).coerceIn(0, 999999999999999L).toString()
            }
        }
        if (s["undo$k"] != "") {
            ToolButton("Undo") {
                s[k] = s["undo$k"]
                s["undo$k"] = ""
            }
        }
        if (!miniMode) {
            ToolButton("Reset $label") {
                s[k] = ""
                s["undo$k"] = ""
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ArcadePanel(
    game: JSONObject,
    s: ToolStore,
    grants: Set<ToolV1>,
) {
    val id = game.getString("id")
    val guide = game.getJSONObject("guide")
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    val data =
        remember(s["data"]) {
            if (s["data"] != "") {
                JSONObject(s["data"])
            } else {
                JSONObject().apply {
                    put("format", "arcade.session")
                    put("version", 1)
                    put("game", game)
                    put("challenges", game.getJSONArray("challenges"))
                    for (k in listOf("scores", "matches", "practice", "achievements")) put(k, JSONArray())
                }
            }
        }
    val player = s["player"].ifEmpty { "P1" }
    val platform = s["platform"].ifEmpty { game.getJSONArray("platforms").getString(0) }
    val score = s["Score"].toLongOrNull() ?: 0
    val best =
        data.getJSONArray("scores").rows().filter {
            it.optString("player") == player && it.optString("platform") == platform &&
                listOf("rules", "edition").all { k -> (it.isNull(k) && s[k].isEmpty()) || it.optString(k) == s[k] } &&
                listOf("difficulty", "modeId", "lives", "continues").all { k -> it.isNull(k) || it.optString(k) == "" }
        }.maxByOrNull { it.getDouble("score") }

    fun record(
        k: String,
        row: JSONObject,
    ) {
        val now = java.time.Instant.now().toString()
        row.put("id", UUID.randomUUID().toString()).put("gameId", id).put("date", now.take(10))
            .put("player", player).put("createdAt", now)
        data.getJSONArray(k).put(row)
        s["data"] = data.toString()
        status = "Saved $k · ${data.getJSONArray(k).length()}"
    }
    val keys =
        listOf(
            "Score",
            "step",
            "target",
            "player",
            "platform",
            "edition",
            "rules",
            "Counter",
            "name",
            "Lives",
            "Continues",
        )
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                status =
                    runCatching {
                        val out = JSONObject(s["data"].ifEmpty { data.toString() })
                        out.put("config", JSONObject(keys.associateWith { s[it] }))
                        out.put("personalBests", if (best == null) JSONArray() else JSONArray().put(best))
                        requireNotNull(context.contentResolver.openOutputStream(uri))
                            .bufferedWriter().use { it.write(out.toString()) }
                        "Exported"
                    }.getOrDefault("Export failed")
            }
        }
    val restore =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                status =
                    runCatching {
                        val bytes = ByteArray(1000001)
                        val size =
                            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                                var count = 0
                                while (count < bytes.size) {
                                    val n = input.read(bytes, count, bytes.size - count)
                                    if (n <= 0) break
                                    count += n
                                }
                                count
                            }
                        require(size < bytes.size)
                        val incoming = arcadeImport(String(bytes, 0, size), id)
                        for (k in listOf("scores", "practice", "matches", "achievements", "challenges")) {
                            val dest = data.getJSONArray(k)
                            val known = dest.rows().map { it.getString("id") }.toMutableSet()
                            incoming.getJSONArray(k).rows().forEach {
                                if (known.add(it.getString("id"))) dest.put(it)
                            }
                        }
                        s["data"] = data.toString()
                        incoming.optJSONObject("config")?.let {
                                cfg ->
                            keys.filter { cfg.has(it) }.forEach { s[it] = cfg.optString(it).take(80) }
                        }
                        "Imported"
                    }.getOrDefault("Check file and game")
            }
        }
    val countdown = s["COUNTDOWN"]
    val seconds = s["seconds"].toLongOrNull() ?: 60
    androidx.compose.runtime.LaunchedEffect(countdown, seconds) {
        val clock = ToolClock.read(countdown)
        val now = android.os.SystemClock.elapsedRealtime()
        if (clock.running && clock.valid(now, System.currentTimeMillis() - now)) {
            val limit = seconds * 1000
            kotlinx.coroutines.delay((limit - clock.time(now)).coerceAtLeast(0))
            s["COUNTDOWN"] = ToolClock(base = limit).encode()
            status = "Time up!"
            if (s["audio"] == "yes") {
                runCatching {
                    val sound = android.media.RingtoneManager.TYPE_NOTIFICATION
                    val uri = android.media.RingtoneManager.getDefaultUri(sound)
                    android.media.RingtoneManager.getRingtone(context, uri)?.play()
                }
            }
        }
    }
    val visible =
        arcadeTools.filterValues { it in grants }.keys.filter {
            it != "Table" || guide.getJSONArray("scoring").length() > 0
        }
    val defaults =
        when {
            game.optString("scoreUnit") == "seconds" -> setOf("Stopwatch", "Result")
            game.optString("genre") == "Pinball" -> setOf("Score", "Lives", "Result")
            else -> setOf("Score", "Result")
        }

    fun pinned(k: String) = s["pin$k"].let { it == "yes" || it == "" && k in defaults }
    if (miniMode) {
        MiniPages(visible.filter(::pinned), s) { k ->
            when (k) {
                "Countdown", "Stopwatch" -> SimpleClock(s, if (k == "Countdown")ToolV1.COUNTDOWN else ToolV1.STOPWATCH)
                "Multiplayer" -> {
                    val n = (s["count"].toIntOrNull() ?: 2).coerceIn(2, 4)
                    val i = s["activePlayer"].toIntOrNull()?.coerceIn(1, n) ?: 1
                    Text((1..n).joinToString(" · ") { s["P$it"].ifBlank { "0" } })
                    Text(s["name$i"].ifEmpty { "Player $i" })
                    adjust(s, "P$i", step = s.step())
                    if (!LocalGlance.current)ToolButton("Switch player") { s["activePlayer"] = (i % n + 1).toString() }
                }
                "Score" -> adjust(s, k, step = s.step())
                "Lives" -> adjust(s, k, s["start"].toLongOrNull() ?: 3)
                "Continues" -> adjust(s, k)
                "Counter" -> adjust(s, k, step = s.step("increment"))
                "Personal best" -> Text("$player · ${best?.optDouble("score") ?: "—"}")
                else -> Text("$k · $player · $score · More for details")
            }
        }
        return
    }
    var setup by remember { mutableStateOf(false) }
    ToolButton(if (setup) "Done" else "Choose pins") { setup = !setup }
    if (setup) {
        FlowRow {
            visible.forEach { k ->
                ToolButton(if (pinned(k)) "Remove $k" else "Pin $k") {
                    s["pin$k"] = if (pinned(k)) "no" else "yes"
                }
            }
        }
    }
    Text(status)
    visible.filter { pinned(it) }.forEach { k ->
        Text(k)
        when (k) {
            "Countdown", "Stopwatch" -> {
                if (k == "Countdown") {
                    ToolButton(if (s["audio"] == "yes") "Sound on" else "Sound off") { s.toggle("audio") }
                    FlowRow {
                        listOf(30, 60, 180).forEach { n ->
                            ToolButton("$n s") {
                                s["seconds"] = n.toString()
                                s["COUNTDOWN"] = ""
                            }
                        }
                    }
                }
                SimpleClock(s, arcadeTools.getValue(k))
                if (k == "Stopwatch" && game.optString("scoreUnit") == "seconds" &&
                    !ToolClock.read(s["STOPWATCH"]).running
                ) {
                    ToolButton(
                        "Use whole seconds",
                    ) { s["Score"] = (ToolClock.read(s["STOPWATCH"]).base / 1000).toString() }
                }
            }
            "Score" -> {
                field(s, "step", "Step (1) ", numeric = true)
                adjust(s, k, step = s.step())
                field(s, "Score", "Manual score", numeric = true)
                Text("PB ${best?.optDouble("score") ?: "—"} · Target ${s["target"]}")
            }
            "Target" -> field(s, "target", "Target score", numeric = true)
            "Personal best" -> Text("$player · ${best?.optDouble("score") ?: "—"}")
            "Lives" -> {
                field(s, "start", "Starting lives (3) ", numeric = true)
                adjust(s, k, s["start"].toLongOrNull() ?: 3)
            }
            "Continues" -> adjust(s, k)
            "Counter" -> {
                field(s, "name", "Kills / combos / items")
                field(s, "increment", "Increment", numeric = true)
                adjust(s, k, step = s.step("increment"))
            }
            "Table" ->
                guide.getJSONArray(
                    "scoring",
                ).rows().forEach { Text(it.getString("label") + " · " + it.getString("value")) }
            "Strategy" -> Text(guide.getJSONArray("play").getString(0))
            "Practice" -> {
                val items = guide.getJSONArray("play")
                for (i in 0 until items.length()) {
                    val label = (if (s["item$i"] == "yes") "✓ " else "○ ") + items.getString(i)
                    ToolButton(label) { s.toggle("item$i") }
                }
                adjust(s, "Attempts")
                adjust(s, "Successes")
                ToolButton("Save practice") {
                    val count = s["Attempts"].toIntOrNull() ?: 0
                    val wins = s["Successes"].toIntOrNull() ?: 0
                    if (count > 0 && wins in 0..count) {
                        record(
                            "practice",
                            JSONObject().put("attempts", count).put("success", wins).put("best", score),
                        )
                        s["Attempts"] = ""
                        s["Successes"] = ""
                    } else {
                        status = "Check attempts and successes"
                    }
                }
            }
            "Challenge" -> {
                val options = data.getJSONArray("challenges").rows()
                val selected = options.find { it.getString("id") == s["challenge"] } ?: options.first()
                options.forEach { c -> ToolButton(c.getString("title")) { s["challenge"] = c.getString("id") } }
                val cid = selected.getString("id")
                Text(selected.optString("criteria"))
                adjust(s, "Progress $cid")
                ToolButton(if (s["checked$cid"] == "yes") "✓ Rules checked" else "Check rules") {
                    s.toggle("checked$cid")
                }
                ToolButton("Confirm criteria met") {
                    record(
                        "achievements",
                        JSONObject().put("title", selected.getString("title")).put("challengeId", cid)
                            .put("progress", s["Progress $cid"].toLongOrNull() ?: 0),
                    )
                }
            }
            "Multiplayer" -> ArcadeMatch(s) { record("matches", it) }
            "Result" -> {
                field(s, "player", "Player (P1) ")
                val systems = game.getJSONArray("platforms")
                FlowRow {
                    for (i in 0 until systems.length()) {
                        val name = systems.getString(i)
                        ToolButton(if (platform == name) "✓ $name" else name) { s["platform"] = name }
                    }
                }
                field(s, "edition", "Edition")
                field(s, "rules", "Mode, difficulty & rules")
                ToolButton("Save score $score") {
                    record(
                        "scores",
                        JSONObject().put("score", score).put("platform", platform)
                            .put("edition", s["edition"]).put("rules", s["rules"]),
                    )
                }
                data.getJSONArray(
                    "scores",
                ).rows().takeLast(3).forEach { Text(it.optString("player") + " · " + it.optString("score")) }
                data.getJSONArray("matches").rows().takeLast(3).forEach {
                    Text("Winner · " + it.optString("winner"))
                }
                ToolButton("Export session") { export.launch("$id.json") }
                ToolButton("Import session") { restore.launch(arrayOf("application/json")) }
            }
        }
    }
}

private fun ToolStore.step(k: String = "step") = this[k].toLongOrNull()?.coerceIn(1, 999999999) ?: 1L

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ArcadeMatch(
    s: ToolStore,
    finish: (JSONObject) -> Unit,
) {
    FlowRow { for (n in 2..4) ToolButton("$n players") { s["count"] = n.toString() } }
    val players = 1..(s["count"].toIntOrNull() ?: 2)
    val lower = s["low"] == "yes"
    ToolButton(if (lower) "Lower wins" else "Higher wins") { s.toggle("low") }
    field(s, "matchTarget", "Match target", numeric = true)
    field(s, "step", "Step", numeric = true)
    val names = players.map { s["name$it"].ifEmpty { "P$it" } }
    val totals = players.map { s["P$it"].toLongOrNull() ?: 0 }
    val best = if (lower) totals.min() else totals.max()
    val leader = names.filterIndexed { i, _ -> totals[i] == best }.joinToString(" / ")
    val round = s["round"].toIntOrNull() ?: 1
    Text("Round $round · Lead $leader · $best")
    s["matchTarget"].toLongOrNull()?.let { target ->
        if (if (lower) best <= target else best >= target) Text("Target met")
    }
    players.forEach { i ->
        field(s, "name$i", "Player $i")
        adjust(s, "P$i", step = s.step())
    }
    ToolButton("Next round") { s["round"] = (round + 1).toString() }
    ToolButton("Finish match") {
        finish(
            JSONObject().put("names", JSONArray(names)).put("totals", JSONArray(totals))
                .put("round", round).put("winner", leader).put("lower", lower),
        )
        players.forEach {
            s["P$it"] = ""
            s["undoP$it"] = ""
        }
        s["round"] = ""
    }
}
