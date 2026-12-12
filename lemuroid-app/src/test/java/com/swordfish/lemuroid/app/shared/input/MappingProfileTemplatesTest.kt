package com.swordfish.lemuroid.app.shared.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingProfileTemplatesTest {
    private val scope = MappingScope.PHYSICAL_DEVICE_DEFAULT
    private val available = setOf(96, 97)
    private val targets = setOf(96, 97)
    private val original = mapOf(96 to 96, 97 to 97, 108 to 108)
    private val swapped = mapOf(96 to 97, 97 to 96)

    @Test
    fun namedTemplatePreviewsIntoCanonicalDraftWithoutCommitting() {
        val profile =
            MappingProfile("swap", "Swap", scope, MappingProfileTemplates.snapshot(swapped, available, targets))
        val proposal = requireNotNull(MappingProfileTemplates.preview(profile, scope, original, available, targets))
        val transaction = ControllerMappingDraft(original)
        transaction.reset(proposal)
        assertEquals(original + swapped, transaction.bindings)
        assertEquals(original, transaction.savedBindings)
        assertTrue(transaction.dirty)
        transaction.cancel()
        assertEquals(original, transaction.bindings)
    }

    @Test
    fun legacyStringsWrongScopeUnreportedInputsAndCollisionsCannotApply() {
        val profile =
            MappingProfile("swap", "Swap", scope, MappingProfileTemplates.snapshot(swapped, available, targets))
        assertNull(
            MappingProfileTemplates.preview(profile, MappingScope.CARTRIDGE_OVERRIDE, original, available, targets),
        )
        assertNull(MappingProfileTemplates.preview(profile, scope, original, setOf(96), targets))
        val legacy = profile.copy(assignments = listOf(InputAssignment("Cross", "A")))
        assertNull(MappingProfileTemplates.preview(legacy, scope, original, available, targets))
        val partial = profile.copy(assignments = profile.assignments.take(1))
        assertNull(MappingProfileTemplates.preview(partial, scope, original, available, targets))
    }
}
