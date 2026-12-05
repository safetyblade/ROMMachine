package com.swordfish.lemuroid.app.shared.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingProfileLibraryTest {
    private var nextId = 0

    private fun library(state: MappingProfileLibraryState = MappingProfileLibraryState.default()) =
        MappingProfileLibrary(state) { "profile-${++nextId}" }

    private fun assignment(
        control: String,
        input: String,
    ) = InputAssignment(control, input)

    @Test
    fun createRenameDuplicateAndActivate() {
        val library = library()
        val created =
            library.create("Arcade", MappingScope.CONSOLE_DEFAULT, listOf(assignment("A", "BTN_1")))
        assertTrue(created is MappingLibraryOutcome.Updated)
        val arcade = library.state.profiles.first { it.name == "Arcade" }

        assertTrue(library.rename(arcade.id, "Arcade Stick") is MappingLibraryOutcome.Updated)
        assertTrue(library.duplicate(arcade.id) is MappingLibraryOutcome.Updated)
        val copy = library.state.profiles.first { it.name == "Arcade Stick copy" }
        assertEquals(listOf(assignment("A", "BTN_1")), copy.assignments)

        assertTrue(library.activate(copy.id) is MappingLibraryOutcome.Updated)
        assertEquals(copy.id, library.state.activeProfileId)
    }

    @Test
    fun blankAndDuplicateNamesAreRejected() {
        val library = library()
        assertTrue(library.create("  ", MappingScope.CONSOLE_DEFAULT) is MappingLibraryOutcome.Rejected)
        library.create("Arcade", MappingScope.CONSOLE_DEFAULT)
        assertTrue(library.create("arcade", MappingScope.CONSOLE_DEFAULT) is MappingLibraryOutcome.Rejected)
        assertEquals(2, library.state.profiles.size)
    }

    @Test
    fun activeProfileCannotBeDeleted() {
        val library = library()
        library.create("Arcade", MappingScope.CONSOLE_DEFAULT)
        val arcade = library.state.profiles.first { it.name == "Arcade" }
        assertTrue(library.delete(arcade.id) is MappingLibraryOutcome.Updated)
        assertTrue(
            library.delete(MappingProfileLibraryState.DEFAULT_PROFILE_ID) is MappingLibraryOutcome.Rejected,
        )
        assertEquals(1, library.state.profiles.size)
    }

    @Test
    fun codecRoundTripsProfilesAndActiveId() {
        val state =
            MappingProfileLibraryState(
                profiles =
                    listOf(
                        MappingProfile(
                            "p|1",
                            "Arcade = Pro",
                            MappingScope.CARTRIDGE_OVERRIDE,
                            listOf(assignment("A", "BTN_1"), assignment("B", "BTN_2")),
                        ),
                        MappingProfile("p2", "Quiet", MappingScope.CONSOLE_DEFAULT, emptyList()),
                    ),
                activeProfileId = "p2",
            )
        assertEquals(state, MappingProfileCodec.decode(MappingProfileCodec.encode(state)))
    }

    @Test
    fun codecRejectsCorruptContent() {
        assertNull(MappingProfileCodec.decode(null))
        assertNull(MappingProfileCodec.decode(""))
        assertNull(MappingProfileCodec.decode("version=v9\nkind=mapping-profiles"))
        assertNull(MappingProfileCodec.decode("version=v1\nkind=mapping-profiles"))
        assertNull(
            MappingProfileCodec.decode("version=v1\nkind=mapping-profiles\nprofile=p1|Name|NOPE"),
        )
        assertNull(
            MappingProfileCodec.decode(
                "version=v1\nkind=mapping-profiles\nprofile=p1|Name|CONSOLE_DEFAULT\nactive=ghost",
            ),
        )
    }

    @Test
    fun flowAppliesSessionEditsThroughPersist() {
        val library = library()
        var persisted: MappingProfileLibraryState? = null
        val flow =
            MappingEditorFlow(
                library = library,
                supportedScopes = setOf(MappingScope.PHYSICAL_DEVICE_DEFAULT),
                defaultsForScope = { listOf(assignment("A", "BTN_0")) },
                persist = { candidate ->
                    persisted = candidate
                    true
                },
            )
        assertTrue(flow.beginEdit(MappingProfileLibraryState.DEFAULT_PROFILE_ID))
        assertTrue(flow.beginCapture("A"))
        assertTrue(flow.onPhysicalInput("BTN_9"))
        assertEquals(MappingApplyOutcome.Applied, flow.apply())
        assertFalse(flow.isEditing())
        val expected = listOf(assignment("A", "BTN_9"))
        assertEquals(expected, library.state.activeProfile()?.assignments)
        assertEquals(expected, persisted?.activeProfile()?.assignments)
    }

    @Test
    fun failedPersistLeavesPreviousProfileUntouchedAndSessionOpen() {
        val original = listOf(assignment("A", "BTN_1"))
        val state =
            MappingProfileLibraryState(
                listOf(
                    MappingProfile(
                        "p1",
                        "Main",
                        MappingScope.PHYSICAL_DEVICE_DEFAULT,
                        original,
                    ),
                ),
                activeProfileId = "p1",
            )
        val library = MappingProfileLibrary(state) { "unused" }
        val flow =
            MappingEditorFlow(
                library = library,
                supportedScopes = setOf(MappingScope.PHYSICAL_DEVICE_DEFAULT),
                defaultsForScope = { emptyList() },
                persist = { false },
            )
        assertTrue(flow.beginEdit("p1"))
        flow.beginCapture("A")
        flow.onPhysicalInput("BTN_2")
        assertEquals(MappingApplyOutcome.PersistFailed, flow.apply())
        assertTrue(flow.isEditing())
        assertTrue(flow.isDirty())
        assertEquals(original, library.state.profile("p1")?.assignments)
    }

    @Test
    fun conflictBlocksApplyAndDiscardRestores() {
        val library = library()
        val flow =
            MappingEditorFlow(
                library = library,
                supportedScopes = setOf(MappingScope.PHYSICAL_DEVICE_DEFAULT),
                defaultsForScope = { emptyList() },
                persist = { true },
            )
        val id = MappingProfileLibraryState.DEFAULT_PROFILE_ID
        library.replaceAssignments(id, listOf(assignment("A", "BTN_1"), assignment("B", "BTN_2")))
        assertTrue(flow.beginEdit(id))
        flow.beginCapture("B")
        flow.onPhysicalInput("BTN_1")
        val outcome = flow.apply()
        assertTrue(outcome is MappingApplyOutcome.ConflictUnresolved)
        flow.discard()
        assertFalse(flow.isEditing())
        assertEquals(
            listOf(assignment("A", "BTN_1"), assignment("B", "BTN_2")),
            library.state.profile(id)?.assignments,
        )
    }

    @Test
    fun resetRequiresConfirmation() {
        val library = library()
        val defaults = listOf(assignment("A", "BTN_0"), assignment("B", "BTN_0B"))
        val flow =
            MappingEditorFlow(
                library = library,
                supportedScopes = setOf(MappingScope.PHYSICAL_DEVICE_DEFAULT),
                defaultsForScope = { defaults },
                persist = { true },
            )
        val id = MappingProfileLibraryState.DEFAULT_PROFILE_ID
        library.replaceAssignments(id, listOf(assignment("A", "BTN_1"), assignment("B", "BTN_2")))
        assertTrue(flow.beginEdit(id))
        assertFalse(flow.resetWithConfirmation(confirmed = false))
        assertTrue(flow.isDirty().not())
        assertTrue(flow.resetWithConfirmation(confirmed = true))
        assertEquals(defaults, flow.session()?.assignments())
    }
}
