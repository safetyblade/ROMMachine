package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

data class WorkshopType(val choices: Map<TypeArea, Lettering> = emptyMap()) {
    operator fun get(area: TypeArea): Lettering =
        choices[area]
            ?: (if (area == TypeArea.Interface) choices[TypeArea.Headings] else null)
            ?: Lettering.Original

    fun json() = JSONObject().apply { choices.forEach { (key, value) -> put(key.name, value.name) } }

    companion object {
        fun read(parent: JSONObject): WorkshopType {
            if (!parent.has("typography")) return WorkshopType()
            val obj = parent.getJSONObject("typography")
            return WorkshopType(
                obj.keys().asSequence().associate {
                    TypeArea.valueOf(it) to Lettering.valueOf(obj.getString(it))
                },
            )
        }
    }
}
