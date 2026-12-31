package com.swordfish.lemuroid.app.shared.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ControllerProfileStoreTest {
    @Test fun virtualDirectionsRoundTripOnlyForSelectedCartridge() {
        val root = temporary.newFolder()
        val store = ControllerProfileStore(root)
        val console = MappingDestination.key("player", "psp", null)
        val game = MappingDestination.key("player", "psp", "one")
        val defaults = mapOf(19 to 19)
        val custom = PadActions.dpad.zip(PadActions.left).toMap() + (105 to PadActions.OFF)
        store.save("device", console, ControllerProfileStore.Profile(buttons = defaults))
        store.save("device", game, ControllerProfileStore.Profile(buttons = custom))
        val reopened = ControllerProfileStore(root)
        assertEquals(custom, reopened.read("device", game).buttons)
        assertEquals(defaults, reopened.read("device", MappingDestination.key("player", "psp", "two")).buttons)
        assertFalse(reopened.hasOverride("device", MappingDestination.key("other", "psp", "one")))
        reopened.useDevice("device", game)
        assertEquals(defaults, reopened.read("device", game).buttons)
    }

    @get:Rule val temporary = TemporaryFolder()

    @Test fun cartridgeOverrideDeviceDefaultAndCalibrationRoundTripAcrossReaders() {
        val root = temporary.newFolder()
        val first = ControllerProfileStore(root)
        first.save(
            "device-one",
            null,
            ControllerProfileStore.Profile(
                buttons = mapOf(96 to 97),
                deadzone = 0.1f,
                calibrated = true,
            ),
        )
        first.save("device-one", "cartridge-one", ControllerProfileStore.Profile(buttons = mapOf(96 to 99)))
        val reopened = ControllerProfileStore(root)
        assertEquals(mapOf(96 to 99), reopened.read("device-one", "cartridge-one").buttons)
        assertEquals(0.1f, reopened.read("device-one", "cartridge-one").deadzone, 0f)
        assertEquals(mapOf(96 to 97), reopened.read("device-one", "cartridge-two").buttons)
        assertEquals(null, reopened.read("device-two", "cartridge-one").buttons)
        reopened.useDevice("device-one", "cartridge-one")
        assertFalse(first.hasOverride("device-one", "cartridge-one"))
        assertEquals(mapOf(96 to 97), first.read("device-one", "cartridge-one").buttons)
    }

    @Test fun overwriteRollbackAndResetRetainCalibrationAndUnknownFields() {
        val root = temporary.newFolder()
        val store = ControllerProfileStore(root)
        store.save("device", null, ControllerProfileStore.Profile(buttons = mapOf(96 to 97), deadzone = 0.1f))
        val document = root.listFiles()!!.single { it.extension == "json" }
        document.writeText(document.readText().dropLast(1) + ",\"future\":true}")
        store.save("device", null, store.read("device").copy(buttons = mapOf(96 to 99)))
        assertEquals(mapOf(96 to 99), store.read("device").buttons)
        assertTrue(document.readText().contains("future"))
        store.restorePrevious("device", null)
        assertEquals(mapOf(96 to 97), store.read("device").buttons)
        store.resetMappings()
        assertEquals(null, store.read("device").buttons)
        assertEquals(0.1f, store.read("device").deadzone, 0f)
        assertTrue(document.readText().contains("future"))
    }

    @Test fun malformedOrFutureProfileCannotBeOverwritten() {
        val root = temporary.newFolder()
        val store = ControllerProfileStore(root)
        store.save("device", null, ControllerProfileStore.Profile())
        val document = root.listFiles()!!.single { it.extension == "json" }
        for (content in listOf("broken", "{\"schema\":2}")) {
            document.writeText(content)
            assertTrue(runCatching { store.save("device", null, ControllerProfileStore.Profile()) }.isFailure)
            assertEquals(content, document.readText())
        }
        assertTrue(runCatching { store.read("device", "") }.isFailure)
    }

    @Test fun offlineControllerInventoryAndScopedDefaultsSurviveReopening() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val pad = SavedPad("pad1", "Twin", ControllerHardwareProfile.Family.XBOX, mapOf(96 to 96))
        SavedPads(context).apply {
            remember(pad)
            remember(pad.copy(descriptor = "pad2"))
        }
        assertEquals(2, SavedPads(context).all().count { it.name == "Twin" })
        val root = temporary.newFolder()
        val store = ControllerProfileStore(root)
        val console = MappingDestination.key("one", "gc", null)
        val game = MappingDestination.key("one", "gc", "game")
        store.save("pad1", console, ControllerProfileStore.Profile(buttons = mapOf(96 to 97)))
        val reopened = ControllerProfileStore(root)
        assertEquals(97, reopened.read("pad1", game).buttons?.get(96))
        assertFalse(reopened.hasOverride("pad2", console))
        assertFalse(reopened.hasOverride("pad1", MappingDestination.key("two", "gc", null)))
        assertFalse(reopened.hasOverride("pad1", MappingDestination.key("one", "xbox", null)))
    }

    @Test fun mountSurvivesReopeningAndMappingChangesWithoutChangingSavedButtons() {
        val root = temporary.newFolder()
        val store = ControllerProfileStore(root)
        val old = ControllerProfileStore.Profile(buttons = mapOf(96 to 97), playerPort = 2, menuKeys = setOf(106, 107))
        store.save("device", null, old)
        val mount = PhysicalAssignment("pocket-1", "Pocket", visiblePercent = 54, cardinal = true)
        store.updateMount("device", mount)
        val reopened = ControllerProfileStore(root)
        assertEquals(old.copy(mount = mount), reopened.read("device"))
        reopened.save("device", null, old.copy(deadzone = 0.2f))
        assertEquals(mount, store.read("device").mount)
        assertTrue(runCatching { store.updateMount("device", mount.copy(visiblePercent = -1)) }.isFailure)
        assertEquals(mount, store.read("device").mount)
        store.resetMappings()
        assertEquals(mount, store.read("device").mount)
        assertEquals(2, store.read("device").playerPort)
    }
}
