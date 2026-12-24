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
        assertEquals("128KiB 199/200 free", FlycastVmuReceipt.inspect(file))
        assertArrayEquals(card, file.readBytes())
    }
}
