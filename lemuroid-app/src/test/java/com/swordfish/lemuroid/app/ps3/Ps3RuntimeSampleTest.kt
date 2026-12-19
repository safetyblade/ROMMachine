package com.swordfish.lemuroid.app.ps3

import com.swordfish.lemuroid.app.shared.game.ps3.Ps3MemoryTrace
import com.swordfish.lemuroid.app.shared.game.ps3.Ps3RuntimeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ps3RuntimeSampleTest {
    @Test
    fun hostLoopAndRendererCannotEstablishGuestExecution() {
        val host = "renderer_ready=1\nhost_stage=3\nrun_calls=20\npresented_image_callbacks=1"
        assertFalse(Ps3RuntimeSample(host).running)
        assertFalse(Ps3RuntimeSample("$host\nguest_system_state=3\nguest_boot_status=-1").presented)
        for (state in listOf(-1, 0, 1, 2, 4, 5, 6, 7, 8)) {
            assertFalse(Ps3RuntimeSample("$host\nguest_boot_status=1\nguest_system_state=$state").presented)
        }
    }

    @Test
    fun requirePresentationAfterBootAndGuestRun() {
        val guest =
            "guest_boot_status=1\nguest_system_state=3\nrun_calls=1\nhardware_image_callbacks=2\nrepeat_callbacks=5"
        assertTrue(Ps3RuntimeSample(guest).running)
        assertFalse(Ps3RuntimeSample(guest).presented)
        assertTrue(Ps3RuntimeSample("$guest\npresented_image_callbacks=1").presented)
        assertFalse(Ps3RuntimeSample("vk_present_success=0").armsQueueReady)
        assertTrue(Ps3RuntimeSample("vk_present_success=2").armsQueueReady)
        assertTrue(Ps3RuntimeSample("").armsQueueReady)
    }

    @Test
    fun rollbackImageRequiresRealHardwarePresentAndDoesNotInventVmState() {
        val oldCore = "guest_boot_status=1\nguest_system_state=-1\nrun_returns=1\nhardware_image_callbacks=1"
        assertFalse(Ps3RuntimeSample(oldCore).legacyImage)
        val observed = Ps3RuntimeSample("$oldCore\npresented_image_callbacks=1")
        assertTrue(observed.legacyImage)
        assertFalse(observed.running)
    }

    @Test
    fun boundedTraceCoversThirtySecondsAndRecordsMissingMeasurements() {
        val trace = Ps3MemoryTrace()
        val sample = "process_rss_kib=12345\nsystem_available_memory_kib=3000"
        assertEquals("0,12345,3000,-1", trace.record(1000, sample))
        assertEquals("0,12345,3000,-1", trace.record(1500, ""))
        val rows = (1..15).map { trace.record(1000L + it * 3000, sample) }.last().split('|')
        assertEquals(11, rows.size)
        assertEquals("15,12345,3000,-1", rows.first())
        assertEquals("45,12345,3000,-1", rows.last())
    }
}
