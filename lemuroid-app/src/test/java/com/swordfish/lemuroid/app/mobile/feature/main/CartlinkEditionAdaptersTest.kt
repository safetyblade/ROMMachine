package com.swordfish.lemuroid.app.mobile.feature.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CartlinkEditionAdaptersTest {
    private val emerald = CartlinkEditionAdapters.registered.single()

    @Test
    fun onlyExactFingerprintCoreAndSizeResolve() {
        fun match(
            system: String = "gba",
            core: String = emerald.coreLibraryName,
            size: Long = emerald.size,
            hash: String = emerald.sha1,
        ) = CartlinkEditionAdapters.match(system, core, size, hash)

        assertEquals(emerald, match())
        assertNull(match(hash = "0".repeat(40)))
        assertNull(match(core = "other.so"))
        assertNull(match(system = "gb"))
        assertNull(match(size = emerald.size + 1))
        assertNull(match(hash = emerald.sha1.uppercase()))
        assertEquals(CartlinkEditionAdapters.ReleaseKind.OFFICIAL, emerald.releaseKind)
    }

    @Test
    fun filenameAndLengthCannotGrantAdapterAccess() {
        val temp = File.createTempFile("Pokemon Emerald", ".gba")
        try {
            java.io.RandomAccessFile(temp, "rw").use { it.setLength(emerald.size) }
            assertNull(CartlinkEditionAdapters.resolve("gba", emerald.coreLibraryName, temp))
        } finally {
            temp.delete()
        }
    }

    @Test
    fun staleAndCrossProfileResultsAreDiscarded() {
        val session = CartlinkAdapterSession()
        val old = session.begin("owner")
        val next = session.begin("secondary")
        assertNull(session.bind(old, emerald))
        val binding = requireNotNull(session.bind(next, emerald))
        assertNull(session.binding("owner"))
        assertTrue(session.current(binding, "secondary"))
        session.publishSave(binding, "snapshot")
        assertEquals("snapshot", session.savedParty("secondary"))
        assertNull(session.savedParty("owner"))
        val newTicket = session.begin("secondary")
        assertFalse(session.current(binding, "secondary"))
        val replacement = session.bind(newTicket, emerald)
        assertNotNull(replacement)
        session.publishSave(binding, "stale")
        assertNull(session.savedParty("secondary"))
        session.invalidate()
        assertNull(session.binding("secondary"))
    }
}
