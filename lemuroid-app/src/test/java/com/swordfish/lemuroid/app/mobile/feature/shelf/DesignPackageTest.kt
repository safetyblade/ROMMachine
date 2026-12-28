package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignPackageTest {
    private val identity = CartProfileIdentity()

    private fun sample() =
        PortableDesign(
            "Ocean Arcade",
            CartdeckCuratedDesigns.apply(ShelfAppearance(), "ocean").copy(
                patternId = "diagonal",
                stampId = CartdeckSurfaceDesign.stamps.keys.last(),
                finishId = CartdeckSurfaceDesign.finishes.keys.last(),
                bannerId = CartdeckBannerCatalogue.banners.last().id,
                lighting = CartdeckLighting(mode = "static", colour = 0xff87def0L),
            ),
            identity,
            SectionDesigns.styles.getValue("Arcade"),
        )

    @Test fun collectionAndPersonalMotionSurviveRecipeAndPortableRoundTrips() {
        val legacy = identity.encode()
        assertTrue(legacy.startsWith("cart-v1:"))
        assertEquals(legacy, CartProfileIdentity.decode(legacy)?.encode())
        val source = sample()
        for (i in 0..17) {
            val personal = com.swordfish.lemuroid.app.shared.profile.CartyMotion(i, 150, 82, 37)
            val avatar = identity.copy(motion = personal)
            assertEquals(avatar, CartProfileIdentity.decode(avatar.encode()))
            assertEquals(null, CartProfileIdentity.decode(avatar.encode() + ",0"))
            val id = StudioEleven.designs[i % 5].id
            val a = CartdeckCuratedDesigns.apply(ShelfAppearance(), id)
            val draft = source.copy(appearance = a, identity = avatar, style = ShelfBanner(effect = 9))
            val result = DesignPackage.read(DesignPackage.write(draft).inputStream())
            assertEquals(avatar, result.identity)
            assertEquals(draft.style, result.style)
            val named = result.saved()
            val reopened = ShelfAppearance(profiles = listOf(named)).selectProfile(named.id)
            assertEquals(MotionStyle(a).finish, MotionStyle(reopened).finish)
            assertEquals(MotionStyle(a).sky, MotionStyle(reopened).sky)
            assertEquals(avatar, CartProfileIdentity.decode(requireNotNull(named.carty)))
        }
    }

    @Test fun livingCollectionRoundTripAndAccessibility() {
        val settings =
            Adjustment.entries.drop(
                Adjustment.Motion.ordinal,
            ).associate { it.key to it.bounds.last.toLong() }
        val source = sample()
        val draft = source.appearance.copy(custom = source.appearance.custom + settings)
        val read = DesignPackage.read(DesignPackage.write(source.copy(appearance = draft)).inputStream())
        assertEquals(draft.custom, read.appearance.custom)
        assertEquals(0f, MotionStyle(draft.copy(reducedMotion = true)).amount)
        assertEquals(0f, MotionStyle(draft.copy(highContrast = true)).amount)
        assertEquals(12, CartdeckCuratedDesigns.quickEditionIds.size)
        ProductionRecipes.designers.forEach { assertTrue(it.id, MotionLibrary.find(it.id) != null) }
        assertTrue(MotionLibrary.find("c06-ascension") != MotionLibrary.find("c06-phantom-spirit"))
    }

    @Test fun fineAdjustmentsAndIndependentTypeTravelWithVariants() {
        val design = sample()
        val type =
            WorkshopType(
                mapOf(TypeArea.Interface to Lettering.Retro),
                mapOf(TypeArea.Labels to 110),
                mapOf(TypeArea.Headings to 700),
            )
        val adjusted =
            design.appearance.copy(
                custom = design.appearance.custom + Adjustment.entries.associate { it.key to it.bounds.last.toLong() },
                lettering = type,
            )
        val bytes = DesignPackage.write(design.copy(appearance = adjusted))
        val imported = DesignPackage.read(bytes.inputStream()).saved()
        assertEquals(adjusted.custom, imported.custom)
        assertEquals(type, imported.lettering)
        assertEquals(WorkshopType(), WorkshopType.read(org.json.JSONObject()))
        Adjustment.entries.forEach {
            assertEquals(it.default, it.read(ShelfAppearance()))
            assertTrue(!Adjustment.valid(it.key, it.bounds.last + 1L))
        }
    }

    @Test fun offlineRoundTripAndFreshIdentity() {
        val design = sample()
        val bytes = DesignPackage.write(design)
        val restored = DesignPackage.read(bytes.inputStream())
        val original = ShelfAppearance().saveNewProfile("Existing")
        val imported = restored.saved()
        val combined = original.copy(profiles = original.profiles + imported)
        val persisted = decode(encode(ShelfLayout(appearance = combined))).appearance
        assertEquals(combined, persisted)
        assertEquals(original.activeProfileId, persisted.activeProfileId)
        assertEquals(
            design.appearance.copy(
                curatedDesignId = null,
                profiles = persisted.profiles,
                activeProfileId = imported.id,
            ),
            persisted.selectProfile(imported.id),
        )
        assertEquals(design.identity.encode(), imported.carty)
        assertEquals(design.style, imported.sectionStyle)
        assertTrue(imported.id != restored.saved().id)
        File("build/reports/design/Ocean-Arcade.cartdeckdesign").apply {
            parentFile!!.mkdirs()
            writeBytes(bytes)
        }
    }

    @Test fun strictContainerAndManifest() {
        val bytes = DesignPackage.write(sample())
        val badName = bytes.clone().apply { "../script.exe".toByteArray().copyInto(this, 30) }
        val malformed =
            listOf(
                badName,
                bytes.copyOf(52),
                bytes + byteArrayOf(1),
                bytes.clone().apply { this[8] = 8 },
                bytes.clone().apply {
                    this[14] = 0
                    this[15] = 0
                },
                bytes.clone().apply { this[lastIndex] = 1 },
                ByteArray(9 * 1024 * 1024),
            )
        malformed.forEach { bad -> assertTrue(runCatching { DesignPackage.read(bad.inputStream()) }.isFailure) }
        for (a in listOf(
            ShelfAppearance(custom = mapOf("rom" to 1L)),
            ShelfAppearance(patternId = "unknown"),
            ShelfAppearance(bannerId = "missing"),
            ShelfAppearance(lighting = CartdeckLighting(intensity = 101)),
        )) {
            assertTrue(runCatching { DesignPackage.write(sample().copy(appearance = a)) }.isFailure)
        }
    }

    @Test fun decalIsPortableAndPrivate() {
        val png =
            ByteArrayOutputStream().apply {
                val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.BLUE)
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, this)
                bitmap.recycle()
            }.toByteArray()
        val uuid = UUID.randomUUID().toString()
        val source =
            sample().copy(
                appearance = ShelfAppearance(decal = CartdeckPersonalDecal(uuid)).saveNewProfile("PRIVATE"),
                image = png,
            )
        val bytes = DesignPackage.write(source)
        assertTrue(!bytes.decodeToString().contains(uuid) && !bytes.decodeToString().contains("PRIVATE"))
        val restored = DesignPackage.read(bytes.inputStream())
        val store = CartdeckDecalStore(ApplicationProvider.getApplicationContext())
        val id = store.stageImage(restored.image!!)
        store.promote(id)
        assertTrue(id != uuid)
        assertEquals(source.appearance.decal!!.copy(assetId = id), restored.saved(id).decal)
        assertTrue(runCatching { DesignPackage.write(source.copy(image = png + "script".toByteArray())) }.isFailure)
    }

    @Test fun styledSectionsSurviveRestart() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val store = ShelfStore(context)
            val (_, after) =
                store.update { original ->
                    val layout =
                        original.reconcile(
                            mapOf("a" to "Cart A", "b" to "Cart B"),
                        ).createSection("Arcade").createSection("Racing")
                    val arcade = layout.sections[1].id
                    val placed =
                        layout.moveCell(
                            "game:a",
                            arcade,
                        ).setFacing("game:a", CartridgeFacing.FRONT).insertSpace(arcade)
                    placed.copy(
                        sections =
                            placed.sections.mapIndexed {
                                    i,
                                    section,
                                ->
                                section.copy(banner = SectionDesigns.styles.values.elementAt(i))
                            },
                    )
                }
            assertEquals(after, ShelfStore(context).read())
            assertEquals(3, after.sections.map { it.banner }.distinct().size)
        }
}
