package com.swordfish.lemuroid.app.shared.input

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArcGamepadPresetTest {
    @Test
    fun triggerPresetPreservesAllNativeActionsAndDoesNotWriteOriginal() {
        val original = mapOf(KeyEvent.KEYCODE_BUTTON_R2 to KeyEvent.KEYCODE_BUTTON_R2)
        val preset = MotionArcGamepadPreset.applyTo(original)
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, original[KeyEvent.KEYCODE_BUTTON_R2])
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, preset[KeyEvent.KEYCODE_BUTTON_R2])
        assertEquals(KeyEvent.KEYCODE_BUTTON_Y, preset[KeyEvent.KEYCODE_BUTTON_L2])
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, preset[KeyEvent.KEYCODE_BUTTON_Y])
        assertEquals(KeyEvent.KEYCODE_BUTTON_L2, preset[KeyEvent.KEYCODE_BUTTON_X])
        assertEquals(preset.keys, preset.values.toSet())
        assertFalse(KeyEvent.KEYCODE_BUTTON_MODE in preset)
        assertTrue(preset.values.all { RetroKey(it) in InputDeviceManager.OUTPUT_KEYS })
    }

    @Test
    fun draftCanBeUndoneAndDoesNotChangeSavedBindingsUntilConfirmation() {
        val original = mapOf(KeyEvent.KEYCODE_BUTTON_R2 to KeyEvent.KEYCODE_BUTTON_R2)
        val draft = ControllerMappingDraft(original)
        draft.reset(MotionArcGamepadPreset.applyTo(draft.bindings))
        assertTrue(draft.dirty)
        assertEquals(original, draft.savedBindings)
        draft.undo()
        assertEquals(original, draft.bindings)
        assertFalse(draft.dirty)
    }
}
