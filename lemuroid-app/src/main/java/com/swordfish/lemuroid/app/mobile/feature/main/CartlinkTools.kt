package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

internal enum class ToolV1(val label: String) {
    STOPWATCH("Stopwatch"),
    COUNTDOWN("Countdown"),
    SPLIT("Live timer"),
    LAP("Lap"),
    SECTOR("Sector"),
    COUNTER("Counter"),
    SCORE("Score"),
    CHECKLIST("Checklist"),
    MAP("Map"),
    MARKER("Location"),
    NOTES("Notes"),
    SESSION("Exchange"),
    SEGMENT("Segment"),
    CHECKPOINT("Checkpoint"),
    SPLITS("Split list"),
    PB("Personal best"),
    DELTA("PB delta"),
    INSTRUCTIONS("Route"),
    PRACTICE("Practice"),
    SUMMARY("Summary"),
}

internal data class ToolClock(
    val base: Long = 0,
    val start: Long = -1,
    val epoch: Long = 0,
    val marks: List<Long> = emptyList(),
) {
    val running get() = start >= 0

    fun valid(
        now: Long,
        boot: Long,
    ) = !running || (now >= start && kotlin.math.abs(boot - epoch) < 2000)

    fun time(now: Long) = base + if (running) (now - start).coerceAtLeast(0) else 0

    fun toggle(
        now: Long,
        boot: Long,
    ) = if (running) copy(base = time(now), start = -1) else copy(start = now, epoch = boot)

    fun mark(now: Long): ToolClock {
        val value = time(now)
        return if (running && value > (marks.lastOrNull() ?: 0)) copy(marks = marks + value) else this
    }

    fun encode(): String = listOf(base, start, epoch).plus(marks).joinToString(",")

    companion object {
        fun read(raw: String): ToolClock =
            if (raw.isEmpty()) {
                ToolClock()
            } else {
                raw.split(",").map(String::toLong).let {
                    ToolClock(it[0], it[1], it[2], it.drop(3))
                }
            }
    }
}

internal data class ToolRoute(
    val id: String,
    val title: String,
    val category: String,
    val platform: String,
    val version: String,
    val points: List<String>,
    val guide: String = "",
) {
    val key get() = "tools.v1.$id."

    fun session(): JSONObject {
        val game = JSONObject().put("id", "ref-$id").put("title", title).put("platforms", JSONArray(listOf(platform)))
        val cat = JSONObject().put("id", "cat-$id").put("gameId", game.getString("id")).put("name", category)
        val route =
            JSONObject().put("id", "route-$id").put("categoryId", cat.getString("id"))
                .put("name", category).put("checkpoints", JSONArray(points)).put("instructions", guide)
                .put("platform", platform).put("version", version).put("timing", "RTA")
        val data =
            JSONObject().put("games", JSONArray().put(game)).put("categories", JSONArray().put(cat))
                .put("routes", JSONArray().put(route)).put("runs", JSONArray()).put("attempts", JSONArray())
        return JSONObject().put("version", 1).put("format", "cartlink.session").put("data", data)
    }

    fun submit(
        envelope: JSONObject,
        clock: ToolClock,
        practice: Int? = null,
    ) {
        val data = envelope.getJSONObject("data")
        val route = data.getJSONArray("routes").getJSONObject(0)
        val cat = data.getJSONArray("categories").getJSONObject(0)
        val end = clock.marks.last()
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        date.timeZone = TimeZone.getTimeZone("UTC")
        val stamp = date.format(Date())
        val splits = JSONArray()
        if (practice == null) {
            clock.marks.forEachIndexed { index, time ->
                splits.put(
                    JSONObject().put("name", points[index]).put("cumulativeMs", time)
                        .put("segmentMs", time - (clock.marks.getOrNull(index - 1) ?: 0)),
                )
            }
        }
        val record =
            JSONObject().put("id", UUID.randomUUID().toString()).put("gameId", cat.getString("gameId"))
                .put("categoryId", cat.getString("id")).put("platform", platform).put("version", version)
                .put("timing", "RTA").put("timeMs", end).put("splits", splits)
                .put("createdAt", stamp).put("date", stamp.take(10))
        if (practice != null) {
            data.getJSONArray("attempts").put(
                record.put("kind", "practice").put("segment", practice).put("routeId", route.getString("id")),
            )
        } else {
            data.getJSONArray("runs").put(record)
            envelope.put("personalBests", JSONArray().put(best(data)))
        }
    }

    fun best(data: JSONObject): JSONObject? {
        val runs = data.getJSONArray("runs")
        return (0 until runs.length()).map { runs.getJSONObject(it) }.filter {
            it.optString("platform") == platform && it.optString("version") == version &&
                it.optString("timing") == "RTA"
        }.minByOrNull { it.getLong("timeMs") }
    }

    companion object {
        fun fromReference(g: JSONObject): ToolRoute {
            val edition = g.getString("edition").split(" · ")
            return ToolRoute(
                g.getString("id"),
                g.getString("title"),
                g.getString("category"),
                edition.first(),
                edition.getOrNull(1) ?: "Original",
                points(g),
                g.optString("rules"),
            )
        }

        private fun points(obj: JSONObject): List<String> {
            val items = obj.getJSONArray("checkpoints")
            require(items.length() in 1..512)
            return (0 until items.length()).map {
                items.getString(it).also { name -> require(name.isNotBlank() && name.length <= 160) }
            }
        }

        fun imported(root: JSONObject): ToolRoute {
            require(root.getString("format") == "cartlink.session" && root.getInt("version") == 1)
            val data = root.getJSONObject("data")

            fun single(key: String) = data.getJSONArray(key).also { require(it.length() == 1) }.getJSONObject(0)
            val route = single("routes")
            val cat = single("categories")
            val game = single("games")
            require(
                route.getString("categoryId") == cat.getString("id") && cat.getString("gameId") == game.getString("id"),
            )
            for (key in listOf("runs", "attempts")) {
                val rows = data.getJSONArray(key)
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    require(row.getString("categoryId") == cat.getString("id"))
                    val unknown = key == "attempts" && row.optString("kind") == "abandoned"
                    require(row.getLong("timeMs") > 0 || (unknown && row.getLong("timeMs") == 0L))
                    require(row.getString("gameId") == game.getString("id"))
                    var total = 0L
                    val parts = row.getJSONArray("splits")
                    for (j in 0 until parts.length()) {
                        val part = parts.getJSONObject(j)
                        val duration = part.getLong("segmentMs")
                        require(duration > 0 && part.getString("name").isNotBlank())
                        total += duration
                        require(total == part.getLong("cumulativeMs"))
                    }
                }
            }
            return ToolRoute(
                "local-" + UUID.nameUUIDFromBytes(route.toString().toByteArray()),
                game.getString("title"),
                cat.getString("name"),
                route.optString("platform", game.getJSONArray("platforms").getString(0)),
                route.optString("version", "Original"),
                points(route),
                route.optString("instructions"),
            )
        }
    }
}
