package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Test

class VitaPadContactsTest {
    @Test fun independentPanelsMergeDigitalAndAnalogEdgesAndReleaseOnPause() {
        val contacts = VitaPadContacts()
        val events = mutableListOf<Pair<Int, Int>>()

        fun emit(
            action: Int,
            id: Int,
            x: Float,
            y: Float,
        ): Boolean {
            require(x in 0f..1f && y in 0f..1f)
            events += action to id
            return true
        }
        contacts.key(true, true, ::emit)
        contacts.motion(0f, 0f, 1f, 1f, ::emit)
        contacts.key(true, false, ::emit)
        contacts.motion(1f, -1f, 0f, 1f, ::emit)
        contacts.clear(::emit)
        contacts.clear(::emit)
        assertEquals(listOf(0 to 32, 0 to 33, 2 to 32, 1 to 33, 2 to 33), events)
    }
}
