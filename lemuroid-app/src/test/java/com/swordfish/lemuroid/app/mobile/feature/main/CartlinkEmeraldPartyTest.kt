package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkEmeraldPartyTest {
    private val sizes = intArrayOf(3884, 3968, 3968, 3968, 3848, 3968, 3968, 3968, 3968, 3968, 3968, 3968, 3968, 2000)

    private fun write(
        a: ByteArray,
        at: Int,
        value: Long,
        bytes: Int,
    ) {
        repeat(bytes) { a[at + it] = (value ushr (8 * it)).toByte() }
    }

    private fun checksum(
        a: ByteArray,
        start: Int,
        length: Int,
    ): Long {
        var sum = 0L
        for (i in start until start + length step 4) {
            val word = (0..3).sumOf { j -> (a[i + j].toLong() and 255L) shl (8 * j) }
            sum = (sum + word) and 0xffffffffL
        }
        return (sum + (sum ushr 16)) and 65535
    }

    private fun fixture(
        slotIndex: Int,
        counter: Long,
        species: Int,
        pid: Long = 0L,
    ): ByteArray {
        val result = ByteArray(131072)
        val base = slotIndex * 0xe000
        // Rotate sector order so physical position cannot be confused with logical id.
        for (n in 0..13) {
            val id = (n + 12) % 14
            val start = base + n * 4096
            write(result, start + 0xff4, id.toLong(), 2)
            write(result, start + 0xff8, 0x08012025, 4)
            write(result, start + 0xffc, counter, 4)
            if (id == 1) {
                write(result, start + 0x234, 1, 4)
                val mon = start + 0x238
                write(result, mon, pid, 4)
                val trainer = 0x11223344L
                write(result, mon + 4, trainer, 4)
                result[mon + 19] = 2
                // Independent fixture: PID 0 is GAEM; PID 6 is AGEM.
                val plain = ByteArray(48)
                val growth = if (pid == 6L) 12 else 0
                val attacks = if (pid == 6L) 0 else 12
                write(plain, growth, species.toLong(), 2)
                write(plain, attacks, 33, 2)
                plain[attacks + 8] = 35
                write(result, mon + 28, (species + 33 + 35).toLong(), 2)
                val key = pid xor trainer
                for (i in plain.indices) {
                    result[mon + 32 + i] = (plain[i].toInt() xor (key ushr ((i % 4) * 8)).toInt()).toByte()
                }
                result[mon + 84] = 5
                write(result, mon + 86, 19, 2)
                write(result, mon + 88, 20, 2)
            }
            write(result, start + 0xff6, checksum(result, start, sizes[id]), 2)
        }
        return result
    }

    @Test
    fun decodesRotatedEncryptedPartyWithoutTrainerIdentity() {
        val saved = JSONObject(requireNotNull(CartlinkEmeraldParty.decodeVerifiedSave(fixture(1, 7, 283, 6))))
        assertFalse(saved.getBoolean("live"))
        val mon = saved.getJSONArray("party").getJSONObject(0)
        assertEquals("mudkip", mon.getString("pokemonLookup"))
        assertEquals(5, mon.getInt("level"))
        assertEquals(19, mon.getInt("hp"))
        assertEquals(33, mon.getJSONArray("moves").getJSONObject(0).getInt("moveId"))
        assertFalse(mon.has("trainerId"))
        assertFalse(mon.has("pid"))
    }

    @Test
    fun rejectsCorruptionAndUsesOlderCompleteSlot() {
        val old = fixture(0, 6, 25)
        val latest = fixture(1, 7, 283)
        latest.copyInto(old, 0xe000, 0xe000, 0x1c000)

        fun lookup(bytes: ByteArray): String =
            JSONObject(requireNotNull(CartlinkEmeraldParty.decodeVerifiedSave(bytes)))
                .getJSONArray("party").getJSONObject(0).getString("pokemonLookup")
        assertEquals("mudkip", lookup(old))
        old[0xe000 + 3 * 4096 + 0x238 + 32] = 0
        assertEquals("25", lookup(old))
        assertNull(CartlinkEmeraldParty.decodeVerifiedSave(ByteArray(131072)))
        assertNull(CartlinkEmeraldParty.decodeVerifiedSave(ByteArray(100)))
    }

    @Test
    fun rejectsInvalidPokemonChecksumEvenWithValidSectorChecksum() {
        val data = fixture(1, 7, 25)
        val start = 0xe000 + 3 * 4096
        data[start + 0x238 + 32] = 0
        write(data, start + 0xff6, checksum(data, start, sizes[1]), 2)
        assertNull(CartlinkEmeraldParty.decodeVerifiedSave(data))
    }
}
