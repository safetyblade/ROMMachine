package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import org.json.JSONObject
import kotlin.math.roundToInt

data class ZoneLight(
    val colour: Long,
    val intensity: Int,
    val finish: String,
    val layout: String = "uniform",
    val secondaryColour: Long? = null,
    val master: Int? = null,
) {
    fun validate(zone: String) {
        require(zone in CartdeckLighting.availableZones && intensity in 0..100 && finish in CartdeckLighting.finishes)
        require(master == null || master in 1..100)
        require(colour in 0xff000000L..0xffffffffL)
        require(
            layout == "uniform" || zone == CartdeckLighting.SHELF_RAIL && layout in listOf("split", "alternating-rows"),
        )
        require(
            if (layout == "uniform") {
                secondaryColour == null
            } else {
                secondaryColour != null && secondaryColour in 0xff000000L..0xffffffffL
            },
        )
    }

    fun json() =
        JSONObject().put("colour", colour).put("intensity", intensity).put("finish", finish)
            .put("master", master).put("layout", layout).put("secondaryColour", secondaryColour)
}

internal fun readZones(json: JSONObject): Map<String, ZoneLight> {
    if (!json.has("zoneOverrides"))return emptyMap()
    val source = json.getJSONObject("zoneOverrides")
    return source.keys().asSequence().associateWith { key ->
        val zone = source.getJSONObject(key)
        require(
            zone.keys().asSequence().all {
                it in setOf("colour", "intensity", "finish", "layout", "secondaryColour", "master")
            },
        )

        fun number(name: String): Long {
            val n = zone.get(name)
            require(n is Long || n is Int)
            return (n as Number).toLong()
        }
        ZoneLight(
            number("colour"),
            number("intensity").also { require(it in 0..100) }.toInt(),
            zone.getString("finish"),
            zone.optString("layout", "uniform"),
            if (zone.has("secondaryColour")) number("secondaryColour") else null,
            if (zone.has("master")) zone.get("master") as Int else null,
        ).also { it.validate(key) }
    }
}

internal fun CartdeckLighting.zone(
    id: String,
    row: Int = 0,
): CartdeckLighting {
    val z = zoneOverrides[id] ?: return this
    return copy(
        colour = if (z.layout == "alternating-rows" && row % 2 != 0) z.secondaryColour else z.colour,
        finish = z.finish,
        intensity = (intensity * z.intensity.toFloat() / (z.master ?: baseline)).roundToInt().coerceIn(0, 100),
        zoneOverrides = emptyMap(),
    )
}

// Keep a separate master setting and the opposite surface intact for scoped presets.
internal fun CartdeckLighting.choose(recipe: CartdeckLighting): CartdeckLighting {
    if (recipe.zoneOverrides.isEmpty() || recipe.zones.size == CartdeckLighting.availableZones.size) {
        return recipe.copy(mode = mode)
    }
    val updated =
        recipe.zoneOverrides.mapValues { (_, v) ->
            v.copy(master = intensity.coerceAtLeast(1))
        }
    return copy(zones = zones + recipe.zones, zoneOverrides = zoneOverrides + updated)
}

internal fun DrawScope.drawNeonRail(
    track: Rect,
    halo: Rect,
    light: CartdeckLighting,
    accent: Color,
    row: Int = 0,
) {
    val rail = light.zone(CartdeckLighting.SHELF_RAIL, row)
    val override = light.zoneOverrides[CartdeckLighting.SHELF_RAIL]

    fun draw(value: CartdeckLighting) = drawLightingFinish(track, value.tint(accent), value.finish, halo)
    if (override?.layout == "split") {
        val mid = track.center.x.roundToInt().toFloat()
        clipRect(right = mid) { draw(rail) }
        clipRect(left = mid) { draw(rail.copy(colour = override.secondaryColour)) }
    } else {
        draw(rail)
    }
}

internal val shelfZones = setOf(CartdeckLighting.SHELF_RAIL, "ambient", "cartridge-edge")

internal fun CartdeckLighting.ambientTint(accent: Color): Color {
    val resolved = zone("ambient")
    val tint = resolved.tint(accent)
    if ("ambient" !in zoneOverrides)return tint
    return when (resolved.finish) {
        "solid" -> tint.copy(alpha = tint.alpha * .7f)
        "neon" -> androidx.compose.ui.graphics.lerp(tint, Color.White.copy(alpha = tint.alpha), .28f)
        else -> tint
    }
}
