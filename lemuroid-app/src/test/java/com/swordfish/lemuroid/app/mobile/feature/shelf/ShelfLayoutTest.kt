package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ShelfLayoutTest {
    @Test fun reconciliationReusesOnlyUnchangedCellsAndValidatesAcrossSections() {
        val start = ShelfLayout().reconcile(linkedMapOf("a" to "A", "b" to "B"))
        val next = start.reconcile(linkedMapOf("a" to "A", "b" to "Renamed", "c" to "C"))
        val cells = next.sections.single().cells
        assertTrue(cells.first() === start.sections.single().cells.first())
        assertEquals(listOf("A", "Renamed", "C"), cells.map { it.titleHint })
        assertEquals("B", start.sections.single().cells.last().titleHint)
        for (invalid in listOf(cells.first().copy(id = "other"), cells.first().copy(gameKey = "other"))) {
            assertThrows(IllegalArgumentException::class.java) {
                next.copy(sections = next.sections + ShelfSection("more", "More", listOf(invalid))).validate()
            }
        }
    }

    @Test fun clipPanelSurvivesReloadAndUnknownModesUseNative() {
        for (mode in ClipPanelMode.entries) {
            val panel =
                ClipPanel(
                    mode,
                    0xFFFE3901L,
                    if (mode.animated) {
                        mapOf(
                            "${mode.name}.Primary" to 0xFF21FF39L,
                            "${mode.name}.Highlight" to 0xFFFF0033L,
                            "${mode.name}.Background" to 0xFF001122L,
                        )
                    } else {
                        emptyMap()
                    },
                )
            val switched = panel.copy(mode = ClipPanelMode.BLACK)
            assertEquals(
                panel,
                decode(
                    encode(ShelfLayout(appearance = ShelfAppearance(clipPanel = switched))),
                ).appearance.clipPanel.copy(mode = mode),
            )
            val json = encode(ShelfLayout(appearance = ShelfAppearance(clipPanel = panel)))
            assertEquals(panel, decode(json).appearance.forHandheld().clipPanel)
            assertEquals(ClipPanelMode.NATIVE, decode(json.replace(mode.name, "UNKNOWN")).appearance.clipPanel.mode)
        }
    }

    @Test fun shelfKeysRemainByteCompatibleWithExistingLibraries() {
        for (i in 0..127) {
            val uri = "content://test/ゲーム/Disc $i"
            val legacy =
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("gba\u0000" + uri).toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            assertEquals(legacy, shelfGameKey("gba", uri))
        }
    }

    @Test
    fun visibleCellLookupKeepsSectionOrderAndGaps() {
        val gap = ShelfCell("gap", emptyRow = true)
        val game = ShelfCell("game", "key", facing = CartridgeFacing.FRONT)
        val sections = listOf(ShelfSection("a", "A", listOf(gap)), ShelfSection("b", "B", listOf(game)))
        assertEquals(game, sections.findShelfCell("game"))
        assertEquals(gap, sections.findShelfCell("gap"))
        assertEquals(null, sections.findShelfCell("filtered"))
    }

    @Test fun removeAllSpacesKeepsOrderSectionsAndAppearance() {
        var layout =
            ShelfLayout()
                .reconcile(mapOf("a" to "Zelda", "b" to "Animal", "c" to "Mario"))
                .createSection("My Games")
        val section = layout.sections.last().id
        layout =
            layout.insertSpace(ShelfLayout.UNSORTED, "game:b")
                .insertSpace(ShelfLayout.UNSORTED, row = true)
                .moveCell("game:c", section)
                .insertSpace(section)
        val expected = layout.sections.map { it.id to it.cells.mapNotNull { cell -> cell.gameKey } }
        val compact = layout.removeAllSpaces()
        assertEquals(expected, compact.sections.map { it.id to it.cells.mapNotNull { cell -> cell.gameKey } })
        assertTrue(compact.sections.all { it.cells.all { cell -> cell.gameKey != null } })
        assertEquals(layout.appearance, compact.appearance)
        assertEquals(compact, compact.removeAllSpaces())
        assertEquals(compact, decode(encode(compact)))
    }

    @Test fun autoArrangeSortsWithinSectionsDeterministically() {
        var layout =
            ShelfLayout()
                .reconcile(
                    linkedMapOf("z" to "Zelda", "c" to "Chrono", "a" to "Animal", "m" to "Mario"),
                )
                .createSection("Manual")
        val section = layout.sections.last().id
        layout = layout.moveCell("game:m", section).insertSpace(ShelfLayout.UNSORTED, "game:a")
        val title = layout.autoArrange(ShelfArrangeMode.TITLE_A_TO_Z)
        assertEquals(listOf("a", "c", "z"), title.sections.first().cells.map { it.gameKey })
        assertEquals(listOf("m"), title.sections.last().cells.map { it.gameKey })
        assertEquals(layout.sections.map { it.id }, title.sections.map { it.id })
        val systems = mapOf("z" to "snes", "c" to "gba", "a" to "ps2", "m" to "gba")
        val console = layout.autoArrange(ShelfArrangeMode.CONSOLE_THEN_TITLE, systems)
        assertEquals(listOf("c", "a", "z"), console.sections.first().cells.map { it.gameKey })
        assertEquals(console, console.autoArrange(ShelfArrangeMode.CONSOLE_THEN_TITLE, systems))
        assertEquals(setOf("a", "z", "c", "m"), console.sections.flatMap { it.cells }.mapNotNull { it.gameKey }.toSet())
    }

    @Test fun movingIntoVisualPaddingDoesNotPersistExtraSlots() {
        val layout = ShelfLayout().reconcile(mapOf("a" to "A", "b" to "B", "c" to "C"))
        val moved = layout.moveCell("game:a", ShelfLayout.UNSORTED)
        assertEquals(listOf("b", "c", "a"), moved.sections.first().cells.map { it.gameKey })
        assertEquals(0, moved.sections.first().cells.count { it.gameKey == null })
        assertEquals(3, moved.sections.first().rows(5).single().cells.size)
        assertEquals(3, decode(encode(moved)).sections.first().cells.size)
    }

    @Test fun missingAndReindexedGamesKeepIdentityAndEmptyRows() {
        val a = shelfGameKey("gb", "content://rom/a")
        val b = shelfGameKey("gba", "content://rom/b")
        var layout = ShelfLayout().reconcile(mapOf(a to "A", b to "B"))
        layout = layout.insertSpace(ShelfLayout.UNSORTED, "game:$b").insertSpace(ShelfLayout.UNSORTED, row = true)
        val cells = layout.sections.single().cells
        assertEquals(cells, layout.reconcile(emptyMap()).sections.single().cells)
        val restored = layout.reconcile(mapOf(a to "Custom A", b to "B"))
        assertEquals(cells.map { it.id }, restored.sections.single().cells.map { it.id })
        assertEquals("Custom A", restored.sections.single().cells.first().titleHint)
        for (columns in listOf(1, 3, 5, 12)) assertEquals(
            1,
            restored.sections.single().rows(columns).count {
                it.intentionalEmpty
            },
        )
        assertNotEquals(a, shelfGameKey("gba", "content://rom/a"))
    }

    @Test fun completeRefreshRemovesGhostCartridgesAndPreservesExplicitSpaces() {
        val games = mapOf("a" to "A", "b" to "B", "c" to "C", "d" to "D")
        var layout = ShelfLayout().reconcile(games)
        layout = layout.insertSpace(ShelfLayout.UNSORTED, "game:b")
        layout = layout.insertSpace(ShelfLayout.UNSORTED, row = true)
        layout = layout.createSection("Fighting")
        layout = layout.moveCell("game:d", layout.sections.last().id)
        val sectionId = layout.sections.last().id
        val reserved = layout.sections.first().cells.filter { it.gameKey == null }
        val pruned = layout.reconcile(mapOf("a" to "A", "c" to "C", "d" to "D"), removeMissing = true)
        assertEquals(listOf("a", null, "c", null), pruned.sections.first().cells.map { it.gameKey })
        assertEquals(reserved.map { it.id }, pruned.sections.first().cells.filter { it.gameKey == null }.map { it.id })
        assertEquals(listOf("d"), pruned.sections.last().cells.mapNotNull { it.gameKey })
        assertEquals(sectionId, pruned.sections.last().id)
        assertEquals(1, pruned.sections.first().rows(5).count { it.intentionalEmpty })
        assertEquals(pruned, pruned.reconcile(mapOf("a" to "A", "c" to "C", "d" to "D"), removeMissing = true))
        val readded = pruned.reconcile(games)
        assertEquals("b", readded.sections.first().cells.last().gameKey)
    }

    @Test fun visibleShelfOmitsRemovedAndRetiredGamesWithoutWritingLayout() {
        val games = mapOf("a" to "Alpha", "b" to "Bravo", "c" to "Charlie", "d" to "Delta")
        var persisted = ShelfLayout().reconcile(games)
        persisted =
            persisted.insertSpace(ShelfLayout.UNSORTED, "game:b")
                .insertSpace(ShelfLayout.UNSORTED, row = true)
        persisted = persisted.createSection("Favorites")
        persisted = persisted.moveCell("game:d", persisted.sections.last().id)
        val original = decode(encode(persisted))

        // Room no longer contains B or D. The layout still preserves their
        // identities until a verified indexing transaction resolves them.
        val visible = persisted.visibleSections(setOf("a", "c"))
        assertEquals(listOf("a", null, "c", null), visible.first().cells.map { it.gameKey })
        assertEquals(emptyList<String?>(), visible.last().cells.map { it.gameKey })
        assertEquals(
            persisted.sections.first().cells.filter { it.gameKey == null }.map { it.id },
            visible.first().cells.filter { it.gameKey == null }.map { it.id },
        )
        for (columns in listOf(1, 3, 5, 12)) {
            assertEquals(1, visible.first().rows(columns).count { it.intentionalEmpty })
            assertTrue(visible.first().rows(columns).flatMap { it.cells }.none { it.gameKey == "b" })
        }
        assertEquals(original, persisted)
        assertEquals(original, decode(encode(persisted)))
        // If the ROM is reindexed before permanent cleanup, it returns in
        // its original position with no save-identity or layout migration.
        assertEquals(persisted.sections, persisted.visibleSections(games.keys))
    }

    @Test fun retiredIdentityCannotLeaveAVisibleUnavailableTile() {
        val retired = retiredShelfKey("uuid-123")
        val layout = ShelfLayout().reconcile(mapOf("live" to "Live", retired to "Removed"))
        val visible = layout.visibleSections(setOf("live"))
        assertEquals(listOf("live"), visible.single().cells.map { it.gameKey })
        assertEquals(listOf("live", retired), layout.sections.single().cells.map { it.gameKey })
    }

    @Test fun incompleteOrFailedRefreshDoesNotDeleteMissingCartridgeCells() {
        val previous = ShelfLayout().reconcile(mapOf("a" to "A", "b" to "B"))
        val incompleteIndex = previous.reconcile(mapOf("a" to "A"))
        assertEquals(previous, incompleteIndex)
        val confirmed = previous.reconcile(mapOf("a" to "A"), removeMissing = true)
        assertEquals(listOf("a"), confirmed.sections.first().cells.mapNotNull { it.gameKey })
    }

    @Test fun movingAcrossSectionsSwapsVacancyAndDeleteRehomesEverything() {
        var layout = ShelfLayout().reconcile(mapOf("a" to "A", "b" to "B")).createSection("Favourites")
        val target = layout.sections.last().id
        layout = layout.insertSpace(target)
        val gap = layout.sections.last().cells.single()
        layout = layout.moveCell("game:a", target, gap.id)
        assertEquals(gap, layout.sections.first().cells.first())
        assertEquals("a", layout.sections.last().cells.single().gameKey)
        layout = layout.insertSpace(target, row = true).deleteSection(target)
        assertEquals(setOf("a", "b"), layout.sections.single().cells.mapNotNull { it.gameKey }.toSet())
        assertEquals(2, layout.sections.single().cells.count { it.gameKey == null })
        assertThrows(IllegalArgumentException::class.java) { layout.deleteSection(ShelfLayout.UNSORTED) }
    }

    @Test fun atomicStoreSerializesConcurrentWritersAndSurvivesReload() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val path = File(context.filesDir, "cartdeck/shelf-layout-v1.json")
            path.parentFile?.deleteRecursively()
            val stores = List(12) { ShelfStore(context) }
            stores.mapIndexed {
                    index,
                    store,
                ->
                async { store.update { it.createSection("Section $index") } }
            }.awaitAll()
            val restored = ShelfStore(context).read()
            assertEquals(13, restored.sections.size)
            assertEquals(12L, restored.revision)
            assertEquals(restored, decode(encode(restored)))
            val invalid = "{\"version\":999}"
            path.writeText(invalid)
            assertThrows(
                IllegalArgumentException::class.java,
            ) { runBlocking { stores.first().update { ShelfLayout() } } }
            assertEquals(invalid, path.readText())
        }

    @Test fun v1AppearanceLoadsWithoutLosingSectionsCellsOrCustomColours() {
        var old = ShelfLayout().reconcile(mapOf("a" to "A")).createSection("Racing")
        old = old.insertSpace(ShelfLayout.UNSORTED, row = true)
        val legacyAppearance =
            ShelfAppearance(
                edition = "pink",
                custom = mapOf("chassis" to 0xFF1299AAL),
                highContrast = true,
                reducedMotion = true,
            )
        old = old.copy(appearance = legacyAppearance)
        val json = org.json.JSONObject(encode(old))
        val a = json.getJSONObject("appearance")
        a.remove("appearanceVersion")
        a.remove("profiles")
        a.remove("activeProfileId")
        val restored = decode(json.toString())
        assertEquals(old, restored)
        assertEquals(1, restored.sections.first().cells.count { it.emptyRow })
        assertEquals(0xFF1299AAL, restored.appearance.custom["chassis"])
        assertEquals(true, restored.appearance.highContrast)
        assertEquals(true, restored.appearance.reducedMotion)
    }

    @Test fun threePresetsAndNamedProfilesRoundTripAtomicallyWithoutReorderingGames() {
        val base =
            ShelfLayout()
                .reconcile(mapOf("gba-a" to "Atlas", "gb-b" to "Archive"))
                .insertSpace(ShelfLayout.UNSORTED)
                .createSection("My favourites")
        val named =
            base.appearance
                .choosePreset("green")
                .copy(custom = mapOf("accent" to 0xFFD4F47DL))
                .saveNewProfile("Moss", now = 100L)
        val second =
            named.choosePreset("pink")
                .copy(custom = mapOf("button" to 0xFF793653L))
                .saveNewProfile("Berry", now = 200L)
        assertEquals(2, second.profiles.size)
        assertEquals("pink", second.edition)
        assertEquals("Moss", second.selectProfile(named.profiles.single().id).profiles.first().name)
        val persisted = decode(encode(base.copy(appearance = second)))
        assertEquals(base.sections, persisted.sections)
        assertEquals(second, persisted.appearance)
        val first = persisted.appearance.selectProfile(named.profiles.first().id)
        assertEquals("green", first.edition)
        assertEquals(0xFFD4F47DL, first.custom["accent"])
        val removed = first.removeProfile(named.profiles.first().id)
        assertEquals(null, removed.activeProfileId)
        assertEquals(1, removed.profiles.size)
        assertEquals("green", removed.edition)
        assertEquals(emptyMap<String, Long>(), removed.choosePreset("original").custom)
    }

    @Test fun curatedDesignIsReversibleAndNeverOverwritesSavedUserAppearances() {
        val baseline =
            ShelfLayout()
                .reconcile(mapOf("gba-a" to "Game A", "psx-b" to "Game B"))
                .insertSpace(ShelfLayout.UNSORTED)
        val owned =
            baseline.appearance.choosePreset("pink")
                .copy(custom = mapOf("accent" to 0xFFBEDAAAL))
                .saveNewProfile("My Pink", now = 150L)
        val selected = CartdeckCuratedDesigns.apply(owned, CartdeckCuratedDesigns.STEALTH_ACID_ID)
        assertEquals(CartdeckCuratedDesigns.STEALTH_ACID_ID, selected.curatedDesignId)
        assertEquals("original", selected.edition)
        assertEquals(0xFF151C20L, selected.custom["chassis"])
        assertEquals(0xFF9BC74AL, selected.custom["accent"])
        assertEquals(null, selected.activeProfileId)
        assertEquals(owned.profiles, selected.profiles)

        val persisted = decode(encode(baseline.copy(appearance = selected)))
        assertEquals(baseline.sections, persisted.sections)
        assertEquals(selected, persisted.appearance)

        val backToBase = persisted.appearance.choosePreset("original")
        assertEquals(null, backToBase.curatedDesignId)
        assertTrue(backToBase.custom.isEmpty())
        val backToUser = persisted.appearance.selectProfile(owned.profiles.single().id)
        assertEquals(null, backToUser.curatedDesignId)
        assertEquals(0xFFBEDAAAL, backToUser.custom["accent"])
        val myAcid = persisted.appearance.saveNewProfile("My Acid", now = 200L)
        assertEquals(null, myAcid.curatedDesignId)
        assertEquals(2, myAcid.profiles.size)
        assertEquals(selected.custom, myAcid.profiles.last().custom)
        assertEquals(owned.profiles.first(), myAcid.profiles.first())
    }

    @Test fun curatedDesignPaletteMeetsShelfContrastAndOldV2DataStillLoads() {
        for (design in CartdeckCuratedDesigns.designs) {
            val selected = CartdeckCuratedDesigns.apply(ShelfAppearance(), design.id)
            val colours = shelfMaterials(selected)
            assertTrue(colorContrast(colours.sectionText, colours.shelfBackboard) >= 4.5f)
            assertTrue(colorContrast(colours.focusOutline, colours.shelfBackboard) >= 3f)
            assertTrue(colorContrast(colours.focusOutline, colours.vacantCell) >= 3f)
        }

        val legacy =
            ShelfLayout().copy(
                appearance =
                    ShelfAppearance()
                        .choosePreset("green")
                        .copy(custom = mapOf("button" to 0xFF223344L))
                        .saveNewProfile("Old style", now = 12L),
            )
        val json = org.json.JSONObject(encode(legacy))
        json.getJSONObject("appearance").apply {
            put("appearanceVersion", 2)
            remove("curatedDesignId")
        }
        val migrated = decode(json.toString())
        assertEquals(legacy, migrated)
        assertEquals(legacy, decode(encode(migrated)))
    }

    @Test
    fun stealthAcidPatternsAndStampsSurviveLocalSaveAndLegacyMigration() {
        val base =
            ShelfLayout()
                .reconcile(mapOf("gba-1" to "Cartridge one"))
                .insertSpace(ShelfLayout.UNSORTED, row = true)
        val curated =
            CartdeckCuratedDesigns.apply(
                base.appearance,
                CartdeckCuratedDesigns.STEALTH_ACID_ID,
            )
        assertEquals(CartdeckSurfaceDesign.PATTERN_TACTICAL_GRID, curated.patternId)
        assertEquals(CartdeckSurfaceDesign.STAMP_CHEVRON, curated.stampId)
        assertEquals(CartdeckCuratedDesigns.STEALTH_ACID_ID, curated.curatedDesignId)

        val mine =
            curated.copy(
                patternId = CartdeckSurfaceDesign.PATTERN_CAMO,
                stampId = CartdeckSurfaceDesign.STAMP_SMILEY,
            ).saveNewProfile("My Camo", now = 321L)
        assertEquals(null, mine.curatedDesignId)
        assertEquals(CartdeckSurfaceDesign.PATTERN_CAMO, mine.profiles.single().patternId)
        val persisted = decode(encode(base.copy(appearance = mine)))
        assertEquals(base.sections, persisted.sections)
        assertEquals(mine, persisted.appearance)
        val selected = persisted.appearance.selectProfile(mine.profiles.single().id)
        assertEquals(CartdeckSurfaceDesign.STAMP_SMILEY, selected.stampId)
        assertEquals(CartdeckSurfaceDesign.PATTERN_CAMO, selected.patternId)
        val reset = selected.choosePreset("green")
        assertEquals(CartdeckSurfaceDesign.PATTERN_NONE, reset.patternId)
        assertEquals(CartdeckSurfaceDesign.STAMP_NONE, reset.stampId)
        assertEquals(mine.profiles, reset.profiles)

        val previous = org.json.JSONObject(encode(base))
        previous.getJSONObject("appearance").apply {
            remove("patternId")
            remove("stampId")
        }
        assertEquals(base, decode(previous.toString()))
        assertEquals(2, previous.getJSONObject("appearance").getInt("appearanceVersion"))
    }

    @Test
    fun unknownDecorativeOptionsCannotCorruptSavedAppearances() {
        assertThrows(IllegalArgumentException::class.java) {
            ShelfLayout(appearance = ShelfAppearance(patternId = "nonexistent")).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            ShelfLayout(appearance = ShelfAppearance(stampId = "nonexistent")).validate()
        }
    }

    @Test fun unsupportedAppearanceSchemaNeverSilentlyOverwritesUserData() {
        val json = org.json.JSONObject(encode(ShelfLayout()))
        json.getJSONObject("appearance").put("appearanceVersion", 999)
        assertThrows(IllegalArgumentException::class.java) { decode(json.toString()) }
    }

    @Test fun canonicalAndCustomFinishesHaveReadableTextAndFocus() {
        for (edition in listOf("original", "pink", "green")) {
            val colors = shelfMaterials(ShelfAppearance(edition = edition))
            assertTrue(colorContrast(colors.sectionText, colors.shelfBackboard) >= 4.5f)
            assertTrue(colorContrast(colors.focusOutline, colors.shelfBackboard) >= 3f)
            assertTrue(colorContrast(colors.focusOutline, colors.vacantCell) >= 3f)
        }
        val custom =
            shelfMaterials(
                ShelfAppearance(
                    custom =
                        mapOf(
                            "shelfBackboard" to 0xFFFFFFFF,
                            "vacantCell" to 0xFFEEEEEE,
                            "sectionText" to 0xFFFFFFFF,
                            "focusOutline" to 0xFFFFFFFF,
                        ),
                ),
            )
        assertTrue(colorContrast(custom.sectionText, custom.shelfBackboard) >= 4.5f)
        assertTrue(colorContrast(custom.focusOutline, custom.vacantCell) >= 3f)
    }

    @Test fun optionalBannerAndPresentationPreserveLegacyIdentity() {
        val original =
            ShelfLayout().reconcile(mapOf("a" to "A", "b" to "B"))
                .setFacing("game:a", CartridgeFacing.FRONT).insertSpace(ShelfLayout.UNSORTED, "game:b")
        val legacy = encode(original)
        assertTrue(!org.json.JSONObject(legacy).getJSONArray("sections").getJSONObject(0).has("banner"))
        assertEquals(original, decode(legacy))
        val banner = ShelfBanner(icon = "♥", accent = "Pine", image = "content://fixture/photo")
        val styled =
            original.copy(
                sections =
                    original.sections.map {
                        it.copy(banner = banner, presentation = CartridgeFacing.SPINE)
                    },
            )
        val restored = decode(encode(styled))
        assertEquals(styled, restored)
        val visible = restored.visibleSections(setOf("a", "b")).single()
        assertTrue(visible.cells.all { it.facing == CartridgeFacing.SPINE })
        assertEquals(original.sections.single().cells, restored.sections.single().cells)
        val player = styled.copy(appearance = styled.appearance.copy(reducedMotion = true))
        val saved = persistPlayerShelf(legacy, player, "visitor")
        assertEquals(player, resolvePlayerShelf(saved, "visitor"))
        assertEquals(original.appearance, resolvePlayerShelf(saved, "other").appearance)
        assertEquals(original.sections.single().cells, resolvePlayerShelf(saved, "other").sections.single().cells)
    }

    @Test fun shelfDragDoesNotEatAnAdjacentSpaceOrOverwriteStaleTargets() {
        val base =
            ShelfLayout().reconcile((1..2000).associate { it.toString() to "Game $it" })
                .insertSpace(ShelfLayout.UNSORTED, "game:4").createSection("Next")
        val space = base.sections.first().cells[3]
        val placed = base.place("game:1", DropPosition(ShelfLayout.UNSORTED, space.id))
        assertEquals(listOf("2", "3", "1", null), placed.sections.first().cells.take(4).map { it.gameKey })
        val moved = placed.place("game:2000", DropPosition(ShelfLayout.UNSORTED, space.id, true))
        assertEquals("2000", moved.sections.first().cells[3].gameKey)
        assertEquals(space, moved.sections.first().cells.last())
        assertEquals(moved, moved.place("game:2", DropPosition("missing", null)))
        assertEquals(moved, moved.place("game:2", DropPosition(ShelfLayout.UNSORTED, "missing")))
        val destination = base.sections.last().id
        val back = moved.place("game:2", DropPosition(destination, null)).deleteSection(destination)
        assertEquals(base.sections.first().cells.toSet(), back.sections.single().cells.toSet())
    }
}
