package com.swordfish.lemuroid.app.shared.game.pc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcJourneyScreenModelTest {
    /** In-memory storage standing in for the Android PcJourneyProgressStore. */
    private class MemoryStorage : PcJourneyProgressStorage {
        val values = mutableMapOf<String, String>()

        override fun read(cartridgeId: String): String? = values[cartridgeId]

        override fun write(
            cartridgeId: String,
            encoded: String,
        ) {
            values[cartridgeId] = encoded
        }

        override fun remove(cartridgeId: String) {
            values.remove(cartridgeId)
        }
    }

    // Shandalar-shaped fixture (Korath): folder + EXE selected, cartridge created.
    private val korathState =
        PcJourneyProgressState(
            cartridgeId = "korath",
            completedSteps = listOf(PcJourneyStep.CONTENT_SELECTED, PcJourneyStep.CARTRIDGE_CREATED),
            workingDirectory = "cartridges/korath",
            selectedExecutable = "SHANDALAR.EXE",
            expectedFiles = listOf("SHANDALAR.EXE", "DATA/CARDS.DAT", "SOUND/MUSIC.XMI"),
        )

    private fun core(
        storage: MemoryStorage,
        present: Set<String>,
    ): PcJourneyScreenCore =
        PcJourneyScreenCore(
            repository = PcJourneyProgressRepository(storage),
            listingProvider = PcBundleListingProvider { PcBundleListing(present) },
        )

    @Test
    fun notStartedOffersBeginAndFirstStepIsCurrent() {
        val model = core(MemoryStorage(), emptySet()).model("korath")
        assertEquals(PcResumeKind.NOT_STARTED, model.banner.kind)
        assertEquals("Begin journey", model.banner.actionLabel)
        assertEquals(PcStepStatus.CURRENT, model.steps.first().status)
        assertTrue(model.steps.drop(1).all { it.status == PcStepStatus.UPCOMING })
    }

    @Test
    fun resumeBannerNamesTheStepAndRowsShowProgress() {
        val storage = MemoryStorage()
        PcJourneyProgressRepository(storage).save(korathState)
        val model = core(storage, korathState.expectedFiles.toSet()).model("korath")
        assertEquals(PcResumeKind.RESUME, model.banner.kind)
        assertEquals("Resume: Runtime provisioned", model.banner.actionLabel)
        assertEquals(
            listOf(PcStepStatus.COMPLETED, PcStepStatus.COMPLETED, PcStepStatus.CURRENT),
            model.steps.take(3).map { it.status },
        )
    }

    @Test
    fun recoveryListsEveryMissingPathVerbatimAndBlocksAdvance() {
        val storage = MemoryStorage()
        val repository = PcJourneyProgressRepository(storage)
        repository.save(korathState)
        val screenCore = core(storage, setOf("SHANDALAR.EXE"))
        val model = screenCore.model("korath")
        assertEquals(PcResumeKind.RECOVERY, model.banner.kind)
        assertEquals(listOf("DATA/CARDS.DAT", "SOUND/MUSIC.XMI"), model.banner.missingPaths)
        assertNull(model.banner.actionLabel)
        assertFalse(screenCore.advance("korath"))
        assertEquals(korathState, repository.load("korath"))
    }

    @Test
    fun advancePersistsEachStepThroughTheRepository() {
        val storage = MemoryStorage()
        val repository = PcJourneyProgressRepository(storage)
        repository.save(korathState)
        val screenCore = core(storage, korathState.expectedFiles.toSet())
        assertTrue(screenCore.advance("korath"))
        assertEquals(
            korathState.completedSteps + PcJourneyStep.RUNTIME_PROVISIONED,
            repository.load("korath")?.completedSteps,
        )
        // A fresh core over the same storage sees the persisted progress (restart-safe).
        val reloaded = core(storage, korathState.expectedFiles.toSet()).model("korath")
        assertEquals(PcStepStatus.COMPLETED, reloaded.steps[2].status)
    }

    @Test
    fun advanceFromNothingBeginsTheJourney() {
        val storage = MemoryStorage()
        val screenCore = core(storage, emptySet())
        assertTrue(screenCore.advance("korath"))
        assertEquals(
            listOf(PcJourneyStep.CONTENT_SELECTED),
            PcJourneyProgressRepository(storage).load("korath")?.completedSteps,
        )
    }

    @Test
    fun completedJourneyHasNoAdvance() {
        val storage = MemoryStorage()
        val repository = PcJourneyProgressRepository(storage)
        repository.save(korathState.copy(completedSteps = PcJourneyStep.entries.toList()))
        val screenCore = core(storage, korathState.expectedFiles.toSet())
        val model = screenCore.model("korath")
        assertTrue(model.isComplete)
        assertFalse(screenCore.advance("korath"))
    }
}
