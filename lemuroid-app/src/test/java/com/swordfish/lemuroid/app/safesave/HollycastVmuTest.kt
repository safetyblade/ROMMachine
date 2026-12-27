package com.swordfish.lemuroid.app.safesave

import com.swordfish.lemuroid.lib.saves.safesave.HollycastVmu
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class HollycastVmuTest {
    private val card = ByteArray(131072).apply { fill(0x55, 255 * 512, 255 * 512 + 16) }

    @Test fun littleEndianBundleChecksEverySlotBeforeReturning() {
        val other = card.clone().apply { this[0] = 42 }
        val stream = ByteArrayOutputStream()
        HollycastVmu.write(mapOf("A1.bin" to card, "B2.vmu" to other), stream)
        val bytes = stream.toByteArray()
        assertArrayEquals(
            byteArrayOf(72, 67, 83, 65, 86, 69, 0, 1, 2, 0, 0, 0, 6, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0),
            bytes.copyOf(24),
        )
        val verified = HollycastVmu.read(bytes.inputStream())
        assertArrayEquals(card, verified.getValue("A1.bin"))
        assertArrayEquals(other, verified.getValue("B2.vmu"))
        for (bad in listOf(
            bytes + 1.toByte(),
            bytes.copyOf(bytes.size - 1),
            bytes.clone().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() },
            bytes.clone().apply { this[8] = 127 },
        )) {
            assertTrue(runCatching { HollycastVmu.read(bad.inputStream()) }.isFailure)
        }
    }

    @Test fun refusesUnsafeAndNonCardExports() {
        for (name in listOf("../A.bin", "dc_boot.bin", "test.state", "/B.bin", "DC_FLASH.BIN")) {
            assertTrue(runCatching { HollycastVmu.write(mapOf(name to card), ByteArrayOutputStream()) }.isFailure)
        }
    }
}
