package com.swordfish.lemuroid.app.mobile.feature.cartvault

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32

/** Forward UPS1. Private staged files only. Keep source, patch and persisted output checks independent. */
internal object UpsDecoder {
    private const val BLOCK = 128 * 1024
    private const val FOOTER = 12L

    private class Commands(private val file: RandomAccessFile, private val end: Long) {
        private val bytes = ByteArray(BLOCK)
        private var index = 0
        private var count = 0
        private var remaining = end - file.filePointer

        fun more() = remaining > 0

        fun byte(): Int {
            require(more()) { "Incomplete UPS command or missing XOR terminator. Download the patch again." }
            if (index == count) {
                count = minOf(BLOCK.toLong(), remaining).toInt()
                file.readFully(bytes, 0, count)
                index = 0
            }
            remaining--
            return bytes[index++].toInt() and 255
        }

        // UPS offsets use biased base-128, including the extra unit for each continuation.
        fun number(limit: Long): Long {
            var value = 0L
            var unit = 1L
            while (true) {
                val next = byte()
                val digit = (next and 127) + if (next < 128) 128 else 0
                require(digit <= (limit - value) / unit) { "UPS size or offset exceeds the image bounds." }
                value += digit * unit
                if (next >= 128) return value
                require(unit <= Long.MAX_VALUE / 128) { "UPS offset overflow." }
                unit *= 128
            }
        }
    }

    private fun verify(
        file: RandomAccessFile,
        label: String,
        expected: Long,
        progress: (String, Long) -> Unit,
        exclude: Int = 0,
    ): String {
        val crc = CRC32()
        val sha = MessageDigest.getInstance("SHA-256")
        val data = ByteArray(BLOCK)
        val size = file.length()
        file.seek(0)
        var pos = 0L
        while (pos < size) {
            progress("Checking UPS $label", pos)
            val n = minOf(size - pos, BLOCK.toLong()).toInt()
            file.readFully(data, 0, n)
            sha.update(data, 0, n)
            crc.update(data, 0, minOf(n.toLong(), (size - exclude - pos).coerceAtLeast(0)).toInt())
            pos += n
        }
        progress("Checking UPS $label", size)
        require(crc.value == expected) {
            val advice =
                when (label) {
                    "original" -> "Choose the exact unmodified revision. Scrubbed discs may lack required data."
                    "patch" -> "Download a fresh UPS patch."
                    else -> "No cartridge installed. Check the patch and available storage."
                }
            "UPS $label CRC32 mismatch. Expected %08X, found %08X. %s".format(expected, crc.value, advice)
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    fun decode(
        original: File,
        patch: File,
        stage: File,
        limit: Long,
        sourceHash: String? = null,
        patchHash: String? = null,
        progress: (String, Long) -> Unit,
    ): String {
        require(!stage.exists()) { "UPS destination already exists." }
        RandomAccessFile(patch, "r").use { input ->
            val end = input.length() - FOOTER
            require(end >= 6 && input.readInt() == 0x55505331) { "Invalid or incomplete UPS1 patch." }
            input.seek(end)

            fun checksum() = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
            val sourceCrc = checksum()
            val targetCrc = checksum()
            val patchCrc = checksum()
            val patchDigest = verify(input, "patch", patchCrc, progress, 4)
            check(patchHash == null || patchDigest == patchHash) { "UPS patch changed. Select it again." }
            input.seek(4)
            val commands = Commands(input, end)
            val size = commands.number(limit)
            val target = commands.number(limit)
            require(size > 0 && original.length() == size) { "UPS needs a $size byte original. Check the revision." }
            require(target > 0) { "Empty UPS output." }
            check(stage.absoluteFile.parentFile!!.usableSpace >= target + (64L shl 20)) {
                "Insufficient storage for UPS. Free space for the output plus 64 MiB."
            }
            RandomAccessFile(original, "r").use { base ->
                val sourceDigest = verify(base, "original", sourceCrc, progress)
                check(sourceHash == null || sourceHash == sourceDigest) { "Original changed. Select it again." }
                base.seek(0)
                progress("Applying UPS", 0)
                check(stage.createNewFile()) { "Cannot create UPS output. Check private storage." }
                try {
                    RandomAccessFile(stage, "rw").use { output ->
                        apply(commands, base, output, size, target, progress)
                        output.fd.sync()
                        check(output.length() == target) { "Incomplete UPS output. Check free space." }
                        return verify(output, "output", targetCrc, progress)
                    }
                } catch (error: Throwable) {
                    stage.delete()
                    throw error
                }
            }
        }
    }

    private fun apply(
        commands: Commands,
        base: RandomAccessFile,
        output: RandomAccessFile,
        size: Long,
        target: Long,
        progress: (String, Long) -> Unit,
    ) {
        val span = maxOf(size, target)
        val data = ByteArray(BLOCK)
        var cursor = 0L
        var change = if (commands.more()) commands.number(span - 1) else span
        var run = false
        while (cursor < span) {
            val count = minOf(BLOCK.toLong(), span - cursor).toInt()
            val read = (size - cursor).coerceIn(0, count.toLong()).toInt()
            if (read > 0) base.readFully(data, 0, read)
            if (read < count) data.fill(0, read, count)
            while (change < cursor + count) {
                val mask = commands.byte()
                val index = (change - cursor).toInt()
                change++
                run = mask != 0
                if (run) {
                    data[index] = (data[index].toInt() xor mask).toByte()
                } else if (commands.more()) {
                    require(change < span) { "Trailing UPS commands outside the disc." }
                    change += commands.number(span - change - 1)
                } else {
                    change = span
                }
            }
            if (cursor < target) output.write(data, 0, minOf(target - cursor, count.toLong()).toInt())
            cursor += count
            progress("Applying UPS", cursor)
        }
        if (run) require(commands.byte() == 0) { "Missing final UPS terminator." }
        require(!commands.more()) { "Trailing UPS commands." }
    }
}
