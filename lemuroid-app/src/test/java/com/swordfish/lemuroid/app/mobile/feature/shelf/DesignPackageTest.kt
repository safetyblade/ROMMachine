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

    @Test fun shelfLooksRoundTripWithoutChangingCellsOrOtherPlayers() {
        val base = ShelfAppearance().saveNewProfile("Retain")
        val authored = CartdeckCuratedDesigns.apply(base, "c06-ascension")
        val modified =
            authored.copy(
                curatedDesignId = null,
                custom =
                    authored.custom +
                        mapOf(Adjustment.Layer.key to 7L, Adjustment.Lower.key to 4L),
            )
        val motion = MotionStyle(modified)
        assertTrue(motion.ascension && motion.rail == 5 && motion.finish == 8 && motion.second == 7)
        val targets = setOf("a", "b")
        val sections =
            ShelfLayout().sections +
                targets.map {
                    ShelfSection(it, "Room $it", listOf(ShelfCell(gameKey = it)))
                }
        val layout = ShelfLayout(sections = sections, appearance = base.scoped(targets, modified))
        val stored = decode(encode(layout))
        assertEquals(layout, stored)
        val different = stored.appearance.choosePreset("pink")
        assertTrue(MotionStyle(different.forSection("b")).ascension)
        val inherit = different.scoped(setOf("b"), null)
        assertEquals(inherit, inherit.forSection("b"))
        assertEquals(different.forSection("a"), inherit.forSection("a"))
        assertEquals(base.profiles, inherit.profiles)
        assertTrue(inherit.copy(reducedMotion = true).forSection("a").reducedMotion)
        val owner = encode(layout.copy(appearance = base))
        val players = persistPlayerShelf(owner, layout, "second")
        assertTrue(decode(players).appearance.sectionLooks.isEmpty())
        assertEquals(layout, resolvePlayerShelf(players, "second"))
    }

    @Test fun posesAndCuesAreIndependentAndPortable() {
        val tracks = CharacterCues.personalities
        assertEquals(16, tracks.size)

        fun signature(p: PoseTrack) = (0..30).map { i -> (0..3).map { p.sample(i / 30f, it) } }
        assertEquals(16, tracks.values.map(::signature).distinct().size)
        assertEquals(11, CharacterCues.events.values.map(::signature).distinct().size)
        assertEquals(
            16,
            tracks.keys.map { p ->
                (0..24).map { n -> (0..3).map { CharacterCues.accent(p, n / 24f, it) } }
            }.distinct().size,
        )
        val custom = identity.motion.toggle(CartEvent.APPLIED)
        assertTrue(custom.permits(CartEvent.LAUNCH) && !custom.permits(CartEvent.APPLIED))
        val modified = identity.copy(motion = custom)
        assertEquals(modified, CartProfileIdentity.decode(modified.encode()))
        val a = identity.copy(motion = identity.motion.copy(personality = 9, reactions = 45))
        val pack = sample().copy(identity = a)
        assertEquals(a, DesignPackage.read(DesignPackage.write(pack).inputStream()).identity)
        assertTrue(!a.motion.permits(CartEvent.PROFILE) && a.motion.permits(CartEvent.OUTFIT))
        assertEquals(null, CartProfileIdentity.decode(a.encode().substringBeforeLast(",") + ",r512"))
    }

    @Test fun backTracksTheActualEntryAndOverviewClearsTheTrail() {
        val h = StudioHistory()
        h.visit(StudioDestination.DESIGNER, StudioDestination.DESIGN_DETAILS)
        h.visit(StudioDestination.DESIGN_DETAILS, StudioDestination.CREATOR)
        h.visit(StudioDestination.CREATOR, StudioDestination.FULL_PREVIEW)
        assertEquals(StudioDestination.CREATOR, h.back())
        assertEquals(StudioDestination.DESIGN_DETAILS, h.back())
        h.visit(StudioDestination.DESIGN_DETAILS, StudioDestination.HOME)
        assertEquals(null, h.back())
    }

    @Test fun selectiveTransferPreservesDestinationAndSurvivesRestart() {
        val global = CartdeckCuratedDesigns.defaultAppearance()
        val source = CartdeckCuratedDesigns.apply(global, "c06-ascension")
        val original = CartdeckCuratedDesigns.apply(global, "c06-phantom-spirit")
        val result = original.copyParts(source, setOf(ShelfPart.CART, ShelfPart.MOTION))
        assertEquals(original.patternId, result.patternId)
        assertEquals(original.lighting, result.lighting)
        assertEquals(8, MotionStyle(result).finish)
        assertEquals(3, MotionStyle(result).direction)
        assertTrue(MotionStyle(result).rowOffset(2) > MotionStyle(result).rowOffset(1))
        val sections = listOf(ShelfSection("one", "One"), ShelfSection("two", "Two"))
        val saved = global.scoped(setOf("one"), source).scoped(setOf("two"), result)
        val layout = ShelfLayout(sections = ShelfLayout().sections + sections, appearance = saved)
        val read = decode(encode(layout)).appearance
        assertEquals(saved, read)
        assertEquals(source.patternId, read.forSection("one").patternId)
        assertEquals(result, read.forSection("two"))
        assertEquals(4, MotionStyle(read.forSection("one")).flow)
        assertEquals(read.scoped(setOf("two"), null).forSection("one"), read.forSection("one"))
    }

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
