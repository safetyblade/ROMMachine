package com.swordfish.lemuroid.app.safesave

import com.swordfish.lemuroid.lib.saves.safesave.VmuDirectory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VmuDirectoryTest {
    internal fun fixture(blocks: Int): ByteArray {
        val data = ByteArray(131072)

        fun put(
            i: Int,
            n: Int,
        ) {
            data[i] = n.toByte()
            data[i + 1] = (n ushr 8).toByte()
        }
        val root = 255 * 512
        data.fill(0x55, root, root + 16)
        listOf(254, 1, 253, 13, 5, 200).forEachIndexed { i, n -> put(root + 70 + 2 * i, n) }
        val dir = 253 * 512
        data[dir] = 0x33
        "EXAMPLE".toByteArray().copyInto(data, dir + 4)
        put(dir + 2, 199)
        put(dir + 24, blocks)
        for (i in 0..199) put(
            254 * 512 + 2 * i,
            when {
                i < 200 - blocks -> 0xfffc
                i == 200 - blocks -> 0xfffa
                else -> i - 1
            },
        )
        val header = 199 * 512
        "Test challenge".toByteArray().copyInto(data, header + 16)
        put(header + 72, 512 * blocks - 160)
        // Independent bit-at-a-time VMS CRC over the declared bytes, excluding block padding.
        var crc = 0
        repeat(512 * blocks - 32) { index ->
            val byte = data[(199 - index / 512) * 512 + index % 512].toInt()
            for (bit in 7 downTo 0) {
                val high = (crc ushr 15) xor ((byte ushr bit) and 1)
                crc = (crc shl 1) and 65535
                if (high != 0)crc = crc xor 0x1021
            }
        }
        put(header + 70, crc)
        return data
    }

    @Test fun missingFinalAllocationPhaseRepairsOnlyLinks() {
        for (blocks in listOf(2, 12)) {
            val intact = fixture(blocks)
            assertNull(VmuDirectory.inspect(intact).repair)
            val broken = intact.copyOf()
            for (i in 192..199) {
                broken[254 * 512 + 2 * i] = 0xfc.toByte()
                broken[254 * 512 + 2 * i + 1] = 0xff.toByte()
            }
            val original = broken.copyOf()
            val result = VmuDirectory.inspect(broken)
            assertTrue(result.label.contains("Test challenge"))
            assertArrayEquals(intact, result.repair)
            assertArrayEquals(original, broken)
            broken[198 * 512] = 1
            assertNull(VmuDirectory.inspect(broken).repair)
        }
    }

    @Test fun ambiguousOrUnrelatedDamageCannotTriggerRepair() {
        val data = fixture(12)
        data[254 * 512 + 398] = 0xfc.toByte()
        data[254 * 512 + 399] = 0xff.toByte()
        data[253 * 512 + 32] = 0x33
        assertNull(VmuDirectory.inspect(data).repair)
        data[253 * 512 + 32] = 0
        data[254 * 512 + 100] = 0
        assertNull(VmuDirectory.inspect(data).repair)
        assertNull(VmuDirectory.inspect(data.copyOf(900)).repair)
        assertNull(VmuDirectory.inspect(ByteArray(131072)).repair)
    }
}
