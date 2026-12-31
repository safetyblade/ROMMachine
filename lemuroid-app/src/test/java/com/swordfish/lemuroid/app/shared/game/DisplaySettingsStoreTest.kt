package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.SystemID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DisplaySettingsStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun ps2BlendingFollowsConsoleAndCartridgeAfterReopen() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val store = DisplaySettingsStore(context)
        val option = NativeSmartVisual.armsx2Blending

        fun level(id: String) = NativeSmartVisual.blendLevel(context, id)
        assertEquals("1", level("jak"))
        store.setEngineOption(null, option.namespace, option.key, "2", option.values.keys)
        store.setEngineOption("jak", option.namespace, option.key, "3", option.values.keys)
        assertEquals("High", option.values[level("jak")])
        assertEquals("Medium", option.values[level("other")])
        store.updateEngineOptions("jak", option.namespace, mapOf(option.key to null))
        assertEquals("2", level("jak"))
        store.updateEngineOptions(null, option.namespace, mapOf(option.key to null))
        assertEquals("1", level("jak"))
    }

    @Test fun standardTouchChassisRespectsInheritedAndLocalOverrides() {
        val folder = temporary.newFolder()
        val store = DisplaySettingsStore(folder)
        store.set("one", "portraitBorder", "OFF")
        val reopened = DisplaySettingsStore(folder)
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(false))
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.touchBorder(true, true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.touchBorder(true, false))
        store.set(null, "landscapeBorder", "MINIMAL")
        store.set("one", "landscapeBorder", "OFF")
        assertEquals(DisplaySettingsStore.Border.MINIMAL, store.read("two").effective.touchBorder(true, true))
        assertEquals(DisplaySettingsStore.Border.OFF, store.read("one").effective.touchBorder(true, true))
    }

    @Test
    fun firstOpenToleratesAnotherProcessWinningDirectoryCreation() {
        val path = temporary.root.resolve("first-open")
        val directory =
            object : File(path.path) {
                override fun mkdirs(): Boolean {
                    path.mkdirs()
                    return false
                }
            }
        val store = DisplaySettingsStore(directory)
        val snapshot = runBlocking { withTimeout(5000) { store.observe(null).first() } }
        assertEquals(null, snapshot.error)
        store.setEngineOption(null, "dpad", "NDS", "LARGE", setOf("LARGE"))
        assertEquals("LARGE", store.read(null).effective.engineOptions["dpad:NDS"])
    }

    @Test
    fun unavailableDirectoryEmitsErrorWithoutOverwritingExistingFile() {
        val path = temporary.newFile("blocked")
        path.writeText("retained")
        val store = DisplaySettingsStore(path)
        val snapshot = runBlocking { withTimeout(5000) { store.observe(null).first() } }
        assertNotNull(snapshot.error)
        assertTrue(runCatching { store.set(null, "portraitBorder", "OFF") }.isFailure)
        assertEquals("retained", path.readText())
    }

    @Test fun legacyCartridgeQualityWinsOverNewGlobalChoiceAndCanBeRestored() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root) { DisplaySettingsStore.Choices(filter = "sharp", quality = 2) }
        store.set("one", "filter", "lcd")
        store.set("one", "alignment", "top")
        store.set(null, "imageQuality", "ENHANCED")
        val reopened = DisplaySettingsStore(root) { DisplaySettingsStore.Choices(filter = "sharp", quality = 2) }
        assertEquals(ImageQuality.ENHANCED, reopened.read("two").effective.imageQuality)
        assertEquals(null, reopened.read("one").effective.imageQuality)
        assertEquals("lcd", reopened.read("one").effective.filter)
        reopened.set("one", "imageQuality", "ORIGINAL")
        assertEquals(ImageQuality.ORIGINAL, reopened.read("one").effective.imageQuality)
        assertEquals("top", reopened.read("one").effective.alignment)
        reopened.set("one", "imageQuality", null)
        assertEquals(null, reopened.read("one").effective.imageQuality)
        assertEquals("lcd", reopened.read("one").effective.filter)
        reopened.useGlobal("one")
        assertEquals(ImageQuality.ENHANCED, reopened.read("one").effective.imageQuality)
    }

    @Test fun smartVisualLooksPersistIndependentlyOfOtherCartridgesAndScreenFit() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root)
        store.set(null, "imageQuality", "ENHANCED_PLUS")
        store.set("one", "imageQuality", "CRT")
        store.set("one", "portraitBorder", "OFF")
        val reopened = DisplaySettingsStore(root)
        assertEquals(ImageQuality.CRT, reopened.read("one").effective.imageQuality)
        assertEquals(ImageQuality.ENHANCED_PLUS, reopened.read("two").effective.imageQuality)
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(false))
        reopened.set("one", "imageQuality", "SHARP_PIXELS")
        assertEquals(ImageQuality.SHARP_PIXELS, reopened.read("one").effective.imageQuality)
        assertEquals(ImageQuality.ENHANCED_PLUS, reopened.read("two").effective.imageQuality)
        reopened.useGlobal("one")
        assertEquals(ImageQuality.ENHANCED_PLUS, reopened.read("one").effective.imageQuality)
    }

    @Test fun authenticDisplayStrengthAndPixelPerfectInheritIndependently() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root)
        store.set(null, "crtStrength", "3")
        store.set(null, "pixelPerfect", "true")
        store.set("one", "lcdStrength", "1")
        store.set("one", "imageQuality", "MONOCHROME_AMBER")
        val reopened = DisplaySettingsStore(root)
        val choices = reopened.read("one").effective
        assertEquals(3, choices.crtStrength)
        assertEquals(1, choices.lcdStrength)
        assertEquals(true, choices.pixelPerfect)
        assertEquals(ImageQuality.MONOCHROME_AMBER, choices.imageQuality)
        assertTrue(runCatching { store.set("one", "crtStrength", "4") }.isFailure)
        reopened.useGlobal("one")
        assertEquals(null, reopened.read("one").effective.lcdStrength)
        assertEquals(3, reopened.read("one").effective.crtStrength)
    }

    @Test fun defaultsOverridesAndResetSurviveReopenWithoutTouchingOtherCartridges() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root) { DisplaySettingsStore.Choices(filter = "auto", hd = true) }
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.border(false))
        store.set(null, "landscapeBorder", "STANDARD")
        store.set("one", "landscapeBorder", "OFF")
        store.set("one", "filter", "crt")
        val reopened = DisplaySettingsStore(root)
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("two").effective.border(true))
        assertEquals("crt", reopened.read("one").effective.filter)
        reopened.useGlobal("one")
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.border(true))
        assertEquals("auto", store.read("one").effective.filter)
        assertTrue(store.read("one").effective.hd == true)
    }

    @Test fun landscapeDefaultsStandardAndExistingSelectionsRemainExplicit() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root)
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read(null).effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read(null).effective.border(false))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, store.read("one").effective.border(false))
        // A previously selected global or cartridge-specific OFF must not be rewritten.
        store.set(null, "landscapeBorder", "OFF")
        store.set("one", "portraitBorder", "OFF")
        val reopened = DisplaySettingsStore(root)
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("two").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("two").effective.border(false))
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(false))
        reopened.set("one", "landscapeBorder", "STANDARD")
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("two").effective.border(true))
    }

    @Test fun globalMinimalAppliesUntilCartridgeExplicitOffAndResetReinheritsGlobal() {
        val store = DisplaySettingsStore(temporary.newFolder())
        store.set(null, "landscapeBorder", "MINIMAL")
        assertEquals(DisplaySettingsStore.Border.MINIMAL, store.read("xbox").effective.border(true))
        store.set("xbox", "landscapeBorder", "OFF")
        assertEquals(DisplaySettingsStore.Border.OFF, store.read("xbox").effective.border(true))
        store.useGlobal("xbox")
        assertEquals(DisplaySettingsStore.Border.MINIMAL, store.read("xbox").effective.border(true))
    }

    @Test fun minimalIsIndependentByOrientationAndPreservesExistingOverrides() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root)
        store.set(null, "landscapeBorder", "STANDARD")
        store.set("one", "portraitBorder", "OFF")
        store.set("one", "landscapeBorder", "MINIMAL")
        val reopened = DisplaySettingsStore(root)
        assertEquals(DisplaySettingsStore.Border.MINIMAL, reopened.read("one").effective.border(true))
        assertEquals(DisplaySettingsStore.Border.OFF, reopened.read("one").effective.border(false))
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("two").effective.border(true))
        reopened.useGlobal("one")
        assertEquals(DisplaySettingsStore.Border.STANDARD, reopened.read("one").effective.border(true))
    }

    @Test fun reportedEngineOptionsRespectNamespaceOverrideAndGlobalReset() {
        val store = DisplaySettingsStore(temporary.newFolder())
        val values = setOf("top/bottom", "left/right")
        store.setEngineOption(null, "nds:DESMUME", "screens", "top/bottom", values)
        store.setEngineOption("one", "nds:DESMUME", "screens", "left/right", values)
        assertEquals("left/right", store.read("one").effective.engineOptions["nds:DESMUME:screens"])
        assertEquals("top/bottom", store.read("two").effective.engineOptions["nds:DESMUME:screens"])
        assertTrue(runCatching { store.setEngineOption("one", "nds:DESMUME", "screens", "stretch", values) }.isFailure)
        store.useGlobal("one")
        assertEquals("top/bottom", store.read("one").effective.engineOptions["nds:DESMUME:screens"])
    }

    @Test fun futureAndMalformedDocumentsArePreservedAndNeverOverwritten() {
        val root = temporary.newFolder()
        val global = root.resolve("global.json")
        val store = DisplaySettingsStore(root)
        for (content in listOf("{\"schema\":2,\"future\":true}", "broken")) {
            global.writeText(content)
            assertNotNull(store.readSafely(null).error)
            assertTrue(runCatching { store.set(null, "landscapeBorder", "OFF") }.isFailure)
            assertEquals(content, global.readText())
        }
    }

    @Test fun independentWritersPreserveUnknownFieldsAndRejectInvalidChoices() {
        val root = temporary.newFolder()
        root.resolve("global.json").writeText("{\"schema\":1,\"future\":\"retained\"}")
        val first = DisplaySettingsStore(root)
        val second = DisplaySettingsStore(root)
        first.set(null, "landscapeBorder", "STANDARD")
        second.set(null, "portraitBorder", "OFF")
        assertEquals(DisplaySettingsStore.Border.STANDARD, first.read(null).effective.border(true))
        assertEquals(DisplaySettingsStore.Border.OFF, first.read(null).effective.border(false))
        assertTrue(root.resolve("global.json").readText().contains("retained"))
        assertTrue(runCatching { first.set(null, "alignment", "stretch") }.isFailure)
        assertTrue(runCatching { first.set(null, "quality", "99") }.isFailure)
        assertTrue(runCatching { first.set("", "hd", "true") }.isFailure)
    }

    @Test fun dolphinReopenAndLiveRefreshKeepSeparateGeometryAndResolution() {
        val root = temporary.newFolder()
        val store = DisplaySettingsStore(root)
        val policy = DolphinPresentation
        store.setEngineOption(null, "gc", policy.ASPECT, "1", setOf("1", "2"))
        store.setEngineOption("xd", "gc", policy.ASPECT, "2", setOf("1", "2"))
        store.setEngineOption("xd", "gc", policy.SCALE, "3", setOf("1", "2", "3"))
        val reopened = DisplaySettingsStore(root)

        fun options(id: String) = policy.options(SystemID.GAMECUBE, reopened.read(id).effective.engineOptions, "gc")
        val boot = policy.reconcile(listOf(CoreVariable(policy.ASPECT, "1")), options("xd"))
        assertEquals("3", boot.single { it.key == policy.SCALE }.value)
        assertEquals("1", options("other").single { it.key == policy.ASPECT }.value)
        for (system in listOf(SystemID.GAMECUBE, SystemID.WII)) {
            val live = policy.refresh(system, boot)
            assertTrue(live.none { it.key == policy.SCALE })
            assertEquals("2", live.single { it.key == policy.ASPECT }.value)
            assertEquals("disabled", live.single { it.key == policy.HACK }.value)
        }
        assertTrue(policy.options(SystemID.WII, emptyMap(), "wii").isEmpty())
        assertEquals(boot, policy.refresh(SystemID.N64, boot))
    }
}
