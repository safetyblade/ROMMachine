package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeRuntimeEvidenceTest {
    @Test
    fun companionRecordsFirstReadyAndStopsAtDisposal() {
        var now = 10L
        val observation = CompanionObservation("sample", { now }, { 100L - now })
        now = 25
        observation.ready()
        now = 70
        observation.ready()
        observation.disposed()
        now = 90
        observation.disposed()
        assertTrue(observation.describe().contains("bridgeReadyMs=15 disposedMs=60 processJavaHeapDeltaBytes=-60"))
    }

    @Test
    fun menuPauseIsSeparateFromPreMenuGuestEvidence() {
        val before =
            NativeRuntimeEvidence.beforeCemuMenu(
                "host_paused=0;presented_image_callbacks=85854;path=/private",
                true,
                true,
            )
        val fields = NativeRuntimeEvidence.cemu("before_menu=$before\nhost_paused=1;presented_image_callbacks=85855")
        assertEquals(
            "host_paused=1 | before menu paused:0 callbacks:85854 foreground:true surface:true",
            fields["nativeState"],
        )
        assertEquals("presented_image_callbacks=85855", fields["frameProgress"])
        assertFalse(NativeRuntimeEvidence.cemu("before_menu=/private").containsKey("nativeState"))
    }

    @Test
    fun launchOverrideDoesNotBecomeEffectiveSetting() {
        val launch = NativeRuntimeEvidence.xeniaLaunch("SKIP_OFF", "--vulkan_async_skip_draws=false")
        assertEquals("SKIP_OFF", launch["pipeline_ab_active"])
        assertFalse(launch.containsKey("vulkan_async_skip_draws"))
        val evidence = NativeRuntimeEvidence.xenia("last_verified_stage=GUEST_BOOT; native_error=0x0")
        assertEquals("GUEST_BOOT", evidence.stage)
        assertNull(evidence.fields["vulkan_async_skip_draws"])
    }

    @Test
    fun nativeSamplePreservesZeroAndSeparatesCounters() {
        val evidence =
            NativeRuntimeEvidence.xenia(
                "last_verified_stage=GUEST_BOOT; native_error=0x123; vulkan_async_skip_draws=0\n" +
                    "guest_swaps=0; host_presents=12",
            )
        assertEquals("0x123", evidence.fields["nativeError"])
        assertEquals("false", evidence.fields["vulkan_async_skip_draws"])
        assertEquals("guest_swaps=0", evidence.fields["frameProgress"])
        assertEquals("12", evidence.fields["presentedFrameCount"])
        assertFalse(evidence.fields.containsKey("coreFrameCount"))
    }

    @Test
    fun pinnedSpaceSeparatedXeniaReceiptReportsEffectiveValues() {
        val sample =
            NativeRuntimeEvidence.xenia(
                "last_verified_stage=GPU_READY stages=0x3 native_error=0x36000003 guest_swaps=7 host_presents=2 " +
                    "gpu_vendor=0x5143 gpu_device=0x100 gpu_driver=0x123 vulkan_async_skip_draws=1",
            )
        assertEquals("GPU_READY", sample.stage)
        assertEquals("0x36000003", sample.fields["nativeError"])
        assertEquals("vendor=0x5143 | device=0x100", sample.fields["graphics"])
        assertEquals("0x123", sample.fields["graphicsDriver"])
        assertEquals("true", sample.fields["vulkan_async_skip_draws"])
        assertNull(NativeRuntimeEvidence.xenia("vulkan_async_skip_draws=-1").fields["vulkan_async_skip_draws"])
    }

    @Test
    fun malformedOrAmbiguousEvidenceIsExcluded() {
        val evidence =
            NativeRuntimeEvidence.xenia(
                "vulkan_async_skip_draws=true; vulkan_async_skip_draws=false\n" +
                    "gpu_name=/storage/private; native_error=password=secret\nunknown=private",
            )
        assertNull(evidence.fields["vulkan_async_skip_draws"])
        assertNull(evidence.fields["graphics"])
        assertNull(evidence.fields["nativeError"])
        assertFalse(evidence.fields.values.any { it.contains("secret") || it.contains("private") })
    }

    @Test
    fun cemuCallbacksAreNotPresentedFrames() {
        val fields = NativeRuntimeEvidence.cemu("presented_image_callbacks=7\nnative_error=BOOT_FAILED")
        assertEquals("presented_image_callbacks=7", fields["frameProgress"])
        assertEquals("BOOT_FAILED", fields["nativeError"])
        assertFalse(fields.containsKey("presentedFrameCount"))
        assertFalse(NativeRuntimeEvidence.cemu("").containsKey("frameProgress"))
    }

    @Test
    fun terminalEvidenceSeparatesHostFailureAndNativeMessage() {
        val host = NativeRuntimeEvidence.hostFailure("PS3_HOST_FAILURE_IOException")
        assertEquals("PS3_HOST_FAILURE_IOException", host["nativeState"])
        assertFalse(host.containsKey("nativeError"))
        assertEquals("HOST_FAILURE", NativeRuntimeEvidence.hostFailure("/private/path")["nativeState"])
        val native = NativeRuntimeEvidence.nativeFailure("boot failed /storage/private/game; token=secret-value")
        assertFalse(native.getValue("nativeError").contains("secret-value"))
        assertFalse(native.getValue("nativeError").contains("/storage/"))
        assertFalse(native.getValue("nativeError").contains(";"))
        assertEquals(emptyMap<String, String>(), NativeRuntimeEvidence.nativeFailure(""))
        assertTrue(NativeRuntimeEvidence.nativeFailure("x".repeat(1000)).getValue("nativeError").length <= 400)
    }

    @Test
    fun gpuAndAudioReportsKeepOnlyApprovedValues() {
        val gpu = NativeRuntimeEvidence.hakuGpu("GPU=Adreno 840; driver=0x123; Vulkan=1.3.0; path=/private/a")
        assertEquals("Adreno 840", gpu["graphics"])
        assertEquals("0x123", gpu["graphicsDriver"])
        assertEquals("Vulkan", gpu["renderer"])
        assertEquals("audio_submitted_frames=0", NativeRuntimeEvidence.nativeAudio("audio_submitted_frames=0"))
        assertNull(NativeRuntimeEvidence.nativeAudio("audio_rate=token=secret"))
    }
}
