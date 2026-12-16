package com.swordfish.lemuroid.app.shared.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupportDiagnosticReviewTest {
    @Test
    fun reviewSeparatesRequestedSettingsAndUnmatchedExitFromObservedEvidence() {
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash",
                "pid=4242; pipeline_ab_active=SKIP_OFF; pipeline_ab_launch_option=--vulkan_async_skip_draws=false",
                androidExitStatus = SupportReport.AndroidExitStatus(),
            )
        val before = report.json
        val rows = SupportDiagnosticReview.rows(report).toMap()
        assertEquals("4242", rows["Session PID"])
        assertEquals(SupportReport.NOT_CAPTURED, rows["Matched exit PID"])
        assertEquals("SKIP_OFF", rows["A/B mode requested"])
        assertEquals(SupportReport.NOT_CAPTURED, rows["Draw skipping (native observation)"])
        assertEquals(before, report.json)
        assertEquals(rows, SupportDiagnosticReview.rows(SupportReport.parse(before)).toMap())
    }

    @Test
    fun reviewSeparatesObservedGpuFromRequestedRendererAndLabelsReceipts() {
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash",
                "requestedEngine=Xenia; renderer=vulkan; " +
                    "audioReceipt=host_audio_gain=80 | gain_ack=true | route=NOT_CAPTURED; " +
                    "settingsReceipt=gain=80; diagnosticTail=native counters only",
            )
        val rows = SupportDiagnosticReview.rows(report).toMap()
        // RS-1: a requested renderer alone never presents as observed GPU evidence.
        assertEquals(SupportReport.NOT_CAPTURED, rows["GPU (observed)"])
        assertEquals("vulkan", rows["Renderer (host selection)"])
        // RS-3: requested and selected identities are both visible, distinctly labelled.
        assertEquals("Xenia", rows["Requested engine"])
        assertTrue(rows.containsKey("Selected host / build (selection, not guest execution)"))
        // RS-2b: receipts render under requested-labelled rows, not the residual tail.
        assertEquals(
            "host_audio_gain=80 | gain_ack=true | route=NOT_CAPTURED",
            rows["Audio receipt (host request + ack)"],
        )
        assertEquals("gain=80", rows["Settings receipt (requested)"])
        assertEquals("native counters only", rows["Diagnostic receipt"])
        // RS-4/RS-5: missing observed evidence is explicit; native rows are labelled.
        assertEquals(SupportReport.NOT_CAPTURED, rows["Media route"])
        assertEquals(SupportReport.NOT_CAPTURED, rows["Native error (native observation)"])
    }
}
