package com.swordfish.lemuroid.app.mobile.feature.main

import android.view.KeyEvent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class CartlinkRuntimeInputTest {
    @Test
    fun observationsAreBoundedToEnabledSessionAndDuplicateAxesAreSuppressed() =
        runBlocking {
            val stream = CartlinkRuntimeInput { 42L }
            val observed = mutableListOf<CartlinkRuntimeInput.Event>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { stream.events.collect { observed.add(it) } }
            stream.button(0, 96, KeyEvent.ACTION_DOWN)
            stream.configure(true)
            stream.button(1, 96, KeyEvent.ACTION_DOWN)
            stream.motion(1, 0, 0.5f, -0.5f)
            stream.motion(1, 0, 0.5f, -0.5f)
            stream.button(1, 96, KeyEvent.ACTION_UP)
            stream.configure(false)
            stream.button(1, 96, KeyEvent.ACTION_DOWN)
            yield()
            assertEquals(listOf("reset", "button", "axis", "button", "reset"), observed.map { it.kind })
            assertEquals(listOf(1L, 2L, 3L, 4L, 5L), observed.map { it.sequence })
            assertEquals(1, observed[1].port)
            assertEquals(42L, observed[1].atMs)
            job.cancelAndJoin()
        }
}
