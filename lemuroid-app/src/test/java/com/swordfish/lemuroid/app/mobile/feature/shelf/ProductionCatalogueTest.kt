package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import com.swordfish.lemuroid.app.shared.profile.CartAccessory
import com.swordfish.lemuroid.app.shared.profile.CartBackground
import com.swordfish.lemuroid.app.shared.profile.CartBody
import com.swordfish.lemuroid.app.shared.profile.CartColourway
import com.swordfish.lemuroid.app.shared.profile.CartDecal
import com.swordfish.lemuroid.app.shared.profile.CartExpression
import com.swordfish.lemuroid.app.shared.profile.CartIllustratedIcon
import com.swordfish.lemuroid.app.shared.profile.JuniorCartPreset
import com.swordfish.lemuroid.app.shared.profile.StandardCartPreset
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProductionCatalogueTest {
    @Test fun inventory() {
        val inventory =
            mapOf(
                "quick" to CartdeckCuratedDesigns.quickEditionIds,
                "designer" to CartdeckCuratedDesigns.designerCollections.map { it.id },
                "pattern" to CartdeckSurfaceDesign.patterns.keys.toList(),
                "stamp" to CartdeckSurfaceDesign.stamps.keys.toList(),
                "finish" to CartdeckSurfaceDesign.finishes.keys.toList(),
                "player" to CartdeckBannerCatalogue.banners.map { it.id },
                "section" to ProductionRecipes.sections.map { it.first },
                "lighting" to ProductionRecipes.lighting.map { it.first },
                "hardware" to ProductionRecipes.hardware.map { it.first },
                "cartridges" to ProductionRecipes.cartridges.map { it.first },
                "shelf" to ProductionRecipes.shelf.map { it.first },
                "interface" to ProductionRecipes.ui.map { it.first },
                "standard" to StandardCartPreset.entries.map { it.name },
                "junior" to JuniorCartPreset.entries.map { it.name },
                "body" to CartBody.entries.map { it.name },
                "expression" to CartExpression.entries.map { it.name },
                "accessory" to CartAccessory.entries.map { it.name },
                "decal" to CartDecal.entries.map { it.name },
                "background" to CartBackground.entries.map { it.name },
                "icon" to CartIllustratedIcon.entries.map { it.name },
                "colourway" to CartColourway.entries.map { it.name },
            )
        val folder = File("../design/custom-shelf-02")
        val limits = JSONObject(File(folder, "targets.json").readText())
        val old = JSONObject(File(folder, "baseline.json").readText())
        require(limits.length() == inventory.size)
        inventory.forEach { (kind, ids) ->
            val previous = old.getJSONArray(kind)
            val start = (0 until previous.length()).map { previous.getString(it) }
            require(
                ids.size == ids.distinct().size && ids.size <= limits.getInt(kind) && ids.containsAll(start),
            ) { kind }
            if (kind == "quick") require(ids == start && ids.size == 12)
        }
        ProductionRecipes.lighting.forEach { it.third.validate() }
        ProductionRecipes.designers.forEach {
            ShelfLayout(appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), it.id)).validate()
        }
        ProductionRecipes.sections.forEach { readStyle(styleJson(it.third)) }
        ProductionRecipes.players.forEach { require(CartdeckSurfaceDesign.validPattern(it.patternId)) }
        (ProductionRecipes.patterns + ProductionRecipes.stamps).forEach { recipe ->
            recipe.third.filterIsInstance<SurfaceVectorPrim.PathPrim>().forEach {
                androidx.compose.ui.graphics.vector.PathParser().parsePathString(it.d).toPath()
            }
        }
        File("build/reports/design/inventory.json").apply {
            parentFile!!.mkdirs()
            writeText(JSONObject(inventory).toString(2))
        }
    }
}
