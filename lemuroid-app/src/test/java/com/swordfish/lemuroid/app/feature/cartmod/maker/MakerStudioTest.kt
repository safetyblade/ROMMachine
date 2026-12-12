package com.swordfish.lemuroid.app.feature.cartmod.maker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MakerStudioTest {
    private val uuidA = "11111111-1111-1111-1111-111111111111"
    private val uuidB = "22222222-2222-2222-2222-222222222222"

    private fun studioWithProject(): MakerStudio {
        val studio = MakerStudio()
        assertTrue(studio.create("Alpha", 16, 16, "gbc", uuidA, 100L).succeeded)
        return studio
    }

    @Test
    fun createRejectsContractViolationsVerbatim() {
        val studio = MakerStudio()
        val outcome = studio.create("Bad", 0, 16, "gbc", uuidA, 100L)
        assertFalse(outcome.succeeded)
        assertEquals(
            MakerProjectContract.validate(MakerProjectContract.newProject(uuidA, "Bad", 0, 16)),
            outcome.errors,
        )
        assertNull(studio.open(uuidA))
    }

    @Test
    fun duplicateGetsFreshIdentityAndNoSharedReceipts() {
        val studio = studioWithProject()
        assertTrue(studio.packageProject(uuidA, "fixture-a", 500L).succeeded)
        val copy = studio.duplicate(uuidA, uuidB, 600L)
        assertTrue(copy.succeeded)
        assertNotEquals(uuidA, copy.project!!.project.uuid)
        assertTrue(copy.project.packageHistory.isEmpty())
        assertEquals(1, studio.open(uuidA)!!.packageHistory.size)
    }

    @Test
    fun deleteRequiresConfirmationAndLeavesOtherProjectsAlone() {
        val studio = studioWithProject()
        assertTrue(studio.duplicate(uuidA, uuidB, 200L).succeeded)
        assertFalse(studio.delete(uuidA).succeeded)
        studio.requestDelete(uuidA)
        assertTrue(studio.delete(uuidA).succeeded)
        assertNull(studio.open(uuidA))
        assertEquals("Alpha", studio.open(uuidB)!!.project.title)
    }

    @Test
    fun packagingIsDeterministicAndReceipted() {
        val studio = studioWithProject()
        val first = studio.packageProject(uuidA, "fixture-a", 1_000L)
        val second = studio.packageProject(uuidA, "fixture-a", 2_000L)
        assertTrue(first.succeeded)
        assertEquals(first.receipt!!.packageHash, second.receipt!!.packageHash)
        assertEquals(2, studio.open(uuidA)!!.packageHistory.size)
    }

    @Test
    fun invalidProjectCannotBePackaged() {
        val broken =
            MakerStudio(
                listOf(
                    MakerStudioProject(
                        project = MakerProjectContract.newProject("not-a-uuid", "Broken", 8, 8),
                        targetSystem = "gbc",
                        createdAtMillis = 1L,
                        updatedAtMillis = 1L,
                    ),
                ),
            )
        val outcome = broken.packageProject("not-a-uuid", "fixture-x", 10L)
        assertFalse(outcome.succeeded)
        assertEquals(
            MakerProjectContract.validate(broken.open("not-a-uuid")!!.project),
            outcome.errors,
        )
    }

    @Test
    fun browserSortsSearchesAndHidesArchived() {
        val studio = studioWithProject()
        assertTrue(studio.create("Beta", 8, 8, "gb", uuidB, 50L).succeeded)
        val projects = studio.projects()
        assertEquals(
            listOf("Alpha", "Beta"),
            MakerProjectBrowser.browse(projects, sort = MakerProjectSort.NAME).map { it.project.title },
        )
        assertEquals(
            listOf(uuidB),
            MakerProjectBrowser.browse(projects, query = "bet").map { it.project.uuid },
        )
        studio.setArchived(uuidB, true, 700L)
        assertTrue(MakerProjectBrowser.browse(studio.projects()).none { it.project.uuid == uuidB })
        assertTrue(
            MakerProjectBrowser.browse(studio.projects(), includeArchived = true).any { it.project.uuid == uuidB },
        )
    }

    @Test
    fun fullProjectRoundTripsWithoutLosingRulesOrGrid() {
        val project =
            MakerProjectContract.newProject(uuidA, "Full", 4, 3).copy(
                grid = MakerGrid(4, 3, blocked = setOf(MakerPoint(1, 2)), goal = MakerPoint(3, 2)),
                variables = mapOf("score" to 2),
                rules = listOf(MakerRule(MakerTrigger.ON_ENTER, effects = listOf(MakerEffect.Win))),
            )
        val studio = MakerStudioProject(project, "gbc", 1L, 2L)
        assertEquals(listOf(studio), MakerStudioCodec.decode(MakerStudioCodec.encode(listOf(studio))))
    }

    @Test
    fun codecRoundTripsStudioState() {
        val studio = studioWithProject()
        assertTrue(studio.packageProject(uuidA, "fixture-a", 1_000L).succeeded)
        val store = MakerStudioStore(InMemoryMakerStudioStorage())
        store.save(studio.projects())
        assertEquals(studio.projects(), store.load())
    }
}
