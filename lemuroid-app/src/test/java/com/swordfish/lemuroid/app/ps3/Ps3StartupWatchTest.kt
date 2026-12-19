package com.swordfish.lemuroid.app.ps3

import com.swordfish.lemuroid.app.shared.game.ps3.Ps3RuntimeSample
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3StartupEvidence
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3StartupWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Ps3StartupWatchTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun repeatedOverlayFramesCannotProveAGuestImageOrDelayRecovery() {
        val watch = Ps3StartupWatch()

        fun sample(count: Int) =
            Ps3RuntimeSample(
                "startup_step=PPU_WAKE\nvk_present_success=$count\nvk_guest_present_success=0\nppu_compile_attempts=0",
            )

        fun tick(
            ms: Long,
            frames: Int,
        ) = watch.observe(ms, "PPU_WAKE", sample(frames).startupWork, true)
        tick(0, 1)
        assertFalse(tick(59_999, 1000).capture)
        assertTrue(tick(60_000, 2000).capture)
        assertFalse(tick(75_000, 3200).capture)
        assertFalse(tick(119_999, 4500).offerRecovery)
        assertTrue(tick(120_000, 6000).offerRecovery)
        assertTrue(tick(239_000, 23171).offerRecovery)
        assertFalse(sample(23171).armsQueueReady)
        assertEquals("Starting the main PPU thread", sample(23171).operation())
        assertTrue(Ps3RuntimeSample("vk_guest_present_success=1").armsQueueReady)
        watch.continueWaiting()
        assertFalse(tick(250_000, 24000).offerRecovery)
        assertTrue(tick(310_000, 25000).capture)
    }

    @Test
    fun analysisAndCompilationProgressResetOnlyTheIdleTimer() {
        val watch = Ps3StartupWatch()

        fun tick(
            t: Long,
            count: Int,
            stage: String = "ANALYSE_EXECUTABLE",
        ): Ps3StartupWatch.Observation {
            val sample = Ps3RuntimeSample("analysis_units=$count\nppu_linked_objects=$count")
            return watch.observe(t, stage, sample.startupWork, true)
        }
        for (i in 0..20) assertFalse(tick(i * 30_000L, i).capture)
        assertEquals(600_000L, tick(600_000L, 20).stepMs)
        assertEquals(0L, tick(601_000L, 20, "MAIN_MODULE").stepMs)
        assertTrue(tick(661_000L, 20, "MAIN_MODULE").capture)
        assertEquals(0L, tick(662_000L, 21, "MAIN_MODULE").idleMs)
    }

    @Test
    fun pauseAndSurfaceLossSuspendTheDeadline() {
        val watch = Ps3StartupWatch()

        fun tick(
            ms: Long,
            active: Boolean = true,
        ) = watch.observe(ms, "SPU_CACHE", "0", active)
        tick(0)
        tick(40_000)
        tick(45_000, false)
        assertEquals(40_000L, tick(400_000).idleMs)
        watch.suspendClock()
        assertFalse(tick(900_000).offerRecovery)
        assertTrue(tick(920_000).capture)
    }

    @Test
    fun onlyCurrentAttemptLogIsReadAndFiltered() {
        val root = temporary.newFolder()
        val log = File(root, "guest/cache/ARMSX3.log")
        log.parentFile!!.mkdirs()
        log.writeText(
            "PPU old\n" + "x".repeat(40000) + "\nPPU /data/private/game.elf\n" +
                "PPU key=secret\nRSX exception detected\n",
        )
        File(root, "native-core.log").writeText("PPU old\nSPU retry\n")
        val excerpt = Ps3StartupEvidence.logTail(root, false, 0)
        assertTrue(excerpt.contains("RSX exception"))
        assertFalse(excerpt.contains("private") || excerpt.contains("secret") || excerpt.contains("old"))
        assertEquals("", Ps3StartupEvidence.logTail(root, false, log.lastModified() + 1))
        assertEquals("SPU retry", Ps3StartupEvidence.logTail(root, true, 0, 8))
    }
}
