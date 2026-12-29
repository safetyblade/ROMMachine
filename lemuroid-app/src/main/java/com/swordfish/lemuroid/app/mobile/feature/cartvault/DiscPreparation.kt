package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.Adler32
import java.util.zip.Inflater

/** Only GameCube single-disc images. CISO has no logical-size field. */
internal object DiscPreparation {
    const val SIZE = 1459978240L
    private const val GC = 0xc2339f3d.toInt()

    fun stage(
        name: String,
        source: InputStream,
        file: File,
        stage: (String) -> Unit,
        tick: (Long) -> Unit,
    ): PatchBase {
        val input = DataInputStream(source.buffered(131072))
        input.mark(32)
        val magic =
            try {
                input.readInt()
            } catch (_: java.io.EOFException) {
                0
            }
        input.reset()
        val format =
            when (magic) {
                0x4349534f -> "CISO"
                0x01c00bb1 -> "GCZ"
                0x52565a01 -> "RVZ"
                else -> null
            }
        if (format == null || (format == "CISO" && name.endsWith(".cso", true))) {
            return file.outputStream().buffered().use { PatchInputs.base(name, input, it, tick = tick) }
        }
        val folder = file.parentFile!!

        fun space(size: Long) {
            check(folder.usableSpace >= size + 65 * MB) {
                "Free at least ${(size + 65 * MB + MB - 1) / MB} MiB to prepare the $format image."
            }
        }
        stage("Preparing $format as ISO")
        var sparse = false
        var footer: CisoFooter? = null
        val temporary = File(folder, "input.rvz")
        try {
            val stream = file.outputStream()
            stream.buffered(131072).use { output ->
                when (format) {
                    "CISO" -> {
                        // The private staging file is new and truncated. Seeking past missing
                        // blocks produces the same zero bytes without writing them to flash.
                        sparse =
                            ciso(input, output, ::space, { footer = it }, { offset ->
                                output.flush()
                                stream.channel.position(offset)
                            }, tick)
                        output.flush()
                        if (stream.channel.size() < SIZE) {
                            stream.channel.position(SIZE - 1)
                            stream.write(0)
                        }
                    }
                    "GCZ" -> gcz(input, output, ::space, tick)
                    else -> {
                        stage("Staging RVZ")
                        space(0)
                        input.digestTo(temporary, tick)
                        stage("Preparing RVZ as ISO")
                        RandomAccessFile(temporary, "r").use { RvzReader(it).convert(output, ::space, tick) }
                    }
                }
            }
        } catch (e: java.io.EOFException) {
            throw IllegalArgumentException("Incomplete $format map, block or footer. Choose a complete disc image.", e)
        } finally {
            temporary.delete()
        }
        footer?.let {
            stage("Restoring marked NKit padding")
            it.restore(file, tick)
        }
        stage("Validating prepared ISO")
        val base = file.inputStream().use { PatchInputs.prepared(it, footer, tick) }
        footer?.verify(base)
        require(base.detected == "gc") { "This $format does not contain a GameCube game." }
        return base.copy(name = name, prepared = format, sparse = sparse)
    }

    fun header(bytes: ByteArray) {
        require(
            bytes.size >= 32 && ByteBuffer.wrap(bytes).getInt(28) == GC &&
                ByteBuffer.wrap(bytes).getInt(24) != 0x5d1c9ea3,
        ) {
            "Expected a GameCube disc. PSP CSO and compressed Wii games cannot be prepared here."
        }
    }

    internal fun ciso(
        input: DataInputStream,
        out: OutputStream,
        space: (Long) -> Unit,
        trailer: (CisoFooter?) -> Unit = {},
        hole: ((Long) -> Unit)? = null,
        tick: (Long) -> Unit,
    ): Boolean {
        val head = ByteArray(32768).also(input::readFully)
        val block = Integer.reverseBytes(ByteBuffer.wrap(head).getInt(4))
        require(block in 65536..16777216 && block.countOneBits() == 1 && head[8].toInt() == 1) {
            "Unsupported CISO block map. Select a GameCube CISO, not a PSP CSO."
        }
        val count = ((SIZE + block - 1) / block).toInt()
        require((8 until head.size).all { head[it].toInt() == 0 || (it < count + 8 && head[it].toInt() == 1) }) {
            "Invalid CISO map or oversized disc. Choose a complete GameCube image."
        }
        val data = ByteArray(65536)
        val zero = ByteArray(65536)
        var done = 0L
        var sparse = false
        repeat(count) { index ->
            val stored = head[8 + index].toInt() == 1
            if (!stored) sparse = true
            var remaining = minOf(block.toLong(), SIZE - done).toInt()
            if (!stored && hole != null) {
                done += remaining
                hole(done)
                tick(done)
                return@repeat
            }
            while (remaining > 0) {
                val size = minOf(data.size, remaining)
                if (stored) input.readFully(data, 0, size)
                if (done == 0L) {
                    header(data)
                    space(SIZE)
                }
                out.write(if (stored) data else zero, 0, size)
                done += size
                tick(done)
                remaining -= size
            }
        }
        // Writers may pad the last stored block to its physical block boundary.
        val padding = count * block.toLong() - SIZE
        if (head[7 + count].toInt() == 1 && padding > 0 && input.read() >= 0) {
            var left = padding.toInt() - 1
            while (left > 0) {
                val n = minOf(left, data.size)
                input.readFully(data, 0, n)
                left -= n
                tick(done)
            }
        }
        trailer(CisoFooter.read(input, block, head, count))
        return sparse
    }

    internal fun gcz(
        input: DataInputStream,
        out: OutputStream,
        space: (Long) -> Unit,
        tick: (Long) -> Unit,
    ) {
        fun int() = Integer.reverseBytes(input.readInt())

        fun long() = java.lang.Long.reverseBytes(input.readLong())
        input.readLong()
        val packed = long()
        val length = long()
        val block = int()
        val count = int()
        require(
            length in 32..SIZE && block in 4096..4194304 && block.countOneBits() == 1 &&
                count.toLong() == (length + block - 1) / block && packed in 1..count * block.toLong(),
        ) {
            "Invalid GCZ dimensions. Choose a complete GameCube disc."
        }
        space(length)
        val offsets = LongArray(count) { long() }
        val hashes = IntArray(count) { int() }
        val data = ByteArray(block)
        val raw = ByteArray(block)
        val inflater = Inflater()
        try {
            var position = 0L
            for (i in offsets.indices) {
                val next = if (i == count - 1) packed else offsets[i + 1] and Long.MAX_VALUE
                require(
                    (offsets[i] and Long.MAX_VALUE) == position &&
                        next in position + 1..minOf(packed, position + block),
                ) {
                    "Damaged GCZ block table."
                }
                val size = (next - position).toInt()
                position = next
                input.readFully(data, 0, size)
                require(
                    Adler32().apply { update(data, 0, size) }.value.toInt() == hashes[i],
                ) { "GCZ block $i failed its checksum." }
                val bytes =
                    if (offsets[i] < 0) {
                        require(size == block) { "Incomplete raw GCZ block." }
                        data
                    } else {
                        inflater.reset()
                        inflater.setInput(data, 0, size)
                        require(inflater.inflate(raw) == block && inflater.finished() && inflater.remaining == 0) {
                            "Damaged compressed GCZ block $i."
                        }
                        raw
                    }
                if (i == 0) header(bytes)
                val offset = i.toLong() * block
                out.write(bytes, 0, minOf(block.toLong(), length - offset).toInt())
                tick(minOf(length, offset + block))
            }
            require(input.read() < 0) { "Unexpected GCZ trailing data." }
        } finally {
            inflater.end()
        }
    }
}
