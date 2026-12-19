package com.swordfish.lemuroid.app.ps3

import com.swordfish.lemuroid.app.shared.game.ps3.Ps3LaunchReceipt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Ps3LaunchReceiptTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun launchReceiptSurvivesProcessAndIsEngineSpecific() {
        val arms = temporary.newFolder("arms")
        val retro = temporary.newFolder("retro")
        assertNull(Ps3LaunchReceipt.read(arms))
        write(arms, "EXIT_BEFORE_PRESENTATION")
        val report = requireNotNull(Ps3LaunchReceipt.read(arms))
        assertTrue(report.contains("outcome=EXIT_BEFORE_PRESENTATION"))
        assertTrue(report.contains("host_phase=ARMSX3_NATIVE_BOOT"))
        assertTrue(report.contains("gameplay=UNVERIFIED"))
        assertTrue(report.contains("presentation_observed=false"))
        assertTrue(report.contains("sample.native_state=STARTING"))
        assertTrue(report.contains("sample.spu_jit_peak_kib=23000"))
        assertTrue(report.contains("sample.trace_sec_rss_avail_heap_kib=0,120,300,80|3,240,260,149"))
        assertFalse(report.contains("private-save"))
        assertFalse(report.contains("profile="))
        assertNull(Ps3LaunchReceipt.read(retro))
        write(arms, "FAILED")
        assertTrue(requireNotNull(Ps3LaunchReceipt.read(arms)).contains("outcome=FAILED"))
    }

    private fun write(
        root: java.io.File,
        outcome: String,
    ) {
        Ps3LaunchReceipt.write(
            root = root,
            attemptId = "fixture-attempt",
            engine = "armsx3",
            outcome = outcome,
            hostPhase = "ARMSX3_NATIVE_BOOT",
            lastStage = "NATIVE_BOOT_REQUESTED",
            bootResult = "NOT_RETURNED",
            mediaKind = "FOLDER",
            presentationObserved = false,
            sample =
                "native_state=STARTING\nprofile=00000001\npath=/data/private-save\n" +
                    "spu_jit_peak_kib=23000\ntrace_sec_rss_avail_heap_kib=0,120,300,80|3,240,260,149",
        )
    }
}
