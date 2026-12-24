package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ToolMap(
    store: ToolStore,
    locationOnly: Boolean,
    circuit: JSONArray? = null,
) {
    val region = store["region"].ifBlank { "Delta" }
    val area = store["area"].ifBlank { "Quay" }
    val floor = store["floor"].ifBlank { "Surface" }
    val sheet = if (circuit == null) "$region.$area.$floor" else "markers"
    val raw = store[sheet]
    val markers =
        remember(raw, sheet) {
            val list = JSONArray(raw.ifEmpty { "[]" })
            if (list.length() == 0 && circuit != null) {
                val p = circuit.getJSONArray(0)
                list.put(
                    JSONObject().put("id", "tower").put("name", "Start / finish vicinity")
                        .put("category", "Reference").put("x", p.getDouble(0)).put("y", p.getDouble(1)),
                )
            }
            if (list.length() == 0) {
                list.put(
                    JSONObject().put("id", "tower").put("name", "Beacon").put("category", "Landmark")
                        .put("x", 0.4).put("y", 0.35),
                )
            }
            List(list.length()) { list.getJSONObject(it) }
        }
    val selected = markers.find { it.getString("id") == store["pick$sheet"] } ?: markers.first()
    val pinned = store["location"]
    if (miniMode) {
        if (pinned.isNotBlank())Text(pinned)
        Text(selected.optString("name"))
        if (!LocalGlance.current) {
            if (circuit != null && !locationOnly) {
                Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                    val route = Path()
                    val side = minOf(size.width, size.height)
                    for (i in 0 until circuit.length()) {
                        val coord = circuit.getJSONArray(i)
                        val px = (size.width - side) / 2 + coord.getDouble(0).toFloat() * side
                        val py = coord.getDouble(1).toFloat() * side
                        if (i == 0)route.moveTo(px, py) else route.lineTo(px, py)
                    }
                    drawPath(route, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    drawCircle(
                        Color.Yellow,
                        4.dp.toPx(),
                        Offset(
                            (size.width - side) / 2 + selected.getDouble("x").toFloat() * side,
                            selected.getDouble("y").toFloat() * side,
                        ),
                    )
                }
                Text("© Tomislav Bacinger (MIT)")
            }
            MiniNav(
                markers.indexOf(selected),
                markers.size,
                "waypoint",
            ) { store["pick$sheet"] = markers[it].getString("id") }
        }
        return
    }
    if (locationOnly) {
        Text(pinned.ifBlank { "Select a point and pin its location." })
        return
    }
    var zoom by remember(sheet) { mutableStateOf(store["z$sheet"].toFloatOrNull() ?: 1f) }
    var x by remember(sheet) { mutableStateOf(store["x$sheet"].toFloatOrNull() ?: 0.5f) }
    var y by remember(sheet) { mutableStateOf(store["y$sheet"].toFloatOrNull() ?: 0.5f) }

    fun move(
        dx: Float,
        dy: Float,
        factor: Float,
    ) {
        zoom = (zoom * factor).coerceIn(1f, 8f)
        x = (x + dx).coerceIn(0f, 1f)
        y = (y + dy).coerceIn(0f, 1f)
        store["z$sheet"] = zoom.toString()
        store["x$sheet"] = x.toString()
        store["y$sheet"] = y.toString()
    }

    fun add(
        u: Float,
        v: Float,
    ) {
        val id = UUID.randomUUID().toString()
        if (markers.size >= 128 || u !in 0f..1f || v !in 0f..1f) return
        val marker =
            JSONObject().put("id", id).put("name", "Point ${markers.size}")
                .put("category", "Custom").put("x", u.toDouble()).put("y", v.toDouble())
        store[sheet] = JSONArray(markers + marker).toString()
        store["pick$sheet"] = id
    }
    val layer = store["grid"] == "yes"
    if (circuit == null) {
        Text("Tide Isles · synthetic map")
        FlowRow {
            ToolButton(region) { store["region"] = if (region == "Delta") "Ridge" else "Delta" }
            ToolButton(area) { store["area"] = if (area == "Quay") "Reef" else "Quay" }
            ToolButton(floor) { store["floor"] = if (floor == "Surface") "Vault" else "Surface" }
            ToolButton("Grid") { store.toggle("grid") }
        }
    } else {
        Text("Real layout · approximate · © Tomislav Bacinger (MIT)")
    }
    val frame = if (circuit == null) Modifier.fillMaxWidth().height(160.dp) else Modifier.fillMaxWidth().aspectRatio(1f)
    Canvas(
        frame.clipToBounds()
            .pointerInput(sheet) {
                detectTransformGestures { _, pan, factor, _ ->
                    move(-pan.x / size.width / zoom, -pan.y / size.height / zoom, factor)
                }
            }.pointerInput(sheet, raw) {
                detectTapGestures { tap ->
                    val u = x + (tap.x / size.width - 0.5f) / zoom
                    val v = y + (tap.y / size.height - 0.5f) / zoom
                    val hit =
                        markers.find {
                            kotlin.math.hypot(it.getDouble("x") - u, it.getDouble("y") - v) * zoom < 0.055
                        }
                    if (hit == null) add(u, v) else store["pick$sheet"] = hit.getString("id")
                }
            },
    ) {
        fun point(
            u: Float,
            v: Float,
        ) = Offset(((u - x) * zoom + .5f) * size.width, ((v - y) * zoom + .5f) * size.height)
        if (circuit != null) {
            drawRect(Color(0xff17191e))
            val route = Path()
            for (i in 0 until circuit.length()) {
                val coord = circuit.getJSONArray(i)
                val at = point(coord.getDouble(0).toFloat(), coord.getDouble(1).toFloat())
                if (i == 0) route.moveTo(at.x, at.y) else route.lineTo(at.x, at.y)
            }
            drawPath(route, Color(0xffff5050), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
        } else {
            drawRect(if (floor == "Vault") Color(0xff312d48) else Color(0xff143a51))
            val seed = kotlin.random.Random(sheet.hashCode())
            // All geometry lives in sheet coordinates so that a resize cannot displace a landmark.
            val colors = listOf(0xff245a70, 0xff347e87, 0xffd4bb85, 0xff549476, 0xff246a61, 0xff184f50)

            fun island(
                u: Float,
                v: Float,
                radius: Float,
            ) {
                val phase = seed.nextDouble() * 6.28
                val coastline =
                    List(80) { index ->
                        val a = index * Math.PI / 40
                        val r =
                            radius * (1 + .19 * sin(3 * a + phase) + .13 * cos(5 * a) + .05 * sin(13 * a + phase))
                        Offset((r * cos(a)).toFloat(), (1.4 * r * sin(a)).toFloat())
                    }
                colors.forEachIndexed { level, color ->
                    val contour = Path()
                    val scale = 1.2f - level * .16f
                    coastline.forEachIndexed { index, offset ->
                        val pos = point(u + offset.x * scale, v + offset.y * scale)
                        if (index == 0) contour.moveTo(pos.x, pos.y) else contour.lineTo(pos.x, pos.y)
                    }
                    contour.close()
                    drawPath(contour, Color(color))
                }
            }
            island(.37f, .38f, .15f)
            island(.7f, .72f, .14f)
            island(.79f, .23f, .06f)
            island(.19f, .82f, .07f)
            repeat(16) { index ->
                val f = index / 16f
                drawCircle(
                    Color(0xfff9db9d),
                    1.5.dp.toPx(),
                    point(.4f + .3f * f, .35f + .37f * f + .045f * sin(f * 6.28f)),
                )
            }
        }
        if (layer) {
            for (i in 0..10) {
                drawLine(Color.LightGray, point(i / 10f, 0f), point(i / 10f, 1f))
                drawLine(Color.LightGray, point(0f, i / 10f), point(1f, i / 10f))
            }
        }
        markers.forEach {
            val center = point(it.getDouble("x").toFloat(), it.getDouble("y").toFloat())
            drawCircle(Color.Black, 9.dp.toPx(), center)
            drawCircle(if (it == selected) Color.Yellow else Color.White, 6.dp.toPx(), center)
        }
    }
    FlowRow {
        ToolButton("+") { move(0f, 0f, 1.5f) }
        ToolButton("−") { move(0f, 0f, .67f) }
        ToolButton("←") { move(-.1f / zoom, 0f, 1f) }
        ToolButton("→") { move(.1f / zoom, 0f, 1f) }
        ToolButton("↑") { move(0f, -.1f / zoom, 1f) }
        ToolButton("↓") { move(0f, .1f / zoom, 1f) }
        ToolButton("Place at centre") { add(x, y) }
        ToolButton("Next point") {
            store["pick$sheet"] = markers[(markers.indexOf(selected) + 1) % markers.size].getString("id")
        }
    }
    val id = selected.getString("id")

    fun edit(
        field: String,
        value: String,
    ) {
        selected.put(field, value.take(80))
        if (store["locationId"] == "$sheet.$id") {
            store["location"] = "$sheet · ${selected.getString("name")} · " +
                "${selected.getDouble("x")}, ${selected.getDouble("y")}"
        }
        store[sheet] = JSONArray(markers).toString()
    }
    for (field in listOf("name", "category")) {
        OutlinedTextField(selected.getString(field), { edit(field, it) }, label = { Text(field) })
    }
    if (circuit != null) {
        OutlinedTextField(
            selected.optString("note"),
            { edit("note", it) },
            label = { Text("Line, brake or hazard notes") },
        )
        FlowRow {
            listOf("Sector", "Corner", "Braking", "Overtake", "Hazard", "Position").forEach { item ->
                ToolButton(item) { edit("category", item) }
            }
        }
    }
    Text(selected.optString("status", "Unvisited"))
    FlowRow {
        listOf("Visited", "Completed", "Attention").forEach { label ->
            ToolButton(label) { edit("status", label) }
        }
        ToolButton("Pin location") {
            store["locationId"] = "$sheet.$id"
            store["location"] = "$sheet · ${selected.getString("name")} · " +
                "${selected.getDouble("x")}, ${selected.getDouble("y")}"
        }
        if (id != "tower") {
            ToolButton("Remove") {
                store[sheet] = JSONArray(markers - selected).toString()
                if (store["locationId"] == "$sheet.$id")store["location"] = ""
            }
        }
    }
}
