package com.swordfish.lemuroid.app.shared.game.cheats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CheatCatalogTest {
    // Parser sentinel already used by PspPackageTest. Never submitted to an emulator.
    private val fixture = "_S ULUS-12345\n_C0 Synthetic\n_L 0x00000000 0x00000000"
    private val id = "ULUS12345"
    private val root = Files.createTempDirectory("cw-fixture").toFile().canonicalFile

    @Test
    fun importIsOffAndPersistenceIsIsolated() {
        val store = CheatSelection(root, "first", "edition", id)
        val imported = store.append(emptyList(), fixture.replace("_C0", "_C1"), true)
        assertTrue(imported.none { it.enabled })
        store.save(imported.map { it.copy(enabled = true) })
        assertTrue(CheatSelection(root, "first", "edition", id).read()!!.single().enabled)
        assertNull(CheatSelection(root, "first", "original", id).read())
        assertNull(CheatSelection(root, "first", "edition", id, installed = fixture).read())
        assertNull(CheatSelection(root, "second", "edition", id).read())
        store.save(imported)
        assertEquals(imported, store.read())
    }

    @Test
    fun refuseMalformedMismatchedUnsupportedDuplicateAndOversized() {
        val rows = CwCheat.parse(fixture, id)
        val store = CheatSelection(root, "first", "edition", id)
        store.save(rows)
        for (input in listOf(
            fixture.replace("12345", "54321"),
            fixture.replace("_L", "_M"),
            fixture.substringBefore("_L"),
            fixture.substringAfter('\n'),
            fixture + "\n" + fixture,
            " ".repeat(CwCheat.LIMIT + 1),
        )) {
            assertTrue(runCatching { store.append(emptyList(), input, true) }.isFailure)
        }
        assertTrue(runCatching { store.append(rows, fixture, true) }.isFailure)
        assertEquals(rows, store.read())
    }

    @Test
    fun originalRoundTripKeepsSaveAndUnmanagedIni() {
        val target = File(root, "PSP/Cheats/$id.ini")
        target.parentFile!!.mkdirs()
        target.writeText(fixture)
        val progress = File(root, "PSP/SAVEDATA/player")
        progress.parentFile!!.mkdirs()
        progress.writeText("untouched")
        val view = CheatProjection(root, id, false)
        view.project(fixture.replace("_C0", "_C1"))
        assertTrue(target.readText().contains("_C1"))
        assertEquals(fixture, view.installed()!!.readText())
        view.project(null)
        assertEquals(fixture, target.readText())
        assertEquals("untouched", progress.readText())
    }

    @Test
    fun editionWorkingLinkKeepsSourceAndRejectsUnexpectedTargets() {
        val target = File(root, "PSP/Cheats/$id.ini")
        target.parentFile!!.mkdirs()
        val local = File(root, "edition-cheats.ini")
        local.writeText(fixture)
        Files.createSymbolicLink(target.toPath(), local.toPath())
        val view = CheatProjection(root, id, true)
        view.project(fixture.replace("_C0", "_C1"))
        assertEquals(fixture, local.readText())
        view.project(null)
        assertEquals(local, target.canonicalFile)
        Files.delete(target.toPath())
        Files.createSymbolicLink(target.toPath(), root.toPath())
        assertTrue(runCatching { view.project(fixture) }.isFailure)
        assertEquals(root, target.canonicalFile)
    }

    @Test fun editionCatalogRoundTripWithRepeatedDefinitions() {
        // Parser stress test only. Reuse the inert sentinel, never launch these rows.
        val disc = "TEST 1234 V2"
        val data =
            "_S $disc\n" +
                (1..51).joinToString("\n") {
                    "_C${if (it <= 10)1 else 0} Option $it\n" + fixture.substringAfterLast('\n')
                }
        val file = File(root, "edition-cheats.ini").apply { writeText(data) }
        val link = File(root, "PSP/Cheats/$disc.ini")
        link.parentFile!!.mkdirs()
        Files.createSymbolicLink(link.toPath(), file.toPath())
        val projection = CheatProjection(root, disc, true)

        fun store() = CheatSelection(root, "person", "cart", disc, installed = data)
        val rows = store().defaults
        assertEquals(51, rows.size)
        assertEquals(10, rows.count { it.enabled })
        store().save(rows.mapIndexed { i, row -> if (i == 0)row.copy(enabled = false) else row })
        projection.project(CwCheat.render(disc, store().read()!!))
        assertEquals(9, CwCheat.parse(link.readText(), disc).count { it.enabled })
        store().save(store().defaults)
        assertEquals(rows, store().read())
        assertEquals(data, file.readText())
    }
}
