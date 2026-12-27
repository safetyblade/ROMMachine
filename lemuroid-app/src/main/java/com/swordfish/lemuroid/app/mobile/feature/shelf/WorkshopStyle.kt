package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnitType
import org.json.JSONObject

internal data class OverlayRecipe(
    val collection: String,
    val pattern: String,
    val seal: String,
    val ink: Long,
    val secondary: Long,
    val engraving: Long,
    val opacity: Float,
    val stampOpacity: Float,
    val repeatDp: Float,
) {
    val finish get() = pattern.removeSuffix("-pattern") + "-finish"

    companion object {
        val patterns by lazy { Studio06.overlays.associateBy { it.pattern } }
        val seals by lazy { Studio06.overlays.associateBy { it.seal } }
        val collections by lazy { Studio06.overlays.associateBy { it.collection } }
    }
}

enum class Lettering {
    Original,
    Modern,
    Retro,
    Arcade,
    Technical,
    Classic,
    ;

    fun style(base: TextStyle): TextStyle =
        when (this) {
            Original -> base
            Modern -> base.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium)
            Retro -> base.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Arcade -> base.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black)
            Technical -> base.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal)
            Classic -> base.copy(fontFamily = FontFamily.Serif)
        }
}

enum class TypeArea(val title: String) {
    Headings("Application headings"),
    Interface("Interface and navigation"),
    Sections("Shelf sections"),
    Labels("Cartridge labels"),
    Player("Player banners"),
}

data class WorkshopType(
    val choices: Map<TypeArea, Lettering> = emptyMap(),
    val sizes: Map<TypeArea, Int> = emptyMap(),
    val weights: Map<TypeArea, Int> = emptyMap(),
) {
    init {
        require(sizes.values.all { it in 90..115 })
        require(weights.values.all { it in 300..900 })
    }

    operator fun get(area: TypeArea): Lettering =
        choices[area]
            ?: (if (area == TypeArea.Interface) choices[TypeArea.Headings] else null)
            ?: Lettering.Original

    fun style(
        area: TypeArea,
        base: TextStyle,
    ): TextStyle {
        val face = get(area).style(base)
        val weight = weights[area]?.let { FontWeight(it) } ?: face.fontWeight
        val factor = (sizes[area] ?: 100) / 100f
        return face.copy(
            fontWeight = weight,
            fontSize = if (face.fontSize.type == TextUnitType.Sp) face.fontSize * factor else face.fontSize,
            lineHeight = if (face.lineHeight.type == TextUnitType.Sp) face.lineHeight * factor else face.lineHeight,
        )
    }

    fun json() =
        JSONObject().apply {
            choices.forEach { (key, value) -> put(key.name, value.name) }
            sizes.forEach { (area, value) -> put("size.${area.name}", value) }
            weights.forEach { (area, value) -> put("weight.${area.name}", value) }
        }

    companion object {
        fun read(parent: JSONObject): WorkshopType {
            if (!parent.has("typography")) return WorkshopType()
            val obj = parent.getJSONObject("typography")
            val faces = mutableMapOf<TypeArea, Lettering>()
            val sizes = mutableMapOf<TypeArea, Int>()
            val weights = mutableMapOf<TypeArea, Int>()
            obj.keys().forEach { key ->
                val area = TypeArea.valueOf(key.substringAfter('.'))
                when (key.substringBefore('.', "")) {
                    "size" -> sizes[area] = obj.get(key) as Int
                    "weight" -> weights[area] = obj.get(key) as Int
                    "" -> faces[TypeArea.valueOf(key)] = Lettering.valueOf(obj.getString(key))
                    else -> error("Unknown typography option")
                }
            }
            return WorkshopType(faces, sizes, weights)
        }
    }
}
