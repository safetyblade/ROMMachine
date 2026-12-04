package com.swordfish.lemuroid.app.shared.support

import org.junit.Assert.assertEquals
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
}
