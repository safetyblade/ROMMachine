package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class LibretroEngineReportTest {
    @Test fun pspTraceFiltersOldAndPrivateMessages() {
        val lines = sequenceOf("10 write=4", "25 write=3", "30 writeResult=0", "32 reply=0", "44 write=/private")
        val trace = PspSaveTrace.summary(lines, 20)
        assertTrue(trace.contains("sampledWrites=1 results=1"))
        assertTrue(trace.contains("writeResult=0x0"))
        assertFalse(trace.contains("private"))
        assertEquals("unavailable", PspSaveTrace.summary(emptySequence(), 20))
    }

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun reportIsAvailableOnlyUnderDiagnostics() {
        assertEquals(GameMenuRoute.DIAGNOSTICS, GameMenuRoute.ENGINE_REPORT.parent)
        assertEquals(GameMenuRoute.ADVANCED, GameMenuRoute.DIAGNOSTICS.parent)
    }

    @Test
    fun optionsAreBoundedAndPrivatePathsAreRedacted() {
        val options =
            LibretroEngineReport.safeOptions(
                listOf(
                    "reicast_vblank_pacing" to "enabled",
                    "rom_path" to "/private/game",
                    "ordinary_option" to "content://private/file",
                    "bad\nkey" to "value",
                    "reicast_internal_resolution" to "640x480",
                ),
            )
        assertEquals(
            listOf(
                "ordinary_option=[redacted]",
                "reicast_internal_resolution=640x480",
                "reicast_vblank_pacing=enabled",
            ),
            options,
        )
    }

    @Test
    fun revisionIsOnlyShownWhenSelectedBinaryMatchesManifest() {
        val binary = temporaryFolder.newFile("libfixture.so").apply { writeText("abc") }
        val digest = LibretroEngineReport.sha256(binary)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", digest)
        val revision = "a".repeat(40)
        val manifest =
            Properties().apply {
                setProperty("core.sha256", requireNotNull(digest))
                setProperty("revision", revision)
            }
        assertEquals(revision, LibretroEngineReport.verifiedRevision(digest, manifest))
        assertNull(LibretroEngineReport.verifiedRevision("b".repeat(64), manifest))
        assertNull(LibretroEngineReport.verifiedRevision(null, manifest))
    }

    @Test
    fun exactVersionedCorePathCanBeHashed() {
        val root = temporaryFolder.root.canonicalFile
        val version = "a".repeat(12) + "-" + "b".repeat(12)
        val path = File(root, "native-engine-versions/dolphin_modern/versions/$version/core.so")
        path.parentFile!!.mkdirs()
        path.writeText("abc")
        val name = "libdolphin_modern_libretro_android.so"
        assertTrue(LibretroEngineReport.isSelectedCorePath(path, root, "dolphin_modern", name))
        assertFalse(LibretroEngineReport.isSelectedCorePath(path, root, "play_modern", name))
        assertFalse(LibretroEngineReport.isSelectedCorePath(File(root, "core.so"), root, "dolphin_modern", name))
        assertEquals(64, LibretroEngineReport.sha256(path)?.length)
    }

    @Test
    fun reportsNeverExposeBinaryPathOrInventPerformanceMetrics() {
        val session =
            LibretroReportSession(
                coreFilePath = "/private/libfixture.so",
                mediaRoute = "standard file path",
                lowLatencyAudioRequested = true,
                skipDuplicateFrames = false,
            )
        val result =
            LibretroEngineReport.render(
                "test", "gb", "Fixture", "gambatte", "test", "gb", session, null, null, 35, "test",
            )
        assertFalse(result.contains("/private/"))
        assertTrue(result.contains("selected_core_file_sha256=unavailable"))
        assertTrue(result.contains("core_video_callback_observed=false"))
        assertTrue(result.contains("performance_counters=not collected"))
        assertTrue(result.contains("host_audio_counters=not collected"))
    }

    @Test
    fun measuredAudioEvidenceIsReportedSeparatelyFromCoreVideoEvents() {
        val session =
            LibretroReportSession(
                coreFilePath = "/private/libfixture.so",
                mediaRoute = "standard file path",
                lowLatencyAudioRequested = false,
                skipDuplicateFrames = false,
                coreVideoTiming = "Core video events: 500 over 10000 ms",
                audioPerformance = "offered=1000, accepted=900, FIFO missing stereo frames=20, callbacks=10",
            )
        val result =
            LibretroEngineReport.render(
                "test", "ps2", "Fixture", "play_modern", "test", "iso", session, null, null, 35, "test",
            )
        assertTrue(result.contains("performance_counters=Core video events: 500 over 10000 ms"))
        assertTrue(result.contains("host_audio_counters=offered=1000, accepted=900, FIFO missing stereo frames=20"))
        assertTrue(result.contains("gameplay_acceptance=not established by this report"))
    }

    @Test
    fun fieldTimingSurvivesGeometryLimitWithoutExposingPrivatePaths() {
        val session =
            LibretroReportSession(
                coreFilePath = "/private/libfixture.so",
                mediaRoute = "standard file path",
                lowLatencyAudioRequested = false,
                skipDuplicateFrames = false,
                geometryEvidence =
                    "fbo=640x528|" + "1".repeat(240) +
                        "|guest_speed_permille=960|wbfs_reads=3|/private/file",
            )
        val report =
            LibretroEngineReport.render(
                "test", "wii", "Fixture", "dolphin_modern", "test", "wbfs", session, null, null, 37, "test",
            )
        assertTrue("geometry=fbo=640x528" in report)
        assertTrue("dolphin_timing_2=guest_speed_permille=960" in report)
        assertTrue("dolphin_timing_3=wbfs_reads=3" in report)
        assertTrue("dolphin_timing_4=[redacted]" in report)
        assertFalse("/private" in report)
    }

    @Test fun nativeCountersSeparateCapacityUsageAndSubmission() {
        val page = java.nio.ByteBuffer.allocate(192).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        page.putInt(4).putInt(36, 1).putInt(40, 0).putInt(64, 1).putInt(68, 1)
        page.putInt(120, 1).putInt(124, 2).putInt(160, 1).putInt(164, 123)
        val report = PspSaveTrace.snapshot(page.array())
        assertTrue("freeKiB=1@0" in report && "usedKiB=1@123" in report)
        assertTrue("init=1@1" in report && "request=0@-" in report && "confirm=1@2" in report)
        assertTrue(report.lines().all { it.length <= 200 })
    }

    @Test fun guestHandshakeDistinguishesNoRequestFromIncompleteWrite() {
        val page = java.nio.ByteBuffer.allocate(64).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("no v3 core handshake at retro_load_game", PspSaveTrace.snapshot(page.array()))
        page.putInt(3)
        assertEquals(true, PspSaveTrace.snapshot(page.array()).contains("request=0@-"))
        page.putInt(1).putInt(1).putInt(1).putInt(1)
        assertEquals(true, PspSaveTrace.snapshot(page.array()).contains("write=1@1 writeResult=0@-"))
        page.putInt(1).putInt(-1)
        assertEquals(true, PspSaveTrace.snapshot(page.array()).contains("writeResult=1@0xffffffff"))
    }
}
