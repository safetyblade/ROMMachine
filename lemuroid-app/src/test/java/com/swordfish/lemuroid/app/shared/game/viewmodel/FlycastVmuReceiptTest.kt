package com.swordfish.lemuroid.app.shared.game.viewmodel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FlycastVmuReceiptTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun readOnlyCardProbeDistinguishesCapacityAndNonstandardFiles() {
        val file = temp.newFile("T1401N.A1.bin")
        assertEquals("unexpected length", FlycastVmuReceipt.inspect(file))
        val card = ByteArray(131072)
        file.writeBytes(card)
        assertEquals("unrecognised header", FlycastVmuReceipt.inspect(file))
        val root = 255 * 512
        card.fill(0x55, root, root + 16)
        card[root + 70] = 254.toByte()
        card[root + 72] = 1
        card[root + 80] = 200.toByte()
        for (i in 0 until 199) {
            card[254 * 512 + i * 2] = 0xfc.toByte()
            card[254 * 512 + i * 2 + 1] = 0xff.toByte()
        }
        file.writeBytes(card)
        assertEquals("128KiB 199 of 200 free", FlycastVmuReceipt.inspect(file))
        assertArrayEquals(card, file.readBytes())
    }

    @Test fun primeAllMaplePortsWithoutInventingHardwarePlayers() {
        val ports = mutableListOf<Pair<Int, Int>>()
        ControllerPlan.initializeFlycast { port, type -> ports.add(port to type) }
        assertEquals(listOf(0 to 1, 1 to 0, 2 to 0, 3 to 0), ports)
    }

    @Test fun onlyKnownDivergentAutomaticSnapshotsAreHeldBack() {
        val card = ByteArray(131072)
        val root = 255 * 512
        card.fill(0x55, root, root + 16)
        card[root + 70] = 254.toByte()
        card[root + 72] = 1
        val first = 2274503
        val state = ByteArray(first + card.size + 512)
        state[0] = 0x56
        state[1] = 3
        state.fill(10, first, first + 25)
        state[first + 5] = 0
        state[first + 6] = 0
        assertEquals("no-vmu", FlycastResume.conflict(state, card))
        state[first] = 1
        state[first + 1] = 0
        card.copyInto(state, first + 2)
        assertEquals(null, FlycastResume.conflict(state, card))
        card[42] = 1
        assertEquals("different-vmu", FlycastResume.conflict(state, card))
        val buffered = ByteArray(state.size)
        buffered[0] = 0x56
        buffered[1] = 3
        buffered[2274418] = 4
        buffered[2274418 + 12 + 4] = 2
        buffered[2274418 + 16 + 8 + 63 + 2] = 1
        buffered[first + 8 + 4] = 1
        state.copyInto(buffered, first + 20, first, first + card.size + 2)
        assertEquals("different-vmu", FlycastResume.conflict(buffered, card))
        buffered[2274418 + 3] = 1
        assertEquals(null, FlycastResume.conflict(buffered, card))
        state[0] = 0
        assertEquals(null, FlycastResume.conflict(state, card))
        assertEquals(null, FlycastResume.conflict(byteArrayOf(), card))
    }
}
