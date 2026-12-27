package com.swordfish.lemuroid.app.mobile.feature.cartvault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream

class UpsDecoderTest {
    @get:Rule val temp = TemporaryFolder()

    private fun OutputStream.number(value: Long) {
        var n = value
        while (n >= 128) {
            write((n and 127).toInt())
            n = (n shr 7) - 1
        }
        write(n.toInt() or 128)
    }

    private fun OutputStream.footer(value: Long) {
        repeat(4) { write((value ushr (8 * it)).toInt()) }
    }

    private fun crc(bytes: ByteArray) = CRC32().apply { update(bytes) }.value

    private fun fixture(
        from: ByteArray,
        to: ByteArray,
        commands: ByteArray,
    ): ByteArray =
        ByteArrayOutputStream().apply {
            write("UPS1".toByteArray())
            number(from.size.toLong())
            number(to.size.toLong())
            write(commands)
            footer(crc(from))
            footer(crc(to))
            footer(crc(toByteArray()))
        }.toByteArray()

    @Test fun offsetsAcrossBlocksExpansionContractionAndFinalByte() {
        val base = temp.newFile()
        val patch = temp.newFile()
        val out = File(temp.root, "patched")
        val from = ByteArray(131072) { 12 }
        val to = from.copyOf(262145)
        val commands = ByteArrayOutputStream()
        commands.number(131070)
        repeat(131074) {
            commands.write(42)
            to[131070 + it] = (to[131070 + it].toInt() xor 42).toByte()
        }
        commands.write(0)
        for ((a, b) in listOf(from to to, to to from)) {
            base.writeBytes(a)
            patch.writeBytes(fixture(a, b, commands.toByteArray()))
            PatchDecoder().decode(base, patch, out) { true }
            assertArrayEquals(b, out.readBytes())
            assertArrayEquals(a, base.readBytes())
            check(out.delete())
        }
        val last = from.clone().apply { this[lastIndex] = 13 }
        val delta =
            ByteArrayOutputStream().apply {
                number(from.lastIndex.toLong())
                write(byteArrayOf(1, 0))
            }
        base.writeBytes(from)
        patch.writeBytes(fixture(from, last, delta.toByteArray()))
        PatchDecoder().decode(base, patch, out) { true }
        assertArrayEquals(last, out.readBytes())
    }

    @Test fun rejectEachChecksumAndMalformedCommandsCancelThenRetry() {
        val src = ByteArray(500000)
        val dest = src.clone().apply { this[0] = 42 }
        val base = temp.newFile().apply { writeBytes(src) }
        val patch = temp.newFile()
        val out = File(temp.root, "copy")
        val commands = byteArrayOf(-128, 42, 0)
        val valid = fixture(src, dest, commands)

        fun reject(
            bytes: ByteArray,
            expected: String,
            stop: String = "",
        ) {
            patch.writeBytes(bytes)
            val failure =
                runCatching {
                    UpsDecoder.decode(base, patch, out, 500000) { label, n ->
                        if ("original" in label) assertFalse(out.exists())
                        if (stop == label && n > 0) error("cancelled")
                    }
                }.exceptionOrNull()
            assertTrue(failure.toString(), failure?.message?.contains(expected) == true)
            assertFalse(out.exists())
            assertArrayEquals(src, base.readBytes())
        }
        reject(fixture(dest, dest, commands), "original CRC32")
        reject(fixture(src, src, commands), "output CRC32")
        reject(valid.clone().apply { this[lastIndex]++ }, "patch CRC32")
        reject(fixture(src, dest, byteArrayOf(-128, 42)), "terminator")
        reject(fixture(src, dest, ByteArray(10) { 127 }), "bounds")
        for (phase in listOf("Checking UPS patch", "Checking UPS original", "Applying UPS", "Checking UPS output")) {
            reject(valid, "cancelled", phase)
        }
        PatchDecoder().decode(base, patch, out) { true }
        assertArrayEquals(dest, out.readBytes())
    }

    /** Optional full-disc measurement on scratch storage, without a commercial disc or mod. */
    @Test fun discScale() {
        if (System.getenv("CARTDECK_UPS_BENCH") != "1") return
        val header =
            ByteBuffer.allocate(65536).apply {
                put("TEST01".toByteArray())
                putInt(28, 0xc2339f3d.toInt())
            }.array()
        val ciso =
            ByteBuffer.allocate(32768 + header.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("CISO".toByteArray()).putInt(header.size).put(1)
                position(32768)
                put(header)
            }.array()
        val raw = temp.newFile()
        val delta = temp.newFile()
        val staged = temp.newFile()
        val out = File(temp.root, "patched.iso")
        val size = DiscPreparation.SIZE
        val target = CRC32().apply { update(header) }
        val xor = ByteArray(65536) { 0x5a }
        val zero = ByteArray(65536)
        repeat(1024) { target.update(xor) }
        var left = size - header.size - 1024L * xor.size
        while (left > 0) {
            target.update(zero, 0, minOf(left, zero.size.toLong()).toInt())
            left -= zero.size
        }
        var last = "start"
        var time = System.nanoTime()

        fun step(label: String) {
            if (last == label) return
            val now = System.nanoTime()
            println("UPS bench $last ${(now - time) / 1000000} ms")
            last = label
            time = now
        }
        val original = DiscPreparation.stage("fixture.ciso", ciso.inputStream(), raw, ::step) {}
        step("build fixture")
        val checksum = CRC32()
        CheckedOutputStream(delta.outputStream().buffered(), checksum).use {
            it.write("UPS1".toByteArray())
            it.number(size)
            it.number(size)
            it.number(header.size.toLong())
            repeat(1024) { _ -> it.write(xor) }
            it.write(0)
            it.footer(original.crc)
            it.footer(target.value)
            it.footer(checksum.value)
        }
        step("stage patch")
        val choice =
            delta.inputStream().use { stream ->
                PatchInputs.read(stream, "fixture.ups", temp.root, retain = {
                        _,
                        f,
                    ->
                    f.copyTo(staged, true)
                }) { _, _ -> }
            }.single()
        assertNull(choice.mismatch(original))
        assertTrue(choice.mismatch(original.copy(crc = original.crc xor 1L))!!.contains("CRC32"))
        val hash = UpsDecoder.decode(raw, staged, out, size, original.sha256, choice.hash) { phase, _ -> step(phase) }
        step("independent check")
        assertEquals(size, out.length())
        assertEquals(hash, out.inputStream().use { it.digestTo(null) {} })
        assertEquals(original.sha256, raw.inputStream().use { it.digestTo(null) {} })
        println("UPS bench bytes=$size patch=${delta.length()} targetCRC=${target.value} sha256=$hash")
    }
}
