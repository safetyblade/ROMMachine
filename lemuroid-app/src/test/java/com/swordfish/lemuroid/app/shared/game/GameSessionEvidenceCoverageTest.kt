package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Properties

/**
 * HS-4: per-host coverage fixtures for HS-1 sentinel completion. After HS-1, describe()
 * must emit every evidence key exactly once — as a value or as a sentinel — for every
 * host route, so removing a host's observe() call fails its fixture instead of silently
 * dropping evidence again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GameSessionEvidenceCoverageTest {
    private val evidenceKeys =
        listOf(
            "actualEngine",
            "selectedEngineVersion",
            "host",
            "GL_VENDOR",
            "GL_RENDERER",
            "GL_VERSION",
            "mediaRoute",
            "saveWrite",
            "coreFrameCount",
            "lastCoreFrameAt",
            "frameProgress",
            "renderer",
            "presentedFrameCount",
            "lastNativeSampleAt",
            "nativeError",
            "nativeState",
            "saveWriteAt",
            "saveScope",
            "nativePresentation",
            "runtimeReceipt",
            "selectedEngineSHA256",
            "hostBuild",
            "graphicsDriver",
            "graphics",
            "pipeline_ab_active",
            "pipeline_ab_launch_option",
            "vulkan_async_skip_draws",
            "diagnosticTail",
        )

    private fun describeFor(host: String?): String {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val record =
            Properties().apply {
                setProperty("session", "00000000-0000-0000-0000-000000000001")
                setProperty("stage", "REQUESTED")
                host?.let { setProperty("host", it) }
            }
        return GameSessionCheckpoint(context).describe(record)
    }

    private fun assertEveryKeyExactlyOnce(
        description: String,
        glSentinel: String,
    ) {
        val lines = description.lines()
        evidenceKeys.forEach { key ->
            assertEquals("key $key must appear exactly once", 1, lines.count { it.startsWith("$key=") })
        }
        listOf("GL_VENDOR", "GL_RENDERER", "GL_VERSION").forEach { key ->
            assertTrue("$key must carry $glSentinel", lines.contains("$key=$glSentinel"))
        }
        assertTrue(lines.contains("mediaRoute=NOT_CAPTURED"))
    }

    @Test
    fun xeniaFixtureCoversEveryKeyWithNotApplicableGl() =
        assertEveryKeyExactlyOnce(describeFor("Xenia Android"), "NOT_APPLICABLE")

    @Test
    fun cemuFixtureCoversEveryKeyWithNotApplicableGl() =
        assertEveryKeyExactlyOnce(describeFor("Cemu Android"), "NOT_APPLICABLE")

    @Test
    fun armsx2FixtureCoversEveryKeyWithNotApplicableGl() =
        assertEveryKeyExactlyOnce(describeFor("ARMSX2"), "NOT_APPLICABLE")

    @Test
    fun hakuxFixtureCoversEveryKeyWithNotApplicableGl() =
        assertEveryKeyExactlyOnce(describeFor("hakuX SDL3"), "NOT_APPLICABLE")

    @Test
    fun wineFixtureCoversEveryKeyWithNotApplicableGl() =
        assertEveryKeyExactlyOnce(describeFor("Wine Android"), "NOT_APPLICABLE")

    @Test
    fun libretroFixtureCoversEveryKeyWithNotCapturedGl() =
        assertEveryKeyExactlyOnce(describeFor("LibretroDroid"), "NOT_CAPTURED")

    @Test
    fun dosboxFixtureCoversEveryKeyWithNotCapturedGl() =
        assertEveryKeyExactlyOnce(describeFor("CARTDECK PC Libretro"), "NOT_CAPTURED")

    @Test
    fun noHostFixtureCoversEveryKeyWithNotCapturedGl() = assertEveryKeyExactlyOnce(describeFor(null), "NOT_CAPTURED")
}
