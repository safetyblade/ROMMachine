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
    @Test fun combinations() {
        val old = ShelfAppearance().saveNewProfile("Keep")
        val children = JuniorCartPreset.entries.filter { it.name.startsWith("C06_") }
        val adults = StandardCartPreset.entries.filter { it.name.startsWith("C07_") }
        check(adults.size == 33)
        check(Studio06.platforms.size == 20)
        check(OverlayRecipe.collections.size == 66)
        check(TypeArea.entries.all { old.lettering[it] == Lettering.Original })
        Studio06.designers.forEachIndexed { i, d ->
            val theme = CartdeckCuratedDesigns.apply(old, d.id)
            check(theme.lighting.mode == "off")
            val other = (i + 1) % Studio06.designers.size
            val mixed =
                theme.copy(
                    lettering =
                        WorkshopType(
                            TypeArea.entries.associateWith { Lettering.entries[(i + it.ordinal) % 6] },
                        ),
                    handheldStyle = Studio06.hardware[other].first,
                    custom =
                        Studio06.hardware[other].third.mapKeys { padKeys.getValue(it.key) } +
                            Studio06.ui[other].third + Studio06.shelf[other].third + Studio06.cartridges[i].third,
                    bannerId = Studio06.players[other].id,
                    lighting = Studio06.lighting[i].third,
                    stampId = "none",
                )
            val avatar =
                com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity(
                    adults[i % adults.size].identity.copy(expression = children[i % children.size].identity.expression),
                    adults[i % adults.size].suggestedIcon,
                )
            val pack = PortableDesign(d.title, mixed, avatar, Studio06.sections[other].third)
            val restored = DesignPackage.read(DesignPackage.write(pack).inputStream())
            check(restored.identity == avatar && restored.style == pack.style)
            val saved = restored.saved()
            val after = decode(encode(ShelfLayout(appearance = old.copy(profiles = old.profiles + saved)))).appearance
            check(after.profiles.first() == old.profiles.first())
            val chosen = after.selectProfile(saved.id)
            check(
                chosen.custom == mixed.custom && chosen.lighting == mixed.lighting &&
                    chosen.cartridgeStyle == mixed.cartridgeStyle && chosen.bannerId == mixed.bannerId,
            )
            check(chosen.lettering == mixed.lettering)
            check(chosen.handheldStyle == mixed.handheldStyle)
            check(chosen.forHandheld().patternId == Studio06.designers[other].patternId)
            check(chosen.forHandheld().custom["chassis"] == Studio06.hardware[other].third["chassis"])
            check(chosen.custom["cartShell"] == Studio06.cartridges[i].third["cartShell"])
            check(!chosen.lighting.active(chosen.lighting.zones.first(), true))
        }
    }

    @Test fun independentLayers() {
        val vectors = com.swordfish.lemuroid.app.shared.profile.CartyExpansionVectors
        val art = com.swordfish.lemuroid.app.shared.profile.Carty06
        val sets = listOf(art.bodies, art.expressions, art.accessories, art.decals, art.icons)
        val published = listOf(vectors.bodies, vectors.expressions, vectors.accessories, vectors.decals, vectors.icons)
        sets.zip(published).forEach {
                (layers, available) ->
            layers.forEach { (id, paths) -> check(paths.isNotEmpty() && available[id] == paths) }
        }
        val resources = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().resources
        (
            Studio06.profileArt.values + Studio06.shelfArt.values + Studio06.scenes.values +
                art.backgrounds.values
        ).forEach {
            val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeResource(resources, it))
            check(bitmap.width > 0 && bitmap.height > 0)
            bitmap.recycle()
        }
    }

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
            val expected =
                JSONObject(
                    File("../design/custom-06/activation-inventory.json").readText(),
                ).getJSONObject("categories").getJSONObject(kind)
            val required =
                listOf("preserve", "activate").flatMap {
                        field ->
                    val array = expected.getJSONArray(field)
                    (0 until array.length()).map(array::getString)
                }
            val delivered =
                JSONObject(
                    File("../design/custom-08/activation-inventory.json").readText(),
                ).getJSONObject(kind)
            val additions = delivered.getJSONArray("activate")
            // The CUSTOM-08 activation manifest includes the earlier generated IDs.
            val previousIds = required.toSet() + (0 until additions.length()).map(additions::getString)
            require(previousIds.size == delivered.getInt("expectedMinimum"))
            val living =
                JSONObject(File("../design/custom-11/activation-inventory.json").readText())
                    .optJSONObject(kind)
            val newIds =
                living?.getJSONArray("activate")?.let { rows ->
                    (0 until rows.length()).map(rows::getString)
                }.orEmpty()
            val all = previousIds + newIds
            require(
                ids.toSet() == all.toSet() && ids.size == all.size &&
                    ids.size == (living ?: delivered).getInt("expectedMinimum"),
            ) {
                "$kind missing: ${all - ids.toSet()}, extra: ${ids - all.toSet()}"
            }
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
