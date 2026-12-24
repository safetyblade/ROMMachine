package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal val deckTools =
    mapOf(
        "Deck" to ToolV1.SUMMARY, "Composition" to ToolV1.SUMMARY, "Validation" to ToolV1.SUMMARY,
        "Missing" to ToolV1.CHECKLIST, "Character" to ToolV1.SUMMARY, "Party" to ToolV1.SUMMARY,
        "Equipment" to ToolV1.SUMMARY, "Skills" to ToolV1.INSTRUCTIONS, "Encounter" to ToolV1.INSTRUCTIONS,
        "Crafting" to ToolV1.CHECKLIST, "Life" to ToolV1.COUNTER, "Resources" to ToolV1.COUNTER,
        "Multiplayer" to ToolV1.COUNTER, "Turn" to ToolV1.COUNTER, "Status" to ToolV1.COUNTER,
        "Countdown" to ToolV1.COUNTDOWN, "Dice" to ToolV1.COUNTER, "Checklist" to ToolV1.CHECKLIST,
        "Notes" to ToolV1.NOTES,
    )

private fun JSONArray.rows() = List(length()) { getJSONObject(it) }

private fun JSONArray.strings() = List(length()) { getString(it) }

private fun JSONObject.list(k: String) = optJSONArray(k) ?: JSONArray().also { put(k, it) }

private fun JSONObject.obj(k: String) = optJSONObject(k) ?: JSONObject().also { put(k, it) }

private fun uid() = UUID.randomUUID().toString()

internal fun deckSession(id: String) =
    JSONObject().put("format", "deckbench.session").put("version", 1)
        .put("gameId", id).put("decks", JSONArray()).put("owned", JSONObject()).put("checks", JSONArray())
        .put("wishlist", JSONArray()).put("tools", JSONObject()).put("notes", "")

internal fun deckImport(
    id: String,
    doc: JSONObject,
): String {
    require(
        doc.getString("format") == "deckbench.session" && doc.getInt("version") == 1 && doc.getString("gameId") == id,
    )
    val decks = doc.getJSONArray("decks").rows()
    require(decks.size <= 500 && decks.distinctBy { it.getString("id") }.size == decks.size)
    for (d in decks) {
        require(d.getString("gameId") == id && d.getString("name").isNotBlank())
        val cards = d.getJSONArray("cards").rows()
        require(cards.size <= 2000)
        cards.forEach { require(it.getString("name").isNotBlank() && it.getInt("count") in 1..9999) }
    }
    doc.getJSONArray("checks").rows().forEach { it.getString("text") }
    doc.getJSONObject("owned")
    doc.getJSONArray("wishlist").strings()
    val t = doc.getJSONObject("tools")
    for (k in listOf("players", "resources", "effects")) t.list(k).rows()
    val counters = t.list("players").rows() + t.list("resources").rows() + t.obj("life")
    counters.forEach { o ->
        val history = o.list("history")
        for (i in 0 until history.length()) require(history.get(i) is Number)
    }
    t.list("rolls").strings()
    doc.list("references").strings()
    return doc.toString()
}

@Composable
internal fun DeckTools(
    card: CartlinkCard.Checklist,
    grants: Set<ToolV1>,
): Boolean {
    if (!card.id.startsWith("db-") || !grants.containsAll(deckTools.values)) return false
    val prefs = LocalCartlinkCardPreferences.current ?: return false
    val context = LocalContext.current
    val id = card.id.removePrefix("db-")
    val game by produceState<JSONObject?>(null, id) {
        value =
            withContext(Dispatchers.IO) {
                context.assets.open("cartlink/deckbench.json").bufferedReader().use { input ->
                    JSONObject(input.readText()).getJSONArray("games").rows().find { it.getString("id") == id }
                } ?: JSONObject()
            }
    }
    val g = game ?: return true
    val mode = card.entries.find { it.id == "mode" }?.label
    if (g.optString("id") != id || mode !in g.list("workshops").strings()) return false
    val store = remember(prefs, id) { ToolStore(prefs, "deck.v1.$id.") }
    androidx.compose.runtime.key(store, mode) {
        DeckPanel(g, store, mode == "card", card.entries.find { it.id == "ref" }?.label)
    }
    return true
}

@Composable
private fun DeckExchange(
    id: String,
    s: ToolStore,
    doc: JSONObject,
) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    val write =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                message =
                    runCatching {
                        requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use {
                            doc.obj("tools").put("seconds", s["seconds"])
                            it.write(doc.toString())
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
                        s["data"] = deckImport(id, JSONObject(String(bytes, 0, size)))
                        s["seconds"] = JSONObject(s["data"]).obj("tools").optString("seconds")
                        s[ToolV1.COUNTDOWN.name] = ""
                        "Imported"
                    }.getOrDefault("Check document and edition")
            }
        }
    ToolButton("Export session") { write.launch("deckbench-$id.json") }
    ToolButton("Replace workspace from file") { read.launch(arrayOf("application/json")) }
    Text(message)
}

@Composable
private fun Field(
    o: JSONObject,
    k: String,
    label: String,
    save: () -> Unit,
    numeric: Boolean = false,
) {
    OutlinedTextField(o.optString(k), { v ->
        if (!numeric || v.isEmpty() || v.toIntOrNull() in 0..999999) {
            o.put(k, v.take(600))
            save()
        }
    }, label = { Text(label) })
}

private fun JSONObject.number(
    k: String,
    default: Int = 0,
) = optString(k).toIntOrNull()?.coerceIn(0, 999999) ?: default

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DeckPanel(
    g: JSONObject,
    s: ToolStore,
    card: Boolean,
    refId: String?,
) {
    val id = g.getString("id")
    val doc = remember(s["data"]) { if (s["data"].isBlank()) deckSession(id) else JSONObject(s["data"]) }
    val t = doc.obj("tools")
    val pins = t.obj(if (card) "cardPins" else "rpgPins")
    val defaults =
        if (card == (g.getString("category") == "card")) {
            g.list("defaults").strings()
        } else {
            listOf("Character", "Equipment", "Life")
        }
    val allowed =
        g.list("tools").strings().filter {
            if (card) {
                it !in listOf("Character", "Party", "Equipment", "Skills", "Encounter", "Crafting")
            } else {
                it !in listOf("Deck", "Composition", "Validation", "Missing")
            }
        }
    val refs = remember(g) { g.list("refs").rows().associateBy { it.getString("id") } }
    val ref = refs[refId]
    val builds = doc.list("decks")
    val key = if (card) "deck" else "build"
    val choices = builds.rows().filter { (it.optString("kind", if (card) "deck" else "character") == "deck") == card }
    val active = choices.find { it.optString("id") == s[key] } ?: choices.firstOrNull()
    val selected = active?.list("cards")
    var setup by remember { mutableStateOf(false) }
    val save: () -> Unit = { s["data"] = doc.toString() }

    fun pinned(k: String) = k in allowed && pins.optBoolean(k, k in defaults)

    fun addCheck(label: String) {
        doc.list("checks").put(JSONObject().put("text", label).put("done", false).put("id", uid()))
        pins.put("Checklist", true)
        save()
    }
    if (miniMode) {
        MiniPages(allowed.filter(::pinned), s) { tool ->
            when (tool) {
                "Life" -> Counter(t.obj("life"), "Life", save)
                "Resources", "Multiplayer" -> {
                    val items = t.list(if (tool == "Resources")"resources" else "players").rows().toList()
                    val i = s["cursor$tool"].toIntOrNull()?.takeIf { it in items.indices } ?: 0
                    if (items.isEmpty()) {
                        Text("Add $tool in More")
                    } else {
                        Counter(items[i], items[i].optString("name"), save)
                        if (!LocalGlance.current) MiniNav(i, items.size, tool) { s["cursor$tool"] = it.toString() }
                    }
                }
                "Checklist", "Crafting", "Status" -> {
                    val effect = tool == "Status"
                    val items = (if (effect)t.list("effects") else doc.list("checks")).rows().toList()
                    val i = s["cursor$tool"].toIntOrNull()?.takeIf { it in items.indices } ?: 0
                    if (items.isEmpty()) {
                        Text("Add $tool in More")
                    } else {
                        val current = items[i]
                        if (effect) {
                            val turns = current.number("turns")
                            Text(current.optString("name") + " · " + if (turns > 0)"$turns turns" else "Expired")
                            if (!LocalGlance.current) {
                                FlowRow {
                                    for (delta in listOf(-1, 1)) {
                                        ToolButton(if (delta > 0)"Extend" else "Advance") {
                                            current.put("turns", (turns + delta).coerceIn(0, 999999))
                                            save()
                                        }
                                    }
                                }
                            }
                        } else {
                            Text("${items.count { it.optBoolean("done") }}/${items.size} complete")
                            val done = current.optBoolean("done")
                            if (!LocalGlance.current) {
                                ToolButton((if (done)"✓ " else "○ ") + current.optString("text")) {
                                    current.put("done", !done)
                                    save()
                                }
                            }
                        }
                        if (!LocalGlance.current) MiniNav(i, items.size, tool) { s["cursor$tool"] = it.toString() }
                    }
                }
                "Turn", "Dice" -> ManualTool(tool, t, save)
                "Notes" -> Text(doc.optString("notes").take(96).ifEmpty { "Add notes in More" })
                "Countdown" -> SimpleClock(s, ToolV1.COUNTDOWN)
                else -> Text("$tool · " + g.getString("title") + " · More for details")
            }
        }
        return
    }
    Text(g.getString("title") + " · Manual")
    ToolButton(if (setup) "Done" else "Choose instruments") { setup = !setup }
    if (setup) {
        FlowRow {
            allowed.forEach { k ->
                ToolButton((if (pinned(k)) "Hide " else "Pin ") + k) {
                    pins.put(k, !pinned(k))
                    save()
                }
            }
        }
        DeckExchange(id, s, doc)
        Text("Import replaces this edition. Export a copy first.")
    }
    FlowRow {
        choices.forEach { d -> ToolButton(d.getString("name")) { s[key] = d.getString("id") } }
        (if (card) listOf("deck") else listOf("character", "party")).forEach { kind ->
            ToolButton("New $kind") {
                val d =
                    JSONObject().put("id", uid()).put("gameId", id).put("name", "$kind ${builds.length() + 1}")
                        .put("kind", kind).put("cards", JSONArray()).put("fields", JSONObject()).put("note", "")
                builds.put(d)
                s[key] = d.getString("id")
                pins.put(
                    if (card) {
                        "Deck"
                    } else if (kind == "party") {
                        "Party"
                    } else {
                        "Character"
                    },
                    true,
                )
                save()
            }
        }
    }
    val kept = doc.list("references")
    kept.strings().forEachIndexed { i, rid ->
        val entry = refs[rid] ?: return@forEachIndexed
        val details = entry.getJSONObject("stats")
        Text(entry.getString("name"))
        Text(details.keys().asSequence().joinToString(" · ") { "$it ${details.get(it)}" })
        ToolButton("Unpin " + entry.getString("name")) {
            kept.remove(i)
            save()
        }
    }
    if (ref != null) {
        val name = ref.getString("name")
        Text(name + " · " + ref.getString("kind"))
        val stats = ref.getJSONObject("stats")
        Text(stats.keys().asSequence().joinToString(" · ") { "$it ${stats.get(it)}" })
        if (refId !in kept.strings()) {
            ToolButton("Keep $name") {
                kept.put(refId)
                save()
            }
        }
        ToolButton("Track $name") { addCheck(name) }
        if (ref.has("materials")) {
            ToolButton("Track materials") {
                ref.list("materials").rows().forEach { addCheck("Craft · " + it.getString("name")) }
                save()
            }
        }
        if (card && selected != null && ref.getString("kind") == "Card") {
            ToolButton("Add $name") {
                val row = selected.rows().find { it.optString("ref") == refId }
                if (row == null) {
                    selected.put(JSONObject().put("name", name).put("ref", refId).put("count", 1))
                } else {
                    row.put("count", (row.number("count") + 1).coerceAtMost(9999))
                }
                save()
            }
        }
    }
    if (active != null && selected != null) {
        val fields = active.obj("fields")
        if (setup) {
            Field(active, "name", "Build name", save)
            Field(active, "note", "Build notes", save)
            OutlinedTextField(s["entry"], { s["entry"] = it.take(120) }, label = { Text("Manual entry") })
            ToolButton("Add entry") {
                if (s["entry"].isNotBlank()) {
                    selected.put(JSONObject().put("name", s["entry"]).put("count", 1))
                    s["entry"] = ""
                    save()
                }
            }
        }
        Text(active.getString("name") + " · " + active.optString("note"))
        if (card) {
            DeckList(selected, doc, g, refs, active.optBoolean("house"), ::pinned, save)
        } else {
            val groups =
                mapOf(
                    "Character" to listOf("Character", "Class", "Level", "Attributes", "Resources"),
                    "Party" to listOf("Active", "Reserve", "Formation", "Roles", "Shared"),
                    "Equipment" to listOf("Weapon", "Armour", "Accessory", "Upgrades"),
                    "Skills" to listOf("Skills", "Spells", "Passives", "Abilities"),
                    "Encounter" to listOf("Enemy", "Preparation"),
                )
            for ((tool, keys) in groups) if (pinned(tool)) {
                Text(tool)
                keys.forEach { k ->
                    if (setup) {
                        Field(fields, k, k, save)
                    } else if (fields.optString(k).isNotBlank()) {
                        Text("$k · ${fields.get(k)}")
                    }
                }
                val slot =
                    when (val kind = ref?.getString("kind")) {
                        "Character" -> if (active.optString("kind") == "party") "Active" else "Character"
                        "Spell", "Skill", "Passive", "Ability" -> if (kind == "Ability") "Abilities" else kind + "s"
                        "Boss" -> "Enemy"
                        else -> kind
                    }
                if (ref != null && slot != null && slot in keys) {
                    ToolButton("Set $tool") {
                        val name = ref.getString("name")
                        val values = fields.optString(slot).split(", ").filter { it.isNotBlank() } + name
                        val append = slot == "Active" || tool == "Skills"
                        fields.put(slot, if (append) values.distinct().joinToString() else name)
                        save()
                    }
                }
            }
            if (fields.optString("Active").isNotBlank() && g.has("partySize")) {
                val total = fields.getString("Active").split(",").count { it.isNotBlank() }
                val limit = g.getInt("partySize")
                Text(if (total > limit) "Too many active members" else "$total / $limit active")
            }
            val actor = fields.optString("Character")
            val weapon = fields.optString("Weapon")
            val stats = refs.values.find { it.optString("name") == weapon }?.optJSONObject("stats")
            val owner = stats?.optString("owner").orEmpty()
            if (owner.isNotBlank() && actor.isNotBlank() && !owner.equals(actor, true)) {
                Text("Requires $owner")
            }
            for (item in selected.rows()) Text(item.optString("name") + " × " + item.optInt("count"))
            Text("Partial checks · verify in game")
        }
    }
    for (tool in allowed.filter(::pinned)) {
        when (tool) {
            "Life" -> Counter(t.obj("life"), "Life", save)
            "Resources", "Multiplayer" -> {
                val a = t.list(if (tool == "Resources") "resources" else "players")
                a.rows().forEachIndexed { i, o ->
                    Field(o, "name", "Name", save)
                    Counter(o, o.optString("name"), save)
                    ToolButton("Remove " + o.optString("name")) {
                        a.remove(i)
                        save()
                    }
                }
                ToolButton(if (tool == "Resources") "Add resource" else "Add player") {
                    if (a.length() < 12) {
                        a.put(JSONObject().put("name", "$tool ${a.length() + 1}"))
                        save()
                    }
                }
            }
            "Notes" -> Field(doc, "notes", "Strategy notes", save)
            "Countdown" -> SimpleClock(s, ToolV1.COUNTDOWN)
            "Turn", "Status", "Dice" -> ManualTool(tool, t, save)
            "Checklist", "Crafting" -> {
                if (tool == "Crafting" && pinned("Checklist")) continue
                val checks = doc.list("checks")
                OutlinedTextField(s["task"], { s["task"] = it.take(200) }, label = { Text("Objective") })
                ToolButton("Add objective") {
                    if (s["task"].isNotBlank()) {
                        addCheck(s["task"])
                        s["task"] = ""
                    }
                }
                checks.rows().forEachIndexed { i, c ->
                    val done = c.optBoolean("done")
                    ToolButton((if (done) "✓ " else "○ ") + c.getString("text")) {
                        c.put("done", !done)
                        save()
                    }
                    ToolButton("Remove objective ${i + 1}") {
                        checks.remove(i)
                        save()
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DeckList(
    a: JSONArray,
    doc: JSONObject,
    g: JSONObject,
    refs: Map<String, JSONObject>,
    house: Boolean,
    pin: (String) -> Boolean,
    save: () -> Unit,
) {
    val rows = a.rows()
    val main = rows.filter { it.optString("area", "Main") == "Main" }
    val n = main.sumOf { it.number("count") }
    val f = g.getJSONObject("format")
    if (pin("Deck")) {
        rows.forEachIndexed { i, r ->
            val qty = r.number("count")
            Text(r.getString("name") + " × $qty · " + r.optString("area", "Main"))
            FlowRow {
                ToolButton("− copy") {
                    if (qty <= 1) a.remove(i) else r.put("count", qty - 1)
                    save()
                }
                ToolButton("+ copy") {
                    r.put("count", (qty + 1).coerceAtMost(9999))
                    save()
                }
            }
        }
    }
    if (pin("Composition")) {
        main.groupBy { refs[it.optString("ref")]?.obj("stats")?.optString("type") ?: "Unknown" }
            .forEach { (type, list) -> Text("$type · " + list.sumOf { it.number("count") }) }
    }
    if (pin("Validation")) {
        val copies = rows.groupBy { it.getString("name").trim().lowercase() }
        val exempt = f.optJSONArray("exempt")?.strings().orEmpty().map { it.lowercase() }
        val invalid =
            n !in f.optInt("deckMin", 0)..f.optInt("deckMax", Int.MAX_VALUE) ||
                copies.any {
                        (name, list) ->
                    name !in exempt && list.sumOf { it.number("count") } > f.optInt("maxCopies", Int.MAX_VALUE)
                }
        val known =
            main.size == rows.size &&
                main.all { refs[it.optString("ref")]?.optString("name") == it.optString("name") }
        val verdict =
            when {
                invalid -> "Invalid"
                house || !known || !f.optBoolean("verified") -> "Incomplete"
                main.none { refs[it.optString("ref")]?.obj("stats")?.optString("stage") == "BASIC" } ->
                    "Invalid · Basic required"
                else -> "Valid construction"
            }
        Text("$n cards · $verdict")
    }
    if (pin("Missing")) {
        val owned = doc.obj("owned")
        rows.groupBy { it.optString("ref", it.getString("name")) }.forEach { (k, list) ->
            val need = list.sumOf { it.number("count") } - owned.number(k)
            if (need > 0) {
                ToolButton("Acquire $need · " + list.first().getString("name")) {
                    owned.put(k, owned.number(k) + need)
                    save()
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Counter(
    o: JSONObject,
    label: String,
    save: () -> Unit,
) {
    val max = o.number("max", 20)
    val value = o.number("value", max).coerceAtMost(max)
    val step = o.number("step", 1)
    val history = o.list("history")

    fun change(v: Int) {
        history.put(value)
        if (history.length() > 100) history.remove(0)
        o.put("value", v.coerceIn(0, max))
        save()
    }
    Text("$label · $value / $max")
    if (LocalGlance.current)return
    FlowRow {
        ToolButton("− $label") { change(value - step) }
        ToolButton("+ $label") { change(value + step) }
        ToolButton("Undo $label") {
            if (history.length() > 0) o.put("value", history.remove(history.length() - 1))
            save()
        }
        if (!miniMode) {
            ToolButton("Reset $label") {
                o.put("value", max).put("history", JSONArray())
                save()
            }
        }
    }
    if (miniMode)return
    Field(o, "max", "Maximum (20) ", save, true)
    Field(o, "step", "Damage or recovery (1) ", save, true)
    Text(history.strings().takeLast(10).joinToString(" → "))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ManualTool(
    tool: String,
    t: JSONObject,
    save: () -> Unit,
) {
    val effects = t.list("effects")
    when (tool) {
        "Turn" -> {
            val turn = t.number("turn", 1).coerceAtLeast(1)
            val players = t.list("players").rows()
            val i = (turn - 1) % players.size.coerceAtLeast(1)
            Text(
                "Turn $turn · Round " + ((turn - 1) / players.size.coerceAtLeast(1) + 1) + " " +
                    players.getOrNull(i)?.optString("name").orEmpty(),
            )
            if (LocalGlance.current)return
            FlowRow {
                ToolButton("Next turn") {
                    t.put("turn", turn + 1)
                    effects.rows().forEach { it.put("turns", (it.number("turns") - 1).coerceAtLeast(0)) }
                    save()
                }
                ToolButton("Previous") {
                    t.put("turn", (turn - 1).coerceAtLeast(1))
                    save()
                }
                ToolButton("Reset turn") {
                    t.put("turn", 1)
                    save()
                }
            }
        }
        "Status" -> {
            ToolButton("Add status") {
                effects.put(JSONObject().put("turns", 1))
                save()
            }
            effects.rows().forEachIndexed { i, e ->
                Field(e, "name", "Effect", save)
                Field(e, "target", "Target", save)
                Field(e, "turns", "Turns", save, true)
                if (e.number("turns") == 0) Text("Expired")
                ToolButton("Remove status ${i + 1}") {
                    effects.remove(i)
                    save()
                }
            }
        }
        "Dice" -> {
            if (miniMode)Text("${t.number("dice",1)}d${t.number("sides",6)}")
            if (!miniMode) {
                Text("Companion dice")
                Field(t, "sides", "Sides (6) ", save, true)
                Field(t, "dice", "Dice (1) ", save, true)
                Field(t, "modifier", "Modifier", save)
            }
            val rolls = t.list("rolls")
            if (!LocalGlance.current) {
                ToolButton("Roll") {
                    val sides = t.number("sides", 6).coerceAtLeast(2)
                    val values = List(t.number("dice", 1).coerceIn(1, 50)) { (1..sides).random() }
                    val mod = t.optString("modifier").toIntOrNull()?.coerceIn(-999999, 999999) ?: 0
                    rolls.put("$values + ($mod) = " + (values.sum() + mod))
                    if (rolls.length() > 30) rolls.remove(0)
                    save()
                }
            }
            if (miniMode) {
                Text(rolls.strings().lastOrNull()?.substringAfterLast(" = ").orEmpty())
            } else {
                rolls.strings().takeLast(5).forEach { Text(it) }
            }
        }
    }
}
