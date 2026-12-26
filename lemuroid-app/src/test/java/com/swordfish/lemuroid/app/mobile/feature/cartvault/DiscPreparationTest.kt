package com.swordfish.lemuroid.app.mobile.feature.cartvault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.DeflaterOutputStream

class DiscPreparationTest {
    @get:Rule val temp = TemporaryFolder()

    private fun game(size: Int) =
        ByteBuffer.allocate(size).apply {
            put("GALE01".toByteArray())
            put(7, 2)
            putInt(28, 0xc2339f3d.toInt())
            put(500, 42)
        }.array()

    private fun gcz(
        raw: ByteArray,
        stored: Boolean,
    ): ByteArray {
        val packed =
            if (stored) {
                raw
            } else {
                ByteArrayOutputStream().apply {
                    DeflaterOutputStream(this).use { it.write(raw) }
                }.toByteArray()
            }
        return ByteBuffer.allocate(44 + packed.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0xb10bc001.toInt()).putInt(0).putLong(packed.size.toLong()).putLong(raw.size.toLong())
            putInt(raw.size).putInt(1).putLong(if (stored) Long.MIN_VALUE else 0)
            putInt(Adler32().apply { update(packed) }.value.toInt()).put(packed)
        }.array()
    }

    private fun rvz(raw: ByteArray): ByteArray {
        val hash = MessageDigest.getInstance("SHA-1")
        val header =
            ByteBuffer.allocate(220).apply {
                putInt(1).putInt(12, 32768)
                position(16)
                put(raw, 0, 128)
                position(180)
                putInt(1).putLong(292).putInt(24).putInt(1).putLong(316).putInt(12)
            }.array()
        return ByteBuffer.allocate(328 + raw.size).apply {
            putInt(0x52565a01).putInt(0x1000000).putInt(0x30000).putInt(220)
            put(hash.digest(header)).putLong(raw.size.toLong()).putLong(capacity().toLong())
            put(hash.digest(array().copyOf(52))).put(header)
            putLong(128).putLong(raw.size - 128L).putInt(0).putInt(1)
            putInt(82).putInt(raw.size).putInt(0).put(raw)
        }.array()
    }

    @Test fun opaqueImagesHaveIdenticalRawIdentityAndValidateBeforePublication() {
        val raw = game(32768)
        val original = PatchInputs.base("game.iso", raw.inputStream()) {}
        for (data in listOf(gcz(raw, false), gcz(raw, true), rvz(raw))) {
            val out = temp.newFile()
            val phases = mutableListOf<String>()
            val reviewed = DiscPreparation.stage("opaque", data.inputStream(), out, { phases.add(it) }) {}
            assertEquals(original.sha256, reviewed.sha256)
            assertEquals("GALE01", reviewed.discId)
            assertEquals(2, reviewed.discRevision)
            assertEquals("Validating prepared ISO", phases.last())
            assertArrayEquals(raw, out.readBytes())
            assertTrue(!temp.root.resolve("input.rvz").exists())
            data[40] = (data[40].toInt() xor 1).toByte()
            assertTrue(runCatching { DiscPreparation.stage("game.iso", data.inputStream(), out, {}) {} }.isFailure)
        }
    }

    @Test fun cisoSparseMapIsBoundedAndRejectsTruncationOrInsufficientSpace() {
        val data =
            ByteBuffer.allocate(32768 + 65536).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("CISO".toByteArray()).putInt(65536).put(1)
                position(32768)
                put(game(65536))
            }.array()
        var size = 0L
        val sink =
            object : OutputStream() {
                override fun write(b: Int) = error("Unexpected single byte")

                override fun write(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ) {
                    if (size == 0L) assertEquals(42, b[500].toInt()) else assertEquals(0, b[500].toInt())
                    size += len
                }
            }

        fun run(
            bytes: ByteArray,
            budget: Long,
        ) = DiscPreparation.ciso(DataInputStream(bytes.inputStream()), sink, {
            require(it <= budget)
        }) {}
        assertTrue(runCatching { run(data, 1) }.isFailure)
        assertTrue(runCatching { run(data.copyOf(data.size - 1), Long.MAX_VALUE) }.isFailure)
        assertEquals(0L, size)
        assertTrue(run(data, Long.MAX_VALUE))
        assertEquals(DiscPreparation.SIZE, size)
        data[9] = 2
        assertTrue(runCatching { run(data, Long.MAX_VALUE) }.isFailure)
    }

    @Test fun akaneiaContractIsBoundToPatchBytesAndEntireSource() {
        val patch =
            PatchChoice(
                null,
                "renamed",
                "Xdelta",
                "005d5667dffa345bfba5f08e6849a4ff2965633584e8a3da74ceba7556204608",
                244145669,
                0,
                DiscPreparation.SIZE,
            )
        val wrong = PatchInputs.base("test.iso", game(32768).inputStream()) {}
        assertTrue(patch.mismatch(wrong)!!.contains("checksum"))
        val reference =
            wrong.copy(
                size = DiscPreparation.SIZE,
                crc = 0x5365c84b,
                sha1 = "d4e70c064cc714ba8400a849cf299dbd1aa326fc",
            )
        assertNull(patch.mismatch(reference))
        assertTrue(patch.mismatch(reference.copy(discRevision = 1))!!.contains("Rev 2"))
        assertTrue(patch.mismatch(reference.copy(sha1 = ""))!!.contains("checksum"))
    }

    @Test fun rvzLiteralAndGeneratedPadding() {
        RandomAccessFile(temp.newFile(), "r").use {
            val tokens = ByteBuffer.allocate(78).putInt(2).putShort(0x1234).putInt(Int.MIN_VALUE or 120)
            val got = RvzReader(it).unpack(ByteBuffer.wrap(tokens.array()), 122)
            assertArrayEquals(byteArrayOf(0x12, 0x34) + ByteArray(120), got)
        }
    }

    @Test fun cisoTrailerIntegrity() {
        val block = 2097152
        val image =
            ByteBuffer.allocate(32768 + 2 * block).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("CISO".toByteArray()).putInt(block).put(1)
                put(8 + ((DiscPreparation.SIZE - 1) / block).toInt(), 1)
                position(32768)
                put(game(65536))
            }.array()
        val sink =
            object : OutputStream() {
                override fun write(b: Int) = error("single")

                override fun write(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ) {}
            }

        fun parse(bytes: ByteArray): CisoFooter? {
            var meta: CisoFooter? = null
            DiscPreparation.ciso(DataInputStream(bytes.inputStream()), sink, {}, { meta = it }) {}
            return meta
        }
        assertNull(parse(image))
        assertNull(parse(image + ByteArray(block - 32768)))
        assertNull(parse(image + ByteArray(block)))
        val nkit =
            ByteBuffer.allocate(16 + 508).apply {
                put("NKIT  v2".toByteArray()).putShort(16).putShort(2).putInt(123)
            }.array()
        val footer = requireNotNull(parse(image + nkit))
        val base = PatchBase("x", DiscPreparation.SIZE, "", "", 123, "gc", null)
        footer.verify(base)
        assertTrue(runCatching { footer.verify(base.copy(crc = 124)) }.isFailure)
        nkit[16] = 128.toByte()
        for (bytes in listOf(
            image + nkit,
            image + nkit.copyOf(20),
            image +
                ByteArray(block) {
                    1
                },
            image + ByteArray(7),
            image.copyOf(image.size - 1),
        )) {
            assertTrue(runCatching { parse(bytes) }.isFailure)
        }
    }

    @Test fun nkitJunkAndHashVectors() {
        val hash = DiscHash64()
        hash.update(ByteArray(7) { it.toByte() }, 7)
        hash.update(ByteArray(57) { (it + 7).toByte() }, 57)
        assertEquals(-592659849139514384L, hash.finish())
        RandomAccessFile(temp.newFile(), "rw").use {
            val sector =
                RvzReader(
                    it,
                ).unpack(CisoFooter.seed("GALE01".toByteArray() + 0.toByte(), 0x600000 / 32768), 32768)
            assertEquals("e94767bd41504d5d6148b199a0120cba", sector.take(16).joinToString("") { b -> "%02x".format(b) })
        }
    }

    // Opt-in benchmark. Needs 3.2 GiB free scratch. No external files or title information.
    @Test fun preparationStages() {
        if (System.getenv("CARTDECK_PREP_BENCH") != "1")return
        val packed =
            ByteBuffer.allocate(32768 + 65536).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("CISO".toByteArray()).putInt(65536).put(1)
                position(32768)
                put(game(65536))
            }.array()
        val file = temp.newFile()
        val patch = temp.newFile()
        val archive = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(archive).use {
            it.putNextEntry(java.util.zip.ZipEntry("bench.ips"))
            it.write("PATCH".toByteArray() + byteArrayOf(0, 0, 9, 0, 1, 90) + "EOF".toByteArray())
        }
        var then = System.nanoTime()

        fun mark(stage: String) {
            val now = System.nanoTime()
            println("C08 " + stage + " " + (now - then) / 1000000)
            then = now
        }
        val result = DiscPreparation.stage("bench.ciso", packed.inputStream(), file, ::mark) {}
        mark("ready")
        assertEquals(DiscPreparation.SIZE, result.size)
        val list =
            PatchInputs.read(
                archive.toByteArray().inputStream(),
                "bench.zip",
                temp.root,
                retain = { _, f -> f.copyTo(patch, true) },
            ) { _, _ -> }
        mark("inspected")
        check(list.single().format == "IPS")
        check(file.inputStream().use { it.digestTo(null) {} } == result.sha256)
        mark("rechecked")
        val output = java.io.File(temp.root, "edition.iso")
        PatchDecoder().decode(file, patch, output) { true }
        mark("patched")
        check(output.inputStream().use { it.digestTo(null) {} } != result.sha256)
        mark("verified")
        check(result.sha256 == "e4b1bd843e8882c9b32024da165ff098b044a94bbeaa5a761bad73ae5919b11a")
        println("C08 SHA " + result.sha256)
    }
}
