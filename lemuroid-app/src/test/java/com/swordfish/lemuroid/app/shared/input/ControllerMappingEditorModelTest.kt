package com.swordfish.lemuroid.app.shared.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerMappingEditorModelTest {
    private var nextId = 0

    private val defaults =
        listOf(
            InputAssignment("A", "BTN_1"),
            InputAssignment("B", "BTN_2"),
        )

    private fun newCore(): Triple<MappingProfileLibrary, MappingEditorFlow, ControllerMappingScreenCore> {
        val library =
            MappingProfileLibrary(MappingProfileLibraryState.default(defaults)) { "profile-${++nextId}" }
        val flow =
            MappingEditorFlow(
                library = library,
                supportedScopes = setOf(MappingScope.PHYSICAL_DEVICE_DEFAULT),
                defaultsForScope = { defaults },
                persist = { true },
            )
        return Triple(library, flow, ControllerMappingScreenCore(library, flow))
    }

    @Test
    fun rowsComeFromTheSessionDraftWhileEditing() {
        val (_, flow, core) = newCore()
        assertTrue(flow.beginEdit(MappingProfileLibraryState.DEFAULT_PROFILE_ID))
        val model = core.model()
        assertEquals("Default", model.editingProfileName)
        assertEquals(listOf("A", "B"), model.rows.map { it.consoleControl })
        assertEquals(listOf("BTN_1", "BTN_2"), model.rows.map { it.physicalInput })
        assertFalse(model.dirty)
    }

    @Test
    fun capturePromptNamesTheControlBeingCaptured() {
        val (_, flow, core) = newCore()
        flow.beginEdit(MappingProfileLibraryState.DEFAULT_PROFILE_ID)
        assertTrue(core.beginCapture("A"))
        val model = core.model()
        assertEquals("Press a button for A", model.capturePrompt)
        assertTrue(model.rows.first { it.consoleControl == "A" }.isCaptureTarget)
        core.cancelCapture()
        assertNull(core.model().capturePrompt)
    }

    @Test
    fun conflictsAreNamedAndBlockApply() {
        val (_, flow, core) = newCore()
        flow.beginEdit(MappingProfileLibraryState.DEFAULT_PROFILE_ID)
        flow.beginCapture("B")
        assertTrue(flow.onPhysicalInput("BTN_1"))
        val model = core.model()
        assertEquals(1, model.conflictTexts.size)
        assertTrue(model.conflictTexts.single().contains("BTN_1"))
        assertTrue(model.conflictTexts.single().contains("A"))
        assertTrue(model.conflictTexts.single().contains("B"))
        assertFalse(model.canApply)
        assertTrue(model.dirty)
    }

    @Test
    fun quickSwapExchangesInputsThroughTheFlow() {
        val (_, flow, core) = newCore()
        flow.beginEdit(MappingProfileLibraryState.DEFAULT_PROFILE_ID)
        core.tapSwap("A")
        assertEquals("Tap another control to swap it with A", core.model().swapHint)
        core.tapSwap("B")
        val model = core.model()
        assertEquals("BTN_2", model.rows.first { it.consoleControl == "A" }.physicalInput)
        assertEquals("BTN_1", model.rows.first { it.consoleControl == "B" }.physicalInput)
        assertNull(model.swapHint)
        assertTrue(model.dirty)
    }

    @Test
    fun libraryActionsSurfaceRejectionsVerbatim() {
        val (_, _, core) = newCore()
        core.deleteProfile(MappingProfileLibraryState.DEFAULT_PROFILE_ID)
        assertEquals("The active profile cannot be deleted", core.model().libraryError)
        core.createProfile("  ", MappingScope.PHYSICAL_DEVICE_DEFAULT)
        assertEquals("Profile name is blank", core.model().libraryError)
        core.createProfile("Arcade", MappingScope.PHYSICAL_DEVICE_DEFAULT)
        assertNull(core.model().libraryError)
        assertEquals(listOf("Default", "Arcade"), core.model().libraryRows.map { it.name })
        assertTrue(
            core
                .model()
                .libraryRows
                .first()
                .isActive,
        )
    }

    @Test
    fun duplicateAndRenameGoThroughTheLibrary() {
        val (library, _, core) = newCore()
        core.duplicateProfile(MappingProfileLibraryState.DEFAULT_PROFILE_ID)
        assertNull(core.model().libraryError)
        val copy = library.state.profiles.first { it.name == "Default copy" }
        core.renameProfile(copy.id, "Default")
        assertEquals("A profile named \"Default\" already exists", core.model().libraryError)
        core.renameProfile(copy.id, "Pad 2")
        assertNull(core.model().libraryError)
        assertEquals("Pad 2", library.state.profile(copy.id)?.name)
    }
}
