package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.StandardCartPreset
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BrightEditionsTest {
    @Test fun everyRecipeAndDetailSurvivesExportAndProfileReopen() {
        val designs = CartdeckCuratedDesigns.designerCollections
        check(designs.size == 87 && CartdeckCuratedDesigns.quickEditionIds.size == 12)
        val bright = designs.filter { it.id in Studio06.details }
        check(bright.size == 12)
        val lights = Studio06.lighting.filter { it.first.startsWith("c08-") }
        check(lights.size == 24 && lights.map { it.third }.distinct().size == 24)
        val before = ShelfAppearance().saveNewProfile("Existing")
        for ((i, entry) in lights.withIndex()) {
            val id = bright[i % 12].id
            check(Studio06.details.getValue(id).keys == detailLabels.keys)
            val avatar = StandardCartPreset.valueOf(Studio06.matches.getValue(id))
            check(avatar.name.startsWith("C08_"))
            val applied = CartdeckCuratedDesigns.apply(before, id)
            check(applied.lighting.mode == "off")
            val details = detailLabels.keys.mapIndexed { n, key -> (padKeys[key] ?: key) to (0xff001122L + n) }.toMap()
            val mix = applied.copy(custom = applied.custom + details, lighting = entry.third)
            val pack =
                PortableDesign("Mixed", mix, CartProfileIdentity(avatar.identity), Studio06.sections.last().third)
            val read = DesignPackage.read(DesignPackage.write(pack).inputStream())
            val saved = read.saved()
            val reopened =
                decode(
                    encode(ShelfLayout(appearance = before.copy(profiles = before.profiles + saved))),
                ).appearance
            check(reopened.profiles.first() == before.profiles.first())
            val after = reopened.selectProfile(saved.id)
            check(after.lighting == entry.third && after.custom == mix.custom)
            check(read.identity == pack.identity && read.style == pack.style)
            check(after.detailInk("cartDetailInk") != null)
            check(after.forHandheld().custom["patternInk"] == details["padPatternInk"])
        }
    }

    @Test fun modesScopeAndRailOrdering() {
        fun recipe(name: String) = Studio06.lighting.single { it.second == name }.third
        val old = CartdeckLighting(mode = "feedback", intensity = 70, colour = 0xffabcdefL)
        check(lightingFromJson(lightingToJson(old)) == old)
        check(!lightingToJson(old).has("zoneOverrides"))
        val candy = recipe("Candy Shop")
        val combined = old.choose(candy)
        check(combined.mode == "feedback" && combined.zone("screen").colour == old.colour)
        check(combined.zoneOverrides.getValue("shelf-rail").layout == "split")
        check(combined.zone("ambient").intensity == candy.zoneOverrides.getValue("ambient").intensity)
        val aurora = recipe("Aurora Ribbon")
        val off = CartdeckLighting().choose(aurora)
        check(off.zones.none { off.active(it) })
        check(aurora.zones.none { aurora.active(it, true) })
        val rail = aurora.zone("shelf-rail").colour
        repeat(25) { check((aurora.zone("shelf-rail", it).colour == rail) == (it % 2 == 0)) }
        check(aurora.copy(intensity = 0).zone("screen").intensity == 0)
        check(aurora.copy(intensity = 100).zone("screen").intensity > aurora.zone("screen").intensity)
        check(aurora.copy(zones = emptySet()).active("screen").not())
    }

    @Test fun invalidZoneDataRejected() {
        val recipe = Studio06.lighting.last().third
        for ((k, v) in listOf("layout" to "split", "colour" to -1, "finish" to "unknown", "intensity" to 101)) {
            val json = lightingToJson(recipe)
            json.getJSONObject("zoneOverrides").getJSONObject("screen").put(k, v)
            check(runCatching { lightingFromJson(json) }.isFailure)
        }
        val json = lightingToJson(recipe)
        json.getJSONObject("zoneOverrides").put("unknown", JSONObject())
        check(runCatching { lightingFromJson(json) }.isFailure)
    }
}
