package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32

@androidx.annotation.Keep
internal class Xdelta(val tick: (Long) -> Boolean) {
    init {
        System.loadLibrary("cartpatch")
    }

    fun progress(offset: Long) = tick(offset)

    external fun unpack(
        codec: Int,
        input: ByteArray,
        output: ByteArray,
    ): Boolean

    external fun apply(
        source: String,
        patch: String,
        target: String,
        limit: Long,
    ): Boolean
}

// IPS and BPS recovered from MOD-01 (edac14d6d^). Output stays private until registration.
internal class PatchDecoder(private val maxOutputBytes: Long = 8L shl 30) {
    fun decode(
        base: File,
        patch: File,
        stage: File,
        progress: (Long) -> Boolean,
    ) {
        val parent = requireNotNull(stage.parentFile)
        require(base.isFile && base.length() in 1..maxOutputBytes && !stage.exists())
        try {
            RandomAccessFile(patch, "r").use { input ->
                val cancelled = { !progress(input.filePointer) }
                val magic = input.readInt()
                when (magic) {
                    0x50415443 -> {
                        require(input.readUnsignedByte() == 72) { "Invalid IPS header" }
                        check(parent.usableSpace >= base.length() + RESERVE) { "Insufficient space" }
                        base.inputStream().use { source ->
                            stage.outputStream().use { sink ->
                                val bytes = ByteArray(65536)
                                while (true) {
                                    check(!cancelled())
                                    val n = source.read(bytes)
                                    if (n < 0) break
                                    sink.write(bytes, 0, n)
                                }
                            }
                        }
                        RandomAccessFile(stage, "rw").use { ips(input, it, parent, cancelled) }
                    }
                    0x42505331, 0x55505331 ->
                        RandomAccessFile(base, "r").use { original ->
                            RandomAccessFile(stage, "rw").use {
                                if (magic == 0x55505331) {
                                    ups(input, original, it, parent, cancelled)
                                } else {
                                    bps(input, original, it, parent, cancelled)
                                }
                            }
                        }
                    0xd6c3c400.toInt() ->
                        check(
                            Xdelta(
                                progress,
                            ).apply(
                                base.path,
                                patch.path,
                                stage.path,
                                minOf(maxOutputBytes, parent.usableSpace - RESERVE),
                            ),
                        ) {
                            "Xdelta decoding failed. Check the original revision and patch integrity."
                        }
                    else -> error("Select a raw IPS, BPS, UPS or VCDIFF patch")
                }
            }
            check(stage.length() in 1..maxOutputBytes && progress(patch.length()))
            RandomAccessFile(stage, "rw").use { it.fd.sync() }
        } catch (e: Throwable) {
            stage.delete()
            throw e
        }
    }

    private fun ips(
        input: RandomAccessFile,
        output: RandomAccessFile,
        parent: File,
        cancelled: () -> Boolean,
    ) {
        fun u16() = input.readUnsignedByte() * 256 + input.readUnsignedByte()

        fun u24() = input.readUnsignedByte().toLong() * 65536 + u16()
        while (true) {
            check(!cancelled()) { "Mod patch cancelled" }
            val offset = u24()
            if (offset == 0x454f46L) break
            val count = u16()
            val length = if (count == 0) u16() else count
            require(length > 0 && offset <= maxOutputBytes - length) { "IPS record exceeds permitted game size" }
            val growth = maxOf(0, offset + length - output.length())
            check(parent.usableSpace >= growth + RESERVE) { "Not enough storage for the modified edition" }
            output.seek(offset)
            if (count == 0) {
                val value = input.readUnsignedByte()
                output.write(ByteArray(length) { value.toByte() })
            } else {
                val bytes = ByteArray(length)
                input.readFully(bytes)
                output.write(bytes)
            }
        }
        when (input.length() - input.filePointer) {
            0L -> Unit
            3L -> {
                val length = u24()
                require(length in 1..maxOutputBytes) { "Invalid IPS truncation size" }
                check(parent.usableSpace >= maxOf(0, length - output.length()) + RESERVE) { "Not enough storage" }
                output.setLength(length)
            }
            else -> error("Trailing data after IPS patch")
        }
        output.fd.sync()
    }

    private fun bps(
        input: RandomAccessFile,
        base: RandomAccessFile,
        output: RandomAccessFile,
        parent: File,
        cancelled: () -> Boolean,
    ) {
        require(input.length() >= 19) { "Incomplete BPS patch" }
        val end = input.length() - 12

        fun number() = variable(input, end)
        require(number() == base.length()) { "Wrong BPS source size" }
        val targetLength = number()
        require(targetLength in 1..maxOutputBytes) { "BPS target exceeds permitted game size" }
        check(parent.usableSpace >= targetLength + RESERVE) { "Not enough storage for the modified edition" }
        val metadataSize = number()
        require(metadataSize <= end - input.filePointer) { "Truncated BPS metadata" }
        input.seek(input.filePointer + metadataSize)
        var written = 0L
        var sourceRelative = 0L
        var targetRelative = 0L
        val buffer = ByteArray(64 * 1024)

        fun copy(
            source: RandomAccessFile,
            offset: Long,
            size: Long,
            overlapping: Boolean,
        ) {
            require(offset >= 0)
            var readAt = offset
            var remaining = size
            while (remaining > 0) {
                check(!cancelled()) { "Mod patch cancelled" }
                val available = if (overlapping) written - readAt else source.length() - readAt
                require(available > 0) { "BPS copy references unavailable data" }
                val count = minOf(remaining, available, buffer.size.toLong()).toInt()
                source.seek(readAt)
                source.readFully(buffer, 0, count)
                output.seek(written)
                output.write(buffer, 0, count)
                written += count
                readAt += count
                remaining -= count
            }
        }

        fun relative(current: Long): Long {
            val encoded = number()
            val magnitude = encoded ushr 1
            return if (encoded and 1 == 0L) {
                require(current <= Long.MAX_VALUE - magnitude) { "BPS relative offset overflow" }
                current + magnitude
            } else {
                require(current >= magnitude) { "BPS negative copy offset" }
                current - magnitude
            }
        }
        while (written < targetLength) {
            check(!cancelled()) { "Mod patch cancelled" }
            val command = number()
            val length = (command ushr 2) + 1
            require(length <= targetLength - written) { "BPS command exceeds target size" }
            when ((command and 3).toInt()) {
                0 -> {
                    require(written <= base.length() - length) { "BPS source read exceeds original game" }
                    copy(base, written, length, false)
                }
                1 -> {
                    require(length <= end - input.filePointer) { "BPS literal exceeds patch size" }
                    var remaining = length
                    while (remaining > 0) {
                        check(!cancelled()) { "Mod patch cancelled" }
                        val count = minOf(remaining, buffer.size.toLong()).toInt()
                        input.readFully(buffer, 0, count)
                        output.seek(written)
                        output.write(buffer, 0, count)
                        written += count
                        remaining -= count
                    }
                }
                2 -> {
                    sourceRelative = relative(sourceRelative)
                    require(sourceRelative <= base.length() - length) { "BPS source copy exceeds original game" }
                    copy(base, sourceRelative, length, false)
                    sourceRelative += length
                }
                3 -> {
                    targetRelative = relative(targetRelative)
                    require(targetRelative < written) { "BPS target copy references unwritten data" }
                    copy(output, targetRelative, length, true)
                    targetRelative += length
                }
            }
        }
        require(input.filePointer == end) { "Trailing BPS commands" }

        verify(input, base, output, cancelled)
    }

    private fun verify(
        input: RandomAccessFile,
        base: RandomAccessFile,
        output: RandomAccessFile,
        cancelled: () -> Boolean,
    ) {
        fun u32(): Long {
            var value = 0L
            repeat(4) { value = value or (input.readUnsignedByte().toLong() shl (it * 8)) }
            return value
        }
        val sourceCrc = u32()
        val targetCrc = u32()
        val patchCrc = u32()
        require(crc(base, base.length(), cancelled) == sourceCrc) { "original game checksum mismatch" }
        require(crc(output, output.length(), cancelled) == targetCrc) { "modified game checksum mismatch" }
        require(crc(input, input.length() - 4, cancelled) == patchCrc) { "patch checksum mismatch" }
        output.fd.sync()
    }

    internal fun variable(
        input: RandomAccessFile,
        end: Long,
    ): Long {
        var result = 0L
        var shift = 1L
        repeat(9) {
            require(input.filePointer < end) { "Truncated patch command" }
            val value = input.readUnsignedByte()
            require((value and 127).toLong() <= (Long.MAX_VALUE - result) / shift) { "patch integer overflow" }
            result += (value and 127) * shift
            if (value and 128 != 0) return result
            require(shift <= Long.MAX_VALUE / 128) { "patch integer overflow" }
            shift *= 128
            require(result <= Long.MAX_VALUE - shift) { "patch integer overflow" }
            result += shift
        }
        error("patch integer too long")
    }

    // Apply the forward direction only. XOR runs can extend past a shorter output.
    private fun ups(
        input: RandomAccessFile,
        base: RandomAccessFile,
        output: RandomAccessFile,
        parent: File,
        cancelled: () -> Boolean,
    ) {
        val end = input.length() - 12
        require(variable(input, end) == base.length()) { "Wrong UPS source size" }
        val target = variable(input, end)
        require(target in 1..maxOutputBytes)
        check(parent.usableSpace >= target + RESERVE) { "Insufficient space" }
        val buffer = ByteArray(65536)
        val span = maxOf(base.length(), target)
        var change = if (input.filePointer < end) variable(input, end) else span
        var offset = 0L
        var inRun = false
        while (offset < span) {
            check(!cancelled())
            val count = minOf(buffer.size.toLong(), span - offset).toInt()
            buffer.fill(0)
            if (offset < base.length()) base.readFully(buffer, 0, minOf(count.toLong(), base.length() - offset).toInt())
            while (change < offset + count) {
                require(input.filePointer < end) { "Truncated UPS run" }
                val xor = input.readUnsignedByte()
                val i = (change - offset).toInt()
                buffer[i] = (buffer[i].toInt() xor xor).toByte()
                change++
                inRun = xor != 0
                if (!inRun) {
                    if (input.filePointer == end) {
                        change = span
                    } else {
                        val gap = variable(input, end)
                        require(gap < span - change) { "UPS offset out of range" }
                        change += gap
                    }
                }
            }
            if (offset < target) output.write(buffer, 0, minOf(count.toLong(), target - offset).toInt())
            offset += count
        }
        if (inRun) require(input.filePointer < end && input.readUnsignedByte() == 0)
        require(input.filePointer == end) { "Trailing UPS commands" }
        verify(input, base, output, cancelled)
    }

    private fun crc(
        file: RandomAccessFile,
        size: Long,
        cancelled: () -> Boolean,
    ): Long {
        file.seek(0)
        var remaining = size
        val crc = CRC32()
        val buffer = ByteArray(64 * 1024)
        while (remaining > 0) {
            check(!cancelled()) { "Mod patch cancelled" }
            val count = minOf(remaining, buffer.size.toLong()).toInt()
            file.readFully(buffer, 0, count)
            crc.update(buffer, 0, count)
            remaining -= count
        }
        return crc.value
    }

    private companion object {
        const val RESERVE = 64L * 1024 * 1024
    }
}
